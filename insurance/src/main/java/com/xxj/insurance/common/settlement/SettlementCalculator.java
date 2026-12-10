package com.xxj.insurance.common.settlement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 医保结算规则引擎（纯函数）。
 *
 * <p>从 {@code SettleServiceImpl} 里抽出来：原逻辑嵌在 772 行的服务方法中，依赖数据库、
 * Redis、Maven 上下文，无法单独验证。医保结算是资金计算，必须能逐条测住。</p>
 *
 * <p>输入输出都是值对象，不碰数据库、不读线程上下文、不做四舍五入以外的副作用。</p>
 */
public final class SettlementCalculator {

    public static final BigDecimal CATASTROPHIC_RATIO = new BigDecimal("0.60");
    public static final BigDecimal CATASTROPHIC_CAP = new BigDecimal("300000.00");
    public static final BigDecimal ASSISTANCE_RATIO = new BigDecimal("0.70");
    public static final BigDecimal ASSISTANCE_CAP = new BigDecimal("10000.00");

    private SettlementCalculator() {
    }

    /**
     * 一条费用明细。
     *
     * @param type  1=甲类 2=乙类 3=自费，其它/null 视为不参与分类
     * @param total 金额
     */
    public record FeeAmount(Integer type, BigDecimal total) {
    }

    /**
     * 报销规则。
     *
     * @param categoryBSelfRatio 乙类先自付比例
     * @param deductible         起付线
     * @param reimburseRatio     报销比例
     * @param annualCap          年度封顶线
     */
    public record Rule(BigDecimal categoryBSelfRatio, BigDecimal deductible,
                       BigDecimal reimburseRatio, BigDecimal annualCap) {
    }

    /**
     * 年度累计。
     *
     * @param deductibleUsed 已用起付线
     * @param poolingTotal   已用统筹额度
     */
    public record Accumulate(BigDecimal deductibleUsed, BigDecimal poolingTotal) {
    }

    /**
     * 计算结果。
     *
     * @param totalAmount         总费用
     * @param reimbursableBase    可报销基数
     * @param poolingPay          统筹支付
     * @param deductibleConsumed  本次消耗的起付线
     * @param selfPayTotal        个人总自付（现金 + 个账 + 大病 + 救助之前的口径）
     * @param accountPay          个人账户支付
     * @param cashPay             现金支付
     * @param catastrophicPay     大病保险支付
     * @param assistancePay       医疗救助支付
     */
    public record Outcome(BigDecimal totalAmount, BigDecimal reimbursableBase, BigDecimal poolingPay,
                          BigDecimal deductibleConsumed, BigDecimal selfPayTotal,
                          BigDecimal accountPay, BigDecimal cashPay,
                          BigDecimal catastrophicPay, BigDecimal assistancePay) {
    }

    /**
     * 计算一次结算。
     *
     * @param fees              费用明细，必须非 {@code null}
     * @param rule              报销规则，必须非 {@code null}
     * @param accumulate        年度累计，必须非 {@code null}
     * @param accountBalance    个人账户余额，可为 {@code null}
     * @param medicalAssistance 是否有医疗救助资格
     * @return 计算结果，永不 {@code null}
     */
    public static Outcome calculate(List<FeeAmount> fees, Rule rule, Accumulate accumulate,
                                    BigDecimal accountBalance, boolean medicalAssistance) {
        if (fees == null) {
            throw new IllegalArgumentException("fees must not be null");
        }
        if (rule == null) {
            throw new IllegalArgumentException("rule must not be null");
        }
        if (accumulate == null) {
            throw new IllegalArgumentException("accumulate must not be null");
        }

        // 1. 汇总：总额、乙类先自付、自费类
        BigDecimal totalAmount = BigDecimal.ZERO;
        BigDecimal catBSelfPayTotal = BigDecimal.ZERO;
        BigDecimal totalC = BigDecimal.ZERO;
        for (FeeAmount fee : fees) {
            if (fee == null) {
                throw new IllegalArgumentException("fees must not contain null entries");
            }
            if (fee.total() == null) {
                continue;
            }
            totalAmount = totalAmount.add(fee.total());
            if (fee.type() != null && fee.type() == 2) {
                catBSelfPayTotal = catBSelfPayTotal.add(fee.total().multiply(rule.categoryBSelfRatio()));
            }
            if (fee.type() != null && fee.type() == 3) {
                totalC = totalC.add(fee.total());
            }
        }

        // 2. 可报销基数 = 总费用 - 乙类先自付 - 自费类
        BigDecimal reimbursableBase = totalAmount.subtract(catBSelfPayTotal).subtract(totalC);

        // 3. 起付线（年度累计）：剩余起付线不足按 0 计
        BigDecimal deductibleRemaining = rule.deductible().subtract(accumulate.deductibleUsed());
        if (deductibleRemaining.compareTo(BigDecimal.ZERO) < 0) {
            deductibleRemaining = BigDecimal.ZERO;
        }
        BigDecimal actualReimbursable = reimbursableBase.subtract(deductibleRemaining);
        if (actualReimbursable.compareTo(BigDecimal.ZERO) < 0) {
            actualReimbursable = BigDecimal.ZERO;
        }

        // 4. 统筹 = 实际可报 × 比例，再受封顶线约束
        BigDecimal poolingPay = actualReimbursable.multiply(rule.reimburseRatio());
        BigDecimal capRemaining = rule.annualCap().subtract(accumulate.poolingTotal());
        if (poolingPay.compareTo(capRemaining) > 0) {
            poolingPay = capRemaining;
        }
        if (poolingPay.compareTo(BigDecimal.ZERO) < 0) {
            poolingPay = BigDecimal.ZERO;
        }
        poolingPay = poolingPay.setScale(2, RoundingMode.HALF_UP);

        // 5. 实际消耗的起付线 = min(剩余起付线, 可报销基数)
        BigDecimal deductibleConsumed = reimbursableBase.compareTo(deductibleRemaining) < 0
                ? reimbursableBase : deductibleRemaining;
        if (deductibleConsumed.compareTo(BigDecimal.ZERO) < 0) {
            deductibleConsumed = BigDecimal.ZERO;
        }
        deductibleConsumed = deductibleConsumed.setScale(2, RoundingMode.HALF_UP);

        // 6. 个人自付 → 个账优先 → 现金
        BigDecimal selfPayTotal = totalAmount.subtract(poolingPay).setScale(2, RoundingMode.HALF_UP);
        BigDecimal balance = accountBalance != null ? accountBalance : BigDecimal.ZERO;
        BigDecimal accountPay = selfPayTotal.compareTo(balance) <= 0 ? selfPayTotal : balance;
        accountPay = accountPay.setScale(2, RoundingMode.HALF_UP);
        BigDecimal cashPay = selfPayTotal.subtract(accountPay).setScale(2, RoundingMode.HALF_UP);

        // 7. 大病保险：只在本年度基本医保封顶后才进入
        BigDecimal catastrophicPay = BigDecimal.ZERO;
        if (capRemaining.compareTo(BigDecimal.ZERO) <= 0) {
            BigDecimal catastrophicRemaining = CATASTROPHIC_CAP.subtract(accumulate.poolingTotal());
            if (catastrophicRemaining.compareTo(BigDecimal.ZERO) <= 0) {
                catastrophicRemaining = BigDecimal.ZERO;
            }
            BigDecimal catastrophicCalc = cashPay.multiply(CATASTROPHIC_RATIO);
            catastrophicPay = catastrophicCalc.compareTo(catastrophicRemaining) > 0
                    ? catastrophicRemaining : catastrophicCalc;
            catastrophicPay = catastrophicPay.setScale(2, RoundingMode.HALF_UP);
            cashPay = cashPay.subtract(catastrophicPay).setScale(2, RoundingMode.HALF_UP);
        }

        // 8. 医疗救助：有资格且还有现金自付时
        BigDecimal assistancePay = BigDecimal.ZERO;
        if (medicalAssistance && cashPay.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal assistanceCalc = cashPay.multiply(ASSISTANCE_RATIO);
            assistancePay = assistanceCalc.compareTo(ASSISTANCE_CAP) > 0
                    ? ASSISTANCE_CAP : assistanceCalc;
            assistancePay = assistancePay.setScale(2, RoundingMode.HALF_UP);
            cashPay = cashPay.subtract(assistancePay).setScale(2, RoundingMode.HALF_UP);
        }

        return new Outcome(totalAmount, reimbursableBase, poolingPay, deductibleConsumed,
                selfPayTotal, accountPay, cashPay, catastrophicPay, assistancePay);
    }
}

package com.xxj.insurance.common.settlement;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 医保结算规则的金额约定。
 *
 * <p>每一条都是资金规则：甲/乙/自费分类、起付线、封顶线、大病二次报销、医疗救助、个账优先。
 * 这些数字错了，患者和基金都会算错钱，所以用单测钉死，而不是靠人工点页面。</p>
 */
class SettlementCalculatorTest {

    private static SettlementCalculator.Rule rule(String bSelf, String deductible, String ratio, String cap) {
        return new SettlementCalculator.Rule(new BigDecimal(bSelf), new BigDecimal(deductible),
                new BigDecimal(ratio), new BigDecimal(cap));
    }

    private static SettlementCalculator.Accumulate accumulate(String used, String pooling) {
        return new SettlementCalculator.Accumulate(new BigDecimal(used), new BigDecimal(pooling));
    }

    private static SettlementCalculator.FeeAmount fee(int type, String total) {
        return new SettlementCalculator.FeeAmount(type, new BigDecimal(total));
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    @Test
    @DisplayName("甲类全额：基数=总额，统筹=基数×比例")
    void categoryAFull() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "100")), rule("0.1", "0", "0.8", "10000"), accumulate("0", "0"),
                BigDecimal.ZERO, false);

        assertMoney("100", outcome.totalAmount());
        assertMoney("100", outcome.reimbursableBase());
        assertMoney("80", outcome.poolingPay());
        assertMoney("20", outcome.selfPayTotal());
    }

    @Test
    @DisplayName("乙类先自付：基数=总额-乙类先自付")
    void categoryBSelfPay() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(2, "100")), rule("0.1", "0", "0.8", "10000"), accumulate("0", "0"),
                BigDecimal.ZERO, false);

        assertMoney("90", outcome.reimbursableBase());
        assertMoney("72", outcome.poolingPay());
        assertMoney("28", outcome.selfPayTotal());
    }

    @Test
    @DisplayName("自费类不进入报销基数")
    void categoryCIsExcluded() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(3, "100")), rule("0.1", "0", "0.8", "10000"), accumulate("0", "0"),
                BigDecimal.ZERO, false);

        assertMoney("0", outcome.reimbursableBase());
        assertMoney("0", outcome.poolingPay());
        assertMoney("100", outcome.selfPayTotal());
    }

    @Test
    @DisplayName("起付线：先从基数扣剩余起付线，再乘比例")
    void deductibleIsConsumedFirst() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "300")), rule("0.1", "100", "0.8", "10000"), accumulate("0", "0"),
                BigDecimal.ZERO, false);

        assertMoney("160", outcome.poolingPay());
        assertMoney("100", outcome.deductibleConsumed());
    }

    @Test
    @DisplayName("起付线已用完：不再扣减")
    void deductibleAlreadyUsed() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "300")), rule("0.1", "100", "0.8", "10000"), accumulate("100", "0"),
                BigDecimal.ZERO, false);

        assertMoney("240", outcome.poolingPay());
        assertMoney("0", outcome.deductibleConsumed());
    }

    @Test
    @DisplayName("封顶线：统筹不超过剩余额度")
    void annualCapLimitsPooling() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "1000")), rule("0.1", "0", "0.8", "100"), accumulate("0", "100"),
                BigDecimal.ZERO, false);

        assertMoney("0", outcome.poolingPay());
        assertMoney("1000", outcome.selfPayTotal());
    }

    @Test
    @DisplayName("封顶后进入大病保险：现金×60%，且不超过大病剩余额度")
    void catastrophicInsuranceAfterCap() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "1000")), rule("0.1", "0", "0.8", "100"), accumulate("0", "100"),
                BigDecimal.ZERO, false);

        assertMoney("600", outcome.catastrophicPay());
        assertMoney("400", outcome.cashPay());
    }

    @Test
    @DisplayName("医疗救助：现金×70%，不超过 1 万")
    void medicalAssistance() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "1000")), rule("0.1", "0", "0.8", "100"), accumulate("0", "100"),
                BigDecimal.ZERO, true);

        assertMoney("600", outcome.catastrophicPay());
        assertMoney("280", outcome.assistancePay());
        assertMoney("120", outcome.cashPay());
    }

    @Test
    @DisplayName("个人账户优先：余额不足时个账全用、剩余走现金")
    void accountBalanceIsUsedFirst() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "100")), rule("0.1", "0", "0.5", "10000"), accumulate("0", "0"),
                new BigDecimal("30"), false);

        assertMoney("30", outcome.accountPay());
        assertMoney("20", outcome.cashPay());
    }

    @Test
    @DisplayName("四舍五入：统筹保留两位，HALF_UP")
    void roundingIsHalfUp() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(fee(1, "100")), rule("0.1", "0", "0.33335", "10000"), accumulate("0", "0"),
                BigDecimal.ZERO, false);

        assertMoney("33.34", outcome.poolingPay());
    }

    @Test
    @DisplayName("空费用或空金额：结果为 0，不抛异常")
    void emptyFeesYieldZeros() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(), rule("0.1", "0", "0.8", "10000"), accumulate("0", "0"),
                null, false);

        assertMoney("0", outcome.poolingPay());
        assertMoney("0", outcome.totalAmount());
    }

    @Test
    @DisplayName("null 金额的费用行被跳过")
    void nullFeeTotalIsSkipped() {
        SettlementCalculator.Outcome outcome = SettlementCalculator.calculate(
                List.of(new SettlementCalculator.FeeAmount(1, null), fee(1, "100")),
                rule("0.1", "0", "0.8", "10000"), accumulate("0", "0"), BigDecimal.ZERO, false);

        assertMoney("100", outcome.totalAmount());
    }

    @Test
    @DisplayName("边界：null 输入一律拒绝")
    void nullInputsAreRejected() {
        SettlementCalculator.Rule rule = rule("0.1", "0", "0.8", "10000");
        SettlementCalculator.Accumulate accumulate = accumulate("0", "0");

        assertThrows(IllegalArgumentException.class,
                () -> SettlementCalculator.calculate(null, rule, accumulate, BigDecimal.ZERO, false));
        assertThrows(IllegalArgumentException.class,
                () -> SettlementCalculator.calculate(List.of(), null, accumulate, BigDecimal.ZERO, false));
        assertThrows(IllegalArgumentException.class,
                () -> SettlementCalculator.calculate(List.of(), rule, null, BigDecimal.ZERO, false));
        assertThrows(IllegalArgumentException.class,
                () -> SettlementCalculator.calculate(Arrays.asList(fee(1, "1"), null), rule, accumulate,
                        BigDecimal.ZERO, false));
    }
}

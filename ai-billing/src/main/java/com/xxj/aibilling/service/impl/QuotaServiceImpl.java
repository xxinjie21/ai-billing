package com.xxj.aibilling.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.QuotaCommitRequest;
import com.xxj.aibilling.domain.dto.QuotaReleaseRequest;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;
import com.xxj.aibilling.domain.po.AiQuota;
import com.xxj.aibilling.domain.po.AiQuotaLedger;
import com.xxj.aibilling.mapper.AiQuotaLedgerMapper;
import com.xxj.aibilling.mapper.AiQuotaMapper;
import com.xxj.aibilling.service.IQuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 额度三段式服务实现。
 * 状态机：reserve → commit | release。
 * reserve 用条件 UPDATE（used + amount <= total），不先查后改：InnoDB 行锁把并发请求串行化，
 * 影响行数为 0 即额度不足，天然防超卖。
 * 每段写一条 ai_quota_ledger 流水，(request_id, change_type) 唯一索引兜底幂等。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotaServiceImpl implements IQuotaService {

    private final AiQuotaMapper aiQuotaMapper;
    private final AiQuotaLedgerMapper aiQuotaLedgerMapper;

    /** reserve 流水类型常量，避免魔法字符串散落各处 */
    private static final String TYPE_RESERVE = "reserve";
    private static final String TYPE_COMMIT = "commit";
    private static final String TYPE_RELEASE = "release";

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result reserve(QuotaReserveRequest req) {
        // 幂等：该 requestId 已有 reserve 流水，直接返回成功（不重复扣款）
        if (ledgerExists(req.getRequestId(), TYPE_RESERVE)) {
            log.warn("重复 reserve，requestId={}，幂等返回", req.getRequestId());
            return Result.ok(true);
        }

        AiQuota quota = findQuota(req.getScopeType(), req.getScopeId(), req.getPeriod());
        if (quota == null) {
            return Result.fail("额度未初始化：scopeType=" + req.getScopeType()
                    + ", scopeId=" + req.getScopeId() + ", period=" + req.getPeriod());
        }

        // 条件 UPDATE：used + amount <= total 才扣，影响行数 = 1 才算抢到
        int rows = aiQuotaMapper.reserveQuota(quota.getId(), req.getAmount());
        if (rows == 0) {
            log.warn("额度不足，requestId={}，quotaId={}，amount={}", req.getRequestId(), quota.getId(), req.getAmount());
            return Result.fail("额度不足");
        }

        writeLedger(req.getRequestId(), TYPE_RESERVE, req.getAmount());
        log.info("reserve 成功，requestId={}，quotaId={}，amount={}", req.getRequestId(), quota.getId(), req.getAmount());
        return Result.ok(true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result commit(QuotaCommitRequest req) {
        // commit 不改 used：预扣时已计入，这里只把状态从"预占"落为"正式消耗"
        if (!ledgerExists(req.getRequestId(), TYPE_RESERVE)) {
            return Result.fail("没有对应的 reserve 记录，无法 commit：requestId=" + req.getRequestId());
        }
        if (ledgerExists(req.getRequestId(), TYPE_COMMIT)) {
            log.warn("重复 commit，requestId={}，幂等返回", req.getRequestId());
            return Result.ok(true);
        }

        BigDecimal amount = reservedAmount(req.getRequestId());
        writeLedger(req.getRequestId(), TYPE_COMMIT, amount);
        log.info("commit 成功，requestId={}，amount={}", req.getRequestId(), amount);
        return Result.ok(true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result release(QuotaReleaseRequest req) {
        if (!ledgerExists(req.getRequestId(), TYPE_RESERVE)) {
            return Result.fail("没有对应的 reserve 记录，无法 release：requestId=" + req.getRequestId());
        }
        if (ledgerExists(req.getRequestId(), TYPE_RELEASE)) {
            log.warn("重复 release，requestId={}，幂等返回", req.getRequestId());
            return Result.ok(true);
        }

        AiQuota quota = findQuota(req.getScopeType(), req.getScopeId(), req.getPeriod());
        if (quota == null) {
            return Result.fail("额度行不存在，无法 release");
        }

        // 释放金额 = reserve 金额，恢复 used
        BigDecimal amount = reservedAmount(req.getRequestId());
        int rows = aiQuotaMapper.releaseQuota(quota.getId(), amount);
        if (rows == 0) {
            return Result.fail("释放失败，used 不足以覆盖本次 release");
        }

        writeLedger(req.getRequestId(), TYPE_RELEASE, amount);
        log.info("release 成功，requestId={}，quotaId={}，amount={}", req.getRequestId(), quota.getId(), amount);
        return Result.ok(true);
    }

    // ---------- 内部辅助 ----------

    @Override
    public Result list(String scopeType, String period) {
        LambdaQueryWrapper<AiQuota> qw = Wrappers.<AiQuota>lambdaQuery();
        if (scopeType != null && !scopeType.isBlank()) {
            qw.eq(AiQuota::getScopeType, scopeType);
        }
        if (period != null && !period.isBlank()) {
            qw.eq(AiQuota::getPeriod, period);
        }
        qw.orderByDesc(AiQuota::getId);
        return Result.ok(aiQuotaMapper.selectList(qw));
    }

    /** 按 (scopeType, scopeId, period) 查额度行；查不到返回 null */
    private AiQuota findQuota(String scopeType, String scopeId, String period) {
        return aiQuotaMapper.selectOne(Wrappers.<AiQuota>lambdaQuery()
                .eq(AiQuota::getScopeType, scopeType)
                .eq(AiQuota::getScopeId, scopeId)
                .eq(AiQuota::getPeriod, period));
    }

    /** 幂等判断：该 requestId 是否已有指定类型的流水 */
    private boolean ledgerExists(String requestId, String changeType) {
        Long count = aiQuotaLedgerMapper.selectCount(Wrappers.<AiQuotaLedger>lambdaQuery()
                .eq(AiQuotaLedger::getRequestId, requestId)
                .eq(AiQuotaLedger::getChangeType, changeType));
        return count != null && count > 0;
    }

    /** 查 reserve 流水的金额，供 commit/release 复用；缺失按 0 处理 */
    private BigDecimal reservedAmount(String requestId) {
        List<AiQuotaLedger> reserves = aiQuotaLedgerMapper.selectList(Wrappers.<AiQuotaLedger>lambdaQuery()
                .eq(AiQuotaLedger::getRequestId, requestId)
                .eq(AiQuotaLedger::getChangeType, TYPE_RESERVE));
        if (reserves == null || reserves.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return reserves.get(0).getAmount();
    }

    /** 写一条流水；撞唯一索引说明并发重复，直接抛出让事务回滚 */
    private void writeLedger(String requestId, String changeType, BigDecimal amount) {
        AiQuotaLedger ledger = new AiQuotaLedger();
        ledger.setRequestId(requestId);
        ledger.setChangeType(changeType);
        ledger.setAmount(amount);
        ledger.setCreatedAt(LocalDateTime.now());
        try {
            aiQuotaLedgerMapper.insert(ledger);
        } catch (DuplicateKeyException e) {
            // 并发下同 (requestId, changeType) 只允许一行；撞索引即重复请求
            log.warn("流水重复写入被唯一索引拦截：requestId={}，changeType={}", requestId, changeType);
            throw e;
        }
    }
}

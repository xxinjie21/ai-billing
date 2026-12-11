package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;
import com.xxj.aibilling.domain.po.AiQuota;
import com.xxj.aibilling.domain.po.AiQuotaLedger;
import com.xxj.aibilling.mapper.AiQuotaLedgerMapper;
import com.xxj.aibilling.mapper.AiQuotaMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验收标准：100 并发抢 total=10 的额度 = 恰好 10 次成功、used=10、reserve 流水 10 行。
 * 原理：reserve 走条件 UPDATE（used + amount <= total），InnoDB 行锁把并发串行化，天然不超卖。
 * 依赖本机 windows-mysql，每次用唯一 scopeId 隔离并清理。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class QuotaConcurrencyTest {

    private static final int THREADS = 100;
    private static final int QUOTA_TOTAL = 10;

    @Autowired
    private IQuotaService quotaService;
    @Autowired
    private AiQuotaMapper aiQuotaMapper;
    @Autowired
    private AiQuotaLedgerMapper aiQuotaLedgerMapper;

    private String scopeId;

    @AfterEach
    void cleanup() {
        aiQuotaMapper.delete(Wrappers.<AiQuota>lambdaQuery().eq(AiQuota::getScopeId, scopeId));
        aiQuotaLedgerMapper.delete(Wrappers.<AiQuotaLedger>lambdaQuery()
                .likeRight(AiQuotaLedger::getRequestId, "conc-" + scopeId));
    }

    @Test
    void hundredConcurrentReservationsOnlyTenSucceed() throws Exception {
        scopeId = "test-scope-" + UUID.randomUUID();
        String period = "2026-12";

        // 准备 total=10、used=0 的额度行
        AiQuota quota = new AiQuota();
        quota.setScopeType("dept");
        quota.setScopeId(scopeId);
        quota.setPeriod(period);
        quota.setTotal(new BigDecimal(QUOTA_TOTAL));
        quota.setUsed(BigDecimal.ZERO);
        quota.setVersion(0);
        aiQuotaMapper.insert(quota);

        ExecutorService pool = Executors.newFixedThreadPool(32);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(THREADS);
        AtomicInteger success = new AtomicInteger();

        for (int i = 0; i < THREADS; i++) {
            final int idx = i;
            pool.submit(() -> {
                try {
                    start.await();
                    QuotaReserveRequest req = new QuotaReserveRequest();
                    req.setRequestId("conc-" + scopeId + "-" + idx);
                    req.setScopeType("dept");
                    req.setScopeId(scopeId);
                    req.setPeriod(period);
                    req.setAmount(BigDecimal.ONE);
                    Result r = quotaService.reserve(req);
                    if (Boolean.TRUE.equals(r.getSuccess())) {
                        success.incrementAndGet();
                    }
                } catch (Exception ignored) {
                    // 失败的调用不计入成功数
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        assertTrue(done.await(60, TimeUnit.SECONDS), "并发任务应在 60 秒内完成");
        pool.shutdown();

        assertEquals(QUOTA_TOTAL, success.get(), "100 并发抢 10 额度应恰好成功 10 次");

        AiQuota after = aiQuotaMapper.selectById(quota.getId());
        assertEquals(0, new BigDecimal(QUOTA_TOTAL).compareTo(after.getUsed()), "used 应恰好为 10");

        long reserveRows = aiQuotaLedgerMapper.selectCount(Wrappers.<AiQuotaLedger>lambdaQuery()
                .eq(AiQuotaLedger::getChangeType, "reserve")
                .likeRight(AiQuotaLedger::getRequestId, "conc-" + scopeId));
        assertEquals(QUOTA_TOTAL, reserveRows, "reserve 流水应恰好 10 行");
    }
}

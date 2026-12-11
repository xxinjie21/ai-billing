package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.domain.po.AiUsage;
import com.xxj.aibilling.domain.po.AiUsageDaily;
import com.xxj.aibilling.mapper.AiUsageDailyMapper;
import com.xxj.aibilling.mapper.AiUsageMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验收标准：日聚合（calls/tokens/cost）与明细求和误差 = 0。
 * 依赖本机 windows-mysql，每次用唯一 deptId 隔离并清理。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class UsageDailyReconciliationTest {

    private static final int REPORTS = 20;

    @Autowired
    private IUsageService usageService;
    @Autowired
    private AiUsageMapper aiUsageMapper;
    @Autowired
    private AiUsageDailyMapper aiUsageDailyMapper;

    private String deptId;

    @AfterEach
    void cleanup() {
        aiUsageMapper.delete(Wrappers.<AiUsage>lambdaQuery().eq(AiUsage::getDeptId, deptId));
        aiUsageDailyMapper.delete(Wrappers.<AiUsageDaily>lambdaQuery().eq(AiUsageDaily::getDeptId, deptId));
    }

    @Test
    void dailyAggregateEqualsDetailSum() {
        deptId = "test-dept-recon-" + UUID.randomUUID();
        String feature = "test-feature-recon";

        for (int i = 0; i < REPORTS; i++) {
            UsageReportRequest req = new UsageReportRequest();
            req.setRequestId("recon-" + deptId + "-" + i);
            req.setDeptId(deptId);
            req.setUserId("recon-user");
            req.setFeature(feature);
            req.setModel("gpt-4o");
            req.setPromptTokens(10 + i);
            req.setCompletionTokens(5 + i);
            req.setCost(new BigDecimal("0.001" + i));
            assertTrue(Boolean.TRUE.equals(usageService.report(req).getSuccess()), "第 " + i + " 条上报应成功");
        }

        List<AiUsage> details = aiUsageMapper.selectList(
                Wrappers.<AiUsage>lambdaQuery().eq(AiUsage::getDeptId, deptId));
        assertEquals(REPORTS, details.size(), "明细应有 20 行");

        long detailTokens = details.stream()
                .mapToLong(u -> (long) u.getPromptTokens() + u.getCompletionTokens())
                .sum();
        BigDecimal detailCost = details.stream()
                .map(AiUsage::getCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        AiUsageDaily daily = aiUsageDailyMapper.selectOne(Wrappers.<AiUsageDaily>lambdaQuery()
                .eq(AiUsageDaily::getStatDate, LocalDate.now())
                .eq(AiUsageDaily::getDeptId, deptId)
                .eq(AiUsageDaily::getFeature, feature));
        assertNotNull(daily, "日聚合行应存在");

        assertEquals(REPORTS, daily.getCalls(), "日聚合 calls 应等于明细条数");
        assertEquals(detailTokens, daily.getTokens(), "日聚合 tokens 应等于明细求和");
        assertEquals(0, detailCost.compareTo(daily.getCost()), "日聚合 cost 与明细求和误差应为 0");
    }
}

package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xxj.aibilling.common.domain.Result;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验收标准：同一 request_id 上报两次 = 一行明细、成本只加一次。
 * 依赖本机 windows-mysql（localhost:3306/ai_billing），用唯一 deptId 隔离并清理。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class UsageReportIdempotencyTest {

    private static final String DEPT_ID = "test-dept-idem";
    private static final String FEATURE = "test-feature-idem";

    @Autowired
    private IUsageService usageService;
    @Autowired
    private AiUsageMapper aiUsageMapper;
    @Autowired
    private AiUsageDailyMapper aiUsageDailyMapper;

    @AfterEach
    void cleanup() {
        aiUsageMapper.delete(Wrappers.<AiUsage>lambdaQuery().eq(AiUsage::getDeptId, DEPT_ID));
        aiUsageDailyMapper.delete(Wrappers.<AiUsageDaily>lambdaQuery().eq(AiUsageDaily::getDeptId, DEPT_ID));
    }

    @Test
    void sameRequestIdReportedTwiceCountsOnce() {
        String requestId = "idem-" + UUID.randomUUID();
        UsageReportRequest req = buildRequest(requestId, new BigDecimal("0.0123"));

        Result first = usageService.report(req);
        Result second = usageService.report(req);

        assertTrue(Boolean.TRUE.equals(first.getSuccess()), "首次上报应成功");
        assertFalse(Boolean.TRUE.equals(second.getSuccess()), "重复上报应返回失败提示");

        long usageCount = aiUsageMapper.selectCount(
                Wrappers.<AiUsage>lambdaQuery().eq(AiUsage::getRequestId, requestId));
        assertEquals(1L, usageCount, "同一 requestId 只能有一行明细");

        AiUsageDaily daily = aiUsageDailyMapper.selectOne(
                Wrappers.<AiUsageDaily>lambdaQuery()
                        .eq(AiUsageDaily::getStatDate, LocalDate.now())
                        .eq(AiUsageDaily::getDeptId, DEPT_ID)
                        .eq(AiUsageDaily::getFeature, FEATURE));
        assertNotNull(daily, "日聚合行应存在");
        assertEquals(1, daily.getCalls(), "重复上报不应增加调用次数");
        assertEquals(0, new BigDecimal("0.0123").compareTo(daily.getCost()), "成本只累加一次");
    }

    private UsageReportRequest buildRequest(String requestId, BigDecimal cost) {
        UsageReportRequest req = new UsageReportRequest();
        req.setRequestId(requestId);
        req.setDeptId(DEPT_ID);
        req.setUserId("test-user");
        req.setFeature(FEATURE);
        req.setModel("gpt-4o");
        req.setPromptTokens(100);
        req.setCompletionTokens(50);
        req.setCost(cost);
        return req;
    }
}

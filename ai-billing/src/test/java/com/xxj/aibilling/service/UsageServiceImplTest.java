package com.xxj.aibilling.service;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.domain.po.AiUsage;
import com.xxj.aibilling.mapper.AiUsageDailyMapper;
import com.xxj.aibilling.mapper.AiUsageMapper;
import com.xxj.aibilling.sdk.AiBillingProperties;
import com.xxj.aibilling.service.impl.UsageServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用量上报服务的纯单测：幂等拦截、服务端计价回退、日聚合参数与异常传播。
 */
@ExtendWith(MockitoExtension.class)
class UsageServiceImplTest {

    @Mock
    private AiUsageMapper aiUsageMapper;
    @Mock
    private AiUsageDailyMapper aiUsageDailyMapper;
    @Mock
    private AiBillingProperties billingProperties;
    @InjectMocks
    private UsageServiceImpl usageService;

    private UsageReportRequest request(BigDecimal cost) {
        UsageReportRequest req = new UsageReportRequest();
        req.setRequestId("req-1");
        req.setDeptId("dept-1");
        req.setUserId("user-1");
        req.setFeature("tcm-qc");
        req.setModel("gpt-4o");
        req.setPromptTokens(100);
        req.setCompletionTokens(50);
        req.setCost(cost);
        return req;
    }

    private void stubInsertAssignsId(long id) {
        when(aiUsageMapper.insert(any(AiUsage.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, AiUsage.class).setId(id);
            return 1;
        });
    }

    @Test
    void reportWithoutCostUsesServerSidePricing() {
        stubInsertAssignsId(42L);
        BigDecimal serverCost = new BigDecimal("0.004500");
        when(billingProperties.costOf("gpt-4o", 100, 50)).thenReturn(serverCost);

        Result result = usageService.report(request(null));

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo(42L);

        ArgumentCaptor<AiUsage> usageCaptor = ArgumentCaptor.forClass(AiUsage.class);
        verify(aiUsageMapper).insert(usageCaptor.capture());
        AiUsage saved = usageCaptor.getValue();
        assertThat(saved.getRequestId()).isEqualTo("req-1");
        assertThat(saved.getDeptId()).isEqualTo("dept-1");
        assertThat(saved.getUserId()).isEqualTo("user-1");
        assertThat(saved.getFeature()).isEqualTo("tcm-qc");
        assertThat(saved.getModel()).isEqualTo("gpt-4o");
        assertThat(saved.getPromptTokens()).isEqualTo(100);
        assertThat(saved.getCompletionTokens()).isEqualTo(50);
        assertThat(saved.getCost()).isEqualByComparingTo(serverCost);
        assertThat(saved.getCreatedAt()).isNotNull();

        verify(billingProperties).costOf("gpt-4o", 100, 50);
        verify(aiUsageDailyMapper).upsertDaily(
                eq(LocalDate.now()), eq("dept-1"), eq("tcm-qc"), eq(150L), eq(serverCost));
    }

    @Test
    void reportWithExplicitCostKeepsCallerCostAndSkipsPricing() {
        stubInsertAssignsId(7L);
        BigDecimal explicitCost = new BigDecimal("0.012300");

        Result result = usageService.report(request(explicitCost));

        assertThat(result.getSuccess()).isTrue();
        verifyNoInteractions(billingProperties);
        verify(aiUsageDailyMapper).upsertDaily(
                eq(LocalDate.now()), eq("dept-1"), eq("tcm-qc"), eq(150L), eq(explicitCost));
    }

    @Test
    void duplicateRequestIdReturnsFailureWithoutDailyUpsert() {
        when(aiUsageMapper.insert(any(AiUsage.class)))
                .thenThrow(new DuplicateKeyException("uk_usage_request"));
        when(billingProperties.costOf(anyString(), eq(100), eq(50))).thenReturn(new BigDecimal("0.001"));

        Result result = usageService.report(request(null));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("该请求已上报").contains("req-1");
        verify(aiUsageDailyMapper, never()).upsertDaily(any(), anyString(), anyString(), any(), any());
    }

    @Test
    void explicitCostDuplicateRequestStillReturnsFailureWithoutDailyUpsert() {
        when(aiUsageMapper.insert(any(AiUsage.class)))
                .thenThrow(new DuplicateKeyException("uk_usage_request"));

        Result result = usageService.report(request(new BigDecimal("0.5")));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("req-1");
        verifyNoInteractions(billingProperties);
        verifyNoInteractions(aiUsageDailyMapper);
    }

    @Test
    void nonDuplicateInsertFailurePropagates() {
        when(aiUsageMapper.insert(any(AiUsage.class)))
                .thenThrow(new DataAccessResourceFailureException("数据库不可用"));

        assertThatThrownBy(() -> usageService.report(request(new BigDecimal("0.5"))))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verifyNoInteractions(aiUsageDailyMapper);
    }

    @Test
    void dailyUpsertFailurePropagatesSoTransactionRollsBack() {
        stubInsertAssignsId(9L);
        org.mockito.Mockito.doThrow(new DataAccessResourceFailureException("日聚合写入失败"))
                .when(aiUsageDailyMapper)
                .upsertDaily(any(), anyString(), anyString(), any(), any());

        assertThatThrownBy(() -> usageService.report(request(new BigDecimal("0.1"))))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    void zeroTokensUpsertsZeroTokensAndZeroCost() {
        stubInsertAssignsId(11L);
        UsageReportRequest req = request(BigDecimal.ZERO);
        req.setPromptTokens(0);
        req.setCompletionTokens(0);

        Result result = usageService.report(req);

        assertThat(result.getSuccess()).isTrue();
        verify(aiUsageDailyMapper).upsertDaily(
                eq(LocalDate.now()), eq("dept-1"), eq("tcm-qc"), eq(0L), eq(BigDecimal.ZERO));
    }

    @Test
    void largeTokenCountsAreSummedAsLongWithoutOverflow() {
        stubInsertAssignsId(12L);
        UsageReportRequest req = request(BigDecimal.ZERO);
        req.setPromptTokens(1_500_000_000);
        req.setCompletionTokens(1_500_000_000);

        Result result = usageService.report(req);

        assertThat(result.getSuccess()).isTrue();
        // 两个接近 int 上限的 token 数相加时不能先按 int 溢出
        verify(aiUsageDailyMapper).upsertDaily(
                eq(LocalDate.now()), eq("dept-1"), eq("tcm-qc"), eq(3_000_000_000L), eq(BigDecimal.ZERO));
    }
}

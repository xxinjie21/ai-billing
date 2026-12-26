package com.xxj.aibilling.sdk;

import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用量采集器的纯单测：缺省值兜底、负数 token 归零、开关、幂等 key 唯一性与异常吞掉。
 */
class AiUsageCollectorTest {

    private IUsageService usageService;
    private AiBillingProperties properties;
    private AiUsageCollector collector;

    @BeforeEach
    void setUp() {
        usageService = mock(IUsageService.class);
        properties = new AiBillingProperties();
        properties.getModels().put("gpt-4o",
                new AiBillingProperties.Price(new BigDecimal("0.0175"), new BigDecimal("0.0700")));
        collector = new AiUsageCollector(usageService, properties);
    }

    private UsageReportRequest captureReport() {
        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        return captor.getValue();
    }

    @Test
    void recordBuildsRequestWithServerSideCostAndFeatureScopedRequestId() {
        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 1000, 500);

        UsageReportRequest req = captureReport();
        assertThat(req.getFeature()).isEqualTo("tcm-qc");
        assertThat(req.getModel()).isEqualTo("gpt-4o");
        assertThat(req.getDeptId()).isEqualTo("dept-1");
        assertThat(req.getUserId()).isEqualTo("user-1");
        assertThat(req.getPromptTokens()).isEqualTo(1000);
        assertThat(req.getCompletionTokens()).isEqualTo(500);
        assertThat(req.getCost()).isEqualByComparingTo("0.052500");
        assertThat(req.getRequestId()).startsWith("tcm-qc:");
    }

    @Test
    void recordFallsBackToUnknownPlaceholders() {
        collector.record("interpret", null, " ", null, 100, 50);

        UsageReportRequest req = captureReport();
        assertThat(req.getModel()).isEqualTo("unknown");
        assertThat(req.getDeptId()).isEqualTo("unknown-dept");
        assertThat(req.getUserId()).isEqualTo("unknown-user");
        // 未知模型走缺省价 0.01/0.03：100×0.01/1000 + 50×0.03/1000 = 0.001 + 0.0015
        assertThat(req.getCost()).isEqualByComparingTo("0.002500");
    }

    @Test
    void recordEmptyStringsAlsoFallBackToUnknown() {
        collector.record("interpret", "", "", "", 0, 0);

        UsageReportRequest req = captureReport();
        assertThat(req.getModel()).isEqualTo("unknown");
        assertThat(req.getDeptId()).isEqualTo("unknown-dept");
        assertThat(req.getUserId()).isEqualTo("unknown-user");
    }

    @Test
    void recordClampsNegativeTokensToZero() {
        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", -10, -20);

        UsageReportRequest req = captureReport();
        assertThat(req.getPromptTokens()).isZero();
        assertThat(req.getCompletionTokens()).isZero();
        assertThat(req.getCost()).isEqualByComparingTo("0");
    }

    @Test
    void disabledSwitchSkipsReportingEntirely() {
        properties.setMeteredEnabled(false);

        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 1000, 500);

        verifyNoInteractions(usageService);
    }

    @Test
    void reportExceptionIsSwallowed() {
        when(usageService.report(any())).thenThrow(new RuntimeException("库连不上"));

        assertThatCode(() -> collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 1000, 500))
                .doesNotThrowAnyException();
    }

    @Test
    void eachRecordGeneratesDistinctRequestId() {
        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 100, 50);
        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 100, 50);

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService, times(2)).report(captor.capture());
        String firstId = captor.getAllValues().get(0).getRequestId();
        String secondId = captor.getAllValues().get(1).getRequestId();
        assertThat(firstId).isNotEqualTo(secondId);
        assertThat(firstId).startsWith("tcm-qc:");
        assertThat(secondId).startsWith("tcm-qc:");
    }

    @Test
    void disabledCollectorDoesNotEvenComputeOrReport() {
        properties.setMeteredEnabled(false);

        collector.record("tcm-qc", "gpt-4o", "dept-1", "user-1", 1, 1);

        verify(usageService, never()).report(any());
    }
}

package com.xxj.aibilling.sdk;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.utils.UserHolder;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 切面补充分支：POJO getter 取 token、自定义字段名、登录上下文兜底、无 token 粗估、采集器异常兜底。
 */
class AiMeteredAspectBranchTest {

    private AiBillingProperties properties;
    private IUsageService usageService;

    @BeforeEach
    void setUp() {
        properties = new AiBillingProperties();
        properties.getModels().put("gpt-4o",
                new AiBillingProperties.Price(new BigDecimal("0.0175"), new BigDecimal("0.0700")));
        usageService = mock(IUsageService.class);
        when(usageService.report(any())).thenReturn(Result.ok(1L));
        UserHolder.remove();
    }

    private <T> T proxy(T target) {
        AiUsageCollector collector = new AiUsageCollector(usageService, properties);
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new AiMeteredAspect(collector));
        return factory.getProxy();
    }

    private UsageReportRequest captureReport() {
        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        return captor.getValue();
    }

    static class TokenResult {
        private final int promptTokens;
        private final int completionTokens;

        TokenResult(int promptTokens, int completionTokens) {
            this.promptTokens = promptTokens;
            this.completionTokens = completionTokens;
        }

        public int getPromptTokens() {
            return promptTokens;
        }

        public int getCompletionTokens() {
            return completionTokens;
        }
    }

    static class PojoService {
        @AiMetered(feature = "tcm-qc", model = "gpt-4o", deptId = "dept-p", userId = "user-p")
        public TokenResult call() {
            return new TokenResult(400, 200);
        }
    }

    static class CustomFieldService {
        @AiMetered(feature = "tcm-qc", model = "gpt-4o", deptId = "dept-c", userId = "user-c",
                promptTokensField = "inTokens", completionTokensField = "outTokens")
        public Map<String, Object> call() {
            return Map.of("inTokens", 200, "outTokens", 100, "answer", "ok");
        }
    }

    static class ContextFallbackService {
        @AiMetered(feature = "interpret", model = "gpt-4o")
        public Map<String, Object> call() {
            return Map.of("promptTokens", 1000, "completionTokens", 0);
        }
    }

    static class EstimateService {
        @AiMetered(feature = "interpret", model = "gpt-4o", deptId = "dept-e", userId = "user-e")
        public Object call(String input) {
            return null;
        }
    }

    static class EmptyMapService {
        @AiMetered(feature = "interpret", model = "gpt-4o", deptId = "dept-e", userId = "user-e")
        public Map<String, Object> call() {
            return Map.of();
        }
    }

    static class DefaultModelService {
        @AiMetered(feature = "interpret", deptId = "dept-d", userId = "user-d")
        public Map<String, Object> call() {
            return Map.of("promptTokens", 1000, "completionTokens", 0);
        }
    }

    @Test
    void readsTokensFromPojoGetters() {
        PojoService service = proxy(new PojoService());

        TokenResult result = service.call();

        assertThat(result.getPromptTokens()).isEqualTo(400);
        UsageReportRequest req = captureReport();
        assertThat(req.getPromptTokens()).isEqualTo(400);
        assertThat(req.getCompletionTokens()).isEqualTo(200);
        // 400×0.0175/1000 + 200×0.07/1000 = 0.007 + 0.014
        assertThat(req.getCost()).isEqualByComparingTo("0.021000");
    }

    @Test
    void readsTokensFromCustomMapFieldNames() {
        Map<String, Object> result = proxy(new CustomFieldService()).call();

        assertThat(result).containsEntry("answer", "ok");
        UsageReportRequest req = captureReport();
        assertThat(req.getPromptTokens()).isEqualTo(200);
        assertThat(req.getCompletionTokens()).isEqualTo(100);
        // 200×0.0175/1000 + 100×0.07/1000 = 0.0035 + 0.007
        assertThat(req.getCost()).isEqualByComparingTo("0.010500");
    }

    @Test
    void blankAnnotationDeptAndUserFallBackToLoginContext() {
        UserHolder.save(88L, 66L);
        try {
            proxy(new ContextFallbackService()).call();

            UsageReportRequest req = captureReport();
            assertThat(req.getDeptId()).isEqualTo("66");
            assertThat(req.getUserId()).isEqualTo("88");
            assertThat(req.getCost()).isEqualByComparingTo("0.017500");
        } finally {
            UserHolder.remove();
        }
    }

    @Test
    void nullResultWithNoTokenFieldsEstimatesFromArguments() {
        // 15 个字符按 1.5 字符/token 粗估为 10 token；返回 null 不抛异常
        Object result = proxy(new EstimateService()).call("abcdefghijklmno");

        assertThat(result).isNull();
        UsageReportRequest req = captureReport();
        assertThat(req.getPromptTokens()).isZero();
        assertThat(req.getCompletionTokens()).isEqualTo(10);
        assertThat(req.getCost()).isEqualByComparingTo("0.000700");
    }

    @Test
    void emptyResultWithoutTokenFieldsReportsZeroTokensAndZeroCost() {
        proxy(new EmptyMapService()).call();

        UsageReportRequest req = captureReport();
        assertThat(req.getPromptTokens()).isZero();
        assertThat(req.getCompletionTokens()).isZero();
        assertThat(req.getCost()).isEqualByComparingTo("0");
    }

    @Test
    void blankModelUsesDefaultPrice() {
        proxy(new DefaultModelService()).call();

        UsageReportRequest req = captureReport();
        assertThat(req.getModel()).isEqualTo("unknown");
        // 缺省 prompt 价 0.01：1000 token = 0.01
        assertThat(req.getCost()).isEqualByComparingTo("0.010000");
    }

    @Test
    void collectorExceptionIsSwallowedAndBusinessResultReturned() {
        AiUsageCollector brokenCollector = mock(AiUsageCollector.class);
        doThrow(new RuntimeException("collector boom"))
                .when(brokenCollector).record(anyString(), anyString(), anyString(), anyString(), anyInt(), anyInt());
        AspectJProxyFactory factory = new AspectJProxyFactory(new ContextFallbackService());
        factory.addAspect(new AiMeteredAspect(brokenCollector));

        Map<String, Object> result = factory.<ContextFallbackService>getProxy().call();

        assertThat(result).containsEntry("promptTokens", 1000);
        assertThat(UserHolder.getUserId()).isNull();
    }
}

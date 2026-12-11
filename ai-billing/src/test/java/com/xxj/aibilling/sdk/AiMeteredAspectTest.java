package com.xxj.aibilling.sdk;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link AiMeteredAspect} 的行为契约。
 *
 * <p>三条底线：业务方法正常返回；上报恰好一次且 token/金额正确；
 * 上报抛异常绝不影响业务返回值。</p>
 *
 * <p>用 {@code AspectJProxyFactory} 手动织入，避免起整个 Spring 容器。</p>
 */
class AiMeteredAspectTest {

    private static AiBillingProperties properties;

    @BeforeAll
    static void setUpProperties() {
        properties = new AiBillingProperties();
        AiBillingProperties.Price gpt4o = new AiBillingProperties.Price(
                new BigDecimal("0.0175"), new BigDecimal("0.0700"));
        properties.getModels().put("gpt-4o", gpt4o);
    }

    @AfterAll
    static void tearDown() {
        properties = null;
    }

    /** 测试用业务对象：一条带 token 字段的 AI 调用。 */
    static class DemoService {
        @AiMetered(feature = "tcm-qc", model = "gpt-4o", deptId = "dept-1", userId = "user-1")
        public Map<String, Object> check() {
            return Map.of("promptTokens", 1000, "completionTokens", 500, "answer", "ok");
        }

        @AiMetered(feature = "med-qa", model = "gpt-4o", deptId = "dept-1", userId = "user-1")
        public String boom() {
            throw new IllegalStateException("模型服务挂了");
        }
    }

    /** 用真实采集器 + mock 上报服务，验证端到端参数。 */
    private DemoService proxy(IUsageService usageService) {
        AiUsageCollector collector = new AiUsageCollector(usageService, properties);
        AspectJProxyFactory factory = new AspectJProxyFactory(new DemoService());
        factory.addAspect(new AiMeteredAspect(collector));
        return factory.<DemoService>getProxy();
    }

    @Test
    void reportsOnceWithServerSideCost() {
        IUsageService usageService = mock(IUsageService.class);
        when(usageService.report(any())).thenReturn(Result.ok(1L));

        Map<String, Object> result = proxy(usageService).check();

        assertThat(result).containsEntry("answer", "ok");

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService, times(1)).report(captor.capture());
        UsageReportRequest req = captor.getValue();

        assertThat(req.getFeature()).isEqualTo("tcm-qc");
        assertThat(req.getModel()).isEqualTo("gpt-4o");
        assertThat(req.getDeptId()).isEqualTo("dept-1");
        assertThat(req.getUserId()).isEqualTo("user-1");
        assertThat(req.getPromptTokens()).isEqualTo(1000);
        assertThat(req.getCompletionTokens()).isEqualTo(500);
        // 1000/1000*0.0175 + 500/1000*0.07 = 0.0175 + 0.035 = 0.0525
        assertThat(req.getCost()).isEqualByComparingTo("0.052500");
        assertThat(req.getRequestId()).startsWith("tcm-qc:");
    }

    @Test
    void businessExceptionPropagatesButUsageStillRecorded() {
        IUsageService usageService = mock(IUsageService.class);
        when(usageService.report(any())).thenReturn(Result.ok(1L));

        assertThatThrownBy(() -> proxy(usageService).boom())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("模型服务挂了");

        // 模型可能已经跑完并消耗了 token，所以异常路径也要记一笔
        verify(usageService, times(1)).report(any());
    }

    @Test
    void reportFailureNeverBreaksBusiness() {
        IUsageService usageService = mock(IUsageService.class);
        when(usageService.report(any())).thenThrow(new RuntimeException("库连不上"));

        // 计量失败必须被吞掉，业务返回值不受影响
        assertThat(proxy(usageService).check()).containsEntry("answer", "ok");
    }

    @Test
    void disabledSwitchSkipsReporting() {
        AiBillingProperties off = new AiBillingProperties();
        off.setMeteredEnabled(false);
        IUsageService usageService = mock(IUsageService.class);

        AiUsageCollector collector = new AiUsageCollector(usageService, off);
        AspectJProxyFactory factory = new AspectJProxyFactory(new DemoService());
        factory.addAspect(new AiMeteredAspect(collector));

        factory.<DemoService>getProxy().check();
        verify(usageService, never()).report(any());
    }

    @Test
    void estimatesTokensWhenResultHasNoTokenFields() {
        IUsageService usageService = mock(IUsageService.class);
        when(usageService.report(any())).thenReturn(Result.ok(1L));

        AiUsageCollector collector = new AiUsageCollector(usageService, properties);
        AspectJProxyFactory factory = new AspectJProxyFactory(new NoTokenService());
        factory.addAspect(new AiMeteredAspect(collector));
        factory.<NoTokenService>getProxy().call("这是一段没有 token 字段的返回内容");

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        // 没有 token 字段时按字符数粗估（入参 + 返回值），只要得到正数即可；
        // 具体数值依赖中文字符串长度，不在契约里，故只断言区间而非精确值。
        assertThat(captor.getValue().getCompletionTokens()).isBetween(1, 100);
    }

    static class NoTokenService {
        private final AtomicInteger counter = new AtomicInteger();

        @AiMetered(feature = "interpret", model = "qwen-max", deptId = "d", userId = "u")
        public String call(String input) {
            counter.incrementAndGet();
            return input;
        }
    }
}
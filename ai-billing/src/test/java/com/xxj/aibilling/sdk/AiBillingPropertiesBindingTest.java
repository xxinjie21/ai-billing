package com.xxj.aibilling.sdk;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 yml 里的模型单价**真的**被 Spring 绑定到 Map 上。
 *
 * <p>为什么单独测：手写单测用 {@code properties.getModels().put(...)} 只能证明算法对，
 * 证明不了配置生效。之前联调时 cost 走了 default 价（0.025 而非 0.0525），
 * 就是带连字符的 Map key 没绑上——这种 bug 只有 Spring 上下文测试能抓到。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class AiBillingPropertiesBindingTest {

    @Autowired
    private AiBillingProperties properties;

    @Test
    void modelPricesFromYamlAreBound() {
        // gpt-4o 用方括号 key 声明，必须能精确取到
        assertThat(properties.priceOf("gpt-4o").getPrompt()).isEqualByComparingTo("0.0175");
        assertThat(properties.priceOf("gpt-4o").getCompletion()).isEqualByComparingTo("0.0700");

        // 带版本后缀自动归到基础模型
        assertThat(properties.priceOf("gpt-4o-2024-08-06").getPrompt())
                .isEqualByComparingTo("0.0175");

        // 未配置的模型走兜底价
        assertThat(properties.priceOf("some-unknown-model").getPrompt())
                .isEqualByComparingTo("0.0100");

        // 端到端金额：1000 prompt × 0.0175/1000 + 500 completion × 0.07/1000 = 0.0525
        BigDecimal cost = properties.costOf("gpt-4o", 1000, 500);
        assertThat(cost).isEqualByComparingTo("0.052500");
    }
}

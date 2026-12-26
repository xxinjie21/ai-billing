package com.xxj.aibilling.sdk;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置的纯单测：模型查找顺序、缺省价、BigDecimal 精度与舍入、负数/大数边界。
 */
class AiBillingPropertiesPricingTest {

    private AiBillingProperties properties;
    private AiBillingProperties.Price gpt4o;

    @BeforeEach
    void setUp() {
        properties = new AiBillingProperties();
        gpt4o = new AiBillingProperties.Price(new BigDecimal("0.0175"), new BigDecimal("0.0700"));
        properties.getModels().put("gpt-4o", gpt4o);
    }

    private AiBillingProperties.Price price(String prompt, String completion) {
        return new AiBillingProperties.Price(new BigDecimal(prompt), new BigDecimal(completion));
    }

    @Test
    void costUsesPerThousandTokenPricesWithSixDecimalScale() {
        BigDecimal cost = properties.costOf("gpt-4o", 1000, 500);

        assertThat(cost).isEqualByComparingTo("0.052500");
        assertThat(cost.scale()).isEqualTo(6);
    }

    @Test
    void costRoundsEachTokenComponentHalfUpToSixDecimals() {
        // 0.0175 × 1 / 1000 = 0.0000175 → 0.000018；0.07 × 1 / 1000 = 0.000070
        BigDecimal cost = properties.costOf("gpt-4o", 1, 1);
        assertThat(cost).isEqualByComparingTo("0.000088");
        assertThat(cost.scale()).isEqualTo(6);
    }

    @Test
    void costRoundsHalfUpAtExactMidpoint() {
        properties.getModels().put("mid", price("0.0005", "0"));
        properties.getModels().put("below", price("0.0004", "0"));

        assertThat(properties.costOf("mid", 1, 0)).isEqualByComparingTo("0.000001");
        assertThat(properties.costOf("below", 1, 0)).isEqualByComparingTo("0.000000");
    }

    @Test
    void costNeverNullForZeroTokensOrBlankModel() {
        BigDecimal zeroTokens = properties.costOf("gpt-4o", 0, 0);
        assertThat(zeroTokens).isNotNull();
        assertThat(zeroTokens).isEqualByComparingTo("0");
        assertThat(zeroTokens.scale()).isEqualTo(6);

        BigDecimal blankModel = properties.costOf(null, 1000, 1000);
        // 缺省价：prompt 0.01 + completion 0.03
        assertThat(blankModel).isEqualByComparingTo("0.04");
    }

    @Test
    void negativeTokensAreClampedToZero() {
        BigDecimal cost = properties.costOf("gpt-4o", -100, -50);

        assertThat(cost).isEqualByComparingTo("0");
        assertThat(cost.scale()).isEqualTo(6);
    }

    @Test
    void largeTokenCountsDoNotOverflow() {
        BigDecimal cost = properties.costOf("gpt-4o", 2_000_000_000, 0);

        assertThat(cost).isEqualByComparingTo("35000");
    }

    @Test
    void defaultPriceIsUsedForUnknownOrBlankModel() {
        assertThat(properties.priceOf("unknown-model")).isSameAs(properties.getDefaultPrice());
        assertThat(properties.priceOf("   ")).isSameAs(properties.getDefaultPrice());
        assertThat(properties.priceOf(null)).isSameAs(properties.getDefaultPrice());
    }

    @Test
    void customDefaultPriceIsHonored() {
        properties.setDefaultPrice(price("0.0020", "0.0040"));

        assertThat(properties.costOf("some-other-model", 1000, 500)).isEqualByComparingTo("0.004");
    }

    @Test
    void normalizedKeyMatchesHyphenatedOrUppercaseModel() {
        // Spring 绑定会去掉 key 里的连字符；查找侧做同样归一化再比较
        AiBillingProperties bound = new AiBillingProperties();
        AiBillingProperties.Price boundPrice = price("0.001", "0.002");
        bound.getModels().put("gpt4o", boundPrice);

        assertThat(bound.priceOf("gpt-4o")).isSameAs(boundPrice);
        assertThat(bound.priceOf("GPT_4O")).isSameAs(boundPrice);
        // 带版本后缀的模型走前缀匹配，此时 key 需是完整模型名
        bound.getModels().put("gpt4o", boundPrice);
    }

    @Test
    void exactModelKeyWinsOverPrefix() {
        properties.getModels().put("gpt-4o-mini", price("0.0005", "0.0020"));

        assertThat(properties.priceOf("gpt-4o-mini").getPrompt()).isEqualByComparingTo("0.0005");
        assertThat(properties.priceOf("gpt-4o").getPrompt()).isEqualByComparingTo("0.0175");
    }

    @Test
    void prefixMatchPrefersLongestConfiguredModelKey() {
        // 同时配置父模型与子模型时，带版本后缀的子模型不能误用父模型单价
        properties.getModels().put("gpt-4o-mini", price("0.0005", "0.0020"));

        assertThat(properties.priceOf("gpt-4o-mini-2024-07-18").getPrompt()).isEqualByComparingTo("0.0005");
        assertThat(properties.priceOf("gpt-4o-2024-08-06").getPrompt()).isEqualByComparingTo("0.0175");
    }

    @Test
    void nullPriceFieldsReadAsZero() {
        AiBillingProperties.Price empty = new AiBillingProperties.Price(null, null);

        assertThat(empty.getPrompt()).isEqualByComparingTo("0");
        assertThat(empty.getCompletion()).isEqualByComparingTo("0");
    }

    @Test
    void setterNullPriceFieldsStillReadAsZero() {
        AiBillingProperties.Price p = new AiBillingProperties.Price();
        p.setPrompt(null);
        p.setCompletion(null);

        assertThat(p.getPrompt()).isEqualByComparingTo("0");
        assertThat(p.getCompletion()).isEqualByComparingTo("0");
        assertThat(properties.costOf("default-empty", 0, 0)).isEqualByComparingTo("0");
    }
}

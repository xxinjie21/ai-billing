package com.xxj.aibilling.sdk;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 计价配置（前缀 {@code ai.billing}）。
 *
 * <p>为什么服务端算金额：调用方自报 cost 不可信（写错、漏算、甚至故意少报）。
 * 调用方只上报 token 数，金额由本类按「模型 × 输入/输出单价」算出，
 * 单价以 yml 维护，改价不用改代码。</p>
 *
 * <p>单价单位：**每 1000 token 的元价**（与各家 API 报价口径一致）。</p>
 */
@Component
@ConfigurationProperties(prefix = "ai.billing")
public class AiBillingProperties {

    /** SDK 切面总开关；关掉后 @AiMetered 只透传不采集。 */
    private boolean meteredEnabled = true;

    /** 缺省单价（模型不在 models 里时兜底）。 */
    private Price defaultPrice = new Price(new BigDecimal("0.01"), new BigDecimal("0.03"));

    /** 按模型名配置的单价。 */
    private Map<String, Price> models = new LinkedHashMap<>();

    /** 取某模型的单价：精确 → 去分隔符归一化 → 前缀 → 兜底。 */
    public Price priceOf(String model) {
        if (model == null || model.isBlank()) {
            return defaultPrice;
        }
        Price exact = models.get(model);
        if (exact != null) {
            return exact;
        }
        // Spring Boot 绑定 Map<String, POJO> 时会把 key 里的连字符去掉（gpt-4o -> gpt4o），
        // 所以先做一次「只保留字母数字」的归一化匹配，再退回前缀匹配。
        String normalized = model.replaceAll("[^A-Za-z0-9]", "").toLowerCase();
        for (Map.Entry<String, Price> entry : models.entrySet()) {
            if (entry.getKey().replaceAll("[^A-Za-z0-9]", "").equalsIgnoreCase(normalized)) {
                return entry.getValue();
            }
        }
        // 版本后缀（gpt-4o-2024-08-06）按前缀归到对应模型，取最长匹配的 key，
        // 避免同时配置 gpt-4o 与 gpt-4o-mini 时，子模型误用先出现的父模型单价
        Price prefixMatch = null;
        int longestKeyLength = -1;
        for (Map.Entry<String, Price> entry : models.entrySet()) {
            String key = entry.getKey();
            if (key != null && model.startsWith(key) && key.length() > longestKeyLength) {
                longestKeyLength = key.length();
                prefixMatch = entry.getValue();
            }
        }
        return prefixMatch != null ? prefixMatch : defaultPrice;
    }

    /**
     * 按 token 数计算金额（DECIMAL(18,6) 精度，四舍五入）。
     *
     * @param model     模型名，可空（走兜底价）
     * @param promptTokens 输入 token 数
     * @param completionTokens 输出 token 数
     * @return 金额，永不 null
     */
    public BigDecimal costOf(String model, int promptTokens, int completionTokens) {
        Price price = priceOf(model);
        BigDecimal promptCost = price.getPrompt()
                .multiply(BigDecimal.valueOf(Math.max(promptTokens, 0)))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        BigDecimal completionCost = price.getCompletion()
                .multiply(BigDecimal.valueOf(Math.max(completionTokens, 0)))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        return promptCost.add(completionCost);
    }

    public boolean isMeteredEnabled() { return meteredEnabled; }
    public void setMeteredEnabled(boolean meteredEnabled) { this.meteredEnabled = meteredEnabled; }
    public Price getDefaultPrice() { return defaultPrice; }
    public void setDefaultPrice(Price defaultPrice) { this.defaultPrice = defaultPrice; }
    public Map<String, Price> getModels() { return models; }
    public void setModels(Map<String, Price> models) { this.models = models; }

    /** 一组单价：输入（prompt）与输出（completion）。 */
    public static class Price {
        private BigDecimal prompt = BigDecimal.ZERO;
        private BigDecimal completion = BigDecimal.ZERO;

        public Price() {
        }

        public Price(BigDecimal prompt, BigDecimal completion) {
            this.prompt = prompt;
            this.completion = completion;
        }

        public BigDecimal getPrompt() { return prompt == null ? BigDecimal.ZERO : prompt; }
        public void setPrompt(BigDecimal prompt) { this.prompt = prompt; }
        public BigDecimal getCompletion() { return completion == null ? BigDecimal.ZERO : completion; }
        public void setCompletion(BigDecimal completion) { this.completion = completion; }
    }
}
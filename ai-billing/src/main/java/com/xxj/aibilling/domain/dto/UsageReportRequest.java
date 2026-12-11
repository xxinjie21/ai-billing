package com.xxj.aibilling.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * AI 用量上报请求参数。
 * 同一 request_id 只允许上报一次，依靠 ai_usage.uk_usage_request 唯一索引实现幂等。
 */
public class UsageReportRequest {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    @NotBlank(message = "deptId 不能为空")
    private String deptId;

    @NotBlank(message = "userId 不能为空")
    private String userId;

    @NotBlank(message = "feature 不能为空")
    private String feature;

    @NotBlank(message = "model 不能为空")
    private String model;

    @NotNull(message = "promptTokens 不能为空")
    @PositiveOrZero(message = "promptTokens 不能小于 0")
    private Integer promptTokens;

    @NotNull(message = "completionTokens 不能为空")
    @PositiveOrZero(message = "completionTokens 不能小于 0")
    private Integer completionTokens;

    /**
     * 调用成本。**可空**：为空时服务端按「模型单价 × token」计算，
     * 避免调用方自报金额不可信；显式传入时以传入值为准（兼容旧调用方）。
     */
    @DecimalMin(value = "0.0", inclusive = true, message = "cost 不能小于 0")
    private BigDecimal cost;

    // getters / setters
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getDeptId() { return deptId; }
    public void setDeptId(String deptId) { this.deptId = deptId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getFeature() { return feature; }
    public void setFeature(String feature) { this.feature = feature; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public Integer getPromptTokens() { return promptTokens; }
    public void setPromptTokens(Integer promptTokens) { this.promptTokens = promptTokens; }
    public Integer getCompletionTokens() { return completionTokens; }
    public void setCompletionTokens(Integer completionTokens) { this.completionTokens = completionTokens; }
    public BigDecimal getCost() { return cost; }
    public void setCost(BigDecimal cost) { this.cost = cost; }
}

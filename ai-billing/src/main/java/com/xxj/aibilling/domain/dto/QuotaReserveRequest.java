package com.xxj.aibilling.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * 额度预扣请求参数。
 * reserve 阶段：在 ai_quota 上执行条件 UPDATE（used + amount <= total），
 * 影响行数 = 1 才算成功，否则返回「额度不足」。
 */
public class QuotaReserveRequest {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    @NotBlank(message = "scopeType 不能为空")
    private String scopeType;

    @NotBlank(message = "scopeId 不能为空")
    private String scopeId;

    @NotBlank(message = "period 不能为空")
    private String period;

    @NotNull(message = "amount 不能为空")
    @Positive(message = "amount 必须大于 0")
    @DecimalMin(value = "0.0", inclusive = false, message = "amount 必须大于 0")
    private BigDecimal amount;

    // getters / setters
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getScopeType() { return scopeType; }
    public void setScopeType(String scopeType) { this.scopeType = scopeType; }
    public String getScopeId() { return scopeId; }
    public void setScopeId(String scopeId) { this.scopeId = scopeId; }
    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
}

package com.xxj.aibilling.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 额度释放请求参数。
 * release 阶段：把预扣的额度归还，used 减少，写 release 流水，幂等。
 * 需带 scope 信息以定位对应的 ai_quota 行（文档中简化为仅 requestId，实际需定位额度行）。
 */
public class QuotaReleaseRequest {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    @NotBlank(message = "scopeType 不能为空")
    private String scopeType;

    @NotBlank(message = "scopeId 不能为空")
    private String scopeId;

    @NotBlank(message = "period 不能为空")
    private String period;

    // getters / setters
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getScopeType() { return scopeType; }
    public void setScopeType(String scopeType) { this.scopeType = scopeType; }
    public String getScopeId() { return scopeId; }
    public void setScopeId(String scopeId) { this.scopeId = scopeId; }
    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }
}

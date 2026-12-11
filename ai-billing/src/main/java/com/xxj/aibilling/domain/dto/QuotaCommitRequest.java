package com.xxj.aibilling.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 额度提交请求参数。
 * commit 阶段：把预扣的额度转为正式消耗，写 commit 流水，幂等。
 */
public class QuotaCommitRequest {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    // getters / setters
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
}

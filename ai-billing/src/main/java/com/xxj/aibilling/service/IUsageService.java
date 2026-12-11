package com.xxj.aibilling.service;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.UsageReportRequest;

/**
 * AI 用量上报服务接口。
 * 上报接口供内部调用方（tcm / med-qa 等）上传 AI 调用明细，
 * 同一 request_id 只允许上报一次，成本只累加一次。
 */
public interface IUsageService {

    /**
     * 上报 AI 调用用量。
     * 幂等：直接 INSERT ai_usage，靠 uk_usage_request 唯一索引；
     * 同一事务内 upsert ai_usage_daily 日聚合。
     *
     * @param req 上报请求
     * @return 成功返回已插入的 id；重复上报返回失败提示
     */
    Result report(UsageReportRequest req);
}

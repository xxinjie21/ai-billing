package com.xxj.aibilling.service;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.QuotaCommitRequest;
import com.xxj.aibilling.domain.dto.QuotaReleaseRequest;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;

/**
 * AI 额度三段式服务接口。
 * 状态机：reserve → commit | release。
 * reserve 用条件 UPDATE（used + amount <= total），不先查后改，避免超卖。
 */
public interface IQuotaService {

    /**
     * 预扣额度。条件更新 ai_quota.used，影响行数 = 1 才算成功。
     * 成功后写 ai_quota_ledger（change_type=reserve，幂等）。
     */
    Result reserve(QuotaReserveRequest req);

    /**
     * 提交预扣：把 reserve 预占的额度转为正式消耗，写 commit 流水（幂等）。
     */
    Result commit(QuotaCommitRequest req);

    /**
     * 释放预扣：used 减去对应金额，写 release 流水（幂等）。
     */
    Result release(QuotaReleaseRequest req);

    /**
     * 查询额度列表，可按 scopeType / period 过滤（管理页展示用）。
     */
    Result list(String scopeType, String period);
}

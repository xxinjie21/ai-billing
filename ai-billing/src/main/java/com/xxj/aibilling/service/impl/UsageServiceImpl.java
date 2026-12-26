package com.xxj.aibilling.service.impl;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.domain.po.AiUsage;
import com.xxj.aibilling.mapper.AiUsageDailyMapper;
import com.xxj.aibilling.mapper.AiUsageMapper;
import com.xxj.aibilling.sdk.AiBillingProperties;
import com.xxj.aibilling.service.IUsageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * AI 用量上报服务实现。
 * 幂等策略：直接 INSERT ai_usage，靠 uk_usage_request 唯一索引拦截重复；
 * 捕获 DuplicateKeyException 返回「已存在」——不要先查后写，并发下先查后写会重复计费。
 * 明细与日聚合在同一事务内落库，保证对账零误差。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UsageServiceImpl implements IUsageService {

    private final AiUsageMapper aiUsageMapper;
    private final AiUsageDailyMapper aiUsageDailyMapper;
    private final AiBillingProperties billingProperties;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result report(UsageReportRequest req) {
        // 金额口径：调用方显式传了就用传的（兼容旧接入）；没传则由服务端按
        // 「模型单价 × token」计算，避免调用方自报金额不可信。
        BigDecimal cost = req.getCost() != null
                ? req.getCost()
                : billingProperties.costOf(req.getModel(), req.getPromptTokens(), req.getCompletionTokens());

        AiUsage usage = new AiUsage();
        usage.setRequestId(req.getRequestId());
        usage.setDeptId(req.getDeptId());
        usage.setUserId(req.getUserId());
        usage.setFeature(req.getFeature());
        usage.setModel(req.getModel());
        usage.setPromptTokens(req.getPromptTokens());
        usage.setCompletionTokens(req.getCompletionTokens());
        usage.setCost(cost);
        usage.setCreatedAt(LocalDateTime.now());

        try {
            aiUsageMapper.insert(usage);
        } catch (DuplicateKeyException e) {
            // 同一 request_id 已上报：成本只累加一次，直接返回
            log.warn("重复上报 AI 用量，requestId={}，忽略", req.getRequestId());
            return Result.fail("该请求已上报，requestId=" + req.getRequestId());
        }

        // upsert 日聚合：calls+1、tokens 累加、cost 累加（uk_daily 唯一索引保证行唯一）
        // 两个 token 数都是 int，先提升为 long 再相加，避免总数超过 int 上限时溢出
        Long tokens = Long.valueOf((long) req.getPromptTokens() + req.getCompletionTokens());
        aiUsageDailyMapper.upsertDaily(LocalDate.now(), req.getDeptId(), req.getFeature(), tokens, cost);

        log.info("AI 用量上报成功，requestId={}，id={}，cost={}", req.getRequestId(), usage.getId(), cost);
        return Result.ok(usage.getId());
    }
}

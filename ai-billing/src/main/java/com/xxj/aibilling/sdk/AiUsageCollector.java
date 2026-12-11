package com.xxj.aibilling.sdk;

import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * AI 用量采集器：切面把「一次模型调用」翻译成 {@link UsageReportRequest} 并交给上报服务。
 *
 * <p>为什么单独拆一层：切面只负责拦截与取 token，采集器负责拼请求、算金额、
 * 生成幂等 key。这样切面本体薄，逻辑可单测（不需要 AOP 代理）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiUsageCollector {

    private final IUsageService usageService;
    private final AiBillingProperties properties;

    /**
     * 采集一次调用。异步执行，失败只记日志——计量失败不允许影响业务。
     *
     * @param feature 功能标识
     * @param model   模型名
     * @param deptId  科室
     * @param userId  用户
     * @param promptTokens 输入 token
     * @param completionTokens 输出 token
     */
    @Async("aiUsageExecutor")
    public void record(String feature, String model, String deptId, String userId,
                       int promptTokens, int completionTokens) {
        if (!properties.isMeteredEnabled()) {
            return;
        }
        try {
            UsageReportRequest req = new UsageReportRequest();
            // requestId 由「功能 + 时间戳 + 随机串」组成：切面无法从业务侧拿到稳定 id，
            // 但一次拦截就是一次独立调用，因此每次生成新 key，天然不会与旧数据冲突。
            req.setRequestId(feature + ":" + System.currentTimeMillis() + ":" + UUID.randomUUID());
            req.setFeature(feature);
            req.setModel(model == null || model.isBlank() ? "unknown" : model);
            req.setDeptId(deptId == null || deptId.isBlank() ? "unknown-dept" : deptId);
            req.setUserId(userId == null || userId.isBlank() ? "unknown-user" : userId);
            req.setPromptTokens(Math.max(promptTokens, 0));
            req.setCompletionTokens(Math.max(completionTokens, 0));
            // 金额由服务端按单价算，调用方不自报
            BigDecimal cost = properties.costOf(req.getModel(), req.getPromptTokens(), req.getCompletionTokens());
            req.setCost(cost);

            usageService.report(req);
            log.debug("[AI 用量] 已上报 feature={} model={} tokens={}+{} cost={}",
                    feature, req.getModel(), req.getPromptTokens(), req.getCompletionTokens(), cost);
        } catch (Exception e) {
            // 旁路计量：任何异常都不能冒泡到业务调用方
            log.warn("[AI 用量] 上报失败（不影响业务）：feature={} model={} 原因={}", feature, model, e.toString());
        }
    }
}
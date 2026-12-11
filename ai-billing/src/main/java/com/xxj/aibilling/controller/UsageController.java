package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 用量上报控制器。
 * 实际暴露路径为 /api/usage/report（ApiPrefixFilter 统一补 /api 前缀）。
 * 幂等：同一 requestId 只允许上报一次，成本只累加一次。
 */
@Tag(name = "AI 用量上报")
@RestController
@RequestMapping("/usage")
@RequiredArgsConstructor
public class UsageController {

    private final IUsageService usageService;

    @Operation(summary = "上报 AI 调用用量（幂等）")
    @PostMapping("/report")
    public Result report(@Valid @RequestBody UsageReportRequest req) {
        return usageService.report(req);
    }
}

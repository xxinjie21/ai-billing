package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.service.IStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 用量统计控制器。
 * 实际暴露路径为 /api/stats/usage（ApiPrefixFilter 统一补 /api 前缀）。
 * 只读 ai_usage_daily 日聚合表，不扫描明细表。
 */
@Tag(name = "AI 用量统计")
@RestController
@RequestMapping("/stats")
@RequiredArgsConstructor
public class StatsController {

    private final IStatsService statsService;

    @Operation(summary = "查询用量统计")
    @Parameter(name = "groupBy", description = "分组维度：day / dept / feature", required = true)
    @GetMapping("/usage")
    public Result stats(@RequestParam String groupBy) {
        return statsService.stats(groupBy);
    }
}

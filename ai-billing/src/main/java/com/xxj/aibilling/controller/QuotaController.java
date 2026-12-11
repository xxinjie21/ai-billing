package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.QuotaCommitRequest;
import com.xxj.aibilling.domain.dto.QuotaReleaseRequest;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;
import com.xxj.aibilling.service.IQuotaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 额度三段式控制器。
 * 实际暴露路径为 /api/quota/reserve | commit | release（ApiPrefixFilter 统一补 /api 前缀）。
 * 状态机：reserve → commit | release，每段均幂等。
 */
@Tag(name = "AI 额度三段式")
@RestController
@RequestMapping("/quota")
@RequiredArgsConstructor
public class QuotaController {

    private final IQuotaService quotaService;

    @Operation(summary = "预扣额度（条件 UPDATE，不超卖）")
    @PostMapping("/reserve")
    public Result reserve(@Valid @RequestBody QuotaReserveRequest req) {
        return quotaService.reserve(req);
    }

    @Operation(summary = "提交预扣：把预占额度转为正式消耗（幂等）")
    @PostMapping("/commit")
    public Result commit(@Valid @RequestBody QuotaCommitRequest req) {
        return quotaService.commit(req);
    }

    @Operation(summary = "释放预扣额度，used 恢复（幂等）")
    @PostMapping("/release")
    public Result release(@Valid @RequestBody QuotaReleaseRequest req) {
        return quotaService.release(req);
    }

    @Operation(summary = "查询额度列表")
    @GetMapping("/list")
    public Result list(@RequestParam(required = false) String scopeType,
                       @RequestParam(required = false) String period) {
        return quotaService.list(scopeType, period);
    }
}

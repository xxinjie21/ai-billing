package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计控制器（精简版）。
 * 原 auditSettle 依赖结算域（Settle/ISettleService），随保险域删除已移除。
 * 保留本类作为审计模块入口，后续可基于 operation_log 表扩展审计查询。
 */
@RestController
@RequestMapping("/audit")
public class AuditController {

    // 审计状态/健康检查，不依赖任何已删除的业务表
    @GetMapping("/ping")
    public Result ping() {
        return Result.ok("audit module ready");
    }
}

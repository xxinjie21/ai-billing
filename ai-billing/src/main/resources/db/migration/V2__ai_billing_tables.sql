-- V2：新增 AI 用量与成本治理的 5 张表。
-- ai_usage：AI 调用明细（幂等键 request_id，禁止重复上报）
-- ai_quota：按 scope+周期 的额度总额与已用量（乐观锁 version）
-- ai_quota_ledger：额度流水（reserve/commit/release/adjust，幂等键 request_id+change_type）
-- ai_usage_daily：日聚合（看板只读它，避免扫明细）
-- alert_log：告警记录

-- AI 用量明细
CREATE TABLE IF NOT EXISTS `ai_usage` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `request_id` VARCHAR(64) NOT NULL COMMENT '上报请求唯一标识，幂等键',
    `dept_id` VARCHAR(64) NOT NULL COMMENT '科室 ID',
    `user_id` VARCHAR(64) NOT NULL COMMENT '用户 ID',
    `feature` VARCHAR(64) NOT NULL COMMENT '功能：tcm-qc / med-qa / interpret 等',
    `model` VARCHAR(64) NOT NULL COMMENT '模型名称',
    `prompt_tokens` INT NOT NULL COMMENT '提示词 token 数',
    `completion_tokens` INT NOT NULL COMMENT '生成 token 数',
    `cost` DECIMAL(18,6) NOT NULL COMMENT '调用成本，禁止使用 double',
    `created_at` DATETIME(3) NOT NULL COMMENT '调用时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_usage_request` (`request_id`),
    KEY `idx_usage_dept_time` (`dept_id`, `created_at`),
    KEY `idx_usage_feature_time` (`feature`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 用量明细表';

-- 额度（按 scope + 周期）
CREATE TABLE IF NOT EXISTS `ai_quota` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `scope_type` VARCHAR(16) NOT NULL COMMENT '额度范围类型：dept / user',
    `scope_id` VARCHAR(64) NOT NULL COMMENT '额度范围 ID（科室 ID 或用户 ID）',
    `period` VARCHAR(16) NOT NULL COMMENT '周期：2026-12 / 2026-12-11',
    `total` DECIMAL(18,6) NOT NULL COMMENT '额度总额',
    `used` DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '已用额度',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_quota_scope` (`scope_type`, `scope_id`, `period`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 额度表';

-- 额度流水（每次 reserve/commit/release 一行）
CREATE TABLE IF NOT EXISTS `ai_quota_ledger` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `request_id` VARCHAR(64) NOT NULL COMMENT '关联请求 ID',
    `change_type` VARCHAR(16) NOT NULL COMMENT '变更类型：reserve / commit / release / adjust',
    `amount` DECIMAL(18,6) NOT NULL COMMENT '变更金额',
    `created_at` DATETIME(3) NOT NULL COMMENT '变更时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ledger_request_type` (`request_id`, `change_type`),
    KEY `idx_ledger_time` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 额度流水表';

-- 日聚合（看板只读它，避免扫明细）
CREATE TABLE IF NOT EXISTS `ai_usage_daily` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `stat_date` DATE NOT NULL COMMENT '统计日期',
    `dept_id` VARCHAR(64) NOT NULL COMMENT '科室 ID',
    `feature` VARCHAR(64) NOT NULL COMMENT '功能',
    `calls` INT NOT NULL DEFAULT 0 COMMENT '调用次数',
    `tokens` BIGINT NOT NULL DEFAULT 0 COMMENT '总 token 数',
    `cost` DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '总成本',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_daily` (`stat_date`, `dept_id`, `feature`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 用量日聚合表';

-- 告警记录
CREATE TABLE IF NOT EXISTS `alert_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `rule_id` VARCHAR(64) NOT NULL COMMENT '告警规则 ID',
    `scope` VARCHAR(128) NOT NULL COMMENT '告警范围（如 dept:1001 或 user:2002）',
    `triggered_at` DATETIME(3) NOT NULL COMMENT '触发时间',
    `threshold` DECIMAL(18,6) NOT NULL COMMENT '告警阈值',
    PRIMARY KEY (`id`),
    KEY `idx_alert_time` (`triggered_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='告警记录表';

-- ai-billing 建表参考脚本（不使用 Flyway，由运维/测试手动执行或集成到镜像初始化）。
-- 库：ai_billing
-- 内容：3 张保留的基础设施表 + 5 张 AI 治理表。

-- ============================================================
-- 第一部分：基础设施表（阶段 2 保留）
-- ============================================================

CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，用户 ID',
    `password` VARCHAR(64) NOT NULL COMMENT '登录密码(BCrypt加密)',
    `name` VARCHAR(32) NOT NULL COMMENT '姓名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `id_card` VARCHAR(18) DEFAULT NULL COMMENT '身份证号 (仅患者使用，唯一)',
    `hospital_id` BIGINT DEFAULT NULL COMMENT '所属医院 ID(仅医院账号使用)',
    `role` TINYINT NOT NULL DEFAULT 1 COMMENT '角色：1-患者 2-医院 3-医保局 4-管理员',
    `insurance_type` TINYINT DEFAULT NULL COMMENT '参保类型：1-职工 2-居民(仅患者)',
    `insurance_no` VARCHAR(32) DEFAULT NULL COMMENT '医保个人编号(仅患者)',
    `insurance_city` VARCHAR(32) DEFAULT NULL COMMENT '参保地(仅患者)',
    `personal_account_balance` DECIMAL(12,2) DEFAULT 0.00 COMMENT '医保个人账户余额',
    `medical_assistance` TINYINT DEFAULT 0 COMMENT '医疗救助标记：0-否 1-是',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_id_card` (`id_card`),
    KEY `idx_user_role` (`role`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表：患者/医院/医保局/管理员';

CREATE TABLE IF NOT EXISTS `operation_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id` BIGINT DEFAULT NULL COMMENT '操作用户ID',
    `operation` VARCHAR(128) NOT NULL COMMENT '操作描述',
    `method` VARCHAR(256) DEFAULT NULL COMMENT '请求方法',
    `params` TEXT DEFAULT NULL COMMENT '请求参数',
    `result` VARCHAR(512) DEFAULT NULL COMMENT '执行结果摘要',
    `duration_ms` BIGINT DEFAULT NULL COMMENT '耗时(毫秒)',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_op_user` (`user_id`),
    KEY `idx_op_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志表';

CREATE TABLE IF NOT EXISTS `mq_outbox` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_id` VARCHAR(64) NOT NULL COMMENT '消息ID(UUID)',
    `exchange` VARCHAR(64) NOT NULL COMMENT '交换机名称',
    `routing_key` VARCHAR(64) NOT NULL COMMENT '路由键',
    `payload` TEXT NOT NULL COMMENT '消息体JSON',
    `status` TINYINT DEFAULT 0 COMMENT '状态：0-待发送 1-已发送 2-发送失败',
    `retry_count` INT DEFAULT 0 COMMENT '重试次数',
    `error_msg` VARCHAR(500) DEFAULT NULL COMMENT '失败原因',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_message_id` (`message_id`),
    KEY `idx_status_retry` (`status`, `retry_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ事务消息表';

-- ============================================================
-- 第二部分：AI 治理表（阶段 3-5）
-- ============================================================

-- AI 用量明细：request_id 为幂等键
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

-- 额度：按 scope_type + scope_id + period 唯一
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

-- 额度流水：每次 reserve/commit/release 一行，(request_id, change_type) 唯一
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

-- 日聚合：看板只读它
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

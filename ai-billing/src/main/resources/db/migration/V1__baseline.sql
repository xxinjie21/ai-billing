-- V1 基线：仅保留 3 张基础设施表（user / operation_log / mq_outbox）。
-- 原 int.sql 中的 24 张保险业务表已随阶段 2 一并删除。
-- 基线不含测试数据，不含对已删除表的外键约束。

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

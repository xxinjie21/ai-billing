-- ai-billing 演示数据（开发/演示环境专用）
--
-- 前置：先执行 ai_billing_schema.sql 建表。
-- 作用：插入一个管理员账号与三条额度，让前端三页立刻有数据可看。
--
-- 管理员密码：admin123（BCrypt）。上线前必须删掉本脚本的数据。

USE ai_billing;

-- 管理员（role=4）。手机号 13900000000 / 密码 admin123
INSERT INTO `user` (`password`, `name`, `phone`, `id_card`, `role`, `create_time`)
VALUES ('$2a$10$7EqJtq98hPqEX7fNZaFWoO5Z8SQjT6WDlxDXYcVnxD4bLQZ9FyqDu',
        '演示管理员', '13900000000', NULL, 4, NOW())
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`);

-- 额度假数据：两个科室 + 一个月度、一个日度
INSERT INTO `ai_quota` (`scope_type`, `scope_id`, `period`, `total`, `used`, `version`) VALUES
('dept', 'dept-1001', '2026-12', 1000.000000,  620.500000, 3),
('dept', 'dept-1002', '2026-12',  500.000000,   80.000000, 1),
('user', 'user-2002', '2026-12-11', 20.000000,  18.500000, 2)
ON DUPLICATE KEY UPDATE `total` = VALUES(`total`), `used` = VALUES(`used`);

-- 日聚合演示数据：让看板（groupBy=day/dept/feature）有内容
INSERT INTO `ai_usage_daily` (`stat_date`, `dept_id`, `feature`, `calls`, `tokens`, `cost`) VALUES
(CURDATE() - INTERVAL 2 DAY, 'dept-1001', 'tcm-qc',    120, 480000,  86.400000),
(CURDATE() - INTERVAL 2 DAY, 'dept-1001', 'med-qa',     64, 256000,  41.600000),
(CURDATE() - INTERVAL 1 DAY, 'dept-1001', 'tcm-qc',    180, 720000, 129.600000),
(CURDATE() - INTERVAL 1 DAY, 'dept-1002', 'interpret',  40, 160000,  28.000000),
(CURDATE(),                  'dept-1001', 'tcm-qc',     96, 384000,  69.120000),
(CURDATE(),                  'dept-1002', 'med-qa',     22,  88000,  15.400000)
ON DUPLICATE KEY UPDATE
  `calls` = VALUES(`calls`), `tokens` = VALUES(`tokens`), `cost` = VALUES(`cost`);

-- 一些明细，便于验证「日聚合 = 明细求和」
INSERT INTO `ai_usage` (`request_id`, `dept_id`, `user_id`, `feature`, `model`,
                        `prompt_tokens`, `completion_tokens`, `cost`, `created_at`) VALUES
('demo-0001', 'dept-1001', 'user-2001', 'tcm-qc',   'gpt-4o',        800, 200, 0.120000, NOW() - INTERVAL 2 HOUR),
('demo-0002', 'dept-1001', 'user-2001', 'med-qa',   'deepseek-chat', 600, 180, 0.084000, NOW() - INTERVAL 1 HOUR),
('demo-0003', 'dept-1002', 'user-2002', 'interpret', 'qwen-max',    700, 150, 0.095000, NOW() - INTERVAL 30 MINUTE)
ON DUPLICATE KEY UPDATE `cost` = VALUES(`cost`);
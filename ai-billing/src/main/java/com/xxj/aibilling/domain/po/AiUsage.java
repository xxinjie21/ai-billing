package com.xxj.aibilling.domain.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * AI 用量明细表：记录每次 AI 调用的 token 数与成本。
 * request_id 为幂等键，同一请求只允许上报一次，避免重复计费。
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "ai_usage", autoResultMap = true)
public class AiUsage implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 上报请求唯一标识，幂等键，唯一索引 uk_usage_request */
    private String requestId;

    /** 科室 ID */
    @TableField("dept_id")
    private String deptId;

    /** 用户 ID */
    @TableField("user_id")
    private String userId;

    /** 功能：tcm-qc / med-qa / interpret 等 */
    private String feature;

    /** 模型名称 */
    private String model;

    /** 提示词 token 数 */
    @TableField("prompt_tokens")
    private Integer promptTokens;

    /** 生成 token 数 */
    @TableField("completion_tokens")
    private Integer completionTokens;

    /** 调用成本，全链路 BigDecimal，禁止使用 double */
    private BigDecimal cost;

    /** 调用时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

}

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
 * AI 额度流水表：每次 reserve/commit/release/adjust 写一行。
 * (request_id, change_type) 唯一索引 uk_ledger_request_type 防重复。
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "ai_quota_ledger", autoResultMap = true)
public class AiQuotaLedger implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 关联请求 ID */
    @TableField("request_id")
    private String requestId;

    /** 变更类型：reserve / commit / release / adjust */
    @TableField("change_type")
    private String changeType;

    /** 变更金额 */
    private BigDecimal amount;

    /** 变更时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

}

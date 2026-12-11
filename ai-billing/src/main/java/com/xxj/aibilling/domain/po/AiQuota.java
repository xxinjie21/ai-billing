package com.xxj.aibilling.domain.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.math.BigDecimal;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * AI 额度表：按 scope_type + scope_id + period 分配额度。
 * used 采用条件 UPDATE 原子累加，version 为乐观锁，避免超卖。
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "ai_quota", autoResultMap = true)
public class AiQuota implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 额度范围类型：dept / user */
    @TableField("scope_type")
    private String scopeType;

    /** 额度范围 ID（科室 ID 或用户 ID） */
    @TableField("scope_id")
    private String scopeId;

    /** 周期：2026-12 / 2026-12-11 */
    private String period;

    /** 额度总额 */
    private BigDecimal total;

    /** 已用额度 */
    private BigDecimal used;

    /** 乐观锁版本号 */
    private Integer version;

}

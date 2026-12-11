package com.xxj.aibilling.domain.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * AI 用量日聚合表：看板只读本表，避免扫描明细表 ai_usage。
 * (stat_date, dept_id, feature) 唯一索引 uk_daily， upsert 聚合。
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "ai_usage_daily", autoResultMap = true)
public class AiUsageDaily implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 统计日期 */
    @TableField("stat_date")
    private LocalDate statDate;

    /** 科室 ID */
    @TableField("dept_id")
    private String deptId;

    /** 功能 */
    private String feature;

    /** 调用次数 */
    private Integer calls;

    /** 总 token 数 */
    private Long tokens;

    /** 总成本 */
    private BigDecimal cost;

}

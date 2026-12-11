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
 * 告警记录表：记录额度/成本告警触发历史。
 * rule_id 为规则标识，scope 为告警范围（如 dept:1001 / user:2002）。
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "alert_log", autoResultMap = true)
public class AlertLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 告警规则 ID */
    @TableField("rule_id")
    private String ruleId;

    /** 告警范围（如 dept:1001 或 user:2002） */
    private String scope;

    /** 触发时间 */
    @TableField("triggered_at")
    private LocalDateTime triggeredAt;

    /** 告警阈值 */
    private BigDecimal threshold;

}

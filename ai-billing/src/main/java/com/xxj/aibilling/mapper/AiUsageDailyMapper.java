package com.xxj.aibilling.mapper;

import com.xxj.aibilling.domain.po.AiUsageDaily;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * <p>
 * AI 用量日聚合表 Mapper 接口
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
public interface AiUsageDailyMapper extends BaseMapper<AiUsageDaily> {

    /**
     * 日聚合 upsert：调用上报时按（日期、科室、功能）累加 calls/tokens/cost。
     * 依赖 uk_daily 唯一索引，ON DUPLICATE KEY UPDATE 原子累加，避免先查后写的并发问题。
     */
    @Update("""
        INSERT INTO ai_usage_daily (stat_date, dept_id, feature, calls, tokens, cost)
        VALUES (#{statDate}, #{deptId}, #{feature}, 1, #{tokens}, #{cost})
        ON DUPLICATE KEY UPDATE
          calls = calls + 1,
          tokens = tokens + #{tokens},
          cost = cost + #{cost}
        """)
    void upsertDaily(@Param("statDate") LocalDate statDate,
                     @Param("deptId") String deptId,
                     @Param("feature") String feature,
                     @Param("tokens") Long tokens,
                     @Param("cost") BigDecimal cost);
}

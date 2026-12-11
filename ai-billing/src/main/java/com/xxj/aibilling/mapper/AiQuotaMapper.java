package com.xxj.aibilling.mapper;

import com.xxj.aibilling.domain.po.AiQuota;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import java.math.BigDecimal;

/**
 * <p>
 * AI 额度表 Mapper 接口
 * </p>
 *
 * @author xxj
 * @since 2026-12-11
 */
public interface AiQuotaMapper extends BaseMapper<AiQuota> {

    /**
     * 预扣额度：条件更新，不先查后改。
     * 只有 used + amount <= total 时才修改，影响行数 = 1 才算抢到。
     * 依赖 InnoDB 行锁串行化并发请求，保证不超卖。
     *
     * @param id    额度行主键
     * @param amount 预扣金额
     * @return 影响行数（1=成功，0=额度不足）
     */
    @Update("UPDATE ai_quota SET used = used + #{amount}, version = version + 1 WHERE id = #{id} AND used + #{amount} <= total")
    int reserveQuota(@Param("id") Long id, @Param("amount") BigDecimal amount);

    /**
     * 释放预扣额度：used 减少，且保证 used - amount >= 0。
     *
     * @param id    额度行主键
     * @param amount 释放金额
     * @return 影响行数
     */
    @Update("UPDATE ai_quota SET used = used - #{amount}, version = version + 1 WHERE id = #{id} AND used - #{amount} >= 0")
    int releaseQuota(@Param("id") Long id, @Param("amount") BigDecimal amount);
}

package com.xxj.aibilling.service;

import com.xxj.aibilling.common.domain.Result;

/**
 * AI 用量统计服务接口。
 * 只读 ai_usage_daily 日聚合表，不扫描明细表 ai_usage。
 */
public interface IStatsService {

    /**
     * 查询用量统计。
     * groupBy=day：按日期聚合；dept：按科室聚合；feature：按功能聚合。
     */
    Result stats(String groupBy);
}

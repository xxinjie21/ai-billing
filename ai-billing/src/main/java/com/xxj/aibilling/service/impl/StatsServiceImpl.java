package com.xxj.aibilling.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.po.AiUsageDaily;
import com.xxj.aibilling.mapper.AiUsageDailyMapper;
import com.xxj.aibilling.service.IStatsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 用量统计服务实现。
 * 只读 ai_usage_daily 日聚合表，不扫描明细表 ai_usage，保证看板查询性能。
 * 聚合维度由 groupBy 决定：day / dept / feature。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatsServiceImpl implements IStatsService {

    private final AiUsageDailyMapper aiUsageDailyMapper;

    @Override
    public Result stats(String groupBy) {
        String select;
        String groupColumn;
        // groupBy 可能为 null（服务被直接调用时），统一走默认分支返回明确提示
        switch (groupBy == null ? "" : groupBy) {
            case "day":
                select = "stat_date, sum(calls) as calls, sum(tokens) as tokens, sum(cost) as cost";
                groupColumn = "stat_date";
                break;
            case "dept":
                select = "dept_id, sum(calls) as calls, sum(tokens) as tokens, sum(cost) as cost";
                groupColumn = "dept_id";
                break;
            case "feature":
                select = "feature, sum(calls) as calls, sum(tokens) as tokens, sum(cost) as cost";
                groupColumn = "feature";
                break;
            default:
                return Result.fail("不支持的 groupBy 值：" + groupBy + "，支持 day/dept/feature");
        }

        List<Map<String, Object>> rows = aiUsageDailyMapper.selectMaps(
                new QueryWrapper<AiUsageDaily>().select(select).groupBy(groupColumn).orderByAsc(groupColumn));

        Map<String, Object> result = new HashMap<>();
        result.put("groupBy", groupBy);
        result.put("data", rows == null ? List.of() : rows);
        return Result.ok(result);
    }
}

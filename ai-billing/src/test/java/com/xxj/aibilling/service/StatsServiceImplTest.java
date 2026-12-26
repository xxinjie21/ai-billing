package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.po.AiUsageDaily;
import com.xxj.aibilling.mapper.AiUsageDailyMapper;
import com.xxj.aibilling.service.impl.StatsServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用量统计服务的纯单测：分组维度选择、非法入参拒绝、聚合 SQL 只读日聚合表。
 */
@ExtendWith(MockitoExtension.class)
class StatsServiceImplTest {

    @Mock
    private AiUsageDailyMapper aiUsageDailyMapper;
    @InjectMocks
    private StatsServiceImpl statsService;

    @SuppressWarnings("unchecked")
    private QueryWrapper<AiUsageDaily> captureWrapper() {
        ArgumentCaptor<QueryWrapper> captor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(aiUsageDailyMapper).selectMaps(captor.capture());
        return captor.getValue();
    }

    @Test
    void statsByDayGroupsOnStatDate() {
        List<Map<String, Object>> rows = List.of(Map.of("stat_date", "2026-12-27"));
        when(aiUsageDailyMapper.selectMaps(any())).thenReturn(rows);

        Result result = statsService.stats("day");

        assertThat(result.getSuccess()).isTrue();
        Map<?, ?> data = (Map<?, ?>) result.getData();
        assertThat(data.get("groupBy")).isEqualTo("day");
        assertThat(data.get("data")).isSameAs(rows);

        QueryWrapper<AiUsageDaily> wrapper = captureWrapper();
        assertThat(wrapper.getSqlSelect()).contains("stat_date").contains("sum(calls)").contains("sum(tokens)").contains("sum(cost)");
        assertThat(wrapper.getSqlSegment()).contains("GROUP BY stat_date").contains("ORDER BY stat_date ASC");
    }

    @Test
    void statsByDeptGroupsOnDeptId() {
        List<Map<String, Object>> rows = List.of(Map.of("dept_id", "dept-1"));
        when(aiUsageDailyMapper.selectMaps(any())).thenReturn(rows);

        Result result = statsService.stats("dept");

        assertThat(result.getSuccess()).isTrue();
        assertThat(((Map<?, ?>) result.getData()).get("groupBy")).isEqualTo("dept");
        QueryWrapper<AiUsageDaily> wrapper = captureWrapper();
        assertThat(wrapper.getSqlSelect()).contains("dept_id").contains("sum(calls)");
        assertThat(wrapper.getSqlSegment()).contains("GROUP BY dept_id").contains("ORDER BY dept_id ASC");
    }

    @Test
    void statsByFeatureGroupsOnFeature() {
        List<Map<String, Object>> rows = List.of(Map.of("feature", "tcm-qc"));
        when(aiUsageDailyMapper.selectMaps(any())).thenReturn(rows);

        Result result = statsService.stats("feature");

        assertThat(result.getSuccess()).isTrue();
        assertThat(((Map<?, ?>) result.getData()).get("groupBy")).isEqualTo("feature");
        QueryWrapper<AiUsageDaily> wrapper = captureWrapper();
        assertThat(wrapper.getSqlSelect()).contains("feature").contains("sum(tokens)");
        assertThat(wrapper.getSqlSegment()).contains("GROUP BY feature").contains("ORDER BY feature ASC");
    }

    @Test
    void unsupportedGroupByFailsWithoutQueryingDatabase() {
        Result result = statsService.stats("user");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("不支持的 groupBy").contains("user");
        verifyNoInteractions(aiUsageDailyMapper);
    }

    @Test
    void blankGroupByFailsWithoutQueryingDatabase() {
        Result result = statsService.stats(" ");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("不支持的 groupBy");
        verifyNoInteractions(aiUsageDailyMapper);
    }

    @Test
    void nullMapperRowsBecomeEmptyList() {
        when(aiUsageDailyMapper.selectMaps(any())).thenReturn(null);

        Result result = statsService.stats("day");

        assertThat(result.getSuccess()).isTrue();
        Map<?, ?> data = (Map<?, ?>) result.getData();
        assertThat((List<?>) data.get("data")).isEmpty();
    }

    @Test
    void nullGroupByIsRejectedWithStructuredFailure() {
        Result result = statsService.stats(null);

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("不支持的 groupBy");
        verifyNoInteractions(aiUsageDailyMapper);
    }
}

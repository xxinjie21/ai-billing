package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.exception.GlobalExceptionHandler;
import com.xxj.aibilling.common.exception.BusinessException;
import com.xxj.aibilling.service.IStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 统计接口的 MockMvc 切片测试：必填查询参数、服务结果透传与统一异常响应。
 */
class StatsControllerTest {

    private IStatsService statsService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        statsService = mock(IStatsService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new StatsController(statsService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void statsReturnsUnifiedResultForGroupBy() throws Exception {
        Map<String, Object> data = Map.of("groupBy", "dept", "data", List.of(Map.of("dept_id", "dept-1")));
        when(statsService.stats("dept")).thenReturn(Result.ok(data));

        mockMvc.perform(get("/stats/usage").param("groupBy", "dept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.groupBy").value("dept"))
                .andExpect(jsonPath("$.data.data[0].dept_id").value("dept-1"));

        verify(statsService).stats("dept");
    }

    @Test
    void statsRequiresGroupByParameter() throws Exception {
        mockMvc.perform(get("/stats/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("缺少必填参数：groupBy"));

        verifyNoInteractions(statsService);
    }

    @Test
    void statsPropagatesUnsupportedGroupByFailure() throws Exception {
        when(statsService.stats("user")).thenReturn(Result.fail("不支持的 groupBy 值：user，支持 day/dept/feature"));

        mockMvc.perform(get("/stats/usage").param("groupBy", "user"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("不支持的 groupBy 值：user，支持 day/dept/feature"));
    }

    @Test
    void statsConvertsUnexpectedExceptionToUnifiedFailure() throws Exception {
        when(statsService.stats("day")).thenThrow(new RuntimeException("boom"));

        mockMvc.perform(get("/stats/usage").param("groupBy", "day"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("服务器内部错误，请稍后重试"));
    }

    @Test
    void businessExceptionIsExposedToCaller() throws Exception {
        when(statsService.stats("feature")).thenThrow(new BusinessException("统计不可用"));

        mockMvc.perform(get("/stats/usage").param("groupBy", "feature"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("统计不可用"));
    }
}

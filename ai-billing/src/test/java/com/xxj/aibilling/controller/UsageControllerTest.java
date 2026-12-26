package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.exception.GlobalExceptionHandler;
import com.xxj.aibilling.domain.dto.UsageReportRequest;
import com.xxj.aibilling.service.IUsageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用量上报接口的 MockMvc 切片测试：路径、参数校验、统一返回体与异常提示。
 */
class UsageControllerTest {

    private IUsageService usageService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        usageService = org.mockito.Mockito.mock(IUsageService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new UsageController(usageService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private String validBody() {
        return """
                {
                  "requestId": "req-1",
                  "deptId": "dept-1",
                  "userId": "user-1",
                  "feature": "tcm-qc",
                  "model": "gpt-4o",
                  "promptTokens": 100,
                  "completionTokens": 50,
                  "cost": 0.0123
                }
                """;
    }

    @Test
    void reportReturnsUnifiedSuccessResultAndPassesFields() throws Exception {
        when(usageService.report(any())).thenReturn(Result.ok(1L));

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(1))
                .andExpect(jsonPath("$.errorMsg").doesNotExist());

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        UsageReportRequest req = captor.getValue();
        assertThat(req.getRequestId()).isEqualTo("req-1");
        assertThat(req.getDeptId()).isEqualTo("dept-1");
        assertThat(req.getUserId()).isEqualTo("user-1");
        assertThat(req.getFeature()).isEqualTo("tcm-qc");
        assertThat(req.getModel()).isEqualTo("gpt-4o");
        assertThat(req.getPromptTokens()).isEqualTo(100);
        assertThat(req.getCompletionTokens()).isEqualTo(50);
        assertThat(req.getCost()).isEqualByComparingTo("0.0123");
    }

    @Test
    void reportAllowsOmittedCostForServerSidePricing() throws Exception {
        when(usageService.report(any())).thenReturn(Result.ok(2L));
        String body = """
                {
                  "requestId": "req-2",
                  "deptId": "dept-1",
                  "userId": "user-1",
                  "feature": "tcm-qc",
                  "model": "gpt-4o",
                  "promptTokens": 0,
                  "completionTokens": 0
                }
                """;

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        assertThat(captor.getValue().getCost()).isNull();
        assertThat(captor.getValue().getPromptTokens()).isZero();
    }

    @Test
    void reportPropagatesServiceFailureInUnifiedResult() throws Exception {
        when(usageService.report(any())).thenReturn(Result.fail("该请求已上报，requestId=req-1"));

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("该请求已上报，requestId=req-1"));
    }

    @Test
    void reportRejectsMissingRequiredFields() throws Exception {
        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isNotEmpty());

        verifyNoInteractions(usageService);
    }

    @Test
    void reportRejectsBlankRequestId() throws Exception {
        String body = validBody().replace("\"req-1\"", "\"  \"");

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("requestId 不能为空"));

        verifyNoInteractions(usageService);
    }

    @Test
    void reportRejectsNegativeCost() throws Exception {
        String body = validBody().replace("0.0123", "-0.0001");

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("cost 不能小于 0"));

        verifyNoInteractions(usageService);
    }

    @Test
    void reportRejectsNegativeTokens() throws Exception {
        String negativePrompt = validBody().replace("\"promptTokens\": 100", "\"promptTokens\": -1");
        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(negativePrompt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("promptTokens 不能小于 0"));

        String negativeCompletion = validBody().replace("\"completionTokens\": 50", "\"completionTokens\": -5");
        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(negativeCompletion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("completionTokens 不能小于 0"));

        verifyNoInteractions(usageService);
    }

    @Test
    void reportRejectsMalformedJsonWithReadableMessage() throws Exception {
        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("请求体格式错误"));

        verifyNoInteractions(usageService);
    }

    @Test
    void reportRejectsWrongFieldTypeWithReadableMessage() throws Exception {
        String body = validBody().replace("\"promptTokens\": 100", "\"promptTokens\": \"很多\"");

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("请求体格式错误"));

        verifyNoInteractions(usageService);
    }

    @Test
    void reportAllowsZeroCost() throws Exception {
        String zeroCost = validBody().replace("0.0123", "0");
        when(usageService.report(any())).thenReturn(Result.ok(3L));

        mockMvc.perform(post("/usage/report").contentType(MediaType.APPLICATION_JSON).content(zeroCost))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        ArgumentCaptor<UsageReportRequest> captor = ArgumentCaptor.forClass(UsageReportRequest.class);
        verify(usageService).report(captor.capture());
        assertThat(captor.getValue().getCost()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}

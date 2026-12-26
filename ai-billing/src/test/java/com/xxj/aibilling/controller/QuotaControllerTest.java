package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.exception.GlobalExceptionHandler;
import com.xxj.aibilling.domain.dto.QuotaCommitRequest;
import com.xxj.aibilling.domain.dto.QuotaReleaseRequest;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;
import com.xxj.aibilling.service.IQuotaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 额度三段式与列表接口的 MockMvc 切片测试：路径、请求体校验、统一返回体。
 */
class QuotaControllerTest {

    private IQuotaService quotaService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        quotaService = mock(IQuotaService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new QuotaController(quotaService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private String reserveBody() {
        return """
                {
                  "requestId": "req-1",
                  "scopeType": "dept",
                  "scopeId": "dept-1",
                  "period": "2026-12",
                  "amount": 5.25
                }
                """;
    }

    @Test
    void reservePassesAllFieldsToService() throws Exception {
        when(quotaService.reserve(any())).thenReturn(Result.ok(true));

        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(reserveBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(true));

        ArgumentCaptor<QuotaReserveRequest> captor = ArgumentCaptor.forClass(QuotaReserveRequest.class);
        verify(quotaService).reserve(captor.capture());
        QuotaReserveRequest req = captor.getValue();
        assertThat(req.getRequestId()).isEqualTo("req-1");
        assertThat(req.getScopeType()).isEqualTo("dept");
        assertThat(req.getScopeId()).isEqualTo("dept-1");
        assertThat(req.getPeriod()).isEqualTo("2026-12");
        assertThat(req.getAmount()).isEqualByComparingTo("5.25");
    }

    @Test
    void reserveRejectsMissingRequestId() throws Exception {
        String body = reserveBody().replace("\"req-1\"", "\"\"");

        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("requestId 不能为空"));

        verifyNoInteractions(quotaService);
    }

    @Test
    void reserveRejectsMissingScopeAndPeriod() throws Exception {
        String body = """
                {"requestId":"r","scopeType":"dept","scopeId":" ","period":"","amount":1}
                """;

        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isNotEmpty());

        verifyNoInteractions(quotaService);
    }

    @Test
    void reserveRejectsZeroAndNegativeAmount() throws Exception {
        String zero = reserveBody().replace("5.25", "0");
        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(zero))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isNotEmpty());

        String negative = reserveBody().replace("5.25", "-1");
        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(negative))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isNotEmpty());

        verifyNoInteractions(quotaService);
    }

    @Test
    void reservePropagatesInsufficientQuotaFailure() throws Exception {
        when(quotaService.reserve(any())).thenReturn(Result.fail("额度不足"));

        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(reserveBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("额度不足"));
    }

    @Test
    void reserveRejectsNonNumericAmountAsBadBody() throws Exception {
        String body = reserveBody().replace("5.25", "\"很多\"");

        mockMvc.perform(post("/quota/reserve").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("请求体格式错误"));

        verifyNoInteractions(quotaService);
    }

    @Test
    void commitPassesRequestIdAndRejectsBlank() throws Exception {
        when(quotaService.commit(any())).thenReturn(Result.ok(true));

        mockMvc.perform(post("/quota/commit").contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\"req-c\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        ArgumentCaptor<QuotaCommitRequest> captor = ArgumentCaptor.forClass(QuotaCommitRequest.class);
        verify(quotaService).commit(captor.capture());
        assertThat(captor.getValue().getRequestId()).isEqualTo("req-c");

        mockMvc.perform(post("/quota/commit").contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\" \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("requestId 不能为空"));
    }

    @Test
    void releasePassesScopeAndRejectsMissingFields() throws Exception {
        when(quotaService.release(any())).thenReturn(Result.ok(true));
        String body = """
                {"requestId":"req-r","scopeType":"dept","scopeId":"dept-1","period":"2026-12"}
                """;

        mockMvc.perform(post("/quota/release").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        ArgumentCaptor<QuotaReleaseRequest> captor = ArgumentCaptor.forClass(QuotaReleaseRequest.class);
        verify(quotaService).release(captor.capture());
        assertThat(captor.getValue().getRequestId()).isEqualTo("req-r");
        assertThat(captor.getValue().getScopeType()).isEqualTo("dept");
        assertThat(captor.getValue().getScopeId()).isEqualTo("dept-1");
        assertThat(captor.getValue().getPeriod()).isEqualTo("2026-12");

        mockMvc.perform(post("/quota/release").contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\"req-r\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").isNotEmpty());
    }

    @Test
    void listPassesOptionalFilters() throws Exception {
        when(quotaService.list(eq("dept"), eq("2026-12"))).thenReturn(Result.ok(List.of()));

        mockMvc.perform(get("/quota/list").param("scopeType", "dept").param("period", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());

        verify(quotaService).list("dept", "2026-12");
    }

    @Test
    void listWithoutFiltersPassesNulls() throws Exception {
        when(quotaService.list(isNull(), isNull())).thenReturn(Result.ok(List.of()));

        mockMvc.perform(get("/quota/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(quotaService).list(null, null);
    }
}

package com.xxj.aibilling.common.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统一 API 前缀过滤器的纯单测：剥离 /api、保留上下文路径、非 /api 请求原样放行。
 */
class ApiPrefixFilterTest {

    private final ApiPrefixFilter filter = new ApiPrefixFilter();

    private HttpServletRequest run(MockHttpServletRequest request, ServletRequest[] seen) throws Exception {
        FilterChain chain = (req, res) -> seen[0] = req;
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) seen[0];
    }

    @Test
    void stripsApiPrefixFromRequestUriAndServletPath() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/usage/report");
        request.setRequestURI("/api/usage/report");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded.getRequestURI()).isEqualTo("/usage/report");
        assertThat(forwarded.getServletPath()).isEqualTo("/usage/report");
        assertThat(forwarded.getMethod()).isEqualTo("POST");
    }

    @Test
    void bareApiPathBecomesRoot() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api");
        request.setRequestURI("/api");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded.getRequestURI()).isEqualTo("/");
        assertThat(forwarded.getServletPath()).isEqualTo("/");
    }

    @Test
    void apiPrefixWithTrailingSlashBecomesRoot() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/");
        request.setRequestURI("/api/");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded.getRequestURI()).isEqualTo("/");
        assertThat(forwarded.getServletPath()).isEqualTo("/");
    }

    @Test
    void preservesContextPathWhenStrippingApiPrefix() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ctx/api/quota/list");
        request.setContextPath("/ctx");
        request.setRequestURI("/ctx/api/quota/list");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded.getRequestURI()).isEqualTo("/ctx/quota/list");
        assertThat(forwarded.getServletPath()).isEqualTo("/quota/list");
    }

    @Test
    void nonApiRequestPassesThroughUntouched() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/user/login");
        request.setRequestURI("/user/login");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded).isSameAs(request);
        assertThat(forwarded.getRequestURI()).isEqualTo("/user/login");
    }

    @Test
    void pathContainingApiNotAsPrefixIsNotStripped() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/apiv2/test");
        request.setRequestURI("/apiv2/test");
        ServletRequest[] seen = new ServletRequest[1];

        HttpServletRequest forwarded = run(request, seen);

        assertThat(forwarded).isSameAs(request);
        assertThat(forwarded.getRequestURI()).isEqualTo("/apiv2/test");
    }
}

package com.xxj.aibilling.common.interceptors;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.xxj.aibilling.common.annotation.Permission;
import com.xxj.aibilling.common.constants.RedisConstants;
import com.xxj.aibilling.common.enums.Role;
import com.xxj.aibilling.common.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 鉴权拦截器的纯单测：token/角色校验、登录上下文回填、RBAC 注解判定与 ThreadLocal 清理。
 */
class UserInfoInterceptorTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private UserInfoInterceptor interceptor;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        interceptor = new UserInfoInterceptor(redisTemplate);
        UserHolder.remove();
    }

    @AfterEach
    void tearDown() {
        UserHolder.remove();
    }

    private void stubLogin(String token, String userId, String role, String hospitalId) {
        lenient().when(valueOps.get("login:token:" + token)).thenReturn(userId);
        if (userId != null) {
            lenient().when(valueOps.get("login:role:" + userId)).thenReturn(role);
            lenient().when(valueOps.get("login:hospitalId:" + userId)).thenReturn(hospitalId);
        }
    }

    private JSONObject body(MockHttpServletResponse response) throws Exception {
        return JSON.parseObject(response.getContentAsString(StandardCharsets.UTF_8));
    }

    static class TestHandler {
        @Permission(Role.ADMIN)
        public void adminOnly() {
        }

        @Permission({Role.ADMIN, Role.MEDICAL})
        public void medicalAllowed() {
        }

        @Permission(Role.HOSPITAL)
        public void hospitalOnly() {
        }

        public void open() {
        }
    }

    @Permission(Role.HOSPITAL)
    static class HospitalOnlyHandler {
        public void anyMethod() {
        }
    }

    @Test
    void missingTokenReturns401StyleFailureInJson() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        JSONObject json = body(response);
        assertThat(json.getBoolean("success")).isFalse();
        assertThat(json.getInteger("code")).isEqualTo(401);
        assertThat(json.getString("errorMsg")).isEqualTo("请先登录");
        assertThat(UserHolder.getUserId()).isNull();
        verifyNoInteractions(valueOps);
    }

    @Test
    void blankTokenIsTreatedAsMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("请先登录");
        verifyNoInteractions(valueOps);
    }

    @Test
    void expiredTokenReturns401StyleFailure() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "expired");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(valueOps.get("login:token:expired")).thenReturn(null);

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        JSONObject json = body(response);
        assertThat(json.getBoolean("success")).isFalse();
        assertThat(json.getInteger("code")).isEqualTo(401);
        assertThat(json.getString("errorMsg")).isEqualTo("登录已过期，请重新登录");
    }

    @Test
    void missingRoleRejected() throws Exception {
        stubLogin("t", "5", null, null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无法获取用户角色");
        assertThat(UserHolder.getUserId()).isNull();
    }

    @Test
    void nonNumericRoleRejected() throws Exception {
        stubLogin("t", "5", "abc", null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无效的角色");
        assertThat(UserHolder.getUserId()).isNull();
    }

    @Test
    void invalidUserIdRejected() throws Exception {
        stubLogin("t", "abc", "1", null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无效的用户ID");
        assertThat(UserHolder.getUserId()).isNull();
    }

    @Test
    void invalidHospitalIdRejected() throws Exception {
        stubLogin("t", "5", "2", "not-a-number");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无效的医院ID");
        assertThat(UserHolder.getUserId()).isNull();
    }

    @Test
    void userWithHospitalIdGetsBothContextValues() throws Exception {
        stubLogin("t", "5", "2", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
        assertThat(UserHolder.getHospitalId()).isEqualTo(12L);
    }

    @Test
    void adminUsesSelectedHospitalFromRedis() throws Exception {
        stubLogin("t", "5", "4", null);
        when(valueOps.get(RedisConstants.ADMIN_SELECTED_HOSPITAL_KEY + "5")).thenReturn("77");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
        assertThat(UserHolder.getHospitalId()).isEqualTo(77L);
    }

    @Test
    void adminWithoutSelectedHospitalHasNullHospitalId() throws Exception {
        stubLogin("t", "5", "4", null);
        when(valueOps.get(RedisConstants.ADMIN_SELECTED_HOSPITAL_KEY + "5")).thenReturn(null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
        assertThat(UserHolder.getHospitalId()).isNull();
    }

    @Test
    void adminWithNonNumericSelectedHospitalRejected() throws Exception {
        stubLogin("t", "5", "4", null);
        when(valueOps.get(RedisConstants.ADMIN_SELECTED_HOSPITAL_KEY + "5")).thenReturn("bad");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无效的医院ID");
    }

    @Test
    void nonAdminWithoutHospitalIdStillLoggedInWithoutHospitalContext() throws Exception {
        stubLogin("t", "5", "1", null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
        assertThat(UserHolder.getHospitalId()).isNull();
    }

    @Test
    void permissionAnnotationAllowsMatchingRole() throws Exception {
        stubLogin("t", "5", "3", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(new TestHandler(), "medicalAllowed");

        boolean passed = interceptor.preHandle(request, response, handler);

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
    }

    @Test
    void permissionAnnotationRejectsOtherRole() throws Exception {
        stubLogin("t", "5", "3", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(new TestHandler(), "hospitalOnly");

        boolean passed = interceptor.preHandle(request, response, handler);

        assertThat(passed).isFalse();
        JSONObject json = body(response);
        assertThat(json.getBoolean("success")).isFalse();
        assertThat(json.getString("errorMsg")).isEqualTo("无权限访问");
    }

    @Test
    void adminBypassesPermissionRoleCheck() throws Exception {
        stubLogin("t", "5", "4", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(new TestHandler(), "hospitalOnly");

        boolean passed = interceptor.preHandle(request, response, handler);

        assertThat(passed).isTrue();
        assertThat(UserHolder.getUserId()).isEqualTo(5L);
    }

    @Test
    void methodWithoutPermissionAnnotationPasses() throws Exception {
        stubLogin("t", "5", "1", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(new TestHandler(), "open");

        boolean passed = interceptor.preHandle(request, response, handler);

        assertThat(passed).isTrue();
    }

    @Test
    void classLevelPermissionAnnotationIsHonored() throws Exception {
        stubLogin("t", "5", "3", "12");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(new HospitalOnlyHandler(), "anyMethod");

        boolean passed = interceptor.preHandle(request, response, handler);

        assertThat(passed).isFalse();
        assertThat(body(response).getString("errorMsg")).isEqualTo("无权限访问");
    }

    @Test
    void redisFailureReturnsGenericFailure() throws Exception {
        when(valueOps.get("login:token:t")).thenThrow(new RuntimeException("redis down"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("token", "t");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        JSONObject json = body(response);
        assertThat(json.getBoolean("success")).isFalse();
        assertThat(json.getString("errorMsg")).isEqualTo("服务器内部错误");
    }

    @Test
    void afterCompletionClearsThreadLocalContext() {
        UserHolder.save(5L, 12L);

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        assertThat(UserHolder.getUserId()).isNull();
        assertThat(UserHolder.getHospitalId()).isNull();
    }
}

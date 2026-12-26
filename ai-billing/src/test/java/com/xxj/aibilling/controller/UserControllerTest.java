package com.xxj.aibilling.controller;

import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.exception.GlobalExceptionHandler;
import com.xxj.aibilling.domain.dto.UserLoginDTO;
import com.xxj.aibilling.domain.dto.UserRegisterDTO;
import com.xxj.aibilling.domain.vo.UserLoginVO;
import com.xxj.aibilling.service.IUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用户接口的 MockMvc 切片测试：登录/注册参数校验、登出请求头、搜索参数与统一返回体。
 */
class UserControllerTest {

    private IUserService userService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = mock(IUserService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private String validLogin() {
        return """
                {"phone":"13800138000","password":"secret1","role":1}
                """;
    }

    private String validSign() {
        return """
                {
                  "phone":"13800138000",
                  "password":"secret1",
                  "name":"李四",
                  "idCard":"110101199001011234",
                  "role":1,
                  "insuranceType":1,
                  "insuranceCity":"杭州"
                }
                """;
    }

    @Test
    void loginPassesFieldsAndReturnsUnifiedResult() throws Exception {
        UserLoginVO vo = new UserLoginVO();
        vo.setUserId(5L);
        vo.setToken("jwt-token");
        vo.setIdCard("1101****1234");
        when(userService.login(any())).thenReturn(Result.ok(vo));

        mockMvc.perform(post("/user/login").contentType(MediaType.APPLICATION_JSON).content(validLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.token").value("jwt-token"))
                .andExpect(jsonPath("$.data.idCard").value("1101****1234"));

        ArgumentCaptor<UserLoginDTO> captor = ArgumentCaptor.forClass(UserLoginDTO.class);
        verify(userService).login(captor.capture());
        assertThat(captor.getValue().getPhone()).isEqualTo("13800138000");
        assertThat(captor.getValue().getPassword()).isEqualTo("secret1");
        assertThat(captor.getValue().getRole()).isEqualTo(1);
    }

    @Test
    void loginRejectsShortPassword() throws Exception {
        String body = validLogin().replace("secret1", "123");

        mockMvc.perform(post("/user/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("密码长度6-20位"));

        verifyNoInteractions(userService);
    }

    @Test
    void loginRejectsBlankPhoneAndNullRole() throws Exception {
        String blankPhone = validLogin().replace("13800138000", " ");
        mockMvc.perform(post("/user/login").contentType(MediaType.APPLICATION_JSON).content(blankPhone))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("手机号不能为空"));

        String nullRole = """
                {"phone":"13800138000","password":"secret1"}
                """;
        mockMvc.perform(post("/user/login").contentType(MediaType.APPLICATION_JSON).content(nullRole))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("角色不能为空"));

        verifyNoInteractions(userService);
    }

    @Test
    void signPassesFieldsAndReturnsUnifiedResult() throws Exception {
        when(userService.sign(any())).thenReturn(Result.ok("registered"));

        mockMvc.perform(post("/user/sign").contentType(MediaType.APPLICATION_JSON).content(validSign()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("registered"));

        ArgumentCaptor<UserRegisterDTO> captor = ArgumentCaptor.forClass(UserRegisterDTO.class);
        verify(userService).sign(captor.capture());
        UserRegisterDTO dto = captor.getValue();
        assertThat(dto.getPhone()).isEqualTo("13800138000");
        assertThat(dto.getPassword()).isEqualTo("secret1");
        assertThat(dto.getName()).isEqualTo("李四");
        assertThat(dto.getIdCard()).isEqualTo("110101199001011234");
        assertThat(dto.getRole()).isEqualTo(1);
        assertThat(dto.getInsuranceType()).isEqualTo(1);
        assertThat(dto.getInsuranceCity()).isEqualTo("杭州");
    }

    @Test
    void signRejectsInvalidPhoneFormat() throws Exception {
        String body = validSign().replace("13800138000", "12345");

        mockMvc.perform(post("/user/sign").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("手机号格式不正确"));

        verifyNoInteractions(userService);
    }

    @Test
    void signRejectsInvalidIdCardFormat() throws Exception {
        String body = validSign().replace("110101199001011234", "123");

        mockMvc.perform(post("/user/sign").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("身份证号格式不正确"));

        verifyNoInteractions(userService);
    }

    @Test
    void signRejectsMissingName() throws Exception {
        String body = validSign().replace("\"李四\"", "\" \"");

        mockMvc.perform(post("/user/sign").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("姓名不能为空"));

        verifyNoInteractions(userService);
    }

    @Test
    void loginoutRequiresTokenHeader() throws Exception {
        mockMvc.perform(post("/user/loginout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("缺少必填请求头：token"));

        verifyNoInteractions(userService);
    }

    @Test
    void loginoutPassesTokenHeaderToService() throws Exception {
        when(userService.loginout("jwt-token")).thenReturn(Result.ok("登出成功"));

        mockMvc.perform(post("/user/loginout").header("token", "jwt-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("登出成功"));

        verify(userService).loginout("jwt-token");
    }

    @Test
    void searchRequiresNameAndReturnsMaskedRows() throws Exception {
        mockMvc.perform(get("/user/search"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("缺少必填参数：name"));
        verifyNoInteractions(userService);

        when(userService.searchPatients("张"))
                .thenReturn(Result.ok(List.of(Map.of("id", 5L, "name", "张三", "idCard", "1101****1234"))));
        mockMvc.perform(get("/user/search").param("name", "张"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].idCard").value("1101****1234"));
        verify(userService).searchPatients("张");
    }
}

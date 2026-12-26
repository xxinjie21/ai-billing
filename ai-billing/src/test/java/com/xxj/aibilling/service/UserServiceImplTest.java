package com.xxj.aibilling.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.xxj.aibilling.common.constants.AccountConstants;
import com.xxj.aibilling.common.constants.RedisConstants;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.common.utils.JwtUtil;
import com.xxj.aibilling.domain.dto.UserLoginDTO;
import com.xxj.aibilling.domain.dto.UserRegisterDTO;
import com.xxj.aibilling.domain.po.User;
import com.xxj.aibilling.domain.vo.UserLoginVO;
import com.xxj.aibilling.domain.vo.UserRegisterVO;
import com.xxj.aibilling.mapper.UserMapper;
import com.xxj.aibilling.service.impl.UserServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用户服务的纯单测：登录校验与 MD5 密码兼容升级、注册查重与参保字段、登出、患者搜索脱敏。
 */
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    /** 长度恰好 60 的 BCrypt 形态密码，用于触达 BCrypt 校验分支。 */
    private static final String BCRYPT_HASH =
            "$2a$10$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private UserMapper userMapper;

    private UserServiceImpl userService;

    @BeforeAll
    static void initTableInfo() {
        if (TableInfoHelper.getTableInfo(User.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "user-test"), User.class);
        }
    }

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(redisTemplate, jwtUtil, passwordEncoder);
        ReflectionTestUtils.setField(userService, "baseMapper", userMapper);
        // lambdaQuery() 需要实体类型推导分组条件，纯单测手动指定实体类
        ReflectionTestUtils.setField(userService, "entityClass", User.class);
    }

    private UserLoginDTO loginDTO(String phone, String password, Integer role) {
        UserLoginDTO dto = new UserLoginDTO();
        dto.setPhone(phone);
        dto.setPassword(password);
        dto.setRole(role);
        return dto;
    }

    private User existingUser(String password, Integer role) {
        User user = new User();
        user.setId(5L);
        user.setPhone("13800138000");
        user.setName("张三");
        user.setPassword(password);
        user.setRole(role);
        user.setHospitalId(12L);
        user.setIdCard("110101199001011234");
        return user;
    }

    private UserRegisterDTO registerDTO() {
        UserRegisterDTO dto = new UserRegisterDTO();
        dto.setPhone("13800138000");
        dto.setPassword("secret1");
        dto.setName("李四");
        dto.setIdCard("110101199001011234");
        dto.setRole(1);
        return dto;
    }

    // ---------- login ----------

    @Test
    void loginRejectsBlankCredentialsOrNullRole() {
        assertThat(userService.login(loginDTO(" ", "secret1", 1)).getSuccess()).isFalse();
        assertThat(userService.login(loginDTO("13800138000", "", 1)).getSuccess()).isFalse();
        assertThat(userService.login(loginDTO("13800138000", "secret1", null)).getSuccess()).isFalse();
        Result result = userService.login(loginDTO(null, null, null));
        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("手机号、密码、角色不能为空");
        verifyNoInteractions(userMapper, redisTemplate, jwtUtil, passwordEncoder);
    }

    @Test
    void loginFailsWhenUserNotFound() {
        when(userMapper.selectOne(any(), eq(true))).thenReturn(null);

        Result result = userService.login(loginDTO("13800138000", "secret1", 1));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("用户不存在");
        verifyNoInteractions(redisTemplate, jwtUtil, passwordEncoder);
    }

    @Test
    void loginFailsWhenRoleMismatch() {
        when(userMapper.selectOne(any(), eq(true))).thenReturn(existingUser(BCRYPT_HASH, 1));

        Result result = userService.login(loginDTO("13800138000", "secret1", 4));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("角色不匹配");
        verifyNoInteractions(passwordEncoder, jwtUtil, redisTemplate);
    }

    @Test
    void loginWithWrongBcryptPasswordFails() {
        when(userMapper.selectOne(any(), eq(true))).thenReturn(existingUser(BCRYPT_HASH, 1));
        when(passwordEncoder.matches("wrong-pass", BCRYPT_HASH)).thenReturn(false);

        Result result = userService.login(loginDTO("13800138000", "wrong-pass", 1));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("密码错误");
        verifyNoInteractions(jwtUtil, redisTemplate);
    }

    @Test
    void loginWithBcryptPasswordIssuesTokenCachesLoginAndMasksIdCard() {
        when(userMapper.selectOne(any(), eq(true))).thenReturn(existingUser(BCRYPT_HASH, 1));
        when(passwordEncoder.matches("secret1", BCRYPT_HASH)).thenReturn(true);
        when(jwtUtil.createToken(5L)).thenReturn("jwt-token");
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        Result result = userService.login(loginDTO("13800138000", "secret1", 1));

        assertThat(result.getSuccess()).isTrue();
        UserLoginVO vo = (UserLoginVO) result.getData();
        assertThat(vo.getUserId()).isEqualTo(5L);
        assertThat(vo.getName()).isEqualTo("张三");
        assertThat(vo.getRole()).isEqualTo(1);
        assertThat(vo.getHospitalId()).isEqualTo(12L);
        assertThat(vo.getToken()).isEqualTo("jwt-token");
        assertThat(vo.getIdCard()).isEqualTo("1101****1234");

        verify(valueOps).set("login:token:jwt-token", "5", RedisConstants.LOGIN_USER_TTL, TimeUnit.SECONDS);
        verify(valueOps).set("login:role:5", "1", RedisConstants.LOGIN_USER_TTL, TimeUnit.SECONDS);
        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    void loginWithLegacyMd5PasswordUpgradesToBcrypt() {
        String md5 = DigestUtil.md5Hex("secret1");
        when(userMapper.selectOne(any(), eq(true))).thenReturn(existingUser(md5, 1));
        when(passwordEncoder.encode("secret1")).thenReturn("$2a$10$upgraded-hash");
        when(jwtUtil.createToken(5L)).thenReturn("jwt-token");
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        Result result = userService.login(loginDTO("13800138000", "secret1", 1));

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        assertThat(captor.getValue().getPassword()).isEqualTo("$2a$10$upgraded-hash");
        assertThat(captor.getValue().getId()).isEqualTo(5L);
        verify(valueOps).set(eq("login:token:jwt-token"), eq("5"), anyLong(), any(TimeUnit.class));
    }

    @Test
    void loginWithWrongLegacyMd5PasswordFailsWithoutUpgrade() {
        when(userMapper.selectOne(any(), eq(true))).thenReturn(existingUser(DigestUtil.md5Hex("other-pass"), 1));

        Result result = userService.login(loginDTO("13800138000", "secret1", 1));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("密码错误");
        verify(userMapper, never()).updateById(any(User.class));
        verifyNoInteractions(passwordEncoder, jwtUtil, redisTemplate);
    }

    @Test
    void loginWithShortOrNullIdCardMasksFully() {
        User shortIdCard = existingUser(BCRYPT_HASH, 1);
        shortIdCard.setIdCard("1234567");
        when(userMapper.selectOne(any(), eq(true))).thenReturn(shortIdCard);
        when(passwordEncoder.matches("secret1", BCRYPT_HASH)).thenReturn(true);
        when(jwtUtil.createToken(5L)).thenReturn("jwt-token");
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        UserLoginVO vo = (UserLoginVO) userService.login(loginDTO("13800138000", "secret1", 1)).getData();
        assertThat(vo.getIdCard()).isEqualTo("***");

        shortIdCard.setIdCard(null);
        UserLoginVO vo2 = (UserLoginVO) userService.login(loginDTO("13800138000", "secret1", 1)).getData();
        assertThat(vo2.getIdCard()).isEqualTo("***");
    }

    // ---------- loginout ----------

    @Test
    void loginoutDeletesTokenKeyAndReturnsOk() {
        Result result = userService.loginout("abc");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo("登出成功");
        verify(redisTemplate).delete("login:token:abc");
    }

    // ---------- sign ----------

    @Test
    void signRejectsMissingRequiredFields() {
        UserRegisterDTO noPhone = registerDTO();
        noPhone.setPhone(" ");
        assertThat(userService.sign(noPhone).getErrorMsg()).isEqualTo("手机号、姓名、密码、角色不能为空");

        UserRegisterDTO noName = registerDTO();
        noName.setName("");
        assertThat(userService.sign(noName).getSuccess()).isFalse();

        UserRegisterDTO noPassword = registerDTO();
        noPassword.setPassword(null);
        assertThat(userService.sign(noPassword).getSuccess()).isFalse();

        UserRegisterDTO noRole = registerDTO();
        noRole.setRole(null);
        assertThat(userService.sign(noRole).getSuccess()).isFalse();
        verifyNoInteractions(userMapper, passwordEncoder);
    }

    @Test
    void signRejectsDuplicatePhone() {
        when(userMapper.selectCount(any())).thenReturn(1L);

        Result result = userService.sign(registerDTO());

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("该手机号已注册");
        verify(userMapper, never()).insert(any(User.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void signRejectsDuplicateIdCard() {
        when(userMapper.selectCount(any())).thenReturn(0L, 1L);

        Result result = userService.sign(registerDTO());

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("该身份证号已注册");
        verify(userMapper, never()).insert(any(User.class));
    }

    @Test
    void signEmployeeInsurancePatientInitializesPersonalAccount() {
        when(userMapper.selectCount(any())).thenReturn(0L, 0L);
        when(passwordEncoder.encode("secret1")).thenReturn("$2a$10$encoded");
        UserRegisterDTO dto = registerDTO();
        dto.setInsuranceType(1);
        dto.setInsuranceCity("杭州");

        Result result = userService.sign(dto);

        assertThat(result.getSuccess()).isTrue();
        UserRegisterVO vo = (UserRegisterVO) result.getData();
        assertThat(vo.getName()).isEqualTo("李四");
        assertThat(vo.getRole()).isEqualTo(1);
        assertThat(vo.getCreateTime()).isNotNull();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getPhone()).isEqualTo("13800138000");
        assertThat(saved.getName()).isEqualTo("李四");
        assertThat(saved.getPassword()).isEqualTo("$2a$10$encoded");
        assertThat(saved.getRole()).isEqualTo(1);
        assertThat(saved.getIdCard()).isEqualTo("110101199001011234");
        assertThat(saved.getInsuranceType()).isEqualTo(1);
        assertThat(saved.getInsuranceCity()).isEqualTo("杭州");
        assertThat(saved.getPersonalAccountBalance())
                .isEqualByComparingTo(AccountConstants.PERSONAL_ACCOUNT_INIT_BALANCE);
        assertThat(saved.getCreateTime()).isNotNull();
    }

    @Test
    void signResidentInsurancePatientGetsZeroBalance() {
        when(userMapper.selectCount(any())).thenReturn(0L, 0L);
        when(passwordEncoder.encode("secret1")).thenReturn("$2a$10$encoded");
        UserRegisterDTO dto = registerDTO();
        dto.setInsuranceType(2);
        dto.setInsuranceCity("宁波");

        Result result = userService.sign(dto);

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getInsuranceType()).isEqualTo(2);
        assertThat(saved.getInsuranceCity()).isEqualTo("宁波");
        assertThat(saved.getPersonalAccountBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void signWithoutInsuranceTypeLeavesInsuranceFieldsUnset() {
        when(userMapper.selectCount(any())).thenReturn(0L, 0L);
        when(passwordEncoder.encode("secret1")).thenReturn("$2a$10$encoded");
        UserRegisterDTO dto = registerDTO();
        dto.setRole(4);

        Result result = userService.sign(dto);

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getRole()).isEqualTo(4);
        assertThat(saved.getInsuranceType()).isNull();
        assertThat(saved.getPersonalAccountBalance()).isNull();
    }

    @Test
    void signNonPatientIgnoresInsuranceType() {
        when(userMapper.selectCount(any())).thenReturn(0L, 0L);
        when(passwordEncoder.encode("secret1")).thenReturn("$2a$10$encoded");
        UserRegisterDTO dto = registerDTO();
        dto.setRole(4);
        dto.setInsuranceType(1);
        dto.setInsuranceCity("温州");

        Result result = userService.sign(dto);

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        assertThat(captor.getValue().getInsuranceType()).isNull();
        assertThat(captor.getValue().getPersonalAccountBalance()).isNull();
    }

    // ---------- searchPatients ----------

    @Test
    void searchPatientsRejectsBlankName() {
        Result result = userService.searchPatients("  ");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("姓名不能为空");
        verifyNoInteractions(userMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchPatientsReturnsMaskedIdCardOnly() {
        User patient = existingUser("x", 1);
        when(userMapper.selectList(any())).thenReturn(List.of(patient));

        Result result = userService.searchPatients("张");

        assertThat(result.getSuccess()).isTrue();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.getData();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", 5L)
                .containsEntry("name", "张三")
                .containsEntry("idCard", "1101****1234")
                .doesNotContainKeys("password", "phone");
    }

    // ---------- asyncBindHospital ----------

    @Test
    void asyncBindHospitalIgnoresNullArguments() {
        userService.asyncBindHospital(null, 1L);
        userService.asyncBindHospital(1L, null);

        verifyNoInteractions(userMapper);
    }

    @Test
    void asyncBindHospitalSkipsMissingUser() {
        when(userMapper.selectById(5L)).thenReturn(null);

        userService.asyncBindHospital(5L, 12L);

        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    void asyncBindHospitalSkipsWhenAlreadyBound() {
        when(userMapper.selectById(5L)).thenReturn(existingUser("x", 1));

        userService.asyncBindHospital(5L, 12L);

        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    void asyncBindHospitalUpdatesHospitalIdWhenDifferent() {
        when(userMapper.selectById(5L)).thenReturn(existingUser("x", 1));

        userService.asyncBindHospital(5L, 99L);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        assertThat(captor.getValue().getHospitalId()).isEqualTo(99L);
    }

    @Test
    void asyncBindHospitalSwallowsMapperException() {
        when(userMapper.selectById(5L)).thenThrow(new RuntimeException("db down"));

        userService.asyncBindHospital(5L, 99L);

        verify(userMapper, never()).updateById(any(User.class));
        verify(userMapper, never()).insert(any(User.class));
    }
}

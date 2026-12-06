package com.smartqa.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartqa.auth.domain.dos.UserDO;
import com.smartqa.auth.domain.mapper.UserMapper;
import com.smartqa.auth.model.vo.ChangePasswordReqVO;
import com.smartqa.auth.model.vo.LoginReqVO;
import com.smartqa.auth.service.AuthAuditWriter;
import com.smartqa.auth.service.AuthService;
import com.smartqa.auth.service.LoginAttemptGuard;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthMode;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.auth.JwtTokenProvider;
import com.smartqa.common.auth.TokenRevocationStore;
import com.smartqa.common.auth.TokenRevocationUnavailableException;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * {@link AuthService} 的单元测试 —— 不起 Spring 上下文,全 mock。
 *
 * <p>钉死三条容易写错的顺序/边界:
 * <ul>
 *   <li>登录<b>先看锁再看库</b>(锁着的账号连密码都不比);</li>
 *   <li>登录 / 改密 / 登出都写审计;</li>
 *   <li>改密<b>先吊销旧 token 再改哈希</b> —— 吊销写不进去时密码必须还没动。</li>
 * </ul>
 */
class AuthServiceTests {

    private UserMapper userMapper;
    private PasswordEncoder passwordEncoder;
    private JwtTokenProvider tokenProvider;
    private TokenRevocationStore revocationStore;
    private LoginAttemptGuard loginAttemptGuard;
    private AuthAuditWriter auditWriter;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        passwordEncoder = mock(PasswordEncoder.class);
        tokenProvider = mock(JwtTokenProvider.class);
        revocationStore = mock(TokenRevocationStore.class);
        loginAttemptGuard = mock(LoginAttemptGuard.class);
        auditWriter = mock(AuthAuditWriter.class);
        AuthProperties properties = new AuthProperties();
        properties.setMode(AuthMode.ENFORCED);
        authService = new AuthService(userMapper, passwordEncoder, tokenProvider,
                revocationStore, properties, loginAttemptGuard, auditWriter);
    }

    @AfterEach
    void clearContext() {
        AuthContext.clear();
    }

    private static LoginReqVO loginReq(String username, String password) {
        LoginReqVO req = new LoginReqVO();
        req.setUsername(username);
        req.setPassword(password);
        return req;
    }

    private static UserDO user(String id, String username, String status) {
        return UserDO.builder()
                .id(id)
                .username(username)
                .passwordHash("$2b$10$hash")
                .displayName("用户")
                .status(status)
                .mustChangePassword(true)
                .deleted(false)
                .build();
    }

    private static void authenticate(String userId) {
        AuthContext.set(new AuthPrincipal(userId, "user-" + userId, "用户", "jti-1",
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    @Test
    @DisplayName("登录:锁着的账号直接 429,连库都不查(不泄露密码对不对)")
    void loginLockedSkipsDatabase() {
        doThrow(new BizException(ResponseCodeEnum.AUTH_TOO_MANY_ATTEMPTS))
                .when(loginAttemptGuard).assertNotLocked("probe");

        BizException ex = assertThrows(BizException.class,
                () -> authService.login(loginReq("probe", "whatever")));

        assertEquals(ResponseCodeEnum.AUTH_TOO_MANY_ATTEMPTS.getErrorCode(), ex.getErrorCode());
        verify(userMapper, never()).selectByUsername(anyString());
        verify(auditWriter, never()).loginSuccess(anyString(), anyString());
    }

    @Test
    @DisplayName("登录:密码错 → 记一次失败 + 写审计 + 401")
    void loginBadPassword() {
        when(userMapper.selectByUsername("probe")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        BizException ex = assertThrows(BizException.class,
                () -> authService.login(loginReq("probe", "wrong")));

        assertEquals(ResponseCodeEnum.AUTH_LOGIN_FAILED.getErrorCode(), ex.getErrorCode());
        verify(loginAttemptGuard).recordFailure("probe");
        verify(auditWriter).loginFailed("probe", "u_1", "bad_credentials");
        verify(loginAttemptGuard, never()).reset(anyString());
    }

    @Test
    @DisplayName("登录:用户不存在也记失败 + 写审计(actor 为 null,不泄露用户是否存在)")
    void loginUnknownUser() {
        when(userMapper.selectByUsername("nobody")).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
                () -> authService.login(loginReq("nobody", "whatever")));

        assertEquals(ResponseCodeEnum.AUTH_LOGIN_FAILED.getErrorCode(), ex.getErrorCode());
        verify(loginAttemptGuard).recordFailure("nobody");
        verify(auditWriter).loginFailed("nobody", null, "bad_credentials");
    }

    @Test
    @DisplayName("登录:账号停用 → 403 + 审计(不记失败次数:停用不是密码错)")
    void loginDisabledAccount() {
        when(userMapper.selectByUsername("probe")).thenReturn(user("u_1", "probe", "disabled"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        BizException ex = assertThrows(BizException.class,
                () -> authService.login(loginReq("probe", "right")));

        assertEquals(ResponseCodeEnum.AUTH_ACCOUNT_DISABLED.getErrorCode(), ex.getErrorCode());
        verify(auditWriter).loginFailed("probe", "u_1", "account_disabled");
        verify(loginAttemptGuard, never()).recordFailure(anyString());
    }

    @Test
    @DisplayName("登录成功:清失败计数 + 记登录时间 + 签 token + 写审计")
    void loginSuccess() {
        when(userMapper.selectByUsername("probe")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        when(tokenProvider.issue(eq("u_1"), eq("probe"), any(), eq(true)))
                .thenReturn(new JwtTokenProvider.IssuedToken("jwt-token", "jti-9",
                        Instant.now(), Instant.now().plusSeconds(3600)));

        var rsp = authService.login(loginReq("probe", "right"));

        assertEquals("jwt-token", rsp.getToken());
        assertEquals("Bearer", rsp.getTokenType());
        assertEquals(Boolean.TRUE, rsp.getMustChangePassword());
        verify(loginAttemptGuard).reset("probe");
        verify(userMapper).touchLastLogin("u_1");
        verify(auditWriter).loginSuccess("u_1", "probe");
    }

    @Test
    @DisplayName("登出:吊销存储不可用 → 503(不能假装登出成功)")
    void logoutRevocationUnavailable() {
        authenticate("u_1");
        doThrow(new TokenRevocationUnavailableException("Redis 不可用"))
                .when(revocationStore).revokeToken(anyString(), any());

        BizException ex = assertThrows(BizException.class, () -> authService.logout());

        assertEquals(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE.getErrorCode(), ex.getErrorCode());
        assertEquals(503, ex.getHttpStatus().value());
        verify(auditWriter, never()).logout(anyString());
    }

    @Test
    @DisplayName("登出成功:吊销当前 token + 写审计")
    void logoutSuccess() {
        authenticate("u_1");

        authService.logout();

        verify(revocationStore).revokeToken(eq("jti-1"), any());
        verify(auditWriter).logout("u_1");
    }

    @Test
    @DisplayName("改密:原密码错 → 400 + 审计,不碰吊销也不改哈希")
    void changePasswordOldWrong() {
        authenticate("u_1");
        when(userMapper.selectByUserId("u_1")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);
        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("old");
        req.setNewPassword("new-password-123");

        BizException ex = assertThrows(BizException.class, () -> authService.changePassword(req));

        assertEquals(ResponseCodeEnum.AUTH_OLD_PASSWORD_WRONG.getErrorCode(), ex.getErrorCode());
        verify(auditWriter).passwordChangeFailed("u_1", "old_password_wrong");
        verify(revocationStore, never()).revokeAllForUser(anyString(), any(), any());
        verify(userMapper, never()).updatePassword(anyString(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("改密:新密码太短 / 与原密码相同 → 400 + 审计")
    void changePasswordNewInvalid() {
        authenticate("u_1");
        when(userMapper.selectByUserId("u_1")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("old");
        req.setNewPassword("short");

        BizException ex = assertThrows(BizException.class, () -> authService.changePassword(req));

        assertEquals(ResponseCodeEnum.AUTH_PASSWORD_INVALID.getErrorCode(), ex.getErrorCode());
        verify(auditWriter).passwordChangeFailed("u_1", "new_password_invalid");
        verify(userMapper, never()).updatePassword(anyString(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("改密:吊销存储不可用 → 503,且密码**没有**被改(先吊销后改哈希)")
    void changePasswordRevocationUnavailableLeavesPasswordUntouched() {
        authenticate("u_1");
        when(userMapper.selectByUserId("u_1")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        doThrow(new TokenRevocationUnavailableException("Redis 不可用"))
                .when(revocationStore).revokeAllForUser(anyString(), any(), any());
        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("old-password");
        req.setNewPassword("new-password-123");

        BizException ex = assertThrows(BizException.class, () -> authService.changePassword(req));

        assertEquals(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE.getErrorCode(), ex.getErrorCode());
        verify(userMapper, never()).updatePassword(anyString(), anyString(), anyBoolean());
        verify(auditWriter, never()).passwordChanged(anyString());
    }

    @Test
    @DisplayName("改密成功:先吊销全部旧 token,再改哈希,最后写审计")
    void changePasswordOrder() {
        authenticate("u_1");
        when(userMapper.selectByUserId("u_1")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        when(passwordEncoder.encode("new-password-123")).thenReturn("$2b$10$newhash");
        when(userMapper.updatePassword(eq("u_1"), eq("$2b$10$newhash"), eq(false))).thenReturn(1);
        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("old-password");
        req.setNewPassword("new-password-123");

        authService.changePassword(req);

        InOrder inOrder = inOrder(revocationStore, userMapper, auditWriter);
        inOrder.verify(revocationStore).revokeAllForUser(eq("u_1"), any(), any(Duration.class));
        inOrder.verify(userMapper).updatePassword("u_1", "$2b$10$newhash", false);
        inOrder.verify(auditWriter).passwordChanged("u_1");
    }

    @Test
    @DisplayName("改密:吊销成功但 UPDATE 影响 0 行(用户被并发删)→ 401,token 已吊销")
    void changePasswordUserGone() {
        authenticate("u_1");
        when(userMapper.selectByUserId("u_1")).thenReturn(user("u_1", "probe", "active"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("$2b$10$newhash");
        when(userMapper.updatePassword(anyString(), anyString(), anyBoolean())).thenReturn(0);
        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("old-password");
        req.setNewPassword("new-password-123");

        BizException ex = assertThrows(BizException.class, () -> authService.changePassword(req));

        assertEquals(ResponseCodeEnum.AUTH_TOKEN_INVALID.getErrorCode(), ex.getErrorCode());
    }
}

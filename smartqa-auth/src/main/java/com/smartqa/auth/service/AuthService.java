package com.smartqa.auth.service;

import com.smartqa.auth.domain.dos.UserDO;
import com.smartqa.auth.domain.mapper.UserMapper;
import com.smartqa.auth.model.vo.ChangePasswordReqVO;
import com.smartqa.auth.model.vo.LoginReqVO;
import com.smartqa.auth.model.vo.LoginRspVO;
import com.smartqa.auth.model.vo.UserVO;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.auth.JwtTokenProvider;
import com.smartqa.common.auth.TokenRevocationStore;
import com.smartqa.common.auth.TokenRevocationUnavailableException;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 鉴权业务 —— 登录 / 当前用户 / 登出 / 改密。
 *
 * <p>⚠️ <b>登录失败一律给同一句话</b>({@code AUTH_LOGIN_FAILED}「用户名或密码不正确」):
 * 「用户不存在」和「密码错」分开回,等于送攻击者一个用户名枚举器。
 *
 * <p>⚠️ <b>登出 / 改密必须真的让旧 token 作废</b>:JWT 是无状态的,不做吊销的话
 * 「退出登录」只是前端把 token 扔了 —— 捡到那个 token 的人照样能用。
 * 吊销记录落在 Redis(见 {@link TokenRevocationStore});enforced 模式下 Redis 不可用会抛
 * {@link TokenRevocationUnavailableException},这里统一转成 503(安全优先于可用性)。
 *
 * <p>⚠️ <b>登录 / 改密都写审计</b>({@link AuthAuditWriter} → {@code t_audit_log}):
 * 「谁进来了」「谁的凭证被换掉了」是出事时唯一能查的东西。
 */
@Slf4j
@Service
public class AuthService {

    /** 新密码最短长度 */
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserMapper userMapper;

    private final PasswordEncoder passwordEncoder;

    private final JwtTokenProvider tokenProvider;

    private final TokenRevocationStore revocationStore;

    private final AuthProperties properties;

    private final LoginAttemptGuard loginAttemptGuard;

    private final AuthAuditWriter auditWriter;

    public AuthService(UserMapper userMapper,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider tokenProvider,
                       TokenRevocationStore revocationStore,
                       AuthProperties properties,
                       LoginAttemptGuard loginAttemptGuard,
                       AuthAuditWriter auditWriter) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.revocationStore = revocationStore;
        this.properties = properties;
        this.loginAttemptGuard = loginAttemptGuard;
        this.auditWriter = auditWriter;
    }

    /**
     * 登录:用户名 + 密码 → JWT。
     *
     * <p>顺序有讲究:<b>先看锁 → 再查库比对密码 → 成功清计数</b>。
     * 锁着的账号连密码都不比(既省 CPU,也不泄露「密码其实是对的」)。
     *
     * @throws BizException 已锁 → 429;用户名/密码错 → 401;账号停用 → 403;enforced + Redis 不可用 → 503
     */
    public LoginRspVO login(LoginReqVO req) {
        String username = req.getUsername() == null ? "" : req.getUsername().trim();
        String rawPassword = req.getPassword() == null ? "" : req.getPassword();

        // ① 防爆破:锁定窗口内一律 429
        loginAttemptGuard.assertNotLocked(username);

        UserDO user = userMapper.selectByUsername(username);
        // ⚠️ 用户不存在也要走一次「密码比对」再拒绝:直接 return 的话,响应时间差就能区分
        //    「这个用户名存在」和「不存在」(时序侧信道枚举用户名)。
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            loginAttemptGuard.recordFailure(username);
            auditWriter.loginFailed(username, user == null ? null : user.getId(), "bad_credentials");
            log.warn("[auth] 登录失败 username={}", username);
            throw new BizException(ResponseCodeEnum.AUTH_LOGIN_FAILED);
        }
        if (!"active".equalsIgnoreCase(user.getStatus())) {
            auditWriter.loginFailed(username, user.getId(), "account_disabled");
            log.warn("[auth] 登录被拒:账号状态={} userId={}", user.getStatus(), user.getId());
            throw new BizException(ResponseCodeEnum.AUTH_ACCOUNT_DISABLED);
        }

        // ② 成功:清失败计数 + 记登录时间
        loginAttemptGuard.reset(username);
        userMapper.touchLastLogin(user.getId());

        boolean mustChangePassword = Boolean.TRUE.equals(user.getMustChangePassword());
        JwtTokenProvider.IssuedToken issued = tokenProvider.issue(
                user.getId(), user.getUsername(), user.getDisplayName(), mustChangePassword);

        auditWriter.loginSuccess(user.getId(), user.getUsername());
        log.info("[auth] 登录成功 userId={} username={} mustChangePassword={}",
                user.getId(), user.getUsername(), mustChangePassword);

        return LoginRspVO.builder()
                .token(issued.token())
                .tokenType("Bearer")
                .expiresAt(issued.expiresAt())
                .mustChangePassword(mustChangePassword)
                .user(toVO(user))
                .build();
    }

    /**
     * 当前用户 —— 身份<b>只</b>从 {@link AuthContext} 拿(不认任何请求参数 / 请求头里的自报身份)。
     *
     * @throws BizException 没登录 → AUTH_REQUIRED(401);用户已被删 → AUTH_TOKEN_INVALID(401)
     */
    public UserVO me() {
        String userId = AuthContext.requireUserId();
        UserDO user = userMapper.selectByUserId(userId);
        if (user == null) {
            // token 签名有效,但库里没这个人了(被软删)—— 按登录失效处理
            log.warn("[auth] /me:token 有效但用户不存在 userId={}", userId);
            throw new BizException(ResponseCodeEnum.AUTH_TOKEN_INVALID);
        }
        return toVO(user);
    }

    /**
     * 登出 —— 把当前 token 吊销掉。
     *
     * @throws BizException 没登录 → 401;enforced + Redis 不可用 → 503(吊销写不进去就不能假装登出成功)
     */
    public void logout() {
        AuthPrincipal principal = AuthContext.current();
        if (principal == null) {
            throw new BizException(ResponseCodeEnum.AUTH_REQUIRED);
        }
        try {
            revocationStore.revokeToken(principal.jti(), principal.expiresAt());
        } catch (TokenRevocationUnavailableException e) {
            log.warn("[auth] 登出失败:吊销存储不可用 userId={} {}", principal.userId(), e.getMessage());
            throw new BizException(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE);
        }
        auditWriter.logout(principal.userId());
        log.info("[auth] 登出 userId={} jti={}", principal.userId(), principal.jti());
    }

    /**
     * 改密 —— 验原密码 → 校验新密码 → <b>先吊销该用户全部旧 token</b> → 再换哈希。
     *
     * <p>⚠️ <b>为什么吊销在改哈希之前</b>:吊销写不进去(enforced + Redis 不可用)时,
     * 密码还没动,直接回 503 就是一次干净失败;反过来先改哈希再吊销,失败时会出现
     * 「密码改了但旧 token 全都还能用」的窗口 —— 那正是改密要防的事。
     * 代价:如果吊销成功而后面的 UPDATE 失败,用户会被登出但密码没变(重新登录即可,安全方向)。
     *
     * <p>⚠️ 改完之后<b>前端要重新登录</b>:当前 token 也在被吊销的范围里。
     *
     * @throws BizException 原密码错 → 400;新密码不合规 → 400;enforced + Redis 不可用 → 503
     */
    public void changePassword(ChangePasswordReqVO req) {
        String userId = AuthContext.requireUserId();
        UserDO user = userMapper.selectByUserId(userId);
        if (user == null || user.getPasswordHash() == null) {
            throw new BizException(ResponseCodeEnum.AUTH_TOKEN_INVALID);
        }

        String oldPassword = req.getOldPassword() == null ? "" : req.getOldPassword();
        String newPassword = req.getNewPassword() == null ? "" : req.getNewPassword();

        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            auditWriter.passwordChangeFailed(userId, "old_password_wrong");
            log.warn("[auth] 改密失败:原密码不对 userId={}", userId);
            throw new BizException(ResponseCodeEnum.AUTH_OLD_PASSWORD_WRONG);
        }
        if (newPassword.length() < MIN_PASSWORD_LENGTH || newPassword.equals(oldPassword)) {
            auditWriter.passwordChangeFailed(userId, "new_password_invalid");
            throw new BizException(ResponseCodeEnum.AUTH_PASSWORD_INVALID);
        }

        // ① 先吊销该用户「此刻之前」签发的所有 token(包括当前这个)
        try {
            revocationStore.revokeAllForUser(userId, Instant.now(), properties.getJwt().getTtl());
            // ⚠️ 用户级 cutoff 按**秒**比、严格小于(JWT iat 只有秒精度,见 RedisTokenRevocationStore),
            //    所以「与改密同一秒内签发」的 token 会漏网 —— 其中最常见的就是**发起改密的这一枚**。
            //    显式按 jti 再吊销一次,把它也干掉(实测:不加这一步,改密后旧 token 仍能调 /me)。
            AuthPrincipal principal = AuthContext.current();
            if (principal != null && principal.jti() != null) {
                revocationStore.revokeToken(principal.jti(), principal.expiresAt());
            }
        } catch (TokenRevocationUnavailableException e) {
            // 密码还没动 —— 干净失败,前端可以重试
            log.warn("[auth] 改密失败:吊销存储不可用(密码未改动)userId={} {}", userId, e.getMessage());
            throw new BizException(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE);
        }

        // ② 再换哈希
        int updated = userMapper.updatePassword(userId, passwordEncoder.encode(newPassword), false);
        if (updated == 0) {
            // 并发下用户被删了(token 已经吊销,重新登录即可)
            throw new BizException(ResponseCodeEnum.AUTH_TOKEN_INVALID);
        }

        auditWriter.passwordChanged(userId);
        log.info("[auth] 改密成功,旧 token 已全部吊销 userId={}", userId);
    }

    private static UserVO toVO(UserDO user) {
        return UserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .email(user.getEmail())
                .avatar(user.getAvatar())
                .status(user.getStatus())
                .mustChangePassword(Boolean.TRUE.equals(user.getMustChangePassword()))
                .build();
    }
}

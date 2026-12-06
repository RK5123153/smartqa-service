package com.smartqa.auth.service;

import com.smartqa.auth.domain.mapper.AuthAuditMapper;
import com.smartqa.common.utils.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 鉴权审计写入 —— 登录 / 登出 / 改密都留一条 {@code t_audit_log}。
 *
 * <p>为什么值得单独写:登录是「谁进来了」的唯一凭证,改密是「凭证被换掉」的唯一凭证。
 * 没有这两条,出了事(账号被冒用、密码被改)就查不出是谁、什么时候、从哪个接口进来的。
 *
 * <p>⚠️ <b>绝不记密码 / token</b>:details 里只放登录名、失败原因这类排查用的信息。
 *
 * <p>⚠️ <b>写审计失败不阻断业务</b>(catch + ERROR):登录成功却因为审计表写不进去而回滚,
 * 是把「留痕」凌驾在「能用」之上;代价是这段时间的登录没有留痕 —— 所以那条 ERROR 必须能被监控抓到。
 */
@Slf4j
@Component
public class AuthAuditWriter {

    /** 动作名:规范 {@code <域>.<动作>} */
    private static final String ACTION_LOGIN = "auth.login";
    private static final String ACTION_LOGOUT = "auth.logout";
    private static final String ACTION_PASSWORD_CHANGE = "auth.password_change";

    /** 路径列是 varchar(255),超了截断(别让写审计自己抛异常) */
    private static final int MAX_PATH_LENGTH = 255;

    private final AuthAuditMapper auditMapper;

    public AuthAuditWriter(AuthAuditMapper auditMapper) {
        this.auditMapper = auditMapper;
    }

    /** 登录成功 */
    public void loginSuccess(String userId, String username) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("username", username);
        write(ACTION_LOGIN, "success", userId, userId, details);
    }

    /**
     * 登录失败 —— <b>用户不存在时 actor 为 null</b>(不能靠审计把「哪些用户名存在」泄露出去,
     * 但服务端留痕还是要的:details 里带登录名,排查时能对上)。
     *
     * @param reason bad_credentials / account_disabled / locked
     */
    public void loginFailed(String username, String userId, String reason) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("username", username);
        details.put("reason", reason);
        write(ACTION_LOGIN, "failed", userId, userId, details);
    }

    /** 登出 */
    public void logout(String userId) {
        write(ACTION_LOGOUT, "success", userId, userId, Map.of());
    }

    /** 改密成功 */
    public void passwordChanged(String userId) {
        write(ACTION_PASSWORD_CHANGE, "success", userId, userId, Map.of());
    }

    /**
     * 改密失败。
     *
     * @param reason old_password_wrong / new_password_invalid
     */
    public void passwordChangeFailed(String userId, String reason) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reason", reason);
        write(ACTION_PASSWORD_CHANGE, "failed", userId, userId, details);
    }

    private void write(String action, String outcome, String actorUserId, String targetUserId,
                       Map<String, Object> details) {
        String[] request = currentRequest();
        try {
            auditMapper.insertAuthAudit(
                    null,                       // tenant_id:鉴权不绑空间
                    actorUserId,
                    null,                       // actor_role:鉴权域没有组织角色
                    action,
                    "auth",                     // scope_type
                    null,                       // scope_id
                    "user",                     // target_type
                    targetUserId,
                    targetUserId,
                    request[0],
                    request[1],
                    outcome,
                    JsonUtil.toJsonString(details));
        } catch (RuntimeException e) {
            // ⚠️ 不阻断业务,但必须留 ERROR:这段时间的鉴权动作没有留痕
            log.error("[auth-audit] 写审计失败(不阻断业务) action={} outcome={} actor={}: {}",
                    action, outcome, actorUserId, e.getMessage(), e);
        }
    }

    /** 当前请求的 path / method(拿不到就都是 null —— 比如被异步线程调用时) */
    private static String[] currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return new String[]{null, null};
        }
        HttpServletRequest request = servletAttributes.getRequest();
        if (request == null) {
            return new String[]{null, null};
        }
        String path = request.getRequestURI();
        if (path != null && path.length() > MAX_PATH_LENGTH) {
            path = path.substring(0, MAX_PATH_LENGTH);
        }
        return new String[]{path, request.getMethod()};
    }
}

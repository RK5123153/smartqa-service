package com.smartqa.common.auth;

import java.time.Instant;

/**
 * 已通过校验的身份 —— JWT 里解出来的东西,请求期间放在 {@link AuthContext} 里。
 *
 * @param userId            用户 ID(t_user.id 的字符串形态;<b>唯一可信的身份来源</b>)
 * @param username          登录名
 * @param displayName       展示名(可能为 null)
 * @param jti               token 唯一 ID —— 登出时按它吊销
 * @param issuedAt          签发时间
 * @param expiresAt         过期时间
 * @param mustChangePassword 初始密码是否还没改(true = 除改密类端点外一律 403)
 */
public record AuthPrincipal(
        String userId,
        String username,
        String displayName,
        String jti,
        Instant issuedAt,
        Instant expiresAt,
        boolean mustChangePassword) {
}

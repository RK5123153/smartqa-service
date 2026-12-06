package com.smartqa.auth.model.vo;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginRspVO {

    /** JWT —— 前端放进 {@code Authorization: Bearer <token>} */
    private String token;

    /** 固定 "Bearer"(前端照着拼请求头) */
    private String tokenType;

    /** token 过期时间 */
    private Instant expiresAt;

    /** 初始密码还没改 → 前端必须先跳改密页(后端 enforced 模式下也会拦其它端点) */
    private Boolean mustChangePassword;

    /** 当前用户信息 */
    private UserVO user;
}

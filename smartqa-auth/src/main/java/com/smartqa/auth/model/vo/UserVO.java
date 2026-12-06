package com.smartqa.auth.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户信息(登录响应里带一份,{@code GET /v1/auth/me} 也返回它)。
 *
 * <p>⚠️ <b>绝不包含 {@code passwordHash}</b> —— 出参 VO 是可以直接被序列化成 JSON 甩给前端的,
 * 密码哈希出现在这里等于把哈希送出去(离线爆破就靠它)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserVO {

    /** 用户 ID(前端后续所有请求的身份都来自 token,这个只是展示用) */
    private String id;

    /** 登录名 */
    private String username;

    /** 展示名 */
    private String displayName;

    /** 邮箱 */
    private String email;

    /** 头像 */
    private String avatar;

    /** 状态:active / disabled / locked */
    private String status;

    /** 初始密码是否还没改 —— 前端据此强制跳改密页 */
    private Boolean mustChangePassword;
}

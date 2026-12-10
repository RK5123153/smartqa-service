package com.smartqa.auth.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录用户 DO —— 对应表 {@code t_user}(见 {@code deploy/db/50_auth_user.sql})。
 *
 * <p>⚠️ <b>{@code id} 是 varchar(64) 且由调用方给</b>({@link IdType#INPUT}),不是自增:
 * 现有数据里的 user_id 本来就是不透明字符串('default-user' / 'u_01daf2b30b24' / '0' …),
 * 种子脚本要把它们<b>原样</b>搬进来,换一套 ID 等于让所有历史数据对不上号。
 *
 * <p>⚠️ 时间字段用 {@link Instant};软删手写 {@code deleted = false},不用 {@code @TableLogic}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_user")
public class UserDO {

    /** 用户 ID(不透明字符串;JWT 的 sub 就是它) */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 登录名(唯一,软删后不占坑) */
    private String username;

    /** BCrypt 哈希 —— <b>绝不存明文</b> */
    private String passwordHash;

    /** 展示名 */
    private String displayName;

    /** 邮箱 */
    private String email;

    /** 头像 */
    private String avatar;

    /** 状态:active / disabled / locked */
    private String status;

    /** 初始密码是否还没改(true = 除改密类端点外一律 403) */
    private Boolean mustChangePassword;

    /** 最后登录时间 */
    private Instant lastLoginAt;

    /** 软删标记 */
    private Boolean deleted;

    /** 软删时间 */
    private Instant deletedTime;

    /** 创建时间(数据库默认值 CURRENT_TIMESTAMP) */
    private Instant createTime;

    /** 更新时间 */
    private Instant updateTime;
}

package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 审计日志 DO —— 对应表 {@code t_audit_log}。
 *
 * <p>记「谁 / 何时 / 对什么 / 做了什么 / 结果」:
 * <ul>
 *   <li>{@code action} —— 规范 {@code <域>.<动作>}(org.* / member.* / tenant.* / apikey.* / agent.*);</li>
 *   <li>{@code outcome} —— 六档:accepted / success / failed / partial / canceled / denied;</li>
 *   <li>{@code details} —— jsonb 扩展位。</li>
 * </ul>
 *
 * <p>🔴 <b>{@code details} 里不许出现明文密钥 / 密码 / token</b>:写进去之前统一过一遍
 * 掩码(见 impl-org 的审计写入入口)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_audit_log")
public class AuditLogDO {

    /**
     * 审计日志 ID(自增;也是游标分页的锚点)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 空间 ID(可空 —— 平台级操作没有空间)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID
     */
    private String actorUserId;

    /**
     * 操作者当时的角色
     */
    private String actorRole;

    /**
     * 动作,规范 {@code <域>.<动作>}
     */
    private String action;

    /**
     * 作用域类型(如 organization / tenant / api_key)
     */
    private String scopeType;

    /**
     * 作用域 ID
     */
    private String scopeId;

    /**
     * 目标类型
     */
    private String targetType;

    /**
     * 目标 ID
     */
    private String targetId;

    /**
     * 目标用户 ID
     */
    private String targetUserId;

    /**
     * 请求路径
     */
    private String requestPath;

    /**
     * 请求方法
     */
    private String requestMethod;

    /**
     * 结果:accepted / success / failed / partial / canceled / denied
     */
    private String outcome;

    /**
     * 扩展信息(JSON 对象文本)
     */
    private String details;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 发生时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;
}

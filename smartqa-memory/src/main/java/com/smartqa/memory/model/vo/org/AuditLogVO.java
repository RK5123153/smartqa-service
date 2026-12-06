package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.AuditLogDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 审计日志 —— 出参(E-12)。
 *
 * <p>🔴 <b>{@code details} 里不会出现明文密钥 / 密码 / token</b>:
 * 写进去之前统一过了掩码(见审计写入入口的脱敏逻辑)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogVO {

    /**
     * 审计日志 ID(游标锚点)
     */
    private Long id;

    /**
     * 空间 ID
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
     * 作用域类型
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
     * 扩展信息
     */
    private Map<String, Object> details;

    /**
     * 发生时间
     */
    private LocalDateTime createTime;

    /**
     * 从 DO 拼出 VO(jsonb 字段在这里反序列化成 Map)。
     */
    public static AuditLogVO of(AuditLogDO log) {
        Map<String, Object> details = new LinkedHashMap<>();
        if (log.getDetails() != null && !log.getDetails().isBlank()) {
            Map<String, Object> parsed = JsonUtil.parseMap(log.getDetails(), String.class, Object.class);
            if (parsed != null) {
                details = parsed;
            }
        }
        return AuditLogVO.builder()
                .id(log.getId())
                .tenantId(log.getTenantId())
                .actorUserId(log.getActorUserId())
                .actorRole(log.getActorRole())
                .action(log.getAction())
                .scopeType(log.getScopeType())
                .scopeId(log.getScopeId())
                .targetType(log.getTargetType())
                .targetId(log.getTargetId())
                .targetUserId(log.getTargetUserId())
                .requestPath(log.getRequestPath())
                .requestMethod(log.getRequestMethod())
                .outcome(log.getOutcome())
                .details(details)
                .createTime(DateTimeUtil.toLocalDateTime(log.getCreateTime()))
                .build();
    }
}

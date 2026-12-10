package com.smartqa.auth.domain.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 鉴权审计 Mapper —— 直接写 {@code t_audit_log}(表在 pg_chat,和 {@code t_user} 同库)。
 *
 * <p>⚠️ <b>为什么不复用 memory 的 AuditLogMapper / AuditLogService</b>:那会引入
 * smartqa-auth → smartqa-memory 的跨模块依赖(业务模块之间只允许依赖 smartqa-common,
 * ArchUnit 会拦)。所以这里自己写一个只做 INSERT 的 mapper,<b>列名与现有表逐列对齐</b>
 * (见 {@code deploy/db/40_memory_org.sql} 的 {@code t_audit_log})。
 *
 * <p>⚠️ 只 INSERT、不 SELECT、不 UPDATE:审计日志是只追加的,查询归 memory 的审计接口。
 */
public interface AuthAuditMapper {

    /**
     * 写一条审计日志。
     *
     * @param action  规范 {@code <域>.<动作>}:auth.login / auth.logout / auth.password_change
     * @param outcome accepted | success | failed | partial | canceled | denied
     * @param details JSONB 字符串 —— <b>绝不许放密码 / token</b>
     */
    @Insert("""
            INSERT INTO t_audit_log
                   (tenant_id, actor_user_id, actor_role, action, scope_type, scope_id,
                    target_type, target_id, target_user_id, request_path, request_method,
                    outcome, details, deleted, create_time)
            VALUES (CAST(#{tenantId} AS bigint), #{actorUserId}, #{actorRole}, #{action},
                    #{scopeType}, #{scopeId}, #{targetType}, #{targetId}, #{targetUserId},
                    #{requestPath}, #{requestMethod}, #{outcome},
                    CAST(#{details} AS jsonb), false, now())
            """)
    int insertAuthAudit(@Param("tenantId") Long tenantId,
                        @Param("actorUserId") String actorUserId,
                        @Param("actorRole") String actorRole,
                        @Param("action") String action,
                        @Param("scopeType") String scopeType,
                        @Param("scopeId") String scopeId,
                        @Param("targetType") String targetType,
                        @Param("targetId") String targetId,
                        @Param("targetUserId") String targetUserId,
                        @Param("requestPath") String requestPath,
                        @Param("requestMethod") String requestMethod,
                        @Param("outcome") String outcome,
                        @Param("details") String details);
}

package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.AuditLogDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 审计日志 Mapper —— 对应表 {@code t_audit_log}。
 *
 * <p>游标分页({@code afterId} + {@code limit}),不用 offset —— 审计日志是只追加的,
 * 越翻越老,offset 会越翻越慢。
 */
public interface AuditLogMapper extends BaseMapper<AuditLogDO> {

    /**
     * 写一条审计日志。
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
    int insertAuditLog(AuditLogDO auditLog);

    /**
     * 审计日志列表(游标分页)—— 按 id 倒序。
     *
     * @param afterId 游标:只取 id < afterId 的行(为空则从头取最新的)
     */
    @Select("""
            SELECT id, tenant_id, actor_user_id, actor_role, action, scope_type, scope_id,
                   target_type, target_id, target_user_id, request_path, request_method,
                   outcome, details::text AS details, deleted, create_time
              FROM t_audit_log
             WHERE deleted = false
               AND (CAST(#{tenantId} AS bigint) IS NULL OR tenant_id = CAST(#{tenantId} AS bigint))
               AND (CAST(#{afterId} AS bigint) IS NULL OR id < CAST(#{afterId} AS bigint))
               AND (CAST(#{action} AS text) IS NULL OR action = CAST(#{action} AS text))
               AND (CAST(#{outcome} AS text) IS NULL OR outcome = CAST(#{outcome} AS text))
               AND (CAST(#{actor} AS text) IS NULL OR actor_user_id = CAST(#{actor} AS text))
             ORDER BY id DESC
             LIMIT #{limit}
            """)
    List<AuditLogDO> listAuditLogs(@Param("tenantId") Long tenantId,
                                   @Param("afterId") Long afterId,
                                   @Param("action") String action,
                                   @Param("outcome") String outcome,
                                   @Param("actor") String actor,
                                   @Param("limit") int limit);
}

package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.OrgAgentShareDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 组织智能体共享 Mapper —— 对应表 {@code t_org_agent_share}。
 *
 * <p>⚠️ {@code organization_id} / {@code id} 是 uuid 列;{@code scope_kb} / {@code scope_mcp}
 * 是 jsonb 列 —— 读用 {@code ::text AS …},写用 {@code CAST(#{…} AS jsonb)}。
 */
public interface OrgAgentShareMapper extends BaseMapper<OrgAgentShareDO> {

    /**
     * 共享列表(分页)。
     */
    @Select("""
            SELECT id, organization_id, agent_id, agent_name, agent_avatar, permission,
                   shared_by_user_id, shared_by_username, source_tenant_id,
                   scope_kb::text AS scope_kb, scope_kb_count, scope_web_search,
                   scope_mcp::text AS scope_mcp, scope_mcp_count,
                   deleted, create_time, update_time
              FROM t_org_agent_share
             WHERE organization_id = CAST(#{organizationId} AS uuid) AND deleted = false
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<OrgAgentShareDO> listByOrg(@Param("organizationId") String organizationId,
                                    @Param("limit") int limit,
                                    @Param("offset") long offset);

    /**
     * 共享总数。
     */
    @Select("""
            SELECT count(*) FROM t_org_agent_share
             WHERE organization_id = CAST(#{organizationId} AS uuid) AND deleted = false
            """)
    long countByOrg(@Param("organizationId") String organizationId);

    /**
     * 按 ID 查一条共享记录。
     */
    @Select("""
            SELECT id, organization_id, agent_id, agent_name, agent_avatar, permission,
                   shared_by_user_id, shared_by_username, source_tenant_id,
                   scope_kb::text AS scope_kb, scope_kb_count, scope_web_search,
                   scope_mcp::text AS scope_mcp, scope_mcp_count,
                   deleted, create_time, update_time
              FROM t_org_agent_share
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    OrgAgentShareDO selectById(@Param("id") String id);

    /**
     * 查某组织下共享的某个智能体(判重)。
     */
    @Select("""
            SELECT id, organization_id, agent_id, agent_name, agent_avatar, permission,
                   shared_by_user_id, shared_by_username, source_tenant_id,
                   scope_kb::text AS scope_kb, scope_kb_count, scope_web_search,
                   scope_mcp::text AS scope_mcp, scope_mcp_count,
                   deleted, create_time, update_time
              FROM t_org_agent_share
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND agent_id = #{agentId} AND deleted = false
             LIMIT 1
            """)
    OrgAgentShareDO selectByOrgAndAgent(@Param("organizationId") String organizationId,
                                        @Param("agentId") String agentId);

    /**
     * 插入一条共享记录 —— uuid 主键由应用侧给。
     */
    @Insert("""
            INSERT INTO t_org_agent_share
                   (id, organization_id, agent_id, agent_name, agent_avatar, permission,
                    shared_by_user_id, shared_by_username, source_tenant_id,
                    scope_kb, scope_kb_count, scope_web_search, scope_mcp, scope_mcp_count,
                    deleted, create_time, update_time)
            VALUES (CAST(#{id} AS uuid), CAST(#{organizationId} AS uuid), #{agentId}, #{agentName},
                    #{agentAvatar}, #{permission}, #{sharedByUserId}, #{sharedByUsername},
                    #{sourceTenantId},
                    CAST(#{scopeKb} AS jsonb), #{scopeKbCount}, #{scopeWebSearch},
                    CAST(#{scopeMcp} AS jsonb), #{scopeMcpCount},
                    false, now(), now())
            """)
    int insertAgentShare(OrgAgentShareDO share);

    /**
     * 软删一条共享记录。
     */
    @Update("""
            UPDATE t_org_agent_share
               SET deleted = true, update_time = now()
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int softDeleteById(@Param("id") String id);
}

package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.OrganizationDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 组织 Mapper —— 对应表 {@code t_organization}。
 *
 * <p>⚠️ <b>uuid 列必须 CAST</b>:{@code id} 是 uuid 类型,MyBatis 绑字符串时会发
 * {@code varchar},PG 会报 {@code operator does not exist: uuid = character varying} ——
 * 所以所有比对都写成 {@code id = CAST(#{id} AS uuid)}。
 *
 * <p>⚠️ 软删不用 {@code @TableLogic},条件一律手写 {@code deleted = false}。
 */
public interface OrganizationMapper extends BaseMapper<OrganizationDO> {

    /**
     * 按 ID 查一个未删除的组织。
     */
    @Select("""
            SELECT o.*,
                   (SELECT count(*) FROM t_organization_member m
                     WHERE m.organization_id = o.id AND m.deleted = false) AS member_count,
                   (SELECT count(*) FROM t_org_agent_share s
                     WHERE s.organization_id = o.id AND s.deleted = false) AS agent_share_count,
                   (SELECT count(*) FROM t_org_join_request r
                     WHERE r.organization_id = o.id AND r.deleted = false AND r.status = 'pending') AS pending_join_request_count
              FROM t_organization o
             WHERE o.id = CAST(#{id} AS uuid) AND o.deleted = false
            """)
    OrganizationDO selectById(@Param("id") String id);

    /**
     * 同名组织数 —— 用于「已经有同名的组织了」(20062)。
     *
     * @param excludeId 要排除的组织 ID(改名时排除自己,可空)
     */
    @Select("""
            SELECT count(*)
              FROM t_organization
             WHERE deleted = false
               AND lower(name) = lower(#{name})
               AND (CAST(#{excludeId} AS uuid) IS NULL OR id <> CAST(#{excludeId} AS uuid))
            """)
    int countByName(@Param("name") String name, @Param("excludeId") String excludeId);

    /**
     * 插入一个组织 —— 时间列走数据库默认值,uuid 主键由应用侧给。
     */
    @Insert("""
            INSERT INTO t_organization
                   (id, code, name, description, avatar, owner_user_id, owner_tenant_id,
                    invite_code, invite_code_expires_at, invite_code_validity_days,
                    require_approval, searchable, member_limit, deleted, create_time, update_time)
            VALUES (CAST(#{id} AS uuid), #{code}, #{name}, #{description}, #{avatar},
                    #{ownerUserId}, #{ownerTenantId}, #{inviteCode}, #{inviteCodeExpiresAt},
                    #{inviteCodeValidityDays}, #{requireApproval}, #{searchable}, #{memberLimit},
                    false, now(), now())
            """)
    int insertOrganization(OrganizationDO organization);

    /**
     * 局部更新组织 —— 只改传进来的列(没传的保持原值)。
     *
     * <p>⚠️ <b>用 {@code COALESCE(#{x}, 列)} 而不是「动态拼 SET」</b>:动态拼 SET 要在
     * Java 里判断一堆 null,漏一个就把用户没打算改的字段清空了。这里统一 COALESCE,
     * 代价是「把某列显式设成 null」做不到 —— 而这几个字段没有「显式清空」的业务需求。
     */
    @Update("""
            UPDATE t_organization
               SET name             = COALESCE(#{name}, name),
                   description      = COALESCE(#{description}, description),
                   avatar           = COALESCE(#{avatar}, avatar),
                   invite_code      = COALESCE(#{inviteCode}, invite_code),
                   invite_code_expires_at = COALESCE(#{inviteCodeExpiresAt}, invite_code_expires_at),
                   invite_code_validity_days = COALESCE(#{inviteCodeValidityDays}, invite_code_validity_days),
                   require_approval = COALESCE(#{requireApproval}, require_approval),
                   searchable       = COALESCE(#{searchable}, searchable),
                   member_limit     = COALESCE(#{memberLimit}, member_limit),
                   update_time      = now()
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updateOrganization(OrganizationDO organization);

    /**
     * 软删组织。
     */
    @Update("""
            UPDATE t_organization
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int softDeleteById(@Param("id") String id);

    /**
     * 按邀请码查组织(未删除)—— D-10 用它换组织。
     */
    @Select("""
            SELECT o.*,
                   (SELECT count(*) FROM t_organization_member m
                     WHERE m.organization_id = o.id AND m.deleted = false) AS member_count,
                   (SELECT count(*) FROM t_org_agent_share s
                     WHERE s.organization_id = o.id AND s.deleted = false) AS agent_share_count,
                   (SELECT count(*) FROM t_org_join_request r
                     WHERE r.organization_id = o.id AND r.deleted = false AND r.status = 'pending') AS pending_join_request_count
              FROM t_organization o
             WHERE o.invite_code = CAST(#{inviteCode} AS text)
               AND o.deleted = false
            """)
    OrganizationDO selectByInviteCode(@Param("inviteCode") String inviteCode);

    /**
     * 刷新邀请码与有效期。
     */
    @Update("""
            UPDATE t_organization
               SET invite_code = #{inviteCode},
                   invite_code_expires_at = #{inviteCodeExpiresAt},
                   invite_code_validity_days = #{inviteCodeValidityDays},
                   update_time = now()
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updateInviteCode(OrganizationDO organization);

    /**
     * 组织列表(分页)—— 带成员数 / 智能体共享数 / 待审申请数三个徽章。
     *
     * @param scopeMine   「我参与的」过滤(我是成员之一)
     * @param scopeShared 「别人共享给我的」过滤(我是成员,且组织不是我创建的)
     */
    @Select("""
            SELECT o.id, o.code, o.name, o.description, o.avatar, o.owner_user_id, o.owner_tenant_id,
                   o.invite_code, o.invite_code_expires_at, o.invite_code_validity_days,
                   o.require_approval, o.searchable, o.member_limit, o.deleted, o.deleted_time,
                   o.create_time, o.update_time,
                   (SELECT count(*) FROM t_organization_member m
                     WHERE m.organization_id = o.id AND m.deleted = false) AS member_count,
                   (SELECT count(*) FROM t_org_agent_share s
                     WHERE s.organization_id = o.id AND s.deleted = false) AS agent_share_count,
                   (SELECT count(*) FROM t_org_join_request r
                     WHERE r.organization_id = o.id AND r.deleted = false AND r.status = 'pending') AS pending_join_request_count
              FROM t_organization o
             WHERE o.deleted = false
               AND (NOT #{scopeMine} OR EXISTS (
                        SELECT 1 FROM t_organization_member m
                         WHERE m.organization_id = o.id AND m.deleted = false AND m.user_id = #{operatorUserId}))
               AND (NOT #{scopeShared} OR (EXISTS (
                        SELECT 1 FROM t_organization_member m
                         WHERE m.organization_id = o.id AND m.deleted = false AND m.user_id = #{operatorUserId})
                    AND o.owner_user_id IS DISTINCT FROM #{operatorUserId}))
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(o.name) LIKE lower('%' || CAST(#{keyword} AS text) || '%')
                    OR lower(COALESCE(o.description, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
             ORDER BY o.update_time DESC, o.id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<OrganizationDO> listOrganizations(@Param("operatorUserId") String operatorUserId,
                                           @Param("keyword") String keyword,
                                           @Param("scopeMine") boolean scopeMine,
                                           @Param("scopeShared") boolean scopeShared,
                                           @Param("limit") int limit,
                                           @Param("offset") long offset);

    /**
     * 组织列表的总数 —— <b>过滤条件必须和 {@link #listOrganizations} 完全一致</b>,
     * 否则「共 N 条」和翻到底的条数对不上。
     */
    @Select("""
            SELECT count(*)
              FROM t_organization o
             WHERE o.deleted = false
               AND (NOT #{scopeMine} OR EXISTS (
                        SELECT 1 FROM t_organization_member m
                         WHERE m.organization_id = o.id AND m.deleted = false AND m.user_id = #{operatorUserId}))
               AND (NOT #{scopeShared} OR (EXISTS (
                        SELECT 1 FROM t_organization_member m
                         WHERE m.organization_id = o.id AND m.deleted = false AND m.user_id = #{operatorUserId})
                    AND o.owner_user_id IS DISTINCT FROM #{operatorUserId}))
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(o.name) LIKE lower('%' || CAST(#{keyword} AS text) || '%')
                    OR lower(COALESCE(o.description, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
            """)
    long countOrganizations(@Param("operatorUserId") String operatorUserId,
                            @Param("keyword") String keyword,
                            @Param("scopeMine") boolean scopeMine,
                            @Param("scopeShared") boolean scopeShared);

    /**
     * 可搜索的组织(D-13)—— 只返回 {@code searchable = true} 的。
     */
    @Select("""
            SELECT o.id, o.code, o.name, o.description, o.avatar, o.owner_user_id, o.owner_tenant_id,
                   o.invite_code, o.invite_code_expires_at, o.invite_code_validity_days,
                   o.require_approval, o.searchable, o.member_limit, o.deleted, o.deleted_time,
                   o.create_time, o.update_time,
                   (SELECT count(*) FROM t_organization_member m
                     WHERE m.organization_id = o.id AND m.deleted = false) AS member_count,
                   (SELECT count(*) FROM t_org_agent_share s
                     WHERE s.organization_id = o.id AND s.deleted = false) AS agent_share_count,
                   (SELECT count(*) FROM t_org_join_request r
                     WHERE r.organization_id = o.id AND r.deleted = false AND r.status = 'pending') AS pending_join_request_count
              FROM t_organization o
             WHERE o.deleted = false
               AND o.searchable = true
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(o.name) LIKE lower('%' || CAST(#{keyword} AS text) || '%')
                    OR lower(COALESCE(o.description, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
             ORDER BY o.update_time DESC, o.id DESC
             LIMIT #{limit}
            """)
    List<OrganizationDO> searchOrganizations(@Param("keyword") String keyword, @Param("limit") int limit);
}

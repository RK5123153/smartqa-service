package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.OrganizationMemberDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 组织成员 Mapper —— 对应表 {@code t_organization_member}。
 *
 * <p>⚠️ {@code organization_id} 是 uuid 列,比对一律 {@code CAST(#{organizationId} AS uuid)}。
 */
public interface OrganizationMemberMapper extends BaseMapper<OrganizationMemberDO> {

    /**
     * 查某组织里的某个成员。
     */
    @Select("""
            SELECT * FROM t_organization_member
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND user_id = #{userId} AND deleted = false
            """)
    OrganizationMemberDO selectByOrgAndUser(@Param("organizationId") String organizationId,
                                            @Param("userId") String userId);

    /**
     * 查某组织里挂在某个空间下的成员(D-9 那种「按 tenantId 移除」的入口)。
     */
    @Select("""
            SELECT * FROM t_organization_member
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND tenant_id = #{tenantId} AND deleted = false
             ORDER BY id ASC
            """)
    List<OrganizationMemberDO> listByOrgAndTenant(@Param("organizationId") String organizationId,
                                                  @Param("tenantId") Long tenantId);

    /**
     * 组织成员列表(分页)—— LEFT JOIN t_tenant 顺带把空间名字带出来。
     */
    @Select("""
            SELECT m.*, t.name AS tenant_name
              FROM t_organization_member m
              LEFT JOIN t_tenant t ON t.id = m.tenant_id AND t.deleted = false
             WHERE m.organization_id = CAST(#{organizationId} AS uuid) AND m.deleted = false
             ORDER BY m.id ASC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<OrganizationMemberDO> listByOrg(@Param("organizationId") String organizationId,
                                         @Param("limit") int limit,
                                         @Param("offset") long offset);

    /**
     * 组织成员总数。
     */
    @Select("""
            SELECT count(*) FROM t_organization_member
             WHERE organization_id = CAST(#{organizationId} AS uuid) AND deleted = false
            """)
    long countByOrg(@Param("organizationId") String organizationId);

    /**
     * 插入一个组织成员。
     */
    @Insert("""
            INSERT INTO t_organization_member
                   (organization_id, tenant_id, user_id, representative_user_id, username, email, avatar,
                    role, status, joined_at, deleted, create_time, update_time)
            VALUES (CAST(#{organizationId} AS uuid), #{tenantId}, #{userId}, #{representativeUserId},
                    #{username}, #{email}, #{avatar}, #{role}, #{status},
                    COALESCE(CAST(#{joinedAt} AS timestamptz), now()),
                    false, now(), now())
            """)
    int insertOrgMember(OrganizationMemberDO member);

    /**
     * 改角色 / 改状态 —— 只改传进来的列。
     */
    @Update("""
            UPDATE t_organization_member
               SET role        = COALESCE(#{role}, role),
                   status      = COALESCE(#{status}, status),
                   tenant_id   = COALESCE(#{tenantId}, tenant_id),
                   username    = COALESCE(#{username}, username),
                   email       = COALESCE(#{email}, email),
                   avatar      = COALESCE(#{avatar}, avatar),
                   representative_user_id = COALESCE(#{representativeUserId}, representative_user_id),
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int updateOrgMember(OrganizationMemberDO member);

    /**
     * 软删某个组织里的某个成员。
     */
    @Update("""
            UPDATE t_organization_member
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND user_id = #{userId} AND deleted = false
            """)
    int softDeleteByOrgAndUser(@Param("organizationId") String organizationId,
                               @Param("userId") String userId);

    /**
     * 软删某个组织里挂在某个空间下的成员。
     */
    @Update("""
            UPDATE t_organization_member
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND tenant_id = #{tenantId} AND deleted = false
            """)
    int softDeleteByOrgAndTenant(@Param("organizationId") String organizationId,
                                 @Param("tenantId") Long tenantId);

    /**
     * 组织里的 admin 人数 —— <b>「不能移除最后一个 admin」判定用</b>。
     */
    @Select("""
            SELECT count(*) FROM t_organization_member
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND deleted = false AND role = 'admin'
            """)
    int countAdmins(@Param("organizationId") String organizationId);

    /**
     * 锁住某个组织里的全部 admin 行 —— 「不能把最后一个 admin 降级 / 移除」的<b>并发闸门</b>。
     *
     * <p>⚠️ 必须在<b>同一个事务</b>里和后续写操作一起调用,否则锁一出这条语句就释放了。
     * 不能写 {@code count(*) ... FOR UPDATE}(PG 不允许 FOR UPDATE 配聚合),所以把行查出来在 Java 里数。
     */
    @Select("""
            SELECT * FROM t_organization_member
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND deleted = false AND role = 'admin'
             ORDER BY id ASC
             FOR UPDATE
            """)
    List<OrganizationMemberDO> lockAdmins(@Param("organizationId") String organizationId);
}

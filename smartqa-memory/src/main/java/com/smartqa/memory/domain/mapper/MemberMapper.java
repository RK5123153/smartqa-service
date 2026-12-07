package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.MemberDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 空间成员 Mapper —— 对应表 {@code t_member}。
 *
 * <p>⚠️ 软删不用 {@code @TableLogic},条件手写 {@code deleted = false}。
 */
public interface MemberMapper extends BaseMapper<MemberDO> {

    /**
     * 查某个用户在某个空间里的成员身份。
     */
    @Select("""
            SELECT * FROM t_member
             WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND deleted = false
            """)
    MemberDO selectByTenantAndUser(@Param("tenantId") Long tenantId, @Param("userId") String userId);

    /**
     * 按用户 ID 找成员身份(取他所在的第一个空间)—— <b>「当前空间」的解析依据</b>。
     */
    @Select("""
            SELECT * FROM t_member
             WHERE user_id = #{userId} AND deleted = false
             ORDER BY id ASC
             LIMIT 1
            """)
    MemberDO selectFirstByUser(@Param("userId") String userId);

    /**
     * 空间成员列表(分页)—— 可按 email / username 模糊过滤。
     */
    @Select("""
            SELECT * FROM t_member
             WHERE tenant_id = #{tenantId} AND deleted = false
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(COALESCE(email, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%')
                    OR lower(COALESCE(username, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
             ORDER BY id ASC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<MemberDO> listByTenant(@Param("tenantId") Long tenantId,
                                @Param("keyword") String keyword,
                                @Param("limit") int limit,
                                @Param("offset") long offset);

    /**
     * 空间成员总数 —— 过滤条件必须和 {@link #listByTenant} 一致。
     */
    @Select("""
            SELECT count(*)
              FROM t_member
             WHERE tenant_id = #{tenantId} AND deleted = false
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(COALESCE(email, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%')
                    OR lower(COALESCE(username, '')) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
            """)
    long countByTenant(@Param("tenantId") Long tenantId, @Param("keyword") String keyword);

    /**
     * 插入一个成员。
     */
    @Insert("""
            INSERT INTO t_member
                   (tenant_id, user_id, username, email, avatar, role, status, invited_by, joined_at,
                    deleted, create_time, update_time)
            VALUES (#{tenantId}, #{userId}, #{username}, #{email}, #{avatar}, #{role}, #{status},
                    #{invitedBy}, COALESCE(CAST(#{joinedAt} AS timestamptz), now()),
                    false, now(), now())
            """)
    int insertMember(MemberDO member);

    /**
     * 改角色 / 改状态 —— 只改传进来的列。
     */
    @Update("""
            UPDATE t_member
               SET role       = COALESCE(#{role}, role),
                   status     = COALESCE(#{status}, status),
                   username   = COALESCE(#{username}, username),
                   email      = COALESCE(#{email}, email),
                   avatar     = COALESCE(#{avatar}, avatar),
                   invited_by = COALESCE(#{invitedBy}, invited_by),
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int updateMember(MemberDO member);

    /**
     * 软删成员。
     */
    @Update("""
            UPDATE t_member
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int softDeleteById(@Param("id") Long id);

    /**
     * 软删某个空间里的某个用户。
     */
    @Update("""
            UPDATE t_member
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND deleted = false
            """)
    int softDeleteByTenantAndUser(@Param("tenantId") Long tenantId, @Param("userId") String userId);

    /**
     * 空间里的 admin 人数 —— <b>「不能移除最后一个 admin」判定用</b>。
     */
    @Select("""
            SELECT count(*) FROM t_member
             WHERE tenant_id = #{tenantId} AND deleted = false AND role = 'admin'
            """)
    int countAdmins(@Param("tenantId") Long tenantId);

    /**
     * 锁住某个空间里的全部 admin 行 —— 「不能把最后一个 admin 降级 / 移除」的<b>并发闸门</b>。
     *
     * <p>⚠️ 必须在<b>同一个事务</b>里和后续写操作一起调用,否则锁一出这条语句就释放了。
     * 不能写 {@code count(*) ... FOR UPDATE}(PG 不允许 FOR UPDATE 配聚合),所以把行查出来在 Java 里数。
     */
    @Select("""
            SELECT * FROM t_member
             WHERE tenant_id = #{tenantId} AND deleted = false AND role = 'admin'
             ORDER BY id ASC
             FOR UPDATE
            """)
    List<MemberDO> lockAdmins(@Param("tenantId") Long tenantId);

    /**
     * 某用户在<b>任意</b>空间里的已生效 admin 身份数 —— 平台级操作的临时门禁用。
     *
     * <p>⚠️ 系统里没有「平台管理员」概念,先拿「至少是某个空间的 admin」近似;
     * 真正的平台级角色要产品决策。
     */
    @Select("""
            SELECT count(*) FROM t_member
             WHERE user_id = #{userId} AND deleted = false
               AND role = 'admin' AND status = 'active'
            """)
    int countActiveAdminMemberships(@Param("userId") String userId);
}

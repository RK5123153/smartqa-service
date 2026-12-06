package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.TenantDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 空间(租户)Mapper —— 对应表 {@code t_tenant}。
 *
 * <p>⚠️ 软删不用 {@code @TableLogic},条件手写 {@code deleted = false}。
 */
public interface TenantMapper extends BaseMapper<TenantDO> {

    /**
     * 按 ID 查一个未删除的空间。
     */
    @Select("SELECT * FROM t_tenant WHERE id = #{id} AND deleted = false")
    TenantDO selectById(@Param("id") Long id);

    /**
     * 按 code 查空间 —— 自动补默认空间时用它把刚插的那行取回来
     * (MyBatis 的 @Insert 不会回填自增主键)。
     */
    @Select("SELECT * FROM t_tenant WHERE code = CAST(#{code} AS text) AND deleted = false LIMIT 1")
    TenantDO selectByCode(@Param("code") String code);

    /**
     * 插入一个空间 —— 时间列走数据库默认值。
     */
    @Insert("""
            INSERT INTO t_tenant
                   (code, name, description, status, business, storage_quota, storage_used,
                    owner_user_id, deleted, create_time, update_time)
            VALUES (#{code}, #{name}, #{description}, #{status}, #{business}, #{storageQuota},
                    #{storageUsed}, #{ownerUserId}, false, now(), now())
            """)
    int insertTenant(TenantDO tenant);

    /**
     * 局部更新空间 —— 只改传进来的列。
     */
    @Update("""
            UPDATE t_tenant
               SET name         = COALESCE(#{name}, name),
                   description  = COALESCE(#{description}, description),
                   status       = COALESCE(#{status}, status),
                   business     = COALESCE(#{business}, business),
                   storage_quota = COALESCE(#{storageQuota}, storage_quota),
                   storage_used = COALESCE(#{storageUsed}, storage_used),
                   update_time  = now()
             WHERE id = #{id} AND deleted = false
            """)
    int updateTenant(TenantDO tenant);

    /**
     * 按名字模糊找空间 —— D-21「邀请人搜索空间」用。
     *
     * <p>⚠️ 带出 owner 的用户名/邮箱:空间列表要给「这个空间是谁的」,
     * 而 owner 的信息存在 {@code t_organization_member}/{@code t_member} 上,
     * 这里用子查询取(取不到就留空)。
     */
    @Select("""
            SELECT t.id, t.code, t.name, t.description, t.status, t.business, t.storage_quota,
                   t.storage_used, t.owner_user_id, t.deleted, t.deleted_time, t.create_time, t.update_time,
                   (SELECT m.username FROM t_member m
                     WHERE m.tenant_id = t.id AND m.deleted = false AND m.user_id = t.owner_user_id LIMIT 1) AS representative_username,
                   (SELECT m.email FROM t_member m
                     WHERE m.tenant_id = t.id AND m.deleted = false AND m.user_id = t.owner_user_id LIMIT 1) AS representative_email,
                   (SELECT m.avatar FROM t_member m
                     WHERE m.tenant_id = t.id AND m.deleted = false AND m.user_id = t.owner_user_id LIMIT 1) AS representative_avatar
              FROM t_tenant t
             WHERE t.deleted = false
               AND (CAST(#{keyword} AS text) IS NULL
                    OR lower(t.name) LIKE lower('%' || CAST(#{keyword} AS text) || '%'))
             ORDER BY t.id DESC
             LIMIT #{limit}
            """)
    List<TenantDO> searchTenants(@Param("keyword") String keyword, @Param("limit") int limit);

    /**
     * 空间列表(分页)—— 设置中心「空间信息」用。
     */
    @Select("""
            SELECT * FROM t_tenant
             WHERE deleted = false
             ORDER BY id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<TenantDO> listTenants(@Param("limit") int limit, @Param("offset") long offset);

    /**
     * 空间总数。
     */
    @Select("SELECT count(*) FROM t_tenant WHERE deleted = false")
    long countTenants();

    /**
     * 最老的一个空间 —— <b>「当前空间」找不到时的兜底</b>。
     *
     * <p>本项目还没接鉴权,拿不到「登录用户属于哪个空间」,所以约定:
     * 先按当前用户找成员身份,找不到就退到库里最老的那个空间。
     */
    @Select("SELECT * FROM t_tenant WHERE deleted = false ORDER BY id ASC LIMIT 1")
    TenantDO selectFirstTenant();

    /**
     * 软删空间。
     */
    @Update("""
            UPDATE t_tenant
               SET deleted = true, deleted_time = now(), update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int softDeleteById(@Param("id") Long id);
}

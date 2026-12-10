package com.smartqa.catalog.agent.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.agent.domain.dos.UserFavoriteDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 用户收藏 Mapper —— 对应表 {@code t_user_favorite}(库 pg_catalog)。
 *
 * <p>表是<b>全局</b>的(会话/智能体/知识库…都往里放),用 {@code resource_type} 区分。
 * 目前只有智能体在用,但接口层已经是「按资源类型 + 资源 ID」的形状,以后加种类不用改表。
 *
 * <p>⚠️ 没有 XML mapper:SQL 写在 Java 文本块里。
 *
 * <p>⚠️ <b>用户 ID 是字符串</b>:列是 {@code varchar(64)}(与 {@code t_user.id} 同型),
 * 所以比对一律写成 {@code 列::text = CAST(? AS text)} —— 列还是 bigint 的老库也能跑
 * (迁移见 {@code deploy/db/10_catalog_agent.sql} 末尾)。
 */
public interface UserFavoriteMapper extends BaseMapper<UserFavoriteDO> {

    /**
     * 智能体收藏的资源类型
     */
    String TYPE_AGENT = "agent";

    /**
     * 列出某用户收藏的某类资源 ID。
     *
     * @return 资源 ID 字符串(智能体场景下就是 {@code t_ai_agent.id} 的十进制形式)
     */
    @Select("""
            SELECT resource_id FROM t_user_favorite
             WHERE user_id::text = CAST(#{userId} AS text)
               AND resource_type = #{resourceType}
               AND deleted = false
             ORDER BY update_time DESC, id DESC
            """)
    List<String> listResourceIds(@Param("userId") String userId, @Param("resourceType") String resourceType);

    /**
     * 「复活」一条被软删的收藏记录。
     *
     * <p>⚠️ 为什么要先 revive 再 insert:唯一索引是<b>部分索引</b>(只覆盖 {@code deleted = false} 的行),
     * 所以软删掉的行不会挡住 insert —— 直接 insert 会多出一条物理重复行。
     * 先把旧行复活,再 insert(冲突了就 update),一条资源永远只有一条物理记录。
     */
    @Update("""
            UPDATE t_user_favorite
               SET deleted = false, update_time = CURRENT_TIMESTAMP
             WHERE user_id::text = CAST(#{userId} AS text)
               AND resource_type = #{resourceType}
               AND resource_id = #{resourceId}
               AND deleted = true
            """)
    int revive(@Param("userId") String userId,
               @Param("resourceType") String resourceType,
               @Param("resourceId") String resourceId);

    /**
     * 收藏一条资源。
     *
     * <p>⚠️ 插重用 {@code ON CONFLICT … DO UPDATE} —— 不要「先查再插」,
     * 两次请求同时打过来会插出两条。
     *
     * <p>⚠️ {@code user_id} <b>不 CAST</b>:MyBatis 把 String 参数按「类型未定」发出去,
     * PG 按目标列推类型 —— 列是 {@code varchar(64)} 就原样存,列还是老的 {@code bigint} 就按数字存。
     */
    @Insert("""
            INSERT INTO t_user_favorite (user_id, resource_type, resource_id)
            VALUES (#{userId}, #{resourceType}, #{resourceId})
            ON CONFLICT (user_id, resource_type, resource_id) WHERE (deleted = false)
            DO UPDATE SET update_time = CURRENT_TIMESTAMP
            """)
    int insertFavorite(@Param("userId") String userId,
                       @Param("resourceType") String resourceType,
                       @Param("resourceId") String resourceId);

    /**
     * 取消收藏(软删)。
     */
    @Update("""
            UPDATE t_user_favorite
               SET deleted = true, update_time = CURRENT_TIMESTAMP
             WHERE user_id::text = CAST(#{userId} AS text)
               AND resource_type = #{resourceType}
               AND resource_id = #{resourceId}
               AND deleted = false
            """)
    int removeFavorite(@Param("userId") String userId,
                       @Param("resourceType") String resourceType,
                       @Param("resourceId") String resourceId);
}

package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxEngineConfigDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 引擎 / 集成分区配置 Mapper —— 对应表 {@code t_toolbox_engine_config}。
 *
 * <p>⚠️ 本表有 2 个 {@code jsonb} 列（{@code config} / {@code index_config}），
 * 写入时必须显式 CAST（pgjdbc 把 String 当 varchar 发，直接插会报类型不匹配）。
 */
public interface ToolboxEngineConfigMapper extends BaseMapper<ToolboxEngineConfigDO> {

    /**
     * 列出某个分区下的所有配置
     */
    @Select("""
            SELECT * FROM t_toolbox_engine_config
             WHERE category = #{category} AND deleted = false
             ORDER BY is_default DESC, id
            """)
    List<ToolboxEngineConfigDO> listByCategory(@Param("category") String category);

    /**
     * 列出所有没被删的配置
     */
    @Select("SELECT * FROM t_toolbox_engine_config WHERE deleted = false ORDER BY category, id")
    List<ToolboxEngineConfigDO> listAll();

    /**
     * 按主键查一行
     */
    @Select("SELECT * FROM t_toolbox_engine_config WHERE id = #{id} AND deleted = false")
    ToolboxEngineConfigDO selectById(@Param("id") Long id);

    /**
     * 按唯一键查一行
     */
    @Select("SELECT * FROM t_toolbox_engine_config WHERE code = #{code}")
    ToolboxEngineConfigDO selectByCode(@Param("code") String code);

    /**
     * 把一条已软删的行改名 —— 腾出 {@code code} 给新行用。
     *
     * <p>⚠️ 条件更新（带 {@code code} + {@code deleted} 判定）靠影响行数判断有没有抢到：
     * 并发下两个请求都会看到「code 被死行占着」，只有一个能改成功，另一个重新读状态再判断。
     * 少了这个条件，更名会变成「谁都以为是自己改的」。
     */
    @Update("""
            UPDATE t_toolbox_engine_config
               SET code = #{newCode}, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND code = #{code} AND deleted = true
            """)
    int releaseDeletedCode(@Param("id") Long id,
                           @Param("code") String code,
                           @Param("newCode") String newCode);

    /**
     * 插入一行
     */
    @Insert("""
            INSERT INTO t_toolbox_engine_config
                (code, category, name, description, config, index_config, source, status,
                 is_default, readonly, tenant_id, deleted, create_time, update_time)
            VALUES
                (#{code}, #{category}, #{name}, #{description}, CAST(#{config} AS jsonb),
                 CAST(#{indexConfig} AS jsonb), #{source}, #{status},
                 #{isDefault}, #{readonly}, #{tenantId}, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(ToolboxEngineConfigDO row);

    /**
     * 改一行（只改非 null 的字段 —— 动态更新）
     */
    @Update("""
            UPDATE t_toolbox_engine_config SET
                name         = COALESCE(#{name}, name),
                description  = COALESCE(#{description}, description),
                config       = COALESCE(CAST(#{config} AS jsonb), config),
                index_config = COALESCE(CAST(#{indexConfig} AS jsonb), index_config),
                status       = COALESCE(#{status}, status),
                is_default   = COALESCE(#{isDefault}, is_default),
                update_time  = CURRENT_TIMESTAMP
            WHERE id = #{id} AND deleted = false
            """)
    int updateRow(ToolboxEngineConfigDO row);

    /**
     * 逻辑删除
     */
    @Update("""
            UPDATE t_toolbox_engine_config
               SET deleted = true, deleted_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int softDelete(@Param("id") Long id);

    /**
     * 把某个分区里其它项的默认标记清掉（设默认前先调它）
     */
    @Update("""
            UPDATE t_toolbox_engine_config
               SET is_default = false, update_time = CURRENT_TIMESTAMP
             WHERE category = #{category} AND deleted = false AND is_default = true
            """)
    int clearDefault(@Param("category") String category);

    /**
     * 设默认
     */
    @Update("""
            UPDATE t_toolbox_engine_config
               SET is_default = true, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int markDefault(@Param("id") Long id);
}

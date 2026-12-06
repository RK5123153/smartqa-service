package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxSkillCatalogDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 技能目录 Mapper —— 对应表 {@code t_toolbox_skill_catalog}。
 *
 * <p>本表没有 jsonb 列，用 {@code BaseMapper} 的通用 insert / updateById 即可。
 */
public interface ToolboxSkillCatalogMapper extends BaseMapper<ToolboxSkillCatalogDO> {

    /**
     * 列出所有没被删的技能
     */
    @Select("SELECT * FROM t_toolbox_skill_catalog WHERE deleted = false ORDER BY id")
    List<ToolboxSkillCatalogDO> listAll();

    /**
     * 按主键查一行
     */
    @Select("SELECT * FROM t_toolbox_skill_catalog WHERE id = #{id} AND deleted = false")
    ToolboxSkillCatalogDO selectById(@Param("id") Long id);

    /**
     * 按唯一键查一行
     */
    @Select("SELECT * FROM t_toolbox_skill_catalog WHERE code = #{code}")
    ToolboxSkillCatalogDO selectByCode(@Param("code") String code);

    /**
     * 同名计数（注册时查重）
     */
    @Select("SELECT count(*) FROM t_toolbox_skill_catalog WHERE name = #{name} AND deleted = false")
    long countByName(@Param("name") String name);

    /**
     * 逻辑删除
     */
    @Update("""
            UPDATE t_toolbox_skill_catalog
               SET deleted = true, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int softDelete(@Param("id") Long id);
}

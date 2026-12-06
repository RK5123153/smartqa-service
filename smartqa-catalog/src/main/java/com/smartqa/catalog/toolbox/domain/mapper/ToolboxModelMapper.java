package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxModelDO;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 模型管理 Mapper —— 对应**既有**表 {@code t_ai_model}。
 *
 * <p>⚠️ 这张表<b>没有 {@code deleted} 列</b>（只有 {@code enabled}），所以「删除模型」是物理删除。
 * 删除前 Service 会先挡掉「正被引用」的模型（默认模型 / 智能体引用）。
 */
public interface ToolboxModelMapper extends BaseMapper<ToolboxModelDO> {

    /**
     * 列出全部模型（管理侧用；用户侧清单走既有的 AiModelMapper）
     */
    @Select("SELECT * FROM t_ai_model ORDER BY sort_no, id")
    List<ToolboxModelDO> listAll();

    /**
     * 按模型 ID（唯一键）查一行
     */
    @Select("SELECT * FROM t_ai_model WHERE code = #{code}")
    ToolboxModelDO selectByCode(@Param("code") String code);

    /**
     * 同名 / 同 code 计数（新建时查重）
     */
    @Select("SELECT count(*) FROM t_ai_model WHERE code = #{code}")
    long countByCode(@Param("code") String code);

    /**
     * 插入一行
     */
    @Insert("""
            INSERT INTO t_ai_model
                (code, name, provider, description, web_search, sort_no, enabled, base_url,
                 create_time, update_time)
            VALUES
                (#{code}, #{name}, #{provider}, #{description}, #{webSearch}, #{sortNo}, #{enabled}, #{baseUrl},
                 CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(ToolboxModelDO row);

    /**
     * 改一行（只改非 null 的字段 —— 动态更新）
     */
    @Update("""
            UPDATE t_ai_model SET
                name        = COALESCE(#{name}, name),
                provider    = COALESCE(#{provider}, provider),
                description = COALESCE(#{description}, description),
                web_search  = COALESCE(#{webSearch}, web_search),
                sort_no     = COALESCE(#{sortNo}, sort_no),
                enabled     = COALESCE(#{enabled}, enabled),
                base_url    = COALESCE(#{baseUrl}, base_url),
                update_time = CURRENT_TIMESTAMP
            WHERE code = #{code}
            """)
    int updateByCode(ToolboxModelDO row);

    /**
     * 物理删除（表里没有 deleted 列，只能真删；Service 侧先挡掉被引用的）
     */
    @Delete("DELETE FROM t_ai_model WHERE code = #{code}")
    int deleteByCode(@Param("code") String code);
}

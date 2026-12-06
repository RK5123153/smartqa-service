package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxMcpServiceDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * MCP 服务 Mapper —— 对应表 {@code t_toolbox_mcp_service}。
 *
 * <p>⚠️ <b>为什么不用 {@code BaseMapper.insert/updateById}</b>：
 * 本表有 5 个 {@code jsonb} 列。pgjdbc 把 Java 的 String 当成 {@code varchar} 发过去，
 * 直接插会报 {@code column "headers" is of type jsonb but expression is of type character varying}。
 * 所以这里的 INSERT / UPDATE 都<b>显式 CAST 成 jsonb</b>。
 */
public interface ToolboxMcpServiceMapper extends BaseMapper<ToolboxMcpServiceDO> {

    /**
     * 列出所有没被删的 MCP 服务
     */
    @Select("SELECT * FROM t_toolbox_mcp_service WHERE deleted = false ORDER BY id")
    List<ToolboxMcpServiceDO> listAll();

    /**
     * 按主键查一行
     */
    @Select("SELECT * FROM t_toolbox_mcp_service WHERE id = #{id} AND deleted = false")
    ToolboxMcpServiceDO selectById(@Param("id") Long id);

    /**
     * 按唯一键查一行
     */
    @Select("SELECT * FROM t_toolbox_mcp_service WHERE code = #{code}")
    ToolboxMcpServiceDO selectByCode(@Param("code") String code);

    /**
     * 同名计数（新建时查重）
     */
    @Select("SELECT count(*) FROM t_toolbox_mcp_service WHERE name = #{name} AND deleted = false")
    long countByName(@Param("name") String name);

    /**
     * 插入一行。
     *
     * <p>⚠️ <b>没有 RETURNING id</b> —— MyBatis 对 {@code @Insert} 里的 RETURNING 映射不可靠
     * （实测拿回来是 -1，那是影响行数）。id 由调用方再查一次。
     */
    @Insert("""
            INSERT INTO t_toolbox_mcp_service
                (code, name, description, usage_instructions, enabled, transport_type, url,
                 headers, auth_config, advanced_config, stdio_config, env_vars,
                 is_builtin, tenant_id, deleted, create_time, update_time)
            VALUES
                (#{code}, #{name}, #{description}, #{usageInstructions}, #{enabled}, #{transportType}, #{url},
                 CAST(#{headers} AS jsonb), CAST(#{authConfig} AS jsonb), CAST(#{advancedConfig} AS jsonb),
                 CAST(#{stdioConfig} AS jsonb), CAST(#{envVars} AS jsonb),
                 #{isBuiltin}, #{tenantId}, #{deleted}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(ToolboxMcpServiceDO row);

    /**
     * 改一行（只改非 null 的字段 —— 动态更新）
     */
    @Update("""
            UPDATE t_toolbox_mcp_service SET
                name               = COALESCE(#{name}, name),
                description        = COALESCE(#{description}, description),
                usage_instructions = COALESCE(#{usageInstructions}, usage_instructions),
                enabled            = COALESCE(#{enabled}, enabled),
                transport_type     = COALESCE(#{transportType}, transport_type),
                url                = COALESCE(#{url}, url),
                headers            = COALESCE(CAST(#{headers} AS jsonb), headers),
                auth_config        = COALESCE(CAST(#{authConfig} AS jsonb), auth_config),
                advanced_config    = COALESCE(CAST(#{advancedConfig} AS jsonb), advanced_config),
                stdio_config       = COALESCE(CAST(#{stdioConfig} AS jsonb), stdio_config),
                env_vars           = COALESCE(CAST(#{envVars} AS jsonb), env_vars),
                update_time        = CURRENT_TIMESTAMP
            WHERE id = #{id} AND deleted = false
            """)
    int updateRow(ToolboxMcpServiceDO row);

    /**
     * 逻辑删除（⚠️ 禁用 @TableLogic —— PG 的 boolean 字段不吃它，条件手写）
     */
    @Update("""
            UPDATE t_toolbox_mcp_service
               SET deleted = true, deleted_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int softDelete(@Param("id") Long id);
}

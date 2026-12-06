package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxSkillInstallDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 技能安装记录 Mapper —— 对应表 {@code t_toolbox_skill_install}。
 */
public interface ToolboxSkillInstallMapper extends BaseMapper<ToolboxSkillInstallDO> {

    /**
     * 列出某个技能的所有安装记录
     */
    @Select("""
            SELECT * FROM t_toolbox_skill_install
             WHERE catalog_id = #{catalogId} AND deleted = false
             ORDER BY id
            """)
    List<ToolboxSkillInstallDO> listByCatalog(@Param("catalogId") Long catalogId);

    /**
     * 写入 / 覆盖一条安装记录。
     *
     * <p>⚠️ 唯一索引是部分索引（{@code WHERE deleted = false}），ON CONFLICT 的冲突目标要带同样的谓词。
     */
    @Insert("""
            INSERT INTO t_toolbox_skill_install
                (catalog_id, sandbox_config_id, sandbox_config_name, sandbox_type, status, enabled,
                 error, version, bundle_sha256, deleted, create_time, update_time)
            VALUES
                (#{catalogId}, #{sandboxConfigId}, #{sandboxConfigName}, #{sandboxType}, #{status}, #{enabled},
                 #{error}, #{version}, #{bundleSha256}, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (catalog_id, sandbox_config_id) WHERE deleted = false
            DO UPDATE SET sandbox_config_name = EXCLUDED.sandbox_config_name,
                          sandbox_type        = EXCLUDED.sandbox_type,
                          status              = EXCLUDED.status,
                          enabled             = EXCLUDED.enabled,
                          error               = EXCLUDED.error,
                          version             = EXCLUDED.version,
                          bundle_sha256       = EXCLUDED.bundle_sha256,
                          update_time         = CURRENT_TIMESTAMP
            """)
    int upsert(ToolboxSkillInstallDO row);

    /**
     * 逻辑删除某个技能在某沙箱上的安装记录
     */
    @Update("""
            UPDATE t_toolbox_skill_install
               SET deleted = true, update_time = CURRENT_TIMESTAMP
             WHERE catalog_id = #{catalogId} AND sandbox_config_id = #{sandboxConfigId} AND deleted = false
            """)
    int softDelete(@Param("catalogId") Long catalogId,
                   @Param("sandboxConfigId") String sandboxConfigId);

    /**
     * 逻辑删除某个技能的全部安装记录（删技能目录时一起清）
     */
    @Update("""
            UPDATE t_toolbox_skill_install
               SET deleted = true, update_time = CURRENT_TIMESTAMP
             WHERE catalog_id = #{catalogId} AND deleted = false
            """)
    int softDeleteByCatalog(@Param("catalogId") Long catalogId);
}

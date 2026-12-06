package com.smartqa.catalog.toolbox.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 技能安装记录 DO —— 对应表 {@code t_toolbox_skill_install}。
 *
 * <p>一行 = 「某个技能装到了某个沙箱配置上」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_toolbox_skill_install")
public class ToolboxSkillInstallDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 技能目录 id（t_toolbox_skill_catalog.id）
     */
    private Long catalogId;

    /**
     * 装到哪个沙箱配置上
     */
    private String sandboxConfigId;

    private String sandboxConfigName;

    private String sandboxType;

    /**
     * 安装状态：pending / installed / failed
     */
    private String status;

    private Boolean enabled;

    /**
     * 装失败的原因
     */
    private String error;

    private String version;

    private String bundleSha256;

    /**
     * 逻辑删除标记
     */
    private Boolean deleted;

    /**
     * 创建时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant createTime;

    /**
     * 更新时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant updateTime;
}

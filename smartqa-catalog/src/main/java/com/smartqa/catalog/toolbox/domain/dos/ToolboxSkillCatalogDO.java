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
 * 技能目录 DO —— 对应表 {@code t_toolbox_skill_catalog}。
 *
 * <p>一行 = 一个注册过的技能包。包体本身存在本地目录（{@code app.toolbox.skill-bundle-dir}），
 * 库里只留摘要（{@code bundleSha256}）和来源（{@code source}）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_toolbox_skill_catalog")
public class ToolboxSkillCatalogDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 机器可读唯一标识
     */
    private String code;

    private String name;

    private String version;

    private String description;

    /**
     * 包体摘要（判断「要装的是不是同一份」）
     */
    private String bundleSha256;

    /**
     * 来源：URL 或上传文件名
     */
    private String source;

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

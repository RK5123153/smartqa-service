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
 * 引擎 / 集成分区配置 DO —— 对应表 {@code t_toolbox_engine_config}。
 *
 * <p>6 类分区（ollama / vectorstore / parser / storage / sandbox / websearch）统一落这张表：
 * <ul>
 *   <li>{@code category} —— 这一行属于哪个分区；</li>
 *   <li>{@code code} —— 行的唯一键（{@code <分区>} 或 {@code <分区>:<业务标识>}）；</li>
 *   <li>{@code config} / {@code indexConfig} —— 分区自己的配置体（jsonb）。</li>
 * </ul>
 *
 * <p>⚠️ 凭据（apiKey / secretAccessKey / token…）**不在这里** —— 它们在 {@code t_toolbox_credential}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_toolbox_engine_config")
public class ToolboxEngineConfigDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 唯一键（<分区> 或 <分区>:<业务标识>）
     */
    private String code;

    /**
     * 分区归属：ollama / vectorstore / parser / storage / sandbox / websearch
     */
    private String category;

    private String name;

    private String description;

    /**
     * 分区配置体（jsonb）
     */
    private String config;

    /**
     * 索引配置体（jsonb，目前只有向量库分区用）
     */
    private String indexConfig;

    /**
     * 来源：env / user
     */
    private String source;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 是否默认项（storage 分区的默认后端用它）
     */
    private Boolean isDefault;

    /**
     * 只读（来自部署配置的项不允许改）
     */
    private Boolean readonly;

    private Long tenantId;

    /**
     * 逻辑删除标记
     */
    private Boolean deleted;

    private Instant deletedTime;

    /**
     * 创建时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant createTime;

    /**
     * 更新时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant updateTime;
}

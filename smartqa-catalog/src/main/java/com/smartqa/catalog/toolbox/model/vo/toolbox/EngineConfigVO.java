package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 引擎 / 集成分区配置的通用出参 —— 6 类分区共用一张表，所以形状也统一。
 *
 * <p>分区自己的字段（向量库的 engineType、存储的 provider、沙箱的 sandboxType…）都在
 * {@code config} 里；分区特有形状的接口（{@code /v1/engines/vector-store/list} 等）会另外映射一份。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class EngineConfigVO {

    /**
     * 行 ID（字符串形态）
     */
    private String id;

    /**
     * 唯一键（<分区> 或 <分区>:<业务标识>）
     */
    private String code;

    /**
     * 分区：ollama / vectorstore / parser / storage / sandbox / websearch
     */
    private String category;

    private String name;

    private String description;

    /**
     * 分区配置体
     */
    private Map<String, Object> config;

    /**
     * 索引配置体
     */
    private Map<String, Object> indexConfig;

    /**
     * 来源：env / user
     */
    private String source;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 是否默认项
     */
    private Boolean isDefault;

    /**
     * 只读（来自部署配置）
     */
    private Boolean readonly;

    private Long tenantId;

    private String createdAt;

    private String updatedAt;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 向量库引擎的实体 —— {@code /v13/engine/vector-store/*} 的返回体。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class VectorStoreEntityVO {

    private String id;

    /**
     * 向量库名
     */
    private String name;

    /**
     * 说明 —— 同 StorageBackendVO:DB 有、入参收、出参以前没暴露,列表展示不了、编辑回填不了。
     */
    private String description;

    /**
     * 引擎类型（elasticsearch / qdrant / milvus …）
     */
    private String engineType;

    /**
     * 连接配置
     */
    private Map<String, Object> connectionConfig;

    /**
     * 索引配置
     */
    private Map<String, Object> indexConfig;

    /**
     * 来源：env / user
     */
    private String source;

    /**
     * 只读（来自部署配置，不能改）
     */
    private Boolean readonly;

    private Long tenantId;

    private String createdAt;

    private String updatedAt;
}

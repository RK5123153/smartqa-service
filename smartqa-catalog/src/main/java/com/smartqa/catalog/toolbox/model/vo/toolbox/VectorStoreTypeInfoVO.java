package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 向量库引擎类型的元数据 —— {@code GET /v1/engines/vector-store/types}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class VectorStoreTypeInfoVO {

    /**
     * 类型标识（elasticsearch / qdrant …）
     */
    private String type;

    /**
     * 中文展示名
     */
    private String displayName;

    /**
     * 连接参数有哪些字段
     */
    private List<FieldSchemaVO> connectionFields;

    /**
     * 索引参数有哪些字段
     */
    private List<FieldSchemaVO> indexFields;
}

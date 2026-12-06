package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

import java.util.Map;

/**
 * 连通性探测的入参 —— 测已存的（给 id）或者测一份草稿（给 config）。
 */
@Data
public class EngineTestReqVO {

    /**
     * 已存配置 ID
     */
    private String id;

    /**
     * 分区（草稿探测时告诉后端按哪套规则测）
     */
    private String category;

    /**
     * 草稿配置
     */
    private Map<String, Object> config;

    /**
     * 草稿的引擎类型 / provider（向量库、联网搜索用）
     */
    private String engineType;
}

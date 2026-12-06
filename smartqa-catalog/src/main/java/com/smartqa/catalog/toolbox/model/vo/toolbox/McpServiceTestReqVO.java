package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

/**
 * 连通性测试的入参 —— 测已存的服务（给 id）或者测一份草稿（给参数）。
 */
@Data
public class McpServiceTestReqVO {

    /**
     * 已存服务 ID（和下面的草稿参数二选一）
     */
    private String id;

    /**
     * 草稿参数：没落库先试一下
     */
    private McpServiceSaveReqVO parameters;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * MCP 服务提供的一个工具。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpToolVO {

    /**
     * 工具名
     */
    private String name;

    /**
     * 工具说明
     */
    private String description;

    /**
     * 入参 JSON Schema
     */
    private Map<String, Object> inputSchema;

    /**
     * 调用前是否需要人工确认
     */
    private Boolean requireApproval;

    /**
     * 是否启用
     */
    private Boolean enabled;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * MCP 服务暴露的一个资源。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpResourceVO {

    /**
     * 资源 URI
     */
    private String uri;

    /**
     * 资源名
     */
    private String name;

    private String description;

    /**
     * MIME 类型
     */
    private String mimeType;
}

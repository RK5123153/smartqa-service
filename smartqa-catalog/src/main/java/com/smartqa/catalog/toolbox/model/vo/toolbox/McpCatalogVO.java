package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * MCP 服务的工具目录快照 —— 「这个服务能提供哪些工具」的摘要。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpCatalogVO {

    /**
     * 工具个数
     */
    private Integer toolCount;

    /**
     * 快照是否过期（上次同步失败 / 太久没同步）
     */
    private Boolean stale;

    /**
     * 最近一次同步时间（ISO-8601）
     */
    private String syncedAt;
}

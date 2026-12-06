package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * MCP 服务的高级配置 —— 超时 / 重试。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpAdvancedConfigVO {

    /**
     * 单次请求超时（毫秒）—— ⚠️ 服务层会把它夹到 [1000, 30000] 之间，不让它把网关线程挂死
     */
    private Integer timeout;

    /**
     * 重试次数
     */
    private Integer retryCount;

    /**
     * 重试间隔（毫秒）
     */
    private Integer retryDelay;
}

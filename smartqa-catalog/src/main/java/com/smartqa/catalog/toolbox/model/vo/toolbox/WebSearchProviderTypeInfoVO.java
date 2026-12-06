package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 联网搜索供应商的类型元数据 —— {@code GET /v1/engines/web-search/types}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class WebSearchProviderTypeInfoVO {

    /**
     * 类型标识
     */
    private String id;

    /**
     * 展示名
     */
    private String name;

    /**
     * 是否必须配 API Key
     */
    private Boolean requiresApiKey;

    /**
     * API Key 是否可选
     */
    private Boolean supportsOptionalApiKey;

    /**
     * 是否需要搜索引擎 ID
     */
    private Boolean requiresEngineId;

    /**
     * 是否需要自建地址
     */
    private Boolean requiresBaseUrl;

    /**
     * 是否支持代理
     */
    private Boolean supportsProxy;

    private String description;

    /**
     * 文档地址
     */
    private String docsUrl;

    /**
     * 供应商支持哪些客户端能力
     */
    private List<String> clients;
}

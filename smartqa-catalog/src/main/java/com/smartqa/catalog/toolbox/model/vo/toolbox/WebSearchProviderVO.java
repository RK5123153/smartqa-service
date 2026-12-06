package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 联网搜索供应商实例 —— {@code /v13/engine/web-search/*} 的返回体。
 *
 * <p>⚠️ {@code parameters.apiKey} 是秘密：写库前挪进凭据表，返回时只给掩码；
 * {@code credentials.api_key.configured} 说明「配没配」。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class WebSearchProviderVO {

    private String id;

    private Long tenantId;

    /**
     * 实例名
     */
    private String name;

    /**
     * 供应商类型（brave / bing / tavily …）
     */
    private String provider;

    private String description;

    /**
     * 连接参数（apiKey 会被挪走，只留掩码）
     */
    private Map<String, Object> parameters;

    /**
     * 是否默认供应商
     */
    private Boolean isDefault;

    /**
     * 凭据状态：{ api_key: { configured } }
     */
    private Map<String, CredentialFieldVO> credentials;

    private String createdAt;

    private String updatedAt;
}

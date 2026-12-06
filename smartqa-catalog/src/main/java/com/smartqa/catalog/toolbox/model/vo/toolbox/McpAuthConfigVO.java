package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * MCP 服务的认证配置 —— 既是入参也是出参。
 *
 * <p>⚠️ <b>出参形态里 apiKey / token / clientSecret 永远是 null</b>：
 * 服务层在写库前把这三个字段挪进凭据表（密文），返回前再剥一次。
 * 前端只能「配一次、之后只看到已配置」。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpAuthConfigVO {

    /**
     * 认证方式：'' / api_key / bearer / oauth
     */
    private String authType;

    /**
     * 🔒 密钥（只在写入时接收，永不回显）
     */
    private String apiKey;

    /**
     * 密钥放哪个请求头（api_key 认证时用，比如 X-Api-Key）
     */
    private String apiKeyHeader;

    /**
     * 🔒 Bearer Token（只在写入时接收，永不回显）
     */
    private String token;

    /**
     * 自定义请求头
     */
    private Map<String, String> customHeaders;

    /**
     * OAuth scope
     */
    private List<String> scopes;

    /**
     * OAuth 授权服务器元数据地址
     */
    private String authServerMetadataUrl;

    /**
     * OAuth 客户端 ID（不是秘密）
     */
    private String clientId;

    /**
     * 🔒 OAuth 客户端密钥（只在写入时接收，永不回显）
     */
    private String clientSecret;

    /**
     * 剥掉秘密后的副本 —— 出参用这个。
     *
     * @return 三个密钥字段都是 null 的新对象
     */
    public McpAuthConfigVO sanitized() {
        return McpAuthConfigVO.builder()
                .authType(authType)
                .apiKeyHeader(apiKeyHeader)
                .customHeaders(customHeaders)
                .scopes(scopes)
                .authServerMetadataUrl(authServerMetadataUrl)
                .clientId(clientId)
                .build();
    }
}

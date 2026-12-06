package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * MCP 服务（连接器）出参 —— {@code GET /v13/toolbox/mcp-service/list} / {@code detail} / 增删改的返回体。
 *
 * <p>⚠️ <b>凭据永不回明文</b>：{@code credentials} 里每个字段只有
 * {@code {configured, masked}} —— 前端据此显示「已配置 / 未配置」，
 * 想知道是哪一把钥匙就看掩码，想换钥匙走 {@code /v13/toolbox/mcp-service/credential/update}。
 *
 * <p>⚠️ {@code authConfig} 里也<b>不含</b> apiKey / token / clientSecret
 * （这三个字段在 {@link McpAuthConfigVO} 的出参形态里被剥掉了）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpServiceVO {

    /**
     * 服务 ID（字符串形态，前端当不透明标识用）
     */
    private String id;

    private Long tenantId;

    private String name;

    private String description;

    /**
     * 使用说明（给智能体看的）
     */
    private String usageInstructions;

    /**
     * 软开关
     */
    private Boolean enabled;

    /**
     * 传输方式：sse / http-streamable / stdio
     */
    private String transportType;

    private String url;

    /**
     * 自定义请求头（secret 形态的键只给掩码）
     */
    private Map<String, String> headers;

    /**
     * 认证配置（不含任何密钥）
     */
    private McpAuthConfigVO authConfig;

    /**
     * 高级配置：timeout / retryCount / retryDelay
     */
    private McpAdvancedConfigVO advancedConfig;

    /**
     * stdio 传输的启动配置：command / args
     */
    private McpStdioConfigVO stdioConfig;

    /**
     * 环境变量（secret 形态的键只给掩码）
     */
    private Map<String, String> envVars;

    /**
     * 内置服务（不允许删）
     */
    private Boolean isBuiltin;

    /**
     * 凭据：字段名 → {configured, masked} —— ⚠️ 永远没有明文
     */
    private Map<String, CredentialFieldVO> credentials;

    private String createTime;

    private String updateTime;

    /**
     * 工具目录快照（最近一次连通性测试拉到的工具）
     */
    private McpCatalogVO catalog;
}

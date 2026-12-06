package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

import java.util.Map;

/**
 * MCP 服务的新建 / 修改入参 —— 新建和修改共用一个结构：
 * 修改时 {@code id} 必填、其余字段「传了才改」（null = 不动）。
 *
 * <p>⚠️ {@code authConfig} 里的 apiKey / token / clientSecret 是<b>写入时</b>接收的秘密，
 * 服务层会把它们挪进凭据表（密文），主表里只留非秘密部分，返回时再剥一次。
 */
@Data
public class McpServiceSaveReqVO {

    /**
     * 修改时必填；新建时忽略
     */
    private String id;

    /**
     * 服务名
     */
    private String name;

    private String description;

    /**
     * 使用说明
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

    /**
     * 服务地址（stdio 传输可以不填）
     */
    private String url;

    /**
     * 自定义请求头
     */
    private Map<String, String> headers;

    /**
     * 认证配置
     */
    private McpAuthConfigVO authConfig;

    /**
     * 高级配置
     */
    private McpAdvancedConfigVO advancedConfig;

    /**
     * stdio 启动配置
     */
    private McpStdioConfigVO stdioConfig;

    /**
     * 环境变量
     */
    private Map<String, String> envVars;
}

package com.smartqa.catalog.toolbox.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * MCP 服务（连接器）DO —— 对应表 {@code t_toolbox_mcp_service}。
 *
 * <p>一行 = 一个外部工具服务器（MCP Server）的接入配置。
 *
 * <p>⚠️ <b>这张表里没有、也不会有凭据明文</b>：
 * {@code auth_config} 只存「非秘密」的认证参数（认证类型、密钥放哪个 header、scope、client id…），
 * 真正的 api_key / token / client_secret 全部走 {@code t_toolbox_credential}（密文）。
 * {@code headers} / {@code env_vars} 里<b>看起来像密钥</b>的键（key / token / secret / password…）
 * 也会在写库前被挪进凭据表，原地只留掩码。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_toolbox_mcp_service")
public class ToolboxMcpServiceDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 机器可读唯一标识
     */
    private String code;

    private String name;

    private String description;

    /**
     * 使用说明（给智能体看的：这服务该怎么用）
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
     * 服务地址（stdio 传输时为空）
     */
    private String url;

    /**
     * 自定义请求头（jsonb，secret 形态的键会被挪进凭据表）
     */
    private String headers;

    /**
     * 认证配置（jsonb，<b>不含</b> apiKey / token / clientSecret）
     */
    private String authConfig;

    /**
     * 高级配置（jsonb）：timeout / retryCount / retryDelay
     */
    private String advancedConfig;

    /**
     * stdio 传输的启动配置（jsonb）：command / args
     */
    private String stdioConfig;

    /**
     * 环境变量（jsonb，secret 形态的键会被挪进凭据表）
     */
    private String envVars;

    /**
     * 内置服务不允许删
     */
    private Boolean isBuiltin;

    private Long tenantId;

    /**
     * 逻辑删除标记（⚠️ 禁用 @TableLogic —— PG 的 boolean 字段不吃它）
     */
    private Boolean deleted;

    private Instant deletedTime;

    /**
     * 创建时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant createTime;

    /**
     * 更新时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant updateTime;
}

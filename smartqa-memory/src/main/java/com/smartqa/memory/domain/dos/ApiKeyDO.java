package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 平台 API 密钥 DO —— 对应表 {@code t_api_key}。
 *
 * <p>🔴 <b>安全底线:这张表里永远不会有明文密钥。</b>
 * <ul>
 *   <li>{@code key_hash} —— 明文的 SHA-256 十六进制(64 位),唯一索引;</li>
 *   <li>{@code key_prefix} —— 明文前 8 个字符,只用于展示/排查;</li>
 *   <li>明文只在<b>签发那一次</b>的响应里返回一次,之后任何接口都只给掩码。</li>
 * </ul>
 *
 * <p>⚠️ {@code knowledge_base_ids} / {@code capabilities} 是 jsonb 列,DO 里用 {@link String} 存 JSON 文本。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_api_key")
public class ApiKeyDO {

    /**
     * 密钥 ID(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 作用域:tenant / platform
     */
    private String scopeType;

    /**
     * 密钥名称
     */
    private String name;

    /**
     * 明文前 8 位(仅展示用)
     */
    private String keyPrefix;

    /**
     * ⚠️ SHA-256 十六进制哈希 —— <b>不是明文</b>
     */
    private String keyHash;

    /**
     * 是否全量访问
     */
    private Boolean fullAccess;

    /**
     * 可见知识库 ID 列表(JSON 数组文本)
     */
    private String knowledgeBaseIds;

    /**
     * 能力清单(JSON 数组文本)
     */
    private String capabilities;

    /**
     * 最近使用时间
     */
    private Instant lastUsedAt;

    /**
     * 过期时间
     */
    private Instant expiresAt;

    /**
     * 签发人用户 ID
     */
    private String ownerUserId;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;
}

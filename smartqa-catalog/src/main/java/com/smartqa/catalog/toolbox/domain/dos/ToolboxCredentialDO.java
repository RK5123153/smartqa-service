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
 * 凭据 DO —— 对应表 {@code t_toolbox_credential}。
 *
 * <p>照搬 WeKnora 的 credential_vault 规则：
 * <ul>
 *   <li>明文<b>永不落库</b> —— {@code secretCipher} 存 AES-GCM 密文；</li>
 *   <li>明文<b>永不回显</b> —— 对外只给 {@code {configured, masked}}；</li>
 *   <li>凭据是<b>独立子资源</b>，不是主表的一个字段。</li>
 * </ul>
 *
 * <p>{@code ownerType}：mcp_service / engine / web_search / model；
 * {@code ownerId}：对应资源的主键（模型用 code）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_toolbox_credential")
public class ToolboxCredentialDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 属主类型：mcp_service / engine / web_search / model
     */
    private String ownerType;

    /**
     * 属主 ID（MCP 服务 / 引擎配置的 id；模型用 code）
     */
    private String ownerId;

    /**
     * 凭据字段名（apiKey / token / clientSecret / appSecret …）
     */
    private String fieldName;

    /**
     * 密文（带版本前缀：{@code v1:<iv>:<ciphertext>}）—— ⚠️ 绝不返回给前端
     */
    private String secretCipher;

    /**
     * 是否已配置（配置了就 true，值本身在 secret_cipher 里）
     */
    private Boolean configured;

    /**
     * 逻辑删除标记
     */
    private Boolean deleted;

    /**
     * 创建时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant createTime;

    /**
     * 更新时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant updateTime;
}

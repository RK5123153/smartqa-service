package com.smartqa.memory.model.vo.org;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 新签发的 API 密钥 —— 出参(E-9)。
 *
 * <p>🔴 <b>{@code token} 是明文,而且<b>只在这一次响应里出现</b>:
 * 服务端不存明文(只存 SHA-256 哈希),所以这一次没保存下来就<b>永远拿不回来了</b>
 * —— 只能吊销重发。{@code apiKey} 仍然是掩码。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyCreatedVO {

    /**
     * 密钥 ID
     */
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
     * 🔒 密钥(掩码)
     */
    private String apiKey;

    /**
     * 🔓 密钥明文 —— <b>只在这里返回一次</b>
     */
    private String token;

    /**
     * 是否全量访问
     */
    private Boolean fullAccess;

    /**
     * 可见知识库 ID 列表
     */
    private java.util.List<String> knowledgeBaseIds;

    /**
     * 能力清单
     */
    private java.util.List<String> capabilities;

    /**
     * 过期时间
     */
    private java.time.LocalDateTime expiresAt;

    /**
     * 签发时间
     */
    private java.time.LocalDateTime createTime;
}

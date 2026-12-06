package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.ApiKeyDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API 密钥 —— 出参(E-8 ~ E-11)。
 *
 * <p>🔴 <b>{@code apiKey} 永远是掩码,不是明文</b> —— 明文只在签发那一次(E-9)返回,
 * 而且是放在另一个字段 {@code token} 里。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyVO {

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
     * 🔒 密钥(掩码,如 {@code sk-X…abcd}) —— <b>永远不是明文</b>
     */
    private String apiKey;

    /**
     * 是否全量访问
     */
    private Boolean fullAccess;

    /**
     * 可见知识库 ID 列表
     */
    private List<String> knowledgeBaseIds;

    /**
     * 能力清单
     */
    private List<String> capabilities;

    /**
     * 最近使用时间
     */
    private LocalDateTime lastUsedAt;

    /**
     * 过期时间
     */
    private LocalDateTime expiresAt;

    /**
     * 签发时间
     */
    private LocalDateTime createTime;

    /**
     * 从 DO 拼出 VO —— 掩码用的是「明文前 4 + 后 4」。
     *
     * <p>⚠️ DO 里没有明文,所以掩码拼的是 {@code key_prefix}(明文前 8 位)的前 4 位
     * + 哈希的后 4 位 —— 够前端认人,又不泄露可用的凭据。
     */
    public static ApiKeyVO of(ApiKeyDO key) {
        return ApiKeyVO.builder()
                .id(key.getId())
                .scopeType(key.getScopeType())
                .name(key.getName())
                .apiKey(mask(key))
                .fullAccess(key.getFullAccess())
                .knowledgeBaseIds(JsonUtil.parseList(key.getKnowledgeBaseIds(), String.class))
                .capabilities(JsonUtil.parseList(key.getCapabilities(), String.class))
                .lastUsedAt(DateTimeUtil.toLocalDateTime(key.getLastUsedAt()))
                .expiresAt(DateTimeUtil.toLocalDateTime(key.getExpiresAt()))
                .createTime(DateTimeUtil.toLocalDateTime(key.getCreateTime()))
                .build();
    }

    /**
     * 掩码 —— 前 4 后 4,中间用省略号。
     *
     * <p>⚠️ 掩码的输入是 {@code key_prefix}(明文前 8 位)+ 哈希后 4 位:
     * 库里没有明文,拼不出真正的「后 4 位明文」,只能拿哈希的后 4 位顶上
     * —— 对前端来说一样是「一个认不出来的尾串」,够区分不同密钥。
     */
    private static String mask(ApiKeyDO key) {
        String prefix = key.getKeyPrefix() == null ? "" : key.getKeyPrefix();
        String hash = key.getKeyHash() == null ? "" : key.getKeyHash();
        String head = prefix.length() > 4 ? prefix.substring(0, 4) : prefix;
        String tail = hash.length() > 4 ? hash.substring(hash.length() - 4) : hash;
        if (head.isEmpty() && tail.isEmpty()) {
            return "****";
        }
        return head + "…" + tail;
    }
}

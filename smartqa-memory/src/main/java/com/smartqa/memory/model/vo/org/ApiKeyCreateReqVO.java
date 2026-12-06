package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 签发 API 密钥 —— 入参(E-9)。
 *
 * <p>🔴 <b>响应里的明文只在这一次返回</b>:之后列表只给掩码,库里只存哈希。
 */
@Data
public class ApiKeyCreateReqVO {

    /**
     * 密钥名称
     */
    @NotBlank(message = "密钥名称不能为空")
    @Size(max = 120, message = "密钥名称不能超过 120 个字符")
    private String name;

    /**
     * 是否全量访问
     */
    private Boolean fullAccess;

    /**
     * 可见知识库 ID 列表(不透明字符串)
     */
    private List<String> knowledgeBaseIds;

    /**
     * 能力清单(retrieve / chat / read_agents / …)
     */
    private List<String> capabilities;

    /**
     * 过期时间(unix 秒);不给 = 永不过期
     */
    private Long expiresAtUnix;

    /**
     * 作用域:tenant / platform(默认 tenant)
     */
    private String scopeType;

    /**
     * 操作者用户 ID(签发人)
     */
    private String operatorUserId;
}

package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 更新 API 密钥 —— 入参(E-10)。
 *
 * <p>⚠️ <b>改不了凭据本身</b>:只有 name / fullAccess / 知识库范围 / 能力 / 过期时间能改。
 * 密钥丢了只能吊销重发。
 */
@Data
public class ApiKeyUpdateReqVO {

    /**
     * 密钥 ID
     */
    @NotNull(message = "密钥 ID 不能为空")
    private Long id;

    /**
     * 密钥名称
     */
    @Size(max = 120, message = "密钥名称不能超过 120 个字符")
    private String name;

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
     * 过期时间(unix 秒)
     */
    private Long expiresAtUnix;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

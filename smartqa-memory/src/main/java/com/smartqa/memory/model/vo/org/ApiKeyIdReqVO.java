package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 吊销 API 密钥 —— 入参(E-11)。
 */
@Data
public class ApiKeyIdReqVO {

    /**
     * 密钥 ID
     */
    @NotNull(message = "密钥 ID 不能为空")
    private Long id;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

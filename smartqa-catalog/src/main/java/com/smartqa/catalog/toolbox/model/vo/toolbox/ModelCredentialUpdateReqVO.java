package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 模型凭据子资源的写入入参 —— {@code POST /v13/models/credential/update}。
 */
@Data
public class ModelCredentialUpdateReqVO {

    /**
     * 模型 ID
     */
    @NotBlank(message = "模型 ID 不能为空")
    private String code;

    /**
     * 字段名 → 密钥明文（apiKey / appSecret …）
     */
    private Map<String, String> body;
}

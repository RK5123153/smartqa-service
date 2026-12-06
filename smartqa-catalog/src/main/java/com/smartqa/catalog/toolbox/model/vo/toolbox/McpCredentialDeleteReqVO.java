package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 凭据子资源的删除入参 —— 删掉某一个字段。
 */
@Data
public class McpCredentialDeleteReqVO {

    /**
     * 属主服务 ID
     */
    @NotBlank(message = "服务 ID 不能为空")
    private String id;

    /**
     * 要删的字段名
     */
    @NotBlank(message = "凭据字段名不能为空")
    private String field;
}

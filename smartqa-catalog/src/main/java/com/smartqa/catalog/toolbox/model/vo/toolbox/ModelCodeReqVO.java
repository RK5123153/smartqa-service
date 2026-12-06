package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只要一个模型 code 的请求体。
 */
@Data
public class ModelCodeReqVO {

    @NotBlank(message = "模型 ID 不能为空")
    private String code;
}

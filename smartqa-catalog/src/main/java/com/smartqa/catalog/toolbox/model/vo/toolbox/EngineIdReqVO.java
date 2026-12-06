package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只要一个引擎配置 ID 的请求体。
 */
@Data
public class EngineIdReqVO {

    @NotBlank(message = "配置 ID 不能为空")
    private String id;
}

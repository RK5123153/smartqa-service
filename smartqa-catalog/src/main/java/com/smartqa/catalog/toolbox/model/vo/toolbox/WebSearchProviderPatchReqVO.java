package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 联网搜索供应商的「只改展示属性」入参 —— {@code /v13/engine/web-search/patch}。
 */
@Data
public class WebSearchProviderPatchReqVO {

    @NotBlank(message = "配置 ID 不能为空")
    private String id;

    private String name;

    private String description;

    private Boolean isDefault;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 联网搜索供应商的新建 / 修改入参。
 */
@Data
public class WebSearchProviderSaveReqVO {

    /**
     * 修改时必填
     */
    private String id;

    @NotBlank(message = "名称不能为空")
    private String name;

    /**
     * 供应商类型
     */
    private String provider;

    private String description;

    /**
     * 连接参数（apiKey 是秘密，会被挪进凭据表）
     */
    private Map<String, Object> parameters;

    /**
     * 是否默认供应商
     */
    private Boolean isDefault;
}

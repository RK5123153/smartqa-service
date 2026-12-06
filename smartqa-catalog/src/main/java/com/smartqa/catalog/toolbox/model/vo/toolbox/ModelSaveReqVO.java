package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 模型新建 / 修改入参 —— 两个接口共用。
 *
 * <p>⚠️ {@code apiKey} 是秘密：服务层会把它挪进凭据表（密文），
 * {@code t_ai_model} 里<b>不会</b>留下明文，返回体里也不会有它。
 */
@Data
public class ModelSaveReqVO {

    /**
     * 模型 ID（主键；修改时用它定位）
     */
    @NotBlank(message = "模型 ID 不能为空")
    private String code;

    /**
     * 展示名
     */
    private String name;

    /**
     * provider 名
     */
    private String provider;

    /**
     * 🔒 API Key（只在写入时接收，永不回显）
     */
    private String apiKey;

    /**
     * 接口地址
     */
    private String baseUrl;

    private String description;

    /**
     * 是否支持联网搜索
     */
    private Boolean webSearch;

    /**
     * 是否启用（不给 = 不动）
     */
    private Boolean enabled;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 引擎配置的新建 / 修改入参（通用形态）。
 *
 * <p>修改时 {@code id} 必填、其余「传了才改」。
 */
@Data
public class EngineSaveReqVO {

    /**
     * 修改时必填
     */
    private String id;

    /**
     * 唯一键（新建时给；不给就按 name 生成）
     */
    private String code;

    /**
     * 分区：vectorstore / storage / sandbox / websearch
     */
    private String category;

    @NotBlank(message = "名称不能为空")
    private String name;

    private String description;

    /**
     * 分区配置体
     */
    private Map<String, Object> config;

    /**
     * 索引配置体
     */
    private Map<String, Object> indexConfig;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 是否默认项
     */
    private Boolean isDefault;
}

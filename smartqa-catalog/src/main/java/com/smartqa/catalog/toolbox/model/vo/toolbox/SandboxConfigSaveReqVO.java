package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 沙箱配置的新建 / 修改入参。
 */
@Data
public class SandboxConfigSaveReqVO {

    /**
     * 修改时必填
     */
    private String id;

    @NotBlank(message = "名称不能为空")
    private String name;

    private String description;

    /**
     * 沙箱类型：docker / e2b / cube …
     */
    private String sandboxType;

    /**
     * 配置体
     */
    private Map<String, Object> config;
}

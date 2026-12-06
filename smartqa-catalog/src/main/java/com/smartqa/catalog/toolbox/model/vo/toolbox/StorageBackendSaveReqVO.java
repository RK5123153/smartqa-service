package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 存储后端的新建 / 修改入参。
 */
@Data
public class StorageBackendSaveReqVO {

    /**
     * 修改时必填
     */
    private String id;

    @NotBlank(message = "名称不能为空")
    private String name;

    /**
     * 后端类型（minio / aliyun-oss …）
     */
    private String provider;

    private String description;

    /**
     * 连接配置
     */
    private StorageBackendConfigVO config;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 是否默认后端
     */
    private Boolean isDefault;
}

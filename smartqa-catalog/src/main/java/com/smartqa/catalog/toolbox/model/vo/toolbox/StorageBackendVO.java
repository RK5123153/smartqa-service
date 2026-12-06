package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 存储后端实例 —— {@code /v13/engine/storage/*} 的返回体。
 *
 * <p>⚠️ {@code config.secretAccessKey} 是秘密：服务层会把它挪进凭据表（密文），
 * 返回时只给掩码。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class StorageBackendVO {

    private String id;

    private Long tenantId;

    /**
     * 后端名
     */
    private String name;

    /**
     * 后端类型（minio / aliyun-oss / cos / s3 …）
     */
    private String provider;

    /**
     * 连接配置
     */
    private StorageBackendConfigVO config;

    /**
     * 来源：env / user
     */
    private String source;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 兼容旧别名的标记
     */
    private Boolean legacyAlias;

    private String createdAt;

    private String updatedAt;
}

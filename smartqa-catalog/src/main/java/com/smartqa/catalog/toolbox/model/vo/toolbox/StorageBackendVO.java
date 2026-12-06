package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 存储后端实例 —— {@code /v1/engines/storage/*} 的返回体。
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
     * 说明 —— DB 里有、入参也收,但出参以前没暴露:列表页展示不了、编辑弹窗回填不了
     * (用户填的说明刷新一下就没了)。纯新增字段,不影响既有前端。
     */
    private String description;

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

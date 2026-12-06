package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 存储后端的连接配置。
 *
 * <p>⚠️ {@code secretAccessKey} 是秘密：写库前挪进凭据表，返回时只给掩码。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class StorageBackendConfigVO {

    /**
     * 访问模式
     */
    private String mode;

    /**
     * 服务地址
     */
    private String endpoint;

    private String region;

    private String accessKeyId;

    /**
     * 🔒 密钥（只在写入时接收，永不回显）
     */
    private String secretAccessKey;

    private String bucketName;

    private String pathPrefix;

    private String appId;

    private Boolean useSsl;

    private Boolean forcePathStyle;

    private Boolean useTempBucket;

    private String tempBucketName;

    private String tempRegion;
}

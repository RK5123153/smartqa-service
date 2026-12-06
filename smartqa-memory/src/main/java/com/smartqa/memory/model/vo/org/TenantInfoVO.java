package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.TenantDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 空间信息 —— 出参(E-1 / E-2)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantInfoVO {

    /**
     * 空间 ID
     */
    private Long id;

    /**
     * 空间名
     */
    private String name;

    /**
     * 空间描述
     */
    private String description;

    /**
     * 空间状态
     */
    private String status;

    /**
     * 业务线标识
     */
    private String business;

    /**
     * 存储配额(字节)
     */
    private Long storageQuota;

    /**
     * 已用存储(字节)
     */
    private Long storageUsed;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 从 DO 拼出 VO。
     */
    public static TenantInfoVO of(TenantDO tenant) {
        return TenantInfoVO.builder()
                .id(tenant.getId())
                .name(tenant.getName())
                .description(tenant.getDescription())
                .status(tenant.getStatus())
                .business(tenant.getBusiness())
                .storageQuota(tenant.getStorageQuota())
                .storageUsed(tenant.getStorageUsed())
                .createTime(DateTimeUtil.toLocalDateTime(tenant.getCreateTime()))
                .updateTime(DateTimeUtil.toLocalDateTime(tenant.getUpdateTime()))
                .build();
    }
}

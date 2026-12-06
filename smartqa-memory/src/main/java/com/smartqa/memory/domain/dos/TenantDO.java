package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 空间(租户)DO —— 对应表 {@code t_tenant}。
 *
 * <p>模型第二层:空间挂在组织下,成员({@link MemberDO})挂在空间下。
 *
 * <p>⚠️ 时间字段用 {@link Instant}(列是 {@code timestamptz});软删手写条件,不用 {@code @TableLogic}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_tenant")
public class TenantDO {

    /**
     * 空间 ID(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 机器可读稳定标识(唯一)
     */
    private String code;

    /**
     * 空间名
     */
    private String name;

    /**
     * 空间描述
     */
    private String description;

    /**
     * 空间状态(如 active)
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
     * 空间 owner 的用户 ID
     */
    private String ownerUserId;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 软删时间
     */
    private Instant deletedTime;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;

    // ────────────────────────────────────────────────────────────
    // 以下 3 个是<b>查询时用子查询带出来的 owner 信息</b>,不是表里的列。
    // ────────────────────────────────────────────────────────────

    /**
     * 代表人(空间 owner)的用户名
     */
    private String representativeUsername;

    /**
     * 代表人(空间 owner)的邮箱
     */
    private String representativeEmail;

    /**
     * 代表人(空间 owner)的头像
     */
    private String representativeAvatar;
}

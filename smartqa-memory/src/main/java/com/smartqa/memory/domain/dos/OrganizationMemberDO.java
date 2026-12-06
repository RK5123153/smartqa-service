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
 * 组织成员 DO —— 对应表 {@code t_organization_member}。
 *
 * <p>和 {@link MemberDO} 的区别:那一张是「空间成员」,这一张是「组织成员」——
 * 组织卡片上的成员列表、以及组织级角色(能不能审加入申请、能不能改组织设置)看的是这一张。
 *
 * <p>⚠️ {@code organization_id} 是 uuid 列,SQL 里比对必须 {@code CAST(#{organizationId} AS uuid)}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_organization_member")
public class OrganizationMemberDO {

    /**
     * 组织成员记录 ID(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属组织 ID(uuid)
     */
    private String organizationId;

    /**
     * 成员所属空间 ID(可空)
     */
    private Long tenantId;

    /**
     * 用户 ID
     */
    private String userId;

    /**
     * 代表用户 ID(WeKnora 语义:成员可由他人代表)
     */
    private String representativeUserId;

    /**
     * 用户名
     */
    private String username;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 头像
     */
    private String avatar;

    /**
     * 角色:admin / editor / viewer
     */
    private String role;

    /**
     * 状态:active / invited / suspended
     */
    private String status;

    /**
     * 加入时间
     */
    private Instant joinedAt;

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
    // 以下是<b>查询时 JOIN 出来的</b>,不是表里的列。
    // ────────────────────────────────────────────────────────────

    /**
     * 成员所属空间的名字(LEFT JOIN t_tenant 得到)
     */
    private String tenantName;
}

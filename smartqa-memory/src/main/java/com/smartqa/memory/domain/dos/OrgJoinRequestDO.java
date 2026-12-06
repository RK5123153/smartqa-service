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
 * 加入组织 / 角色升级申请 DO —— 对应表 {@code t_org_join_request}。
 *
 * <p>一张表两种 {@code request_type}:{@code join}(申请加入)与 {@code upgrade}(申请升级角色)。
 *
 * <p>⚠️ {@code organization_id} 是 uuid 列,SQL 里必须 {@code CAST(#{organizationId} AS uuid)}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_org_join_request")
public class OrgJoinRequestDO {

    /**
     * 申请 ID(uuid,由应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 组织 ID(uuid)
     */
    private String organizationId;

    /**
     * 申请人用户 ID
     */
    private String userId;

    /**
     * 申请人用户名
     */
    private String username;

    /**
     * 申请人邮箱
     */
    private String email;

    /**
     * 申请附言
     */
    private String message;

    /**
     * 申请类型:join / upgrade
     */
    private String requestType;

    /**
     * 升级前的角色
     */
    private String prevRole;

    /**
     * 申请的角色
     */
    private String requestedRole;

    /**
     * 状态:pending / approved / rejected / canceled
     */
    private String status;

    /**
     * 审批时间
     */
    private Instant reviewedAt;

    /**
     * 审批人
     */
    private String reviewedBy;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;
}

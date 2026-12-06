package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.OrganizationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 组织 —— 出参(列表项 / 详情共用)。
 *
 * <p>字段名是「定死」的:前端 {@code src/types/} 下本来一个组织相关的 VO 都没有,
 * 会照这份契约实现,所以<b>字段名和语义都不能随便改</b>。
 *
 * <p>⚠️ 时间字段是东八区本地时间(序列化成 {@code 2026-11-25 09:28:05}),
 * 和项目里其它日期字段一个格式。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationVO {

    /**
     * 组织 ID(UUID)
     */
    private String id;

    /**
     * 组织名
     */
    private String name;

    /**
     * 组织描述
     */
    private String description;

    /**
     * 组织头像
     */
    private String avatar;

    /**
     * 创建者(组织 owner)用户 ID
     */
    private String ownerId;

    /**
     * owner 所属的空间 ID
     */
    private Long ownerTenantId;

    /**
     * 邀请码
     */
    private String inviteCode;

    /**
     * 邀请码过期时间
     */
    private LocalDateTime inviteCodeExpiresAt;

    /**
     * 邀请码有效天数(0 = 永不过期)
     */
    private Integer inviteCodeValidityDays;

    /**
     * 加入组织是否需要审批
     */
    private Boolean requireApproval;

    /**
     * 是否可被搜索到
     */
    private Boolean searchable;

    /**
     * 成员上限(0 = 不限)
     */
    private Integer memberLimit;

    /**
     * 成员数 —— 卡片徽章 1
     */
    private Integer memberCount;

    /**
     * 共享的知识库数 —— 卡片徽章 2(本期知识库共享不做,恒为 0)
     */
    private Integer shareCount;

    /**
     * 共享的智能体数 —— 卡片徽章 3
     */
    private Integer agentShareCount;

    /**
     * 待审的加入申请数 —— 待审徽章
     */
    private Integer pendingJoinRequestCount;

    /**
     * 是不是我创建的(前端「我创建的」分组依据)
     */
    private Boolean isOwner;

    /**
     * 我在这个组织里的角色
     */
    private String myRole;

    /**
     * 我有没有待审的升级申请
     */
    private Boolean hasPendingUpgrade;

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
     *
     * @param organization      组织行
     * @param myRole            我在其中的角色(不是成员时为 null)
     * @param isOwner           是不是我创建的
     * @param hasPendingUpgrade 我有没有待审的升级申请
     */
    public static OrganizationVO of(OrganizationDO organization,
                                    String myRole,
                                    boolean isOwner,
                                    boolean hasPendingUpgrade) {
        return OrganizationVO.builder()
                .id(organization.getId())
                .name(organization.getName())
                .description(organization.getDescription())
                .avatar(organization.getAvatar())
                .ownerId(organization.getOwnerUserId())
                .ownerTenantId(organization.getOwnerTenantId())
                .inviteCode(organization.getInviteCode())
                .inviteCodeExpiresAt(DateTimeUtil.toLocalDateTime(organization.getInviteCodeExpiresAt()))
                .inviteCodeValidityDays(organization.getInviteCodeValidityDays())
                .requireApproval(organization.getRequireApproval())
                .searchable(organization.getSearchable())
                .memberLimit(organization.getMemberLimit())
                .memberCount(organization.getMemberCount() == null ? 0 : organization.getMemberCount())
                .shareCount(0)
                .agentShareCount(organization.getAgentShareCount() == null ? 0 : organization.getAgentShareCount())
                .pendingJoinRequestCount(organization.getPendingJoinRequestCount() == null
                        ? 0 : organization.getPendingJoinRequestCount())
                .isOwner(isOwner)
                .myRole(myRole)
                .hasPendingUpgrade(hasPendingUpgrade)
                .createTime(DateTimeUtil.toLocalDateTime(organization.getCreateTime()))
                .updateTime(DateTimeUtil.toLocalDateTime(organization.getUpdateTime()))
                .build();
    }
}

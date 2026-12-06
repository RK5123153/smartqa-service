package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.OrganizationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 邀请码预览 —— 出参(D-14)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationPreviewVO {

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
     * 成员数
     */
    private Integer memberCount;

    /**
     * 共享的知识库数(本期恒为 0)
     */
    private Integer shareCount;

    /**
     * 共享的智能体数
     */
    private Integer agentShareCount;

    /**
     * 我是不是已经是成员了
     */
    private Boolean isAlreadyMember;

    /**
     * 加入是否需要审批
     */
    private Boolean requireApproval;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 从 DO 拼出 VO。
     */
    public static OrganizationPreviewVO of(OrganizationDO organization, boolean alreadyMember) {
        return OrganizationPreviewVO.builder()
                .id(organization.getId())
                .name(organization.getName())
                .description(organization.getDescription())
                .avatar(organization.getAvatar())
                .memberCount(organization.getMemberCount() == null ? 0 : organization.getMemberCount())
                .shareCount(0)
                .agentShareCount(organization.getAgentShareCount() == null ? 0 : organization.getAgentShareCount())
                .isAlreadyMember(alreadyMember)
                .requireApproval(organization.getRequireApproval())
                .createTime(DateTimeUtil.toLocalDateTime(organization.getCreateTime()))
                .build();
    }
}

package com.smartqa.memory.model.vo.org;

import com.smartqa.memory.domain.dos.OrganizationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 可搜索的组织 —— 出参(D-13 / D-14)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchableOrganizationVO {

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
     * 成员上限(0 = 不限)
     */
    private Integer memberLimit;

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
     * 从 DO 拼出 VO。
     */
    public static SearchableOrganizationVO of(OrganizationDO organization, boolean alreadyMember) {
        return SearchableOrganizationVO.builder()
                .id(organization.getId())
                .name(organization.getName())
                .description(organization.getDescription())
                .avatar(organization.getAvatar())
                .memberCount(organization.getMemberCount() == null ? 0 : organization.getMemberCount())
                .memberLimit(organization.getMemberLimit())
                .shareCount(0)
                .agentShareCount(organization.getAgentShareCount() == null ? 0 : organization.getAgentShareCount())
                .isAlreadyMember(alreadyMember)
                .requireApproval(organization.getRequireApproval())
                .build();
    }
}

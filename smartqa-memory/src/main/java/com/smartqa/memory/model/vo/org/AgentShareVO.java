package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.OrgAgentShareDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 组织共享的智能体 —— 出参(D-20 / A-14 / A-15)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentShareVO {

    /**
     * 共享记录 ID(UUID)
     */
    private String id;

    /**
     * 智能体 ID(不透明字符串)
     */
    private String agentId;

    /**
     * 智能体名称
     */
    private String agentName;

    /**
     * 组织 ID
     */
    private String organizationId;

    /**
     * 组织名
     */
    private String organizationName;

    /**
     * 共享人用户 ID
     */
    private String sharedByUserId;

    /**
     * 共享人用户名
     */
    private String sharedByUsername;

    /**
     * 来源空间 ID
     */
    private Long sourceTenantId;

    /**
     * 共享权限:admin / editor / viewer
     */
    private String permission;

    /**
     * 我在这个组织里的角色
     */
    private String myRoleInOrg;

    /**
     * 我对这个智能体的权限
     */
    private String myPermission;

    /**
     * 共享时间
     */
    private LocalDateTime createTime;

    /**
     * 可见知识库列表
     */
    private List<String> scopeKb;

    /**
     * 可见知识库数量
     */
    private Integer scopeKbCount;

    /**
     * 是否允许联网搜索
     */
    private Boolean scopeWebSearch;

    /**
     * 可见 MCP 服务列表
     */
    private List<String> scopeMcp;

    /**
     * 可见 MCP 服务数量
     */
    private Integer scopeMcpCount;

    /**
     * 智能体头像
     */
    private String agentAvatar;

    /**
     * 从 DO 拼出 VO(jsonb 字段在这里反序列化成字符串数组)。
     *
     * @param share            共享记录
     * @param organizationName 组织名
     * @param myRoleInOrg      我在组织里的角色
     * @param myPermission     我对这个智能体的权限
     */
    public static AgentShareVO of(OrgAgentShareDO share,
                                  String organizationName,
                                  String myRoleInOrg,
                                  String myPermission) {
        return AgentShareVO.builder()
                .id(share.getId())
                .agentId(share.getAgentId())
                .agentName(share.getAgentName())
                .organizationId(share.getOrganizationId())
                .organizationName(organizationName)
                .sharedByUserId(share.getSharedByUserId())
                .sharedByUsername(share.getSharedByUsername())
                .sourceTenantId(share.getSourceTenantId())
                .permission(share.getPermission())
                .myRoleInOrg(myRoleInOrg)
                .myPermission(myPermission)
                .createTime(DateTimeUtil.toLocalDateTime(share.getCreateTime()))
                .scopeKb(JsonUtil.parseList(share.getScopeKb(), String.class))
                .scopeKbCount(share.getScopeKbCount())
                .scopeWebSearch(share.getScopeWebSearch())
                .scopeMcp(JsonUtil.parseList(share.getScopeMcp(), String.class))
                .scopeMcpCount(share.getScopeMcpCount())
                .agentAvatar(share.getAgentAvatar())
                .build();
    }
}

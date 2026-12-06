package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 邀请成员进组织 —— 入参(D-7)。
 */
@Data
public class OrgMemberInviteReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 成员要加入的空间 ID(可空)
     */
    private Long tenantId;

    /**
     * 被邀请人用户 ID
     */
    @NotBlank(message = "被邀请人不能为空")
    private String userId;

    /**
     * 角色:admin / editor / viewer(非法值报 20068)
     */
    @NotBlank(message = "角色不能为空")
    private String role;

    /**
     * 操作者用户 ID(必须是被邀请人所在组织的 admin)
     */
    private String operatorUserId;
}

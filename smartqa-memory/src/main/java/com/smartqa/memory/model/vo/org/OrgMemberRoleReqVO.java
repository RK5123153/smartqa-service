package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 改组织成员角色 —— 入参(D-8)。
 */
@Data
public class OrgMemberRoleReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 成员所在空间 ID
     */
    private Long tenantId;

    /**
     * 成员用户 ID(与 tenantId 二选一;都传时以 userId 优先)
     */
    private String userId;

    /**
     * 新角色:admin / editor / viewer
     */
    @NotBlank(message = "角色不能为空")
    private String role;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

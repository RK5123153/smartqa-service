package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 改空间成员角色 —— 入参(E-5)。
 */
@Data
public class MemberRoleReqVO {

    /**
     * 成员用户 ID
     */
    @NotBlank(message = "用户 ID 不能为空")
    private String userId;

    /**
     * 新角色:admin / editor / viewer
     */
    @NotBlank(message = "角色不能为空")
    private String role;

    /**
     * 空间 ID(不给就用「当前空间」)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

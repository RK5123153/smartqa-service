package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 申请升级组织角色 —— 入参(D-18)。
 */
@Data
public class OrgRequestUpgradeReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 想升到的角色:admin / editor / viewer
     */
    @NotBlank(message = "目标角色不能为空")
    private String requestedRole;

    /**
     * 申请附言
     */
    private String message;

    /**
     * 操作者用户 ID(申请人)
     */
    private String operatorUserId;
}

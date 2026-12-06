package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 按组织 ID 申请加入 —— 入参(D-11)。
 */
@Data
public class OrgJoinByIdReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String organizationId;

    /**
     * 申请附言
     */
    private String message;

    /**
     * 期望角色:admin / editor / viewer(可空,默认 viewer)
     */
    private String role;

    /**
     * 操作者用户 ID(申请人)
     */
    private String operatorUserId;
}

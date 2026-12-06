package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 审批加入申请 —— 入参(D-17)。
 */
@Data
public class OrgJoinRequestReviewReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 申请 ID(UUID)
     */
    @NotBlank(message = "申请 ID 不能为空")
    private String requestId;

    /**
     * 是否通过
     */
    @NotNull(message = "审批结果不能为空")
    private Boolean approved;

    /**
     * 审批意见
     */
    private String message;

    /**
     * 批准时赋予的角色:admin / editor / viewer(不传则用申请里写的)
     */
    private String role;

    /**
     * 操作者用户 ID(审批人)
     */
    private String operatorUserId;
}

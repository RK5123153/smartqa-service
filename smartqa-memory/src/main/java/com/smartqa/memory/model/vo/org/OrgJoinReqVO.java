package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 用邀请码加入组织 —— 入参(D-10)。
 */
@Data
public class OrgJoinReqVO {

    /**
     * 邀请码
     */
    @NotBlank(message = "邀请码不能为空")
    private String inviteCode;

    /**
     * 操作者用户 ID(加入者)
     */
    private String operatorUserId;
}

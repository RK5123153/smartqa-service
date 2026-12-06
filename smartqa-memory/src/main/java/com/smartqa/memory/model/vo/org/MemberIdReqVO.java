package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只按用户 ID 定位空间成员 —— 入参(E-6 / E-7)。
 */
@Data
public class MemberIdReqVO {

    /**
     * 成员用户 ID
     */
    @NotBlank(message = "用户 ID 不能为空")
    private String userId;

    /**
     * 空间 ID(不给就用「当前空间」)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

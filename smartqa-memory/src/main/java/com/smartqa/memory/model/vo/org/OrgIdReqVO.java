package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只要「组织 ID」的入参 —— 删除组织 / 退出组织 / 生成邀请码 共用。
 */
@Data
public class OrgIdReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

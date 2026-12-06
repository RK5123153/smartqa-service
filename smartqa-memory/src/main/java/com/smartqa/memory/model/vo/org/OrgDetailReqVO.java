package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 组织详情 —— 入参。
 */
@Data
public class OrgDetailReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 操作者用户 ID(见 {@link OrgListReqVO#operatorUserId})
     */
    private String operatorUserId;
}

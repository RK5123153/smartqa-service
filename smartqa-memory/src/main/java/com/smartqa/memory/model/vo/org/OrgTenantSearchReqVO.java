package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 搜索可邀请的空间 —— 入参(D-21)。
 */
@Data
public class OrgTenantSearchReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 关键字(空间名模糊匹配)
     */
    @NotBlank(message = "关键字不能为空")
    private String q;

    /**
     * 最多返回几条(默认 20,上限 100)
     */
    private Integer limit;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

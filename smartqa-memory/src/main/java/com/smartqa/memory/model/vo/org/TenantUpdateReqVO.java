package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 更新空间信息 —— 入参(E-2)。
 *
 * <p>只暴露「名称 + 描述」两个可编辑字段(和 WeKnora 一致)。
 */
@Data
public class TenantUpdateReqVO {

    /**
     * 空间 ID(不给就用「当前空间」)
     */
    private Long tenantId;

    /**
     * 新名称
     */
    @Size(max = 120, message = "空间名称不能超过 120 个字符")
    private String name;

    /**
     * 新描述
     */
    @Size(max = 512, message = "空间描述不能超过 512 个字符")
    private String description;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

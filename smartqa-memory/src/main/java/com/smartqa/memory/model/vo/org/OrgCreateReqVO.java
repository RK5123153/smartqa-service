package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建组织 —— 入参。
 */
@Data
public class OrgCreateReqVO {

    /**
     * 组织名(必填,重复会报 20062)
     */
    @NotBlank(message = "组织名称不能为空")
    @Size(max = 120, message = "组织名称不能超过 120 个字符")
    private String name;

    /**
     * 组织描述
     */
    @Size(max = 512, message = "组织描述不能超过 512 个字符")
    private String description;

    /**
     * 组织头像
     */
    @Size(max = 512, message = "头像地址不能超过 512 个字符")
    private String avatar;

    /**
     * 邀请码有效天数(0 = 永不过期;常见取值 1 / 7 / 30)
     */
    @Min(value = 0, message = "邀请码有效天数不能为负数")
    @Max(value = 365, message = "邀请码有效天数不能超过 365 天")
    private Integer inviteCodeValidityDays;

    /**
     * 成员上限(0 = 不限,默认 50)
     */
    @Min(value = 0, message = "成员上限不能为负数")
    private Integer memberLimit;

    /**
     * 加入组织是否需要审批
     */
    private Boolean requireApproval;

    /**
     * 是否可被搜索到
     */
    private Boolean searchable;

    /**
     * 操作者用户 ID —— 建组织的人就是 owner
     */
    private String operatorUserId;
}

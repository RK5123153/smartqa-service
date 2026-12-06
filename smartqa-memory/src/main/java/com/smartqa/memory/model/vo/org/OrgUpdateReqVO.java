package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 更新组织 —— 入参。
 *
 * <p>⚠️ 传 {@code null} 的字段<b>保持原值不动</b>(局部更新)。
 */
@Data
public class OrgUpdateReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 新名称
     */
    @Size(max = 120, message = "组织名称不能超过 120 个字符")
    private String name;

    /**
     * 新描述
     */
    @Size(max = 512, message = "组织描述不能超过 512 个字符")
    private String description;

    /**
     * 新头像
     */
    @Size(max = 512, message = "头像地址不能超过 512 个字符")
    private String avatar;

    /**
     * 邀请码有效天数(0 = 永不过期)
     */
    @Min(value = 0, message = "邀请码有效天数不能为负数")
    @Max(value = 365, message = "邀请码有效天数不能超过 365 天")
    private Integer inviteCodeValidityDays;

    /**
     * 成员上限(0 = 不限)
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
     * 操作者用户 ID
     */
    private String operatorUserId;
}

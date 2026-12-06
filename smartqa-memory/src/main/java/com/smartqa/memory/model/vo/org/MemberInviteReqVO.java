package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 邀请成员进空间 —— 入参(E-4)。
 *
 * <p>⚠️ 本项目<b>没有用户目录</b>(没有 users 表),所以被邀请人的 {@code user_id}
 * 由邮箱派生(见服务层的说明)—— 邮箱相同就是同一个人。
 */
@Data
public class MemberInviteReqVO {

    /**
     * 被邀请人邮箱
     */
    @NotBlank(message = "邮箱不能为空")
    @Email(message = "邮箱格式不对")
    private String email;

    /**
     * 角色:admin / editor / viewer
     */
    @NotBlank(message = "角色不能为空")
    private String role;

    /**
     * 空间 ID(不给就用「当前空间」)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID(邀请人)
     */
    private String operatorUserId;
}

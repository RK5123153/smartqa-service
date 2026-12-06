package com.smartqa.auth.model.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 改密入参。
 *
 * <p>⚠️ 同 {@link LoginReqVO}:这个接口<b>不许</b>加 {@code @ApiOperationLog}(会把明文密码打进日志)。
 */
@Data
public class ChangePasswordReqVO {

    /** 原密码 */
    @NotBlank(message = "原密码不能为空")
    private String oldPassword;

    /** 新密码(至少 8 位,且不能和原密码一样 —— 服务层校验) */
    @NotBlank(message = "新密码不能为空")
    private String newPassword;
}

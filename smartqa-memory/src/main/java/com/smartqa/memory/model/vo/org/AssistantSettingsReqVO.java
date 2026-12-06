package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 助手偏好 —— 入参(E-14)。
 */
@Data
public class AssistantSettingsReqVO {

    /**
     * 助手显示名(空串 = 用默认名)
     */
    @NotBlank(message = "显示名不能为空")
    private String displayName;

    /**
     * 权限上限:read_only / confirm / auto_write
     */
    @NotBlank(message = "权限上限不能为空")
    @Pattern(regexp = "read_only|confirm|auto_write", message = "权限上限只能是 read_only / confirm / auto_write")
    private String maxAccessLevel;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

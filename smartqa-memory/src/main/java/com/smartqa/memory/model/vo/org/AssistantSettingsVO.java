package com.smartqa.memory.model.vo.org;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 助手偏好 —— 出参(E-13 / E-14)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssistantSettingsVO {

    /**
     * 助手显示名 —— 后端原样返回已保存的值。
     *
     * <p>⚠️ 原注释写的「空串 = 用默认名」不成立:后端没有默认名兜底,
     * 而且入参侧 {@code @NotBlank} 根本不允许存空串(见 {@code AssistantSettingsReqVO})。
     * 没人设置过时这里是空串,前端据此显示占位即可。
     */
    private String displayName;

    /**
     * 权限上限:read_only / confirm / auto_write
     */
    private String maxAccessLevel;
}

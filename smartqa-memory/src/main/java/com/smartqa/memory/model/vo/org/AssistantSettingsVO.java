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
     * 助手显示名(空串 = 用默认名)
     */
    private String displayName;

    /**
     * 权限上限:read_only / confirm / auto_write
     */
    private String maxAccessLevel;
}

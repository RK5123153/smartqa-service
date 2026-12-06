package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 记忆开关 —— 入参(E-17)。
 */
@Data
public class MemoryEnabledReqVO {

    /**
     * 是否启用
     */
    @NotNull(message = "开关状态不能为空")
    private Boolean enabled;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

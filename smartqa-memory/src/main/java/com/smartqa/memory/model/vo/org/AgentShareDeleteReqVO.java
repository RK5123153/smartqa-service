package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 取消组织的智能体共享 —— 入参(A-16)。
 *
 * <p>⚠️ {@code id} 是 <b>agentId</b>,{@code shareId} 是共享记录 id(两者都传,以 shareId 定位)。
 */
@Data
public class AgentShareDeleteReqVO {

    /**
     * 智能体 ID
     */
    @NotNull(message = "智能体 ID 不能为空")
    private Long id;

    /**
     * 共享记录 ID(UUID)
     */
    @NotBlank(message = "共享记录 ID 不能为空")
    private String shareId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

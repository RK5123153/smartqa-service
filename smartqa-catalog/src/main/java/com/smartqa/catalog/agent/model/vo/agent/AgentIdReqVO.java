package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 只需要一个智能体 ID 的入参(详情 A-2 / 删除 A-5 / 复制 A-6)。
 */
@Data
public class AgentIdReqVO {

    /**
     * 智能体 ID
     */
    @NotNull(message = "智能体ID不能为空")
    private Long id;
}

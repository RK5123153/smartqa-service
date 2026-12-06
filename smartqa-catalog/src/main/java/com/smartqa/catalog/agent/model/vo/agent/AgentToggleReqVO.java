package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 「启用 / 停用」入参(A-7)。
 *
 * <p>⚠️ 这里改的是 <b>{@code disabledByMe}(对本人停用)</b>,<b>不是</b> {@code enabled}(全局软开关)。
 * 依据 WeKnora {@code api/agent/index.ts:190-193}:用户停用一个智能体,
 * 影响的是<b>他自己</b>的列表,不是把智能体从全局下架。
 */
@Data
public class AgentToggleReqVO {

    /**
     * 智能体 ID
     */
    @NotNull(message = "智能体ID不能为空")
    private Long id;

    /**
     * true = 停用(对本人);false = 启用
     */
    @NotNull(message = "停用状态不能为空")
    private Boolean disabled;
}

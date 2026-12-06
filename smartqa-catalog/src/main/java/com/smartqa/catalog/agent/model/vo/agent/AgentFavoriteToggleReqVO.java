package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 收藏 / 取消收藏入参(A-9)。
 *
 * <p>对应 WeKnora {@code frontend/src/api/user-favorites.ts:28-34}({@code type=agent})。
 */
@Data
public class AgentFavoriteToggleReqVO {

    /**
     * 智能体 ID
     */
    @NotNull(message = "智能体ID不能为空")
    private Long id;

    /**
     * true = 收藏;false = 取消收藏
     */
    @NotNull(message = "收藏状态不能为空")
    private Boolean favorite;
}

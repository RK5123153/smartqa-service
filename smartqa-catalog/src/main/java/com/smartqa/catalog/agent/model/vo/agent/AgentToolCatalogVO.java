package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 智能体工具目录(A-12 {@code GET /v13/agent/tools})。
 *
 * <p>对应 WeKnora {@code internal/agent/tools/catalog.go:20-28} 的 {@code AgentToolCatalog}:
 * <ul>
 *   <li>{@code tools} —— 可勾选的工具(按展示顺序);</li>
 *   <li>{@code defaultTools} —— 智能体没设过 allowed_tools 时生效的默认工具;</li>
 *   <li>{@code switchManagedTools} —— 由别的开关管着的工具(写进 allowed_tools 也不生效)。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentToolCatalogVO {

    /**
     * 可勾选的工具
     */
    private List<AgentToolVO> tools;

    /**
     * 默认工具(allowed_tools 从没设过时用这一组)
     */
    private List<String> defaultTools;

    /**
     * 由开关管理的工具(写进列表也不会被注册)
     */
    private List<String> switchManagedTools;
}

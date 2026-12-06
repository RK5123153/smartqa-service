package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工具目录 —— 照搬 WeKnora 的三段式 {@code AgentToolCatalog}。
 *
 * <p>三段的区别：
 * <ul>
 *   <li>{@code tools} —— 全量工具清单（含不可用的，带不可用原因）；</li>
 *   <li>{@code defaultTools} —— 默认就开着的那些；</li>
 *   <li>{@code switchManagedTools} —— <b>由「开关」管理</b>的那些（前端工具开关面板管的就是这批）。</li>
 * </ul>
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ToolCatalogVO {

    /**
     * 全量工具
     */
    private List<AvailableToolVO> tools;

    /**
     * 默认启用的工具名
     */
    private List<String> defaultTools;

    /**
     * 由开关管理的工具名
     */
    private List<String> switchManagedTools;
}

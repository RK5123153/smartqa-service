package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个可勾选的智能体工具。
 *
 * <p>对应 WeKnora {@code internal/agent/tools/definitions.go:112-118} 的 {@code AvailableTool}
 * + {@code catalog.go:13-16} 的 {@code AgentToolInfo}(多了 {@code requirement})。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentToolVO {

    /**
     * 工具名 —— 存进配置的 {@code allowed_tools} 里就是它
     */
    private String name;

    /**
     * 展示名
     */
    private String label;

    /**
     * 说明
     */
    private String description;

    /**
     * 分组:base | rag | wiki_read | wiki_edit | wiki_issue | data
     */
    private String group;

    /**
     * 是否是<b>破坏性</b>工具 —— 编辑器要给它标红。
     *
     * <p>依据 WeKnora {@code definitions.go} 的 {@code Danger} 标记:
     * {@code wiki_edit} 分组里的四个(写页面 / 局部替换 / 重命名 / 删除)全是 danger。
     */
    private Boolean danger;

    /**
     * 工具对知识库能力的要求
     */
    private ToolRequirementVO requirement;
}

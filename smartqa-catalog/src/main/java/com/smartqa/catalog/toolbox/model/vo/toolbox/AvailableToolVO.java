package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具目录里的一个工具 —— 照搬 WeKnora 的 {@code AvailableTool} 并补上「能不能用」。
 *
 * <p>⚠️ {@code danger=true} = <b>破坏性工具</b>（会改 / 删东西）——
 * 前端要给它加二次确认，模型侧也不该默认开启。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AvailableToolVO {

    /**
     * 工具短名（发请求 {@code ?tools=} 用它）
     */
    private String name;

    /**
     * 中文标签
     */
    private String label;

    /**
     * 说明
     */
    private String description;

    /**
     * 分组：base / rag / wiki_read / wiki_edit / wiki_issue / data
     */
    private String group;

    /**
     * 是否破坏性工具
     */
    private Boolean danger;

    /**
     * 前置条件
     */
    private ToolRequirementVO requirement;

    /**
     * 默认是否开启
     */
    private Boolean defaultEnabled;

    /**
     * 现在能不能用
     */
    private Boolean available;

    /**
     * 不能用的原因（可用时是 null）
     */
    private String unavailableReason;

    /**
     * 所属连接器（MCP 服务名）；内置工具是 null
     */
    private String connector;
}

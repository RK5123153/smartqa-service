package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一个工具的「前置条件」—— 照搬 WeKnora {@code requirement{any_of[], all_of[]}}。
 *
 * <p>取值形如 {@code connector:amap}（要装了这个 MCP 服务才能用）、
 * {@code engine:websearch}（要配了联网搜索才能用）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ToolRequirementVO {

    /**
     * 满足其中<b>任意一个</b>即可用
     */
    private List<String> anyOf;

    /**
     * 这些必须<b>全部</b>满足
     */
    private List<String> allOf;
}

package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工具对知识库能力的要求。
 *
 * <p>对应 WeKnora {@code internal/agent/tools/catalog.go:6-10} 的 {@code AgentToolRequirement}:
 * {@code any_of}(知识库至少满足一个)、{@code all_of}(全都要满足)。
 *
 * <p>能力名:vector / keyword / wiki / graph / faq
 * (WeKnora {@code internal/agent/tools/capabilities.go} 的 {@code KBCapability})。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolRequirementVO {

    /**
     * 知识库至少要暴露其中一种能力
     */
    private List<String> anyOf;

    /**
     * 知识库必须暴露全部这些能力
     */
    private List<String> allOf;
}

package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 预设对知识库的筛选规则。
 *
 * <p>对应 WeKnora {@code internal/types/agent_type_preset.go:24-35} 的 {@code AgentTypeKBFilter}:
 * {@code any_of}(至少命中一个)、{@code all_of}(全都要有)、{@code none_of}(一个都不能有)。
 * 能力名:vector / keyword / wiki / graph / faq。
 *
 * <p>三个切片都空 = 不加任何限制。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KbFilterVO {

    /**
     * 知识库至少要暴露其中一种能力
     */
    private List<String> anyOf;

    /**
     * 知识库必须暴露全部这些能力
     */
    private List<String> allOf;

    /**
     * 知识库不能暴露这些能力
     */
    private List<String> noneOf;
}

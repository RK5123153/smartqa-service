package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个提示词占位符。
 *
 * <p>对应 WeKnora {@code internal/types/placeholder.go:9-14} 的 {@code PromptPlaceholder}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaceholderItemVO {

    /**
     * 占位符名(不带花括号),比如 {@code query}
     */
    private String name;

    /**
     * 短标签
     */
    private String label;

    /**
     * 说明
     */
    private String description;
}

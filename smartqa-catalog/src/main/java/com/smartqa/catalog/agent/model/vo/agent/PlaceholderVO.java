package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 占位符目录(A-10 {@code GET /v13/agent/placeholders})—— 按提示词字段类型分组。
 *
 * <p>对应 WeKnora {@code internal/handler/custom_agent.go:931-945} 的
 * {@code PlaceholderGroups}:{@code all} 是全集,其余六组是「这个字段能用的占位符」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaceholderVO {

    /**
     * 全部占位符
     */
    private List<PlaceholderItemVO> all;

    /**
     * 普通模式(system prompt)可用的占位符
     */
    private List<PlaceholderItemVO> systemPrompt;

    /**
     * 智能体模式(agent system prompt)可用的占位符
     */
    private List<PlaceholderItemVO> agentSystemPrompt;

    /**
     * 上下文模板可用的占位符
     */
    private List<PlaceholderItemVO> contextTemplate;

    /**
     * 改写系统提示词可用的占位符
     */
    private List<PlaceholderItemVO> rewriteSystemPrompt;

    /**
     * 改写用户提示词可用的占位符
     */
    private List<PlaceholderItemVO> rewritePrompt;

    /**
     * 兜底提示词可用的占位符
     */
    private List<PlaceholderItemVO> fallbackPrompt;
}

package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 智能体类型预设「预填的配置」。
 *
 * <p>对应 WeKnora {@code internal/types/agent_type_preset.go:55-67} 的 {@code AgentTypePresetConfig}:
 * 只放「编辑器要自动填的」那几项,其余(检索阈值之类)保持用户自己填的值不变。
 *
 * <p>⚠️ 语义:<b>零值 = 不应用</b>(用户原来的值留着),不是「应用成零」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TypePresetConfigVO {

    /**
     * 系统提示词模板 ID
     */
    private String systemPromptId;

    /**
     * 采样温度
     */
    private Double temperature;

    /**
     * ReAct 循环最大轮数
     */
    private Integer maxIterations;

    /**
     * 预勾选的工具
     */
    private List<String> allowedTools;

    /**
     * 知识库选择模式:all | selected | none
     */
    private String kbSelectionMode;

    /**
     * 是否开启联网搜索
     */
    private Boolean webSearchEnabled;
}

package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 智能体类型预设的多语言文案。
 *
 * <p>对应 WeKnora {@code internal/types/agent_type_preset.go:18-21} 的 {@code AgentTypePresetI18n}。
 * 本项目前端是中文,所以只给「默认」和「简体中文」两套。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TypePresetI18nVO {

    /**
     * 标签
     */
    private String label;

    /**
     * 说明
     */
    private String description;
}

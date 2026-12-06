package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 智能体类型预设(A-11 {@code GET /v13/agent/type-presets})。
 *
 * <p>对应 WeKnora {@code internal/types/agent_type_preset.go:42-47} 的 {@code AgentTypePresetEntry}
 * + {@code config/agent_type_presets.yaml}。
 *
 * <p>作用:用户在「智能体模式」下选一个类型,编辑器把系统提示词、工具白名单、知识库范围一次填好 ——
 * 用户可以逐项改,预设只是「先把表单填上」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TypePresetVO {

    /**
     * 预设 ID:rag-qa | wiki-qa | hybrid-rag-wiki | data-analysis | custom
     */
    private String id;

    /**
     * 多语言文案(默认 / 简体中文)
     */
    private TypePresetI18nVO i18n;

    /**
     * 预填的配置(可空 —— custom 预设什么都不填)
     */
    private TypePresetConfigVO config;

    /**
     * 知识库筛选规则(可空 —— 不写就是「所有知识库都能选」)
     */
    private KbFilterVO kbFilter;
}

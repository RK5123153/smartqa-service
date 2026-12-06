package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一条推荐问题。
 *
 * <p>对应 WeKnora 的 {@code SuggestedQuestionsData} 里的问题项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SuggestedQuestionVO {

    /**
     * 问题正文
     */
    private String question;

    /**
     * 来源:agent(智能体自带的开场问题)
     */
    private String source;

    /**
     * 来源知识库 ID(可空)
     */
    private String knowledgeBaseId;

    /**
     * 来源文档 ID(可空)
     */
    private String knowledgeId;
}

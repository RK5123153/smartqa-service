package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 推荐问题入参(A-13 {@code POST /v1/agents/suggested-questions})。
 *
 * <p>对应 WeKnora {@code internal/handler/custom_agent.go:1000-1040}:
 * {@code knowledge_base_ids} / {@code knowledge_ids} 都是<b>逗号分隔的字符串</b>,
 * 本项目改成 JSON 数组(前端更顺手)。
 */
@Data
public class SuggestedQuestionReqVO {

    /**
     * 智能体 ID(不存在报 {@code 20029 AGENT_NOT_FOUND})
     */
    @NotNull(message = "智能体ID不能为空")
    private Long id;

    /**
     * 限定到这些知识库(可空 = 用智能体自己绑的那些)
     */
    private List<String> knowledgeBaseIds;

    /**
     * 限定到具体文档(可空 = 不限)
     */
    private List<String> knowledgeIds;

    /**
     * 返回条数上限(不传 = 5)
     */
    private Integer limit;
}

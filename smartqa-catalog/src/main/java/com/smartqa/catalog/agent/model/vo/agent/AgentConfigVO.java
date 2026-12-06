package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 智能体的<b>配置体</b> —— 新建 / 编辑时用。
 *
 * <p>⚠️ <b>全指针语义</b>(照搬 WeKnora {@code internal/handler/custom_agent.go:214-222}):
 * <b>没带的字段 = 保留原值</b>,不是「置空」。
 * 所以这里全部用<b>包装类型</b>({@code Boolean} / {@code Integer} / {@code Double} / {@code String}),
 * 才能区分「没传」和「传了 false / 0 / 空串」。
 *
 * <p>⚠️ Service 层处理 PATCH 的顺序是:<b>读出 jsonb → 反序列化成这个对象 →
 * 只覆盖非 null 的字段 → 序列化写回</b>。这样「没带=保留」才成立。
 *
 * <p>字段来源:WeKnora {@code internal/types/custom_agent.go:157-397} 的 {@code CustomAgentConfig}
 * (本项目只保留前端真正用到的子集 —— WeKnora 那个结构有七十多个字段,全搬过来会把 DTO 拖死)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentConfigVO {

    /**
     * 运行模式:quick-answer(RAG 直答) | smart-reasoning(ReAct 调工具)
     */
    private String agentMode;

    /**
     * 智能体类型:rag-qa | wiki-qa | hybrid-rag-wiki | data-analysis | custom
     */
    private String agentType;

    /**
     * 系统提示词
     */
    private String systemPrompt;

    /**
     * 系统提示词模板 ID
     */
    private String systemPromptId;

    /**
     * 上下文模板 ID(检索结果怎么拼)
     */
    private String contextTemplateId;

    /**
     * 上下文模板正文
     */
    private String contextTemplate;

    /**
     * 对话模型 ID
     */
    private String modelId;

    /**
     * 重排模型 ID
     */
    private String rerankModelId;

    /**
     * 采样温度
     */
    private Double temperature;

    /**
     * 单次回复的最大 token 数
     */
    private Integer maxCompletionTokens;

    /**
     * 是否开启思考模式
     */
    private Boolean thinking;

    /**
     * 推理强度:off | auto | minimal | low | medium | high | xhigh | max
     */
    private String reasoningEffort;

    /**
     * 最终答案是否带引用出处
     */
    private Boolean citationEnabled;

    /**
     * ReAct 循环最大轮数(负数 = 不限)
     */
    private Integer maxIterations;

    /**
     * 单次 LLM 调用超时秒数
     */
    private Integer llmCallTimeout;

    /**
     * 允许使用的工具(工具名字符串数组,不是结构化对象)
     */
    private List<String> allowedTools;

    /**
     * 是否开启反思
     */
    private Boolean reflectionEnabled;

    /**
     * 权限范围:read_only | confirm | auto_write。
     *
     * <p>新建智能体默认 {@code confirm}(没显式传就落 confirm,不落 auto_write);存量数据里可能为空。
     */
    private String accessLevel;

    /**
     * MCP 选择模式:all | selected | none。
     *
     * <p>⚠️ 契约 §4.2 的字段表里没列这一组,但 {@code AgentVO} 列了
     * {@code mcpSelectionMode / mcpServices / skillsSelectionMode / selectedSkills}
     * 四个徽章字段 —— 配置体里没有它们,徽章就永远是空的。所以这里补上
     * (WeKnora {@code internal/types/custom_agent.go:216-237} 本来就有)。
     */
    private String mcpSelectionMode;

    /**
     * 绑定的 MCP 服务 ID(不透明字符串数组)
     */
    private List<String> mcpServices;

    /**
     * Skills 选择模式:all | selected | none
     */
    private String skillsSelectionMode;

    /**
     * 绑定的技能名(不透明字符串数组)
     */
    private List<String> selectedSkills;

    /**
     * 知识库选择模式:all | selected | none
     */
    private String kbSelectionMode;

    /**
     * 绑定的知识库 ID(<b>不透明字符串数组</b>,不建外键、不跨服务校验)
     */
    private List<String> knowledgeBases;

    /**
     * 只有被 @ 提及时才检索知识库
     */
    private Boolean retrieveKbOnlyWhenMentioned;

    /**
     * 是否开启联网搜索
     */
    private Boolean webSearchEnabled;

    /**
     * 联网搜索服务 ID
     */
    private String webSearchProviderId;

    /**
     * 联网搜索返回条数上限
     */
    private Integer webSearchMaxResults;

    /**
     * 是否开启多轮对话
     */
    private Boolean multiTurnEnabled;

    /**
     * 多轮带入的历史轮数
     */
    private Integer historyTurns;

    /**
     * 是否开启记忆
     */
    private Boolean memoryEnabled;

    /**
     * 向量召回条数
     */
    private Integer embeddingTopK;

    /**
     * 关键词召回阈值
     */
    private Double keywordThreshold;

    /**
     * 向量召回阈值
     */
    private Double vectorThreshold;

    /**
     * 重排后保留条数
     */
    private Integer rerankTopK;

    /**
     * 重排阈值
     */
    private Double rerankThreshold;

    /**
     * 是否开启查询扩展
     */
    private Boolean enableQueryExpansion;

    /**
     * 是否开启问题改写
     */
    private Boolean enableRewrite;

    /**
     * 兜底策略:fixed(固定回复) | model(交给模型)
     */
    private String fallbackStrategy;

    /**
     * 兜底固定回复
     */
    private String fallbackResponse;

    /**
     * 开场推荐问题 —— A-13 {@code POST /v1/agents/suggested-questions} 返回的就是它。
     *
     * <p>对应 WeKnora {@code question_suggestions.starters.items}
     * ({@code internal/types/custom_agent.go:399-430})。
     *
     * <p>⚠️ <b>这是契约 §4.2 之外新增的可选字段</b>:WeKnora 的「根据知识库内容自动生成推荐问题」
     * 需要读知识库里的 FAQ/问题表,那是另一个服务的数据(ArchUnit 规则 3 + Maven 依赖限制,
     * 本模块够不着)。所以这里取「智能体自己配的一组开场问题」—— 不编数据。
     */
    private List<String> starterQuestions;
}

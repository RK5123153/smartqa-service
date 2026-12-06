package com.smartqa.catalog.agent.service;

import com.smartqa.catalog.agent.model.vo.agent.*;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 智能体的<b>静态目录</b> —— 占位符、类型预设、工具目录。
 *
 * <p>这三份都是「编辑器要展示什么」的固定清单,不是用户数据,写死在代码里:
 * 改了就要发版,而它们本来就很少变(WeKnora 那边也是 YAML / Go 常量)。
 *
 * <p>⚠️ 本服务<b>没有</b> Yaml 依赖(根 pom 的依赖树里没有 SnakeYAML 的使用),
 * 所以 YAML 里的内容直接写成了 Java 常量 —— 照抄 WeKnora 的原值,不改一个字。
 */
@Service
public class AgentCatalogService {

    // ==================================================================
    // A-10 占位符(WeKnora internal/types/placeholder.go:36-171)
    // ==================================================================

    private static final PlaceholderItemVO QUERY = item("query", "用户问题", "用户当前的问题或查询内容");
    private static final PlaceholderItemVO CONTEXTS =
            item("contexts", "检索内容", "从知识库检索到的相关内容列表");
    private static final PlaceholderItemVO CURRENT_TIME = item("current_time", "当前时间",
            "当前日期（ISO 格式：2006-01-02）。只用日期、不用时钟，避免秒级变化打断 provider 前缀缓存。");
    private static final PlaceholderItemVO CURRENT_WEEK =
            item("current_week", "当前星期", "当前星期几（如：星期一、Monday）");
    private static final PlaceholderItemVO CONVERSATION =
            item("conversation", "历史对话", "格式化的历史对话内容，用于多轮对话改写");
    private static final PlaceholderItemVO YESTERDAY =
            item("yesterday", "昨天日期", "昨天日期（格式：2006-01-02）");
    private static final PlaceholderItemVO ANSWER =
            item("answer", "助手回答", "助手的回答内容（用于对话历史格式化）");
    private static final PlaceholderItemVO KNOWLEDGE_BASES = item("knowledge_bases", "知识库列表",
            "自动格式化的知识库列表，包含名称、描述、文档数量等信息");
    private static final PlaceholderItemVO WEB_SEARCH_STATUS = item("web_search_status", "网络搜索状态",
            "网络搜索工具是否启用的状态（Enabled 或 Disabled）");
    private static final PlaceholderItemVO LANGUAGE = item("language", "用户语言",
            "用户界面的语言偏好，如 Chinese (Simplified)、English、Korean 等，用于控制 LLM 回答语言");
    private static final String CAP_VECTOR = "vector";

    // ==================================================================
    // A-11 类型预设(WeKnora config/agent_type_presets.yaml)
    // ==================================================================
    private static final String CAP_KEYWORD = "keyword";

    // ==================================================================
    // A-12 工具目录(WeKnora internal/agent/tools/definitions.go + capabilities.go)
    // ==================================================================
    private static final String CAP_WIKI = "wiki";
    private static final String CAP_GRAPH = "graph";
    /**
     * 「至少要有一个分块索引」—— 向量或关键词
     */
    private static final List<String> VECTOR_OR_KEYWORD = List.of(CAP_VECTOR, CAP_KEYWORD);
    /**
     * 「文档阅读器」对任何写了索引的知识库都能用(含纯 Wiki 的)
     */
    private static final List<String> VECTOR_OR_KEYWORD_OR_WIKI = List.of(CAP_VECTOR, CAP_KEYWORD, CAP_WIKI);
    /**
     * 只需要 Wiki 能力
     */
    private static final List<String> WIKI_ONLY = List.of(CAP_WIKI);
    /**
     * 只需要图谱能力
     */
    private static final List<String> GRAPH_ONLY = List.of(CAP_GRAPH);

    private static PlaceholderItemVO item(String name, String label, String description) {
        return PlaceholderItemVO.builder().name(name).label(label).description(description).build();
    }

    private static AgentToolVO tool(String name, String label, String description, String group,
                                    boolean danger, List<String> anyOf, List<String> allOf) {
        ToolRequirementVO requirement = null;
        if (anyOf != null || allOf != null) {
            requirement = ToolRequirementVO.builder()
                    .anyOf(anyOf)
                    .allOf(allOf)
                    .build();
        }
        return AgentToolVO.builder()
                .name(name)
                .label(label)
                .description(description)
                .group(group)
                .danger(danger)
                .requirement(requirement)
                .build();
    }

    /**
     * 占位符目录 —— 按提示词字段类型分组。
     */
    public PlaceholderVO placeholders() {
        return PlaceholderVO.builder()
                .all(List.of(QUERY, CONTEXTS, CURRENT_TIME, CURRENT_WEEK, CONVERSATION,
                        YESTERDAY, ANSWER, KNOWLEDGE_BASES, WEB_SEARCH_STATUS, LANGUAGE))
                .systemPrompt(List.of(QUERY, CONTEXTS, CURRENT_TIME, CURRENT_WEEK, LANGUAGE))
                .agentSystemPrompt(List.of(KNOWLEDGE_BASES, WEB_SEARCH_STATUS, CURRENT_TIME, LANGUAGE))
                .contextTemplate(List.of(QUERY, CONTEXTS, CURRENT_TIME, CURRENT_WEEK, LANGUAGE))
                .rewriteSystemPrompt(List.of(QUERY, CONVERSATION, CURRENT_TIME, YESTERDAY, LANGUAGE))
                .rewritePrompt(List.of(QUERY, CONVERSATION, CURRENT_TIME, YESTERDAY, LANGUAGE))
                .fallbackPrompt(List.of(QUERY, LANGUAGE))
                .build();
    }

    // ------------------------------------------------------------------

    /**
     * 智能体类型预设 —— 选了 smart-reasoning 模式后能选的类型。
     *
     * <p>每个预设预填系统提示词模板、工具白名单和知识库范围;用户可以逐项改,预设只是「先把表单填上」。
     */
    public List<TypePresetVO> typePresets() {
        return List.of(
                TypePresetVO.builder()
                        .id("rag-qa")
                        .i18n(TypePresetI18nVO.builder()
                                .label("RAG 问答")
                                .description("基于文档分块的检索式问答，适合未启用 Wiki 的文档 / FAQ 知识库。")
                                .build())
                        .config(TypePresetConfigVO.builder()
                                .systemPromptId("progressive_rag_agent")
                                .temperature(0.7)
                                .maxIterations(30)
                                .allowedTools(List.of("search_knowledge", "read_document", "list_documents"))
                                .kbSelectionMode("all")
                                .build())
                        .build(),
                TypePresetVO.builder()
                        .id("wiki-qa")
                        .i18n(TypePresetI18nVO.builder()
                                .label("Wiki 问答")
                                .description("以 Wiki 为主的检索与图谱跳转回答，必须绑定已启用 Wiki 的知识库。")
                                .build())
                        .config(TypePresetConfigVO.builder()
                                .systemPromptId("wiki_researcher")
                                .temperature(0.7)
                                .maxIterations(30)
                                .allowedTools(List.of("wiki_search", "wiki_read_page", "read_document",
                                        "wiki_flag_issue"))
                                .kbSelectionMode("all")
                                .build())
                        .build(),
                TypePresetVO.builder()
                        .id("hybrid-rag-wiki")
                        .i18n(TypePresetI18nVO.builder()
                                .label("Wiki + RAG 混合")
                                .description("先用 Wiki 建立导航和背景，再用分块检索精确引用。"
                                        + "需绑定同时启用 Wiki 与向量/关键词索引的知识库。")
                                .build())
                        .config(TypePresetConfigVO.builder()
                                .systemPromptId("hybrid_rag_wiki_agent")
                                .temperature(0.7)
                                .maxIterations(40)
                                .allowedTools(List.of("wiki_search", "wiki_read_page", "search_knowledge",
                                        "read_document", "list_documents", "wiki_flag_issue"))
                                .kbSelectionMode("all")
                                .build())
                        .build(),
                TypePresetVO.builder()
                        .id("data-analysis")
                        .i18n(TypePresetI18nVO.builder()
                                .label("数据分析")
                                .description("对 CSV / Excel 等表格文件执行 SQL 查询和统计分析。"
                                        + "请绑定包含数据文件的知识库。")
                                .build())
                        .config(TypePresetConfigVO.builder()
                                .systemPromptId("data_analyst")
                                .temperature(0.3)
                                .maxIterations(30)
                                .allowedTools(List.of("data_schema", "data_analysis"))
                                .webSearchEnabled(false)
                                .kbSelectionMode("all")
                                .build())
                        .kbFilter(KbFilterVO.builder().noneOf(List.of("faq")).build())
                        .build(),
                TypePresetVO.builder()
                        .id("custom")
                        .i18n(TypePresetI18nVO.builder()
                                .label("自定义")
                                .description("完全自定义：自行选择工具、提示词和知识库。")
                                .build())
                        .build());
    }

    /**
     * 工具目录 —— 编辑器的勾选列表 + 默认工具 + 「由开关管的工具」。
     */
    public AgentToolCatalogVO tools() {
        List<AgentToolVO> tools = List.of(
                // ---- base ----
                tool("thinking", "思考", "动态和反思性的问题解决思考工具", "base", false, null, null),
                tool("todo_write", "制定计划", "创建结构化的研究计划", "base", false, null, null),
                tool("ask_user", "向用户提问", "需要用户补充信息或做选择时，弹出卡片等待回答", "base", false, null, null),
                tool("search_conversations", "回顾历史对话", "在用户自己的历史会话中查找之前聊过的内容",
                        "base", false, null, null),
                // ---- rag ----
                tool("search_knowledge", "检索知识库", "语义、关键词或混合检索知识库分块",
                        "rag", false, VECTOR_OR_KEYWORD, null),
                tool("read_document", "阅读文档", "读取文档元数据与分块内容，支持分页和文内查找",
                        "rag", false, VECTOR_OR_KEYWORD_OR_WIKI, null),
                tool("list_documents", "浏览文档列表", "分页列出知识库中的文档",
                        "rag", false, VECTOR_OR_KEYWORD_OR_WIKI, null),
                tool("query_knowledge_graph", "查询知识图谱", "从知识图谱中查询关系",
                        "rag", false, null, GRAPH_ONLY),
                tool("database_query", "查询数据库", "查询数据库中的信息",
                        "rag", false, VECTOR_OR_KEYWORD, null),
                // ---- wiki_read ----
                tool("wiki_search", "搜索Wiki", "在Wiki中搜索页面", "wiki_read", false, null, WIKI_ONLY),
                tool("wiki_read_page", "读取Wiki页面", "读取指定的Wiki页面内容", "wiki_read", false, null, WIKI_ONLY),
                tool("wiki_flag_issue", "标记Wiki问题", "标记页面中存在的事实错误或合并冲突问题",
                        "wiki_read", false, null, WIKI_ONLY),
                // ---- wiki_edit(全是破坏性工具)----
                tool("wiki_write_page", "创建/覆盖Wiki", "创建新页面或完全覆盖已有页面",
                        "wiki_edit", true, null, WIKI_ONLY),
                tool("wiki_replace_text", "局部替换Wiki", "替换Wiki页面中的特定文本",
                        "wiki_edit", true, null, WIKI_ONLY),
                tool("wiki_rename_page", "重命名Wiki", "重命名Wiki页面并自动更新关联链接",
                        "wiki_edit", true, null, WIKI_ONLY),
                tool("wiki_delete_page", "删除Wiki", "删除Wiki页面并自动清理关联死链",
                        "wiki_edit", true, null, WIKI_ONLY),
                // ---- wiki_issue ----
                tool("wiki_read_issue", "查看Wiki问题", "查看特定的Wiki页面问题详情",
                        "wiki_issue", false, null, WIKI_ONLY),
                tool("wiki_update_issue", "更新Wiki问题状态", "更新特定的Wiki页面问题状态",
                        "wiki_issue", false, null, WIKI_ONLY),
                // ---- data ----
                tool("data_analysis", "数据分析", "理解数据文件并进行数据分析",
                        "data", false, VECTOR_OR_KEYWORD, null),
                tool("data_schema", "查看数据元信息", "获取表格文件的元信息",
                        "data", false, VECTOR_OR_KEYWORD, null));

        List<String> defaultTools = List.of(
                "search_knowledge", "read_document", "list_documents", "search_conversations", "ask_user");

        List<String> switchManagedTools = List.of(
                "web_search", "web_fetch", "search_memory", "shell_exec", "shell_exec_async",
                "read_file", "list_sandbox_files", "write_sandbox_file", "edit_sandbox_file",
                "write_skill_file", "edit_skill_file", "discover_mcp_tools", "call_mcp_tool",
                "request_secure_form", "browser_fill_secret");

        return AgentToolCatalogVO.builder()
                .tools(tools)
                .defaultTools(defaultTools)
                .switchManagedTools(switchManagedTools)
                .build();
    }
}

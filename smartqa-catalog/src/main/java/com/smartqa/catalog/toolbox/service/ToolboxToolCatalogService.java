package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxEngineConfigDO;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxMcpServiceDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxEngineConfigMapper;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxMcpServiceMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.AvailableToolVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ToolCatalogVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ToolRequirementVO;
import com.smartqa.common.utils.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 工具目录服务 —— 照搬 WeKnora 的三段式 {@code AgentToolCatalog}。
 *
 * <p><b>三段</b>：
 * <ul>
 *   <li>{@code tools} —— 全量工具（内置的 + MCP 连接器提供的）；</li>
 *   <li>{@code defaultTools} —— 默认就开着的；</li>
 *   <li>{@code switchManagedTools} —— <b>由「开关」管理</b>的（前端工具开关面板管的就是这批）。</li>
 * </ul>
 *
 * <p><b>分组枚举</b>照搬 WeKnora（{@code base} / {@code rag} / {@code wiki_read} / {@code wiki_edit} /
 * {@code wiki_issue} / {@code data}），另外加一个 {@code connector} 用来放 MCP 连接器提供的工具
 * —— WeKnora 的智能体工具目录里没有这一类（它的 MCP 服务是另一块），我们把三块聚到一页上，所以要加。
 *
 * <p><b>破坏性工具</b>（{@code danger=true}）照搬 WeKnora 的做法：{@code wiki_edit} 整组都是破坏性的
 * （写页面 / 替换文本 / 重命名 / 删除）。破坏性工具<b>不进</b>开关管理名单 —— 它们只能在智能体里显式点名。
 */
@Service
public class ToolboxToolCatalogService {

    /**
     * 分组：基础
     */
    public static final String GROUP_BASE = "base";
    /**
     * 分组：检索增强
     */
    public static final String GROUP_RAG = "rag";
    /**
     * 分组：知识库读
     */
    public static final String GROUP_WIKI_READ = "wiki_read";
    /**
     * 分组：知识库写（整组都是破坏性的）
     */
    public static final String GROUP_WIKI_EDIT = "wiki_edit";
    /**
     * 分组：问题单
     */
    public static final String GROUP_WIKI_ISSUE = "wiki_issue";
    /**
     * 分组：数据
     */
    public static final String GROUP_DATA = "data";
    /**
     * 分组：MCP 连接器提供的工具
     */
    public static final String GROUP_CONNECTOR = "connector";
    /**
     * 前置条件：向量库引擎
     */
    public static final String REQ_VECTOR_STORE = "engine:vectorstore";
    /**
     * 前置条件：存储引擎
     */
    public static final String REQ_STORAGE = "engine:storage";
    /**
     * 工具启停选择的存储行 —— category=toolbox / code=tools.selection
     */
    public static final String CATEGORY_TOOLBOX = "toolbox";
    /**
     * 工具启停选择的唯一键
     */
    public static final String CODE_TOOL_SELECTION = "tools.selection";
    private static final Logger log = LoggerFactory.getLogger(ToolboxToolCatalogService.class);
    private final ToolboxMcpServiceMapper mcpMapper;

    private final ToolboxEngineConfigMapper engineMapper;

    public ToolboxToolCatalogService(ToolboxMcpServiceMapper mcpMapper,
                                     ToolboxEngineConfigMapper engineMapper) {
        this.mcpMapper = mcpMapper;
        this.engineMapper = engineMapper;
    }

    /**
     * 内置工具的构造器
     */
    private static AvailableToolVO builtin(String name, String label, String description, String group,
                                           boolean danger, boolean defaultEnabled, List<String> requires) {
        return AvailableToolVO.builder()
                .name(name)
                .label(label)
                .description(description)
                .group(group)
                .danger(danger)
                .defaultEnabled(defaultEnabled)
                .available(true)
                .unavailableReason(null)
                .requirement(requires == null || requires.isEmpty() ? null
                        : ToolRequirementVO.builder().allOf(requires).build())
                .connector(null)
                .build();
    }

    /**
     * 分区名 → 中文名
     */
    private static String engineLabel(String category) {
        return switch (category) {
            case "vectorstore" -> "向量库";
            case "storage" -> "存储";
            case "parser" -> "解析";
            case "sandbox" -> "沙箱";
            case "websearch" -> "联网搜索";
            case "ollama" -> "Ollama";
            default -> category;
        };
    }

    /**
     * jsonb → map
     */
    private static Map<String, Object> readMap(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return JsonUtil.mapper().readValue(raw, Map.class);
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    // ------------------------------------------------------------------ 内置工具

    /**
     * 工具名归一（小写去空格）—— 前端传的名字带空格也不该认不出
     */
    public static String normalize(String name) {
        return name == null ? null : name.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 工具目录（三段式）。
     *
     * @return 全量工具 + 默认启用 + 开关管理
     */
    public ToolCatalogVO catalog() {
        List<AvailableToolVO> tools = new ArrayList<>(builtinTools());
        tools.addAll(connectorTools());

        List<String> defaults = tools.stream()
                .filter(t -> Boolean.TRUE.equals(t.getDefaultEnabled()))
                .map(AvailableToolVO::getName)
                .toList();
        List<String> switchManaged = tools.stream()
                .filter(t -> !Boolean.TRUE.equals(t.getDanger()))
                .filter(t -> !GROUP_CONNECTOR.equals(t.getGroup()))
                .map(AvailableToolVO::getName)
                .toList();

        return ToolCatalogVO.builder()
                .tools(tools)
                .defaultTools(defaults)
                .switchManagedTools(switchManaged)
                .build();
    }

    /**
     * 当前生效的工具选择串（{@code all} / {@code none} / 逗号分隔）。
     *
     * <p>没配过 → 返回 {@code null}（表示「沿用后端默认」，不是「一个都没选」）。
     */
    public String currentSelection() {
        ToolboxEngineConfigDO row = engineMapper.selectByCode(CODE_TOOL_SELECTION);
        if (row == null) {
            return null;
        }
        Map<String, Object> config = readMap(row.getConfig());
        Object selection = config.get("selection");
        return selection == null ? null : String.valueOf(selection);
    }

    /**
     * 保存工具启停选择。
     *
     * @param selection {@code all} / {@code none} / 逗号分隔的工具名
     * @return 存进去的选择串
     */
    public String saveSelection(String selection) {
        String normalized = selection == null ? "" : selection.trim();
        if (normalized.isEmpty()) {
            throw new com.smartqa.common.exception.BizException(
                    com.smartqa.common.enums.ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(),
                    "工具选择不能为空");
        }
        // 校验：点名模式下每个工具都得存在 —— 拼错的名字存下来等于「静默失效」
        if (!"all".equalsIgnoreCase(normalized) && !"none".equalsIgnoreCase(normalized)) {
            Set<String> known = new LinkedHashSet<>();
            catalog().getTools().forEach(t -> known.add(t.getName()));
            for (String raw : normalized.split(",")) {
                String name = raw.trim();
                if (name.isEmpty()) {
                    continue;
                }
                if (!known.contains(name)) {
                    throw new com.smartqa.common.exception.BizException(
                            com.smartqa.common.enums.ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(),
                            "未知的工具名:" + name);
                }
            }
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("selection", normalized);
        String json = JsonUtil.toJsonString(config);

        ToolboxEngineConfigDO existing = engineMapper.selectByCode(CODE_TOOL_SELECTION);
        if (existing == null) {
            engineMapper.insertRow(ToolboxEngineConfigDO.builder()
                    .code(CODE_TOOL_SELECTION)
                    .category(CATEGORY_TOOLBOX)
                    .name("工具启停选择")
                    .description("前端工具开关面板持久化的工具选择")
                    .config(json)
                    .indexConfig(null)
                    .source("user")
                    .status("active")
                    .isDefault(false)
                    .readonly(false)
                    .build());
        } else {
            engineMapper.updateRow(ToolboxEngineConfigDO.builder()
                    .id(existing.getId())
                    .config(json)
                    .build());
        }
        log.info("[toolbox-tools] 工具选择已保存: {}", normalized);
        return normalized;
    }

    // ------------------------------------------------------------------ 连接器工具

    /**
     * 内置工具清单（等价于 WeKnora 的智能体工具清单，但语义是 smartqa 自己的）。
     *
     * <p>⚠️ 破坏性工具整组标 {@code danger=true}，照搬 WeKnora {@code wiki_edit} 的做法。
     */
    private List<AvailableToolVO> builtinTools() {
        List<AvailableToolVO> out = new ArrayList<>();

        out.add(builtin("datetime", "当前时间", "获取当前日期和时间", GROUP_BASE, false, true, null));
        out.add(builtin("calculator", "计算器", "计算一个数学表达式的值", GROUP_BASE, false, true, null));

        out.add(builtin("knowledge_search", "知识库检索", "在已接入的知识库里检索相关片段",
                GROUP_RAG, false, true, List.of(REQ_VECTOR_STORE)));
        out.add(builtin("knowledge_read", "知识库阅读", "读取知识库里某个文档的原文内容",
                GROUP_RAG, false, false, List.of(REQ_VECTOR_STORE)));

        out.add(builtin("wiki_read_page", "读取页面", "读取知识库页面正文",
                GROUP_WIKI_READ, false, true, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_list_pages", "页面列表", "列出知识库页面目录",
                GROUP_WIKI_READ, false, true, List.of(REQ_STORAGE)));

        // ⚠️ wiki_edit 整组破坏性 —— 会改 / 删东西
        out.add(builtin("wiki_write_page", "写入页面", "新建或覆盖一个知识库页面",
                GROUP_WIKI_EDIT, true, false, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_replace_text", "替换文本", "在页面里查找并替换文本",
                GROUP_WIKI_EDIT, true, false, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_rename_page", "重命名页面", "给页面改名",
                GROUP_WIKI_EDIT, true, false, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_delete_page", "删除页面", "删除一个知识库页面",
                GROUP_WIKI_EDIT, true, false, List.of(REQ_STORAGE)));

        out.add(builtin("wiki_create_issue", "创建问题单", "在知识库里新建一个问题单",
                GROUP_WIKI_ISSUE, false, false, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_list_issues", "问题单列表", "列出知识库里的问题单",
                GROUP_WIKI_ISSUE, false, true, List.of(REQ_STORAGE)));
        out.add(builtin("wiki_update_issue", "更新问题单", "更新问题单的状态或内容",
                GROUP_WIKI_ISSUE, false, false, List.of(REQ_STORAGE)));

        out.add(builtin("sql_query", "数据查询", "对已配置的数据源执行只读查询",
                GROUP_DATA, false, false, null));
        out.add(builtin("chart_render", "图表渲染", "把查询结果渲染成图表",
                GROUP_DATA, false, false, null));

        // 前置条件是否满足（引擎分区里配了没有）
        Set<String> availableEngines = availableEngineCategories();
        out.forEach(tool -> applyAvailability(tool, availableEngines));
        return out;
    }

    /**
     * 按前置条件算出「能不能用 + 不能用的原因」
     */
    private void applyAvailability(AvailableToolVO tool, Set<String> availableEngines) {
        ToolRequirementVO requirement = tool.getRequirement();
        if (requirement == null) {
            return;
        }
        List<String> allOf = requirement.getAllOf();
        if (allOf == null || allOf.isEmpty()) {
            return;
        }
        for (String req : allOf) {
            if (req.startsWith("engine:") && !availableEngines.contains(req.substring("engine:".length()))) {
                tool.setAvailable(false);
                tool.setUnavailableReason("还没配置" + engineLabel(req.substring("engine:".length())) + "引擎");
                return;
            }
        }
    }

    /**
     * MCP 服务提供的工具 —— 每个服务一项（点进去能看到它到底提供了哪些工具）
     */
    private List<AvailableToolVO> connectorTools() {
        List<AvailableToolVO> out = new ArrayList<>();
        for (ToolboxMcpServiceDO row : mcpMapper.listAll()) {
            boolean enabled = Boolean.TRUE.equals(row.getEnabled());
            String reason = null;
            if (!enabled) {
                reason = "这个连接器已停用";
            } else if (row.getUrl() == null || row.getUrl().isBlank()) {
                reason = "还没填服务地址";
            }
            out.add(AvailableToolVO.builder()
                    .name(row.getCode())
                    .label(row.getName())
                    .description("MCP 连接器(" + row.getName() + ")提供的工具")
                    .group(GROUP_CONNECTOR)
                    .danger(false)
                    .defaultEnabled(false)
                    .available(reason == null)
                    .unavailableReason(reason)
                    .requirement(null)
                    .connector(row.getName())
                    .build());
        }
        return out;
    }

    /**
     * 已经配了（且启用）的引擎分区
     */
    private Set<String> availableEngineCategories() {
        Set<String> out = new LinkedHashSet<>();
        for (ToolboxEngineConfigDO row : engineMapper.listAll()) {
            if (!Boolean.TRUE.equals(row.getDeleted())
                    && !"disabled".equalsIgnoreCase(row.getStatus())) {
                out.add(row.getCategory());
            }
        }
        return out;
    }
}

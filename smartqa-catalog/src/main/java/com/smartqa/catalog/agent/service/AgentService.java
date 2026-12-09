package com.smartqa.catalog.agent.service;

import com.smartqa.catalog.agent.domain.dos.AiAgentDO;
import com.smartqa.catalog.agent.domain.mapper.AiAgentMapper;
import com.smartqa.catalog.agent.domain.mapper.UserFavoriteMapper;
import com.smartqa.catalog.agent.model.vo.agent.*;
import com.smartqa.catalog.agent.support.AgentCurrentUser;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.client.ModelCatalog;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.common.utils.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 智能体服务 —— 智能体的增删改查 / 启停 / 复制 / 收藏。
 *
 * <p>🔴 <b>身份一律从 {@link com.smartqa.common.auth.AuthContext} 取</b>(经 {@link AgentCurrentUser}),
 * 不再读请求头 {@code X-User-Id} —— 那个头是客户端自己声称的身份。没登录 = {@code 401 / 20090}。
 *
 * <p><b>两层结构</b>(照抄 WeKnora {@code internal/types/custom_agent.go:100-130}):主表只放展示字段,
 * 其余全在 {@code config} 这一列 jsonb 里。
 *
 * <p><b>跨服务引用一律存不透明字符串</b>:知识库 ID / MCP 服务 ID / 工具名 / 技能名都是 {@code string[]},
 * 不建外键、不跨服务校验(本模块够不着知识库服务)。要拿模型清单走 {@link ModelCatalog} 契约。
 *
 * <p><b>「没带 = 保留」的全指针语义</b>:更新时读出 jsonb → 反序列化 → 只覆盖非 null 的字段 → 序列化写回。
 */
@Service
public class AgentService {

    /**
     * 默认运行模式(与建表 DDL 的 {@code agent_mode DEFAULT 'quick-answer'} 一致)
     */
    public static final String DEFAULT_AGENT_MODE = "quick-answer";
    /**
     * 默认智能体类型
     */
    public static final String DEFAULT_AGENT_TYPE = "rag-qa";
    /**
     * 知识库 / MCP / 技能的选择模式
     */
    public static final String SELECTION_ALL = "all";
    public static final String SELECTION_SELECTED = "selected";
    public static final String SELECTION_NONE = "none";
    private static final Logger log = LoggerFactory.getLogger(AgentService.class);
    private static final Set<String> AGENT_MODES = Set.of("quick-answer", "smart-reasoning");
    private static final Set<String> AGENT_TYPES =
            Set.of("rag-qa", "wiki-qa", "hybrid-rag-wiki", "data-analysis", "custom");
    private static final Set<String> SELECTION_MODES = Set.of(SELECTION_ALL, SELECTION_SELECTED, SELECTION_NONE);
    private static final Set<String> ACCESS_LEVELS = Set.of("read_only", "confirm", "auto_write");
    private static final Set<String> FALLBACK_STRATEGIES = Set.of("fixed", "model");
    private static final Set<String> REASONING_EFFORTS =
            Set.of("off", "auto", "minimal", "low", "medium", "high", "xhigh", "max");
    private static final Set<String> CREATOR_FILTERS = Set.of("all", "mine", "others");
    private static final Set<String> SCOPES = Set.of("all", "mine", "favorites", "recents");

    /**
     * 名称最长 60 字(和列宽一致)
     */
    private static final int MAX_NAME_LENGTH = 60;

    /**
     * 复制副本名的最大重试次数
     */
    private static final int MAX_COPY_NAME_ATTEMPTS = 50;

    private final AiAgentMapper agentMapper;
    private final UserFavoriteMapper favoriteMapper;
    private final ModelCatalog modelCatalog;
    private final AgentCurrentUser currentUser;

    public AgentService(AiAgentMapper agentMapper, UserFavoriteMapper favoriteMapper, ModelCatalog modelCatalog,
                        AgentCurrentUser currentUser) {
        this.agentMapper = agentMapper;
        this.favoriteMapper = favoriteMapper;
        this.modelCatalog = modelCatalog;
        this.currentUser = currentUser;
    }

    // ------------------------------------------------------------------
    // A-1 列表
    // ------------------------------------------------------------------

    /**
     * 智能体列表 —— 分页。三个筛选可叠加:{@code creator}(谁建的)、{@code keyword}(搜什么)、
     * {@code scope}(看哪一批)。
     *
     * <p>⚠️ <b>可见性</b>:只返回「我自己建的」+「内置的」(过滤条件在
     * {@link AiAgentMapper#FILTER} 里)。别人的智能体一律看不见 —— 详情里带着系统提示词、
     * 知识库 / MCP 的 ID,不该随便让别人读到。
     *
     * @param req 入参(current / size 来自 {@code BasePageQuery})
     */
    public PageResponse<AgentVO> list(AgentListReqVO req) {
        String userId = currentUser.id();
        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        // ⚠️ offset 用 long:页码无上限,(current-1)*size 在 int 里会溢出成负数
        long offset = (long) (current - 1) * size;

        String keyword = blankToNull(req.getKeyword());
        String creator = normalizeEnum("创建者筛选", req.getCreator(), CREATOR_FILTERS, "all");
        String scope = normalizeEnum("列表范围", req.getScope(), SCOPES, "all");

        List<AiAgentDO> rows = agentMapper.pageAgents(keyword, creator, scope, userId, size, offset);
        long total = agentMapper.countAgents(keyword, creator, scope, userId);

        List<AgentVO> data = new ArrayList<>(rows.size());
        for (AiAgentDO row : rows) {
            data.add(toVO(row));
        }
        return PageResponse.of(data, total, current, size);
    }

    // ------------------------------------------------------------------
    // A-2 详情
    // ------------------------------------------------------------------

    /**
     * 智能体详情 —— 列表项 + 配置体。
     *
     * <p>⚠️ 别人的智能体一律报 {@code 20029 AGENT_NOT_FOUND}(不报「无权限」)——
     * 报 403 等于告诉对方「这个 ID 确实存在」。
     */
    public AgentDetailVO detail(AgentIdReqVO req) {
        return toDetail(requireVisibleAgent(req.getId()));
    }

    // ------------------------------------------------------------------
    // A-3 新建
    // ------------------------------------------------------------------

    /**
     * 新建智能体 —— 创建者就是当前登录用户。
     */
    public AgentDetailVO create(AgentCreateReqVO req) {
        String userId = currentUser.id();
        String userName = currentUser.name();
        String name = req.getName() == null ? "" : req.getName().trim();
        if (name.isEmpty()) {
            throw new BizException(ResponseCodeEnum.AGENT_NAME_EMPTY);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw invalidConfig("智能体名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        ensureNameAvailable(name, null);

        AgentConfigVO config = defaultConfig(req.getConfig());
        validateConfig(config);

        AiAgentDO row = AiAgentDO.builder()
                .code(newCode())
                .name(name)
                .description(blankToNull(req.getDescription()))
                .avatar(blankToNull(req.getAvatar()))
                .agentType(config.getAgentType())
                .agentMode(config.getAgentMode())
                .modelId(blankToNull(config.getModelId()))
                .rerankModelId(blankToNull(config.getRerankModelId()))
                .isBuiltin(false)
                .enabled(true)
                .disabledByMe(false)
                .config(JsonUtil.toJsonString(config))
                .creatorUserId(String.valueOf(userId))
                .creatorName(blankToNull(userName))
                .sortNo(0)
                .build();
        agentMapper.insertAgent(row);

        // ⚠️ 不在 @Insert 里写 RETURNING id(MyBatis 对 RETURNING 的映射不可靠)—— 按 code 再查一次
        Long id = agentMapper.selectIdByCode(row.getCode());
        if (id == null) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        log.info("[agent] 创建智能体 id={} code={} name={}", id, row.getCode(), row.getName());
        return toDetail(agentMapper.selectActiveById(id));
    }

    // ------------------------------------------------------------------
    // A-4 编辑(全指针:没带 = 保留)
    // ------------------------------------------------------------------

    /**
     * 编辑智能体 —— <b>没带的字段保留原值</b>,不是置空。
     *
     * <p>⚠️ <b>只有创建者能改</b>:不是本人的 → {@code 20097 AUTH_PERMISSION_DENIED}(403)。
     * 顺序是「先查出来再比 owner」—— 反过来会有 TOCTOU 窗口。
     */
    public AgentDetailVO update(AgentUpdateReqVO req) {
        AiAgentDO row = requireAgent(req.getId());
        if (Boolean.TRUE.equals(row.getIsBuiltin())) {
            throw new BizException(ResponseCodeEnum.AGENT_BUILTIN_CANT_UPDATE);
        }
        requireOwner(row);

        String name = row.getName();
        if (req.getName() != null) {
            name = req.getName().trim();
            if (name.isEmpty()) {
                throw new BizException(ResponseCodeEnum.AGENT_NAME_EMPTY);
            }
            if (name.length() > MAX_NAME_LENGTH) {
                throw invalidConfig("智能体名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
            }
            ensureNameAvailable(name, row.getId());
        }

        // description / avatar:没传(null)= 保留原值;传空串 = 清空
        String description = req.getDescription() == null ? row.getDescription() : blankToNull(req.getDescription());
        String avatar = req.getAvatar() == null ? row.getAvatar() : blankToNull(req.getAvatar());

        AgentConfigVO config = readConfig(row);
        if (req.getConfig() != null) {
            config = mergeConfig(config, req.getConfig());
            validateConfig(config);
        }

        row.setName(name);
        row.setDescription(description);
        row.setAvatar(avatar);
        row.setAgentType(config.getAgentType());
        row.setAgentMode(config.getAgentMode());
        row.setModelId(blankToNull(config.getModelId()));
        row.setRerankModelId(blankToNull(config.getRerankModelId()));
        row.setConfig(JsonUtil.toJsonString(config));
        agentMapper.updateAgent(row);

        return toDetail(agentMapper.selectActiveById(row.getId()));
    }

    // ------------------------------------------------------------------
    // A-5 删除
    // ------------------------------------------------------------------

    /**
     * 删除智能体 —— 软删(内置智能体不许删)。
     *
     * <p>⚠️ <b>只有创建者能删</b>:不是本人的 → {@code 20097 AUTH_PERMISSION_DENIED}(403)。
     */
    public boolean delete(AgentIdReqVO req) {
        AiAgentDO row = requireAgent(req.getId());
        if (Boolean.TRUE.equals(row.getIsBuiltin())) {
            throw new BizException(ResponseCodeEnum.AGENT_BUILTIN_CANT_DELETE);
        }
        requireOwner(row);
        agentMapper.softDelete(row.getId());
        log.info("[agent] 删除智能体 id={} code={}", row.getId(), row.getCode());
        return true;
    }

    // ------------------------------------------------------------------
    // A-6 复制
    // ------------------------------------------------------------------

    /**
     * 复制智能体 —— 副本名字加「副本」后缀,内置标记清掉(副本是新的自定义智能体,归当前用户)。
     *
     * <p>⚠️ WeKnora 的 {@code CopyAgent} 复制前要校验知识库可见范围;本模块够不着知识库服务,
     * 所以<b>不</b>做那一步 —— 绑定的是不透明 ID 数组,复制的是同一组 ID,含义不变。
     */
    public AgentDetailVO copy(AgentIdReqVO req) {
        String userId = currentUser.id();
        String userName = currentUser.name();
        AiAgentDO src = requireVisibleAgent(req.getId());
        String name = uniqueCopyName(src.getName());

        AiAgentDO row = AiAgentDO.builder()
                .code(newCode())
                .name(name)
                .description(src.getDescription())
                .avatar(src.getAvatar())
                .agentType(src.getAgentType())
                .agentMode(src.getAgentMode())
                .modelId(src.getModelId())
                .rerankModelId(src.getRerankModelId())
                .isBuiltin(false)
                .enabled(true)
                .disabledByMe(false)
                .config(src.getConfig())
                .creatorUserId(String.valueOf(userId))
                .creatorName(blankToNull(userName))
                .sortNo(src.getSortNo())
                .build();
        agentMapper.insertAgent(row);

        Long id = agentMapper.selectIdByCode(row.getCode());
        if (id == null) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        log.info("[agent] 复制智能体 src={} -> id={}", src.getId(), id);
        return toDetail(agentMapper.selectActiveById(id));
    }

    // ------------------------------------------------------------------
    // A-7 启用 / 停用
    // ------------------------------------------------------------------

    /**
     * 启用 / 停用 —— 改的是 {@code disabledByMe}(<b>对本人停用</b>),<b>不是</b> {@code enabled}。
     */
    public AgentVO toggle(AgentToggleReqVO req) {
        AiAgentDO row = requireAgent(req.getId());
        requireOwner(row);
        agentMapper.updateDisabledByMe(row.getId(), Boolean.TRUE.equals(req.getDisabled()));
        return toVO(agentMapper.selectActiveById(row.getId()));
    }

    // ------------------------------------------------------------------
    // A-8 / A-9 收藏
    // ------------------------------------------------------------------

    /**
     * 当前用户收藏的智能体 ID 列表 —— 「收藏」tab 用它标星。
     */
    public List<Long> favoriteIds() {
        String userId = currentUser.id();
        List<String> raw = favoriteMapper.listResourceIds(userId, UserFavoriteMapper.TYPE_AGENT);
        List<Long> ids = new ArrayList<>(raw.size());
        for (String item : raw) {
            try {
                ids.add(Long.valueOf(item));
            } catch (NumberFormatException e) {
                // 收藏表是通用的,别的资源类型的 ID 不是数字 —— 跳过,别让一条脏数据把整个列表打挂
                log.warn("[agent] 收藏表里有非数字的资源 ID,已跳过: {}", item);
            }
        }
        return ids;
    }

    /**
     * 收藏 / 取消收藏。
     *
     * @return 收藏后的状态(true = 已收藏)
     */
    public boolean toggleFavorite(AgentFavoriteToggleReqVO req) {
        String userId = currentUser.id();
        requireVisibleAgent(req.getId());
        String resourceId = String.valueOf(req.getId());
        boolean favorite = Boolean.TRUE.equals(req.getFavorite());
        try {
            if (favorite) {
                // 先复活软删的那条,再插 —— 唯一索引是部分索引(只盖 deleted=false 的行),
                // 不复活的话会插出第二条物理重复行
                favoriteMapper.revive(userId, UserFavoriteMapper.TYPE_AGENT, resourceId);
                favoriteMapper.insertFavorite(userId, UserFavoriteMapper.TYPE_AGENT, resourceId);
            } else {
                favoriteMapper.removeFavorite(userId, UserFavoriteMapper.TYPE_AGENT, resourceId);
            }
        } catch (RuntimeException e) {
            log.warn("[agent] 收藏智能体失败 userId={} agentId={}", userId, req.getId(), e);
            throw new BizException(ResponseCodeEnum.AGENT_FAVORITE_FAILED);
        }
        return favorite;
    }

    // ------------------------------------------------------------------
    // A-13 推荐问题
    // ------------------------------------------------------------------

    /**
     * 推荐问题 —— 返回智能体自己配的开场问题。
     *
     * <p>⚠️ WeKnora 是「读知识库里的 FAQ/问题表,再让模型生成」,那是知识库服务的数据,
     * 本模块<b>够不着</b>(业务模块之间只依赖 common)—— 所以取智能体自己配的开场问题,不编数据。
     */
    public List<SuggestedQuestionVO> suggestedQuestions(SuggestedQuestionReqVO req) {
        AiAgentDO row = requireVisibleAgent(req.getId());
        AgentConfigVO config = readConfig(row);
        List<String> starters = config.getStarterQuestions();
        if (starters == null || starters.isEmpty()) {
            return List.of();
        }
        int limit = (req.getLimit() == null || req.getLimit() <= 0) ? 5 : Math.min(req.getLimit(), 30);

        List<SuggestedQuestionVO> out = new ArrayList<>();
        for (String item : starters) {
            if (item == null || item.isBlank()) {
                continue;
            }
            out.add(SuggestedQuestionVO.builder()
                    .question(item)
                    .source("agent")
                    .build());
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 内部:DO → VO
    // ------------------------------------------------------------------

    /**
     * 服务间读配置 —— <b>按需做可见性校验</b>。
     *
     * <p>给 {@code GET /internal/catalog/agents/{id}} 用。服务间调用**没有用户身份**,
     * 所以「这个用户能不能用这个智能体」由调用方通过 {@code userId} 参数传进来:
     * <ul>
     *   <li><b>传了 userId</b> → 按那个用户的可见性判定(口径与公网侧完全一致:
     *       内置智能体谁都能看 / {@code creator_user_id} 等于该 userId 才可见 /
     *       {@code creator_user_id IS NULL} 的历史无主行对谁都不可见);
     *       不可见 → {@code 20029}(与「不存在」同码,不泄露存在性);</li>
     *   <li><b>没传 userId</b> → 只判存在(老调用方的行为不变)。</li>
     * </ul>
     *
     * <p>⚠️ 注意这条路径<b>不能</b>读当前请求的身份({@code AuthContext}):调用方是服务,
     * 没有 principal —— 要判的是「<b>参数里那个</b>用户能不能用」,不是「谁在调」。
     */
    public AgentDetailVO detailForInternal(Long id, String userId) {
        if (userId == null || userId.isBlank()) {
            return toDetail(requireAgent(id));
        }
        AiAgentDO row = requireAgent(id);
        if (!visibleToUser(row, userId.trim())) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        return toDetail(row);
    }

    /**
     * DO → 列表项。徽章字段(联网搜索 / 知识库 / 多轮 / MCP / 技能)都来自配置体。
     */
    public AgentVO toVO(AiAgentDO row) {
        AgentConfigVO config = readConfig(row);
        return AgentVO.builder()
                .id(row.getId())
                .code(row.getCode())
                .name(row.getName())
                .description(row.getDescription())
                .avatar(row.getAvatar())
                .isBuiltin(Boolean.TRUE.equals(row.getIsBuiltin()))
                .enabled(!Boolean.FALSE.equals(row.getEnabled()))
                .disabledByMe(Boolean.TRUE.equals(row.getDisabledByMe()))
                .modelId(row.getModelId())
                .agentMode(row.getAgentMode())
                .webSearchEnabled(Boolean.TRUE.equals(config.getWebSearchEnabled()))
                .kbSelectionMode(config.getKbSelectionMode())
                .knowledgeBases(config.getKnowledgeBases())
                .multiTurnEnabled(Boolean.TRUE.equals(config.getMultiTurnEnabled()))
                .mcpSelectionMode(config.getMcpSelectionMode())
                .mcpServices(config.getMcpServices())
                .skillsSelectionMode(config.getSkillsSelectionMode())
                .selectedSkills(config.getSelectedSkills())
                .creatorName(row.getCreatorName())
                .lastUsedAt(row.getLastUsedAt())
                .createTime(row.getCreateTime())
                .updateTime(row.getUpdateTime())
                .build();
    }

    /**
     * DO → 详情(列表项 + 配置体)。
     */
    public AgentDetailVO toDetail(AiAgentDO row) {
        AgentConfigVO config = readConfig(row);
        return AgentDetailVO.builder()
                .id(row.getId())
                .code(row.getCode())
                .name(row.getName())
                .description(row.getDescription())
                .avatar(row.getAvatar())
                .isBuiltin(Boolean.TRUE.equals(row.getIsBuiltin()))
                .enabled(!Boolean.FALSE.equals(row.getEnabled()))
                .disabledByMe(Boolean.TRUE.equals(row.getDisabledByMe()))
                .modelId(row.getModelId())
                .agentMode(row.getAgentMode())
                .webSearchEnabled(Boolean.TRUE.equals(config.getWebSearchEnabled()))
                .kbSelectionMode(config.getKbSelectionMode())
                .knowledgeBases(config.getKnowledgeBases())
                .multiTurnEnabled(Boolean.TRUE.equals(config.getMultiTurnEnabled()))
                .mcpSelectionMode(config.getMcpSelectionMode())
                .mcpServices(config.getMcpServices())
                .skillsSelectionMode(config.getSkillsSelectionMode())
                .selectedSkills(config.getSelectedSkills())
                .creatorName(row.getCreatorName())
                .lastUsedAt(row.getLastUsedAt())
                .createTime(row.getCreateTime())
                .updateTime(row.getUpdateTime())
                .config(config)
                .build();
    }

    // ------------------------------------------------------------------
    // 内部:配置体的读写 / 合并 / 校验
    // ------------------------------------------------------------------

    /**
     * 读配置体 —— jsonb 反序列化成 {@link AgentConfigVO}(读不出来就当空配置)。
     */
    private AgentConfigVO readConfig(AiAgentDO row) {
        String json = row.getConfig();
        if (json == null || json.isBlank()) {
            return new AgentConfigVO();
        }
        try {
            AgentConfigVO config = JsonUtil.parseObject(json, AgentConfigVO.class);
            return config == null ? new AgentConfigVO() : config;
        } catch (RuntimeException e) {
            // 库里存了坏 JSON(手工改过):不能让整个列表 500 —— 当成空配置,列表照样出得来
            log.warn("[agent] 智能体 {} 的 config 不是合法 JSON,按空配置处理", row.getId(), e);
            return new AgentConfigVO();
        }
    }

    /**
     * 合并配置 —— <b>patch 里非 null 的字段覆盖 base,base 里的其它字段保留</b>。
     *
     * <p>实现方式是「两边都摊成 Map 再叠加」:手写三十多个字段的逐个赋值,漏一个就是一个静默的 bug。
     */
    private AgentConfigVO mergeConfig(AgentConfigVO base, AgentConfigVO patch) {
        Map<String, Object> merged = toMap(base);
        toMap(patch).forEach((key, value) -> {
            if (value != null) {
                merged.put(key, value);
            }
        });
        AgentConfigVO result = JsonUtil.parseObject(JsonUtil.toJsonString(merged), AgentConfigVO.class);
        return result == null ? new AgentConfigVO() : result;
    }

    private Map<String, Object> toMap(AgentConfigVO config) {
        if (config == null) {
            return new LinkedHashMap<>();
        }
        String json = JsonUtil.toJsonString(config);
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> map = JsonUtil.parseMap(json, String.class, Object.class);
        return map == null ? new LinkedHashMap<>() : map;
    }

    /**
     * 新建时的默认配置(照抄 WeKnora {@code internal/types/custom_agent.go:566-640}
     * 的 {@code EnsureCreationDefaults} / {@code EnsureDefaults})。
     */
    private AgentConfigVO defaultConfig(AgentConfigVO input) {
        AgentConfigVO base = new AgentConfigVO();
        base.setAgentMode(DEFAULT_AGENT_MODE);
        base.setAgentType(DEFAULT_AGENT_TYPE);
        base.setCitationEnabled(true);
        base.setTemperature(0.7);
        base.setMaxIterations(10);
        base.setWebSearchMaxResults(5);
        base.setHistoryTurns(5);
        base.setEmbeddingTopK(10);
        base.setKeywordThreshold(0.3);
        base.setVectorThreshold(0.5);
        base.setRerankTopK(5);
        base.setFallbackStrategy("model");
        // ⚠️ 默认档位是 confirm 而不是 auto_write:auto_write = 「助手可以不经确认就写数据」,
        //    而这是**每个新建智能体的默认值** —— 用户没选过就拿到一个能直接改数据的助手。
        //    WeKnora 对未设置 / 未知档位一律落 confirm(internal/types/assistant.go:54);存量数据不动。
        base.setAccessLevel("confirm");
        base.setKbSelectionMode(SELECTION_NONE);
        base.setMcpSelectionMode(SELECTION_NONE);
        base.setSkillsSelectionMode(SELECTION_NONE);
        base.setMultiTurnEnabled(true);
        base.setWebSearchEnabled(false);
        base.setMemoryEnabled(false);
        base.setRetrieveKbOnlyWhenMentioned(false);
        base.setReflectionEnabled(false);
        base.setEnableQueryExpansion(false);
        base.setEnableRewrite(false);
        base.setThinking(false);

        AgentConfigVO merged = mergeConfig(base, input);

        // EnsureDefaults 的「0 = 没设」那一段
        if (merged.getMaxIterations() == null || merged.getMaxIterations() == 0) {
            merged.setMaxIterations(10);
        }
        if (merged.getWebSearchMaxResults() == null || merged.getWebSearchMaxResults() == 0) {
            merged.setWebSearchMaxResults(5);
        }
        if (merged.getHistoryTurns() == null || merged.getHistoryTurns() == 0) {
            merged.setHistoryTurns(5);
        }
        if (merged.getEmbeddingTopK() == null || merged.getEmbeddingTopK() == 0) {
            merged.setEmbeddingTopK(10);
        }
        if (merged.getKeywordThreshold() == null || merged.getKeywordThreshold() == 0) {
            merged.setKeywordThreshold(0.3);
        }
        if (merged.getVectorThreshold() == null || merged.getVectorThreshold() == 0) {
            merged.setVectorThreshold(0.5);
        }
        if (merged.getRerankTopK() == null || merged.getRerankTopK() == 0) {
            merged.setRerankTopK(5);
        }
        if (merged.getFallbackStrategy() == null || merged.getFallbackStrategy().isBlank()) {
            merged.setFallbackStrategy("model");
        }
        // 「智能体模式总是开多轮」(WeKnora EnsureDefaults 里的同一句)
        if ("smart-reasoning".equals(merged.getAgentMode())) {
            merged.setMultiTurnEnabled(true);
        }
        return merged;
    }

    /**
     * 配置体校验 —— 枚举值、数值范围、绑定的模型存不存在。
     */
    private void validateConfig(AgentConfigVO config) {
        if (config == null) {
            return;
        }
        checkEnum("运行模式", config.getAgentMode(), AGENT_MODES);
        checkEnum("智能体类型", config.getAgentType(), AGENT_TYPES);
        checkEnum("知识库选择模式", config.getKbSelectionMode(), SELECTION_MODES);
        checkEnum("MCP 选择模式", config.getMcpSelectionMode(), SELECTION_MODES);
        checkEnum("技能选择模式", config.getSkillsSelectionMode(), SELECTION_MODES);
        checkEnum("权限范围", config.getAccessLevel(), ACCESS_LEVELS);
        checkEnum("兜底策略", config.getFallbackStrategy(), FALLBACK_STRATEGIES);
        checkEnum("推理强度", config.getReasoningEffort(), REASONING_EFFORTS);

        Double temperature = config.getTemperature();
        if (temperature != null && (temperature < 0 || temperature > 2)) {
            throw invalidConfig("温度必须在 0 到 2 之间");
        }
        Integer maxIterations = config.getMaxIterations();
        if (maxIterations != null && maxIterations < -1) {
            throw invalidConfig("最大轮数不能小于 -1(-1 表示不限)");
        }
        Integer maxTokens = config.getMaxCompletionTokens();
        if (maxTokens != null && maxTokens <= 0) {
            throw invalidConfig("最大回复长度必须大于 0");
        }
        Integer topK = config.getEmbeddingTopK();
        if (topK != null && topK <= 0) {
            throw invalidConfig("向量召回条数必须大于 0");
        }
        Integer rerankTopK = config.getRerankTopK();
        if (rerankTopK != null && rerankTopK <= 0) {
            throw invalidConfig("重排保留条数必须大于 0");
        }
        Integer webSearchMax = config.getWebSearchMaxResults();
        if (webSearchMax != null && webSearchMax <= 0) {
            throw invalidConfig("联网搜索返回条数必须大于 0");
        }

        validateModel(config.getModelId());
        validateModel(config.getRerankModelId());
    }

    /**
     * 绑定的模型必须存在(且是启用着的)—— 停用的模型调不通,绑上去等于埋雷。
     *
     * <p>走 {@link ModelCatalog} 契约拿清单,不直接查表(那是 common 层的约定)。
     */
    private void validateModel(String modelId) {
        if (modelId == null || modelId.isBlank()) {
            return;
        }
        boolean exists = modelCatalog.listEnabled().stream()
                .anyMatch(m -> m.code() != null && m.code().equalsIgnoreCase(modelId.trim()));
        if (!exists) {
            throw new BizException(ResponseCodeEnum.AGENT_MODEL_NOT_FOUND);
        }
    }

    private void checkEnum(String field, String value, Set<String> allowed) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!allowed.contains(value)) {
            throw invalidConfig(field + "只能是 " + String.join(" / ", allowed) + " 之一");
        }
    }

    private BizException invalidConfig(String message) {
        return new BizException(ResponseCodeEnum.AGENT_CONFIG_INVALID.getErrorCode(), message);
    }

    // ------------------------------------------------------------------
    // 内部:名称 / 编码
    // ------------------------------------------------------------------

    /**
     * 同名检查 —— 已经有同名的就拒(软删掉的同名行不算,删掉的名字应该能再用)。
     */
    private void ensureNameAvailable(String name, Long excludeId) {
        if (agentMapper.countByName(name, excludeId) > 0) {
            throw new BizException(ResponseCodeEnum.AGENT_NAME_DUPLICATED);
        }
    }

    /**
     * 副本名 —— 「原名 副本」;重名了就加序号(「原名 副本(2)」)。
     */
    private String uniqueCopyName(String sourceName) {
        String base = (sourceName == null ? "" : sourceName) + " 副本";
        String candidate = base;
        for (int i = 2; i <= MAX_COPY_NAME_ATTEMPTS; i++) {
            if (agentMapper.countByName(candidate, null) == 0) {
                return candidate;
            }
            candidate = base + "(" + i + ")";
        }
        throw new BizException(ResponseCodeEnum.AGENT_NAME_DUPLICATED);
    }

    /**
     * 机器可读标识 —— 随机 UUID(和 WeKnora 用 UUID 做 ID 一个思路)。
     */
    private String newCode() {
        return "agent-" + UUID.randomUUID().toString().replace("-", "");
    }

    private AiAgentDO requireAgent(Long id) {
        if (id == null) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        AiAgentDO row = agentMapper.selectActiveById(id);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        return row;
    }

    /**
     * 读之前先判「这个智能体对我可见吗」—— 不可见就当不存在({@code 20029})。
     *
     * <p>⚠️ 可见 = <b>我建的</b> 或 <b>内置的</b>。别人的智能体一律看不见:
     * 详情里带着系统提示词和知识库 / MCP 的 ID。
     */
    private AiAgentDO requireVisibleAgent(Long id) {
        AiAgentDO row = requireAgent(id);
        if (!visibleToCurrentUser(row)) {
            throw new BizException(ResponseCodeEnum.AGENT_NOT_FOUND);
        }
        return row;
    }

    /**
     * 写之前先判「这个智能体是不是我建的」—— 不是就 {@code 20097}(403)。
     *
     * <p>⚠️ <b>顺序不能反</b>:必须先按 id 把行查出来,再拿它的 {@code creator_user_id} 比 ——
     * 反过来(先比再查)会有 TOCTOU 窗口。
     */
    private void requireOwner(AiAgentDO row) {
        AuthContext.requireOwner(row.getCreatorUserId());
    }

    /**
     * 这个智能体对当前用户可见吗 —— 我建的,或者内置的。
     */
    private boolean visibleToCurrentUser(AiAgentDO row) {
        return visibleToUser(row, currentUser.id());
    }

    /**
     * 这个智能体对<b>某个用户</b>可见吗 —— 口径与 §6.2 一致。
     *
     * <p>内置智能体是系统级 fixture,谁都能看;{@code creator_user_id} 等于该用户才可见;
     * {@code creator_user_id IS NULL} 且非内置的是历史无主行 —— 对谁都不可见。
     */
    private boolean visibleToUser(AiAgentDO row, String userId) {
        if (Boolean.TRUE.equals(row.getIsBuiltin())) {
            return true;
        }
        String creator = row.getCreatorUserId();
        // ⚠️ creator 为 null = 历史无主行(既不是我建的,也不是内置的)—— 对谁都不可见
        return creator != null && creator.equals(userId);
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 枚举入参归一 —— 不传就用默认值;传了不认识的,报参数错(不静默当默认值)。
     */
    private String normalizeEnum(String field, String value, Set<String> allowed, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    field + "只能是 " + String.join(" / ", allowed) + " 之一");
        }
        return normalized;
    }
}

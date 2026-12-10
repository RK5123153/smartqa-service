package com.smartqa.chat.service;

import com.smartqa.chat.config.ChatClientConfig;
import com.smartqa.chat.model.vo.chat.AiChatReqVO;
import com.smartqa.chat.support.ChatPromptFactory;
import com.smartqa.chat.support.ChatScope;
import com.smartqa.chat.support.ChatSupport;
import com.smartqa.chat.support.EffectiveChatParams;
import com.smartqa.chat.support.SearxngWebSearch;
import com.smartqa.chat.tools.ToolRegistry;
import com.smartqa.common.config.ChatModelRouter.Resolved;
import com.smartqa.common.config.ChatModelRouter;
import com.smartqa.common.config.ChatRetryProperties;
import com.smartqa.common.config.ModelCatalogProperties;
import com.smartqa.common.config.ModelCatalogProperties.ProviderConfig;
import com.smartqa.common.config.SseProperties;
import com.smartqa.common.support.ChatContentSupport;
import com.smartqa.common.support.ChatSource;
import com.smartqa.common.support.LogSupport;
import com.smartqa.common.support.ModelErrorSupport;
import com.smartqa.common.support.PromptComposer;
import com.smartqa.common.support.PromptOptionsSupport;
import com.smartqa.common.support.SseChatSupport;
import com.smartqa.common.support.TurnMeta;
import com.smartqa.common.support.WebSearchSupport;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * 流式对话 —— 把「动态选模型 + 会话记忆 + 联网搜索 + 工具调用」整合到一次请求里。
 *
 * <p>对应 {@code POST /v1/chat/completions}(入参 {@code AiChatReqVO},出参 SSE)。
 *
 * <p><b>为什么不用 {@code /v1/chat/**} 那套</b>:那边用的是注入进来的那个 ChatClient,
 * 它绑死在「默认 provider 的默认模型」上,没法按请求换模型。本类自己按 (provider, model)
 * 取 ChatModel 并缓存对应的 ChatClient,才能做到「同一个接口,这次用 M3、下次用 deepseek」。
 *
 * <p><b>记忆</b>:读 Cassandra 的滑动窗口,只回写「用户提问 + 助手正文」,思考链不写进记忆;
 * 每轮结束后归档到 PostgreSQL(思考链存在 {@code t_chat_message.reasoning},
 * 供前端刷新页面后回看当时的思考过程)。
 */
@Service
@Slf4j
public class ChatCompletionService {

    /**
     * @deprecated 不再使用 —— 「不传 chatId 就落 default」会让<b>所有不传 chatId 的用户共用一个会话</b>
     * (memory 那边 chatId 直接当 Cassandra 的 conversationId,跨用户串味)。
     * 现在改由 {@link ChatScope#resolve(Long, String)} 按用户派生稳定 id。
     */
    @Deprecated
    public static final String DEFAULT_CHAT_ID = "default";

    /** 模型路由:把「模型名」解析成 (provider, 模型 ID),再取到对应的 ChatModel */
    private final ChatModelRouter router;

    /** 聊天管线(读历史 / 回写记忆 / 归档)—— 复用它,别在这儿另写一份 */
    private final ChatSupport chatSupport;

    /** 工具注册表 —— 把「工具名」解析成真正要交给模型的工具 */
    private final ToolRegistry toolRegistry;

    /** 请求组装工厂 —— 「这一轮发给模型的请求长什么样」只有它说了算 */
    private final ChatPromptFactory promptFactory;

    /** SSE 超时配置(app.sse.timeout-ms) */
    private final SseProperties sseProps;

    /** 模型目录配置(app.models.*)—— 联网搜索的开关/参数从这儿拿 */
    private final ModelCatalogProperties catalog;

    /** 重试配置(app.chat-retry.*)—— 厂商挂起这一轮时自动重试 */
    private final ChatRetryProperties retryProps;

    /** 智能体配置(agentId 传了才读;查不到就当没有智能体,见 {@link AgentConfigClient}) */
    private final AgentConfigClient agentConfigClient;

    /**
     * SearXNG 降级通道 —— 厂商的联网搜索走不通时的备用搜索出口。
     *
     * <p>⚠️ <b>默认关闭</b>({@code app.searxng.enabled}):关着时行为跟以前一模一样。
     */
    private final SearxngWebSearch searxngWebSearch;

    /**
     * key = "provider:model" → ChatClient。
     *
     * <p>⚠️ 要缓存:每请求现建一个 ChatClient 的话,advisor 链、工具 Schema 都要重新组装一遍,
     * 白白浪费;而模型是有限几个,缓存起来正好。
     */
    private final Map<String, ChatClient> clients = new ConcurrentHashMap<>();

    public ChatCompletionService(ChatModelRouter router, ChatSupport chatSupport,
                                 ToolRegistry toolRegistry, ChatPromptFactory promptFactory,
                                 SseProperties sseProps, ModelCatalogProperties catalog,
                                 ChatRetryProperties retryProps, AgentConfigClient agentConfigClient,
                                 SearxngWebSearch searxngWebSearch) {
        this.router = router;
        this.chatSupport = chatSupport;
        this.toolRegistry = toolRegistry;
        this.promptFactory = promptFactory;
        this.sseProps = sseProps;
        this.catalog = catalog;
        this.retryProps = retryProps;
        this.agentConfigClient = agentConfigClient;
        this.searxngWebSearch = searxngWebSearch;
    }

    /**
     * 一轮流式对话 —— SSE 输出。
     *
     * @param req           入参(消息 / 会话 ID / 模型名 / 联网搜索 / 温度 / 工具)
     * @param userId        当前用户 ID —— <b>必须由调用方在请求线程上取好传进来</b>
     *                      (字符串:{@code t_user.id} 是 varchar(64),含 {@code u_}+十六进制这类非数字值)
     * @param authorization 原始 {@code Authorization} 头 —— 同样必须在请求线程上抓成 String
     *                      (SSE 跑在 reactor 回调线程,那边读不到;且 principal 不带原始 token)
     * @return 已经开跑的 emitter
     */
    public SseEmitter complete(AiChatReqVO req, String userId, String authorization) {
        String message = req.getMessage();
        String chatId = ChatScope.resolve(userId, req.getChatId());

        // ── 0. 智能体配置:agentId 没传 / 查不到 → params 里一个字段都不会被覆盖 ──
        //    合并规则见 EffectiveChatParams(请求显式传的优先,智能体只填没传的那几项)。
        //    ⚠️ userId 必须带上:归属校验在 catalog 侧(chat 没有智能体表,判不了),
        //    不带就退化成「只判存在」—— A 传 B 的 agentId 会按 B 的配置跑。
        EffectiveChatParams params = EffectiveChatParams.of(req,
                req.getAgentId() == null ? null
                        : agentConfigClient.findById(req.getAgentId(), userId).orElse(null));
        boolean webSearch = params.webSearch();
        double temperature = params.temperature();

        // ── 1. 动态路由到模型(教程里的「动态设置调用的模型名称」)──
        //    modelName 认 provider 名 / 别名 / 模型清单里的 code / 完整模型 ID;不传走默认模型。
        Resolved resolved = router.resolve(params.modelName());
        ChatModel chatModel = router.chatModelOf(resolved);
        log.info("[chat-completion] chatId={} agentId={} provider={} model={} webSearch={} temperature={} message='{}'",
                chatId, req.getAgentId(), resolved.provider(), resolved.model(), webSearch, temperature,
                LogSupport.abbr(message));

        // ── 2. 本次请求生效中的采样参数 + 联网搜索开关 ──
        //    ⚠️ 必须从模型默认选项 mutate 一份再改
        //    (new 一个空 ChatOptions 会把 model / api_key / max_tokens 全丢掉,见 PromptOptionsSupport)。
        ChatOptions options = PromptOptionsSupport.merge(chatModel,
                router.thinkingBudgetOf(resolved.provider()), temperature, params.maxCompletionTokens());

        // ── 2b. 联网搜索:厂商服务端搜索优先;厂商这条走不通就降级到 SearXNG ──
        //    ⚠️ 降级有两条触发路径,别只看到第一条:
        //      ① **发请求之前**:模型/provider 不支持服务端联网搜索(WebSearchSupport 直接 400)
        //         → 这里当场改走 SearXNG,来源也能一并带给前端;
        //      ② **流里**:厂商的搜索调用失败(欠费 / 限流)→ 流报错,
        //         由下面的 attempts 供应商接管,改用 SearXNG 的上下文重发一次。
        String searchContext = null;
        List<ChatSource> searchSources = List.of();
        if (webSearch) {
            ProviderConfig providerCfg = catalog.getModels().get(resolved.provider());
            try {
                options = WebSearchSupport.apply(options, providerCfg, true, resolved.provider(), resolved.model());
            }
            catch (ResponseStatusException e) {
                // 没开降级 → 维持原行为:400「模型不支持联网搜索」(不让它悄悄变成「没搜过」)
                if (!searxngWebSearch.enabled()) {
                    throw e;
                }
                log.warn("[chat-completion] 厂商联网搜索不可用(provider={} model={}),改走 SearXNG 降级通道:{}",
                        resolved.provider(), resolved.model(), e.getMessage());
                SearxngWebSearch.Fallback fallback = searchViaSearxng(message);
                searchContext = fallback.context();
                searchSources = fallback.sources();
            }
        }

        // ── 3. 组装本次请求:历史 + 本轮提问 + 工具 ──
        //    委托给 ChatPromptFactory:这样 /v1/chat/completions 和 /v1/chat/** 发给模型的请求是同一套。
        List<Message> history = chatSupport.history(chatId, authorization);
        List<Object> tools = toolRegistry.resolve(params.tools());
        ChatClient client = clientOf(resolved, chatModel);
        String systemPrompt = params.systemPrompt();

        // ── 4. 流式输出 ──
        // 整条流的总时限(app.sse.timeout-ms,默认 5 分钟)
        SseEmitter emitter = new SseEmitter(sseProps.getTimeoutMs());

        // 最后一次尝试的元信息(模型名从这儿取)
        AtomicReference<TurnMeta> lastAttempt = new AtomicReference<>();
        // ⚠️ 每次尝试的 token 用量单独记,这一轮结束时累加 ——
        //    重试过的请求要把几次的用量都算上,不能只记最后一次。
        AtomicInteger totalTokens = new AtomicInteger();

        // ── 4b. 降级状态(给路径 ② 用)──
        //    fallbackTried:一条请求最多降级一次(降级完再失败就直接报错,别无限重试)
        //    contextRef:当前这轮用的联网搜索上下文(降级后会换成 SearXNG 那份)
        //    sawText:这一轮有没有吐过正文 —— 吐过了就不能再降级重发(否则前端会看到两段答案)
        AtomicBoolean fallbackTried = new AtomicBoolean(false);
        AtomicReference<String> contextRef = new AtomicReference<>(searchContext);
        AtomicBoolean sawText = new AtomicBoolean(false);
        // ⚠️ options 上面可能被改过(联网搜索开关),不是「实际上的 final」——
        //    lambda 里要用的话得先复制一份(final 的引用)。
        final ChatOptions effectiveOptions = options;

        Supplier<Flux<ChatResponse>> attempts = () -> {
            ChatClient.ChatClientRequestSpec current = buildSpec(client, effectiveOptions, history, systemPrompt,
                    message, tools, contextRef.get());
            return attempt(current, resolved, lastAttempt, totalTokens, sawText)
                    .onErrorResume(ex -> {
                        // ⚠️ 降级条件:本次要了联网搜索 + 降级通道开着 + 厂商这条是**流里**失败的
                        //    + **一个字都还没吐**。最后一条是硬要求:吐过一半再重发,
                        //    前端会看到「半截旧答案 + 完整新答案」叠在一起。
                        if (!webSearch || fallbackTried.get() || !searxngWebSearch.enabled() || sawText.get()) {
                            return Flux.error(ex);
                        }
                        fallbackTried.set(true);
                        log.warn("[chat-completion] 厂商联网搜索在流里失败,改走 SearXNG 降级通道:{}",
                                ex.getMessage());
                        // ⚠️ 降级搜索是**阻塞**的 HTTP 调用,不能占着模型客户端的事件循环线程
                        //    → 挪到 boundedElastic 上跑
                        return Mono.fromCallable(() -> searchViaSearxng(message))
                                .subscribeOn(Schedulers.boundedElastic())
                                .flatMapMany(fallback -> {
                                    contextRef.set(fallback.context());
                                    ChatClient.ChatClientRequestSpec retry = buildSpec(client, effectiveOptions,
                                            history, systemPrompt, message, tools, fallback.context());
                                    return attempt(retry, resolved, lastAttempt, totalTokens, sawText);
                                })
                                // 降级通道也失败 → 报**原来那个错**(厂商的错更有信息量:
                                // 「额度不足」比「SearXNG 连不上」更能说明问题)
                                .onErrorResume(e2 -> {
                                    log.warn("[chat-completion] SearXNG 降级通道也失败:{}", e2.getMessage());
                                    return Flux.error(ex);
                                });
                    });
        };

        // 收尾动作(写记忆 / 归档)复用 ChatSupport 的那一份实现
        SseChatSupport.pump(
                attempts,
                retryProps.getPauseTurnAttempts(),
                emitter,
                chatSupport.turnHandler(chatId, message,
                        () -> finalMeta(lastAttempt, resolved, totalTokens.get(), webSearch),
                        "[chat-completion] ", authorization),
                // ⚠️ 降级通道的来源(路径 ①)要带出去,前端才有「来源」列表;
                //    路径 ② 的来源拿不到(流已经开始发了)—— 那份 URL 在提示词里,模型引用时能带出来。
                searchSources);

        return emitter;
    }

    /**
     * 组装本次请求(有联网搜索上下文时,上下文拼在问题前面)。
     */
    private ChatClient.ChatClientRequestSpec buildSpec(ChatClient client, ChatOptions options,
                                                       List<Message> history, String systemPrompt,
                                                       String message, List<Object> tools,
                                                       String searchContext) {
        return promptFactory.build(client, options, history, systemPrompt, message, tools, searchContext);
    }

    /**
     * 走 SearXNG 降级通道搜一下。
     *
     * <p>⚠️ 搜不了就把原因翻译成 400 —— 不给前端一个没头没脑的 500,
     * 也不装作「搜过了」(那会让用户拿到模型的过时知识还以为那是联网查来的)。
     */
    private SearxngWebSearch.Fallback searchViaSearxng(String query) {
        try {
            return searxngWebSearch.search(query);
        }
        catch (RuntimeException e) {
            log.warn("[chat-completion] SearXNG 降级搜索失败:{}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "联网搜索不可用:厂商侧不支持或调用失败,SearXNG 降级通道也搜不了(" + e.getMessage() + ")");
        }
    }

    /**
     * 跑一次尝试 —— 订阅模型流,顺便把这一次的 token 用量记下来。
     *
     * <p>⚠️ <b>每次调用都是一条全新的流</b>:厂商把这一轮挂起时,{@code SseChatSupport}
     * 会再调一次本方法,把同一个请求原样重发一遍(见 {@code app.chat-retry.pause-turn-attempts})。
     *
     * @param spec        本次的请求描述
     * @param resolved    这次用的 (provider, 模型)
     * @param lastAttempt 收下「最后一次尝试」的元信息
     * @param totalTokens 累加每一次尝试的 token 用量
     * @param sawText     记下「这一轮有没有吐过正文」(降级重发的前提条件)
     */
    private Flux<ChatResponse> attempt(ChatClient.ChatClientRequestSpec spec, Resolved resolved,
                                       AtomicReference<TurnMeta> lastAttempt, AtomicInteger totalTokens,
                                       AtomicBoolean sawText) {
        // 这一次尝试自己的用量(中间分片的 usage 都是 0,只有最后一帧是全的)
        AtomicReference<TurnMeta> attemptMeta = new AtomicReference<>();
        return spec.stream().chatResponse()
                .doOnNext(cr -> {
                    attemptMeta.set(
                            ChatSupport.keepUsage(attemptMeta.get(), chatSupport.metaOf(cr, resolved.model())));
                    // ⚠️ 记一下「有没有吐过正文」:降级重发只在「一个字都没吐」时才做,
                    //    否则前端会看到半截旧答案 + 完整新答案叠在一起。
                    String answer = ChatContentSupport.extractAnswer(cr);
                    if (answer != null && !answer.isBlank()) {
                        sawText.set(true);
                    }
                })
                .doOnComplete(() -> {
                    TurnMeta m = attemptMeta.get();
                    if (m == null) {
                        return;
                    }
                    lastAttempt.set(m);
                    if (m.totalTokens() != null) {
                        totalTokens.addAndGet(m.totalTokens());
                    }
                })
                // ⚠️ 厂商的报错原文是一坨 JSON,而且全局异常处理器对不认识的异常一律回
                //    「服务器内部错误」—— 前端等于啥也没收到。这里就地翻译成一句带上下文的话。
                //    (翻译规则见 ModelErrorSupport —— 客服问答那条路径也用同一份。)
                .onErrorMap(ex -> ModelErrorSupport.wrap(ex, router, resolved));
    }

    /**
     * 这一轮最终的元信息 —— 模型名取最后一次尝试的,token 用量是<b>所有尝试加起来</b>的。
     *
     * <p>联网搜索是请求参数,模型响应里没有,所以要由发起请求的这一层告诉归档层。
     */
    private static TurnMeta finalMeta(AtomicReference<TurnMeta> lastAttempt, Resolved resolved,
                                      int totalTokens, boolean webSearch) {
        TurnMeta m = lastAttempt.get();
        String model = (m == null || m.model() == null || m.model().isBlank())
                ? resolved.model() : m.model();
        return new TurnMeta(model, totalTokens, webSearch);
    }

    /**
     * 取(并缓存)这个模型对应的 ChatClient。
     *
     * <p>advisor 链和系统提示词跟默认那个 ChatClient 完全一致(共用 {@code ChatClientConfig} 里的同一份),
     * 免得「同一个问题,走这个接口和走 /v1/chat 的日志格式不一样」。
     */
    private ChatClient clientOf(Resolved resolved, ChatModel chatModel) {
        return clients.computeIfAbsent(resolved.provider() + ":" + resolved.model(),
                key -> ChatClient.builder(chatModel)
                        .defaultSystem(PromptComposer.DEFAULT_SYSTEM)
                        .defaultAdvisors(ChatClientConfig.defaultAdvisors())
                        .build());
    }
}

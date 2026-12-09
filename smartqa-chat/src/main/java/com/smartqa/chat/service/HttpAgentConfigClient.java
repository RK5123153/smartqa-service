package com.smartqa.chat.service;

import com.smartqa.chat.model.agent.AgentConfig;
import com.smartqa.common.client.http.RemoteServiceResolver;
import com.smartqa.common.client.http.TracePropagator;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 读智能体配置的 HTTP 实现 —— 走 catalog 的 {@code GET /internal/catalog/agents/{id}}。
 *
 * <p>⚠️ <b>走 {@code /internal/**} 而不是 {@code POST /v1/agents/detail}</b>:
 * 服务间调用不带用户 token(be-auth 已把 {@code /internal/**} 放进 permit-paths),
 * 对外端点将来切 enforced 后会要 token,拿它做服务间调用等于把聊天链路绑在登录态上。
 *
 * <p>⚠️ <b>缓存 30 秒</b>:和 {@code RemoteModelCatalog} 同一个理由 —— 不让 catalog 变成聊天链路的前置条件,
 * 每个请求多一跳。改完智能体配置最多等一个 TTL 生效。
 *
 * <p>⚠️ <b>任何失败都退化成「没有智能体」</b>(返回 {@link Optional#empty()}):
 * catalog 挂了 / 智能体被删 / 端点还没上线,都只是「这一轮不套智能体配置」,
 * 绝不能让整个对话 500。退化后的行为与前端没传 agentId 完全一致。
 */
@Component
@Slf4j
public class HttpAgentConfigClient implements AgentConfigClient {

    /** 目标服务名 */
    private static final String SERVICE_ID = "smartqa-catalog";

    /** 缓存有效期(毫秒) */
    private static final long CACHE_TTL_MILLIS = 30_000L;

    private final RemoteServiceResolver resolver;
    private final RestClient restClient;
    private final TracePropagator tracePropagator;
    private final String fallbackUrl;

    /**
     * {@code agentId:userId} → (配置, 缓存时刻);查不到的也缓存成 empty,免得对不存在的 ID 反复打 catalog。
     *
     * <p>⚠️ <b>key 必须带 userId</b>:可见性是按人判的,只按 agentId 缓存会让 A 的结果漏给 B。
     */
    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    /**
     * ⚠️ <b>{@code RestClient.Builder} 要用容器里那个</b>,不要自己 {@code RestClient.builder()}:
     * Spring Boot 自动配置的那个带着 observation 埋点(Micrometer),客户端调用才会产生 span。
     */
    public HttpAgentConfigClient(RemoteServiceResolver resolver,
                                 RestClient.Builder builder,
                                 TracePropagator tracePropagator,
                                 @Value("${app.remote.catalog.url:}") String fallbackUrl) {
        this.resolver = resolver;
        this.tracePropagator = tracePropagator;
        this.fallbackUrl = fallbackUrl;
        this.restClient = builder.build();
    }

    @Override
    public Optional<AgentConfig> findById(Long agentId, String userId) {
        if (agentId == null) {
            return Optional.empty();
        }
        // ⚠️ 缓存 key 必须带 userId:可见性是按人判的,只按 agentId 缓存会让 A 的结果漏给 B。
        String cacheKey = agentId + ":" + (userId == null ? "" : userId);
        Cached cached = cache.get(cacheKey);
        if (cached != null && System.currentTimeMillis() - cached.at < CACHE_TTL_MILLIS) {
            return cached.config;
        }
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            String uri = base + "/internal/catalog/agents/" + agentId
                    + (userId == null || userId.isBlank() ? ""
                            : "?userId=" + URLEncoder.encode(userId, StandardCharsets.UTF_8));
            AgentDetailPayload payload = restClient.get()
                    .uri(uri)
                    .header("X-Request-Id", traceId())
                    .headers(tracePropagator::inject)
                    .retrieve()
                    .body(AgentDetailPayload.class);
            Optional<AgentConfig> config = toConfig(payload);
            cache.put(cacheKey, new Cached(config, System.currentTimeMillis()));
            return config;
        } catch (RuntimeException e) {
            // ⚠️ 取不到就当没有智能体 —— 对话链路不能因为 catalog 抖一下就全挂。
            //    「不可见」catalog 回 20029,在这里同样退化成「没有智能体」,不泄露存在性。
            log.warn("[agent-config] 读智能体配置失败 agentId={} userId={},本轮不套智能体配置: {}",
                    agentId, userId, e.getMessage());
            return Optional.empty();
        }
    }

    /** 被停用的智能体按「没配」处理 —— 用户在列表里把它关掉了,不该继续生效。 */
    private static Optional<AgentConfig> toConfig(AgentDetailPayload payload) {
        if (payload == null || payload.config() == null) {
            return Optional.empty();
        }
        if (payload.enabled() != null && !payload.enabled()) {
            return Optional.empty();
        }
        return Optional.of(payload.config().toAgentConfig());
    }

    private static String traceId() {
        String id = MDC.get("traceId");
        return (id == null || id.isBlank()) ? null : id;
    }

    private record Cached(Optional<AgentConfig> config, long at) {
    }

    /**
     * catalog 侧 {@code AgentDetailVO} 的<b>读侧投影</b> —— 只声明对话链路用得到的字段,
     * 多余字段由 Jackson 忽略(所以 catalog 那边加字段不会把这里打挂)。
     */
    private record AgentDetailPayload(Boolean enabled, AgentConfigPayload config) {
    }

    /** catalog 侧 {@code AgentConfigVO} 的读侧投影。 */
    private record AgentConfigPayload(String systemPrompt,
                                      String modelId,
                                      Double temperature,
                                      Integer maxCompletionTokens,
                                      Boolean thinking,
                                      String reasoningEffort,
                                      List<String> allowedTools,
                                      Boolean webSearchEnabled,
                                      List<String> knowledgeBases) {

        private AgentConfig toAgentConfig() {
            return new AgentConfig(systemPrompt, modelId, temperature, maxCompletionTokens,
                    thinking, reasoningEffort, allowedTools, webSearchEnabled, knowledgeBases);
        }
    }
}

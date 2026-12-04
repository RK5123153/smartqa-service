package com.smartqa.common.client;

import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.api.CatalogModelsResponse;
import com.smartqa.common.client.http.RemoteServiceResolver;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import com.smartqa.common.client.http.TracePropagator;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 远端模型清单 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么 chat 不直接查库</b>:模型清单(t_ai_model)在 catalog 服务手里。
 * 让 chat 直连 catalog 的库,是微服务里最典型的反模式(数据所有权被打破)。
 * 正确做法是走 HTTP 拿一份,在本地缓存。
 *
 * <p>⚠️ <b>为什么不每次请求都同步问一次</b>:那会让 catalog 变成聊天链路的
 * 前置条件 —— catalog 抖一下,聊天就全挂。而且每个请求多一跳。
 * 所以这里缓存 30 秒:改完数据库最多等一个 TTL 生效。
 *
 * <p>⚠️ <b>取不到就退化成空清单</b>:模型清单只是「别名解析」的一个辅助,
 * 没有它照样能聊天(走默认 provider)。不该因为它拖垮整条链路。
 */
@Component
@ConditionalOnProperty(prefix = "app.chat-model", name = "catalog-remote-enabled", havingValue = "true")
@Slf4j
public class RemoteModelCatalog implements ModelCatalog {

    /** 目标服务名 */
    private static final String SERVICE_ID = "smartqa-catalog";

    /** 缓存有效期(毫秒) */
    private static final long CACHE_TTL_MILLIS = 30_000L;

    private final RemoteServiceResolver resolver;
    private final RestClient restClient;
    private final String fallbackUrl;

    /** 链路传播 —— 把 traceparent/b3 写进出站请求头 */
    private final TracePropagator tracePropagator;

    /** 缓存的清单 */
    private final AtomicReference<List<CatalogModel>> cached = new AtomicReference<>(List.of());

    /** 缓存时间戳 */
    private final AtomicLong cachedAt = new AtomicLong(0L);

    /**
     * ⚠️ <b>{@code RestClient.Builder} 要用容器里那个</b>,不要自己 {@code RestClient.builder()}:
     * Spring Boot 自动配置的那个 builder <b>带着 observation 埋点</b>(Micrometer),
     * 客户端调用才会产生 span。
     */
    public RemoteModelCatalog(RemoteServiceResolver resolver,
                              RestClient.Builder builder,
                              @Value("${app.remote.catalog.url:}") String fallbackUrl,
                              TracePropagator tracePropagator) {
        this.resolver = resolver;
        this.fallbackUrl = fallbackUrl;
        this.tracePropagator = tracePropagator;
        this.restClient = builder.build();
    }

    @Override
    public List<CatalogModel> listEnabled() {
        long now = System.currentTimeMillis();
        if (cachedAt.get() != 0L && now - cachedAt.get() < CACHE_TTL_MILLIS) {
            return cached.get();
        }
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            CatalogModelsResponse response = restClient.get()
                    .uri(base + "/internal/catalog/models")
                    .header("X-Request-Id", traceId())
                    .retrieve()
                    .body(CatalogModelsResponse.class);
            List<CatalogModel> fresh = (response == null || response.models() == null)
                    ? List.of() : response.models();
            cached.set(fresh);
            cachedAt.set(now);
            log.info("[model-catalog] 已刷新远端模型清单:{} 个", fresh.size());
            return fresh;
        } catch (RuntimeException e) {
            // ⚠️ 取不到就沿用旧缓存 —— 模型清单只是别名解析的辅助,不该拖垮聊天
            log.warn("[model-catalog] 读远端清单失败,沿用上一次缓存({} 个): {}",
                    cached.get().size(), e.getMessage());
            return cached.get();
        }
    }

    private static String traceId() {
        String id = MDC.get("traceId");
        return (id == null || id.isBlank()) ? null : id;
    }
}

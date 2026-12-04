package com.smartqa.common.client.http;

import com.smartqa.common.api.ProjectionRequest;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.api.RetrievalResponse;
import com.smartqa.common.client.RetrievalClient;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.smartqa.common.client.http.TracePropagator;
import org.springframework.web.client.RestClient;

/**
 * 检索能力的 HTTP 实现 —— chat 服务通过它调 retrieval 服务。
 *
 * <p>⚠️ <b>用 {@code RestClient.builder()} 而不是注入容器里的 builder</b>:
 * 容器里可能存在两个 {@code RestClient.Builder}(Spring Boot 一个、Spring Cloud 的
 * {@code @LoadBalanced} 一个),按类型注入会「不唯一」而启动失败;
 * 而 {@code @LoadBalanced} 那个会把 {@code http://服务名} 当成要走负载均衡的 URI,
 * 我们这里传的是绝对地址(已解析好的 IP:端口),走它反而出错。
 *
 * <p>⚠️ <b>traceId 手工透传</b>:从 MDC 里取 {@code X-Request-Id} 塞进请求头,
 * 被调方的 {@code RequestTraceIdFilter} 会沿用同一个 ID —— 于是「一次用户请求」
 * 在 8 个服务里的日志能串成一条线。
 */
@Component
public class HttpRetrievalClient implements RetrievalClient {

    /** 请求头名 —— 与 RequestTraceIdFilter.TRACE_ID_HEADER 一致 */
    private static final String TRACE_HEADER = "X-Request-Id";

    /** MDC 里的 key */
    private static final String TRACE_MDC_KEY = "traceId";

    /** 目标服务名(等于 retrieval 服务的 spring.application.name) */
    private static final String SERVICE_ID = "smartqa-retrieval";

    private final RemoteServiceResolver resolver;
    private final RestClient restClient;

    /** 注册中心里找不到时的兜底地址 */
    private final String fallbackUrl;

    /** 链路传播 —— 把 traceparent/b3 写进出站请求头 */
    private final TracePropagator tracePropagator;

    /**
     * ⚠️ <b>{@code RestClient.Builder} 要用容器里那个</b>,不要自己 {@code RestClient.builder()}:
     * Spring Boot 自动配置的那个 builder <b>带着 observation 埋点</b>(Micrometer),
     * 客户端调用才会产生 span —— Zipkin 里才看得到「chat → retrieval」这一跳。
     * 自己 new 出来的 builder 是「裸」的:调用照样成功,但链路是断的。
     */
    public HttpRetrievalClient(RemoteServiceResolver resolver,
                               RestClient.Builder builder,
                               @Value("${app.remote.retrieval.url:}") String fallbackUrl,
                               TracePropagator tracePropagator) {
        this.resolver = resolver;
        this.fallbackUrl = fallbackUrl;
        this.tracePropagator = tracePropagator;
        this.restClient = builder.build();
    }

    @Override
    public RetrievalResponse search(RetrievalQuery query) {
        String base = resolver.resolve(SERVICE_ID, fallbackUrl);
        return restClient.post()
                .uri(base + "/internal/retrieval/search")
                .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                .body(query)
                .retrieve()
                .body(RetrievalResponse.class);
    }

    @Override
    public void upsertProjection(ProjectionRequest request) {
        String base = resolver.resolve(SERVICE_ID, fallbackUrl);
        restClient.post()
                .uri(base + "/internal/retrieval/projection")
                .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                .body(request)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public void deleteProjection(Long mdStorageId) {
        String base = resolver.resolve(SERVICE_ID, fallbackUrl);
        restClient.delete()
                .uri(base + "/internal/retrieval/projection/{mdStorageId}", mdStorageId)
                .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                .retrieve()
                .toBodilessEntity();
    }

    /** 当前请求的 traceId —— 没有就返回 null(调用方不设这个头) */
    private static String traceId() {
        String id = MDC.get(TRACE_MDC_KEY);
        return (id == null || id.isBlank()) ? null : id;
    }
}

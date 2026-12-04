package com.smartqa.common.client.http;

import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.api.MemoryTurnRequest;
import com.smartqa.common.client.MemoryClient;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.smartqa.common.client.http.TracePropagator;
import org.springframework.web.client.RestClient;

/**
 * 记忆能力的 HTTP 实现 —— chat 服务通过它调 memory 服务。
 *
 * <p>⚠️ <b>失败要吞掉</b>:记忆挂了最多丢一轮上下文,不该让用户的这一轮对话直接 500。
 * 归档失败在单体时代就是「只记一条 WARN」(见 {@code ChatTurnRecorder}),
 * 拆成跨服务调用后这个原则不变 —— 只是要把「吞异常」从调用方挪到客户端这一层。
 */
@Component
@Slf4j
public class HttpMemoryClient implements MemoryClient {

    private static final String TRACE_HEADER = "X-Request-Id";
    private static final String TRACE_MDC_KEY = "traceId";
    private static final String SERVICE_ID = "smartqa-memory";

    private final RemoteServiceResolver resolver;
    private final RestClient restClient;
    private final String fallbackUrl;

    /** 链路传播 —— 把 traceparent/b3 写进出站请求头 */
    private final TracePropagator tracePropagator;

    /**
     * ⚠️ <b>{@code RestClient.Builder} 要用容器里那个</b>,不要自己 {@code RestClient.builder()}:
     * Spring Boot 自动配置的那个 builder <b>带着 observation 埋点</b>(Micrometer),
     * 客户端调用才会产生 span —— Zipkin 里才看得到「chat → memory」这一跳。
     */
    public HttpMemoryClient(RemoteServiceResolver resolver,
                            RestClient.Builder builder,
                            @Value("${app.remote.memory.url:}") String fallbackUrl,
                            TracePropagator tracePropagator) {
        this.resolver = resolver;
        this.fallbackUrl = fallbackUrl;
        this.tracePropagator = tracePropagator;
        this.restClient = builder.build();
    }

    @Override
    public void record(MemoryTurnRequest request) {
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            restClient.post()
                    .uri(base + "/internal/memory/turn")
                    .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            // ⚠️ 记忆不可用不该让对话失败 —— 记一条 WARN 就往下走
            log.warn("[memory-client] 记这一轮失败(对话不受影响): {}", e.getMessage());
        }
    }

    @Override
    public List<MemoryMessageDTO> history(String chatId) {
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            MemoryMessageDTO[] list = restClient.get()
                    .uri(base + "/internal/memory/{chatId}/history", chatId)
                    .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                    .retrieve()
                    .body(MemoryMessageDTO[].class);
            return (list == null) ? List.of() : Arrays.asList(list);
        } catch (RuntimeException e) {
            // ⚠️ 读不到历史就当没有历史 —— 模型少看几轮上下文,比整轮对话失败强
            log.warn("[memory-client] 读历史失败(按「没有历史」处理): {}", e.getMessage());
            return List.of();
        }
    }

    private static String traceId() {
        String id = MDC.get(TRACE_MDC_KEY);
        return (id == null || id.isBlank()) ? null : id;
    }
}

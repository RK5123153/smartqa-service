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
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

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
    public void record(MemoryTurnRequest request, String authorization) {
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            // ⚠️ 头与 body 字段**归一成一个值**:memory 侧两个载体都看(见 T20 的 requireUsableIdentity),
            //    调用方要是参数和字段各传各的,对面就会看到两个不同的 token,验哪个都说不清。
            //    显式参数优先;没传才用字段;两个都没有就是「无身份」。
            String token = firstNonBlank(authorization, request.authorization());
            MemoryTurnRequest body = (token == null || token.equals(request.authorization()))
                    ? request
                    : request.withAuthorization(token);
            restClient.post()
                    .uri(base + "/internal/memory/turn")
                    .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                    .headers(headers -> setAuthorization(headers, token, null))
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            // ⚠️ 记忆不可用不该让对话失败 —— 记一条 WARN 就往下走
            logFailure("记这一轮失败(对话不受影响)", e);
        }
    }

    @Override
    public List<MemoryMessageDTO> history(String chatId) {
        return history(chatId, null);
    }

    @Override
    public List<MemoryMessageDTO> history(String chatId, String authorization) {
        try {
            String base = resolver.resolve(SERVICE_ID, fallbackUrl);
            MemoryMessageDTO[] list = restClient.get()
                    .uri(base + "/internal/memory/{chatId}/history", chatId)
                    .header(TRACE_HEADER, traceId())
                .headers(tracePropagator::inject)
                    .headers(headers -> setAuthorization(headers, authorization, null))
                    .retrieve()
                    .body(MemoryMessageDTO[].class);
            return (list == null) ? List.of() : Arrays.asList(list);
        } catch (RuntimeException e) {
            // ⚠️ 读不到历史就当没有历史 —— 模型少看几轮上下文,比整轮对话失败强
            logFailure("读历史失败(按「没有历史」处理)", e);
            return List.of();
        }
    }

    /**
     * 失败日志 —— <b>把 HTTP 状态码打出来,401 单独给一句能照着查的话</b>。
     *
     * <p>⚠️ 为什么不能只打 {@code e.getMessage()}:这个客户端**故意吞异常**(记忆挂了不该让对话 500),
     * 于是「memory 返回 401」也会被吞成一句普通 WARN —— 而 401 在这里几乎只有一个根因:
     * <b>各服务的 {@code SMARTQA_AUTH_JWT_SECRET} 配不一致 / token 失效</b>,
     * 表现是「归档静默不写、历史读不到」,不看状态码就会当成记忆服务抖动,根因被埋掉。
     * (memory 侧的口径:带了 Authorization 但解析不出 principal → 401/20091,见 T20。)
     */
    private static void logFailure(String what, RuntimeException e) {
        if (e instanceof RestClientResponseException response) {
            int status = response.getStatusCode().value();
            if (status == 401) {
                log.warn("[memory-client] {}:memory 返回 401 —— 鉴权没通过(归档/历史会静默丢失)。"
                        + "先查各服务的 SMARTQA_AUTH_JWT_SECRET 是否一致、token 是否还有效", what);
                return;
            }
            log.warn("[memory-client] {}:memory 返回 {} {}", what, status, e.getMessage());
            return;
        }
        log.warn("[memory-client] {}: {}", what, e.getMessage());
    }

    /**
     * 把用户的原始 {@code Authorization} 头转发给 memory —— <b>T22 配套</b>。
     *
     * <p>memory 侧的 {@code JwtAuthFilter} 对任何路径都解析 token,而 {@code /internal/**} 在免登录名单里:
     * <b>有 token 就填 AuthContext、没 token 不拦</b> —— 所以这一跳转过去,归档行就能记上归属;
     * 没有就按「无主」处理(不会 401)。
     *
     * <p>⚠️ <b>显式参数优先</b>:调用方传了就用调用方的;没传才退回 {@code request.authorization()}
     * (那个字段是同值的镜像,主要为序列化与日志脱敏而存在)。
     *
     * <p>⚠️ <b>绝不打日志</b>:这是 bearer token。
     */
    private static void setAuthorization(HttpHeaders headers, String explicit, String fromRequest) {
        String value = firstNonBlank(explicit, fromRequest);
        if (value != null) {
            headers.set(HttpHeaders.AUTHORIZATION, value);
        }
    }

    /** 取第一个非空白值;都没有就返回 null(表示「无身份」) */
    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return (second != null && !second.isBlank()) ? second : null;
    }

    private static String traceId() {
        String id = MDC.get(TRACE_MDC_KEY);
        return (id == null || id.isBlank()) ? null : id;
    }
}

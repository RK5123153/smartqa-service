package com.smartqa.common.client.http;

import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * 把当前链路信息<b>注入到出站请求头</b>。
 *
 * <p>⚠️ <b>为什么不能只靠 observation 埋点</b>:RestClient 的 observation 埋点确实会产生
 * client span,但「把 traceparent/b3 塞进出站请求头」这一步依赖
 * {@code PropagatingSenderTracingObservationHandler} —— 它在 Micrometer 1.7 + Boot 4
 * 这套新 API 下不一定装得上(Boot 4 把 Zipkin 的自动配置整个移走了)。
 * <b>症状是「每个服务各自有 span,但不在同一个 trace 里」</b>。
 *
 * <p>所以这里显式做:拿到当前 span 的上下文 → 用 {@link Propagator} 注入请求头。
 * 显式的东西永远比「指望框架替你装好」可靠。
 *
 * <p>⚠️ <b>两个 ID 别混</b>:
 * <ul>
 *   <li>{@code X-Request-Id}:MDC 里的那个,给人看的(grep 日志用),人可读、跨系统通用;</li>
 *   <li>{@code traceparent}/{@code b3}:链路追踪用的,机器用的,Zipkin 认这个。</li>
 * </ul>
 * 两个都带 —— 一个给人排障,一个给机器串链路。
 */
@Component
@Slf4j
public class TracePropagator {

    /** 链路追踪器 */
    private final Tracer tracer;

    /** 传播器(负责把上下文写成请求头) */
    private final Propagator propagator;

    public TracePropagator(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /**
     * 把当前链路写进出站请求头。
     *
     * @param headers 请求头
     */
    public void inject(HttpHeaders headers) {
        if (tracer.currentSpan() == null) {
            return;
        }
        try {
            propagator.inject(tracer.currentSpan().context(), headers, HttpHeaders::set);
        } catch (RuntimeException e) {
            // ⚠️ 传播失败不能影响业务调用 —— 顶多这次没有链路信息而已
            log.warn("[trace] 注入传播头失败: {}", e.getMessage());
        }
    }
}

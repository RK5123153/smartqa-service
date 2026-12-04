package com.smartqa.common.config;

import brave.Tracing;
import brave.handler.SpanHandler;
import brave.propagation.Propagation;
import com.smartqa.common.support.JdkZipkinSender;
import io.micrometer.tracing.brave.bridge.BraveCurrentTraceContext;
import io.micrometer.tracing.brave.bridge.BravePropagator;
import io.micrometer.tracing.propagation.Propagator;
import io.micrometer.tracing.brave.bridge.BraveTracer;
import brave.propagation.B3Propagation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import zipkin2.reporter.brave.AsyncZipkinSpanHandler;

/**
 * Zipkin 链路追踪 —— <b>自己装配的</b>。
 *
 * <p>⚠️ <b>为什么不能只加依赖</b>:<b>Spring Boot 4 把 Zipkin 的自动配置整个移走了</b>。
 * 具体是三处变化,少改任何一处都会「启动一切正常、但 Zipkin 里一个服务都没有」:
 * <ol>
 *   <li>{@code ZipkinAutoConfiguration} 这个类没有了(不在 actuator-autoconfigure 里);</li>
 *   <li>tracing 的自动配置挪到了独立 artifact {@code spring-boot-micrometer-tracing}
 *       —— 只引 {@code micrometer-tracing-bridge-brave} 是不够的,
 *       那只是一堆类,没人给它们装配;</li>
 *   <li>连 Brave 的 tracer 都要自己建(没有 {@code BraveAutoConfiguration})。</li>
 * </ol>
 *
 * <p>⚠️ <b>链路要连起来,还需要客户端那侧也用「容器里的」RestClient.Builder</b>
 * (它带着 observation 埋点)—— 见 {@code HttpRetrievalClient}。
 */
@Configuration
@ConditionalOnProperty(prefix = "management.zipkin.tracing", name = "endpoint")
public class ZipkinTracingConfig {

    /**
     * Brave 的 span 处理器 —— span 结束就往 Zipkin 发。
     *
     * @param endpoint Zipkin 收集地址(形如 http://192.168.100.101:9411/api/v2/spans)
     */
    @Bean
    public SpanHandler zipkinSpanHandler(
            @Value("${management.zipkin.tracing.endpoint}") String endpoint) {
        return AsyncZipkinSpanHandler.newBuilder(new JdkZipkinSender(endpoint)).build();
    }

    /**
     * Brave tracing —— 本地服务名 + W3C 传播 + Zipkin 导出。
     *
     * <p>⚠️ <b>用 W3C 传播</b>(traceparent 头):跨服务传递 traceId 靠它。
     */
    @Bean
    public Tracing braveTracing(SpanHandler zipkinSpanHandler,
                               Propagation.Factory propagationFactory,
                               @Value("${spring.application.name:unknown}") String serviceName) {
        return Tracing.newBuilder()
                .localServiceName(serviceName)
                .propagationFactory(propagationFactory)
                .addSpanHandler(zipkinSpanHandler)
                .build();
    }

    /**
     * 跨服务传播用的工厂 —— <b>必须声明成 bean</b>。
     *
     * <p>⚠️ <b>漏了它,链路就断在半路</b>:Boot 的
     * {@code MicrometerTracingAutoConfiguration} 要靠它建 {@code Propagator},
     * 拿不到就不会注册「把 traceparent 塞进出站请求头」的那个 observation handler ——
     * <b>症状是每个服务各自有 span,但它们不在同一个 trace 里</b>
     * (Zipkin 里看到一堆孤立的小树,拼不出完整链路)。
     */
    @Bean
    public Propagation.Factory propagationFactory() {
        // ⚠️ 用 Brave 原生的 B3 而不是 Micrometer 的 W3C 桥接:
        //    Brave 6 里已经没有 W3CPropagation 了(只剩 B3),
        //    Micrometer 那个 W3C 是「桥接层」,和 Brave 的 scope 机制对不齐 ——
        //    症状是「每个服务各自有 span,但不在同一个 trace 里」。
        //    B3 是 Zipkin 的原生格式,兼容性最稳。
        return B3Propagation.FACTORY;
    }

    /**
     * 传播器 —— <b>把当前链路写进出站请求头</b>。
     *
     * <p>⚠️ <b>这个 bean 缺失的代价很大</b>:没有它,跨服务的请求头里就<b>没有 traceparent/b3</b>,
     * 被调方会另开一个 trace —— 于是 Zipkin 里看到的是「一堆各自为政的小树」,
     * 拼不出「一次用户请求跨了哪几个服务、各花了多久」。
     *
     * <p>⚠️ <b>Boot 4 不再自动建它</b>(tracing 的自动配置挪了位置,而且没覆盖这个)。
     */
    @Bean
    public Propagator propagator(Tracing brave) {
        return new BravePropagator(brave);
    }

    /**
     * Micrometer 的 Tracer —— Boot 的 {@code MicrometerTracingAutoConfiguration} 拿它来把
     * observation(比如一次 HTTP 调用)转成 span。
     */
    @Bean
    public io.micrometer.tracing.Tracer micrometerTracer(Tracing brave) {
        // ⚠️ 用两参构造器:新版本的 Brave 不再暴露 baggageManager(),
        //    行李(traceId 之外的业务字段)由 Micrometer 的 BaggageManager 单独管,
        //    这里不接 —— 本项目没有要跨服务传的行李。
        return new BraveTracer(
                brave.tracer(),
                new BraveCurrentTraceContext(brave.currentTraceContext()));
    }
}

package com.smartqa.common.support;

import zipkin2.reporter.Call;
import zipkin2.reporter.Callback;
import zipkin2.reporter.Encoding;
import zipkin2.reporter.Sender;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * 用 JDK 自带的 HttpClient 把 span 发给 Zipkin。
 *
 * <p>⚠️ <b>为什么自己写</b>:<b>Spring Boot 4 把 Zipkin 的自动配置移走了</b> ——
 * {@code spring-boot-actuator-autoconfigure} 里已经没有 {@code ZipkinAutoConfiguration},
 * 相应的配置项({@code management.zipkin.tracing.*})也不在元数据里了。
 * 所以要么自己接(就是这个类),要么退回 Boot 3。
 *
 * <p>⚠️ <b>为什么不用 okhttp 版的 Sender</b>:那要多引一个
 * {@code zipkin-sender-okhttp3} 依赖;JDK 11+ 自带 HttpClient,够用了。
 */
public class JdkZipkinSender extends Sender {

    /** Zipkin 收集地址 */
    private final URI endpoint;

    /** HTTP 客户端 */
    private final HttpClient client;

    public JdkZipkinSender(String endpoint) {
        this.endpoint = URI.create(endpoint);
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    /**
     * 用 JSON 编码 —— Zipkin 3.x 支持,不用额外的 protobuf 依赖。
     */
    @Override
    public Encoding encoding() {
        return Encoding.JSON;
    }

    /**
     * 单条消息的最大字节数 —— 超过就分批发。
     *
     * <p>⚠️ Zipkin 服务端默认限制 1MB(它的 {@code zipkin.http.message.max-size})。
     * 报大了它会直接拒收整批,那比丢几条 span 严重得多。
     */
    @Override
    public int messageMaxBytes() {
        return 1024 * 1024;
    }

    @Override
    public int messageSizeInBytes(List<byte[]> spans) {
        int size = 0;
        for (byte[] span : spans) {
            size += span.length;
        }
        return size;
    }

    @Override
    public Call<Void> sendSpans(List<byte[]> spans) {
        return new Call<>() {
            @Override
            public Void execute() throws IOException {
                if (spans.isEmpty()) {
                    return null;
                }
                byte[] body = zipkin2.reporter.BytesMessageEncoder.JSON.encode(spans);
                HttpRequest request = HttpRequest.newBuilder(endpoint)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(5))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();
                HttpResponse<Void> response;
                try {
                    response = client.send(request, HttpResponse.BodyHandlers.discarding());
                } catch (InterruptedException e) {
                    // ⚠️ 发送被中断:恢复中断标志,让上层知道「不是超时而是被人叫停」
                    Thread.currentThread().interrupt();
                    throw new IOException("发 span 到 Zipkin 时被中断", e);
                }
                if (response.statusCode() / 100 != 2) {
                    throw new IOException("Zipkin 返回了 " + response.statusCode());
                }
                return null;
            }

            @Override
            public void enqueue(Callback<Void> callback) {
                // ⚠️ 这里同步发:span 量不大(每个请求几个),异步队列反而多一层复杂度。
                //    真要压到高并发,再换 AsyncZipkinSpanHandler 的异步发送。
                try {
                    execute();
                    callback.onSuccess(null);
                } catch (Throwable t) {
                    callback.onError(t);
                }
            }

            @Override
            public void cancel() {
                // 同步发,没有可取消的活
            }

            @Override
            public boolean isCanceled() {
                return false;
            }

            @Override
            public Call<Void> clone() {
                // ⚠️ Cloneable:Reporter 会 clone 一份去重试用
                return this;
            }
        };
    }

    @Override
    public void close() {
        // HttpClient 没有需要显式关的资源
    }
}

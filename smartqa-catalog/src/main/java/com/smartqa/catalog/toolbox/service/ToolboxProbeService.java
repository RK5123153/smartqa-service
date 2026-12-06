package com.smartqa.catalog.toolbox.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 连通性探测服务 —— 所有「点一下试试能不能连」的接口都走它。
 *
 * <p><b>⚠️ 超时是硬要求</b>：探测的是<b>别人</b>的地址（用户填的 MCP Server、向量库、对象存储…），
 * 对方挂了 / 地址写错 / 网络不通是常态。没有超时的探测会把网关线程一个个挂死，
 * 最后整个服务假死。所以这里有<b>两层</b>超时：
 * <ol>
 *   <li>{@link HttpRequest#timeout} / {@link HttpClient#connectTimeout} —— 让底层 IO 自己放弃；</li>
 *   <li>{@link CompletableFuture#get(long, TimeUnit)} —— 兜死 DNS 解析这类不受 request timeout 管的情况。</li>
 * </ol>
 *
 * <p>超时时长：默认 4 秒，允许配置，<b>夹在 [1 秒, 30 秒] 之间</b>。
 */
@Service
public class ToolboxProbeService {

    /**
     * 默认探测超时（毫秒）
     */
    public static final int DEFAULT_TIMEOUT_MILLIS = 4000;
    /**
     * 超时下限（毫秒）—— 再短也来不及建连
     */
    public static final int MIN_TIMEOUT_MILLIS = 1000;
    /**
     * 超时上限（毫秒）—— 再长就把网关线程占住了
     */
    public static final int MAX_TIMEOUT_MILLIS = 30000;
    private static final Logger log = LoggerFactory.getLogger(ToolboxProbeService.class);
    /**
     * 探测用的线程池 —— <b>专用</b>的，不占用 common pool。
     *
     * <p>探测是阻塞 IO，如果扔进 {@code ForkJoinPool.commonPool()}，几个慢探测就能把
     * 整个 JVM 的公共池占满，别的异步任务全被拖死。
     */
    private final ExecutorService probeExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "toolbox-probe");
        t.setDaemon(true);
        return t;
    });

    /**
     * 把超时夹到安全区间。
     *
     * @param timeoutMillis 请求的超时
     * @return [1 秒, 30 秒] 之间的值；传 0 / 负数用默认值
     */
    public static int clampTimeout(int timeoutMillis) {
        if (timeoutMillis <= 0) {
            return DEFAULT_TIMEOUT_MILLIS;
        }
        return Math.clamp(timeoutMillis, MIN_TIMEOUT_MILLIS, MAX_TIMEOUT_MILLIS);
    }

    /**
     * 把异常翻译成人能看懂的一句话
     */
    private static String describe(Throwable t) {
        String msg = t.getMessage();
        if (msg == null || msg.isBlank()) {
            return t.getClass().getSimpleName();
        }
        // IllegalStateException 包了一层，把内层的原因露出来
        if (t instanceof IllegalStateException && t.getCause() != null) {
            return describe(t.getCause());
        }
        int line = msg.indexOf('\n');
        return line > 0 ? msg.substring(0, line) : msg;
    }

    /**
     * 响应体截断到 64KB —— 不然一个 200MB 的响应能把网关内存吃穿
     */
    private static String truncate(String body) {
        if (body == null) {
            return null;
        }
        int limit = 64 * 1024;
        return body.length() <= limit ? body : body.substring(0, limit);
    }

    /**
     * 探一下某个地址。
     *
     * @param request 探测请求
     * @return 探测结果（<b>永远不抛异常</b> —— 连不上是一个结论，不是错误）
     */
    public ProbeOutcome probe(ProbeRequest request) {
        long started = System.currentTimeMillis();
        int timeout = clampTimeout(request.timeoutMillis());
        if (request.url() == null || request.url().isBlank()) {
            return new ProbeOutcome(false, null, null, "地址为空", 0L);
        }
        URI uri;
        try {
            uri = URI.create(request.url());
        } catch (IllegalArgumentException e) {
            return new ProbeOutcome(false, null, null, "地址不合法:" + request.url(), 0L);
        }
        if (uri.getScheme() == null || !("http".equalsIgnoreCase(uri.getScheme())
                || "https".equalsIgnoreCase(uri.getScheme()))) {
            return new ProbeOutcome(false, null, null, "只支持 http/https 地址", 0L);
        }

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeout))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeout));
        if (request.headers() != null) {
            request.headers().forEach((k, v) -> {
                if (k != null && v != null) {
                    builder.header(k, v);
                }
            });
        }
        String method = request.method() == null || request.method().isBlank()
                ? "GET" : request.method().toUpperCase();
        HttpRequest.BodyPublisher publisher = request.body() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(request.body());
        builder.method(method, publisher);
        if (request.body() != null && request.contentType() != null) {
            builder.header("Content-Type", request.contentType());
        }

        HttpRequest httpRequest = builder.build();
        CompletableFuture<HttpResponse<String>> future = CompletableFuture.supplyAsync(
                () -> {
                    try {
                        return client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
                    } catch (Exception e) {
                        throw new IllegalStateException(e.getMessage(), e);
                    }
                }, probeExecutor);

        try {
            // ⚠️ 兜死超时：+500ms 是给底层 IO 一点自我了断的余量
            HttpResponse<String> response = future.get(timeout + 500L, TimeUnit.MILLISECONDS);
            long elapsed = System.currentTimeMillis() - started;
            int status = response.statusCode();
            String body = truncate(response.body());
            boolean ok = status >= 200 && status < 400;
            return new ProbeOutcome(ok, status, body, ok ? null : "对方返回 HTTP " + status, elapsed);
        } catch (TimeoutException e) {
            future.cancel(true);
            long elapsed = System.currentTimeMillis() - started;
            log.warn("[toolbox-probe] 探测超时({} ms): {}", timeout, request.url());
            return new ProbeOutcome(false, null, null, "连接超时(" + timeout + " ms)", elapsed);
        } catch (ExecutionException e) {
            long elapsed = System.currentTimeMillis() - started;
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return new ProbeOutcome(false, null, null, describe(cause), elapsed);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return new ProbeOutcome(false, null, null, "探测被中断", System.currentTimeMillis() - started);
        }
    }

    /**
     * 下载一个文件（技能包之类）—— 带超时和体积上限。
     *
     * @param url           地址
     * @param timeoutMillis 超时（毫秒）
     * @param maxBytes      体积上限（字节）
     * @return 下载结果
     */
    public DownloadOutcome download(String url, int timeoutMillis, int maxBytes) {
        long started = System.currentTimeMillis();
        int timeout = clampTimeout(timeoutMillis);
        if (url == null || url.isBlank()) {
            return new DownloadOutcome(false, null, null, "地址为空", 0L, false);
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return new DownloadOutcome(false, null, null, "地址不合法:" + url, 0L, false);
        }
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeout))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeout))
                .GET()
                .build();
        CompletableFuture<HttpResponse<byte[]>> future = CompletableFuture.supplyAsync(() -> {
            try {
                return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        }, probeExecutor);
        try {
            HttpResponse<byte[]> response = future.get(timeout + 500L, TimeUnit.MILLISECONDS);
            long elapsed = System.currentTimeMillis() - started;
            int status = response.statusCode();
            byte[] body = response.body();
            boolean truncated = body != null && body.length > maxBytes;
            if (truncated) {
                byte[] limited = new byte[maxBytes];
                System.arraycopy(body, 0, limited, 0, maxBytes);
                body = limited;
            }
            boolean ok = status >= 200 && status < 300;
            return new DownloadOutcome(ok, body, status,
                    ok ? null : "对方返回 HTTP " + status, elapsed, truncated);
        } catch (TimeoutException e) {
            future.cancel(true);
            return new DownloadOutcome(false, null, null,
                    "下载超时(" + timeout + " ms)", System.currentTimeMillis() - started, false);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return new DownloadOutcome(false, null, null, describe(cause),
                    System.currentTimeMillis() - started, false);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return new DownloadOutcome(false, null, null, "下载被中断",
                    System.currentTimeMillis() - started, false);
        }
    }

    /**
     * 探测结果。
     *
     * @param ok         通不通
     * @param statusCode HTTP 状态码（非 HTTP 场景是 null）
     * @param body       响应体（截断到 64KB）
     * @param error      失败原因
     * @param elapsedMs  耗时（毫秒）
     */
    public record ProbeOutcome(boolean ok, Integer statusCode, String body, String error, long elapsedMs) {
    }

    /**
     * 一次探测请求。
     *
     * @param url           目标地址
     * @param method        HTTP 方法
     * @param headers       请求头
     * @param body          请求体（null = 没有）
     * @param contentType   请求体类型
     * @param timeoutMillis 超时（毫秒，超范围会被夹）
     */
    public record ProbeRequest(String url, String method, Map<String, String> headers,
                               String body, String contentType, int timeoutMillis) {
    }

    /**
     * 下载结果。
     *
     * @param ok         下没下下来
     * @param content    内容（截断到上限）
     * @param statusCode HTTP 状态码
     * @param error      失败原因
     * @param elapsedMs  耗时（毫秒）
     * @param truncated  有没有被体积上限截断
     */
    public record DownloadOutcome(boolean ok, byte[] content, Integer statusCode, String error,
                                  long elapsedMs, boolean truncated) {
    }
}

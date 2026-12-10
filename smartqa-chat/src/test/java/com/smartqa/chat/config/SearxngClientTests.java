package com.smartqa.chat.config;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link SearxngClient} 的单元测试 —— 钉住「SearXNG 的 JSON 怎么被解析」。
 *
 * <p>⚠️ <b>为什么用真的 HTTP 服务</b>:这个客户端的难处全在协议细节上
 * (返回的是不是 JSON、字段名对不对、摘要里的 HTML 要不要洗掉)。
 * mock 掉 HTTP 客户端的话这些就都测不到了 —— 起的服务只有几行,换来的是真解析。
 */
class SearxngClientTests {

    @Test
    @DisplayName("解析 SearXNG 的 JSON:标题 / 链接 / 摘要 + 无响应引擎")
    void parsesResults() throws Exception {
        String json = """
                {
                  "query": "小哈星球",
                  "number_of_results": 2,
                  "results": [
                    {"url": "https://example.com/a", "title": "小哈星球 <b>专栏</b>",
                     "content": "Redisson &amp; 分布式锁", "engine": "bing"},
                    {"url": "https://example.com/b", "title": "第二页", "content": "摘要", "engine": "sogou"}
                  ],
                  "unresponsive_engines": ["yandex", "naver"]
                }
                """;
        SearxngClient client = clientReturning(json);

        SearxngClient.SearchResult result = client.search("小哈星球");

        assertEquals(2, result.hits().size(), "两条都该解析出来");
        SearxngClient.Hit first = result.hits().get(0);
        assertEquals("https://example.com/a", first.url());
        assertEquals("小哈星球 专栏", first.title(), "标题里的 HTML 标签要去掉");
        assertEquals("Redisson & 分布式锁", first.content(), "HTML 实体要还原");
        assertEquals("bing", first.engine());
        assertEquals(2, result.unresponsiveEngines().size(), "无响应引擎要带出来(排障用)");
    }

    @Test
    @DisplayName("max-results 生效:超出的结果不返回")
    void respectsMaxResults() throws Exception {
        String json = """
                {"results": [
                  {"url": "https://a", "title": "A", "content": "a"},
                  {"url": "https://b", "title": "B", "content": "b"},
                  {"url": "https://c", "title": "C", "content": "c"}
                ]}
                """;
        SearxngProperties props = new SearxngProperties();
        props.setMaxResults(2);
        SearxngClient client = clientReturning(json, props);

        assertEquals(2, client.search("q").hits().size());
    }

    @Test
    @DisplayName("实例没开 JSON 格式(返回 HTML)→ 报「不是 JSON」,不能当成「没搜到」")
    void rejectsHtmlResponse() throws Exception {
        SearxngClient client = clientReturning("<html><body>请在 settings.yml 里开启 json</body></html>");

        SearxngClient.SearxngException ex =
                assertThrows(SearxngClient.SearxngException.class, () -> client.search("q"));
        assertTrue(ex.getMessage().contains("JSON"), ex.getMessage());
    }

    @Test
    @DisplayName("摘要超长会被截断(别把提示词撑爆)")
    void truncatesLongContent() throws Exception {
        String json = """
                {"results": [{"url": "https://a", "title": "A", "content": "%s"}]}
                """.formatted("x".repeat(1000));
        SearxngProperties props = new SearxngProperties();
        props.setMaxContentChars(50);
        SearxngClient client = clientReturning(json, props);

        String content = client.search("q").hits().get(0).content();
        assertTrue(content.length() <= 51, "截断后应该只剩 max-content-chars + 省略号:" + content.length());
    }

    @Test
    @DisplayName("连不上 → SearxngException(上层据此决定降级还是报错)")
    void failsWhenUnreachable() {
        SearxngProperties props = new SearxngProperties();
        // 端口 1 上基本没人监听
        props.setBaseUrl("http://127.0.0.1:1");
        SearxngClient client = new SearxngClient(props);

        assertThrows(SearxngClient.SearxngException.class, () -> client.search("q"));
    }

    @Test
    @DisplayName("去 HTML 标签 + 解实体 + 压空白")
    void stripsHtml() {
        assertEquals("小哈星球 专栏", SearxngClient.stripHtml("<b>小哈星球</b>&nbsp;<i>专栏</i>"));
        assertEquals("a b", SearxngClient.stripHtml("a\n\n   b"));
        assertEquals("", SearxngClient.stripHtml(null));
    }

    /** 起一个只会回固定内容的 HTTP 服务 */
    private static SearxngClient clientReturning(String body) {
        return clientReturning(body, new SearxngProperties());
    }

    private static SearxngClient clientReturning(String body, SearxngProperties props) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/search", exchange -> {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();
            props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
            return new SearxngClient(props);
        }
        catch (Exception e) {
            throw new IllegalStateException("起测试用的 HTTP 服务失败", e);
        }
    }
}

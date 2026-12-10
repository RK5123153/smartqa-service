package com.smartqa.chat.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartqa.common.support.JsonSupport;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * SearXNG 查询客户端 —— 协议细节集中在这里,上层(降级搜索)不用关心 JSON 字段名。
 *
 * <p>用的是 SearXNG 自带的 JSON 接口:{@code GET /search?q=...&format=json}。
 *
 * <p>⚠️ <b>两件事会让这个接口拿不到东西</b>:
 * <ul>
 *   <li>SearXNG 的 {@code settings.yml} 里没开 {@code search.formats: [json]} → 返回 HTML,解析出来是空的;</li>
 *   <li>官方默认启用的那批引擎在某些网络下全部不可达 → 返回 200 但 {@code results} 是空的,
 *       {@code unresponsive_engines} 里列着是谁不通。</li>
 * </ul>
 * 两种情况都要当成「搜不到」处理,不能当成「没搜过」。
 */
@Component
public class SearxngClient {

    private static final Logger log = LoggerFactory.getLogger(SearxngClient.class);

    private final SearxngProperties props;

    /** 复用的 HTTP 客户端(每次调用新建一个 = 每次新建一个连接池) */
    private final RestClient restClient;

    public SearxngClient(SearxngProperties props) {
        this.props = props;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(props.getTimeoutSeconds()));
        this.restClient = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    /**
     * 一条搜索结果。
     *
     * @param title   标题
     * @param url     链接
     * @param content 摘要(已去掉 HTML 标签)
     * @param engine  命中的是哪个引擎(排障用)
     */
    public record Hit(String title, String url, String content, String engine) {
    }

    /**
     * 一次查询的结果。
     *
     * @param hits                命中的结果(已按 maxResults 截断)
     * @param unresponsiveEngines 没响应的引擎名(排障用:全是它 = 网络问题,不是关键词问题)
     */
    public record SearchResult(List<Hit> hits, List<String> unresponsiveEngines) {
    }

    /**
     * 搜一下。
     *
     * @param query 查询词
     * @return 搜到的结果(可能为空 —— 空不等于失败,见 {@link SearxngException})
     * @throws SearxngException 连不上 / 返回不是 JSON / 实例没开 JSON 格式
     */
    public SearchResult search(String query) {
        String raw;
        try {
            raw = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/search")
                            .queryParam("q", query)
                            .queryParam("format", "json")
                            .queryParam("language", props.getLanguage())
                            .build())
                    .retrieve()
                    .body(String.class);
        }
        catch (RuntimeException e) {
            throw new SearxngException("调用 SearXNG 失败:" + e.getMessage(), e);
        }
        if (raw == null || raw.isBlank()) {
            throw new SearxngException("SearXNG 返回空响应");
        }

        JsonNode root = JsonSupport.readTree(raw);
        if (root == null || !root.isObject()) {
            // 没开 JSON 格式时它会返回一段 HTML —— 这时解析出来是空的,不是 JSON
            throw new SearxngException("SearXNG 返回的不是 JSON(实例的 settings.yml 里没开 search.formats 的 json)");
        }

        List<String> unresponsive = new ArrayList<>();
        for (JsonNode e : root.path("unresponsive_engines")) {
            unresponsive.add(e.asText(""));
        }

        List<Hit> hits = new ArrayList<>();
        for (JsonNode r : root.path("results")) {
            if (hits.size() >= props.getMaxResults()) {
                break;
            }
            String url = r.path("url").asText("");
            String title = stripHtml(r.path("title").asText(""));
            String content = truncate(stripHtml(r.path("content").asText("")), props.getMaxContentChars());
            if (url.isBlank() && title.isBlank()) {
                continue;
            }
            hits.add(new Hit(title, url, content, r.path("engine").asText("")));
        }

        log.info("[searxng] 查询='{}' 命中={} 无响应引擎={}", query, hits.size(), unresponsive);
        return new SearchResult(List.copyOf(hits), List.copyOf(unresponsive));
    }

    /**
     * 去 HTML 标签 + 解常见实体 —— SearXNG 的 title / content 是 HTML 片段,
     * 直接塞进提示词模型会看到一堆尖括号。
     */
    static String stripHtml(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String s = html.replaceAll("(?s)<[^>]*>", " ");
        for (Map.Entry<String, String> e : ENTITIES.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }
        // 多个空白压成一个,首尾去掉
        return s.replaceAll("\\s+", " ").trim();
    }

    /** 超长就截断(并在末尾标一下被截了) */
    private static String truncate(String text, int max) {
        if (max <= 0 || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "…";
    }

    /** 常见的 HTML 实体 —— 只解这几个,够用了 */
    private static final Map<String, String> ENTITIES = new LinkedHashMap<>();

    static {
        ENTITIES.put("&nbsp;", " ");
        ENTITIES.put("&amp;", "&");
        ENTITIES.put("&lt;", "<");
        ENTITIES.put("&gt;", ">");
        ENTITIES.put("&quot;", "\"");
        ENTITIES.put("&#39;", "'");
        ENTITIES.put("&apos;", "'");
    }

    /**
     * SearXNG 调用失败 —— 单独一个异常类型,便于上层翻译成一句用户看得懂的话。
     */
    public static class SearxngException extends RuntimeException {

        public SearxngException(String message) {
            super(message);
        }

        public SearxngException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

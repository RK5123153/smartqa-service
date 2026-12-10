package com.smartqa.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SearXNG 降级搜索的配置 —— 对应 {@code app.searxng.*}。
 *
 * <p>⚠️ <b>默认关闭</b>:开了之后,凡是「模型不支持服务端联网搜索」的请求都会多打一次 SearXNG,
 * 这条链路是给「厂商搜索不可用(欠费 / 限流 / 区域策略)」兜底的,不是常态通路。
 *
 * <p>与 {@link WeatherProperties} 同一套做法:配置集中在一个类里,换地址只改这里。
 */
@Component
@ConfigurationProperties(prefix = "app.searxng")
public class SearxngProperties {

    /**
     * 是否启用降级搜索。
     *
     * <p>关着的时候行为跟以前完全一样:模型不支持联网搜索 → 请求直接 400,
     * 不会偷偷去搜(搜不到却装作搜过了,比报错更难发现)。
     */
    private boolean enabled = false;

    /**
     * SearXNG 的根地址(虚拟机上是 {@code http://192.168.100.101:8888})。
     *
     * <p>⚠️ <b>必须能输出 JSON</b>:SearXNG 默认只给 HTML,要在它的 settings.yml 里
     * 把 {@code search.formats} 加上 {@code json}(本项目的编排里由 searxng-init 自动生成)。
     */
    private String baseUrl = "http://127.0.0.1:8888";

    /** 查询超时(秒)。SearXNG 是多个搜索引擎的聚合,慢的时候能到十几秒。 */
    private int timeoutSeconds = 15;

    /** 最多取几条结果进提示词。多了会挤占上下文,也贵。 */
    private int maxResults = 5;

    /** 语言参数(传给 SearXNG 的 {@code language})。 */
    private String language = "zh-CN";

    /** 单条摘要最多保留多少字符 —— 防止某条结果特别长把提示词撑爆。 */
    private int maxContentChars = 600;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public int getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }

    public int getMaxResults() { return maxResults; }
    public void setMaxResults(int maxResults) { this.maxResults = maxResults; }

    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }

    public int getMaxContentChars() { return maxContentChars; }
    public void setMaxContentChars(int maxContentChars) { this.maxContentChars = maxContentChars; }
}

package com.smartqa.chat.support;

import com.smartqa.chat.config.SearxngClient;
import com.smartqa.chat.config.SearxngProperties;
import com.smartqa.common.support.ChatSource;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link SearxngWebSearch} 的单元测试 —— 钉住「降级搜索的结果长什么样」。
 *
 * <p>⚠️ 两件事最要紧:
 * <ul>
 *   <li>搜到的结果要带编号和链接 —— 模型照着编号引用,前端照着链接给来源;</li>
 *   <li><b>一条都没搜到时,上下文里要明说「没搜到」</b> —— 什么都不拼的话,
 *       模型会拿自己的知识编一个答案,用户还以为那是联网查来的。</li>
 * </ul>
 */
class SearxngWebSearchTests {

    @Test
    @DisplayName("命中时:上下文带编号 + 链接 + 摘要,来源一一对应")
    void buildsContextAndSources() {
        SearxngClient client = mock(SearxngClient.class);
        when(client.search("小哈星球")).thenReturn(new SearxngClient.SearchResult(
                List.of(new SearxngClient.Hit("标题A", "https://a", "摘要A", "bing"),
                        new SearxngClient.Hit("标题B", "https://b", "摘要B", "sogou")),
                List.of()));

        SearxngWebSearch search = new SearxngWebSearch(new SearxngProperties(), client);
        SearxngWebSearch.Fallback fallback = search.search("小哈星球");

        String ctx = fallback.context();
        assertTrue(ctx.contains("[1] 标题A"), ctx);
        assertTrue(ctx.contains("https://a"), ctx);
        assertTrue(ctx.contains("摘要A"), ctx);
        assertTrue(ctx.contains("[2] 标题B"), ctx);
        assertTrue(ctx.contains("小哈星球"), "上下文里要带上查询词:" + ctx);

        assertEquals(2, fallback.sources().size());
        assertEquals(new ChatSource("标题A", "https://a"), fallback.sources().get(0));
    }

    @Test
    @DisplayName("一条都没搜到:上下文要明说「没搜到」,不能什么都不拼")
    void saysNothingFound() {
        SearxngClient client = mock(SearxngClient.class);
        when(client.search("冷门问题")).thenReturn(
                new SearxngClient.SearchResult(List.of(), List.of("yandex")));

        SearxngWebSearch search = new SearxngWebSearch(new SearxngProperties(), client);
        SearxngWebSearch.Fallback fallback = search.search("冷门问题");

        assertTrue(fallback.context().contains("没有返回任何结果"), fallback.context());
        assertTrue(fallback.context().contains("yandex"), "无响应的引擎要写出来:" + fallback.context());
        assertTrue(fallback.sources().isEmpty());
    }

    @Test
    @DisplayName("enabled=false 时不启用降级(默认关着)")
    void disabledByDefault() {
        SearxngProperties props = new SearxngProperties();
        assertTrue(!props.isEnabled(), "降级通道默认必须是关的 —— 开了会给每次联网搜索多打一次 SearXNG");

        SearxngWebSearch search = new SearxngWebSearch(props, mock(SearxngClient.class));
        assertTrue(!search.enabled());
    }
}

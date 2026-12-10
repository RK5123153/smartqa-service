package com.smartqa.chat.support;

import com.smartqa.chat.config.SearxngClient;
import com.smartqa.chat.config.SearxngClient.Hit;
import com.smartqa.chat.config.SearxngClient.SearchResult;
import com.smartqa.chat.config.SearxngProperties;
import com.smartqa.common.support.ChatSource;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * SearXNG 降级搜索 —— <b>厂商的联网搜索不可用时的备用通道</b>。
 *
 * <p><b>为什么要有它</b>:联网搜索有两条路 ——
 * <ol>
 *   <li><b>厂商服务端搜索</b>(MiniMax / 百炼):模型自己带 {@code web_search} 工具,由厂商执行。
 *       好处是模型能自己决定要不要搜、搜完能直接引用;坏处是<b>模型不支持就是不支持</b> ——
 *       现在的行为是直接 400(见 {@code WebSearchSupport#apply})。</li>
 *   <li><b>自建搜索</b>(SearXNG):本服务自己查,把结果拼进提示词。慢一点、模型不会自己决定要不要用,
 *       但<b>只要 SearXNG 活着,任何模型都能联网</b>。</li>
 * </ol>
 * 厂商那条欠费 / 限流 / 区域策略不可用时,这条就是兜底。
 *
 * <p>⚠️ <b>不是「静默降级」</b>:降级通道真的搜了,搜到的就是真结果;
 * 搜不到(连不上 / 实例没开 JSON / 引擎全不通)照样报错,不会装作「搜过了」——
 * 那会让用户拿到模型的过时知识还以为那是联网查来的(见 {@code WebSearchSupport} 的说明)。
 *
 * <p>⚠️ <b>默认关闭</b>({@code app.searxng.enabled}):开了之后,凡是走厂商搜索的请求
 * 都会多一次 SearXNG 查询(慢 + 有失败风险),只在真的需要兜底时再开。
 */
@Slf4j
@Component
public class SearxngWebSearch {

    private final SearxngProperties props;

    private final SearxngClient client;

    public SearxngWebSearch(SearxngProperties props, SearxngClient client) {
        this.props = props;
        this.client = client;
    }

    /**
     * 降级搜索的结果。
     *
     * @param context 拼进提示词的上下文(给模型看)
     * @param sources 来源(标题 + 链接)—— 走 {@code event: source} 给前端
     */
    public record Fallback(String context, List<ChatSource> sources) {
    }

    /** 降级通道是否开着 */
    public boolean enabled() {
        return props.isEnabled();
    }

    /**
     * 用 SearXNG 搜一下,把结果拼成能直接进提示词的上下文。
     *
     * @param query 查询词(一般就是用户这一轮的问题)
     * @return 上下文 + 来源
     * @throws SearxngClient.SearxngException 搜不了(连不上 / 不是 JSON)
     */
    public Fallback search(String query) {
        SearchResult result = client.search(query);
        List<Hit> hits = result.hits();

        List<ChatSource> sources = new ArrayList<>(hits.size());
        for (Hit hit : hits) {
            sources.add(new ChatSource(hit.title(), hit.url()));
        }

        if (hits.isEmpty()) {
            // ⚠️ 没命中 ≠ 搜失败:SearXNG 返回 200 但 results 为空(引擎全不通 / 关键词太怪)。
            //    这时要明说「搜了但没结果」,不能什么都不拼 —— 那模型会拿自己的知识编答案。
            String note = result.unresponsiveEngines().isEmpty()
                    ? "(本次联网搜索没有返回任何结果)"
                    : "(本次联网搜索没有返回任何结果;以下引擎无响应:" + String.join(", ", result.unresponsiveEngines()) + ")";
            log.info("[searxng] 降级搜索没有命中 query='{}' 无响应引擎={}", query, result.unresponsiveEngines());
            return new Fallback(note, List.of());
        }

        log.info("[searxng] 降级搜索命中 {} 条 query='{}'", hits.size(), query);
        return new Fallback(buildContext(query, hits), sources);
    }

    /**
     * 把命中结果拼成上下文 —— 格式照 {@code RagContextBuilder} 的路子(编号 + 出处),
     * 只是多带了链接和一句话的交代(模型要知道自己拿到的是搜索结果,不是知识库)。
     */
    private static String buildContext(String query, List<Hit> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("以下是针对「").append(query).append("」的联网搜索结果(降级通道 SearXNG),")
                .append("请<b>优先依据这些内容回答</b>,内容里没有的不要瞎编;")
                .append("引用时请在答案里标注对应的编号:\n\n");
        int index = 1;
        for (Hit hit : hits) {
            sb.append('[').append(index++).append("] ").append(hit.title()).append('\n');
            if (!hit.url().isBlank()) {
                sb.append("    链接:").append(hit.url()).append('\n');
            }
            if (!hit.content().isBlank()) {
                sb.append("    摘要:").append(hit.content()).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}

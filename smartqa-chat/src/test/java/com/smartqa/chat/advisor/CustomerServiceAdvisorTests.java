package com.smartqa.chat.advisor;

import com.smartqa.common.api.RagHitVO;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.api.RetrievalResponse;
import com.smartqa.common.client.RetrievalClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link CustomerServiceAdvisor} 的单元测试 —— 钉住「检索 + 增强」这一段的行为。
 *
 * <p>重点验三件事:
 * <ul>
 *   <li><b>命中的知识真的进了发给模型的提示词</b>,而且系统提示词没被弄丢;</li>
 *   <li><b>没命中时也要把「没检索到」写进提示词</b>(不写的话模型会拿自己的知识编答案);</li>
 *   <li><b>请求上下文没被丢掉</b>(教程里那种重建请求的写法就会丢)。</li>
 * </ul>
 */
class CustomerServiceAdvisorTests {

    private static final RagHitVO HIT = RagHitVO.builder()
            .id("v1")
            .mdStorageId(25L)
            .originalFileName("常见问题.md")
            .chunkIndex(0)
            .content("购买后 7 天内可以无理由退款。")
            .distance(0.13D)
            .build();

    /**
     * 假检索客户端 —— <b>跨服务之后,advisor 不再直接依赖 RetrievalClient</b>,
     * 只认 common 里的 {@code RetrievalClient} 契约。
     */
    private static RetrievalClient retrievalClient(List<RagHitVO> hits) {
        RetrievalClient client = mock(RetrievalClient.class);
        when(client.search(any())).thenReturn(new RetrievalResponse(hits));
        return client;
    }

    private static ChatClientRequest request() {
        return ChatClientRequest.builder()
                .prompt(new Prompt(List.of(
                        new SystemMessage("你是客服"),
                        new UserMessage("退款怎么算")),
                        ChatOptions.builder().model("模型A").build()))
                .context(Map.of("k", "v"))
                .build();
    }

    private static ChatClientRequest advise(CustomerServiceAdvisor advisor, ChatClientRequest request) {
        AtomicReference<ChatClientRequest> captured = new AtomicReference<>();
        CallAdvisorChain chain = new CallAdvisorChain() {
            @Override
            public ChatClientResponse nextCall(ChatClientRequest req) {
                captured.set(req);
                return new ChatClientResponse(new ChatResponse(
                        List.of(new Generation(new AssistantMessage("回答")))), Map.of());
            }

            @Override
            public List<CallAdvisor> getCallAdvisors() {
                return List.of();
            }

            @Override
            public CallAdvisorChain copy(CallAdvisor after) {
                return this;
            }
        };
        advisor.adviseCall(request, chain);
        return captured.get();
    }

    @Test
    @DisplayName("命中知识 → 知识内容 + 原问题一起进用户消息,系统提示词原样保留")
    void hitsInjectedIntoUserMessage() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(
                retrievalClient(List.of(HIT)),
                null, 3);

        ChatClientRequest augmented = advise(advisor, request());

        String userText = augmented.prompt().getUserMessage().getText();
        assertTrue(userText.contains("购买后 7 天内可以无理由退款"), "命中的知识要进提示词:" + userText);
        assertTrue(userText.contains("退款怎么"), "原问题也要留着:" + userText);

        // ⚠️ 系统提示词不能被模板重造丢掉 —— 客服的身份和作答规则都在它里面
        Message system = augmented.prompt().getInstructions().get(0);
        assertEquals("你是客服", system.getText(), "系统提示词要原样保留");
    }

    @Test
    @DisplayName("没命中 → 明明白白告诉模型「没查到」(它才知道该走兜底话术,而不是自己编)")
    void noHitsTellsModelNothingWasFound() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(retrievalClient(List.of()), null, 3);

        ChatClientRequest augmented = advise(advisor, request());

        String userText = augmented.prompt().getUserMessage().getText();
        assertTrue(userText.contains("没有检索到"), "要把「没检索到」写出来:" + userText);
        assertTrue(userText.contains("退款怎么算"), "原问题还是要留着:" + userText);
    }

    @Test
    @DisplayName("重建请求时上下文不丢(工具上下文 / advisor 参数都在里面)")
    void requestContextIsKept() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(
                retrievalClient(List.of(HIT)), null, 3);

        ChatClientRequest augmented = advise(advisor, request());

        assertEquals("v", augmented.context().get("k"), "请求上下文要原样带过去");
    }

    @Test
    @DisplayName("采样参数(model)不丢 —— 重建提示词时最容易把它忘了")
    void optionsAreKept() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(
                retrievalClient(List.of(HIT)), null, 3);

        ChatClientRequest augmented = advise(advisor, request());

        assertEquals("模型A", augmented.prompt().getOptions().getModel(), "模型名要留着");
    }

    @Test
    @DisplayName("知识库 ID 和检索条数按请求传下去")
    void searchParametersArePassedThrough() {
        RetrievalClient client = mock(RetrievalClient.class);
        when(client.search(any())).thenReturn(new RetrievalResponse(List.of()));
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(client, 7L, 3);

        advise(advisor, request());

        // ⚠️ 跨服务之后,检索参数被打包成一个契约对象 —— 记录类型可以直接用 equals 比
        verify(client).search(new RetrievalQuery("退款怎么算", 7L, 3));
    }

    @Test
    @DisplayName("流式:检索在订阅之后才做 —— 不占着 servlet 线程")
    void streamDefersRetrievalUntilSubscribed() {
        AtomicBoolean searched = new AtomicBoolean(false);
        RetrievalClient client = mock(RetrievalClient.class);
        when(client.search(any())).thenAnswer(invocation -> {
            searched.set(true);
            return new RetrievalResponse(List.of());
        });
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(client, null, null);

        StreamAdvisorChain chain = new StreamAdvisorChain() {
            @Override
            public Flux<ChatClientResponse> nextStream(ChatClientRequest req) {
                return Flux.empty();
            }

            @Override
            public List<StreamAdvisor> getStreamAdvisors() {
                return List.of();
            }

            @Override
            public StreamAdvisorChain copy(StreamAdvisor after) {
                return this;
            }
        };
        Flux<ChatClientResponse> flux = advisor.adviseStream(request(), chain);

        assertFalse(searched.get(), "还没订阅,不该已经去检索了");
        flux.blockLast();
        assertTrue(searched.get(), "订阅之后才去检索");
    }

    @Test
    @DisplayName("没命中时也会重建请求 —— 提示词里要带上「没检索到」这一段")
    void noHitsStillRebuildsRequest() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(retrievalClient(List.of()), null, 3);
        ChatClientRequest original = request();

        ChatClientRequest augmented = advise(advisor, original);

        assertNotSame(original, augmented, "没命中也要重建(要把「没检索到」写进提示词)");
        assertTrue(augmented.prompt().getUserMessage().getText().contains("没有检索到"),
                "上下文那一段要说明没检索到");
    }

    @Test
    @DisplayName("检索到的知识 → 通知外面(前端要展示「依据哪几条」)")
    void hitsArePublished() {
        List<List<RagHitVO>> received = new ArrayList<>();
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(
                retrievalClient(List.of(HIT)), null, 3, received::add);

        advise(advisor, request());

        assertEquals(1, received.size(), "回调要被调一次");
        assertEquals(HIT, received.get(0).get(0), "回调要拿到命中的那几条");
    }

    @Test
    @DisplayName("没给回调 → 照样能问答(来源只是补充信息)")
    void worksWithoutListener() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(retrievalClient(List.of(HIT)), null, 3);

        ChatClientRequest augmented = advise(advisor, request());

        // ⚠️ 上下文是 advisor 自己拼的(用命中的内容),不是被 mock 出来的
        assertTrue(augmented.prompt().getUserMessage().getText().contains(HIT.getContent()),
                "没有回调也要照常把知识拼进提示词");
    }

    @Test
    @DisplayName("回调抛异常 → 不影响这一轮问答(来源只是补充信息)")
    void listenerFailureDoesNotBreakTheTurn() {
        CustomerServiceAdvisor advisor = new CustomerServiceAdvisor(
                retrievalClient(List.of(HIT)), null, 3, hits -> {
                    throw new RuntimeException("推送失败");
                });

        ChatClientRequest augmented = advise(advisor, request());

        assertTrue(augmented.prompt().getUserMessage().getText().contains(HIT.getContent()),
                "回调炸了也要把知识拼进提示词");
    }
}

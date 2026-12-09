package com.smartqa.chat.support;

import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.api.MemoryTurnRequest;
import com.smartqa.common.client.MemoryClient;
import com.smartqa.common.config.SseProperties;
import com.smartqa.common.support.TurnMeta;
import com.smartqa.common.support.TurnStatus;
import com.smartqa.common.config.ChatRetryProperties;
import com.smartqa.chat.config.ToolProperties;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ChatSupport} 的单元测试 —— 钉住「读历史 + 记一轮」这一段的行为。
 *
 * <p>⚠️ <b>拆成微服务之后,这里 mock 的不再是 Cassandra / PostgreSQL</b>:
 * 记忆和归档都归 memory 服务了,chat 这边只认 {@link MemoryClient} 契约。
 * 「记忆挂了不影响归档」那条不变式,现在落在 memory 服务内部
 * (见 memory 侧的 {@code ChatTurnRecorder})—— 这里退化成「客户端调用失败不影响对话」。
 */
class ChatSupportTests {

    @Test
    @DisplayName("记一轮 → 交给记忆服务,状态是「已完成」")
    void recordsTurnThroughMemoryClient() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        support.remember("chat-1", "问题", "回答", TurnMeta.empty());

        ArgumentCaptor<MemoryTurnRequest> captor = ArgumentCaptor.forClass(MemoryTurnRequest.class);
        verify(client).record(captor.capture(), any());
        MemoryTurnRequest req = captor.getValue();
        assertEquals("chat-1", req.chatId());
        assertEquals("问题", req.userMessage());
        assertEquals("回答", req.assistantAnswer());
        assertEquals(TurnStatus.COMPLETED, req.status());
    }

    @Test
    @DisplayName("思考链 → 一起交给记忆服务(那边决定进不进归档)")
    void passesReasoningThrough() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        support.remember("chat-1", "问题", "回答", TurnMeta.empty(), "我在想该答什么");

        ArgumentCaptor<MemoryTurnRequest> captor = ArgumentCaptor.forClass(MemoryTurnRequest.class);
        verify(client).record(captor.capture(), any());
        assertEquals("我在想该答什么", captor.getValue().reasoning());
    }

    @Test
    @DisplayName("按 chatId 取历史 —— 不同 chatId 各取各的(互不串味)")
    void readsHistoryPerChatId() {
        MemoryClient client = mock(MemoryClient.class);
        when(client.history(eq("chat-a"), any())).thenReturn(List.of(
                new MemoryMessageDTO("user", "USER", "A 的历史")));
        when(client.history(eq("chat-b"), any())).thenReturn(List.of());

        ChatSupport support = support(client);

        assertEquals(1, support.history("chat-a").size(), "chat-a 该拿到自己的历史");
        assertTrue(support.history("chat-b").isEmpty(), "chat-b 不该看到 chat-a 的历史");
        verify(client).history(eq("chat-a"), any());
        verify(client).history(eq("chat-b"), any());
    }

    @Test
    @DisplayName("记忆服务返回空 → 空列表,不能把 null 抛给调用方")
    void historyNeverReturnsNull() {
        MemoryClient client = mock(MemoryClient.class);
        when(client.history(anyString(), any())).thenReturn(List.of());

        ChatSupport support = support(client);

        assertTrue(support.history("chat-x").isEmpty());
    }

    @Test
    @DisplayName("调用出错 → 失败原因要交给记忆服务(那边写进归档),不然刷新页面只剩一个空气泡")
    void recordsFailureReason() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        support.turnHandler("chat-1", "问题", () -> TurnMeta.empty(), "[test] ")
                .onError(new RuntimeException("boom"));

        ArgumentCaptor<MemoryTurnRequest> captor = ArgumentCaptor.forClass(MemoryTurnRequest.class);
        verify(client).record(captor.capture(), any());
        MemoryTurnRequest req = captor.getValue();
        // ⚠️ 存进去的是「能给用户看的那句话」,不是空串 —— 用户刷新页面要知道刚才发生了什么
        assertEquals("调用模型失败:boom", req.assistantAnswer());
        assertEquals(TurnStatus.ERROR, req.status());
    }

    @Test
    @DisplayName("调用出错 → 失败原因也要翻译成人话")
    void recordsFriendlyFailureReason() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        RuntimeException vendorError = new RuntimeException("200: {\"type\":\"error\",\"error\":{\"type\":\"api_error\","
                + "\"message\":\"output new_sensitive (1027)\"}}");
        support.turnHandler("chat-1", "问题", () -> TurnMeta.empty(), "[test] ")
                .onError(vendorError);

        ArgumentCaptor<MemoryTurnRequest> captor = ArgumentCaptor.forClass(MemoryTurnRequest.class);
        verify(client).record(captor.capture(), any());
        assertEquals("⚠️ 这次回答被模型服务商的内容安全策略拦截了(模型生成的内容涉及服务商限制的话题)。"
                        + "换个问法试试,或者关掉「联网搜索」再问一次 —— 搜回来的内容最容易触发拦截。",
                captor.getValue().assistantAnswer());
    }

    // ────────────────────────── T22:原始 token 透传 ──────────────────────────
    // ⚠️ SSE 的收尾回调跑在 reactor 线程上,那里 AuthContext / RequestContextHolder 都是空的,
    //    而 AuthPrincipal 不带原始 token(memory 没法验签)→ 只能靠调用方在**请求线程**上
    //    抓成 String、显式往下传。这两条钉的就是「传到了」和「没传也不炸」。

    @Test
    @DisplayName("SSE 收尾回调里,原始 Authorization 头确实透传到了 memory")
    void authorizationReachesMemoryOnStreamCallbacks() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        support.turnHandler("chat-1", "问题", () -> TurnMeta.empty(), "[test] ", "Bearer raw.jwt.value")
                .onAnswer("回答", null);

        verify(client).record(any(), eq("Bearer raw.jwt.value"));
    }

    @Test
    @DisplayName("没带 token(后台线程 / 无身份)→ 传 null,memory 记无主,不能炸")
    void missingAuthorizationIsPassedAsNull() {
        MemoryClient client = mock(MemoryClient.class);
        ChatSupport support = support(client);

        support.turnHandler("chat-1", "问题", () -> TurnMeta.empty(), "[test] ", null)
                .onAnswer("回答", null);

        verify(client).record(any(), isNull());
    }

    @Test
    @DisplayName("读历史也带上 token —— 否则 memory 只能按「无主」放行")
    void historyForwardsAuthorization() {
        MemoryClient client = mock(MemoryClient.class);
        when(client.history(anyString(), any())).thenReturn(List.of());
        ChatSupport support = support(client);

        support.history("chat-1", "Bearer raw.jwt.value");

        verify(client).history(eq("chat-1"), eq("Bearer raw.jwt.value"));
    }

    @Test
    @DisplayName("token 数 → 后面那帧没带 usage 时,不能把已经记下的抹掉")
    void keepsTokenCountWhenLaterChunkHasNoUsage() {
        TurnMeta withTokens = new TurnMeta("MiniMax-M3", 117);
        TurnMeta withoutTokens = new TurnMeta("MiniMax-M3", null);

        // 中间帧没 usage → 保住之前记下的 token 数
        assertEquals(117, ChatSupport.keepUsage(withTokens, withoutTokens).totalTokens());
        // 新的这一帧带了 usage → 用新的
        assertEquals(200, ChatSupport.keepUsage(withTokens, new TurnMeta("MiniMax-M3", 200)).totalTokens());
        // 还没有 → 直接收下第一份
        assertEquals(117, ChatSupport.keepUsage(null, withTokens).totalTokens());
        // null 安全
        assertEquals(117, ChatSupport.keepUsage(withTokens, null).totalTokens());
    }

    /** 组一个只用到「记忆客户端」的 ChatSupport(其余依赖这轮用不到) */
    private static ChatSupport support(MemoryClient client) {
        return new ChatSupport(mock(ChatClient.class), client, new SseProperties(),
                new ChatPromptFactory(new ToolProperties()), null, new ChatRetryProperties());
    }
}

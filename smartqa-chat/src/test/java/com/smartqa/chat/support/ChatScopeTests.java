package com.smartqa.chat.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ChatScope} 的单元测试 —— 纯函数,不启 Spring 上下文、不连数据库、不烧 token。
 *
 * <p>⚠️ <b>这里钉的是一条数据正确性红线</b>:历史上「不传 chatId 就落 {@code default}」,
 * memory 那边 chatId 直接当 Cassandra 的 conversationId → <b>所有不传 chatId 的用户共用同一个记忆窗口</b>,
 * 跨用户串味。改这个类之前先看这里。
 *
 * <p>另一条同样不能破的:<b>传了 chatId 必须原样透传</b> —— 前端拿的是
 * {@code POST /v1/chats/new} 返回的服务端 UUID,memory 的 {@code GET|DELETE /v1/chats/{uuid}}
 * 就是按它找会话的,加任何前缀都会让已有会话再也查不到。
 */
class ChatScopeTests {

    // ────────────────────────── 规则 1:没传 → 按用户派生 ──────────────────────────

    @Test
    @DisplayName("没传 chatId → 按用户派生,不同用户不再共用同一个会话(这是跨用户串味的修复点)")
    void blankChatIdIsScopedPerUser() {
        String a = ChatScope.resolve("u_01daf2b30b24", null);
        String b = ChatScope.resolve("u_99fe0011aa22", null);

        assertNotEquals(a, b, "两个用户的默认会话必须不同 —— 共用就是跨用户串味");
        assertTrue(a.contains("u_01daf2b30b24"), "派生 id 里要能看出是哪个用户,出问题时便于排查:" + a);
    }

    @Test
    @DisplayName("没传 chatId → 同一用户恒定(不是每次随机,否则每问一句就多一个会话行)")
    void blankChatIdIsStableForSameUser() {
        assertEquals(ChatScope.resolve("u_7", null), ChatScope.resolve("u_7", null),
                "同一用户的无状态问答必须仍然共享上下文");
        assertEquals(ChatScope.resolve("u_7", ""), ChatScope.resolve("u_7", null), "空串与 null 同义");
        assertEquals(ChatScope.resolve("u_7", "   "), ChatScope.resolve("u_7", null), "全空白也当没传");
    }

    /**
     * ⚠️ <b>用户 ID 不是数字</b>:{@code t_user.id} 是 {@code varchar(64)},既有值含
     * {@code default-user} / {@code curl-user-b},新用户是 {@code u_}+十六进制。
     * 签名一旦改回 {@code Long},这些用户会直接 400 —— 这条钉住它。
     */
    @Test
    @DisplayName("非数字的用户 ID 也能派生(签名是 String,不是 Long)")
    void nonNumericUserIdIsSupported() {
        assertNotEquals(ChatScope.resolve("default-user", null), ChatScope.resolve("curl-user-b", null),
                "两个非数字用户也必须各自独立");
        assertEquals(ChatScope.resolve("default-user", null), ChatScope.resolve("default-user", null));
    }

    // ────────────────────────── 规则 2:传了 → 原样透传 ──────────────────────────

    @Test
    @DisplayName("传了 chatId → 原样透传,不加任何前缀(加了会让 /v1/chats/{uuid} 再也查不到)")
    void providedChatIdIsPassedThroughUnchanged() {
        String uuid = "8dc2c109-4a1b-4c9e-9f2a-1b2c3d4e5f60";

        assertEquals(uuid, ChatScope.resolve("u_1", uuid), "一个字符都不能改");
        assertEquals(uuid, ChatScope.resolve("u_2", uuid),
                "不同用户传同一个 uuid 也原样透传 —— 归属由 memory 侧校验,不在这里改 key");
    }

    @Test
    @DisplayName("传了 chatId → 只 trim 首尾空白,不动内容")
    void providedChatIdIsTrimmedOnly() {
        assertEquals("abc-123", ChatScope.resolve("u_1", "  abc-123  "));
    }

    // ────────────────────────── 回归护栏 ──────────────────────────

    @Test
    @DisplayName("派生的 id 不再是裸 'default'(那条共享会话从此不再被写入)")
    void derivedIdIsNotTheLegacySharedDefault() {
        assertNotEquals("default", ChatScope.resolve("u_1", null),
                "历史那个共享的 'default' 会话不能再被写 —— 否则串味还在");
    }
}

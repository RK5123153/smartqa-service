package com.smartqa.memory.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.config.ChatAccessProperties;
import com.smartqa.memory.domain.dos.ChatDO;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话归属判定 —— <b>纯逻辑</b>,不连数据库、不起 Spring 上下文。
 *
 * <p>盯的是「只能看/改自己的会话」这条规则本身:
 * <ol>
 *   <li>没登录 → 401(20090),不是「当成某个默认用户放行」;</li>
 *   <li>别人的会话 → 403(20097),不是 404 也不是放行;</li>
 *   <li><b>无主的 legacy 会话</b>(user_id IS NULL)→ 普通用户看不见,运维能碰。</li>
 * </ol>
 */
class ChatAccessGuardTests {

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    private static ChatAccessGuard guard(Long... legacyAdmins) {
        ChatAccessProperties properties = new ChatAccessProperties();
        properties.setLegacyAdminUserIds(Set.of(legacyAdmins));
        return new ChatAccessGuard(properties);
    }

    private static void login(String userId) {
        AuthContext.set(new AuthPrincipal(userId, "u-" + userId, "用户", "jti",
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    private static ChatDO chat(Long userId) {
        return ChatDO.builder().id(1L).uuid("uuid-1").userId(userId).deleted(false).build();
    }

    @Test
    @DisplayName("没登录 → 401(20090),不放行")
    void anonymousIsRejected() {
        AuthContext.clear();
        BizException ex = assertThrows(BizException.class, () -> guard().currentScope());
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), ex.getErrorCode());
        assertEquals(401, ex.getHttpStatus().value());
    }

    @Test
    @DisplayName("身份不是数字 → 400(10001)—— t_chat.user_id 是 bigint,存不进去")
    void nonNumericIdentityIsRejected() {
        login("default-user");
        BizException ex = assertThrows(BizException.class, () -> guard().currentScope());
        assertEquals(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("自己的会话 → 放行")
    void ownChatIsAllowed() {
        login("1");
        ChatAccessGuard.Scope scope = guard().currentScope();
        assertEquals(1L, scope.userId());
        assertFalse(scope.includeLegacy(), "默认没人能碰无主的 legacy 会话");
        assertEquals("uuid-1", guard().requireOwned(chat(1L), scope).getUuid());
    }

    @Test
    @DisplayName("别人的会话 → 403(20097)")
    void otherUsersChatIsDenied() {
        login("2");
        ChatAccessGuard.Scope scope = guard().currentScope();
        BizException ex = assertThrows(BizException.class, () -> guard().requireOwned(chat(1L), scope));
        assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
        assertEquals(403, ex.getHttpStatus().value());
    }

    @Test
    @DisplayName("会话不存在 → 404(20001),不是 403")
    void missingChatIsNotFound() {
        login("1");
        ChatAccessGuard.Scope scope = guard().currentScope();
        BizException ex = assertThrows(BizException.class, () -> guard().requireOwned(null, scope));
        assertEquals(ResponseCodeEnum.CHAT_NOT_FOUND.getErrorCode(), ex.getErrorCode());
        assertEquals(404, ex.getHttpStatus().value());
    }

    @Test
    @DisplayName("无主的 legacy 会话 → 普通用户 403,运维放行")
    void legacyUnownedChatNeedsOpsRole() {
        login("7");
        ChatAccessGuard plain = guard();
        BizException ex = assertThrows(BizException.class,
                () -> plain.requireOwned(chat(null), plain.currentScope()));
        assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());

        login("7");
        ChatAccessGuard ops = guard(7L);
        ChatAccessGuard.Scope opsScope = ops.currentScope();
        assertTrue(opsScope.includeLegacy(), "列进运维名单就该能看见无主的会话");
        assertEquals("uuid-1", ops.requireOwned(chat(null), opsScope).getUuid());
    }

    @Test
    @DisplayName("运维也能动自己的会话(运维名单不是「只管 legacy」)")
    void opsAlsoSeesOwnChats() {
        login("7");
        ChatAccessGuard ops = guard(7L);
        ChatAccessGuard.Scope scope = ops.currentScope();
        assertEquals("uuid-1", ops.requireOwned(chat(7L), scope).getUuid());
    }
}

package com.smartqa.memory.service;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.domain.dos.ChatDO;
import com.smartqa.memory.domain.mapper.ChatMapper;
import com.smartqa.memory.domain.mapper.ChatMessageMapper;
import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 会话读写的归属校验 —— <b>安全关键</b>:chatId 是客户端可控的。
 *
 * <p>盯的是「A 能不能读/写 B 的会话(和 B 的记忆窗口)」:
 * <ol>
 *   <li>自己的会话 → 放行;</li>
 *   <li><b>别人的会话 → 403</b>;</li>
 *   <li><b>legacy 无主的会话(user_id IS NULL)→ 也 403</b>(归属不明 = 不可动,fail-closed);</li>
 *   <li>会话压根不存在 → 放行(这是新会话);</li>
 *   <li><b>没有身份</b>(老调用方 / 后台线程)→ 放行,不能把后台线程打死。</li>
 * </ol>
 *
 * <p>⚠️ 校验必须在<b>读写记忆窗口(Cassandra)之前</b> —— 那之后判就晚了,窗口里已经混进别人的话。
 */
class ChatSessionOwnershipTests {

    private static SqlSessionFactory factory;

    private String testUuid;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(ChatMapper.class, ChatMessageMapper.class);
    }

    @BeforeEach
    void login() {
        login("1");
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
        if (testUuid == null) {
            return;
        }
        try (SqlSession session = factory.openSession()) {
            session.getMapper(ChatMapper.class)
                    .delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ChatDO>()
                            .eq(ChatDO::getUuid, testUuid));
            session.commit();
        } finally {
            testUuid = null;
        }
    }

    private static void login(String userId) {
        AuthContext.set(new AuthPrincipal(userId, "user-" + userId, "用户", "jti",
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    private ChatSessionService service(SqlSession session) {
        return new ChatSessionService(
                session.getMapper(ChatMapper.class),
                session.getMapper(ChatMessageMapper.class),
                MybatisTestSupport.catalog());
    }

    /** 造一行会话:ownerId 传 null = legacy 无主 */
    private String insertChat(SqlSession session, Long ownerId) {
        String uuid = "it-own-" + UUID.randomUUID();
        testUuid = uuid;
        session.getMapper(ChatMapper.class).insert(ChatDO.builder()
                .uuid(uuid)
                .userId(ownerId)
                .scene(ChatSessionService.SCENE_CHAT)
                .summary("测试会话")
                .model("MiniMax-M3")
                .webSearch(false)
                .messageCount(0)
                .totalTokens(0)
                .deleted(false)
                .build());
        session.commit();
        return uuid;
    }

    @Test
    @DisplayName("自己的会话 → 放行")
    void ownChatIsAccessible() {
        try (SqlSession session = factory.openSession()) {
            String uuid = insertChat(session, 1L);
            assertDoesNotThrow(() -> service(session).requireSessionAccessible(uuid));
        }
    }

    @Test
    @DisplayName("别人的会话 → 403(20097)")
    void otherUsersChatIsNotAccessible() {
        try (SqlSession session = factory.openSession()) {
            String uuid = insertChat(session, 2L);
            BizException ex = assertThrows(BizException.class,
                    () -> service(session).requireSessionAccessible(uuid));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
            assertEquals(403, ex.getHttpStatus().value());
        }
    }

    @Test
    @DisplayName("legacy 无主的会话(user_id IS NULL)→ 也 403(归属不明 = 不可动)")
    void legacyUnownedChatIsNotAccessible() {
        try (SqlSession session = factory.openSession()) {
            String uuid = insertChat(session, null);
            BizException ex = assertThrows(BizException.class,
                    () -> service(session).requireSessionAccessible(uuid));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("会话压根不存在 → 放行(新会话,归当前用户)")
    void missingChatIsAccessible() {
        try (SqlSession session = factory.openSession()) {
            assertDoesNotThrow(() -> service(session)
                    .requireSessionAccessible("it-does-not-exist-" + UUID.randomUUID()));
        }
    }

    @Test
    @DisplayName("没有身份 → 放行(老调用方 / 后台线程不能被打死)")
    void anonymousTurnIsAllowed() {
        try (SqlSession session = factory.openSession()) {
            String uuid = insertChat(session, 2L);
            AuthContext.clear();
            assertDoesNotThrow(() -> service(session).requireSessionAccessible(uuid));
        }
    }

    @Test
    @DisplayName("身份不是数字 → 400(10001)—— 归属没法验证,按 fail-closed 处理")
    void nonNumericIdentityIsRejected() {
        try (SqlSession session = factory.openSession()) {
            String uuid = insertChat(session, 1L);
            login("default-user");
            BizException ex = assertThrows(BizException.class,
                    () -> service(session).requireSessionAccessible(uuid));
            assertEquals(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), ex.getErrorCode());
        }
    }
}

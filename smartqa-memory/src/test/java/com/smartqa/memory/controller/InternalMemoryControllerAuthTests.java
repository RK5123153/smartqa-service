package com.smartqa.memory.controller;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.api.MemoryTurnRequest;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.support.TurnMeta;
import com.smartqa.memory.domain.dos.ChatDO;
import com.smartqa.memory.domain.mapper.ChatMapper;
import com.smartqa.memory.domain.mapper.ChatMessageMapper;
import com.smartqa.memory.service.ChatSessionService;
import com.smartqa.memory.service.ChatTurnRecorder;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * 内部记忆接口的<b>身份边界</b> —— 纯真库 + mock 记忆窗口,不连 Cassandra。
 *
 * <p>钉的是 lead 定的那个分界:
 * <ul>
 *   <li><b>完全没带身份</b> → 按无身份放行(老调用方 / 后台线程不能被打死);</li>
 *   <li><b>带了 token 却解析不出身份</b>(签名不过 / 过期 / 已吊销 / 密钥没配)→ <b>401 / 20091</b>
 *       —— 不能静默当成「无身份」,否则「两个服务密钥配不一致」这个配置事故会伪装成「数据没归属」;</li>
 *   <li><b>会话是别人的</b> → 403 / 20097(读和写都挡)。</li>
 * </ul>
 */
class InternalMemoryControllerAuthTests {

    private static SqlSessionFactory factory;

    private String testUuid;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(ChatMapper.class, ChatMessageMapper.class);
    }

    @BeforeEach
    void login() {
        AuthContext.set(new AuthPrincipal("1", "user-1", "用户", "jti",
                Instant.now(), Instant.now().plusSeconds(3600), false));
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

    private InternalMemoryController controller(SqlSession session) {
        ChatMemoryRepository repository = mock(ChatMemoryRepository.class);
        ChatMemoryRepository empty = repository;
        return new InternalMemoryController(
                MessageWindowChatMemory.builder().maxMessages(50).chatMemoryRepository(empty).build(),
                new ChatTurnRecorder(List.of()),
                new ChatSessionService(
                        session.getMapper(ChatMapper.class),
                        session.getMapper(ChatMessageMapper.class),
                        MybatisTestSupport.catalog()));
    }

    private static MemoryTurnRequest turn(String chatId, String authorization) {
        return new MemoryTurnRequest(chatId, "问题", "回答", TurnMeta.empty(), "completed", null,
                authorization);
    }

    @Test
    @DisplayName("完全没带身份 → 放行(老调用方 / 后台线程不能被打死)")
    void noIdentityIsAllowed() {
        try (SqlSession session = factory.openSession()) {
            String chatId = "it-noauth-" + UUID.randomUUID();
            assertDoesNotThrow(() -> controller(session).record(turn(chatId, null), null));
            assertDoesNotThrow(() -> controller(session).history(chatId, null));
        }
    }

    @Test
    @DisplayName("带了 token 却解析不出身份 → 401(20091)—— 不能静默当无身份")
    void tokenPresentButNotParseableIsRejected() {
        // AuthContext 是空的(过滤器没解析出身份)—— 比如签名不过 / 过期 / 密钥没配
        AuthContext.clear();
        try (SqlSession session = factory.openSession()) {
            String chatId = "it-badtoken-" + UUID.randomUUID();
            BizException ex = assertThrows(BizException.class,
                    () -> controller(session).record(turn(chatId, "Bearer bad-token"), "Bearer bad-token"));
            assertEquals(ResponseCodeEnum.AUTH_TOKEN_INVALID.getErrorCode(), ex.getErrorCode());
            assertEquals(401, ex.getHttpStatus().value());

            BizException readEx = assertThrows(BizException.class,
                    () -> controller(session).history(chatId, "Bearer bad-token"));
            assertEquals(ResponseCodeEnum.AUTH_TOKEN_INVALID.getErrorCode(), readEx.getErrorCode());
        }
    }

    @Test
    @DisplayName("别人的会话 → 403(20097)—— 读和写都挡")
    void otherUsersChatIsRejected() {
        try (SqlSession session = factory.openSession()) {
            testUuid = "it-other-" + UUID.randomUUID();
            session.getMapper(ChatMapper.class).insert(ChatDO.builder()
                    .uuid(testUuid)
                    .userId(2L)
                    .scene(ChatSessionService.SCENE_CHAT)
                    .summary("别人的会话")
                    .model("MiniMax-M3")
                    .webSearch(false)
                    .messageCount(0)
                    .totalTokens(0)
                    .deleted(false)
                    .build());
            session.commit();

            BizException writeEx = assertThrows(BizException.class,
                    () -> controller(session).record(turn(testUuid, null), null));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), writeEx.getErrorCode());

            BizException readEx = assertThrows(BizException.class,
                    () -> controller(session).history(testUuid, null));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), readEx.getErrorCode());
        }
    }
}

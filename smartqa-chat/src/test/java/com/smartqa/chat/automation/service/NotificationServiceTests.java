package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.mapper.AiNotificationMapper;
import com.smartqa.chat.model.vo.automation.NotificationListVO;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 站内通知的集成测试 —— 连的是真 PostgreSQL(pg_chat)。
 *
 * <p>⚠️ 必须显式传 {@code -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_chat};
 * 默认的 {@code robot} 库里没有这些新表,测试会全红。
 *
 * <p>验的是 C-15 响应体的形状:<b>{@code pending} 是数组不是条数</b>
 * (契约 §6.3 + WeKnora 的 {@code PendingNotification[]})—— 之前实现成了条数,前端会拿不到待办项。
 */
class NotificationServiceTests {

    private static SqlSessionFactory factory;

    /**
     * 本轮测试写进去的通知(结束时清掉)
     */
    private final java.util.List<Long> createdIds = new java.util.ArrayList<>();

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(AiNotificationMapper.class);
    }

    /**
     * 测试用的登录身份 —— 接线后每个入口都要身份,没有就 401。
     */
    private static final Long OWNER = 4242L;

    @BeforeEach
    void login() {
        AuthContext.set(new AuthPrincipal(String.valueOf(OWNER), "it-notify", "通知测试",
                "it-jti", Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    @AfterEach
    void cleanUp() throws Exception {
        AuthContext.clear();
        if (createdIds.isEmpty()) {
            return;
        }
        try (SqlSession session = factory.openSession()) {
            for (Long id : createdIds) {
                session.getMapper(AiNotificationMapper.class).deleteById(id);
            }
            session.commit();
        } finally {
            createdIds.clear();
        }
    }

    private NotificationService service(SqlSession session) {
        return new NotificationService(session.getMapper(AiNotificationMapper.class));
    }

    private Long insert(SqlSession session, NotificationService service, String kind, String title) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("automationId", "it-notify-" + kind);
        service.notify(kind, title, "content", payload, OWNER);
        AiNotificationMapper mapper = session.getMapper(AiNotificationMapper.class);
        return mapper.listPage(null, 1, OWNER).get(0).getId();
    }

    @Test
    @DisplayName("通知列表:pending 是数组(待审批的未读通知),unread / readCount 是数字")
    void pendingIsAList() {
        try (SqlSession session = factory.openSession()) {
            NotificationService service = service(session);
            Long approvalId = insert(session, service, NotificationService.KIND_APPROVAL, "等放行");
            Long successId = insert(session, service, NotificationService.KIND_SUCCESS, "跑完了");
            createdIds.add(approvalId);
            createdIds.add(successId);

            NotificationListVO list = service.list(null, 20);

            assertNotNull(list.getPending(), "pending 必须是数组,不能是 null");
            assertEquals(1, list.getPending().size(), "只有「待审批」那一类算待处理");
            assertEquals(NotificationService.KIND_APPROVAL, list.getPending().get(0).getKind());
            assertNotNull(list.getPending().get(0).getLink(), "待处理项要带跳转链接");
            assertTrue(list.getPending().get(0).getLink().startsWith("/platform/automations/"));

            assertEquals(2, list.getUnread(), "两条都是未读");
            assertEquals(0, list.getReadCount());
            assertEquals(2, list.getItems().size());
        }
    }

    @Test
    @DisplayName("标记已读 → 普通通知变已读,但 pending 不受影响(待处理是另一回事)")
    void markReadDoesNotClearPending() {
        try (SqlSession session = factory.openSession()) {
            NotificationService service = service(session);
            Long approvalId = insert(session, service, NotificationService.KIND_APPROVAL, "等放行");
            Long successId = insert(session, service, NotificationService.KIND_SUCCESS, "跑完了");
            createdIds.add(approvalId);
            createdIds.add(successId);

            // ⚠️ 只有「非待审批」的那条会被标成已读 —— 待处理是另一回事
            assertEquals(1, service.markAllRead(), "只有普通通知被标成已读");

            NotificationListVO list = service.list(null, 20);
            assertEquals(1, list.getUnread(), "待审批那条仍是未读");
            assertEquals(1, list.getReadCount());
            assertEquals(1, list.getPending().size(),
                    "待处理项不该被「标记已读」清掉 —— 还没人放行呢");
        }
    }
}

package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import com.smartqa.chat.domain.mapper.AiAutomationGrantMapper;
import com.smartqa.chat.domain.mapper.AiAutomationMapper;
import com.smartqa.chat.domain.mapper.AiAutomationRunMapper;
import com.smartqa.chat.domain.mapper.AiNotificationMapper;
import com.smartqa.chat.model.vo.automation.*;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 自动化任务服务的集成测试 —— <b>连的是真 PostgreSQL(pg_chat)</b>。
 *
 * <p>⚠️ <b>必须显式传库名</b>:{@code -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_chat}。
 * {@code MybatisTestSupport} 默认连的是 {@code robot} 库 —— 那里没有这些新表,测试会全红。
 *
 * <p>⚠️ <b>不烧 token</b>:执行器换成假的(直接返回一句话),
 * 验的是「状态流转」这一层 —— 建运行记录 → 跑 → 成功/失败 → 计数 → 暂停。
 *
 * <p>⚠️ 测试数据用 {@code it-auto-} 前缀,每个用例结束都删掉,不污染库里的存量数据。
 */
class AutomationServiceTests {

    private static SqlSessionFactory factory;

    /**
     * 本轮测试建出来的自动化 ID(结束时清掉)
     */
    private final List<String> createdIds = new ArrayList<>();

    /**
     * 本轮测试用的 service(要手动关掉它的线程池)
     */
    private AutomationRunService runService;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                AiAutomationMapper.class,
                AiAutomationRunMapper.class,
                AiAutomationGrantMapper.class,
                AiNotificationMapper.class);
    }

    /**
     * 测试用的登录身份 —— 接线后每个入口都要身份,没有就 401。
     */
    private static final Long OWNER = 4242L;

    @BeforeEach
    void login() {
        AuthContext.set(new AuthPrincipal(String.valueOf(OWNER), "it-auto", "自动化测试",
                "it-jti", Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    @AfterEach
    void cleanUp() throws Exception {
        AuthContext.clear();
        if (runService != null) {
            runService.shutdown();
            runService = null;
        }
        if (createdIds.isEmpty()) {
            return;
        }
        try (SqlSession session = factory.openSession()) {
            Connection conn = session.getConnection();
            try (Statement st = conn.createStatement()) {
                for (String id : createdIds) {
                    st.executeUpdate("DELETE FROM t_ai_automation_run WHERE automation_id = '"
                            + id + "'::uuid");
                    st.executeUpdate("DELETE FROM t_ai_automation_grant WHERE automation_id = '"
                            + id + "'::uuid");
                    st.executeUpdate("DELETE FROM t_ai_automation WHERE id = '" + id + "'::uuid");
                    st.executeUpdate("DELETE FROM t_ai_notification WHERE payload::text LIKE '%"
                            + id + "%'");
                }
            }
            session.commit();
        } finally {
            createdIds.clear();
        }
    }

    // ─────────────────── 测试脚手架 ───────────────────

    private AutomationServiceImpl service(SqlSession session, FakeRunner runner) {
        AiAutomationMapper automationMapper = session.getMapper(AiAutomationMapper.class);
        AiAutomationRunMapper runMapper = session.getMapper(AiAutomationRunMapper.class);
        AiAutomationGrantMapper grantMapper = session.getMapper(AiAutomationGrantMapper.class);
        NotificationService notificationService =
                new NotificationService(session.getMapper(AiNotificationMapper.class));
        runService = new AutomationRunService(automationMapper, runMapper, grantMapper,
                runner, new AutomationTemplateService(), notificationService);
        return new AutomationServiceImpl(automationMapper, runMapper, grantMapper,
                new AutomationTriggerService(), runService);
    }

    private AutomationCreateReqVO createReq(String name) {
        AutomationCreateReqVO req = new AutomationCreateReqVO();
        req.setName(name);
        req.setDescription("集成测试建的");
        req.setModelId("minimax");
        req.setInstruction("每天早上汇总一次 {{now}} 的情况,任务名是 {{automation_name}}");
        req.setTrigger(AutomationTriggerVO.builder()
                .type("cron").expr("0 0 9 * * *").build());
        return req;
    }

    private String uniqueName() {
        return "it-auto-" + UUID.randomUUID();
    }

    private String createOne(SqlSession session, AutomationServiceImpl service) {
        String name = uniqueName();
        AutomationVO vo = service.create(createReq(name));
        assertNotNull(vo);
        createdIds.add(vo.getId());
        return vo.getId();
    }

    @Test
    @DisplayName("新建 → 详情 → 列表:字段原样落库,触发条件能读回来")
    void createDetailList() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String name = uniqueName();

            AutomationVO created = service.create(createReq(name));
            assertNotNull(created.getId());
            assertEquals(name, created.getName());
            assertEquals("", created.getLastRunStatus(), "刚建的任务还没跑过,lastRunStatus 是空串");
            assertEquals("cron", created.getTrigger().getType());
            assertEquals("0 0 9 * * *", created.getTrigger().getExpr());
            assertNotNull(created.getNextRunAt(), "建好就该有下次触发时间");
            createdIds.add(created.getId());

            AutomationVO detail = service.detail(created.getId());
            assertEquals(created.getId(), detail.getId());
            assertEquals("集成测试建的", detail.getDescription());

            AutomationListReqVO listReq = new AutomationListReqVO();
            listReq.setKeyword(name);
            PageResponse<AutomationVO> page = service.list(listReq);
            assertEquals(1, page.getTotal(), "按关键词应该正好查到 1 条");
            assertEquals(created.getId(), page.getData().get(0).getId());
        }
    }

    // ─────────────────── 用例 ───────────────────

    @Test
    @DisplayName("编辑:没传的字段保持原值(不是置空)")
    void updateKeepsUnsetFields() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            AutomationUpdateReqVO req = new AutomationUpdateReqVO();
            req.setId(id);
            req.setName("改过的名字-" + UUID.randomUUID());
            AutomationVO updated = service.update(req);

            assertEquals(req.getName(), updated.getName());
            assertEquals("集成测试建的", updated.getDescription(), "没传的 description 必须保持原值");
            assertEquals("每天早上汇总一次 {{now}} 的情况,任务名是 {{automation_name}}",
                    updated.getInstruction(), "没传的 instruction 必须保持原值");
        }
    }

    @Test
    @DisplayName("名字为空 / 重名 / 指令为空 / cron 非法 → 各自的业务码")
    void businessErrors() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));

            AutomationCreateReqVO noName = createReq("");
            assertEquals(ResponseCodeEnum.AUTOMATION_NAME_EMPTY.getErrorCode(),
                    assertThrows(BizException.class, () -> service.create(noName)).getErrorCode());

            AutomationCreateReqVO noInstruction = createReq(uniqueName());
            noInstruction.setInstruction("  ");
            assertEquals(ResponseCodeEnum.AUTOMATION_INSTRUCTION_EMPTY.getErrorCode(),
                    assertThrows(BizException.class, () -> service.create(noInstruction)).getErrorCode());

            AutomationCreateReqVO badCron = createReq(uniqueName());
            badCron.getTrigger().setExpr("0 9 * * MON-FRI");
            assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                    assertThrows(BizException.class, () -> service.create(badCron)).getErrorCode());

            // 同名
            String name = uniqueName();
            AutomationVO first = service.create(createReq(name));
            createdIds.add(first.getId());
            assertEquals(ResponseCodeEnum.AUTOMATION_NAME_DUPLICATED.getErrorCode(),
                    assertThrows(BizException.class, () -> service.create(createReq(name))).getErrorCode());
        }
    }

    @Test
    @DisplayName("查不到 / 删不掉的 ID → 20050 / 20055")
    void notFoundCodes() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));

            assertEquals(ResponseCodeEnum.AUTOMATION_NOT_FOUND.getErrorCode(),
                    assertThrows(BizException.class,
                            () -> service.detail(UUID.randomUUID().toString())).getErrorCode());
            assertEquals(ResponseCodeEnum.AUTOMATION_RUN_NOT_FOUND.getErrorCode(),
                    assertThrows(BizException.class,
                            () -> service.cancelRun(UUID.randomUUID().toString())).getErrorCode());
        }
    }

    @Test
    @DisplayName("暂停 → 恢复:enabled 来回切,恢复后重新排期")
    void pauseResume() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            AutomationVO paused = service.pause(id);
            assertFalse(paused.getEnabled());
            assertNotNull(paused.getPausedReason());

            AutomationVO resumed = service.resume(id);
            assertTrue(resumed.getEnabled());
            assertNull(resumed.getPausedReason(), "恢复之后不该还挂着暂停原因");
            assertNotNull(resumed.getNextRunAt(), "恢复之后要重新排期");
        }
    }

    @Test
    @DisplayName("有活跃运行时不能删(20057),没有就能删")
    void deleteGuard() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            // 手工塞一条「排队中」的运行 —— 模拟正在跑
            AiAutomationRunDO active = AiAutomationRunDO.builder()
                    .id(UUID.randomUUID().toString())
                    .automationId(id)
                    .scheduledAt(Instant.now())
                    .triggerKind("manual")
                    .status("queued")
                    .cancelRequested(false)
                    .deleted(false)
                    .build();
            session.getMapper(AiAutomationRunMapper.class).insertRow(active);

            assertEquals(ResponseCodeEnum.AUTOMATION_CANT_DELETE.getErrorCode(),
                    assertThrows(BizException.class, () -> service.delete(id)).getErrorCode());

            session.getMapper(AiAutomationRunMapper.class).softDelete(active.getId());
            assertTrue(service.delete(id));
            assertEquals(ResponseCodeEnum.AUTOMATION_NOT_FOUND.getErrorCode(),
                    assertThrows(BizException.class, () -> service.detail(id)).getErrorCode());
        }
    }

    @Test
    @DisplayName("立即运行:建一条 manual 运行记录;上一次没跑完时返回 20056")
    void manualRun() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            AutomationRunVO run = service.run(id);
            assertEquals("manual", run.getTriggerKind());
            assertNotNull(run.getId());

            // 再塞一条「排队中」的运行 —— 模拟上一次还没跑完
            AiAutomationRunDO active = AiAutomationRunDO.builder()
                    .id(UUID.randomUUID().toString())
                    .automationId(id)
                    .scheduledAt(Instant.now())
                    .triggerKind("manual")
                    .status("queued")
                    .cancelRequested(false)
                    .deleted(false)
                    .build();
            session.getMapper(AiAutomationRunMapper.class).insertRow(active);

            assertEquals(ResponseCodeEnum.AUTOMATION_ALREADY_RUNNING.getErrorCode(),
                    assertThrows(BizException.class, () -> service.run(id)).getErrorCode());
        }
    }

    @Test
    @DisplayName("运行成功 → 运行记录 succeeded、last_success_at 有值、连续失败计数清零")
    void runSucceeds() {
        try (SqlSession session = factory.openSession()) {
            FakeRunner runner = new FakeRunner(false);
            AutomationServiceImpl service = service(session, runner);
            String id = createOne(session, service);

            AiAutomationDO automation = session.getMapper(AiAutomationMapper.class).selectAlive(id);
            AiAutomationRunDO run = runService.createRun(automation, "manual", Instant.now());
            assertNotNull(run);

            runService.execute(automation, run);

            AiAutomationRunDO done = session.getMapper(AiAutomationRunMapper.class).selectAlive(run.getId());
            assertEquals("succeeded", done.getStatus());
            assertEquals("自动化的产出", done.getAnswer());
            assertNotNull(done.getStartedAt());
            assertNotNull(done.getFinishedAt());
            assertNotNull(done.getSessionId(), "每次运行都要开一个会话");

            AiAutomationDO after = session.getMapper(AiAutomationMapper.class).selectAlive(id);
            assertEquals("succeeded", after.getLastRunStatus());
            assertNotNull(after.getLastSuccessAt());
            assertEquals(0, after.getConsecutiveFailures());
            assertNull(after.getActiveRunStatus(), "跑完之后不该还有活跃运行");

            // 占位符渲染:{{automation_name}} 换成任务名,{{now}} 换成当前时刻
            assertTrue(runner.lastInstruction.contains(automation.getName()),
                    "指令里的占位符要渲染掉(任务名没进去):" + runner.lastInstruction);
            assertFalse(runner.lastInstruction.contains("{{"), "不该有没渲染的占位符:" + runner.lastInstruction);
            assertTrue(runner.lastInstruction.contains("情况,任务名是 " + automation.getName()),
                    "{{automation_name}} 没被替换成任务名:" + runner.lastInstruction);
        }
    }

    @Test
    @DisplayName("运行失败 → 运行记录 failed、error 有值、连续失败计数 +1")
    void runFails() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(true));
            String id = createOne(session, service);

            AiAutomationDO automation = session.getMapper(AiAutomationMapper.class).selectAlive(id);
            AiAutomationRunDO run = runService.createRun(automation, "manual", Instant.now());
            runService.execute(automation, run);

            AiAutomationRunDO done = session.getMapper(AiAutomationRunMapper.class).selectAlive(run.getId());
            assertEquals("failed", done.getStatus());
            assertTrue(done.getError().contains("模型报错了"), "失败原因要记下来:" + done.getError());

            AiAutomationDO after = session.getMapper(AiAutomationMapper.class).selectAlive(id);
            assertEquals("failed", after.getLastRunStatus());
            assertEquals(1, after.getConsecutiveFailures());
            assertNull(after.getActiveRunStatus());
        }
    }

    @Test
    @DisplayName("连续失败到阈值 → 自动暂停并写暂停原因")
    void autoPauseAfterRepeatedFailures() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(true));
            String id = createOne(session, service);
            AiAutomationMapper mapper = session.getMapper(AiAutomationMapper.class);

            for (int i = 0; i < AutomationRunService.AUTO_PAUSE_THRESHOLD; i++) {
                AiAutomationDO automation = mapper.selectAlive(id);
                AiAutomationRunDO run = runService.createRun(automation, "manual", Instant.now());
                runService.execute(automation, run);
            }

            AiAutomationDO after = mapper.selectAlive(id);
            assertFalse(after.getEnabled(), "连续失败到阈值应该自动暂停");
            assertNotNull(after.getPausedReason());
            assertTrue(after.getPausedReason().contains("连续失败"));
        }
    }

    @Test
    @DisplayName("运行历史分页:能查到刚建的运行")
    void runsList() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);
            service.run(id);

            AutomationRunsListReqVO req = new AutomationRunsListReqVO();
            req.setId(id);
            PageResponse<AutomationRunVO> page = service.listRuns(req);
            assertTrue(page.getTotal() >= 1);
            assertNotNull(page.getData().get(0).getTriggerKind());
        }
    }

    @Test
    @DisplayName("授权:乱填 promptId 被拒;对着等放行的运行建 → 查 → 撤")
    void grantLifecycle() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            // ⚠️ 核心:乱填的 promptId 必须被拒 —— 否则一条乱填的 grant 就能永久免掉该自动化的审批
            assertEquals(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    assertThrows(BizException.class,
                            () -> service.createGrant(id, "prompt-123")).getErrorCode());
            assertEquals(0, service.listGrants(id).size(), "被拒的 grant 不该落库");

            // 造一次「正在等放行」的运行 —— 它身上的 pendingPromptId 才是合法的 promptId
            String promptId = UUID.randomUUID().toString();
            session.getMapper(AiAutomationRunMapper.class).insertRow(AiAutomationRunDO.builder()
                    .id(UUID.randomUUID().toString())
                    .automationId(id)
                    .scheduledAt(Instant.now())
                    .triggerKind(AutomationRunService.TRIGGER_MANUAL)
                    .status(AutomationRunService.STATUS_AWAITING_APPROVAL)
                    .pendingPromptId(promptId)
                    .cancelRequested(false)
                    .deleted(false)
                    .build());

            AutomationGrantVO grant = service.createGrant(id, promptId);
            assertNotNull(grant.getId());
            assertEquals(promptId, grant.getPromptId());
            assertEquals(promptId, grant.getGrantKey());

            List<AutomationGrantVO> grants = service.listGrants(id);
            assertEquals(1, grants.size());

            assertTrue(service.deleteGrant(grant.getId()));
            assertEquals(0, service.listGrants(id).size());

            assertEquals(ResponseCodeEnum.AUTOMATION_GRANT_NOT_FOUND.getErrorCode(),
                    assertThrows(BizException.class,
                            () -> service.deleteGrant(UUID.randomUUID().toString())).getErrorCode());
        }
    }

    @Test
    @DisplayName("取消一次排队中的运行 → 状态变 cancelled")
    void cancelQueuedRun() {
        try (SqlSession session = factory.openSession()) {
            AutomationServiceImpl service = service(session, new FakeRunner(false));
            String id = createOne(session, service);

            AiAutomationRunDO active = AiAutomationRunDO.builder()
                    .id(UUID.randomUUID().toString())
                    .automationId(id)
                    .scheduledAt(Instant.now())
                    .triggerKind("manual")
                    .status("queued")
                    .cancelRequested(false)
                    .deleted(false)
                    .build();
            session.getMapper(AiAutomationRunMapper.class).insertRow(active);

            AutomationRunCancelReqVO req = new AutomationRunCancelReqVO();
            req.setRunId(active.getId());
            AutomationRunVO cancelled = service.cancelRun(req.getRunId());
            assertEquals("cancelled", cancelled.getStatus());
            assertTrue(cancelled.getCancelRequested());
        }
    }

    /**
     * 假执行器:直接返回一句话,不调模型
     */
    private static final class FakeRunner implements AutomationRunner {
        private final boolean fail;
        String lastInstruction;
        String lastSessionId;

        FakeRunner(boolean fail) {
            this.fail = fail;
        }

        @Override
        public String execute(AiAutomationDO automation, String instruction, String sessionId) {
            this.lastInstruction = instruction;
            this.lastSessionId = sessionId;
            if (fail) {
                throw new IllegalStateException("模型报错了(测试故意让它失败)");
            }
            return "自动化的产出";
        }
    }
}

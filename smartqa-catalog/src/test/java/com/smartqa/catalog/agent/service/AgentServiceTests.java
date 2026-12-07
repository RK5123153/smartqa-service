package com.smartqa.catalog.agent.service;

import com.smartqa.catalog.agent.domain.mapper.AiAgentMapper;
import com.smartqa.catalog.agent.domain.mapper.UserFavoriteMapper;
import com.smartqa.catalog.agent.model.vo.agent.*;
import com.smartqa.catalog.agent.support.AgentCurrentUser;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.client.ModelCatalog;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link AgentService} 的集成测试 —— 连的是<b>真 PostgreSQL</b>(pg_catalog),不起 Spring 上下文。
 *
 * <p>验的是「智能体这一整条链路」:建 → 查 → 改 → 停用 → 收藏 → 复制 → 删,
 * 以及几条该拒的场景真的拒了(拒了之后库里也不能留下垃圾数据)。
 *
 * <p>⚠️ 跑测试必须显式指定库(默认连的是 {@code robot} 库,里面没有这几张表):
 * <pre>
 * ./mvnw -pl smartqa-catalog test -Dtest=AgentServiceTests \
 *     -Dpostgres.url=jdbc:p6spy:postgresql://192.168.100.101:5432/pg_catalog
 * </pre>
 *
 * <p>⚠️ 每个用例结束都把造的记录删掉,不污染库里的存量数据。
 *
 * <p>🔴 <b>身份</b>:服务从 {@link AuthContext} 取身份,用例靠 {@link #login(String, String)}
 * 造一个 principal;没登录的用例必须先 {@link AuthContext#clear()}。
 */
class AgentServiceTests {

    /**
     * 测试数据的名字前缀 —— 清理时按它一把删掉
     */
    private static final String TEST_PREFIX = "zz-it-agent-";

    private static SqlSessionFactory factory;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(AiAgentMapper.class, UserFavoriteMapper.class);
    }

    private static AgentCreateReqVO createReq(String name, String description) {
        AgentCreateReqVO req = new AgentCreateReqVO();
        req.setName(name);
        req.setDescription(description);
        return req;
    }

    /**
     * 造一个登录身份 —— 相当于带了一个合法 JWT 的请求。
     *
     * @param userId      用户 ID(⚠️ 必须是数字串:库里 creator_user_id 还是 bigint 的老库)
     * @param displayName 展示名
     */
    private static void login(String userId, String displayName) {
        AuthContext.set(new AuthPrincipal(userId, "user_" + userId, displayName,
                "jti-" + userId, Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    // ------------------------------------------------------------------
    // 正常路径
    // ------------------------------------------------------------------

    private static AgentIdReqVO idReq(Long id) {
        AgentIdReqVO req = new AgentIdReqVO();
        req.setId(id);
        return req;
    }

    @AfterEach
    void cleanUp() throws Exception {
        AuthContext.clear();
        try (SqlSession session = factory.openSession()) {
            try (java.sql.Statement st = session.getConnection().createStatement()) {
                // 先删收藏(收藏表存的是 agent 的 id,得先按名字找到 agent)
                st.executeUpdate("DELETE FROM t_user_favorite WHERE resource_type = 'agent' AND resource_id IN "
                        + "(SELECT id::text FROM t_ai_agent WHERE name LIKE '" + TEST_PREFIX + "%')");
                st.executeUpdate("DELETE FROM t_ai_agent WHERE name LIKE '" + TEST_PREFIX + "%'");
            }
            session.commit();
        }
    }

    @Test
    void 建完能查到详情_配置体带默认值() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "detail-" + UUID.randomUUID().toString().substring(0, 8);

            login("7", "测试员");
            AgentDetailVO created = service.create(createReq(name, "第一版"));

            assertNotNull(created.getId());
            assertEquals(name, created.getName());
            assertEquals("第一版", created.getDescription());
            assertFalse(created.getIsBuiltin());
            assertTrue(created.getEnabled());
            assertFalse(created.getDisabledByMe());
            assertEquals("quick-answer", created.getAgentMode());
            assertEquals("rag-qa", created.getConfig().getAgentType());
            // 默认值:WeKnora EnsureDefaults 那一组
            assertEquals(Boolean.TRUE, created.getConfig().getCitationEnabled());
            assertEquals(Integer.valueOf(10), created.getConfig().getMaxIterations());
            assertEquals(Double.valueOf(0.7), created.getConfig().getTemperature());
            // ⚠️ 默认权限档位是 confirm —— 不是 auto_write(那是「不经确认就能写数据」)
            assertEquals("confirm", created.getConfig().getAccessLevel());

            // 详情接口读回来的是同一份
            AgentDetailVO fetched = service.detail(idReq(created.getId()));
            assertEquals(name, fetched.getName());
            assertEquals(created.getConfig().getAgentMode(), fetched.getConfig().getAgentMode());
        }
    }

    @Test
    void 更新是全指针语义_没带的字段保留原值() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "patch-" + UUID.randomUUID().toString().substring(0, 8);

            AgentConfigVO config = new AgentConfigVO();
            config.setSystemPrompt("原始提示词");
            config.setWebSearchEnabled(true);
            AgentCreateReqVO createReq = createReq(name, "原始描述");
            createReq.setAvatar("原始头像");
            createReq.setConfig(config);

            login("7", "测试员");
            AgentDetailVO created = service.create(createReq);

            // 只带 name:description / avatar / config 都该保留
            AgentUpdateReqVO update = new AgentUpdateReqVO();
            update.setId(created.getId());
            update.setName(name + "-改名");

            AgentDetailVO updated = service.update(update);

            assertEquals(name + "-改名", updated.getName());
            assertEquals("原始描述", updated.getDescription());
            assertEquals("原始头像", updated.getAvatar());
            assertEquals("原始提示词", updated.getConfig().getSystemPrompt());
            assertEquals(Boolean.TRUE, updated.getConfig().getWebSearchEnabled());
        }
    }

    @Test
    void 停用只改disabledByMe_不动全局enabled() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "toggle-" + UUID.randomUUID().toString().substring(0, 8);
            login("7", "测试员");
            AgentDetailVO created = service.create(createReq(name, null));

            AgentToggleReqVO toggle = new AgentToggleReqVO();
            toggle.setId(created.getId());
            toggle.setDisabled(true);

            AgentVO off = service.toggle(toggle);
            assertTrue(off.getDisabledByMe());
            assertTrue(off.getEnabled(), "全局开关 enabled 不该被「对本人停用」改掉");

            toggle.setDisabled(false);
            AgentVO on = service.toggle(toggle);
            assertFalse(on.getDisabledByMe());
        }
    }

    @Test
    void 收藏与取消收藏() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "fav-" + UUID.randomUUID().toString().substring(0, 8);
            login("99", "收藏的人");
            AgentDetailVO created = service.create(createReq(name, null));

            AgentFavoriteToggleReqVO req = new AgentFavoriteToggleReqVO();
            req.setId(created.getId());
            req.setFavorite(true);

            assertTrue(service.toggleFavorite(req));
            assertTrue(service.favoriteIds().contains(created.getId()));
            // 别人的收藏列表里没有
            login("100", "别人");
            assertFalse(service.favoriteIds().contains(created.getId()));
        }
    }

    @Test
    void 复制生成副本_名字带副本且不是内置() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "copy-" + UUID.randomUUID().toString().substring(0, 8);
            login("8", "复制者");
            AgentDetailVO created = service.create(createReq(name, "原始"));

            AgentDetailVO copy = service.copy(idReq(created.getId()));

            assertNotNull(copy.getId());
            assertFalse(copy.getId().equals(created.getId()));
            assertTrue(copy.getName().contains("副本"));
            assertFalse(copy.getIsBuiltin());
            assertEquals("原始", copy.getDescription());
            assertEquals("复制者", copy.getCreatorName());
        }
    }

    // ------------------------------------------------------------------
    // 该拒的场景
    // ------------------------------------------------------------------

    @Test
    void 列表能按关键字和收藏范围过滤() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String tag = UUID.randomUUID().toString().substring(0, 8);
            String name = TEST_PREFIX + "list-" + tag;
            login("55", "列表的人");
            AgentDetailVO created = service.create(createReq(name, "列表测试"));

            AgentListReqVO req = new AgentListReqVO();
            req.setKeyword(tag);
            PageResponse<AgentVO> page = service.list(req);

            assertEquals(1L, page.getTotal());
            assertEquals(1, page.getData().size());
            assertEquals(created.getId(), page.getData().get(0).getId());
            assertEquals("列表的人", page.getData().get(0).getCreatorName());
            // 分页字段在信封顶层
            assertEquals(1L, page.getCurrent());
            assertEquals(1L, page.getPages());

            // 收藏范围:收藏之后 scope=favorites 才看得到
            AgentFavoriteToggleReqVO fav = new AgentFavoriteToggleReqVO();
            fav.setId(created.getId());
            fav.setFavorite(true);
            service.toggleFavorite(fav);

            AgentListReqVO favReq = new AgentListReqVO();
            favReq.setScope("favorites");
            PageResponse<AgentVO> favPage = service.list(favReq);
            assertTrue(favPage.getData().stream().anyMatch(v -> v.getId().equals(created.getId())));

            // 别人的收藏里没有
            login("56", "别人");
            PageResponse<AgentVO> otherPage = service.list(favReq);
            assertFalse(otherPage.getData().stream().anyMatch(v -> v.getId().equals(created.getId())));
        }
    }

    @Test
    void 删掉之后查不到() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "del-" + UUID.randomUUID().toString().substring(0, 8);
            login("7", "测试员");
            AgentDetailVO created = service.create(createReq(name, null));

            assertTrue(service.delete(idReq(created.getId())));

            BizException e = assertThrows(BizException.class, () -> service.detail(idReq(created.getId())));
            assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 名字为空被拒() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            AgentCreateReqVO req = createReq("   ", null);

            login("7", "测试员");
            BizException e = assertThrows(BizException.class, () -> service.create(req));
            assertEquals(ResponseCodeEnum.AGENT_NAME_EMPTY.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 同名被拒() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "dup-" + UUID.randomUUID().toString().substring(0, 8);
            login("7", "测试员");
            service.create(createReq(name, null));

            BizException e = assertThrows(BizException.class,
                    () -> service.create(createReq(name, null)));
            assertEquals(ResponseCodeEnum.AGENT_NAME_DUPLICATED.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 查不存在的智能体报AGENT_NOT_FOUND() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            login("7", "测试员");

            BizException e = assertThrows(BizException.class, () -> service.detail(idReq(999999999L)));
            assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 绑不存在的模型报AGENT_MODEL_NOT_FOUND() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "model-" + UUID.randomUUID().toString().substring(0, 8);

            AgentConfigVO config = new AgentConfigVO();
            config.setModelId("no-such-model-in-catalog");

            AgentCreateReqVO req = createReq(name, null);
            req.setConfig(config);

            login("7", "测试员");
            BizException e = assertThrows(BizException.class, () -> service.create(req));
            assertEquals(ResponseCodeEnum.AGENT_MODEL_NOT_FOUND.getErrorCode(), e.getErrorCode());
        }
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    @Test
    void 配置枚举值不合法报AGENT_CONFIG_INVALID() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "badcfg-" + UUID.randomUUID().toString().substring(0, 8);

            AgentConfigVO config = new AgentConfigVO();
            config.setAgentMode("不存在的模式");

            AgentCreateReqVO req = createReq(name, null);
            req.setConfig(config);

            login("7", "测试员");
            BizException e = assertThrows(BizException.class, () -> service.create(req));
            assertEquals(ResponseCodeEnum.AGENT_CONFIG_INVALID.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 推荐的推荐问题走智能体自己的开场问题() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "starter-" + UUID.randomUUID().toString().substring(0, 8);

            AgentConfigVO config = new AgentConfigVO();
            config.setStarterQuestions(List.of("这个产品怎么用？", "支持哪些文件格式？", "  ", "价格是多少？"));

            AgentCreateReqVO req = createReq(name, null);
            req.setConfig(config);
            login("7", "测试员");
            AgentDetailVO created = service.create(req);

            com.smartqa.catalog.agent.model.vo.agent.SuggestedQuestionReqVO q =
                    new SuggestedQuestionReqVO();
            q.setId(created.getId());

            List<SuggestedQuestionVO> questions = service.suggestedQuestions(q);
            assertEquals(3, questions.size(), "空白的开场问题要被跳过");
            assertEquals("这个产品怎么用？", questions.get(0).getQuestion());
            assertEquals("agent", questions.get(0).getSource());
        }
    }

    // ------------------------------------------------------------------
    // 身份与归属
    // ------------------------------------------------------------------

    @Test
    void 没登录报AUTH_REQUIRED() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            AuthContext.clear();

            BizException e = assertThrows(BizException.class, () -> service.list(new AgentListReqVO()));
            assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 别人的智能体详情报AGENT_NOT_FOUND() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "vis-" + UUID.randomUUID().toString().substring(0, 8);
            login("7", "创建者");
            AgentDetailVO created = service.create(createReq(name, null));

            // 换个人查:看不见 → 当作不存在(不泄露「这个 ID 确实存在」)
            login("8", "别人");
            BizException e = assertThrows(BizException.class, () -> service.detail(idReq(created.getId())));
            assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 别人的智能体改不了删不了() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "own-" + UUID.randomUUID().toString().substring(0, 8);
            login("7", "创建者");
            AgentDetailVO created = service.create(createReq(name, null));

            login("8", "别人");
            AgentUpdateReqVO update = new AgentUpdateReqVO();
            update.setId(created.getId());
            update.setName("改名试试");

            BizException e = assertThrows(BizException.class, () -> service.update(update));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), e.getErrorCode());

            BizException e2 = assertThrows(BizException.class, () -> service.delete(idReq(created.getId())));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), e2.getErrorCode());

            // 停用也一样:这一列是全局的,不能让外人翻
            AgentToggleReqVO toggle = new AgentToggleReqVO();
            toggle.setId(created.getId());
            toggle.setDisabled(true);
            BizException e3 = assertThrows(BizException.class, () -> service.toggle(toggle));
            assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), e3.getErrorCode());
        }
    }

    @Test
    void 列表只返回自己的智能体() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String mine = TEST_PREFIX + "mine-" + UUID.randomUUID().toString().substring(0, 8);
            String other = TEST_PREFIX + "other-" + UUID.randomUUID().toString().substring(0, 8);

            login("7", "我");
            AgentDetailVO mineAgent = service.create(createReq(mine, null));
            login("8", "别人");
            service.create(createReq(other, null));

            login("7", "我");
            PageResponse<AgentVO> page = service.list(new AgentListReqVO());
            assertTrue(page.getData().stream().anyMatch(v -> v.getId().equals(mineAgent.getId())));
            assertFalse(page.getData().stream().anyMatch(v -> v.getName().equals(other)),
                    "别人的智能体不该出现在我的列表里");
        }
    }

    @Test
    void 内置智能体对所有人都可见() throws Exception {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "builtin-" + UUID.randomUUID().toString().substring(0, 8);

            // 直接插一条内置的(没有创建者)—— 模拟运维预置的内置智能体
            try (java.sql.Statement st = session.getConnection().createStatement()) {
                st.executeUpdate("INSERT INTO t_ai_agent (code, name, is_builtin, enabled, disabled_by_me, config, "
                        + "agent_type, agent_mode, sort_no) VALUES ('agent-builtin-" + UUID.randomUUID() + "', '"
                        + name + "', true, true, false, '{}', 'rag-qa', 'quick-answer', 0)");
            }
            session.commit();

            login("9", "随便谁");
            PageResponse<AgentVO> page = service.list(new AgentListReqVO());
            assertTrue(page.getData().stream().anyMatch(v -> v.getName().equals(name)),
                    "内置智能体是系统级 fixture,谁都得看得见");
        }
    }

    private AgentService service(SqlSession session) {
        return new AgentService(
                session.getMapper(AiAgentMapper.class),
                session.getMapper(UserFavoriteMapper.class),
                new StubModelCatalog(),
                new AgentCurrentUser());
    }

    /**
     * 模型清单桩 —— 单测不许碰真的模型目录(而且真目录会随环境变)。
     */
    private static final class StubModelCatalog implements ModelCatalog {
        @Override
        public List<CatalogModel> listEnabled() {
            return List.of(new CatalogModel("deepseek-chat", "DeepSeek-V3", "deepseek",
                    null, false, 1, true));
        }
    }
}

package com.smartqa.catalog.agent.service;

import com.smartqa.catalog.agent.domain.mapper.AiAgentMapper;
import com.smartqa.catalog.agent.domain.mapper.UserFavoriteMapper;
import com.smartqa.catalog.agent.model.vo.agent.*;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.client.ModelCatalog;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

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

            AgentDetailVO created = service.create(createReq(name, "第一版"), 7L, "测试员");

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

            AgentDetailVO created = service.create(createReq, 7L, "测试员");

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
            AgentDetailVO created = service.create(createReq(name, null), 7L, "测试员");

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
            AgentDetailVO created = service.create(createReq(name, null), 99L, "收藏的人");

            AgentFavoriteToggleReqVO req = new AgentFavoriteToggleReqVO();
            req.setId(created.getId());
            req.setFavorite(true);

            assertTrue(service.toggleFavorite(req, 99L));
            assertTrue(service.favoriteIds(99L).contains(created.getId()));
            // 别人的收藏列表里没有
            assertFalse(service.favoriteIds(100L).contains(created.getId()));

            req.setFavorite(false);
            assertFalse(service.toggleFavorite(req, 99L));
            assertFalse(service.favoriteIds(99L).contains(created.getId()));
        }
    }

    @Test
    void 复制生成副本_名字带副本且不是内置() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "copy-" + UUID.randomUUID().toString().substring(0, 8);
            AgentDetailVO created = service.create(createReq(name, "原始"), 7L, "测试员");

            AgentDetailVO copy = service.copy(idReq(created.getId()), 8L, "复制者");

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
            AgentDetailVO created = service.create(createReq(name, "列表测试"), 55L, "列表的人");

            AgentListReqVO req = new AgentListReqVO();
            req.setKeyword(tag);
            PageResponse<AgentVO> page = service.list(req, 55L);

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
            service.toggleFavorite(fav, 55L);

            AgentListReqVO favReq = new AgentListReqVO();
            favReq.setScope("favorites");
            PageResponse<AgentVO> favPage = service.list(favReq, 55L);
            assertTrue(favPage.getData().stream().anyMatch(v -> v.getId().equals(created.getId())));

            // 别人的收藏里没有
            PageResponse<AgentVO> otherPage = service.list(favReq, 56L);
            assertFalse(otherPage.getData().stream().anyMatch(v -> v.getId().equals(created.getId())));
        }
    }

    @Test
    void 删掉之后查不到() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "del-" + UUID.randomUUID().toString().substring(0, 8);
            AgentDetailVO created = service.create(createReq(name, null), 7L, "测试员");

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

            BizException e = assertThrows(BizException.class, () -> service.create(req, 7L, "测试员"));
            assertEquals(ResponseCodeEnum.AGENT_NAME_EMPTY.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 同名被拒() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);
            String name = TEST_PREFIX + "dup-" + UUID.randomUUID().toString().substring(0, 8);
            service.create(createReq(name, null), 7L, "测试员");

            BizException e = assertThrows(BizException.class,
                    () -> service.create(createReq(name, null), 7L, "测试员"));
            assertEquals(ResponseCodeEnum.AGENT_NAME_DUPLICATED.getErrorCode(), e.getErrorCode());
        }
    }

    @Test
    void 查不存在的智能体报AGENT_NOT_FOUND() {
        try (SqlSession session = factory.openSession()) {
            AgentService service = service(session);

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

            BizException e = assertThrows(BizException.class, () -> service.create(req, 7L, "测试员"));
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

            BizException e = assertThrows(BizException.class, () -> service.create(req, 7L, "测试员"));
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
            AgentDetailVO created = service.create(req, 7L, "测试员");

            com.smartqa.catalog.agent.model.vo.agent.SuggestedQuestionReqVO q =
                    new SuggestedQuestionReqVO();
            q.setId(created.getId());

            List<SuggestedQuestionVO> questions = service.suggestedQuestions(q);
            assertEquals(3, questions.size(), "空白的开场问题要被跳过");
            assertEquals("这个产品怎么用？", questions.get(0).getQuestion());
            assertEquals("agent", questions.get(0).getSource());
        }
    }

    private AgentService service(SqlSession session) {
        return new AgentService(
                session.getMapper(AiAgentMapper.class),
                session.getMapper(UserFavoriteMapper.class),
                new StubModelCatalog());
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

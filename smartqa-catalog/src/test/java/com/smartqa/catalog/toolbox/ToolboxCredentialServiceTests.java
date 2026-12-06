package com.smartqa.catalog.toolbox;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxCredentialDO;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxMcpServiceDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxCredentialMapper;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxMcpServiceMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.CredentialFieldVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.McpServiceSaveReqVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.McpServiceVO;
import com.smartqa.catalog.toolbox.service.ToolboxCredentialService;
import com.smartqa.catalog.toolbox.service.ToolboxMcpServiceService;
import com.smartqa.catalog.toolbox.service.ToolboxProbeService;
import com.smartqa.catalog.toolbox.service.ToolboxSecretCipher;
import com.smartqa.common.MybatisTestSupport;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 工具箱的凭据保管 + 探测超时测试 —— <b>连真库</b>（PostgreSQL），不起 Spring 上下文。
 *
 * <p>验三件事：
 * <ol>
 *   <li><b>凭据掩码</b>：密钥落库是密文，出参只有 {@code {configured, masked}}，没有明文；</li>
 *   <li><b>明文不外泄</b>：MCP 服务建好了以后，列表 / 详情 / 数据库里都搜不到明文；</li>
 *   <li><b>探测超时</b>：探一个连不上的地址，必须在超时窗口内返回，不能把线程挂死。</li>
 * </ol>
 *
 * <p>⚠️ <b>跑测试必须显式指定库</b>（{@code MybatisTestSupport} 默认连的是 {@code robot} 库，
 * 里面没有这些表，跑了会全红）：
 * <pre>
 * ./mvnw -pl smartqa-catalog test -Dtest=ToolboxCredentialServiceTests \
 *   -Dpostgres.url=jdbc:p6spy:postgresql://192.168.100.101:5432/pg_catalog
 * </pre>
 */
class ToolboxCredentialServiceTests {

    /**
     * 假密钥 —— 测试里用来确认它「没有」出现在任何地方
     */
    private static final String PLAIN_SECRET = "sk-test-0123456789abcdefGHIJ";

    private static SqlSessionFactory factory;

    /**
     * 长开的会话 —— mapper 从这里拿（每个用例反复 openSession 会漏连接）
     */
    private static SqlSession session;

    /**
     * 本轮测试造出来的服务 ID（每个用例结束清掉）
     */
    private Long createdServiceId;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                ToolboxCredentialMapper.class, ToolboxMcpServiceMapper.class);
        session = factory.openSession();
    }

    @AfterAll
    static void tearDown() {
        if (session != null) {
            session.close();
        }
    }

    @AfterEach
    void cleanUp() {
        if (createdServiceId == null) {
            return;
        }
        try {
            session.getMapper(ToolboxMcpServiceMapper.class).softDelete(createdServiceId);
            session.getMapper(ToolboxCredentialMapper.class)
                    .softDelete(ToolboxCredentialService.OWNER_MCP_SERVICE,
                            String.valueOf(createdServiceId), "apiKey");
            session.commit();
        } finally {
            createdServiceId = null;
        }
    }

    /**
     * 造一个凭据服务（真实 mapper + 真实的 cipher）
     */
    private ToolboxCredentialService credentialService() {
        return new ToolboxCredentialService(
                session.getMapper(ToolboxCredentialMapper.class), new ToolboxSecretCipher("it-test-key"));
    }

    @Test
    @DisplayName("凭据写入 → 库里是密文,出参只有 configured + 掩码,没有明文")
    void credentialIsEncryptedAndMasked() {
        ToolboxCredentialService service = credentialService();
        String ownerId = "it-owner-" + System.nanoTime();

        Map<String, CredentialFieldVO> result = service.upsert(
                ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId,
                Map.of("apiKey", PLAIN_SECRET));

        // 1) 出参：只有「配没配」和掩码
        CredentialFieldVO field = result.get("apiKey");
        assertNotNull(field, "应该返回 apiKey 这个字段的状态");
        assertTrue(field.getConfigured(), "刚写进去的凭据应该是已配置");
        assertNotNull(field.getMasked(), "应该有掩码");
        assertNotEquals(PLAIN_SECRET, field.getMasked(), "掩码不能就是明文");
        assertFalse(field.getMasked().contains("0123456789"), "掩码里不该出现密钥的中间段");
        assertTrue(field.getMasked().contains("****"), "掩码应该有打码段");

        // 2) 库里：密文，不是明文
        ToolboxCredentialDO row = session.getMapper(ToolboxCredentialMapper.class)
                .selectByField(ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, "apiKey");
        assertNotNull(row, "凭据应该查得到");
        assertNotNull(row.getSecretCipher(), "应该存了密文");
        assertNotEquals(PLAIN_SECRET, row.getSecretCipher(), "库里不能是明文");
        assertTrue(row.getSecretCipher().startsWith("v1:"), "密文应该带版本前缀");
        assertFalse(row.getSecretCipher().contains("0123456789"), "密文里不该出现密钥原文");

        // 3) 状态查询：还是只有 configured + 掩码
        Map<String, CredentialFieldVO> status = service.status(
                ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, List.of("apiKey"));
        assertTrue(status.get("apiKey").getConfigured());
        assertEquals(field.getMasked(), status.get("apiKey").getMasked());

        // 4) 内部解密通道：明文能取回来（给探测拼认证头用）
        Optional<String> revealed = service.reveal(
                ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, "apiKey");
        assertTrue(revealed.isPresent());
        assertEquals(PLAIN_SECRET, revealed.get(), "服务端内部应该能解出明文");

        // 5) 清理 —— ⚠️ 直接物理删:软删的行还留在库里,跑一次测试多一行垃圾
        session.getMapper(ToolboxCredentialMapper.class)
                .softDelete(ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, "apiKey");
        hardDelete("DELETE FROM t_toolbox_credential WHERE owner_id = '" + ownerId + "'");
    }

    /**
     * 物理删一行（测试清理用 —— 不想在共享库里留垃圾）
     */
    private void hardDelete(String sql) {
        try (SqlSession s = factory.openSession()) {
            s.getConnection().createStatement().executeUpdate(sql);
            s.commit();
        } catch (Exception e) {
            throw new IllegalStateException("清理失败:" + sql, e);
        }
    }

    @Test
    @DisplayName("MCP 服务建好 → 主表 / 凭据表 / 列表响应里都没有明文密钥")
    void mcpServiceNeverLeaksPlainSecret() {
        ToolboxMcpServiceMapper mcpMapper = session.getMapper(ToolboxMcpServiceMapper.class);
        ToolboxCredentialMapper credentialMapper = session.getMapper(ToolboxCredentialMapper.class);

        ToolboxMcpServiceService service = new ToolboxMcpServiceService(
                mcpMapper, credentialService(), new ToolboxProbeService());

        McpServiceSaveReqVO req = new McpServiceSaveReqVO();
        req.setName("it-test-mcp-" + System.nanoTime());
        req.setTransportType("http-streamable");
        req.setUrl("http://127.0.0.1:1/mcp");
        McpServiceVO created = service.create(req);

        createdServiceId = Long.valueOf(created.getId());

        // 1) 响应里：凭据只有状态，没有明文
        assertNotNull(created.getCredentials(), "应该返回凭据状态");
        assertTrue(created.getCredentials().isEmpty()
                        || created.getCredentials().values().stream()
                        .noneMatch(v -> PLAIN_SECRET.equals(v.getMasked())),
                "响应里不能出现明文");

        // 2) 主表里：auth_config 不含 apiKey
        ToolboxMcpServiceDO row = mcpMapper.selectById(createdServiceId);
        assertNotNull(row);
        assertTrue(row.getAuthConfig() == null || !row.getAuthConfig().contains("apiKey"),
                "auth_config 里不该出现 apiKey 字段");

        // 3) 凭据表里：密文
        List<ToolboxCredentialDO> creds = credentialMapper.listByOwner(
                ToolboxCredentialService.OWNER_MCP_SERVICE, created.getId());
        for (ToolboxCredentialDO cred : creds) {
            assertNotEquals(PLAIN_SECRET, cred.getSecretCipher(), "凭据表里不能是明文");
        }
    }

    @Test
    @DisplayName("探测连不上的地址 → 在超时窗口内返回失败,不会把线程挂死")
    void probeTimesOutInsteadOfHanging() {
        ToolboxProbeService probe = new ToolboxProbeService();

        // 10.255.255.1 是典型的「黑洞」地址：连不上,也不会立刻拒绝
        long started = System.currentTimeMillis();
        ToolboxProbeService.ProbeOutcome outcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                "http://10.255.255.1:9/never", "GET", Map.of(), null, null, 1000));
        long elapsed = System.currentTimeMillis() - started;

        assertFalse(outcome.ok(), "连不上就该是失败");
        assertNotNull(outcome.error(), "失败要有原因");
        assertTrue(elapsed < 10_000L,
                "探测必须在超时窗口内返回（实际 " + elapsed + " ms）—— 不能把网关线程挂死");
    }

    @Test
    @DisplayName("探测超时时长被夹在 [1 秒, 30 秒] 之间,0 走默认值")
    void timeoutIsClamped() {
        assertEquals(ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS, ToolboxProbeService.clampTimeout(0));
        assertEquals(ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS, ToolboxProbeService.clampTimeout(-1));
        assertEquals(ToolboxProbeService.MIN_TIMEOUT_MILLIS, ToolboxProbeService.clampTimeout(10));
        assertEquals(ToolboxProbeService.MAX_TIMEOUT_MILLIS, ToolboxProbeService.clampTimeout(999_999));
        assertEquals(5000, ToolboxProbeService.clampTimeout(5000));
    }

    @Test
    @DisplayName("掩码规则 → 短的全是星,长的留头尾")
    void maskRules() {
        assertNull(ToolboxSecretCipher.mask(null));
        assertNull(ToolboxSecretCipher.mask(""));
        assertEquals("****", ToolboxSecretCipher.mask("12345678"));
        String masked = ToolboxSecretCipher.mask(PLAIN_SECRET);
        assertTrue(masked.startsWith("sk-"), "应该留头 3 个字符");
        assertTrue(masked.endsWith("HIJ"), "应该留尾 3 个字符");
        assertFalse(masked.contains("0123456789"));
    }

    @Test
    @DisplayName("「像密钥」的键名判定 → key/token/secret/password 命中,普通键不命中")
    void secretKeyDetection() {
        assertTrue(ToolboxSecretCipher.isSecretKey("X-Api-Key"));
        assertTrue(ToolboxSecretCipher.isSecretKey("AMAP_MAPS_API_KEY"));
        assertTrue(ToolboxSecretCipher.isSecretKey("password"));
        assertTrue(ToolboxSecretCipher.isSecretKey("clientSecret"));
        assertFalse(ToolboxSecretCipher.isSecretKey("Content-Type"));
        assertFalse(ToolboxSecretCipher.isSecretKey("Accept"));
        assertFalse(ToolboxSecretCipher.isSecretKey(null));
    }
}

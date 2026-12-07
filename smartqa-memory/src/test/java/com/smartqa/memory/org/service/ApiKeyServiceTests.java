package com.smartqa.memory.org.service;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.memory.domain.dos.ApiKeyDO;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.mapper.ApiKeyMapper;
import com.smartqa.memory.domain.mapper.AuditLogMapper;
import com.smartqa.memory.domain.mapper.MemberMapper;
import com.smartqa.memory.domain.mapper.TenantMapper;
import com.smartqa.memory.model.vo.org.*;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ApiKeyService} 的集成测试 —— 连的是<b>真 PostgreSQL</b>(pg_chat)。
 *
 * <p>验的是这条能力最要紧的三件事:
 * <ol>
 *   <li><b>明文只在签发那一次返回</b>;</li>
 *   <li><b>库里只有哈希</b>,没有明文;</li>
 *   <li><b>列表只给掩码</b>,吊销之后这把密钥再也校验不过。</li>
 * </ol>
 *
 * <p>⚠️ 测试数据用 {@code it-test-} 前缀,每个用例结束都硬删掉,不污染库里的存量数据。
 *
 * <p>⚠️ <b>必须显式传 {@code -Dpostgres.url} 指向 pg_chat</b>:
 * {@code MybatisTestSupport} 默认连的是 {@code robot} 库,里面没有这些新表。
 */
class ApiKeyServiceTests {

    private static SqlSessionFactory factory;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                ApiKeyMapper.class, AuditLogMapper.class, TenantMapper.class, MemberMapper.class);
    }

    /**
     * 身份现在只从 {@link AuthContext} 取,请求体里的 operatorUserId 不再作数。
     *
     * <p>⚠️ 签发密钥现在有作用域门禁(tenant 要当前空间 admin / platform 要至少一个空间的 admin),
     * 所以操作者必须先有一条 admin 成员身份 —— 否则这些用例会全 20069。
     */
    @BeforeEach
    void login() throws Exception {
        AuthContext.set(new AuthPrincipal("it-test-operator", "it-test-operator", "it-test-operator",
                "jti-it", Instant.now(), Instant.now().plusSeconds(3600), false));
        try (SqlSession session = factory.openSession()) {
            try (Statement st = session.getConnection().createStatement()) {
                st.executeUpdate("""
                        INSERT INTO t_member
                               (tenant_id, user_id, username, email, role, status, joined_at,
                                deleted, create_time, update_time)
                        SELECT id, 'it-test-operator', 'it-test-operator', 'op@example.com',
                               'admin', 'active', now(), false, now(), now()
                          FROM t_tenant WHERE deleted = false ORDER BY id LIMIT 1
                        """);
            }
            session.commit();
        }
    }

    @AfterEach
    void logout() {
        AuthContext.clear();
    }

    @AfterEach
    void cleanUp() throws Exception {
        try (SqlSession session = factory.openSession()) {
            try (Statement st = session.getConnection().createStatement()) {
                st.executeUpdate("DELETE FROM t_api_key WHERE name LIKE 'it-test-%'");
                st.executeUpdate("DELETE FROM t_audit_log WHERE request_path LIKE '%/v1/api-keys/%'");
                st.executeUpdate("DELETE FROM t_member WHERE user_id = 'it-test-operator'");
            }
            session.commit();
        }
    }

    /**
     * 用真 Mapper 搭 service(不起 Spring 上下文,事务由测试自己 commit)。
     */
    private ApiKeyService service(SqlSession session) {
        AuditLogService audit = new AuditLogService(session.getMapper(AuditLogMapper.class));
        TenantService tenantService = new TenantService(
                session.getMapper(TenantMapper.class),
                session.getMapper(MemberMapper.class),
                audit);
        return new ApiKeyService(session.getMapper(ApiKeyMapper.class), tenantService, audit);
    }

    private ApiKeyCreateReqVO createReq(String name) {
        ApiKeyCreateReqVO req = new ApiKeyCreateReqVO();
        req.setName(name);
        req.setFullAccess(Boolean.FALSE);
        req.setCapabilities(List.of("retrieve", "chat"));
        req.setKnowledgeBaseIds(List.of("kb-it-1"));
        req.setOperatorUserId("it-test-operator");
        return req;
    }

    @Test
    @DisplayName("签发密钥 → 明文只在响应里,库里存的是哈希不是明文")
    void issueStoresOnlyHash() {
        String name = "it-test-key-" + UUID.randomUUID();
        try (SqlSession session = factory.openSession()) {
            ApiKeyService service = service(session);

            ApiKeyCreatedVO created = service.create(createReq(name));
            session.commit();

            assertNotNull(created.getId(), "应该拿到密钥 ID");
            assertNotNull(created.getToken(), "签发那一次必须返回明文");
            assertTrue(created.getToken().startsWith("sk-"), "密钥应该带 sk- 前缀");
            // 32 字节熵 → Base64URL 43 位,加上前缀至少 46 个字符
            assertTrue(created.getToken().length() >= 46,
                    "密钥长度不足,熵可能不达标: " + created.getToken().length());

            ApiKeyDO row = session.getMapper(ApiKeyMapper.class).selectById(created.getId());
            assertNotNull(row, "密钥应该落库了");
            assertNotEquals(created.getToken(), row.getKeyHash(), "库里绝不能是明文!");
            assertEquals(SecureTokenUtil.sha256Hex(created.getToken()), row.getKeyHash(),
                    "库里存的是明文的 SHA-256");
            assertFalse(row.getKeyHash().contains(created.getToken()));
            assertEquals("retrieve", row.getCapabilities().contains("retrieve") ? "retrieve" : null,
                    "能力清单要落库");
        }
    }

    @Test
    @DisplayName("列表 → 只给掩码,永远不是明文")
    void listReturnsMaskOnly() {
        String name = "it-test-key-" + UUID.randomUUID();
        try (SqlSession session = factory.openSession()) {
            ApiKeyService service = service(session);
            ApiKeyCreatedVO created = service.create(createReq(name));
            session.commit();

            ApiKeyListReqVO listReq = new ApiKeyListReqVO();
            List<ApiKeyVO> list = service.list(listReq);

            ApiKeyVO vo = list.stream()
                    .filter(item -> item.getId().equals(created.getId()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("列表里应该能看到刚签发的密钥"));

            assertNotEquals(created.getToken(), vo.getApiKey(), "列表绝不能返回明文!");
            assertTrue(vo.getApiKey().contains("…"), "应该是掩码(前 4 + 省略号 + 后 4): " + vo.getApiKey());
            assertTrue(vo.getApiKey().startsWith("sk-"), "掩码要保留 sk- 前缀方便辨认");
            assertFalse(vo.getApiKey().contains(created.getToken()));
        }
    }

    @Test
    @DisplayName("吊销 → 这把密钥再也校验不过,列表里也消失")
    void revokeBlocksVerification() {
        String name = "it-test-key-" + UUID.randomUUID();
        try (SqlSession session = factory.openSession()) {
            ApiKeyService service = service(session);
            ApiKeyCreatedVO created = service.create(createReq(name));
            session.commit();

            assertTrue(service.verify(created.getToken()).isPresent(), "刚签发的密钥应该能校验通过");

            ApiKeyIdReqVO revokeReq = new ApiKeyIdReqVO();
            revokeReq.setId(created.getId());
            revokeReq.setOperatorUserId("it-test-operator");
            assertTrue(service.revoke(revokeReq));
            session.commit();

            assertTrue(service.verify(created.getToken()).isEmpty(), "吊销后不该再校验通过");

            ApiKeyListReqVO listReq = new ApiKeyListReqVO();
            boolean stillListed = service.list(listReq).stream()
                    .anyMatch(item -> item.getId().equals(created.getId()));
            assertFalse(stillListed, "吊销后不该再出现在列表里");
        }
    }

    @Test
    @DisplayName("审计日志 → 绝不记录明文密钥")
    void auditNeverStoresPlaintextKey() {
        String name = "it-test-key-" + UUID.randomUUID();
        try (SqlSession session = factory.openSession()) {
            ApiKeyService service = service(session);
            ApiKeyCreatedVO created = service.create(createReq(name));
            session.commit();

            List<AuditLogDO> logs = session.getMapper(AuditLogMapper.class)
                    .listAuditLogs(null, null, OrgConstants.ACTION_APIKEY_CREATE, null, null, 50);
            assertFalse(logs.isEmpty(), "签发密钥应该留一条审计");

            AuditLogDO log = logs.get(0);
            assertEquals(OrgConstants.OUTCOME_SUCCESS, log.getOutcome());
            assertFalse(log.getDetails().contains(created.getToken()),
                    "审计里绝不能出现明文密钥: " + log.getDetails());
            assertTrue(log.getDetails().contains("apiKeyId"), "审计里应该记密钥 ID");
        }
    }

    @Test
    @DisplayName("脱敏 → 明文密钥 / token / 密码 一律打码")
    void sanitizeMasksSecrets() {
        AuditLogService audit = new AuditLogService(null);

        String sanitized = audit.sanitize("{\"token\":\"sk-abcdefghijk\",\"name\":\"n\",\"password\":\"p\"}");
        assertFalse(sanitized.contains("sk-abcdefghijk"), "token 要打码");
        assertFalse(sanitized.contains("\"p\""), "password 要打码");
        assertTrue(sanitized.contains("***"));
        assertTrue(sanitized.contains("n"), "普通字段要留着");

        // 嵌套结构也要脱敏
        String nested = audit.sanitize("{\"outer\":{\"apiKey\":\"sk-zzzzzzzz\"}}");
        assertFalse(nested.contains("sk-zzzzzzzz"));

        // 值像凭据(不是靠键名)也要打码
        String byValue = audit.sanitize("{\"whatever\":\"sk-qqqqqqqq\"}");
        assertFalse(byValue.contains("sk-qqqqqqqq"));

        // 空输入不炸
        assertEquals("{}", audit.sanitize(null));
        assertEquals("{}", audit.sanitize(""));
    }
}

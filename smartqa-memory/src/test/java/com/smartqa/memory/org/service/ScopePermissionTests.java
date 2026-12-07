package com.smartqa.memory.org.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.domain.dos.MemberDO;
import com.smartqa.memory.domain.dos.TenantDO;
import com.smartqa.memory.domain.mapper.ApiKeyMapper;
import com.smartqa.memory.domain.mapper.MemberMapper;
import com.smartqa.memory.domain.mapper.TenantMapper;
import com.smartqa.memory.domain.mapper.UserSettingMapper;
import com.smartqa.memory.model.vo.org.ApiKeyCreateReqVO;
import com.smartqa.memory.model.vo.org.SettingsUpdateReqVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 设置作用域 + API 密钥作用域的<b>归属门禁</b>纯单测(不连库、不起 Spring)。
 *
 * <p>钉住本轮裁决补的三条:
 * <ol>
 *   <li>{@code /v1/settings} 的 {@code scopeType=user} 只能读 / 改<b>自己</b>的,否则 20069;</li>
 *   <li>{@code scopeType=tenant} 必须是该空间成员,否则 20069;</li>
 *   <li>{@code POST /v1/api-keys/create}:tenant 作用域要当前空间 admin,
 *       platform 作用域要<b>至少是某个空间</b>的 admin —— 否则 20069。</li>
 * </ol>
 */
class ScopePermissionTests {

    private static final Long TENANT_1 = 1L;
    private static final Long TENANT_2 = 2L;

    private FakeStore store;
    private TenantService tenantService;
    private UserSettingService userSettingService;
    private ApiKeyService apiKeyService;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        store.addTenant(TENANT_1);
        store.addTenant(TENANT_2);
        AuditLogService audit = new AuditLogService(null);
        tenantService = new TenantService(tenantMapper(), memberMapper(), audit);
        userSettingService = new UserSettingService(userSettingMapper(), tenantService, audit);
        apiKeyService = new ApiKeyService(apiKeyMapper(), tenantService, audit);
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    // ────────────── 设置作用域 ──────────────

    @Test
    @DisplayName("settings:user 作用域读别人的 scopeId → 20069")
    void settingsUserScopeRejectsOtherUser() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        BizException ex = assertThrows(BizException.class,
                () -> userSettingService.getSettings("user", "someone-else"));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("settings:user 作用域写别人的 scopeId → 20069")
    void settingsSaveUserScopeRejectsOtherUser() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        SettingsUpdateReqVO req = new SettingsUpdateReqVO();
        req.setScopeType("user");
        req.setScopeId("someone-else");
        req.setSettings(Map.of("k", "v"));

        BizException ex = assertThrows(BizException.class, () -> userSettingService.saveSettings(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("settings:user 作用域读自己的 → 放行(正向对照)")
    void settingsUserScopeAllowsSelf() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        assertTrue(userSettingService.getSettings("user", "me").isEmpty());
        // 不传 scopeId 也落自己
        assertTrue(userSettingService.getSettings("user", null).isEmpty());
    }

    @Test
    @DisplayName("settings:tenant 作用域不是该空间成员 → 20069")
    void settingsTenantScopeRequiresMembership() {
        store.addMember(TENANT_2, "me", OrgConstants.ROLE_ADMIN); // 只在空间 2
        loginAs("me");

        BizException ex = assertThrows(BizException.class,
                () -> userSettingService.getSettings("tenant", String.valueOf(TENANT_1)));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("settings:tenant 作用域 scopeId 不是数字 → 20069(不能当成 system 放过去)")
    void settingsTenantScopeRejectsGarbageId() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        BizException ex = assertThrows(BizException.class,
                () -> userSettingService.getSettings("tenant", "not-a-number"));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("settings:system 作用域登录即可(正向对照)")
    void settingsSystemScopeAllowed() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        assertTrue(userSettingService.getSettings(null, null).isEmpty());
    }

    // ────────────── API 密钥作用域 ──────────────

    @Test
    @DisplayName("apikey:tenant 作用域,当前空间只是 viewer → 20069")
    void apiKeyTenantScopeRequiresAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        loginAs("me");

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.create(createReq("tenant")));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("apikey:platform 作用域,不是任何空间的 admin → 20069")
    void apiKeyPlatformScopeRequiresSomeTenantAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        loginAs("me");

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.create(createReq("platform")));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("apikey:没有任何成员身份 → 20069(不能靠兜底混过去)")
    void apiKeyStrangerRejected() {
        loginAs("stranger");

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.create(createReq("platform")));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("apikey:tenant 作用域,当前空间 admin → 放行(正向对照)")
    void apiKeyTenantScopeAllowsAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        assertTrue(apiKeyService.create(createReq("tenant")).getToken() != null);
    }

    @Test
    @DisplayName("apikey:platform 作用域,是某个空间的 admin → 放行(临时口径)")
    void apiKeyPlatformScopeAllowsSomeTenantAdmin() {
        store.addMember(TENANT_2, "me", OrgConstants.ROLE_ADMIN);
        loginAs("me");

        assertTrue(apiKeyService.create(createReq("platform")).getToken() != null);
    }

    // ────────────── 密钥的 update / revoke / list ──────────────

    @Test
    @DisplayName("apikey:list 不是任何空间的 admin → 空列表(不是全部密钥)")
    void apiKeyListEmptyForNonAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        store.addKey(1L, OrgConstants.KEY_SCOPE_TENANT, "someone");
        store.addKey(2L, OrgConstants.KEY_SCOPE_PLATFORM, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyListReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyListReqVO();
        assertTrue(apiKeyService.list(req).isEmpty(), "非 admin 不该看到任何密钥");
    }

    @Test
    @DisplayName("apikey:list 是某个空间的 admin → 能看到(正向对照)")
    void apiKeyListAllowedForAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_ADMIN);
        store.addKey(1L, OrgConstants.KEY_SCOPE_TENANT, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyListReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyListReqVO();
        assertEquals(1, apiKeyService.list(req).size());
    }

    @Test
    @DisplayName("apikey:update 别人的密钥,自己不是 admin → 20069")
    void apiKeyUpdateRequiresPermission() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        store.addKey(1L, OrgConstants.KEY_SCOPE_TENANT, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyUpdateReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyUpdateReqVO();
        req.setId(1L);
        req.setName("renamed");

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.update(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("apikey:revoke 别人的密钥,自己不是 admin → 20069(密钥还在)")
    void apiKeyRevokeRequiresPermission() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        store.addKey(1L, OrgConstants.KEY_SCOPE_TENANT, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyIdReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyIdReqVO();
        req.setId(1L);

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.revoke(req));
        assertEquals("20069", ex.getErrorCode());
        assertTrue(store.keys.containsKey(1L), "密钥不该被吊销");
    }

    @Test
    @DisplayName("apikey:revoke 平台级密钥,自己只是 viewer → 20069")
    void apiKeyRevokePlatformKeyRequiresSomeTenantAdmin() {
        store.addMember(TENANT_1, "me", OrgConstants.ROLE_VIEWER);
        store.addKey(1L, OrgConstants.KEY_SCOPE_PLATFORM, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyIdReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyIdReqVO();
        req.setId(1L);

        BizException ex = assertThrows(BizException.class, () -> apiKeyService.revoke(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("apikey:revoke 平台级密钥,是某个空间的 admin → 放行(临时口径)")
    void apiKeyRevokePlatformKeyAllowedForSomeTenantAdmin() {
        store.addMember(TENANT_2, "me", OrgConstants.ROLE_ADMIN);
        store.addKey(1L, OrgConstants.KEY_SCOPE_PLATFORM, "someone");
        loginAs("me");

        com.smartqa.memory.model.vo.org.ApiKeyIdReqVO req =
                new com.smartqa.memory.model.vo.org.ApiKeyIdReqVO();
        req.setId(1L);

        assertTrue(apiKeyService.revoke(req));
    }

    private ApiKeyCreateReqVO createReq(String scopeType) {
        ApiKeyCreateReqVO req = new ApiKeyCreateReqVO();
        req.setName("it-test-key");
        req.setScopeType(scopeType);
        req.setFullAccess(Boolean.FALSE);
        req.setCapabilities(List.of("retrieve"));
        req.setKnowledgeBaseIds(List.of());
        return req;
    }

    // ────────────── 脚手架 ──────────────

    private void loginAs(String userId) {
        AuthContext.set(new AuthPrincipal(userId, userId, userId, "jti-" + userId,
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    private MemberMapper memberMapper() {
        return (MemberMapper) Proxy.newProxyInstance(
                MemberMapper.class.getClassLoader(),
                new Class<?>[]{MemberMapper.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "selectByTenantAndUser" -> store.find((Long) args[0], (String) args[1]);
                    case "selectFirstByUser" -> store.members.values().stream()
                            .filter(m -> Objects.equals(m.getUserId(), (String) args[0]))
                            .min(Comparator.comparing(MemberDO::getId)).orElse(null);
                    case "countActiveAdminMemberships" -> (int) store.members.values().stream()
                            .filter(m -> Objects.equals(m.getUserId(), (String) args[0])
                                    && OrgConstants.ROLE_ADMIN.equals(m.getRole())
                                    && OrgConstants.MEMBER_STATUS_ACTIVE.equals(m.getStatus()))
                            .count();
                    default -> defaultFor(method.getReturnType());
                });
    }

    private TenantMapper tenantMapper() {
        return (TenantMapper) Proxy.newProxyInstance(
                TenantMapper.class.getClassLoader(),
                new Class<?>[]{TenantMapper.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "selectById" -> store.tenants.get((Long) args[0]);
                    default -> defaultFor(method.getReturnType());
                });
    }

    private UserSettingMapper userSettingMapper() {
        return (UserSettingMapper) Proxy.newProxyInstance(
                UserSettingMapper.class.getClassLoader(),
                new Class<?>[]{UserSettingMapper.class},
                (proxy, method, args) -> defaultFor(method.getReturnType()));
    }

    private ApiKeyMapper apiKeyMapper() {
        return (ApiKeyMapper) Proxy.newProxyInstance(
                ApiKeyMapper.class.getClassLoader(),
                new Class<?>[]{ApiKeyMapper.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "insertApiKey" -> 1;
                    // create() 会再查一次拿自增 ID;返回 null 会让它抛「密钥签发失败」,所以给一行
                    case "selectByHash" -> com.smartqa.memory.domain.dos.ApiKeyDO.builder()
                            .id(1L).keyPrefix("sk-abcd").keyHash((String) args[0])
                            .createTime(Instant.now()).build();
                    case "selectById" -> store.keys.get((Long) args[0]);
                    case "listApiKeys" -> List.copyOf(store.keys.values());
                    case "updateApiKey" -> 1;
                    case "revokeById" -> {
                        store.keys.remove((Long) args[0]);
                        yield 1;
                    }
                    default -> defaultFor(method.getReturnType());
                });
    }

    private static Object defaultFor(Class<?> returnType) {
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (List.class.isAssignableFrom(returnType)) {
            return List.of();
        }
        return null;
    }

    private static final class FakeStore {
        final Map<Long, MemberDO> members = new ConcurrentHashMap<>();
        final Map<Long, TenantDO> tenants = new ConcurrentHashMap<>();
        final Map<Long, com.smartqa.memory.domain.dos.ApiKeyDO> keys = new ConcurrentHashMap<>();
        final AtomicInteger seq = new AtomicInteger(100);

        void addTenant(Long id) {
            tenants.put(id, TenantDO.builder().id(id).code("t" + id).name("空间" + id)
                    .status("active").ownerUserId("owner-" + id).build());
        }

        void addKey(Long id, String scopeType, String owner) {
            keys.put(id, com.smartqa.memory.domain.dos.ApiKeyDO.builder()
                    .id(id).scopeType(scopeType).name("k" + id).keyPrefix("sk-abcd")
                    .keyHash("hash" + id).ownerUserId(owner).createTime(Instant.now())
                    // ApiKeyVO.of 会拿这两个字段去 parseList,给 null 会炸
                    .knowledgeBaseIds("[]").capabilities("[]")
                    .build());
        }

        void addMember(Long tenantId, String userId, String role) {
            long id = seq.incrementAndGet();
            members.put(id, MemberDO.builder()
                    .id(id).tenantId(tenantId).userId(userId).username(userId)
                    .email(userId + "@example.com").role(role)
                    .status(OrgConstants.MEMBER_STATUS_ACTIVE)
                    .joinedAt(Instant.now())
                    .build());
        }

        MemberDO find(Long tenantId, String userId) {
            return members.values().stream()
                    .filter(m -> Objects.equals(m.getTenantId(), tenantId)
                            && Objects.equals(m.getUserId(), userId))
                    .findFirst().orElse(null);
        }
    }
}

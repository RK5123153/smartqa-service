package com.smartqa.memory.org.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.domain.dos.MemberDO;
import com.smartqa.memory.domain.dos.TenantDO;
import com.smartqa.memory.domain.mapper.MemberMapper;
import com.smartqa.memory.domain.mapper.TenantMapper;
import com.smartqa.memory.model.vo.org.MemberIdReqVO;
import com.smartqa.memory.model.vo.org.MemberInviteReqVO;
import com.smartqa.memory.model.vo.org.MemberListReqVO;
import com.smartqa.memory.model.vo.org.MemberRoleReqVO;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MemberService} 的<b>纯单测</b> —— 不连库、不起 Spring 上下文,mapper 用动态代理顶替。
 *
 * <p>钉住本轮最严重的三条安全不变量:
 * <ol>
 *   <li>非 admin 不能邀请 / 改角色 / 移除成员(20069);</li>
 *   <li><b>自我提权必须被拒</b>:在不属于自己(或自己不是 admin)的空间里
 *       {@code update-role {tenantId, userId:<自己>, role:"admin"}} → 20069;</li>
 *   <li>并发降级最后一个 admin 时,空间不能变成无 admin。</li>
 * </ol>
 *
 * <p>⚠️ 为什么必须用纯单测:TOCTOU 这条靠 curl 抽查测不出来 —— 单线程下
 * 「先 count 再写」永远是对的,只有并发才会暴露。
 */
class MemberServiceRoleGuardTests {

    private static final Long TENANT_1 = 1L;
    private static final Long TENANT_2 = 2L;

    private FakeStore store;
    private TenantService tenantService;
    private MemberService memberService;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        store.addTenant(TENANT_1);
        store.addTenant(TENANT_2);
        AuditLogService audit = new AuditLogService(null); // record() 内部吞异常,不需要真 mapper
        tenantService = new TenantService(tenantMapper(), memberMapper(), audit);
        memberService = new MemberService(memberMapper(), tenantService, audit);
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    // ────────────── 不变量 1:非 admin 不能动成员 ──────────────

    @Test
    @DisplayName("viewer 邀请成员 → 20069")
    void viewerCannotInvite() {
        store.addMember(TENANT_1, "viewer-1", OrgConstants.ROLE_VIEWER);
        loginAs("viewer-1");

        MemberInviteReqVO req = new MemberInviteReqVO();
        req.setTenantId(TENANT_1);
        req.setEmail("new@example.com");
        req.setRole(OrgConstants.ROLE_EDITOR);
        req.setOperatorUserId("admin-1"); // 冒充 admin —— 不能再作为身份依据

        BizException ex = assertThrows(BizException.class, () -> memberService.invite(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("viewer 改别人角色 → 20069")
    void viewerCannotUpdateRole() {
        store.addMember(TENANT_1, "viewer-1", OrgConstants.ROLE_VIEWER);
        store.addMember(TENANT_1, "someone", OrgConstants.ROLE_VIEWER);
        loginAs("viewer-1");

        MemberRoleReqVO req = new MemberRoleReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("someone");
        req.setRole(OrgConstants.ROLE_ADMIN);

        BizException ex = assertThrows(BizException.class, () -> memberService.updateRole(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("viewer 移除成员 → 20069")
    void viewerCannotRemoveMember() {
        store.addMember(TENANT_1, "viewer-1", OrgConstants.ROLE_VIEWER);
        store.addMember(TENANT_1, "someone", OrgConstants.ROLE_EDITOR);
        loginAs("viewer-1");

        MemberIdReqVO req = new MemberIdReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("someone");

        BizException ex = assertThrows(BizException.class, () -> memberService.delete(req));
        assertEquals("20069", ex.getErrorCode());
        assertNotNull(store.find(TENANT_1, "someone"), "成员不该被移除");
    }

    @Test
    @DisplayName("admin 邀请成员 → 成功(正向对照)")
    void adminCanInvite() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        loginAs("admin-1");

        MemberInviteReqVO req = new MemberInviteReqVO();
        req.setTenantId(TENANT_1);
        req.setEmail("new@example.com");
        req.setRole(OrgConstants.ROLE_EDITOR);

        assertNotNull(memberService.invite(req));
        assertNotNull(store.find(TENANT_1, MemberService.userIdOf("new@example.com")));
    }

    // ────────────── 不变量 2:自我提权必须被拒 ──────────────

    @Test
    @DisplayName("自我提权:在不属于我的空间里给自己发 admin → 20069")
    void selfPromotionInForeignTenantIsRejected() {
        store.addMember(TENANT_2, "attacker", OrgConstants.ROLE_ADMIN); // 只属于空间 2
        loginAs("attacker");

        MemberRoleReqVO req = new MemberRoleReqVO();
        req.setTenantId(TENANT_1);          // 别人的空间
        req.setUserId("attacker");          // 自己
        req.setRole(OrgConstants.ROLE_ADMIN);

        BizException ex = assertThrows(BizException.class, () -> memberService.updateRole(req));
        assertEquals("20069", ex.getErrorCode());
        assertNull(store.find(TENANT_1, "attacker"), "攻击者不该被写进空间 1");
    }

    @Test
    @DisplayName("自我提权:在自己空间里但只是 viewer,给自己发 admin → 20069")
    void selfPromotionAsViewerIsRejected() {
        store.addMember(TENANT_1, "attacker", OrgConstants.ROLE_VIEWER);
        loginAs("attacker");

        MemberRoleReqVO req = new MemberRoleReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("attacker");
        req.setRole(OrgConstants.ROLE_ADMIN);

        BizException ex = assertThrows(BizException.class, () -> memberService.updateRole(req));
        assertEquals("20069", ex.getErrorCode());
        assertEquals(OrgConstants.ROLE_VIEWER, store.find(TENANT_1, "attacker").getRole(),
                "角色不该被改");
    }

    @Test
    @DisplayName("没有任何成员身份 → 显式 tenantId 也被拒(不能退到「最老的空间」)")
    void strangerWithNoMembershipIsRejected() {
        loginAs("stranger");

        MemberIdReqVO req = new MemberIdReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("someone");

        BizException ex = assertThrows(BizException.class, () -> memberService.delete(req));
        assertEquals("20069", ex.getErrorCode());
    }

    /**
     * 上面几个写入口是被 {@code requireTenantAdmin} 拦住的;读入口没有角色门禁,
     * 只靠 {@code resolveCurrentTenant} 的成员校验 —— 所以单独钉一条。
     */
    @Test
    @DisplayName("成员列表:不是该空间成员 → 20069(读接口也必须卡成员身份)")
    void listRequiresMembership() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        store.addMember(TENANT_1, "someone", OrgConstants.ROLE_EDITOR);
        loginAs("stranger");

        MemberListReqVO req = new MemberListReqVO();
        req.setTenantId(TENANT_1);

        BizException ex = assertThrows(BizException.class, () -> memberService.list(req));
        assertEquals("20069", ex.getErrorCode());
    }

    @Test
    @DisplayName("空间信息:不是该空间成员 → 20069")
    void tenantInfoRequiresMembership() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        loginAs("stranger");

        BizException ex = assertThrows(BizException.class, () -> tenantService.info(TENANT_1));
        assertEquals("20069", ex.getErrorCode());
    }

    // ────────────── 退出:只能退自己 ──────────────

    @Test
    @DisplayName("leave 传别人的 userId → 20069")
    void leaveOnlySelf() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        store.addMember(TENANT_1, "other", OrgConstants.ROLE_EDITOR);
        loginAs("admin-1");

        MemberIdReqVO req = new MemberIdReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("other");

        BizException ex = assertThrows(BizException.class, () -> memberService.leave(req));
        assertEquals("20069", ex.getErrorCode());
        assertNotNull(store.find(TENANT_1, "other"), "别人不该被踢掉");
    }

    // ────────────── 不变量 3:并发降级最后一个 admin ──────────────

    @Test
    @DisplayName("降级最后一个 admin → 20067")
    void cannotDemoteLastAdmin() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        loginAs("admin-1");

        MemberRoleReqVO req = new MemberRoleReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("admin-1");
        req.setRole(OrgConstants.ROLE_VIEWER);

        BizException ex = assertThrows(BizException.class, () -> memberService.updateRole(req));
        assertEquals("20067", ex.getErrorCode());
    }

    @Test
    @DisplayName("两个 admin 并发互相降级 → 恰好一个成功,空间不会变成无 admin")
    void concurrentDemotionNeverLeavesTenantWithoutAdmin() throws Exception {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        store.addMember(TENANT_1, "admin-2", OrgConstants.ROLE_ADMIN);

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger lastOwnerRejected = new AtomicInteger();
        AtomicReference<Throwable> unexpected = new AtomicReference<>();

        Runnable demote = () -> {
            try {
                start.await();
                loginAs("admin-1");
                MemberRoleReqVO req = new MemberRoleReqVO();
                req.setTenantId(TENANT_1);
                req.setUserId(Thread.currentThread().getName());
                req.setRole(OrgConstants.ROLE_VIEWER);
                memberService.updateRole(req);
                succeeded.incrementAndGet();
            } catch (BizException e) {
                if ("20067".equals(e.getErrorCode())) {
                    lastOwnerRejected.incrementAndGet();
                } else {
                    unexpected.set(e);
                }
            } catch (Throwable t) {
                unexpected.set(t);
            } finally {
                // 真实系统里锁由事务提交/回滚释放;这里没有事务,手工放掉本线程持有的锁
                store.releaseHeld();
                AuthContext.clear();
            }
        };

        Thread t1 = new Thread(demote, "admin-1");
        Thread t2 = new Thread(demote, "admin-2");
        t1.start();
        t2.start();
        start.countDown();
        t1.join(TimeUnit.SECONDS.toMillis(10));
        t2.join(TimeUnit.SECONDS.toMillis(10));

        assertNull(unexpected.get(), "不该出现预期外的异常");
        assertEquals(1, succeeded.get(), "恰好一个降级成功");
        assertEquals(1, lastOwnerRejected.get(), "另一个必须被 20067 拦下");
        assertTrue(store.adminCount(TENANT_1) >= 1, "空间绝不能变成无 admin");
    }

    @Test
    @DisplayName("最后一个 admin 的判定必须走加锁查询,不能再用 countAdmins")
    void guardUsesLockingQueryNotPlainCount() {
        store.addMember(TENANT_1, "admin-1", OrgConstants.ROLE_ADMIN);
        store.addMember(TENANT_1, "admin-2", OrgConstants.ROLE_ADMIN);
        loginAs("admin-1");

        MemberRoleReqVO req = new MemberRoleReqVO();
        req.setTenantId(TENANT_1);
        req.setUserId("admin-2");
        req.setRole(OrgConstants.ROLE_VIEWER);
        memberService.updateRole(req);

        assertTrue(store.calls.contains("lockAdmins"), "必须先锁 admin 行");
        assertFalse(store.calls.contains("countAdmins"),
                "TOCTOU 修复后不许再走「先 count 再写」—— 那正是并发降级能成功的根因");
    }

    // ────────────── 测试脚手架 ──────────────

    private void loginAs(String userId) {
        AuthContext.set(new AuthPrincipal(userId, userId, userId, "jti-" + userId,
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    private static void assertNull(Object actual, String message) {
        org.junit.jupiter.api.Assertions.assertNull(actual, message);
    }

    private MemberMapper memberMapper() {
        return (MemberMapper) Proxy.newProxyInstance(
                MemberMapper.class.getClassLoader(),
                new Class<?>[]{MemberMapper.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    store.calls.add(name);
                    switch (name) {
                        case "selectByTenantAndUser": {
                            MemberDO found = store.find((Long) args[0], (String) args[1]);
                            return found == null ? null : copy(found);
                        }
                        case "selectFirstByUser": {
                            return store.members.values().stream()
                                    .filter(m -> Objects.equals(m.getUserId(), (String) args[0]))
                                    .min(Comparator.comparing(MemberDO::getId))
                                    .map(MemberServiceRoleGuardTests::copy)
                                    .orElse(null);
                        }
                        case "lockAdmins": {
                            Long tenantId = (Long) args[0];
                            store.lockFor(tenantId).lock(); // 对应 SQL 里的 FOR UPDATE
                            return store.members.values().stream()
                                    .filter(m -> Objects.equals(m.getTenantId(), tenantId)
                                            && OrgConstants.ROLE_ADMIN.equals(m.getRole()))
                                    .sorted(Comparator.comparing(MemberDO::getId))
                                    .map(MemberServiceRoleGuardTests::copy)
                                    .toList();
                        }
                        case "countAdmins": {
                            return store.adminCount((Long) args[0]);
                        }
                        case "updateMember": {
                            MemberDO m = (MemberDO) args[0];
                            store.members.put(m.getId(), copy(m));
                            store.releaseHeld();
                            return 1;
                        }
                        case "softDeleteByTenantAndUser": {
                            Long tenantId = (Long) args[0];
                            String userId = (String) args[1];
                            store.members.values().removeIf(m -> Objects.equals(m.getTenantId(), tenantId)
                                    && Objects.equals(m.getUserId(), userId));
                            store.releaseHeld();
                            return 1;
                        }
                        case "insertMember": {
                            MemberDO m = copy((MemberDO) args[0]);
                            m.setId((long) store.seq.incrementAndGet());
                            store.members.put(m.getId(), m);
                            return 1;
                        }
                        case "listByTenant":
                            return List.of();
                        case "countByTenant":
                            return 0L;
                        default:
                            return defaultFor(method.getReturnType());
                    }
                });
    }

    private TenantMapper tenantMapper() {
        return (TenantMapper) Proxy.newProxyInstance(
                TenantMapper.class.getClassLoader(),
                new Class<?>[]{TenantMapper.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "selectById" -> store.tenants.get((Long) args[0]);
                    case "selectFirstTenant" -> store.tenants.values().stream().findFirst().orElse(null);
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
        return null;
    }

    private static MemberDO copy(MemberDO src) {
        return MemberDO.builder()
                .id(src.getId())
                .tenantId(src.getTenantId())
                .userId(src.getUserId())
                .username(src.getUsername())
                .email(src.getEmail())
                .role(src.getRole())
                .status(src.getStatus())
                .invitedBy(src.getInvitedBy())
                .joinedAt(src.getJoinedAt())
                .build();
    }

    /** 内存版 t_member / t_tenant —— 用动态代理顶掉 MyBatis mapper,让测试不依赖库。 */
    private static final class FakeStore {
        final Map<Long, MemberDO> members = new ConcurrentHashMap<>();
        final Map<Long, TenantDO> tenants = new ConcurrentHashMap<>();
        final Map<Long, ReentrantLock> tenantLocks = new ConcurrentHashMap<>();
        final Set<String> calls = ConcurrentHashMap.newKeySet();
        final AtomicInteger seq = new AtomicInteger(100);

        void addTenant(Long id) {
            tenants.put(id, TenantDO.builder().id(id).code("t" + id).name("空间" + id)
                    .status("active").ownerUserId("owner-" + id).build());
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

        int adminCount(Long tenantId) {
            return (int) members.values().stream()
                    .filter(m -> Objects.equals(m.getTenantId(), tenantId)
                            && OrgConstants.ROLE_ADMIN.equals(m.getRole()))
                    .count();
        }

        ReentrantLock lockFor(Long tenantId) {
            return tenantLocks.computeIfAbsent(tenantId, k -> new ReentrantLock());
        }

        /** 真实系统里锁由事务提交/回滚释放;纯单测没有事务,由调用方在 finally 里放。 */
        void releaseHeld() {
            tenantLocks.values().stream()
                    .filter(ReentrantLock::isHeldByCurrentThread)
                    .forEach(ReentrantLock::unlock);
        }
    }
}

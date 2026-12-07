package com.smartqa.memory.org.service;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthContextInitializer;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.OrgRoleResolver;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.dos.OrganizationMemberDO;
import com.smartqa.memory.domain.mapper.*;
import com.smartqa.memory.model.vo.org.*;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link OrganizationService} 的集成测试 —— 连的是<b>真 PostgreSQL</b>(pg_chat)。
 *
 * <p>验的是:建组织 → 创建者自动是 admin → 邀请成员 → 改角色 → 移除成员,
 * 以及两条铁律(重名报 20062、动最后一个 admin 报 20067)和一条权限规则
 * (非 admin 改组织报 20069)。
 *
 * <p>⚠️ 测试数据用 {@code it-test-} 前缀,每个用例结束都硬删掉,不污染库里的存量数据。
 *
 * <p>⚠️ 身份现在<b>只从 {@link AuthContext} 取</b>,所以每个用例要用 {@link #loginAs} 切换身份;
 * 请求体里的 {@code operatorUserId} 保留字段但不再作数。
 */
class OrganizationServiceTests {

    private static SqlSessionFactory factory;

    /**
     * 本轮测试建出来的组织 ID(结束时硬删)。
     */
    private final List<String> createdOrgIds = new ArrayList<>();

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                OrganizationMapper.class,
                OrganizationMemberMapper.class,
                OrgJoinRequestMapper.class,
                OrgAgentShareMapper.class,
                TenantMapper.class,
                AuditLogMapper.class);
        installOrgRoleResolver();
    }

    /**
     * {@code requireOrgAdmin} 对非 owner 走 {@code AuthContext.requireOrgRole},而 common 是
     * <b>fail-closed</b> 的 —— 不装解析器的话任何角色校验都直接 20069,那样这条测试就成了
     * 「永远通过的空测试」。这里用真成员表装一个。
     */
    private static void installOrgRoleResolver() {
        OrgRoleResolver resolver = (userId, organizationId) -> {
            try (SqlSession session = factory.openSession()) {
                OrganizationMemberDO member = session.getMapper(OrganizationMemberMapper.class)
                        .selectByOrgAndUser(organizationId, userId);
                if (member == null || !OrgConstants.MEMBER_STATUS_ACTIVE.equals(member.getStatus())) {
                    return Optional.empty();
                }
                return Optional.ofNullable(member.getRole());
            }
        };
        new AuthContextInitializer(new ObjectProvider<OrgRoleResolver>() {
            @Override
            public OrgRoleResolver getObject() {
                return resolver;
            }

            @Override
            public OrgRoleResolver getObject(Object... args) {
                return resolver;
            }
        });
    }

    /** 切换当前请求身份 —— 相当于换了个 token。 */
    private static void loginAs(String userId) {
        AuthContext.set(new AuthPrincipal(userId, userId, userId, "jti-" + userId,
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    @AfterEach
    void cleanUp() throws Exception {
        AuthContext.clear();
        try (SqlSession session = factory.openSession()) {
            try (Statement st = session.getConnection().createStatement()) {
                for (String orgId : createdOrgIds) {
                    st.executeUpdate("DELETE FROM t_organization_member WHERE organization_id = '"
                            + orgId + "'::uuid");
                    st.executeUpdate("DELETE FROM t_org_join_request WHERE organization_id = '"
                            + orgId + "'::uuid");
                    st.executeUpdate("DELETE FROM t_org_agent_share WHERE organization_id = '"
                            + orgId + "'::uuid");
                    st.executeUpdate("DELETE FROM t_organization WHERE id = '" + orgId + "'::uuid");
                }
                st.executeUpdate("DELETE FROM t_audit_log WHERE actor_user_id LIKE 'it-test-%'");
            }
            session.commit();
        }
        createdOrgIds.clear();
    }

    private OrganizationService service(SqlSession session) {
        AuditLogService audit = new AuditLogService(session.getMapper(AuditLogMapper.class));
        return new OrganizationService(
                session.getMapper(OrganizationMapper.class),
                session.getMapper(OrganizationMemberMapper.class),
                session.getMapper(OrgJoinRequestMapper.class),
                session.getMapper(OrgAgentShareMapper.class),
                session.getMapper(TenantMapper.class),
                audit);
    }

    private OrgCreateReqVO createReq(String name) {
        OrgCreateReqVO req = new OrgCreateReqVO();
        req.setName(name);
        req.setDescription("it-test");
        req.setOperatorUserId("it-test-owner");
        return req;
    }

    private String newOrgName() {
        return "it-test-org-" + UUID.randomUUID();
    }

    @Test
    @DisplayName("建组织 → 创建者自动成为 admin 成员,详情里能看到")
    void createMakesOwnerAdmin() {
        String name = newOrgName();
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");

            OrganizationVO created = service.create(createReq(name));
            session.commit();
            createdOrgIds.add(created.getId());

            assertNotNull(created.getId());
            assertEquals(name, created.getName());
            assertEquals(Boolean.TRUE, created.getIsOwner(), "创建者就是 owner");
            assertEquals(OrgConstants.ROLE_ADMIN, created.getMyRole(), "创建者应该是 admin");
            assertEquals(1, created.getMemberCount(), "创建者应该在成员表里");

            OrgDetailReqVO detailReq = new OrgDetailReqVO();
            detailReq.setId(created.getId());
            OrganizationVO detail = service.detail(detailReq);
            assertEquals(created.getId(), detail.getId());
        }
    }

    @Test
    @DisplayName("建组织 → 名字重了报 20062")
    void duplicateNameRejected() {
        String name = newOrgName();
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(name));
            session.commit();
            createdOrgIds.add(created.getId());

            BizException ex = assertThrows(BizException.class, () -> service.create(createReq(name)));
            assertEquals("20062", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("查不存在的组织 → 报 20060")
    void unknownOrganizationIs20060() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrgDetailReqVO req = new OrgDetailReqVO();
            req.setId(UUID.randomUUID().toString());

            BizException ex = assertThrows(BizException.class, () -> service.detail(req));
            assertEquals("20060", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("非 admin 改组织 → 报 20069")
    void nonAdminCannotUpdate() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            // 换成组织外的陌生人 —— 走 requireOrgRole,不是 owner 兜底
            loginAs("it-test-stranger");
            OrgUpdateReqVO req = new OrgUpdateReqVO();
            req.setId(created.getId());
            req.setName("it-test-renamed");
            req.setOperatorUserId("it-test-owner"); // 冒充 owner,不该生效

            BizException ex = assertThrows(BizException.class, () -> service.update(req));
            assertEquals("20069", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("邀请成员 → 成员表多一行;角色非法报 20068")
    void inviteMemberAndValidateRole() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            OrgMemberInviteReqVO invite = new OrgMemberInviteReqVO();
            invite.setId(created.getId());
            invite.setUserId("it-test-editor");
            invite.setRole(OrgConstants.ROLE_EDITOR);
            assertTrue(service.inviteMember(invite));
            session.commit();

            OrgMemberListReqVO listReq = new OrgMemberListReqVO();
            listReq.setId(created.getId());
            PageResponse<OrganizationMemberVO> members = service.listMembers(listReq);
            assertEquals(2, members.getTotal(), "创建者 + 新成员");
            assertTrue(members.getData().stream()
                    .anyMatch(m -> "it-test-editor".equals(m.getUserId())
                            && OrgConstants.ROLE_EDITOR.equals(m.getRole())));

            // 角色非法
            OrgMemberInviteReqVO bad = new OrgMemberInviteReqVO();
            bad.setId(created.getId());
            bad.setUserId("it-test-bad");
            bad.setRole("superuser");
            BizException ex = assertThrows(BizException.class, () -> service.inviteMember(bad));
            assertEquals("20068", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("移除最后一个 admin → 报 20067")
    void cannotRemoveLastAdmin() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            OrgMemberDeleteReqVO req = new OrgMemberDeleteReqVO();
            req.setId(created.getId());
            req.setUserId("it-test-owner");

            BizException ex = assertThrows(BizException.class, () -> service.deleteMember(req));
            assertEquals("20067", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("降级最后一个 admin → 报 20067;有第二个 admin 就能降级")
    void cannotDemoteLastAdmin() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            // 先拉一个 admin 进来
            OrgMemberInviteReqVO invite = new OrgMemberInviteReqVO();
            invite.setId(created.getId());
            invite.setUserId("it-test-admin2");
            invite.setRole(OrgConstants.ROLE_ADMIN);
            service.inviteMember(invite);
            session.commit();

            // 现在有两个 admin —— 把其中一个降级是可以的
            OrgMemberRoleReqVO role = new OrgMemberRoleReqVO();
            role.setId(created.getId());
            role.setUserId("it-test-admin2");
            role.setRole(OrgConstants.ROLE_VIEWER);
            assertTrue(service.updateMemberRole(role));
            session.commit();

            // 只剩一个 admin 了 —— 再降级就该被拦下
            OrgMemberRoleReqVO lastOne = new OrgMemberRoleReqVO();
            lastOne.setId(created.getId());
            lastOne.setUserId("it-test-owner");
            lastOne.setRole(OrgConstants.ROLE_VIEWER);
            BizException ex = assertThrows(BizException.class, () -> service.updateMemberRole(lastOne));
            assertEquals("20067", ex.getErrorCode());
        }
    }

    @Test
    @DisplayName("需审批的组织 → 走邀请码只提交申请,审批通过才真的进成员表")
    void joinWithApproval() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");

            OrgCreateReqVO createReq = createReq(newOrgName());
            createReq.setRequireApproval(Boolean.TRUE);
            OrganizationVO created = service.create(createReq);
            session.commit();
            createdOrgIds.add(created.getId());

            // 生成邀请码
            OrgIdReqVO codeReq = new OrgIdReqVO();
            codeReq.setId(created.getId());
            String inviteCode = service.generateInviteCode(codeReq).getInviteCode();
            assertNotNull(inviteCode);
            session.commit();

            // 用邀请码加入 → 只提交申请
            loginAs("it-test-joiner");
            OrgJoinReqVO joinReq = new OrgJoinReqVO();
            joinReq.setInviteCode(inviteCode);
            service.join(joinReq);
            session.commit();

            // 申请列表里有一条待审
            loginAs("it-test-owner");
            OrgJoinRequestListReqVO listReq = new OrgJoinRequestListReqVO();
            listReq.setId(created.getId());
            listReq.setStatus(OrgConstants.REQUEST_STATUS_PENDING);
            PageResponse<JoinRequestVO> requests = service.listJoinRequests(listReq);
            assertEquals(1, requests.getTotal(), "应该有一条待审申请");
            JoinRequestVO request = requests.getData().get(0);
            assertEquals("it-test-joiner", request.getUserId());

            // 审批通过 → 真的进成员表
            OrgJoinRequestReviewReqVO review = new OrgJoinRequestReviewReqVO();
            review.setId(created.getId());
            review.setRequestId(request.getId());
            review.setApproved(Boolean.TRUE);
            review.setRole(OrgConstants.ROLE_EDITOR);
            assertTrue(service.reviewJoinRequest(review));
            session.commit();

            OrgMemberListReqVO memberList = new OrgMemberListReqVO();
            memberList.setId(created.getId());
            PageResponse<OrganizationMemberVO> members = service.listMembers(memberList);
            assertTrue(members.getData().stream()
                    .anyMatch(m -> "it-test-joiner".equals(m.getUserId())));
        }
    }

    @Test
    @DisplayName("建组织 → 留一条审计(action=org.create)")
    void createWritesAudit() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            List<AuditLogDO> logs = session.getMapper(AuditLogMapper.class)
                    .listAuditLogs(null, null, OrgConstants.ACTION_ORG_CREATE, null, "it-test-owner", 50);
            assertFalse(logs.isEmpty(), "建组织应该留审计");
            assertEquals(OrgConstants.OUTCOME_SUCCESS, logs.get(0).getOutcome());
            assertEquals(created.getId(), logs.get(0).getScopeId());
        }
    }

    @Test
    @DisplayName("组织列表 → scope=mine 只列我参与的")
    void listScopedByMine() {
        try (SqlSession session = factory.openSession()) {
            OrganizationService service = service(session);
            loginAs("it-test-owner");
            OrganizationVO created = service.create(createReq(newOrgName()));
            session.commit();
            createdOrgIds.add(created.getId());

            OrgListReqVO req = new OrgListReqVO();
            req.setScope("mine");
            var page = service.list(req);
            assertTrue(page.getData().stream().anyMatch(o -> created.getId().equals(o.getId())));

            loginAs("it-test-stranger");
            OrgListReqVO otherScope = new OrgListReqVO();
            otherScope.setScope("mine");
            var otherPage = service.list(otherScope);
            assertFalse(otherPage.getData().stream().anyMatch(o -> created.getId().equals(o.getId())),
                    "不是成员的组织不该出现在「我参与的」里");
        }
    }
}

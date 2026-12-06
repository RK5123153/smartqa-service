package com.smartqa.memory.org.service;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.memory.domain.dos.*;
import com.smartqa.memory.domain.mapper.*;
import com.smartqa.memory.model.vo.org.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 组织服务 —— 组织 / 组织成员 / 加入申请 / 智能体共享。
 *
 * <p>模型:<b>组织 → 空间 → 成员(用户)</b>。组织成员的角色只有三档
 * ({@code admin} / {@code editor} / {@code viewer})。
 *
 * <p>🔴 <b>本类不做鉴权</b>:整个后端目前<b>没有鉴权层</b>(没有 Spring Security、
 * 没有全局拦截器 —— 加上去会破坏既有所有接口)。这里实现的是「能力与数据模型」:
 * 「你是不是这个组织的 admin」这种判定逻辑<b>是有的</b>,但「你是谁」由调用方通过
 * {@code operatorUserId} 显式传进来(没传就用 {@link OrgConstants#DEFAULT_OPERATOR} 兜底)。
 * 真正的鉴权留待后续 —— 届时这个字段应该改成从会话里取,而不是从请求体里读。
 */
@Slf4j
@Service
public class OrganizationService {

    /**
     * 搜索结果默认条数
     */
    private static final int DEFAULT_SEARCH_LIMIT = 20;

    /**
     * 搜索结果上限
     */
    private static final int MAX_SEARCH_LIMIT = 100;

    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper orgMemberMapper;
    private final OrgJoinRequestMapper joinRequestMapper;
    private final OrgAgentShareMapper agentShareMapper;
    private final TenantMapper tenantMapper;
    private final AuditLogService auditLogService;

    public OrganizationService(OrganizationMapper organizationMapper,
                               OrganizationMemberMapper orgMemberMapper,
                               OrgJoinRequestMapper joinRequestMapper,
                               OrgAgentShareMapper agentShareMapper,
                               TenantMapper tenantMapper,
                               AuditLogService auditLogService) {
        this.organizationMapper = organizationMapper;
        this.orgMemberMapper = orgMemberMapper;
        this.joinRequestMapper = joinRequestMapper;
        this.agentShareMapper = agentShareMapper;
        this.tenantMapper = tenantMapper;
        this.auditLogService = auditLogService;
    }

    // ══════════════════════════════════════════════════════════
    // 组织本体
    // ══════════════════════════════════════════════════════════

    /**
     * 组织列表(D-1)。
     *
     * @param scope all / mine / shared
     */
    public OrganizationPageResponse list(OrgListReqVO req) {
        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        // ⚠️ offset 用 long:(current-1)*size 在 int 里会溢出成负数
        long offset = (long) (current - 1) * size;

        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        String scope = (req.getScope() == null ? "all" : req.getScope().trim().toLowerCase(Locale.ROOT));
        boolean mine = "mine".equals(scope);
        boolean shared = "shared".equals(scope);

        List<OrganizationDO> rows = organizationMapper.listOrganizations(
                operator, req.getKeyword(), mine, shared, size, offset);
        long total = organizationMapper.countOrganizations(operator, req.getKeyword(), mine, shared);

        List<OrganizationVO> data = rows.stream().map(org -> toVO(org, operator)).toList();
        return OrganizationPageResponse.ofPage(data, total, current, size);
    }

    /**
     * 组织详情(D-2)。
     */
    public OrganizationVO detail(OrgDetailReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        return toVO(org, operator);
    }

    /**
     * 新建组织(D-3)。
     *
     * <p>创建者自动成为这个组织的 {@code admin} 成员(否则谁也管不了它)。
     */
    public OrganizationVO create(OrgCreateReqVO req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new BizException(ResponseCodeEnum.ORG_NAME_EMPTY);
        }
        String name = req.getName().trim();
        if (organizationMapper.countByName(name, null) > 0) {
            throw new BizException(ResponseCodeEnum.ORG_NAME_DUPLICATED);
        }
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());

        String id = UUID.randomUUID().toString();
        int validityDays = req.getInviteCodeValidityDays() == null
                ? OrgConstants.DEFAULT_INVITE_CODE_VALIDITY_DAYS
                : req.getInviteCodeValidityDays();
        int memberLimit = req.getMemberLimit() == null
                ? OrgConstants.DEFAULT_MEMBER_LIMIT
                : req.getMemberLimit();

        OrganizationDO org = OrganizationDO.builder()
                .id(id)
                .code(SecureTokenUtil.newOrganizationCode(id))
                .name(name)
                .description(req.getDescription())
                .avatar(req.getAvatar())
                .ownerUserId(operator)
                .inviteCodeValidityDays(validityDays)
                .requireApproval(req.getRequireApproval() == null ? Boolean.FALSE : req.getRequireApproval())
                .searchable(req.getSearchable() == null ? Boolean.TRUE : req.getSearchable())
                .memberLimit(memberLimit)
                .build();
        organizationMapper.insertOrganization(org);

        // 创建者自动进成员表当 admin
        orgMemberMapper.insertOrgMember(OrganizationMemberDO.builder()
                .organizationId(id)
                .userId(operator)
                .role(OrgConstants.ROLE_ADMIN)
                .status(OrgConstants.MEMBER_STATUS_ACTIVE)
                .joinedAt(Instant.now())
                .build());

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_CREATE)
                .scopeType("organization")
                .scopeId(id)
                .targetType("organization")
                .targetId(id)
                .requestPath("/v13/org/create")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("name", name)))
                .build());

        return toVO(requireOrganization(id), operator);
    }

    /**
     * 更新组织(D-4)—— 只有 admin 能改。
     */
    public OrganizationVO update(OrgUpdateReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        if (req.getName() != null && !req.getName().isBlank()) {
            String name = req.getName().trim();
            if (organizationMapper.countByName(name, org.getId()) > 0) {
                throw new BizException(ResponseCodeEnum.ORG_NAME_DUPLICATED);
            }
            org.setName(name);
        }
        org.setDescription(req.getDescription());
        org.setAvatar(req.getAvatar());
        org.setInviteCodeValidityDays(req.getInviteCodeValidityDays());
        org.setMemberLimit(req.getMemberLimit());
        org.setRequireApproval(req.getRequireApproval());
        org.setSearchable(req.getSearchable());
        organizationMapper.updateOrganization(org);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_UPDATE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .requestPath("/v13/org/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());

        return toVO(requireOrganization(org.getId()), operator);
    }

    /**
     * 删除组织(D-5)。
     *
     * <p>规则:<b>只有 owner 能删</b>;组织下<b>还有别的成员</b>就删不掉(20063)。
     */
    public boolean delete(OrgIdReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        if (!operator.equals(org.getOwnerUserId())) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(), "只有组织创建者能删除这个组织");
        }

        // 除了 owner 之外还有别的成员 → 不让删
        long total = orgMemberMapper.countByOrg(org.getId());
        boolean ownerIsMember = orgMemberMapper.selectByOrgAndUser(org.getId(), org.getOwnerUserId()) != null;
        long others = total - (ownerIsMember ? 1 : 0);
        if (others > 0) {
            throw new BizException(ResponseCodeEnum.ORG_CANT_DELETE);
        }

        organizationMapper.softDeleteById(org.getId());
        if (ownerIsMember) {
            orgMemberMapper.softDeleteByOrgAndUser(org.getId(), org.getOwnerUserId());
        }

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_DELETE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .requestPath("/v13/org/delete")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    /**
     * 重新生成邀请码(D-15)—— 只有 admin 能生成。
     */
    public InviteCodeVO generateInviteCode(OrgIdReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        int validityDays = org.getInviteCodeValidityDays() == null
                ? OrgConstants.DEFAULT_INVITE_CODE_VALIDITY_DAYS
                : org.getInviteCodeValidityDays();
        String code = SecureTokenUtil.newInviteCode();
        Instant expiresAt = validityDays > 0 ? Instant.now().plus(validityDays, ChronoUnit.DAYS) : null;

        OrganizationDO patch = OrganizationDO.builder()
                .id(org.getId())
                .inviteCode(code)
                .inviteCodeExpiresAt(expiresAt)
                .inviteCodeValidityDays(validityDays)
                .build();
        organizationMapper.updateInviteCode(patch);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_INVITE_CODE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .requestPath("/v13/org/invite-code")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());

        return InviteCodeVO.builder().inviteCode(code).build();
    }

    /**
     * 用邀请码预览组织(D-14)。
     */
    public OrganizationPreviewVO preview(OrgPreviewReqVO req) {
        if (req.getInviteCode() == null || req.getInviteCode().isBlank()) {
            throw new BizException(ResponseCodeEnum.ORG_INVITE_CODE_INVALID);
        }
        OrganizationDO org = findByInviteCode(req.getInviteCode());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        boolean alreadyMember = isMember(org.getId(), operator);
        return OrganizationPreviewVO.of(org, alreadyMember);
    }

    /**
     * 搜索可加入的组织(D-13)。
     */
    public PageResponse<SearchableOrganizationVO> search(OrgSearchReqVO req) {
        int limit = (req.getLimit() == null || req.getLimit() < 1)
                ? DEFAULT_SEARCH_LIMIT
                : Math.min(req.getLimit(), MAX_SEARCH_LIMIT);
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());

        List<OrganizationDO> rows = organizationMapper.searchOrganizations(req.getQ(), limit);
        List<SearchableOrganizationVO> data = rows.stream()
                .map(org -> SearchableOrganizationVO.of(org, isMember(org.getId(), operator)))
                .toList();
        return PageResponse.of(data, data.size(), 1, limit);
    }

    // ══════════════════════════════════════════════════════════
    // 组织成员
    // ══════════════════════════════════════════════════════════

    /**
     * 组织成员列表(D-6)—— 非成员看不到名单(20069)。
     */
    public PageResponse<OrganizationMemberVO> listMembers(OrgMemberListReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgMember(org, operator);

        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        long offset = (long) (current - 1) * size;

        List<OrganizationMemberDO> rows = orgMemberMapper.listByOrg(org.getId(), size, offset);
        long total = orgMemberMapper.countByOrg(org.getId());

        List<OrganizationMemberVO> data = rows.stream().map(OrganizationMemberVO::of).toList();
        return PageResponse.of(data, total, current, size);
    }

    /**
     * 邀请成员进组织(D-7)—— 只有 admin 能邀。
     *
     * <p>已经是成员的话<b>不报错</b>,而是把角色/空间更新掉(幂等邀请)。
     */
    public boolean inviteMember(OrgMemberInviteReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);
        requireValidRole(req.getRole());

        OrganizationMemberDO existing = orgMemberMapper.selectByOrgAndUser(org.getId(), req.getUserId());
        if (existing == null) {
            orgMemberMapper.insertOrgMember(OrganizationMemberDO.builder()
                    .organizationId(org.getId())
                    .tenantId(req.getTenantId())
                    .userId(req.getUserId())
                    .role(req.getRole().trim().toLowerCase(Locale.ROOT))
                    .status(OrgConstants.MEMBER_STATUS_ACTIVE)
                    .joinedAt(Instant.now())
                    .build());
            // ⚠️ 再查一次拿自增 ID:@Insert 不会把主键回填到实体上
            orgMemberMapper.selectByOrgAndUser(org.getId(), req.getUserId());
        } else {
            existing.setRole(req.getRole().trim().toLowerCase(Locale.ROOT));
            existing.setTenantId(req.getTenantId());
            orgMemberMapper.updateOrgMember(existing);
        }

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_MEMBER_INVITE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization_member")
                .targetUserId(req.getUserId())
                .requestPath("/v13/org/member/invite")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("role", req.getRole())))
                .build());
        return true;
    }

    /**
     * 改组织成员角色(D-8)。
     *
     * <p>铁律:<b>不能把最后一个 admin 降级</b>(20067)。
     */
    public boolean updateMemberRole(OrgMemberRoleReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);
        requireValidRole(req.getRole());

        OrganizationMemberDO member = findOrgMember(org.getId(), req.getUserId(), req.getTenantId());
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        String newRole = req.getRole().trim().toLowerCase(Locale.ROOT);
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole()) && !OrgConstants.ROLE_ADMIN.equals(newRole)) {
            guardNotLastAdmin(org.getId(), member.getUserId());
        }
        member.setRole(newRole);
        orgMemberMapper.updateOrgMember(member);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_MEMBER_UPDATE_ROLE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization_member")
                .targetId(String.valueOf(member.getId()))
                .targetUserId(member.getUserId())
                .requestPath("/v13/org/member/update-role")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("role", newRole)))
                .build());
        return true;
    }

    /**
     * 移除组织成员(D-9)。
     *
     * <p>铁律:<b>不能移除最后一个 admin</b>(20067)。
     */
    public boolean deleteMember(OrgMemberDeleteReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        OrganizationMemberDO member = findOrgMember(org.getId(), req.getUserId(), req.getTenantId());
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole())) {
            guardNotLastAdmin(org.getId(), member.getUserId());
        }
        orgMemberMapper.softDeleteByOrgAndUser(org.getId(), member.getUserId());

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_MEMBER_DELETE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization_member")
                .targetId(String.valueOf(member.getId()))
                .targetUserId(member.getUserId())
                .requestPath("/v13/org/member/delete")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    // ══════════════════════════════════════════════════════════
    // 加入 / 退出 / 申请
    // ══════════════════════════════════════════════════════════

    /**
     * 用邀请码加入组织(D-10)。
     *
     * <p>组织开了「需审批」的话,这一步只是<b>提交申请</b>,不直接进成员表。
     */
    public OrganizationVO join(OrgJoinReqVO req) {
        if (req.getInviteCode() == null || req.getInviteCode().isBlank()) {
            throw new BizException(ResponseCodeEnum.ORG_INVITE_CODE_INVALID);
        }
        OrganizationDO org = findByInviteCode(req.getInviteCode());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        return joinInternal(org, operator, null, null);
    }

    /**
     * 按组织 ID 申请加入(D-11)。
     */
    public OrganizationVO joinById(OrgJoinByIdReqVO req) {
        OrganizationDO org = requireOrganization(req.getOrganizationId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        if (req.getRole() != null && !req.getRole().isBlank()) {
            requireValidRole(req.getRole());
        }
        return joinInternal(org, operator, req.getRole(), req.getMessage());
    }

    /**
     * 加入组织的公共逻辑 —— 已是成员 / 需审批 / 直接加入,三条分支。
     */
    private OrganizationVO joinInternal(OrganizationDO org, String operator, String role, String message) {
        if (isMember(org.getId(), operator)) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_ALREADY_JOINED);
        }
        // 成员上限(0 = 不限)
        int limit = org.getMemberLimit() == null ? 0 : org.getMemberLimit();
        if (limit > 0 && orgMemberMapper.countByOrg(org.getId()) >= limit) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(), "这个组织的成员名额已满");
        }

        String targetRole = (role == null || role.isBlank())
                ? OrgConstants.ROLE_VIEWER
                : role.trim().toLowerCase(Locale.ROOT);

        if (Boolean.TRUE.equals(org.getRequireApproval())) {
            submitJoinRequest(org.getId(), operator, OrgConstants.REQUEST_TYPE_JOIN,
                    null, targetRole, message);
            auditLogService.record(AuditLogDO.builder()
                    .actorUserId(operator)
                    .action(OrgConstants.ACTION_ORG_JOIN_REQUEST)
                    .scopeType("organization")
                    .scopeId(org.getId())
                    .targetType("organization")
                    .targetId(org.getId())
                    .targetUserId(operator)
                    .requestPath("/v13/org/join")
                    .requestMethod("POST")
                    .outcome(OrgConstants.OUTCOME_ACCEPTED)
                    .details("{}")
                    .build());
            return toVO(org, operator);
        }

        orgMemberMapper.insertOrgMember(OrganizationMemberDO.builder()
                .organizationId(org.getId())
                .userId(operator)
                .role(targetRole)
                .status(OrgConstants.MEMBER_STATUS_ACTIVE)
                .joinedAt(Instant.now())
                .build());
        // ⚠️ 再查一次拿自增 ID:@Insert 不会把主键回填到实体上
        orgMemberMapper.selectByOrgAndUser(org.getId(), operator);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(targetRole)
                .action(OrgConstants.ACTION_ORG_JOIN)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .targetUserId(operator)
                .requestPath("/v13/org/join")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("role", targetRole)))
                .build());
        return toVO(requireOrganization(org.getId()), operator);
    }

    /**
     * 退出组织(D-12)。
     *
     * <p>铁律:<b>最后一个 admin 不能退出</b>(20067);组织创建者不能退出(要退得先删组织)。
     */
    public boolean leave(OrgIdReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());

        if (operator.equals(org.getOwnerUserId())) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(),
                    "组织创建者不能直接退出,请先删除组织");
        }
        OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(org.getId(), operator);
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole())) {
            guardNotLastAdmin(org.getId(), operator);
        }
        orgMemberMapper.softDeleteByOrgAndUser(org.getId(), operator);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(member.getRole())
                .action(OrgConstants.ACTION_ORG_LEAVE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .targetUserId(operator)
                .requestPath("/v13/org/leave")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    /**
     * 加入申请列表(D-16)—— 只有 admin 能看。
     */
    public PageResponse<JoinRequestVO> listJoinRequests(OrgJoinRequestListReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        long offset = (long) (current - 1) * size;

        String status = (req.getStatus() == null || req.getStatus().isBlank())
                ? null
                : req.getStatus().trim().toLowerCase(Locale.ROOT);

        List<OrgJoinRequestDO> rows = joinRequestMapper.listByOrg(org.getId(), status, size, offset);
        long total = joinRequestMapper.countByOrg(org.getId(), status);

        List<JoinRequestVO> data = rows.stream().map(JoinRequestVO::of).toList();
        return PageResponse.of(data, total, current, size);
    }

    /**
     * 审批加入申请(D-17)—— 通过就真的把人加进成员表。
     */
    public boolean reviewJoinRequest(OrgJoinRequestReviewReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        OrgJoinRequestDO request = joinRequestMapper.selectById(req.getRequestId());
        if (request == null || !org.getId().equals(request.getOrganizationId())) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND.getErrorCode(), "找不到这条加入申请");
        }
        String approvedRole = (req.getRole() == null || req.getRole().isBlank())
                ? request.getRequestedRole()
                : req.getRole();
        if (req.getApproved() != null && req.getApproved()) {
            requireValidRole(approvedRole);
        }

        boolean approved = Boolean.TRUE.equals(req.getApproved());
        OrgJoinRequestDO patch = OrgJoinRequestDO.builder()
                .id(request.getId())
                .status(approved ? OrgConstants.REQUEST_STATUS_APPROVED : OrgConstants.REQUEST_STATUS_REJECTED)
                .reviewedAt(Instant.now())
                .reviewedBy(operator)
                .message(req.getMessage())
                .build();
        joinRequestMapper.reviewJoinRequest(patch);

        if (approved) {
            String role = approvedRole.trim().toLowerCase(Locale.ROOT);
            OrganizationMemberDO existing =
                    orgMemberMapper.selectByOrgAndUser(org.getId(), request.getUserId());
            if (existing == null) {
                orgMemberMapper.insertOrgMember(OrganizationMemberDO.builder()
                        .organizationId(org.getId())
                        .userId(request.getUserId())
                        .username(request.getUsername())
                        .email(request.getEmail())
                        .role(role)
                        .status(OrgConstants.MEMBER_STATUS_ACTIVE)
                        .joinedAt(Instant.now())
                        .build());
                // ⚠️ 再查一次拿自增 ID:@Insert 不会把主键回填到实体上
                orgMemberMapper.selectByOrgAndUser(org.getId(), request.getUserId());
            } else {
                existing.setRole(role);
                orgMemberMapper.updateOrgMember(existing);
            }
        }

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_ORG_JOIN_REQUEST_REVIEW)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("join_request")
                .targetId(request.getId())
                .targetUserId(request.getUserId())
                .requestPath("/v13/org/join-request/review")
                .requestMethod("POST")
                .outcome(approved ? OrgConstants.OUTCOME_SUCCESS : OrgConstants.OUTCOME_CANCELED)
                .details(JsonUtil.toJsonString(java.util.Map.of("approved", approved)))
                .build());
        return true;
    }

    /**
     * 申请升级角色(D-18)—— 走的是同一张申请表({@code request_type = upgrade})。
     */
    public boolean requestUpgrade(OrgRequestUpgradeReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireValidRole(req.getRequestedRole());
        requireOrgMember(org, operator);

        OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(org.getId(), operator);
        String prevRole = member == null ? null : member.getRole();
        submitJoinRequest(org.getId(), operator, OrgConstants.REQUEST_TYPE_UPGRADE,
                prevRole, req.getRequestedRole().trim().toLowerCase(Locale.ROOT), req.getMessage());

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(prevRole)
                .action(OrgConstants.ACTION_ORG_REQUEST_UPGRADE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("organization")
                .targetId(org.getId())
                .targetUserId(operator)
                .requestPath("/v13/org/request-upgrade")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_ACCEPTED)
                .details(JsonUtil.toJsonString(java.util.Map.of("requestedRole", req.getRequestedRole())))
                .build());
        return true;
    }

    /**
     * 提交一条申请(join / upgrade 共用一张表)。
     */
    private void submitJoinRequest(String organizationId,
                                   String userId,
                                   String requestType,
                                   String prevRole,
                                   String requestedRole,
                                   String message) {
        OrgJoinRequestDO pending = joinRequestMapper.selectPending(organizationId, userId, requestType);
        if (pending != null) {
            // 已经有待审的申请了,刷新一下内容就行(不重复插)
            OrgJoinRequestDO patch = OrgJoinRequestDO.builder()
                    .id(pending.getId())
                    .status(OrgConstants.REQUEST_STATUS_PENDING)
                    .requestedRole(requestedRole)
                    .message(message)
                    .build();
            joinRequestMapper.reviewJoinRequest(patch);
            return;
        }
        joinRequestMapper.insertJoinRequest(OrgJoinRequestDO.builder()
                .id(UUID.randomUUID().toString())
                .organizationId(organizationId)
                .userId(userId)
                .requestType(requestType)
                .prevRole(prevRole)
                .requestedRole(requestedRole)
                .status(OrgConstants.REQUEST_STATUS_PENDING)
                .message(message)
                .build());
    }

    // ══════════════════════════════════════════════════════════
    // 智能体共享
    // ══════════════════════════════════════════════════════════

    /**
     * 组织共享的智能体列表(D-20 / A-14,同一个接口)。
     */
    public PageResponse<AgentShareVO> listAgentShares(AgentShareListReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgMember(org, operator);

        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        long offset = (long) (current - 1) * size;

        List<OrgAgentShareDO> rows = agentShareMapper.listByOrg(org.getId(), size, offset);
        long total = agentShareMapper.countByOrg(org.getId());

        String myRole = myRoleOf(org, operator);
        List<AgentShareVO> data = rows.stream()
                .map(share -> AgentShareVO.of(share, org.getName(), myRole, share.getPermission()))
                .toList();
        return PageResponse.of(data, total, current, size);
    }

    /**
     * 把智能体共享到组织(A-15)。
     *
     * <p>⚠️ {@code agent_id} 是<b>不透明字符串</b>:智能体住在 smartqa-catalog 服务里,
     * 本服务不 import 别的模块(ArchUnit + Maven 双重限制),所以<b>不校验它存不存在</b>,
     * 只在组织内查重。
     */
    public AgentShareVO createAgentShare(AgentShareCreateReqVO req) {
        OrganizationDO org = requireOrganization(req.getOrganizationId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);
        requireValidRole(req.getPermission());

        String agentId = String.valueOf(req.getId());
        if (agentShareMapper.selectByOrgAndAgent(org.getId(), agentId) != null) {
            throw new BizException(ResponseCodeEnum.AGENT_SHARE_DUPLICATED);
        }

        List<String> scopeKb = req.getScopeKb() == null ? List.of() : req.getScopeKb();
        List<String> scopeMcp = req.getScopeMcp() == null ? List.of() : req.getScopeMcp();

        OrgAgentShareDO share = OrgAgentShareDO.builder()
                .id(UUID.randomUUID().toString())
                .organizationId(org.getId())
                .agentId(agentId)
                .agentName(req.getAgentName())
                .agentAvatar(req.getAgentAvatar())
                .permission(req.getPermission().trim().toLowerCase(Locale.ROOT))
                .sharedByUserId(operator)
                .scopeKb(JsonUtil.toJsonString(scopeKb))
                .scopeKbCount(scopeKb.size())
                .scopeWebSearch(Boolean.TRUE.equals(req.getScopeWebSearch()))
                .scopeMcp(JsonUtil.toJsonString(scopeMcp))
                .scopeMcpCount(scopeMcp.size())
                .build();
        agentShareMapper.insertAgentShare(share);
        // ⚠️ 再查一次:create_time 是数据库默认值,插完才有
        OrgAgentShareDO inserted = agentShareMapper.selectById(share.getId());
        if (inserted != null) {
            share = inserted;
        }

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_AGENT_SHARE_CREATE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("agent")
                .targetId(agentId)
                .requestPath("/v13/org/agent-share/create")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of(
                        "agentId", agentId, "permission", share.getPermission())))
                .build());

        return AgentShareVO.of(share, org.getName(), OrgConstants.ROLE_ADMIN, share.getPermission());
    }

    /**
     * 取消组织的智能体共享(A-16)。
     */
    public boolean deleteAgentShare(AgentShareDeleteReqVO req) {
        OrgAgentShareDO share = agentShareMapper.selectById(req.getShareId());
        if (share == null) {
            throw new BizException(ResponseCodeEnum.AGENT_SHARE_NOT_FOUND);
        }
        OrganizationDO org = requireOrganization(share.getOrganizationId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgAdmin(org, operator);

        agentShareMapper.softDeleteById(share.getId());

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .actorRole(OrgConstants.ROLE_ADMIN)
                .action(OrgConstants.ACTION_AGENT_SHARE_DELETE)
                .scopeType("organization")
                .scopeId(org.getId())
                .targetType("agent")
                .targetId(share.getId())
                .requestPath("/v13/org/agent-share/delete")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("agentId", share.getAgentId())))
                .build());
        return true;
    }

    /**
     * 搜索可邀请的空间(D-21)。
     */
    public List<TenantInviteCandidateVO> searchTenants(OrgTenantSearchReqVO req) {
        OrganizationDO org = requireOrganization(req.getId());
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        requireOrgMember(org, operator);

        int limit = (req.getLimit() == null || req.getLimit() < 1)
                ? DEFAULT_SEARCH_LIMIT
                : Math.min(req.getLimit(), MAX_SEARCH_LIMIT);
        return tenantMapper.searchTenants(req.getQ(), limit).stream()
                .map(TenantInviteCandidateVO::of)
                .toList();
    }

    // ══════════════════════════════════════════════════════════
    // 内部工具
    // ══════════════════════════════════════════════════════════

    /**
     * 取一个存在的组织,取不到就抛 20060。
     */
    public OrganizationDO requireOrganization(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND);
        }
        // ⚠️ id 列是 uuid,SQL 里写的是 CAST(#{id} AS uuid):传一个不是 UUID 的字符串
        //    (前端把别的字段当 id 传了、或者 id 被截断),PostgreSQL 会抛
        //    「invalid input syntax for type uuid」。那是 DataAccessException,兜底 handler
        //    只认 ErrorResponse / BizException,于是回 500「服务器内部错误」——
        //    用户看到的是「服务端坏了」,实际是这个 id 根本不可能存在。
        //    这里先把住格式:格式不对就是「查不到这个组织」(20060),和 id 合法但查不到同一个结果。
        if (!isUuid(id)) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND);
        }
        OrganizationDO org = organizationMapper.selectById(id);
        if (org == null) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND);
        }
        return org;
    }

    /**
     * 是不是一个格式合法的 UUID。
     *
     * <p>⚠️ 不用 {@code UUID.fromString}:它对 {@code "1-1-1-1-1"} 这种短横线分段形式是宽容的
     * (能解析出来),而 PostgreSQL 的 uuid 类型只认 8-4-4-4-12 的标准形式 —— 宽容了反而漏判。
     */
    private static boolean isUuid(String value) {
        return value != null && value.trim().matches(
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    }

    /**
     * 按邀请码取组织 —— 无效 / 过期都报 20064。
     */
    private OrganizationDO findByInviteCode(String inviteCode) {
        OrganizationDO org = organizationMapper.selectByInviteCode(inviteCode.trim());
        if (org == null) {
            throw new BizException(ResponseCodeEnum.ORG_INVITE_CODE_INVALID);
        }
        Instant expiresAt = org.getInviteCodeExpiresAt();
        if (expiresAt != null && expiresAt.isBefore(Instant.now())) {
            throw new BizException(ResponseCodeEnum.ORG_INVITE_CODE_INVALID);
        }
        return org;
    }

    /**
     * 我是不是这个组织的成员(owner 也算)。
     */
    public boolean isMember(String organizationId, String userId) {
        if (organizationId == null || userId == null) {
            return false;
        }
        if (orgMemberMapper.selectByOrgAndUser(organizationId, userId) != null) {
            return true;
        }
        OrganizationDO org = organizationMapper.selectById(organizationId);
        return org != null && userId.equals(org.getOwnerUserId());
    }

    /**
     * 我在这个组织里的角色(不是成员时为 null)。
     */
    public String myRoleOf(OrganizationDO org, String operator) {
        if (org == null || operator == null) {
            return null;
        }
        OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(org.getId(), operator);
        if (member != null) {
            return member.getRole();
        }
        if (operator.equals(org.getOwnerUserId())) {
            return OrgConstants.ROLE_ADMIN;
        }
        return null;
    }

    /**
     * 必须是组织 admin —— 否则 20069。
     */
    private void requireOrgAdmin(OrganizationDO org, String operator) {
        OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(org.getId(), operator);
        if (member != null) {
            if (!OrgConstants.ROLE_ADMIN.equals(member.getRole())) {
                throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
            }
            return;
        }
        if (operator.equals(org.getOwnerUserId())) {
            return;
        }
        throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
    }

    /**
     * 必须是组织成员 —— 否则 20069。
     */
    private void requireOrgMember(OrganizationDO org, String operator) {
        if (isMember(org.getId(), operator)) {
            return;
        }
        throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
    }

    /**
     * 「不能移除最后一个 admin」的铁律。
     */
    private void guardNotLastAdmin(String organizationId, String userId) {
        int admins = orgMemberMapper.countAdmins(organizationId);
        if (admins <= 1) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_LAST_OWNER);
        }
    }

    /**
     * 找一个组织成员 —— 先按 userId,再按 tenantId。
     */
    private OrganizationMemberDO findOrgMember(String organizationId, String userId, Long tenantId) {
        if (userId != null && !userId.isBlank()) {
            OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(organizationId, userId);
            if (member != null) {
                return member;
            }
        }
        if (tenantId != null) {
            List<OrganizationMemberDO> members = orgMemberMapper.listByOrgAndTenant(organizationId, tenantId);
            if (!members.isEmpty()) {
                return members.get(0);
            }
        }
        return null;
    }

    /**
     * 角色不合法就抛 20068。
     */
    private void requireValidRole(String role) {
        if (!OrgConstants.isValidRole(role)) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID);
        }
    }

    /**
     * DO → VO(顺带算「我的角色」「是不是我创建的」「有没有待审升级」)。
     */
    private OrganizationVO toVO(OrganizationDO org, String operator) {
        String myRole = myRoleOf(org, operator);
        boolean isOwner = operator != null && operator.equals(org.getOwnerUserId());
        boolean hasPendingUpgrade = false;
        if (myRole != null) {
            OrgJoinRequestDO pending =
                    joinRequestMapper.selectPending(org.getId(), operator, OrgConstants.REQUEST_TYPE_UPGRADE);
            hasPendingUpgrade = pending != null;
        }
        return OrganizationVO.of(org, myRole, isOwner, hasPendingUpgrade);
    }
}

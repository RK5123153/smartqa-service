package com.smartqa.memory.org.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.dos.MemberDO;
import com.smartqa.memory.domain.mapper.MemberMapper;
import com.smartqa.memory.model.vo.org.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 空间成员服务 —— 设置中心「成员管理」分区(E-3 ~ E-7)。
 *
 * <p>⚠️ <b>没有用户目录</b>(库里没有 users 表),所以「按邮箱邀请」里的被邀请人
 * 身份是<b>由邮箱派生</b>的:{@code user_id = "u_" + sha256(email) 前 12 位} ——
 * 同一个邮箱永远对应同一个人。
 *
 * <p>🔴 <b>身份一律从 {@link AuthContext} 取</b>,不再读请求体里的 {@code operatorUserId};
 * 改角色 / 移除成员 / 邀请都要<b>该空间的 admin</b>,退出只能退自己。
 */
@Slf4j
@Service
public class MemberService {

    private final MemberMapper memberMapper;
    private final TenantService tenantService;
    private final AuditLogService auditLogService;

    public MemberService(MemberMapper memberMapper,
                         TenantService tenantService,
                         AuditLogService auditLogService) {
        this.memberMapper = memberMapper;
        this.tenantService = tenantService;
        this.auditLogService = auditLogService;
    }

    /**
     * 邮箱 → 用户 ID(没有用户目录时的稳定派生规则)。
     */
    public static String userIdOf(String email) {
        return "u_" + SecureTokenUtil.sha256Hex(email.trim().toLowerCase(Locale.ROOT)).substring(0, 12);
    }

    /**
     * 空间成员列表(E-3)。
     */
    public PageResponse<TenantMemberVO> list(MemberListReqVO req) {
        String operator = AuthContext.requireUserId();
        // resolveCurrentTenantId 已经校验了成员身份(显式 tenantId 也会卡)
        Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());

        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        long offset = (long) (current - 1) * size;

        List<MemberDO> rows = memberMapper.listByTenant(tenantId, req.getQ(), size, offset);
        long total = memberMapper.countByTenant(tenantId, req.getQ());

        List<TenantMemberVO> data = rows.stream().map(TenantMemberVO::of).toList();
        return PageResponse.of(data, total, current, size);
    }

    /**
     * 邀请成员进空间(E-4)—— 要 admin。
     *
     * <p>已经在空间里了 → 20066(别重复邀请)。
     */
    @Transactional
    public TenantMemberVO invite(MemberInviteReqVO req) {
        String operator = AuthContext.requireUserId();
        Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());
        tenantService.requireTenantAdmin(tenantId, operator);

        if (!OrgConstants.isValidRole(req.getRole())) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID);
        }
        String email = req.getEmail().trim().toLowerCase(Locale.ROOT);
        String userId = userIdOf(email);

        if (memberMapper.selectByTenantAndUser(tenantId, userId) != null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_ALREADY_JOINED);
        }

        MemberDO member = MemberDO.builder()
                .tenantId(tenantId)
                .userId(userId)
                .username(email)
                .email(email)
                .role(req.getRole().trim().toLowerCase(Locale.ROOT))
                .status(OrgConstants.MEMBER_STATUS_INVITED)
                .invitedBy(operator)
                .joinedAt(Instant.now())
                .build();
        memberMapper.insertMember(member);

        // ⚠️ 再查一次拿自增 ID:@Insert 不会把主键回填到实体上
        MemberDO inserted = memberMapper.selectByTenantAndUser(tenantId, userId);
        if (inserted != null) {
            member = inserted;
        }

        auditLogService.record(AuditLogDO.builder()
                .tenantId(tenantId)
                .actorUserId(operator)
                .action(OrgConstants.ACTION_MEMBER_INVITE)
                .scopeType("tenant")
                .scopeId(String.valueOf(tenantId))
                .targetType("member")
                .targetUserId(userId)
                .requestPath("/v1/members/invite")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("role", member.getRole())))
                .build());

        return TenantMemberVO.of(member);
    }

    /**
     * 改成员角色(E-5)—— 要 admin。
     *
     * <p>铁律:<b>不能把最后一个 admin 降级</b>(20067)。
     */
    @Transactional
    public boolean updateRole(MemberRoleReqVO req) {
        String operator = AuthContext.requireUserId();
        Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());
        tenantService.requireTenantAdmin(tenantId, operator);

        if (!OrgConstants.isValidRole(req.getRole())) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID);
        }

        MemberDO member = memberMapper.selectByTenantAndUser(tenantId, req.getUserId());
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        String newRole = req.getRole().trim().toLowerCase(Locale.ROOT);
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole()) && !OrgConstants.ROLE_ADMIN.equals(newRole)) {
            guardNotLastAdmin(tenantId);
        }
        member.setRole(newRole);
        memberMapper.updateMember(member);

        auditLogService.record(AuditLogDO.builder()
                .tenantId(tenantId)
                .actorUserId(operator)
                .action(OrgConstants.ACTION_MEMBER_UPDATE_ROLE)
                .scopeType("tenant")
                .scopeId(String.valueOf(tenantId))
                .targetType("member")
                .targetId(String.valueOf(member.getId()))
                .targetUserId(member.getUserId())
                .requestPath("/v1/members/update-role")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("role", newRole)))
                .build());
        return true;
    }

    /**
     * 移除成员(E-6)—— 要 admin。
     *
     * <p>铁律:<b>不能移除最后一个 admin</b>(20067)。
     */
    @Transactional
    public boolean delete(MemberIdReqVO req) {
        String operator = AuthContext.requireUserId();
        Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());
        tenantService.requireTenantAdmin(tenantId, operator);

        MemberDO member = memberMapper.selectByTenantAndUser(tenantId, req.getUserId());
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole())) {
            guardNotLastAdmin(tenantId);
        }
        memberMapper.softDeleteByTenantAndUser(tenantId, req.getUserId());

        auditLogService.record(AuditLogDO.builder()
                .tenantId(tenantId)
                .actorUserId(operator)
                .action(OrgConstants.ACTION_MEMBER_DELETE)
                .scopeType("tenant")
                .scopeId(String.valueOf(tenantId))
                .targetType("member")
                .targetId(String.valueOf(member.getId()))
                .targetUserId(member.getUserId())
                .requestPath("/v1/members/delete")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    /**
     * 本人退出空间(E-7)—— <b>只能退自己</b>。
     *
     * <p>铁律:<b>最后一个 admin 不能退出</b>(20067)。移除别人走 {@link #delete}(那个要 admin)。
     */
    @Transactional
    public boolean leave(MemberIdReqVO req) {
        String operator = AuthContext.requireUserId();
        Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());

        String userId = (req.getUserId() == null || req.getUserId().isBlank())
                ? operator
                : req.getUserId();
        if (!operator.equals(userId)) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }

        MemberDO member = memberMapper.selectByTenantAndUser(tenantId, userId);
        if (member == null) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_NOT_FOUND);
        }
        if (OrgConstants.ROLE_ADMIN.equals(member.getRole())) {
            guardNotLastAdmin(tenantId);
        }
        memberMapper.softDeleteByTenantAndUser(tenantId, userId);

        auditLogService.record(AuditLogDO.builder()
                .tenantId(tenantId)
                .actorUserId(operator)
                .action(OrgConstants.ACTION_MEMBER_LEAVE)
                .scopeType("tenant")
                .scopeId(String.valueOf(tenantId))
                .targetType("member")
                .targetId(String.valueOf(member.getId()))
                .targetUserId(userId)
                .requestPath("/v1/members/leave")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    /**
     * 「不能移除最后一个 admin」的铁律。
     *
     * <p>⚠️ <b>并发闸门</b>:先 {@code FOR UPDATE} 锁住该空间全部 admin 行再数,锁要持有到
     * 写操作提交(所以调用方都带 {@code @Transactional})。只 count 不锁的话,两个并发降级
     * 都看到「还有 2 个 admin」,都放行 → 空间变成无 admin。
     */
    private void guardNotLastAdmin(Long tenantId) {
        if (memberMapper.lockAdmins(tenantId).size() <= 1) {
            throw new BizException(ResponseCodeEnum.ORG_MEMBER_LAST_OWNER);
        }
    }
}

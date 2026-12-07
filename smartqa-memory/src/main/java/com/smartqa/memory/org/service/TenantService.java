package com.smartqa.memory.org.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.dos.MemberDO;
import com.smartqa.memory.domain.dos.TenantDO;
import com.smartqa.memory.domain.mapper.MemberMapper;
import com.smartqa.memory.domain.mapper.TenantMapper;
import com.smartqa.memory.model.vo.org.TenantInfoVO;
import com.smartqa.memory.model.vo.org.TenantUpdateReqVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 空间(租户)服务 —— 空间信息 + 「当前空间」的解析。
 *
 * <p>🔴 <b>「当前空间」以成员身份为前提</b>:显式传的 {@code tenantId} 要校验操作者是该空间成员,
 * 不传就按操作者自己的成员身份推导;<b>没有成员身份一律 20069</b>。
 * 不校验的话,任何人传 {@code tenantId=1} 就能读 / 改别人的空间,还能给自己发 admin 角色。
 */
@Slf4j
@Service
public class TenantService {

    private final TenantMapper tenantMapper;
    private final MemberMapper memberMapper;
    private final AuditLogService auditLogService;

    public TenantService(TenantMapper tenantMapper,
                         MemberMapper memberMapper,
                         AuditLogService auditLogService) {
        this.tenantMapper = tenantMapper;
        this.memberMapper = memberMapper;
        this.auditLogService = auditLogService;
    }

    /**
     * 空间信息(E-1)。
     *
     * @param explicitTenantId 显式指定的空间 ID(可空;为空则按当前用户推导)
     */
    public TenantInfoVO info(Long explicitTenantId) {
        return TenantInfoVO.of(resolveCurrentTenant(explicitTenantId));
    }

    /**
     * 改空间信息(E-2)—— 只有 name + description 两个字段可改。
     *
     * <p>⚠️ 要 admin:只卡「是成员」的话,viewer 也能改空间名。
     */
    @Transactional
    public TenantInfoVO update(TenantUpdateReqVO req) {
        String operator = AuthContext.requireUserId();
        TenantDO tenant = resolveCurrentTenant(req.getTenantId());
        requireTenantAdmin(tenant.getId(), operator);

        TenantDO patch = TenantDO.builder()
                .id(tenant.getId())
                .name(req.getName())
                .description(req.getDescription())
                .build();
        tenantMapper.updateTenant(patch);

        auditLogService.record(AuditLogDO.builder()
                .tenantId(tenant.getId())
                .actorUserId(operator)
                .action(OrgConstants.ACTION_TENANT_UPDATE)
                .scopeType("tenant")
                .scopeId(String.valueOf(tenant.getId()))
                .targetType("tenant")
                .targetId(String.valueOf(tenant.getId()))
                .requestPath("/v1/tenants/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());

        return TenantInfoVO.of(tenantMapper.selectById(tenant.getId()));
    }

    /**
     * 解析「当前空间」—— 身份一律从 {@link AuthContext} 取。
     *
     * @param explicitTenantId 请求里显式给的空间 ID(可空)
     */
    public TenantDO resolveCurrentTenant(Long explicitTenantId) {
        String operator = AuthContext.requireUserId();
        if (explicitTenantId != null) {
            TenantDO tenant = tenantMapper.selectById(explicitTenantId);
            if (tenant == null) {
                throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "空间不存在");
            }
            requireTenantMember(explicitTenantId, operator);
            return tenant;
        }
        MemberDO membership = memberMapper.selectFirstByUser(operator);
        if (membership != null) {
            TenantDO tenant = tenantMapper.selectById(membership.getTenantId());
            if (tenant != null) {
                return tenant;
            }
        }
        // ⚠️ 以前这里会退到「库里最老的那个空间」甚至自动补一个默认空间 —— 那等于把别人的空间
        //    白送给任何调用方。要进空间只能先被邀请。
        throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
    }

    /**
     * 解析「当前空间 ID」—— 同上,只返回 ID。
     */
    public Long resolveCurrentTenantId(Long explicitTenantId) {
        return resolveCurrentTenant(explicitTenantId).getId();
    }

    /**
     * 操作者必须是该空间成员 —— 否则 20069。
     */
    public MemberDO requireTenantMember(Long tenantId, String userId) {
        MemberDO me = memberMapper.selectByTenantAndUser(tenantId, userId);
        if (me == null) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }
        return me;
    }

    /**
     * 操作者必须是该空间<b>已生效</b>的 admin —— 否则 20069。
     *
     * <p>⚠️ 除了 role 还卡 {@code status = active}:被邀请未接受 / 已停用的成员
     * 即使挂着 admin 也不能动成员表。
     */
    public void requireTenantAdmin(Long tenantId, String userId) {
        MemberDO me = requireTenantMember(tenantId, userId);
        if (!OrgConstants.ROLE_ADMIN.equals(me.getRole())
                || !OrgConstants.MEMBER_STATUS_ACTIVE.equals(me.getStatus())) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }
    }

    /**
     * 操作者<b>至少是某一个空间</b>的已生效 admin —— 否则 20069。
     *
     * <p>⚠️ <b>临时口径</b>:系统里没有「平台管理员」概念,先拿「某个空间的 admin」近似。
     * 真正的平台级角色(platform-admin 标志位 / 独立角色表)要产品决策,别在这层发明。
     */
    public void requireAdminOfSomeTenant(String userId) {
        if (!isAdminOfSomeTenant(userId)) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }
    }

    /** {@link #requireAdminOfSomeTenant} 的不抛异常版本 —— 列表类入口要「过滤」而不是「拒绝」。 */
    public boolean isAdminOfSomeTenant(String userId) {
        return memberMapper.countActiveAdminMemberships(userId) > 0;
    }
}

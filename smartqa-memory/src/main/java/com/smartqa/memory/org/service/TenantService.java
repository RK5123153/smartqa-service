package com.smartqa.memory.org.service;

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

/**
 * 空间(租户)服务 —— 空间信息 + 「当前空间」的解析。
 *
 * <p>⚠️ <b>本项目没有鉴权层</b>,拿不到「登录的是谁」,所以<b>「当前空间」是这么定的</b>:
 * <ol>
 *   <li>请求里显式给了 {@code tenantId} → 就用它;</li>
 *   <li>否则按操作者 ID 找他所属的第一个空间({@code t_member});</li>
 *   <li>还没有 → 退到库里最老的那个空间;</li>
 *   <li>库里一个空间都没有 → <b>自动补一个「默认空间」</b>(本项目没有「注册 / 建空间」
 *       的入口,而空间是成员的挂载点 —— 没有它成员相关的接口全都用不了)。</li>
 * </ol>
 * 接上鉴权后,第 2 步应该直接从会话里拿,而不是靠「第一个空间」这种约定。
 */
@Slf4j
@Service
public class TenantService {

    /**
     * 自动补的默认空间的 code(幂等键)
     */
    private static final String DEFAULT_TENANT_CODE = "default";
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
     * @param explicitTenantId 显式指定的空间 ID(可空;为空则按操作者推导)
     */
    public TenantInfoVO info(String operatorUserId, Long explicitTenantId) {
        TenantDO tenant = resolveCurrentTenant(operatorUserId, explicitTenantId);
        return TenantInfoVO.of(tenant);
    }

    /**
     * 改空间信息(E-2)—— 只有 name + description 两个字段可改。
     */
    public TenantInfoVO update(TenantUpdateReqVO req) {
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        TenantDO tenant = resolveCurrentTenant(operator, req.getTenantId());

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
     * 解析「当前空间」—— 见类注释的规则。
     *
     * @param explicitTenantId 请求里显式给的空间 ID(可空)
     * @param operatorUserId   操作者
     */
    public TenantDO resolveCurrentTenant(String operatorUserId, Long explicitTenantId) {
        if (explicitTenantId != null) {
            TenantDO tenant = tenantMapper.selectById(explicitTenantId);
            if (tenant == null) {
                throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "空间不存在");
            }
            return tenant;
        }
        String operator = OrgConstants.resolveOperator(operatorUserId);
        MemberDO membership = memberMapper.selectFirstByUser(operator);
        if (membership != null) {
            TenantDO tenant = tenantMapper.selectById(membership.getTenantId());
            if (tenant != null) {
                return tenant;
            }
        }
        TenantDO fallback = tenantMapper.selectFirstTenant();
        if (fallback == null) {
            // ⚠️ 库里一个空间都没有 → 自动补一个「默认空间」。
            //    本项目没有「注册 / 建空间」的入口(契约里 E-1/E-2 只读和改),
            //    而空间是成员的挂载点 —— 没有它,成员相关的接口全都没法用。
            //    所以第一次访问时补一个默认空间(幂等:并发下靠 code 唯一索引兜底)。
            return provisionDefaultTenant(operator);
        }
        return fallback;
    }

    /**
     * 自动补一个默认空间 —— <b>只在库里一个空间都没有时才会走到这里</b>。
     *
     * <p>用 {@code code = "default"} 做幂等键:并发调用时唯一索引会挡住第二行,
     * 输了的那次再按 code 查一次就行。
     */
    private TenantDO provisionDefaultTenant(String operator) {
        tenantMapper.insertTenant(TenantDO.builder()
                .code(DEFAULT_TENANT_CODE)
                .name("默认空间")
                .description("系统自动创建")
                .status("active")
                .ownerUserId(operator)
                .build());
        TenantDO created = tenantMapper.selectByCode(DEFAULT_TENANT_CODE);
        if (created == null) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "默认空间创建失败");
        }
        return created;
    }

    /**
     * 解析「当前空间 ID」—— 同上,只返回 ID。
     */
    public Long resolveCurrentTenantId(String operatorUserId, Long explicitTenantId) {
        return resolveCurrentTenant(operatorUserId, explicitTenantId).getId();
    }
}

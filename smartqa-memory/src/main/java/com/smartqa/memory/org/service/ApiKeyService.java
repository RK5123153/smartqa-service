package com.smartqa.memory.org.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.ApiKeyDO;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.mapper.ApiKeyMapper;
import com.smartqa.memory.model.vo.org.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 平台 API 密钥服务 —— 签发 / 列表 / 更新 / 吊销。
 *
 * <p>🔴 <b>安全底线(这一类是整个 impl-org 最敏感的代码)</b>:
 * <ul>
 *   <li><b>熵</b>:{@link SecureTokenUtil#newApiKey()} 用 {@code SecureRandom} 取
 *       <b>32 字节</b>(256 位),Base64URL 编码;</li>
 *   <li><b>只存哈希</b>:表里只有 {@code key_hash}(SHA-256 十六进制)和
 *       {@code key_prefix}(前 8 位)—— <b>服务端根本拿不回明文</b>;</li>
 *   <li><b>明文只返回一次</b>:签发那一次响应里给 {@code token},之后任何接口
 *       都只给掩码(前 4 + 后 4);</li>
 *   <li><b>审计不记明文</b>:审计的 {@code details} 里只有 {@code apiKeyId} 和
 *       {@code keyPrefix},明文一次都不进日志。</li>
 * </ul>
 */
@Slf4j
@Service
public class ApiKeyService {

    private final ApiKeyMapper apiKeyMapper;
    private final TenantService tenantService;
    private final AuditLogService auditLogService;

    public ApiKeyService(ApiKeyMapper apiKeyMapper,
                         TenantService tenantService,
                         AuditLogService auditLogService) {
        this.apiKeyMapper = apiKeyMapper;
        this.tenantService = tenantService;
        this.auditLogService = auditLogService;
    }

    /**
     * 密钥列表(E-8)—— <b>只给掩码</b>。
     *
     * <p>⚠️ 按门禁过滤:不是任何空间的 admin 就什么都看不到(tenant 密钥要空间 admin、
     * platform 密钥要至少一个空间的 admin)。以前是「登录就能列全部密钥」。
     */
    public List<ApiKeyVO> list(ApiKeyListReqVO req) {
        String operator = AuthContext.requireUserId();
        String scopeType = normalizeScope(req.getScopeType());
        if (!tenantService.isAdminOfSomeTenant(operator)) {
            return List.of();
        }
        return apiKeyMapper.listApiKeys(scopeType).stream().map(ApiKeyVO::of).toList();
    }

    /**
     * 签发一把密钥(E-9)—— <b>明文只在这里返回一次</b>。
     *
     * <p>⚠️ 平台级密钥全局有效,门禁见 {@link #requireScopePermission} —— 目前是<b>临时口径</b>。
     */
    public ApiKeyCreatedVO create(ApiKeyCreateReqVO req) {
        String operator = AuthContext.requireUserId();
        String scopeType = normalizeScope(req.getScopeType());
        requireScopePermission(scopeType, operator);

        // 明文只在内存里活这一会儿:算完哈希就丢,后面再也拿不到
        String plainKey = SecureTokenUtil.newApiKey();
        String hash = SecureTokenUtil.sha256Hex(plainKey);
        String prefix = SecureTokenUtil.prefixOf(plainKey);

        List<String> kbIds = req.getKnowledgeBaseIds() == null ? List.of() : req.getKnowledgeBaseIds();
        List<String> capabilities = req.getCapabilities() == null ? List.of() : req.getCapabilities();

        ApiKeyDO key = ApiKeyDO.builder()
                .scopeType(scopeType)
                .name(req.getName().trim())
                .keyPrefix(prefix)
                .keyHash(hash)
                .fullAccess(Boolean.TRUE.equals(req.getFullAccess()))
                .knowledgeBaseIds(JsonUtil.toJsonString(kbIds))
                .capabilities(JsonUtil.toJsonString(capabilities))
                .expiresAt(req.getExpiresAtUnix() == null ? null : Instant.ofEpochSecond(req.getExpiresAtUnix()))
                .ownerUserId(operator)
                .build();
        apiKeyMapper.insertApiKey(key);

        // ⚠️ 必须再查一次拿 ID:MyBatis 的 @Insert 不会把自增主键回填到实体上
        //    (契约要求「ID 由调用方再查一次」,不要在 @Insert 里写 RETURNING id —— 实测拿回来是 -1)
        ApiKeyDO inserted = apiKeyMapper.selectByHash(hash);
        if (inserted == null) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "密钥签发失败");
        }
        key.setId(inserted.getId());
        key.setCreateTime(inserted.getCreateTime());

        // ⚠️ 审计里只有 id 和前缀,没有明文
        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_APIKEY_CREATE)
                .scopeType("api_key")
                .scopeId(String.valueOf(key.getId()))
                .targetType("api_key")
                .targetId(String.valueOf(key.getId()))
                .requestPath("/v1/api-keys/create")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of(
                        "apiKeyId", String.valueOf(key.getId()),
                        "scopeType", scopeType,
                        "keyPrefix", String.valueOf(prefix))))
                .build());

        return ApiKeyCreatedVO.builder()
                .id(key.getId())
                .scopeType(key.getScopeType())
                .name(key.getName())
                .apiKey(maskOf(prefix, hash))
                .token(plainKey)
                .fullAccess(key.getFullAccess())
                .knowledgeBaseIds(kbIds)
                .capabilities(capabilities)
                .expiresAt(key.getExpiresAt() == null
                        ? null
                        : com.smartqa.common.utils.DateTimeUtil.toLocalDateTime(key.getExpiresAt()))
                .createTime(com.smartqa.common.utils.DateTimeUtil.toLocalDateTime(key.getCreateTime()))
                .build();
    }

    /**
     * 更新密钥(E-10)—— <b>改不了凭据本身</b>。
     */
    public ApiKeyVO update(ApiKeyUpdateReqVO req) {
        String operator = AuthContext.requireUserId();
        ApiKeyDO existing = apiKeyMapper.selectById(req.getId());
        if (existing == null) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "密钥不存在");
        }
        requireKeyPermission(existing, operator);

        ApiKeyDO patch = ApiKeyDO.builder()
                .id(req.getId())
                .name(req.getName() == null ? null : req.getName().trim())
                .fullAccess(req.getFullAccess())
                .knowledgeBaseIds(req.getKnowledgeBaseIds() == null
                        ? null : JsonUtil.toJsonString(req.getKnowledgeBaseIds()))
                .capabilities(req.getCapabilities() == null
                        ? null : JsonUtil.toJsonString(req.getCapabilities()))
                .expiresAt(req.getExpiresAtUnix() == null
                        ? null : Instant.ofEpochSecond(req.getExpiresAtUnix()))
                .build();
        apiKeyMapper.updateApiKey(patch);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_APIKEY_UPDATE)
                .scopeType("api_key")
                .scopeId(String.valueOf(req.getId()))
                .targetType("api_key")
                .targetId(String.valueOf(req.getId()))
                .requestPath("/v1/api-keys/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());

        return ApiKeyVO.of(apiKeyMapper.selectById(req.getId()));
    }

    /**
     * 吊销密钥(E-11)—— 软删,之后这把密钥再也校验不过。
     */
    public boolean revoke(ApiKeyIdReqVO req) {
        String operator = AuthContext.requireUserId();
        ApiKeyDO existing = apiKeyMapper.selectById(req.getId());
        if (existing == null) {
            throw new BizException(ResponseCodeEnum.ORG_NOT_FOUND.getErrorCode(), "密钥不存在");
        }
        requireKeyPermission(existing, operator);
        apiKeyMapper.revokeById(req.getId());

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_APIKEY_REVOKE)
                .scopeType("api_key")
                .scopeId(String.valueOf(req.getId()))
                .targetType("api_key")
                .targetId(String.valueOf(req.getId()))
                .requestPath("/v1/api-keys/delete")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());
        return true;
    }

    /**
     * 校验一把明文密钥 —— 拿明文算哈希,再去表里找。
     *
     * <p><b>不是解密</b>:服务端没有明文可解,只能这样比。
     * 找到了就顺手更新 {@code last_used_at}。
     *
     * <p>⚠️ 这个方法目前<b>没有对应的 HTTP 接口</b>(契约里没有 E-x 校验端点),
     * 它是给「以后接鉴权中间件」和集成测试用的。
     */
    public Optional<ApiKeyDO> verify(String plainKey) {
        if (plainKey == null || plainKey.isBlank()) {
            return Optional.empty();
        }
        ApiKeyDO key = apiKeyMapper.selectByHash(SecureTokenUtil.sha256Hex(plainKey.trim()));
        if (key == null) {
            return Optional.empty();
        }
        Instant expiresAt = key.getExpiresAt();
        if (expiresAt != null && expiresAt.isBefore(Instant.now())) {
            return Optional.empty();
        }
        apiKeyMapper.touchLastUsed(key.getId());
        return Optional.of(key);
    }

    /**
     * 签发密钥的作用域门禁 —— 密钥是凭据,不能谁登录了谁就能发。
     *
     * <p>⚠️ <b>临时口径</b>(系统里没有「平台管理员」概念):
     * tenant 作用域要求是<b>当前空间</b>的 admin;platform 作用域要求<b>至少是某个空间</b>的 admin。
     * 真正的平台级角色要产品决策,别在这层发明一套角色体系。
     */
    private void requireScopePermission(String scopeType, String operator) {
        if (OrgConstants.KEY_SCOPE_PLATFORM.equals(scopeType)) {
            tenantService.requireAdminOfSomeTenant(operator);
            return;
        }
        tenantService.requireTenantAdmin(tenantService.resolveCurrentTenantId(null), operator);
    }

    /**
     * 对一把<b>已存在</b>的密钥做权限判定 —— 按它自己的 {@code scopeType} 走和签发时同一套门禁。
     *
     * <p>🔴 <b>已知的数据模型缺口</b>:{@code t_api_key} <b>没有 tenant_id 列</b>,只有
     * {@code scope_type} + {@code owner_user_id},所以 {@code scopeType=tenant} 的密钥
     * 「属于哪个空间」在库里根本查不到。这里只能退化成「调用者是自己<b>当前</b>空间的 admin」——
     * <b>拦得住非 admin,拦不住跨空间的 admin 互删</b>。要真正按空间隔离,得先给
     * {@code t_api_key} 加 {@code tenant_id}(DDL + 存量回填),那是产品 / DBA 决策。
     */
    private void requireKeyPermission(ApiKeyDO key, String operator) {
        if (OrgConstants.KEY_SCOPE_PLATFORM.equals(key.getScopeType())) {
            tenantService.requireAdminOfSomeTenant(operator);
            return;
        }
        tenantService.requireTenantAdmin(tenantService.resolveCurrentTenantId(null), operator);
    }

    /**
     * 作用域归一化 —— 空 = tenant。
     */
    private String normalizeScope(String scopeType) {
        if (scopeType == null || scopeType.isBlank()) {
            return OrgConstants.KEY_SCOPE_TENANT;
        }
        String normalized = scopeType.trim().toLowerCase(Locale.ROOT);
        if (!OrgConstants.KEY_SCOPE_TENANT.equals(normalized)
                && !OrgConstants.KEY_SCOPE_PLATFORM.equals(normalized)) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID.getErrorCode(), "作用域只能是 tenant 或 platform");
        }
        return normalized;
    }

    /**
     * 掩码 —— 前 4 + 后 4。
     *
     * <p>库里没有明文,所以「后 4 位」取的是哈希的后 4 位 —— 对前端来说一样是
     * 「一个认不出来的尾串」,能区分不同密钥就行。
     */
    private String maskOf(String prefix, String hash) {
        String head = (prefix == null || prefix.length() <= 4) ? String.valueOf(prefix) : prefix.substring(0, 4);
        String tail = (hash == null || hash.length() <= 4) ? String.valueOf(hash) : hash.substring(hash.length() - 4);
        if (head.isEmpty() || "null".equals(head)) {
            head = "****";
        }
        if (tail.isEmpty() || "null".equals(tail)) {
            tail = "****";
        }
        return head + "…" + tail;
    }
}

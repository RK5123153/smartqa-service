package com.smartqa.memory.org.service;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.dos.UserSettingDO;
import com.smartqa.memory.domain.mapper.UserSettingMapper;
import com.smartqa.memory.model.vo.org.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 用户设置服务 —— 系统设置 / 助手偏好 / 记忆配置。
 *
 * <p>存储模型:一份设置 = (作用域类型, 作用域 ID, 设置键) 三元组,值放 jsonb。
 * <ul>
 *   <li><b>系统设置</b>:{@code scope_type=system},{@code scope_id=''} —— 整个平台一份;</li>
 *   <li><b>助手偏好 / 记忆配置</b>:{@code scope_type=user},{@code scope_id=用户 ID}。</li>
 * </ul>
 */
@Slf4j
@Service
public class UserSettingService {

    /**
     * 系统设置的作用域类型
     */
    private static final String SCOPE_SYSTEM = "system";

    /**
     * 用户设置的作用域类型
     */
    private static final String SCOPE_USER = "user";

    /**
     * 系统设置的默认作用域 ID(空串)
     */
    private static final String SCOPE_ID_EMPTY = "";

    /**
     * 助手偏好的设置键
     */
    private static final String KEY_ASSISTANT = "assistant";

    /**
     * 记忆配置的设置键
     */
    private static final String KEY_MEMORY = "memory";

    /**
     * 记忆工作区开关的设置键(系统级)
     */
    private static final String KEY_MEMORY_WORKSPACE = "memory_workspace_enabled";

    /**
     * 助手权限上限的三个合法取值
     */
    private static final String ACCESS_READ_ONLY = "read_only";
    private static final String ACCESS_CONFIRM = "confirm";
    private static final String ACCESS_AUTO_WRITE = "auto_write";

    private final UserSettingMapper userSettingMapper;
    private final AuditLogService auditLogService;

    public UserSettingService(UserSettingMapper userSettingMapper, AuditLogService auditLogService) {
        this.userSettingMapper = userSettingMapper;
        this.auditLogService = auditLogService;
    }

    // ══════════════════════════════════════════════════════════
    // 系统设置(I-8 / I-9)
    // ══════════════════════════════════════════════════════════

    /**
     * 读全部系统设置(I-8)。
     */
    public Map<String, Object> getSettings(String scopeType, String scopeId) {
        String scope = normalizeScope(scopeType);
        String id = normalizeScopeId(scopeId, scope);
        Map<String, Object> result = new LinkedHashMap<>();
        for (UserSettingDO row : userSettingMapper.listByScope(scope, id)) {
            result.put(row.getSettingKey(), readJson(row.getSettingValue()));
        }
        return result;
    }

    /**
     * 保存系统设置(I-9)—— 一个顶层键存一行。
     */
    public boolean saveSettings(SettingsUpdateReqVO req) {
        if (req.getSettings() == null || req.getSettings().isEmpty()) {
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(), "没有要保存的设置项");
        }
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        String scope = normalizeScope(req.getScopeType());
        String id = normalizeScopeId(req.getScopeId(), scope);

        req.getSettings().forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            userSettingMapper.upsertSetting(UserSettingDO.builder()
                    .scopeType(scope)
                    .scopeId(id)
                    .settingKey(key.trim())
                    .settingValue(JsonUtil.toJsonString(value))
                    .build());
        });

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_SYSTEM_SETTING_UPDATE)
                .scopeType(scope)
                .scopeId(id)
                .targetType("setting")
                .requestPath("/v13/settings/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("keys", req.getSettings().keySet())))
                .build());
        return true;
    }

    // ══════════════════════════════════════════════════════════
    // 助手偏好(E-13 / E-14)
    // ══════════════════════════════════════════════════════════

    /**
     * 读助手偏好(E-13)。
     */
    public AssistantSettingsVO getAssistant(String operatorUserId) {
        Map<String, Object> config = readUserConfig(operatorUserId, KEY_ASSISTANT);
        return AssistantSettingsVO.builder()
                .displayName(str(config.get("displayName"), ""))
                .maxAccessLevel(normalizeAccessLevel(str(config.get("maxAccessLevel"), ACCESS_CONFIRM)))
                .build();
    }

    /**
     * 保存助手偏好(E-14)。
     */
    public AssistantSettingsVO saveAssistant(AssistantSettingsReqVO req) {
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        String level = normalizeAccessLevel(req.getMaxAccessLevel());
        if (level == null) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID.getErrorCode(),
                    "权限上限只能是 read_only / confirm / auto_write");
        }

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("displayName", req.getDisplayName() == null ? "" : req.getDisplayName());
        config.put("maxAccessLevel", level);
        writeUserConfig(operator, KEY_ASSISTANT, config);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_SYSTEM_ASSISTANT_UPDATE)
                .scopeType(SCOPE_USER)
                .scopeId(operator)
                .targetType("setting")
                .targetId(KEY_ASSISTANT)
                .requestPath("/v13/settings/assistant/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("maxAccessLevel", level)))
                .build());

        return AssistantSettingsVO.builder()
                .displayName((String) config.get("displayName"))
                .maxAccessLevel(level)
                .build();
    }

    // ══════════════════════════════════════════════════════════
    // 记忆配置(E-15 ~ E-17)
    // ══════════════════════════════════════════════════════════

    /**
     * 读记忆设置(E-15)。
     */
    public MemorySettingsVO getMemorySettings(String operatorUserId) {
        String operator = OrgConstants.resolveOperator(operatorUserId);
        Map<String, Object> config = readUserConfig(operator, KEY_MEMORY);

        Object workspaceRaw = getSettings(SCOPE_SYSTEM, SCOPE_ID_EMPTY).get(KEY_MEMORY_WORKSPACE);
        boolean workspaceEnabled = workspaceRaw == null || Boolean.TRUE.equals(workspaceRaw);
        boolean userEnabled = Boolean.TRUE.equals(config.get("enabled"));
        Integer maxItems = config.get("maxItems") instanceof Number number ? number.intValue() : 100;

        return MemorySettingsVO.builder()
                .workspaceEnabled(workspaceEnabled)
                .userEnabled(userEnabled)
                .effective(workspaceEnabled && userEnabled)
                .writeMode(str(config.get("writeMode"), "explicit_only"))
                // 本期没有记忆条目表,条目数恒为 0
                .itemCount(0)
                .maxItems(maxItems)
                .build();
    }

    /**
     * 保存记忆配置(E-16)。
     */
    public MemorySettingsVO saveMemorySettings(MemorySettingsUpdateReqVO req) {
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("enabled", Boolean.TRUE.equals(req.getEnabled()));
        config.put("writeMode", req.getWriteMode() == null ? "explicit_only" : req.getWriteMode());
        config.put("extractModelId", req.getExtractModelId());
        config.put("maxItems", req.getMaxItems());
        config.put("extractDelaySeconds", req.getExtractDelaySeconds());
        config.put("extractMinIntervalSeconds", req.getExtractMinIntervalSeconds());
        config.put("extractInstructions", req.getExtractInstructions());
        config.put("interestThreshold", req.getInterestThreshold());
        config.put("retrievalConditioning", req.getRetrievalConditioning());
        config.put("embeddingModelId", req.getEmbeddingModelId());
        config.put("vectorRecall", req.getVectorRecall());
        writeUserConfig(operator, KEY_MEMORY, config);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_SYSTEM_MEMORY_UPDATE)
                .scopeType(SCOPE_USER)
                .scopeId(operator)
                .targetType("setting")
                .targetId(KEY_MEMORY)
                .requestPath("/v13/settings/memory/update")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details("{}")
                .build());

        return getMemorySettings(operator);
    }

    /**
     * 记忆总开关(E-17)。
     */
    public MemorySettingsVO setMemoryEnabled(MemoryEnabledReqVO req) {
        String operator = OrgConstants.resolveOperator(req.getOperatorUserId());
        Map<String, Object> config = new LinkedHashMap<>(readUserConfig(operator, KEY_MEMORY));
        config.put("enabled", Boolean.TRUE.equals(req.getEnabled()));
        writeUserConfig(operator, KEY_MEMORY, config);

        auditLogService.record(AuditLogDO.builder()
                .actorUserId(operator)
                .action(OrgConstants.ACTION_SYSTEM_MEMORY_UPDATE)
                .scopeType(SCOPE_USER)
                .scopeId(operator)
                .targetType("setting")
                .targetId(KEY_MEMORY)
                .requestPath("/v13/settings/memory/enabled")
                .requestMethod("POST")
                .outcome(OrgConstants.OUTCOME_SUCCESS)
                .details(JsonUtil.toJsonString(java.util.Map.of("enabled", Boolean.TRUE.equals(req.getEnabled()))))
                .build());

        return getMemorySettings(operator);
    }

    // ══════════════════════════════════════════════════════════
    // 内部工具
    // ══════════════════════════════════════════════════════════

    /**
     * 读一份用户级配置。
     */
    private Map<String, Object> readUserConfig(String operatorUserId, String key) {
        String operator = OrgConstants.resolveOperator(operatorUserId);
        UserSettingDO row = userSettingMapper.selectByKey(SCOPE_USER, operator, key);
        if (row == null) {
            return new LinkedHashMap<>();
        }
        Object parsed = readJson(row.getSettingValue());
        if (parsed instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), v));
            return result;
        }
        return new LinkedHashMap<>();
    }

    /**
     * 写一份用户级配置。
     */
    private void writeUserConfig(String operatorUserId, String key, Map<String, Object> config) {
        userSettingMapper.upsertSetting(UserSettingDO.builder()
                .scopeType(SCOPE_USER)
                .scopeId(OrgConstants.resolveOperator(operatorUserId))
                .settingKey(key)
                .settingValue(JsonUtil.toJsonString(config))
                .build());
    }

    /**
     * 解析 jsonb 文本 —— 解析不出来就当空 Map。
     */
    private Object readJson(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<String, Object>();
        }
        try {
            Object parsed = JsonUtil.mapper().readValue(json, Object.class);
            return parsed == null ? new LinkedHashMap<String, Object>() : parsed;
        } catch (Exception e) {
            return new LinkedHashMap<String, Object>();
        }
    }

    /**
     * 取字符串值(取不到就用默认值)。
     */
    private String str(Object value, String fallback) {
        return (value instanceof String text && !text.isBlank()) ? text : fallback;
    }

    /**
     * 作用域类型归一化。
     */
    private String normalizeScope(String scopeType) {
        if (scopeType == null || scopeType.isBlank()) {
            return SCOPE_SYSTEM;
        }
        String normalized = scopeType.trim().toLowerCase(Locale.ROOT);
        if (!SCOPE_SYSTEM.equals(normalized) && !SCOPE_USER.equals(normalized)
                && !"tenant".equals(normalized)) {
            throw new BizException(ResponseCodeEnum.ORG_ROLE_INVALID.getErrorCode(),
                    "作用域只能是 system / tenant / user");
        }
        return normalized;
    }

    /**
     * 作用域 ID 归一化。
     */
    private String normalizeScopeId(String scopeId, String scope) {
        if (scopeId != null && !scopeId.isBlank()) {
            return scopeId.trim();
        }
        return SCOPE_USER.equals(scope) ? OrgConstants.DEFAULT_OPERATOR : SCOPE_ID_EMPTY;
    }

    /**
     * 权限上限归一化 —— 非法值返回 null(让调用方抛 20068)。
     */
    private String normalizeAccessLevel(String level) {
        if (level == null || level.isBlank()) {
            return ACCESS_CONFIRM;
        }
        String normalized = level.trim().toLowerCase(Locale.ROOT);
        if (ACCESS_READ_ONLY.equals(normalized)
                || ACCESS_CONFIRM.equals(normalized)
                || ACCESS_AUTO_WRITE.equals(normalized)) {
            return normalized;
        }
        return null;
    }
}

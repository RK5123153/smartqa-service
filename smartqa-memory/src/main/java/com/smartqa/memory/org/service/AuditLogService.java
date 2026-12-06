package com.smartqa.memory.org.service;

import com.smartqa.common.utils.CursorResponse;
import com.smartqa.common.utils.JsonUtil;
import com.smartqa.memory.domain.dos.AuditLogDO;
import com.smartqa.memory.domain.mapper.AuditLogMapper;
import com.smartqa.memory.model.vo.org.AuditListReqVO;
import com.smartqa.memory.model.vo.org.AuditLogVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 审计日志服务 —— 记「谁 / 何时 / 对什么 / 做了什么 / 结果」,以及按游标查。
 *
 * <p>⚠️ <b>本类不做鉴权</b>:整条链路目前没有登录态,「操作者」由调用方显式传进来。
 *
 * <p>🔴 <b>敏感信息脱敏是这一层的责任</b>:{@code details} 里不许出现明文密钥 / 密码 / token。
 * 脱敏在<b>写入前</b>做(见 {@link #sanitize(Map)}),所以哪怕调用方手滑把明文塞进
 * {@code details},落库的也是掩码。
 */
@Slf4j
@Service
public class AuditLogService {

    /**
     * 会被打码的键名 —— <b>「包含」判定</b>(键名小写后)。
     *
     * <p>这些词组出现在键名里就一定是凭据:漏一个就是密钥进日志。
     */
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "token", "secret", "password", "passwd", "pwd", "credential",
            "authorization", "plaintext", "privatekey", "private_key",
            "access_key", "accesskey");

    /**
     * 会被打码的<b>精确</b>键名。
     *
     * <p>⚠️ 为什么单独列:键名恰好是 {@code apiKey} / {@code api_key} 的才是凭据本身;
     * 而 {@code apiKeyId}(密钥 ID)不是 —— 打进审计是为了能查到是哪一把密钥,
     * 打码了就没法追溯了。所以这里用「精确相等」而不是「包含」。
     */
    private static final Set<String> SENSITIVE_EXACT_KEYS = Set.of("apikey", "api_key", "keyhash");

    /**
     * 打码后替换成的值
     */
    private static final String MASK = "***";

    /**
     * 一页最多取多少条
     */
    private static final int MAX_LIMIT = 100;

    /**
     * 默认一页条数
     */
    private static final int DEFAULT_LIMIT = 20;

    private final AuditLogMapper auditLogMapper;

    public AuditLogService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    /**
     * 写一条审计日志。
     *
     * <p>⚠️ <b>写审计失败不能把主流程带崩</b>:审计是旁路,业务成功了但审计写不进去
     * (表不存在 / 连接断了)时,业务结果照样返回,只记一条 WARN。
     */
    public void record(AuditLogDO auditLog) {
        if (auditLog == null) {
            return;
        }
        try {
            auditLog.setDetails(sanitize(auditLog.getDetails()));
            if (auditLog.getOutcome() == null || auditLog.getOutcome().isBlank()) {
                auditLog.setOutcome(OrgConstants.OUTCOME_SUCCESS);
            }
            auditLogMapper.insertAuditLog(auditLog);
        } catch (Exception e) {
            log.warn("写审计日志失败(action={}): {}", auditLog.getAction(), e.getMessage());
        }
    }

    /**
     * 审计日志列表(游标分页)。
     *
     * <p>游标语义:取 {@code id < afterId} 的行,按 id 倒序。
     * {@code nextCursor} 为 {@code "0"} 表示<b>没有更老的行</b>了。
     */
    public CursorResponse<AuditLogVO> list(AuditListReqVO req) {
        int limit = (req.getLimit() == null || req.getLimit() < 1)
                ? DEFAULT_LIMIT
                : Math.min(req.getLimit(), MAX_LIMIT);

        // 多取一条,用来判断「还有没有更老的行」
        List<AuditLogDO> rows = auditLogMapper.listAuditLogs(
                req.getTenantId(), req.getAfterId(), req.getAction(),
                req.getOutcome(), req.getActor(), limit + 1);

        boolean hasMore = rows.size() > limit;
        List<AuditLogDO> page = hasMore ? new ArrayList<>(rows.subList(0, limit)) : rows;

        List<AuditLogVO> data = page.stream().map(AuditLogVO::of).toList();

        String nextCursor = "0";
        if (hasMore && !page.isEmpty()) {
            nextCursor = String.valueOf(page.get(page.size() - 1).getId());
        }
        return CursorResponse.of(data, page.size(), hasMore, nextCursor);
    }

    /**
     * 脱敏 —— 把 {@code details} JSON 里敏感键的值换成 {@code ***}。
     *
     * <p>两种判定:
     * <ol>
     *   <li><b>键名命中</b>:键名(小写)包含 token / secret / password / … → 打码;</li>
     *   <li><b>值像凭据</b>:值以 {@code sk-} 开头(本项目的 API 密钥前缀)→ 打码。</li>
     * </ol>
     *
     * <p>入参是 JSON 文本,出参也是 JSON 文本(解析失败就原样返回空对象,绝不让审计写入挂掉)。
     */
    public String sanitize(String detailsJson) {
        if (detailsJson == null || detailsJson.isBlank()) {
            return "{}";
        }
        Map<String, Object> parsed;
        try {
            parsed = JsonUtil.parseMap(detailsJson, String.class, Object.class);
        } catch (Exception e) {
            return "{}";
        }
        if (parsed == null) {
            return "{}";
        }
        try {
            return JsonUtil.toJsonString(sanitizeMap(parsed));
        } catch (Exception e) {
            return "{}";
        }
    }

    /**
     * 递归脱敏一个 Map。
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> sanitizeMap(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            if (isSensitiveKey(key) || looksLikeCredential(value)) {
                result.put(key, MASK);
            } else if (value instanceof Map) {
                result.put(key, sanitizeMap((Map<String, Object>) value));
            } else if (value instanceof List) {
                result.put(key, sanitizeList((List<Object>) value));
            } else {
                result.put(key, value);
            }
        });
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Object> sanitizeList(List<Object> source) {
        List<Object> result = new ArrayList<>();
        for (Object item : source) {
            if (looksLikeCredential(item)) {
                result.add(MASK);
            } else if (item instanceof Map) {
                result.add(sanitizeMap((Map<String, Object>) item));
            } else if (item instanceof List) {
                result.add(sanitizeList((List<Object>) item));
            } else {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 键名是不是敏感的。
     */
    private boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        if (SENSITIVE_EXACT_KEYS.contains(lower)) {
            return true;
        }
        for (String sensitive : SENSITIVE_KEYS) {
            if (lower.contains(sensitive)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 值是不是「看着就像凭据」。
     */
    private boolean looksLikeCredential(Object value) {
        if (!(value instanceof String text) || text.isBlank()) {
            return false;
        }
        String trimmed = text.trim();
        return trimmed.startsWith("sk-") || trimmed.startsWith("sk_") || trimmed.startsWith("Bearer ");
    }
}

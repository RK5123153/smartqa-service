package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxEngineConfigDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxEngineConfigMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.EngineSaveReqVO;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 引擎 / 集成分区配置服务 —— 6 类分区（ollama / vectorstore / parser / storage / sandbox / websearch）
 * 共用一张表 {@code t_toolbox_engine_config}。
 *
 * <p><b>分区之间形状不同，但底层是同一套 CRUD</b>：分区特有的东西都在 {@code config}（jsonb）里，
 * 所以这里只写一遍增删改查，各分区自己再映射一份自己的出参。
 *
 * <p><b>⚠️ 凭据红线</b>：配置体里「看起来像密钥」的字段（apiKey / secretAccessKey / token…）
 * 落库前挪进 {@code t_toolbox_credential}（密文），原地留掩码，返回时也只给掩码。
 */
@Service
public class ToolboxEngineConfigService {

    /**
     * 分区：Ollama
     */
    public static final String CATEGORY_OLLAMA = "ollama";
    /**
     * 分区：向量库引擎
     */
    public static final String CATEGORY_VECTOR_STORE = "vectorstore";
    /**
     * 分区：解析引擎
     */
    public static final String CATEGORY_PARSER = "parser";
    /**
     * 分区：存储后端
     */
    public static final String CATEGORY_STORAGE = "storage";
    /**
     * 分区：沙箱
     */
    public static final String CATEGORY_SANDBOX = "sandbox";
    /**
     * 分区：联网搜索
     */
    public static final String CATEGORY_WEB_SEARCH = "websearch";
    /**
     * 全部合法分区
     */
    public static final List<String> CATEGORIES = List.of(
            CATEGORY_OLLAMA, CATEGORY_VECTOR_STORE, CATEGORY_PARSER,
            CATEGORY_STORAGE, CATEGORY_SANDBOX, CATEGORY_WEB_SEARCH);
    /**
     * 凭据字段名：API Key
     */
    public static final String FIELD_API_KEY = "apiKey";
    /**
     * 凭据字段名：存储密钥
     */
    public static final String FIELD_SECRET_ACCESS_KEY = "secretAccessKey";
    /**
     * 凭据字段名：通用 token
     */
    public static final String FIELD_TOKEN = "token";
    private static final Logger log = LoggerFactory.getLogger(ToolboxEngineConfigService.class);

    /**
     * 腾 code 的重试次数 —— 每次失败都是「被别人抢到了」，重读状态再判断。
     */
    private static final int CODE_RELEASE_ATTEMPTS = 3;
    private final ToolboxEngineConfigMapper mapper;

    private final ToolboxCredentialService credentials;

    public ToolboxEngineConfigService(ToolboxEngineConfigMapper mapper,
                                      ToolboxCredentialService credentials) {
        this.mapper = mapper;
        this.credentials = credentials;
    }

    // ------------------------------------------------------------------ 通用 CRUD

    /**
     * 分区名合法性
     */
    private static void requireCategory(String category) {
        if (category == null || !CATEGORIES.contains(category)) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(), "未知的分区:" + category);
        }
    }

    /**
     * 分区 → 凭据属主类型
     */
    public static String ownerTypeOf(String category) {
        return CATEGORY_WEB_SEARCH.equals(category)
                ? ToolboxCredentialService.OWNER_WEB_SEARCH
                : ToolboxCredentialService.OWNER_ENGINE;
    }

    /**
     * 把配置体里「看起来像密钥」的字段摘出来。
     *
     * @param config 配置体（会被就地改写：密钥位置换成掩码）
     * @return 摘出来的密钥（字段名 → 明文）
     */
    static Map<String, String> extractSecrets(Map<String, Object> config) {
        Map<String, String> secrets = new LinkedHashMap<>();
        config.forEach((key, value) -> {
            if (key == null || value == null) {
                return;
            }
            if (value instanceof Map<?, ?> nested) {
                // 嵌套一层（connectionConfig / parameters 这类）
                Map<String, Object> inner = new LinkedHashMap<>();
                nested.forEach((k, v) -> inner.put(String.valueOf(k), v));
                Map<String, String> nestedSecrets = extractSecrets(inner);
                if (!nestedSecrets.isEmpty()) {
                    secrets.putAll(nestedSecrets);
                    config.put(key, inner);
                }
                return;
            }
            if (value instanceof String text && ToolboxSecretCipher.isSecretKey(key)
                    && !text.isBlank() && !text.contains("****")) {
                secrets.put(key, text);
                config.put(key, ToolboxSecretCipher.mask(text));
            }
        });
        return secrets;
    }

    /**
     * 深合并配置 —— 传入的覆盖现有的,现有里没被传入的键保留。
     *
     * <p>两层都合并:顶层 {@code {provider, connection, ...}},以及 {@code connection} 这种嵌套 Map
     * ({@code {mode, endpoint, useSsl, ...}})。嵌套层必须递归合并 —— {@code storage/update} 传的
     * {@code connection} 只带 7 个连接字段,浅合并会把 {@code useSsl} 之类的一并丢掉。
     *
     * <p>⚠️ 非 Map 值一律「传入的赢」:前端表单渲染的是后端 types 下发的字段,
     * 没渲染的字段不传,正好由这里保住。
     */
    static Map<String, Object> mergeConfig(Map<String, Object> existing, Map<String, Object> incoming) {
        Map<String, Object> merged = new LinkedHashMap<>(existing == null ? Map.of() : existing);
        if (incoming == null) {
            return merged;
        }
        incoming.forEach((key, value) -> {
            Object old = merged.get(key);
            if (value instanceof Map<?, ?> newMap && old instanceof Map<?, ?> oldMap) {
                merged.put(key, mergeConfig(toStringKeyMap(oldMap), toStringKeyMap(newMap)));
            } else {
                merged.put(key, value);
            }
        });
        return merged;
    }

    /** 把 {@code Map<?,?>}(Jackson 反序列化出来的)转成 {@code Map<String,Object>} */
    private static Map<String, Object> toStringKeyMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((k, v) -> result.put(String.valueOf(k), v));
        return result;
    }

    /**
     * jsonb → map
     */
    public static Map<String, Object> readMap(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = JsonUtil.mapper().readValue(raw, Map.class);
            return parsed == null ? new LinkedHashMap<>() : new LinkedHashMap<>(parsed);
        } catch (Exception e) {
            log.warn("[toolbox-engine] 解析 jsonb 失败: {}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    /**
     * 名字 → 短标识
     */
    static String slugify(String name) {
        if (name == null) {
            return "item";
        }
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            return "item";
        }
        return slug.length() > 32 ? slug.substring(0, 32) : slug;
    }

    /**
     * Instant → ISO-8601
     */
    static String format(Instant instant) {
        return instant == null ? null : DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 列出某个分区下的所有配置
     */
    public List<EngineConfigVO> listByCategory(String category) {
        requireCategory(category);
        return mapper.listByCategory(category).stream().map(this::toVO).toList();
    }

    /**
     * 列出所有分区配置
     */
    public List<EngineConfigVO> listAll() {
        return mapper.listAll().stream().map(this::toVO).toList();
    }

    // ------------------------------------------------------------------ 内部

    /**
     * 按 id 查一行
     */
    public EngineConfigVO detail(String id) {
        return toVO(requireById(id));
    }

    /**
     * 新建一条分区配置。
     *
     * @param category 分区
     * @param req      配置内容
     * @return 建好的配置
     */
    @Transactional(rollbackFor = Exception.class)
    public EngineConfigVO create(String category, EngineSaveReqVO req) {
        requireCategory(category);
        String name = trimToNull(req.getName());
        if (name == null) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(), "名称不能为空");
        }
        String code = trimToNull(req.getCode());
        if (code == null) {
            code = category + ":" + slugify(name);
        }
        freeCodeForCreate(code);
        Map<String, Object> config = req.getConfig() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(req.getConfig());
        Map<String, String> secrets = extractSecrets(config);

        ToolboxEngineConfigDO row = ToolboxEngineConfigDO.builder()
                .code(code)
                .category(category)
                .name(name)
                .description(req.getDescription())
                .config(JsonUtil.toJsonString(config))
                .indexConfig(req.getIndexConfig() == null ? null : JsonUtil.toJsonString(req.getIndexConfig()))
                .source("user")
                .status(req.getStatus() == null ? "active" : req.getStatus())
                .isDefault(Boolean.TRUE.equals(req.getIsDefault()))
                .readonly(false)
                .build();
        mapper.insertRow(row);
        ToolboxEngineConfigDO saved = mapper.selectByCode(code);
        if (!secrets.isEmpty()) {
            credentials.upsert(ownerTypeOf(category), String.valueOf(saved.getId()), secrets);
        }
        if (Boolean.TRUE.equals(row.getIsDefault())) {
            mapper.clearDefault(category);
            mapper.markDefault(saved.getId());
        }
        log.info("[toolbox-engine] 新建 {} 配置: {}", category, code);
        return toVO(saved);
    }

    /**
     * 让出 {@code code} —— 软删的行还占着这个唯一键时，先把它改名腾出位置。
     *
     * <p>⚠️ <b>查重只算没删的行</b>：软删的行在列表 / 详情 / 默认项里全查不到，
     * 却仍然占着 {@code code}，于是「删掉 → 用同名重建」会一直撞「已经有同名的配置了」。
     *
     * <p>⚠️ 改名用条件更新，靠影响行数抢：并发下两个请求都会看到 code 被占，
     * 只有一个能改成功，另一个重新读状态再判断 —— 谁都以为是自己改的就会写坏数据。
     *
     * @throws BizException 活着的行占着这个 code（真重名），或连续几次都没抢到腾位
     */
    private void freeCodeForCreate(String code) {
        for (int attempt = 0; attempt < CODE_RELEASE_ATTEMPTS; attempt++) {
            ToolboxEngineConfigDO same = mapper.selectByCode(code);
            if (same == null) {
                return;
            }
            if (!Boolean.TRUE.equals(same.getDeleted())) {
                throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED.getErrorCode(),
                        "已经有同名的配置了:" + code);
            }
            int moved = mapper.releaseDeletedCode(same.getId(), code, code + "#deleted-" + same.getId());
            if (moved > 0) {
                return;
            }
            // 没抢到（别人先改了）→ 重新读一次状态再判断
        }
        throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED.getErrorCode(),
                "已经有同名的配置了:" + code);
    }

    /**
     * 新建或覆盖某个分区的<b>单例</b>配置（解析引擎 / Ollama 这种一个分区只有一条的）。
     *
     * <p>单例分区的 {@code code} 就是分区名本身 —— 所以「改」和「建」走同一个入口，
     * 不需要调用方先查一遍有没有。
     *
     * @param category 分区
     * @param req      配置内容
     * @return 存好的配置
     */
    @Transactional(rollbackFor = Exception.class)
    public EngineConfigVO createOrUpdateSingleton(String category, EngineSaveReqVO req) {
        requireCategory(category);
        ToolboxEngineConfigDO existing = mapper.selectByCode(category);
        if (existing == null) {
            req.setCode(category);
            return create(category, req);
        }
        EngineSaveReqVO save = req;
        save.setId(String.valueOf(existing.getId()));
        return update(save);
    }

    /**
     * 改一条分区配置 —— 「传了才改」。
     *
     * <p>⚠️ {@code config} 是<b>深合并</b>,不是整体替换:传入的键覆盖现有的,现有里没被传入的键<b>保留</b>。
     * 早期版本是整体替换 —— {@code storage/update} 只搬运 7 个连接字段,保存一次就把
     * {@code useSsl} / {@code forcePathStyle} / {@code useTempBucket} 这些字段静默清成 null,
     * 用户以为改的是连接地址,实际把别的开关全丢了,而且界面上看不出来。
     *
     * <p>⚠️ 密钥不受影响:它们在凭据表里,{@code extractSecrets} 只会把<b>本次新传入的明文</b>
     * 抽走(已掩码的值含 {@code ****},会被跳过),不会把合并进来的旧掩码再存一遍。
     *
     * @return 改完的配置
     */
    public EngineConfigVO update(EngineSaveReqVO req) {
        ToolboxEngineConfigDO existing = requireById(req.getId());
        String name = trimToNull(req.getName());
        if (name == null) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(), "名称不能为空");
        }
        Map<String, Object> config = req.getConfig() == null
                ? null : mergeConfig(readMap(existing.getConfig()), req.getConfig());
        Map<String, String> secrets = config == null
                ? Map.of() : extractSecrets(config);

        mapper.updateRow(ToolboxEngineConfigDO.builder()
                .id(existing.getId())
                .name(name)
                .description(req.getDescription())
                .config(config == null ? null : JsonUtil.toJsonString(config))
                .indexConfig(req.getIndexConfig() == null ? null : JsonUtil.toJsonString(req.getIndexConfig()))
                .status(req.getStatus())
                .isDefault(req.getIsDefault())
                .build());
        if (!secrets.isEmpty()) {
            credentials.upsert(ownerTypeOf(existing.getCategory()), String.valueOf(existing.getId()), secrets);
        }
        if (Boolean.TRUE.equals(req.getIsDefault())) {
            mapper.clearDefault(existing.getCategory());
            mapper.markDefault(existing.getId());
        }
        return toVO(mapper.selectById(existing.getId()));
    }

    /**
     * 删一条分区配置（逻辑删除）。
     *
     * @return true = 删掉了
     */
    public boolean delete(String id) {
        ToolboxEngineConfigDO existing = requireById(id);
        if (Boolean.TRUE.equals(existing.getReadonly())) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CANT_DELETE.getErrorCode(),
                    "来自部署配置的只读项不能删");
        }
        return mapper.softDelete(existing.getId()) > 0;
    }

    /**
     * 设默认项（同一分区里只能有一个默认）。
     *
     * @return true = 设上了
     */
    public boolean setDefault(String id) {
        ToolboxEngineConfigDO existing = requireById(id);
        mapper.clearDefault(existing.getCategory());
        return mapper.markDefault(existing.getId()) > 0;
    }

    /**
     * 某个分区的默认项
     */
    public EngineConfigVO defaultOf(String category) {
        requireCategory(category);
        return mapper.listByCategory(category).stream()
                .filter(row -> Boolean.TRUE.equals(row.getIsDefault()))
                .findFirst()
                .map(this::toVO)
                .orElse(null);
    }

    /**
     * 按 id 查一行，查不到抛 20078
     */
    public ToolboxEngineConfigDO requireById(String id) {
        Long pk;
        try {
            pk = Long.parseLong(id == null ? "" : id.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_NOT_FOUND);
        }
        ToolboxEngineConfigDO row = mapper.selectById(pk);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_NOT_FOUND);
        }
        return row;
    }

    /**
     * DO → 出参
     */
    public EngineConfigVO toVO(ToolboxEngineConfigDO row) {
        if (row == null) {
            return null;
        }
        return EngineConfigVO.builder()
                .id(String.valueOf(row.getId()))
                .code(row.getCode())
                .category(row.getCategory())
                .name(row.getName())
                .description(row.getDescription())
                .config(readMap(row.getConfig()))
                .indexConfig(readMap(row.getIndexConfig()))
                .source(row.getSource())
                .status(row.getStatus())
                .isDefault(row.getIsDefault())
                .readonly(row.getReadonly())
                .tenantId(row.getTenantId())
                .createdAt(format(row.getCreateTime()))
                .updatedAt(format(row.getUpdateTime()))
                .build();
    }
}

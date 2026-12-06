package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxEngineConfigDO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.common.utils.JsonUtil;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 各引擎分区的「专用形态」映射 —— 底层的增删改查都在 {@link ToolboxEngineConfigService}，
 * 这里只负责把通用行翻译成各分区自己的出参（反方向也管）。
 *
 * <p>⚠️ 各分区的配置体都存在 {@code config}（jsonb）里：
 * <ul>
 *   <li>向量库：{@code {engineType, connectionConfig}} + {@code index_config} 列放索引配置；</li>
 *   <li>存储：{@code {provider, description, connection}}；</li>
 *   <li>沙箱：{@code {sandboxType, ...}}；</li>
 *   <li>联网搜索：{@code {provider, description, parameters}}。</li>
 * </ul>
 */
@Service
public class ToolboxEnginePartitionService {

    private final ToolboxEngineConfigService engine;

    private final ToolboxCredentialService credentials;

    public ToolboxEnginePartitionService(ToolboxEngineConfigService engine,
                                         ToolboxCredentialService credentials) {
        this.engine = engine;
        this.credentials = credentials;
    }

    // ------------------------------------------------------------------ 向量库

    /**
     * 配置体里的字符串字段
     */
    public static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 配置体里的 map 字段
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        return new LinkedHashMap<>();
    }

    /**
     * 配置体里的布尔字段
     */
    public static Boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s) {
            return "true".equalsIgnoreCase(s);
        }
        return null;
    }

    // ------------------------------------------------------------------ 存储后端

    /**
     * 对象 → JSON（探测时拼请求体用）
     */
    public static String toJson(Object value) {
        return JsonUtil.toJsonString(value);
    }

    /**
     * 向量库实体清单
     */
    public List<VectorStoreEntityVO> listVectorStores() {
        return engine.listByCategory(ToolboxEngineConfigService.CATEGORY_VECTOR_STORE).stream()
                .map(this::toVectorStore)
                .toList();
    }

    /**
     * 向量库实体 → 出参
     */
    public VectorStoreEntityVO toVectorStore(com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO row) {
        Map<String, Object> config = row.getConfig() == null ? Map.of() : row.getConfig();
        return VectorStoreEntityVO.builder()
                .id(row.getId())
                .name(row.getName())
                .engineType(asString(config.get("engineType")))
                .connectionConfig(asMap(config.get("connectionConfig")))
                .indexConfig(row.getIndexConfig())
                .source(row.getSource())
                // ⚠️ 同 StorageBackendVO:DB 有、入参收、出参以前没暴露,列表展示不了、编辑回填不了
                .description(row.getDescription())
                .readonly(row.getReadonly())
                .tenantId(row.getTenantId())
                .createdAt(row.getCreatedAt())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    // ------------------------------------------------------------------ 沙箱

    /**
     * 新建一个向量库实体
     */
    public VectorStoreEntityVO createVectorStore(EngineSaveReqVO req) {
        Map<String, Object> config = req.getConfig() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(req.getConfig());
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setCode(req.getCode());
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setConfig(config);
        save.setIndexConfig(req.getIndexConfig());
        save.setStatus(req.getStatus());
        save.setIsDefault(req.getIsDefault());
        return toVectorStore(engine.create(ToolboxEngineConfigService.CATEGORY_VECTOR_STORE, save));
    }

    /**
     * 存储后端清单 + 默认后端 ID
     */
    public Map<String, Object> listStorageBackends() {
        List<com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO> rows =
                engine.listByCategory(ToolboxEngineConfigService.CATEGORY_STORAGE);
        List<StorageBackendVO> backends = rows.stream().map(this::toStorageBackend).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("storageBackends", backends);
        rows.stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsDefault()))
                .findFirst()
                .ifPresent(r -> out.put("defaultStorageBackendId", r.getId()));
        return out;
    }

    /**
     * 通用行 → 存储后端出参
     */
    public StorageBackendVO toStorageBackend(com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO row) {
        Map<String, Object> config = row.getConfig() == null ? Map.of() : row.getConfig();
        Map<String, Object> connection = asMap(config.get("connection"));
        Map<String, com.smartqa.catalog.toolbox.model.vo.toolbox.CredentialFieldVO> credentialStatus =
                credentials.status(ToolboxCredentialService.OWNER_ENGINE, row.getId(),
                        List.of("secretAccessKey"));
        String masked = credentialStatus.get("secretAccessKey") == null
                ? null : credentialStatus.get("secretAccessKey").getMasked();
        return StorageBackendVO.builder()
                .id(row.getId())
                .tenantId(row.getTenantId())
                .name(row.getName())
                .provider(asString(config.get("provider")))
                .config(StorageBackendConfigVO.builder()
                        .mode(asString(connection.get("mode")))
                        .endpoint(asString(connection.get("endpoint")))
                        .region(asString(connection.get("region")))
                        .accessKeyId(asString(connection.get("accessKeyId")))
                        .secretAccessKey(masked)
                        .bucketName(asString(connection.get("bucketName")))
                        .pathPrefix(asString(connection.get("pathPrefix")))
                        .appId(asString(connection.get("appId")))
                        .useSsl(asBoolean(connection.get("useSsl")))
                        .forcePathStyle(asBoolean(connection.get("forcePathStyle")))
                        .useTempBucket(asBoolean(connection.get("useTempBucket")))
                        .tempBucketName(asString(connection.get("tempBucketName")))
                        .tempRegion(asString(connection.get("tempRegion")))
                        .build())
                .source(row.getSource())
                .status(row.getStatus())
                // ⚠️ DB 里有 description、入参也收,但出参以前没暴露 —— 列表页没法展示说明,
                //    编辑弹窗也回填不了(用户保存的说明刷新就没了)。纯新增字段,不影响既有前端。
                .description(row.getDescription())
                .legacyAlias(false)
                .createdAt(row.getCreatedAt())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    // ------------------------------------------------------------------ 联网搜索

    /**
     * 新建一个存储后端
     */
    public StorageBackendVO createStorageBackend(StorageBackendSaveReqVO req) {
        Map<String, Object> connection = new LinkedHashMap<>();
        StorageBackendConfigVO cfg = req.getConfig();
        if (cfg != null) {
            connection.put("mode", cfg.getMode());
            connection.put("endpoint", cfg.getEndpoint());
            connection.put("region", cfg.getRegion());
            connection.put("accessKeyId", cfg.getAccessKeyId());
            connection.put("bucketName", cfg.getBucketName());
            connection.put("pathPrefix", cfg.getPathPrefix());
            connection.put("appId", cfg.getAppId());
            connection.put("useSsl", cfg.getUseSsl());
            connection.put("forcePathStyle", cfg.getForcePathStyle());
            connection.put("useTempBucket", cfg.getUseTempBucket());
            connection.put("tempBucketName", cfg.getTempBucketName());
            connection.put("tempRegion", cfg.getTempRegion());
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("provider", req.getProvider());
        config.put("description", req.getDescription());
        config.put("connection", connection);

        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setConfig(config);
        save.setStatus(req.getStatus());
        save.setIsDefault(req.getIsDefault());

        com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO saved =
                engine.create(ToolboxEngineConfigService.CATEGORY_STORAGE, save);

        // ⚠️ 密钥单独走凭据表 —— 配置体里不留明文
        if (cfg != null && cfg.getSecretAccessKey() != null && !cfg.getSecretAccessKey().isBlank()) {
            Map<String, String> secret = new LinkedHashMap<>();
            secret.put(ToolboxEngineConfigService.FIELD_SECRET_ACCESS_KEY, cfg.getSecretAccessKey());
            credentials.upsert(ToolboxCredentialService.OWNER_ENGINE, saved.getId(), secret);
        }
        return toStorageBackend(saved);
    }

    /**
     * 沙箱配置清单
     */
    public Map<String, Object> listSandboxConfigs() {
        List<SandboxConfigRecordVO> configs = engine
                .listByCategory(ToolboxEngineConfigService.CATEGORY_SANDBOX).stream()
                .map(this::toSandboxConfig)
                .toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sandboxConfigs", configs);
        return out;
    }

    /**
     * 通用行 → 沙箱配置出参
     */
    public SandboxConfigRecordVO toSandboxConfig(com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO row) {
        Map<String, Object> config = row.getConfig() == null ? Map.of() : row.getConfig();
        Map<String, Object> body = new LinkedHashMap<>(config);
        body.putIfAbsent("sandboxType", row.getName());
        return SandboxConfigRecordVO.builder()
                .id(row.getId())
                .name(row.getName())
                .description(row.getDescription())
                .sandboxType(asString(config.get("sandboxType")))
                .config(body)
                .createdAt(row.getCreatedAt())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 新建一个沙箱配置
     */
    public SandboxConfigRecordVO createSandboxConfig(SandboxConfigSaveReqVO req) {
        Map<String, Object> config = req.getConfig() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(req.getConfig());
        config.putIfAbsent("sandboxType", req.getSandboxType());

        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setConfig(config);
        return toSandboxConfig(engine.create(ToolboxEngineConfigService.CATEGORY_SANDBOX, save));
    }

    /**
     * 联网搜索供应商清单
     */
    public List<WebSearchProviderVO> listWebSearchProviders() {
        return engine.listByCategory(ToolboxEngineConfigService.CATEGORY_WEB_SEARCH).stream()
                .map(this::toWebSearchProvider)
                .toList();
    }

    /**
     * 通用行 → 联网搜索出参
     */
    public WebSearchProviderVO toWebSearchProvider(
            com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO row) {
        Map<String, Object> config = row.getConfig() == null ? Map.of() : row.getConfig();
        Map<String, Object> parameters = asMap(config.get("parameters"));
        Map<String, com.smartqa.catalog.toolbox.model.vo.toolbox.CredentialFieldVO> status =
                credentials.status(ToolboxCredentialService.OWNER_WEB_SEARCH, row.getId(),
                        List.of(ToolboxEngineConfigService.FIELD_API_KEY));
        return WebSearchProviderVO.builder()
                .id(row.getId())
                .tenantId(row.getTenantId())
                .name(row.getName())
                .provider(asString(config.get("provider")))
                .description(asString(config.get("description")))
                .parameters(parameters)
                .isDefault(row.getIsDefault())
                .credentials(status)
                .createdAt(row.getCreatedAt())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    /**
     * 新建一个联网搜索供应商
     */
    public WebSearchProviderVO createWebSearchProvider(WebSearchProviderSaveReqVO req) {
        Map<String, Object> parameters = req.getParameters() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(req.getParameters());
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("provider", req.getProvider());
        config.put("description", req.getDescription());
        config.put("parameters", parameters);

        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setConfig(config);
        save.setIsDefault(req.getIsDefault());

        com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO saved =
                engine.create(ToolboxEngineConfigService.CATEGORY_WEB_SEARCH, save);
        return toWebSearchProvider(saved);
    }

    /**
     * 取某一行的配置体（探测时用）
     */
    public ToolboxEngineConfigDO requireRow(String id) {
        return engine.requireById(id);
    }
}

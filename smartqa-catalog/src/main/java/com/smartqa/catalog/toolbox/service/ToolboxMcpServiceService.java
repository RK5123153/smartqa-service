package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxMcpServiceDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxMcpServiceMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * MCP 服务（连接器）管理服务。
 *
 * <p><b>凭据处理（红线）</b>：
 * <ul>
 *   <li>{@code authConfig} 里的 apiKey / token / clientSecret → 写库前挪进凭据表（密文）；</li>
 *   <li>{@code headers} / {@code envVars} 里「看起来像密钥」的键 → 同样挪进凭据表，原地留掩码；</li>
 *   <li>出参里<b>没有任何明文</b>，凭据只有 {@code {configured, masked}}。</li>
 * </ul>
 */
@Service
public class ToolboxMcpServiceService {

    /**
     * 凭据字段名：API Key
     */
    public static final String FIELD_API_KEY = "apiKey";
    /**
     * 凭据字段名：Bearer Token
     */
    public static final String FIELD_TOKEN = "token";
    /**
     * 凭据字段名：OAuth 客户端密钥
     */
    public static final String FIELD_CLIENT_SECRET = "clientSecret";
    private static final Logger log = LoggerFactory.getLogger(ToolboxMcpServiceService.class);
    /**
     * 请求头里的秘密，字段名前缀
     */
    private static final String FIELD_PREFIX_HEADER = "header.";

    /**
     * 环境变量里的秘密，字段名前缀
     */
    private static final String FIELD_PREFIX_ENV = "env.";

    /**
     * 快照过期时间（分钟）—— 超过就认为「过期了，该重新同步」
     */
    private static final long CATALOG_STALE_MINUTES = 10L;

    private final ToolboxMcpServiceMapper mapper;

    private final ToolboxCredentialService credentials;

    private final ToolboxProbeService probe;

    /**
     * 工具目录快照（内存）—— 服务 id → 快照。
     *
     * <p>⚠️ <b>故意不落库</b>：工具清单是「探一次对方就知道」的东西，
     * 放内存里最省事；重启后重新探一次即可。落库反而要处理「快照过期」的一堆边界。
     */
    private final Map<String, CatalogSnapshot> catalogCache = new ConcurrentHashMap<>();

    public ToolboxMcpServiceService(ToolboxMcpServiceMapper mapper,
                                    ToolboxCredentialService credentials,
                                    ToolboxProbeService probe) {
        this.mapper = mapper;
        this.credentials = credentials;
        this.probe = probe;
    }

    /**
     * id → 主键；不是数字返回 null
     */
    private static Long parseId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(id.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 读

    /**
     * 名字 → code（英文小写 + 短横线）
     */
    static String slugify(String name) {
        if (name == null) {
            return "mcp";
        }
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            // 纯中文名 → 没有可用的 ASCII 字符，退化成时间戳后缀
            return "mcp-" + Long.toHexString(System.currentTimeMillis());
        }
        return slug.length() > 40 ? slug.substring(0, 40) : slug;
    }

    private static void putIfPresent(Map<String, String> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    // ------------------------------------------------------------------ 写

    /**
     * MCP 的 initialize 请求体
     */
    private static String initializeBody() {
        return """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{
                  "protocolVersion":"2024-11-05","capabilities":{},
                  "clientInfo":{"name":"smartqa-toolbox","version":"1.0"}}}""";
    }

    /**
     * MCP 的 tools/list 请求体
     */
    private static String toolsListBody() {
        return """
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""";
    }

    /**
     * 解析 JSON-RPC 响应 —— 兼容两种形态：纯 JSON 和 SSE（{@code data: {...}}）。
     *
     * @return 根节点；解析不出来返回 null
     */
    static JsonNode parseJsonRpc(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String text = body.trim();
        if (text.startsWith("data:")) {
            // SSE：取最后一个 data: 行
            String last = null;
            for (String line : text.split("\\R")) {
                if (line.startsWith("data:")) {
                    last = line.substring(5).trim();
                }
            }
            text = last == null ? "" : last;
        }
        if (text.isBlank()) {
            return null;
        }
        try {
            return JsonUtil.mapper().readTree(text);
        } catch (Exception e) {
            log.debug("[toolbox-mcp] 响应不是合法 JSON: {}", e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ 凭据

    /**
     * 读工具清单
     */
    private static List<McpToolVO> readTools(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<McpToolVO> out = new ArrayList<>();
        for (JsonNode item : node) {
            Map<String, Object> schema = new LinkedHashMap<>();
            JsonNode inputSchema = item.get("inputSchema");
            if (inputSchema != null && inputSchema.isObject()) {
                schema = JsonUtil.mapper().convertValue(inputSchema, Map.class);
            }
            out.add(McpToolVO.builder()
                    .name(text(item, "name"))
                    .description(text(item, "description"))
                    .inputSchema(schema)
                    .requireApproval(item.has("requireApproval") ? item.get("requireApproval").asBoolean() : null)
                    .enabled(item.has("enabled") ? item.get("enabled").asBoolean() : null)
                    .build());
        }
        return out;
    }

    /**
     * 读资源清单
     */
    private static List<McpResourceVO> readResources(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<McpResourceVO> out = new ArrayList<>();
        for (JsonNode item : node) {
            out.add(McpResourceVO.builder()
                    .uri(text(item, "uri"))
                    .name(text(item, "name"))
                    .description(text(item, "description"))
                    .mimeType(text(item, "mimeType"))
                    .build());
        }
        return out;
    }

    // ------------------------------------------------------------------ 连通性

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    /**
     * jsonb 列 → 对象
     */
    private static <T> T readJson(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JsonUtil.mapper().readValue(raw, type);
        } catch (Exception e) {
            log.warn("[toolbox-mcp] 解析 {} 失败: {}", type.getSimpleName(), e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ 内部

    /**
     * jsonb 列 → map
     */
    private static Map<String, String> readMap(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> parsed = JsonUtil.mapper().readValue(raw, Map.class);
            Map<String, String> out = new LinkedHashMap<>();
            parsed.forEach((k, v) -> out.put(k, v == null ? null : String.valueOf(v)));
            return out;
        } catch (Exception e) {
            log.warn("[toolbox-mcp] 解析 jsonb map 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 把 map 里「已经是掩码形态」的值再掩一次（幂等）。
     *
     * <p>库里存的就是掩码，再掩一次不会变 —— 但对<b>明文</b>（历史脏数据）有用。
     */
    private static Map<String, String> maskStored(Map<String, String> values, String prefix) {
        if (values == null) {
            return null;
        }
        Map<String, String> out = new LinkedHashMap<>();
        values.forEach((k, v) -> out.put(k,
                k != null && ToolboxSecretCipher.isSecretKey(k) ? ToolboxSecretCipher.mask(v) : v));
        return out;
    }

    /**
     * Instant → ISO-8601 字符串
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
     * 列出所有 MCP 服务（不含任何凭据明文）
     */
    public List<McpServiceVO> list() {
        return mapper.listAll().stream().map(this::toVO).toList();
    }

    /**
     * 查一个服务
     */
    public McpServiceVO detail(String id) {
        return toVO(requireById(id));
    }

    /**
     * 新建一个 MCP 服务。
     *
     * @return 新建好的服务
     */
    public McpServiceVO create(McpServiceSaveReqVO req) {
        String name = trimToNull(req.getName());
        if (name == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        if (mapper.countByName(name) > 0) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED);
        }
        ToolboxMcpServiceDO row = ToolboxMcpServiceDO.builder()
                .code(nextCode(name))
                .name(name)
                .description(req.getDescription())
                .usageInstructions(req.getUsageInstructions())
                .enabled(req.getEnabled() == null || req.getEnabled())
                .transportType(req.getTransportType())
                .url(req.getUrl())
                .isBuiltin(false)
                .deleted(false)
                .build();

        applyAuthConfig(row, req.getAuthConfig());
        applyHeaders(row, req.getHeaders());
        applyEnvVars(row, req.getEnvVars());
        row.setAdvancedConfig(JsonUtil.toJsonString(req.getAdvancedConfig()));
        row.setStdioConfig(JsonUtil.toJsonString(req.getStdioConfig()));

        mapper.insertRow(row);
        ToolboxMcpServiceDO saved = mapper.selectByCode(row.getCode());
        String ownerId = String.valueOf(saved.getId());

        // ⚠️ 密钥最后写：拿到真实 id 之后才知道往哪条凭据上挂
        writeAuthSecrets(ownerId, req.getAuthConfig());
        writeSecretMap(ownerId, req.getHeaders(), FIELD_PREFIX_HEADER);
        writeSecretMap(ownerId, req.getEnvVars(), FIELD_PREFIX_ENV);

        return toVO(saved);
    }

    /**
     * 改一个 MCP 服务 —— 「传了才改」。
     *
     * @return 改完后的服务
     */
    public McpServiceVO update(McpServiceSaveReqVO req) {
        ToolboxMcpServiceDO existing = requireById(req.getId());
        String name = trimToNull(req.getName());
        if (name == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        if (!name.equals(existing.getName()) && mapper.countByName(name) > 0) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED);
        }

        ToolboxMcpServiceDO row = ToolboxMcpServiceDO.builder()
                .id(existing.getId())
                .name(name)
                .description(req.getDescription())
                .usageInstructions(req.getUsageInstructions())
                .enabled(req.getEnabled())
                .transportType(req.getTransportType())
                .url(req.getUrl())
                .build();
        if (req.getAuthConfig() != null) {
            row.setAuthConfig(JsonUtil.toJsonString(req.getAuthConfig().sanitized()));
        }
        if (req.getHeaders() != null) {
            row.setHeaders(JsonUtil.toJsonString(maskSecrets(req.getHeaders(), FIELD_PREFIX_HEADER)));
        }
        if (req.getEnvVars() != null) {
            row.setEnvVars(JsonUtil.toJsonString(maskSecrets(req.getEnvVars(), FIELD_PREFIX_ENV)));
        }
        if (req.getAdvancedConfig() != null) {
            row.setAdvancedConfig(JsonUtil.toJsonString(req.getAdvancedConfig()));
        }
        if (req.getStdioConfig() != null) {
            row.setStdioConfig(JsonUtil.toJsonString(req.getStdioConfig()));
        }
        mapper.updateRow(row);

        String ownerId = String.valueOf(existing.getId());
        writeAuthSecrets(ownerId, req.getAuthConfig());
        writeSecretMap(ownerId, req.getHeaders(), FIELD_PREFIX_HEADER);
        writeSecretMap(ownerId, req.getEnvVars(), FIELD_PREFIX_ENV);

        return toVO(mapper.selectById(existing.getId()));
    }

    /**
     * 删一个 MCP 服务（逻辑删除）。
     *
     * @return true = 删掉了
     */
    public boolean delete(String id) {
        ToolboxMcpServiceDO existing = requireById(id);
        if (Boolean.TRUE.equals(existing.getIsBuiltin())) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CANT_DELETE.getErrorCode(),
                    "内置 MCP 服务不允许删除");
        }
        boolean deleted = mapper.softDelete(existing.getId()) > 0;
        if (deleted) {
            catalogCache.remove(String.valueOf(existing.getId()));
        }
        return deleted;
    }

    /**
     * 写凭据（独立子资源）。
     *
     * @return 每个字段的状态 —— 只有 configured 和掩码
     */
    public Map<String, CredentialFieldVO> updateCredential(McpCredentialUpdateReqVO req) {
        ToolboxMcpServiceDO existing = requireById(req.getId());
        if (req.getBody() == null || req.getBody().isEmpty()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CREDENTIAL_NOT_CONFIGURED);
        }
        return credentials.upsert(ToolboxCredentialService.OWNER_MCP_SERVICE,
                String.valueOf(existing.getId()), req.getBody());
    }

    /**
     * 删一个凭据字段。
     *
     * @return true = 删掉了
     */
    public boolean deleteCredential(McpCredentialDeleteReqVO req) {
        ToolboxMcpServiceDO existing = requireById(req.getId());
        return credentials.delete(ToolboxCredentialService.OWNER_MCP_SERVICE,
                String.valueOf(existing.getId()), req.getField());
    }

    /**
     * 连通性测试 —— 真的去连一下对方。
     *
     * <p>⚠️ 「连不上」是<b>结论</b>不是错误：返回 {@code success=false} + 原因，不抛异常。
     * 只有「请求本身有问题」（服务不存在、凭据没配）才抛业务异常。
     */
    public McpTestResultVO test(McpServiceTestReqVO req) {
        McpServiceVO target = resolveTestTarget(req);
        String transport = target.getTransportType();
        String url = target.getUrl();

        if ("stdio".equalsIgnoreCase(transport)) {
            // stdio 传输的服务是本机进程 —— 远程探不了，如实说清楚
            return McpTestResultVO.builder()
                    .success(false)
                    .message("stdio 传输的 MCP 服务是本机进程，暂不支持远程连通性测试")
                    .build();
        }
        if (url == null || url.isBlank()) {
            return McpTestResultVO.builder()
                    .success(false)
                    .message("没填服务地址")
                    .build();
        }

        Map<String, String> headers = buildRequestHeaders(target);
        int timeout = resolveTimeout(target);

        ToolboxProbeService.ProbeOutcome outcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                url, "POST", headers, initializeBody(), "application/json", timeout));

        if (!outcome.ok()) {
            return McpTestResultVO.builder()
                    .success(false)
                    .message(outcome.error())
                    .build();
        }

        // 连上了 → 顺手把工具清单拉一遍（工具清单本身就是「这个服务能不能用」的最硬证据）
        ToolboxProbeService.ProbeOutcome toolsOutcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                url, "POST", headers, toolsListBody(), "application/json", timeout));
        List<McpToolVO> tools = List.of();
        List<McpResourceVO> resources = List.of();
        if (toolsOutcome.ok()) {
            JsonNode root = parseJsonRpc(toolsOutcome.body());
            JsonNode result = root == null ? null : root.get("result");
            if (result != null) {
                tools = readTools(result.get("tools"));
                resources = readResources(result.get("resources"));
            }
        }
        if (target.getId() != null) {
            catalogCache.put(target.getId(),
                    new CatalogSnapshot(tools, resources, Instant.now()));
        }
        return McpTestResultVO.builder()
                .success(true)
                .message("连通正常")
                .description("耗时 " + outcome.elapsedMs() + " ms")
                .tools(tools)
                .resources(resources)
                .build();
    }

    /**
     * 列出某个 MCP 服务提供的工具。
     *
     * <p>⚠️ 走一次真实的 {@code tools/list}（带超时），不是返回缓存 ——
     * 用户点开这个页面就是要看「现在这个服务到底提供哪些工具」。
     */
    public List<McpToolVO> toolList(String id) {
        ToolboxMcpServiceDO row = requireById(id);
        McpServiceVO vo = toVO(row);
        String url = vo.getUrl();
        if (url == null || url.isBlank()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_TOOL_NOT_FOUND.getErrorCode(), "这个服务还没填地址");
        }
        ToolboxProbeService.ProbeOutcome outcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                url, "POST", buildRequestHeaders(vo), toolsListBody(), "application/json",
                resolveTimeout(vo)));
        if (!outcome.ok()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CONNECT_FAILED.getErrorCode(),
                    "拉取工具清单失败:" + outcome.error());
        }
        JsonNode root = parseJsonRpc(outcome.body());
        JsonNode result = root == null ? null : root.get("result");
        if (result == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_TOOL_NOT_FOUND);
        }
        List<McpToolVO> tools = readTools(result.get("tools"));
        catalogCache.put(String.valueOf(row.getId()),
                new CatalogSnapshot(tools, List.of(), Instant.now()));
        return tools;
    }

    /**
     * 按 id 查一行，查不到抛 20070
     */
    private ToolboxMcpServiceDO requireById(String id) {
        Long pk = parseId(id);
        ToolboxMcpServiceDO row = pk == null ? null : mapper.selectById(pk);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND);
        }
        return row;
    }

    /**
     * 测已存的（给 id）还是测草稿（给 parameters）
     */
    private McpServiceVO resolveTestTarget(McpServiceTestReqVO req) {
        if (req.getId() != null && !req.getId().isBlank()) {
            return detail(req.getId());
        }
        McpServiceSaveReqVO draft = req.getParameters();
        if (draft == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "没给服务 ID 也没给草稿参数");
        }
        return McpServiceVO.builder()
                .name(draft.getName())
                .transportType(draft.getTransportType())
                .url(draft.getUrl())
                .headers(draft.getHeaders())
                .authConfig(draft.getAuthConfig())
                .advancedConfig(draft.getAdvancedConfig())
                .envVars(draft.getEnvVars())
                .build();
    }

    /**
     * DO → 出参（⚠️ 这里绝不能带上任何明文）
     */
    private McpServiceVO toVO(ToolboxMcpServiceDO row) {
        String ownerId = String.valueOf(row.getId());
        McpAuthConfigVO auth = readJson(row.getAuthConfig(), McpAuthConfigVO.class);
        if (auth != null) {
            auth = auth.sanitized();
        }
        McpAdvancedConfigVO advanced = readJson(row.getAdvancedConfig(), McpAdvancedConfigVO.class);
        McpStdioConfigVO stdio = readJson(row.getStdioConfig(), McpStdioConfigVO.class);

        Map<String, String> headers = readMap(row.getHeaders());
        Map<String, String> envVars = readMap(row.getEnvVars());
        // ⚠️ 秘密形态的键只给掩码（库里存的就是掩码，这里再兜一层）
        headers = maskStored(headers, FIELD_PREFIX_HEADER);
        envVars = maskStored(envVars, FIELD_PREFIX_ENV);

        List<String> declared = new ArrayList<>(credentials.configuredFields(
                ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId));
        Map<String, CredentialFieldVO> credentialStatus =
                credentials.status(ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, declared);

        return McpServiceVO.builder()
                .id(String.valueOf(row.getId()))
                .tenantId(row.getTenantId())
                .name(row.getName())
                .description(row.getDescription())
                .usageInstructions(row.getUsageInstructions())
                .enabled(row.getEnabled())
                .transportType(row.getTransportType())
                .url(row.getUrl())
                .headers(headers)
                .authConfig(auth)
                .advancedConfig(advanced)
                .stdioConfig(stdio)
                .envVars(envVars)
                .isBuiltin(row.getIsBuiltin())
                .credentials(credentialStatus)
                .createTime(format(row.getCreateTime()))
                .updateTime(format(row.getUpdateTime()))
                .catalog(catalogOf(ownerId))
                .build();
    }

    /**
     * 工具目录快照（没有就报「还没同步过」）
     */
    private McpCatalogVO catalogOf(String ownerId) {
        CatalogSnapshot snapshot = catalogCache.get(ownerId);
        if (snapshot == null) {
            return McpCatalogVO.builder().toolCount(0).stale(true).syncedAt(null).build();
        }
        boolean stale = snapshot.syncedAt().isBefore(
                Instant.now().minusSeconds(CATALOG_STALE_MINUTES * 60L));
        return McpCatalogVO.builder()
                .toolCount(snapshot.tools().size())
                .stale(stale)
                .syncedAt(format(snapshot.syncedAt()))
                .build();
    }

    /**
     * 生成不重复的 code
     */
    private String nextCode(String name) {
        String base = slugify(name);
        String code = base;
        int i = 2;
        while (mapper.selectByCode(code) != null) {
            code = base + "-" + i;
            i++;
        }
        return code;
    }

    /**
     * auth_config → 落库形态（剥掉三个密钥）
     */
    private void applyAuthConfig(ToolboxMcpServiceDO row, McpAuthConfigVO auth) {
        row.setAuthConfig(auth == null ? null : JsonUtil.toJsonString(auth.sanitized()));
    }

    /**
     * auth_config 里「自定义请求头」里像密钥的，也要挪走
     */
    private void applyHeaders(ToolboxMcpServiceDO row, Map<String, String> headers) {
        row.setHeaders(headers == null ? null : JsonUtil.toJsonString(maskSecrets(headers, FIELD_PREFIX_HEADER)));
    }

    /**
     * env_vars 里像密钥的挪走
     */
    private void applyEnvVars(ToolboxMcpServiceDO row, Map<String, String> envVars) {
        row.setEnvVars(envVars == null ? null : JsonUtil.toJsonString(maskSecrets(envVars, FIELD_PREFIX_ENV)));
    }

    /**
     * 把「看起来像密钥」的键从 map 里摘出来，值改成掩码。
     *
     * @param values 原始 map
     * @param prefix 凭据字段名前缀（header. / env.）
     * @return 掩码后的 map
     */
    private Map<String, String> maskSecrets(Map<String, String> values, String prefix) {
        if (values == null) {
            return null;
        }
        Map<String, String> out = new LinkedHashMap<>();
        values.forEach((k, v) -> {
            if (k == null) {
                return;
            }
            out.put(k, ToolboxSecretCipher.isSecretKey(k) ? ToolboxSecretCipher.mask(v) : v);
        });
        return out;
    }

    /**
     * 把「看起来像密钥」的键写进凭据表。
     * <p>
     * ⚠️ <b>值等于当前掩码就跳过</b> —— 前端回传列表里的掩码时不能把真密钥覆盖成掩码。
     */
    private void writeSecretMap(String ownerId, Map<String, String> values, String prefix) {
        if (values == null || values.isEmpty()) {
            return;
        }
        Map<String, String> toWrite = new LinkedHashMap<>();
        values.forEach((k, v) -> {
            if (k == null || v == null || !ToolboxSecretCipher.isSecretKey(k)) {
                return;
            }
            String field = prefix + k;
            CredentialFieldVO current = credentials.status(ToolboxCredentialService.OWNER_MCP_SERVICE,
                    ownerId, List.of(field)).get(field);
            if (current != null && Boolean.TRUE.equals(current.getConfigured())
                    && v.equals(current.getMasked())) {
                // 前端回传的是掩码 —— 保留原来的真值
                return;
            }
            toWrite.put(field, v);
        });
        if (!toWrite.isEmpty()) {
            credentials.upsert(ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, toWrite);
        }
    }

    /**
     * authConfig 里的三个密钥写进凭据表
     */
    private void writeAuthSecrets(String ownerId, McpAuthConfigVO auth) {
        if (auth == null) {
            return;
        }
        Map<String, String> toWrite = new LinkedHashMap<>();
        putIfPresent(toWrite, FIELD_API_KEY, auth.getApiKey());
        putIfPresent(toWrite, FIELD_TOKEN, auth.getToken());
        putIfPresent(toWrite, FIELD_CLIENT_SECRET, auth.getClientSecret());
        if (!toWrite.isEmpty()) {
            credentials.upsert(ToolboxCredentialService.OWNER_MCP_SERVICE, ownerId, toWrite);
        }
    }

    /**
     * 组装探测用的请求头：自定义头 + 认证头（密钥从凭据表取明文，服务端内部用）
     */
    private Map<String, String> buildRequestHeaders(McpServiceVO vo) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (vo.getHeaders() != null) {
            headers.putAll(vo.getHeaders());
        }
        if (vo.getEnvVars() != null) {
            headers.putAll(vo.getEnvVars());
        }
        McpAuthConfigVO auth = vo.getAuthConfig();
        String ownerId = vo.getId();
        if (auth != null && ownerId != null) {
            String apiKey = credentials.reveal(ToolboxCredentialService.OWNER_MCP_SERVICE,
                    ownerId, FIELD_API_KEY).orElse(null);
            String token = credentials.reveal(ToolboxCredentialService.OWNER_MCP_SERVICE,
                    ownerId, FIELD_TOKEN).orElse(null);
            String clientSecret = credentials.reveal(ToolboxCredentialService.OWNER_MCP_SERVICE,
                    ownerId, FIELD_CLIENT_SECRET).orElse(null);
            if (apiKey != null && !apiKey.isBlank()) {
                String headerName = auth.getApiKeyHeader() == null || auth.getApiKeyHeader().isBlank()
                        ? "X-Api-Key" : auth.getApiKeyHeader();
                headers.put(headerName, apiKey);
            }
            if (token != null && !token.isBlank()) {
                headers.put("Authorization", "Bearer " + token);
            }
            if (clientSecret != null && !clientSecret.isBlank()) {
                headers.put("X-Client-Secret", clientSecret);
            }
            if (auth.getCustomHeaders() != null) {
                auth.getCustomHeaders().forEach((k, v) -> {
                    if (k != null && v != null && !headers.containsKey(k)) {
                        headers.put(k, v);
                    }
                });
            }
        }
        headers.putIfAbsent("Accept", "application/json, text/event-stream");
        return headers;
    }

    /**
     * 探测超时：配置里写了就用（夹到安全区间），没写用默认 4 秒
     */
    private int resolveTimeout(McpServiceVO vo) {
        McpAdvancedConfigVO advanced = vo.getAdvancedConfig();
        if (advanced != null && advanced.getTimeout() != null) {
            return ToolboxProbeService.clampTimeout(advanced.getTimeout());
        }
        return ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS;
    }

    /**
     * 给测试用：列出某服务已经配了的凭据字段名
     */
    public List<String> configuredCredentialFields(String id) {
        ToolboxMcpServiceDO row = requireById(id);
        return credentials.configuredFields(ToolboxCredentialService.OWNER_MCP_SERVICE,
                String.valueOf(row.getId()));
    }

    /**
     * 给测试用：列出全部服务的 code
     */
    public List<String> listCodes() {
        return mapper.listAll().stream()
                .map(ToolboxMcpServiceDO::getCode)
                .collect(Collectors.toList());
    }

    /**
     * 一次成功探测的快照
     */
    private record CatalogSnapshot(List<McpToolVO> tools, List<McpResourceVO> resources, Instant syncedAt) {
    }
}

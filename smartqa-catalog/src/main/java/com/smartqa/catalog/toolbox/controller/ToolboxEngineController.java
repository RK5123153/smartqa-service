package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.catalog.toolbox.service.*;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 引擎 / 集成分区接口 —— {@code /v1/engines/**}（ollama / vectorstore / parser / storage / sandbox / websearch）。
 *
 * <p>⚠️ <b>所有探测类接口都有超时</b>（默认 4 秒，最多 30 秒）——
 * 探的是用户自己填的地址，对方挂了是常态，没有超时的探测会把网关线程挂死。
 */
@RestController
@RequestMapping("/v1/engines")
@Tag(name = "工具箱 · 引擎配置", description = "/v1/engines —— Ollama / 向量库 / 解析 / 存储 / 沙箱 / 联网搜索 六个分区")
public class ToolboxEngineController {

    /**
     * 探测地址在配置体里的键名 —— 按这个顺序找，先命中先用。
     */
    private static final List<String> PROBE_URL_KEYS = List.of("endpoint", "baseUrl", "url");

    /**
     * 引擎配置通用服务
     */
    private final ToolboxEngineConfigService engine;

    /**
     * 各分区的专用形态映射
     */
    private final ToolboxEnginePartitionService partition;

    /**
     * 类型元数据
     */
    private final ToolboxEngineTypeService types;

    /**
     * Ollama 分区
     */
    private final ToolboxOllamaService ollama;

    /**
     * 探测服务
     */
    private final ToolboxProbeService probe;

    public ToolboxEngineController(ToolboxEngineConfigService engine,
                                   ToolboxEnginePartitionService partition,
                                   ToolboxEngineTypeService types,
                                   ToolboxOllamaService ollama,
                                   ToolboxProbeService probe) {
        this.engine = engine;
        this.partition = partition;
        this.types = types;
        this.ollama = ollama;
        this.probe = probe;
    }

    /**
     * map 里放一个非空字符串
     */
    private static void putIfPresent(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    /**
     * map 里放一个非空布尔值。
     *
     * <p>⚠️ 显式 false 也要落库 —— 用户关掉开关传过来的就是 false,不落库等于「再也关不掉」。
     * 存的是真正的 Boolean 而不是字符串:读取侧的 {@code asBoolean} 靠类型区分「没配过」和「显式关掉」。
     */
    private static void putIfPresent(Map<String, Object> target, String key, Boolean value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * jsonb 里的值 → Boolean。
     *
     * <p>⚠️ 区分「没配过」和「配成 false」:没配过回 {@code null}(前端显示成未设置),
     * 配过就原样回 true / false —— 用 {@code Boolean.TRUE.equals} 一刀切会把「显式关掉」
     * 和「从没设过」混成同一个值,前端就再也关不掉开关了。
     */
    private static Boolean asBoolean(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    // ================================================================ Ollama（G-1…G-6）

    /**
     * Ollama 服务状态。
     *
     * @return 连不上也是正常返回（{@code available=false} + 原因）
     */
    @GetMapping("/ollama/status")
    @Operation(summary = "Ollama 状态", description = "本地模型运行时的状态（带超时探测）")
    @ApiOperationLog(description = "查询 Ollama 状态")
    public Response<OllamaStatusVO> ollamaStatus() {
        return Response.success(ollama.status());
    }

    /**
     * 已装的 Ollama 模型。
     *
     * @return 模型清单
     */
    @PostMapping("/ollama/model/list")
    @Operation(summary = "Ollama 已装模型", description = "列出本地已装的模型")
    @ApiOperationLog(description = "查询 Ollama 已装模型")
    public Response<List<OllamaModelVO>> ollamaModelList() {
        return Response.success(ollama.listModels());
    }

    /**
     * 批量检查模型在不在本地。
     *
     * @param req 模型名列表
     * @return 模型名 → 在不在
     */
    @PostMapping("/ollama/model/check")
    @Operation(summary = "检查 Ollama 模型", description = "批量检查模型在不在本地")
    @ApiOperationLog(description = "检查 Ollama 模型")
    public Response<Map<String, Boolean>> ollamaModelCheck(@RequestBody OllamaModelCheckReqVO req) {
        return Response.success(ollama.checkModels(req.getModels()));
    }

    /**
     * 启动一次模型下载（异步）。
     *
     * @param req 模型名
     * @return 任务信息
     */
    @PostMapping("/ollama/model/download")
    @Operation(summary = "下载 Ollama 模型", description = "异步拉取模型，用进度接口查进度")
    @ApiOperationLog(description = "下载 Ollama 模型")
    public Response<DownloadTaskVO> ollamaModelDownload(@RequestBody @Valid OllamaDownloadReqVO req) {
        return Response.success(ollama.download(req.getModelName()));
    }

    /**
     * 下载进度。
     *
     * @param taskId 任务 ID
     * @return 任务信息
     */
    @GetMapping("/ollama/download/progress")
    @Operation(summary = "Ollama 下载进度", description = "查一次模型下载的进度")
    @ApiOperationLog(description = "查询 Ollama 下载进度")
    public Response<DownloadTaskVO> ollamaDownloadProgress(@RequestParam("taskId") String taskId) {
        return Response.success(ollama.progress(taskId));
    }

    /**
     * 下载任务列表。
     *
     * @return 任务清单
     */
    @PostMapping("/ollama/download/task/list")
    @Operation(summary = "Ollama 下载任务列表", description = "列出所有模型下载任务")
    @ApiOperationLog(description = "查询 Ollama 下载任务列表")
    public Response<List<DownloadTaskVO>> ollamaDownloadTaskList() {
        return Response.success(ollama.taskList());
    }

    // ================================================================ 向量库（G-7…G-12）

    /**
     * 向量库引擎类型元数据。
     *
     * @return 类型清单（前端据此渲染表单）
     */
    @GetMapping("/vector-store/types")
    @Operation(summary = "向量库引擎类型", description = "向量库引擎类型元数据（连接字段 / 索引字段）")
    @ApiOperationLog(description = "查询向量库引擎类型")
    public Response<List<VectorStoreTypeInfoVO>> vectorStoreTypes() {
        return Response.success(types.vectorStoreTypes());
    }

    /**
     * 向量库实体清单。
     *
     * @return 实体清单
     */
    @PostMapping("/vector-store/list")
    @Operation(summary = "向量库实体列表", description = "列出已配置的向量库实体")
    @ApiOperationLog(description = "查询向量库实体列表")
    public Response<List<VectorStoreEntityVO>> vectorStoreList() {
        return Response.success(partition.listVectorStores());
    }

    /**
     * 新建一个向量库实体。
     *
     * @param req 配置内容
     * @return 建好的实体
     */
    @PostMapping("/vector-store/create")
    @Operation(summary = "新建向量库实体", description = "新建一个向量库实体")
    @ApiOperationLog(description = "新建向量库实体")
    public Response<VectorStoreEntityVO> vectorStoreCreate(@RequestBody @Valid EngineSaveReqVO req) {
        return Response.success(partition.createVectorStore(req));
    }

    /**
     * 改一个向量库实体。
     *
     * @param req 配置内容 + ID
     * @return 改完的实体
     */
    @PostMapping("/vector-store/update")
    @Operation(summary = "修改向量库实体", description = "按 ID 修改向量库实体")
    @ApiOperationLog(description = "修改向量库实体")
    public Response<VectorStoreEntityVO> vectorStoreUpdate(@RequestBody @Valid EngineSaveReqVO req) {
        return Response.success(partition.toVectorStore(engine.update(req)));
    }

    /**
     * 删一个向量库实体。
     *
     * @param req 配置 ID
     * @return true = 删掉了
     */
    @PostMapping("/vector-store/delete")
    @Operation(summary = "删除向量库实体", description = "按 ID 删除向量库实体")
    @ApiOperationLog(description = "删除向量库实体")
    public Response<Boolean> vectorStoreDelete(@RequestBody @Valid EngineIdReqVO req) {
        return Response.success(engine.delete(req.getId()));
    }

    /**
     * 测向量库的连通性（带超时）。
     *
     * @param req 草稿配置或已存 ID
     * @return 探测结果
     */
    @PostMapping("/vector-store/test")
    @Operation(summary = "向量库连通性测试", description = "测向量库能不能连上（带超时保护）")
    @ApiOperationLog(description = "向量库连通性测试")
    public Response<EngineTestResultVO> vectorStoreTest(@RequestBody EngineTestReqVO req) {
        return Response.success(testEngine(req));
    }

    // ================================================================ 解析引擎（G-13…G-17）

    /**
     * 解析引擎清单。
     *
     * @return 引擎清单 + docreader 连接状态
     */
    @GetMapping("/parser/list")
    @Operation(summary = "解析引擎列表", description = "列出解析引擎（含可用性与不可用原因）")
    @ApiOperationLog(description = "查询解析引擎列表")
    public Response<Map<String, Object>> parserList() {
        ParserEngineConfigVO config = parserConfig();
        boolean connected = docreaderReachable(config);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("engines", types.parserEngines(connected, config.getDocreaderAddr()));
        out.put("docreaderAddr", config.getDocreaderAddr());
        out.put("docreaderTransport", config.getDocreaderTransport());
        out.put("connected", connected);
        return Response.success(out);
    }

    /**
     * 解析引擎连接配置。
     *
     * @return 配置（密钥只给掩码）
     */
    @GetMapping("/parser/config")
    @Operation(summary = "解析引擎配置", description = "读解析引擎的连接配置（密钥只给掩码）")
    @ApiOperationLog(description = "查询解析引擎配置")
    public Response<ParserEngineConfigVO> parserConfigGet() {
        return Response.success(parserConfig());
    }

    /**
     * 保存解析引擎连接配置。
     *
     * @param req 配置内容
     * @return 存完的配置
     */
    @PostMapping("/parser/config/update")
    @Operation(summary = "保存解析引擎配置", description = "保存解析引擎的连接配置（密钥落凭据表）")
    @ApiOperationLog(description = "保存解析引擎配置")
    public Response<ParserEngineConfigVO> parserConfigUpdate(@RequestBody ParserEngineConfigVO req) {
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setCode(ToolboxEngineConfigService.CATEGORY_PARSER);
        save.setName("解析引擎");
        save.setDescription("解析引擎的运行时配置");
        Map<String, Object> config = new LinkedHashMap<>();
        putIfPresent(config, "docreaderAddr", req.getDocreaderAddr());
        putIfPresent(config, "docreaderTransport", req.getDocreaderTransport());
        putIfPresent(config, "mineruEndpoint", req.getMineruEndpoint());
        putIfPresent(config, "mineruTier", req.getMineruTier());
        putIfPresent(config, "mineruModel", req.getMineruModel());
        putIfPresent(config, "mineruEffort", req.getMineruEffort());
        putIfPresent(config, "mineruVlmServerUrl", req.getMineruVlmServerUrl());
        putIfPresent(config, "mineruParseMethod", req.getMineruParseMethod());
        putIfPresent(config, "mineruLanguage", req.getMineruLanguage());
        putIfPresent(config, "mineruCloudModel", req.getMineruCloudModel());
        putIfPresent(config, "mineruCloudLanguage", req.getMineruCloudLanguage());
        putIfPresent(config, "paddleocrVlEndpoint", req.getPaddleocrVlEndpoint());
        putIfPresent(config, "paddleocrVlCloudModel", req.getPaddleocrVlCloudModel());
        // ⚠️ 下面这些以前**既不读也不写** —— 用户在界面上改了开关、填了密钥,保存返回 200,
        //    实际一个都没落库,刷新一下全变回原样,而且没有任何提示。
        //    现在补齐:布尔开关直接落 config;密钥由 service 的 extractSecrets 抽进凭据表,
        //    config 里只留掩码(前端回传掩码时含 ****,会被跳过,不会把掩码当明文再存一遍)。
        putIfPresent(config, "mineruEnableFormula", req.getMineruEnableFormula());
        putIfPresent(config, "mineruEnableTable", req.getMineruEnableTable());
        putIfPresent(config, "mineruEnableOcr", req.getMineruEnableOcr());
        putIfPresent(config, "mineruCloudEnableFormula", req.getMineruCloudEnableFormula());
        putIfPresent(config, "mineruCloudEnableTable", req.getMineruCloudEnableTable());
        putIfPresent(config, "mineruCloudEnableOcr", req.getMineruCloudEnableOcr());
        putIfPresent(config, "paddleocrVlUseSealRecognition", req.getPaddleocrVlUseSealRecognition());
        putIfPresent(config, "paddleocrVlUseChartRecognition", req.getPaddleocrVlUseChartRecognition());
        putIfPresent(config, "paddleocrVlCloudUseSealRecognition", req.getPaddleocrVlCloudUseSealRecognition());
        putIfPresent(config, "paddleocrVlCloudUseChartRecognition", req.getPaddleocrVlCloudUseChartRecognition());
        putIfPresent(config, "mineruApiKey", req.getMineruApiKey());
        putIfPresent(config, "mineruServerApiKey", req.getMineruServerApiKey());
        putIfPresent(config, "paddleocrVlCloudToken", req.getPaddleocrVlCloudToken());
        save.setConfig(config);

        EngineConfigVO saved = engine.createOrUpdateSingleton(
                ToolboxEngineConfigService.CATEGORY_PARSER, save);
        return Response.success(parserConfig());
    }

    /**
     * 用草稿参数测解析引擎的可用性。
     *
     * @param req 草稿配置
     * @return 引擎清单（可用性按草稿参数算）
     */
    @PostMapping("/parser/check")
    @Operation(summary = "解析引擎可用性检查", description = "用草稿参数测解析引擎能不能用")
    @ApiOperationLog(description = "解析引擎可用性检查")
    public Response<Map<String, Object>> parserCheck(@RequestBody ParserEngineConfigVO req) {
        boolean connected = docreaderReachable(req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("engines", types.parserEngines(connected, req.getDocreaderAddr()));
        out.put("docreaderAddr", req.getDocreaderAddr());
        out.put("docreaderTransport", req.getDocreaderTransport());
        out.put("connected", connected);
        return Response.success(out);
    }

    /**
     * 重连 docreader。
     *
     * @param req 地址
     * @return 连接结果
     */
    @PostMapping("/parser/reconnect")
    @Operation(summary = "重连 docreader", description = "重新连一次 docreader（带超时保护）")
    @ApiOperationLog(description = "重连 docreader")
    public Response<Map<String, Object>> parserReconnect(@RequestBody @Valid ParserReconnectReqVO req) {
        boolean connected = docreaderReachable(
                ParserEngineConfigVO.builder().docreaderAddr(req.getAddr()).build());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("msg", connected ? "连上了" : "连不上:" + req.getAddr());
        return Response.success(out);
    }

    // ================================================================ 存储后端（G-18…G-24）

    /**
     * 存储后端清单。
     *
     * @return 后端清单 + 默认后端 ID
     */
    @PostMapping("/storage/list")
    @Operation(summary = "存储后端列表", description = "列出已配置的存储后端")
    @ApiOperationLog(description = "查询存储后端列表")
    public Response<Map<String, Object>> storageList() {
        return Response.success(partition.listStorageBackends());
    }

    /**
     * 存储后端类型。
     *
     * @return 类型清单
     */
    @GetMapping("/storage/types")
    @Operation(summary = "存储后端类型", description = "支持的存储后端类型")
    @ApiOperationLog(description = "查询存储后端类型")
    public Response<List<String>> storageTypes() {
        return Response.success(types.storageTypes());
    }

    /**
     * 新建一个存储后端。
     *
     * @param req 后端配置
     * @return 建好的后端
     */
    @PostMapping("/storage/create")
    @Operation(summary = "新建存储后端", description = "新建一个存储后端")
    @ApiOperationLog(description = "新建存储后端")
    public Response<StorageBackendVO> storageCreate(@RequestBody @Valid StorageBackendSaveReqVO req) {
        return Response.success(partition.createStorageBackend(req));
    }

    /**
     * 改一个存储后端。
     *
     * @param req 后端配置 + ID
     * @return 改完的后端
     */
    @PostMapping("/storage/update")
    @Operation(summary = "修改存储后端", description = "按 ID 修改存储后端")
    @ApiOperationLog(description = "修改存储后端")
    public Response<StorageBackendVO> storageUpdate(@RequestBody @Valid StorageBackendSaveReqVO req) {
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setId(req.getId());
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setStatus(req.getStatus());
        save.setIsDefault(req.getIsDefault());
        Map<String, Object> config = new LinkedHashMap<>();
        putIfPresent(config, "provider", req.getProvider());
        Map<String, Object> connection = new LinkedHashMap<>();
        if (req.getConfig() != null) {
            putIfPresent(connection, "mode", req.getConfig().getMode());
            putIfPresent(connection, "endpoint", req.getConfig().getEndpoint());
            putIfPresent(connection, "region", req.getConfig().getRegion());
            putIfPresent(connection, "accessKeyId", req.getConfig().getAccessKeyId());
            putIfPresent(connection, "bucketName", req.getConfig().getBucketName());
            putIfPresent(connection, "pathPrefix", req.getConfig().getPathPrefix());
            putIfPresent(connection, "appId", req.getConfig().getAppId());
        }
        config.put("connection", connection);
        save.setConfig(config);
        return Response.success(partition.toStorageBackend(engine.update(save)));
    }

    /**
     * 删一个存储后端。
     *
     * @param req 配置 ID
     * @return true = 删掉了
     */
    @PostMapping("/storage/delete")
    @Operation(summary = "删除存储后端", description = "按 ID 删除存储后端")
    @ApiOperationLog(description = "删除存储后端")
    public Response<Boolean> storageDelete(@RequestBody @Valid EngineIdReqVO req) {
        return Response.success(engine.delete(req.getId()));
    }

    /**
     * 设默认存储后端。
     *
     * @param req 配置 ID
     * @return true = 设上了
     */
    @PostMapping("/storage/set-default")
    @Operation(summary = "设默认存储后端", description = "把某个存储后端设为默认")
    @ApiOperationLog(description = "设置默认存储后端")
    public Response<Boolean> storageSetDefault(@RequestBody @Valid EngineIdReqVO req) {
        return Response.success(engine.setDefault(req.getId()));
    }

    /**
     * 测存储后端的连通性（带超时）。
     *
     * @param req 草稿配置或已存 ID
     * @return 探测结果
     */
    @PostMapping("/storage/test")
    @Operation(summary = "存储后端连通性测试", description = "测存储后端能不能连上（带超时保护）")
    @ApiOperationLog(description = "存储后端连通性测试")
    public Response<EngineTestResultVO> storageTest(@RequestBody EngineTestReqVO req) {
        return Response.success(testEngine(req));
    }

    // ================================================================ 沙箱（G-25…G-31）

    /**
     * 沙箱配置清单。
     *
     * @return 配置清单
     */
    @PostMapping("/sandbox/config/list")
    @Operation(summary = "沙箱配置列表", description = "列出沙箱配置")
    @ApiOperationLog(description = "查询沙箱配置列表")
    public Response<Map<String, Object>> sandboxConfigList() {
        return Response.success(partition.listSandboxConfigs());
    }

    /**
     * 新建一个沙箱配置。
     *
     * @param req 配置内容
     * @return 建好的配置
     */
    @PostMapping("/sandbox/config/create")
    @Operation(summary = "新建沙箱配置", description = "新建一个沙箱配置")
    @ApiOperationLog(description = "新建沙箱配置")
    public Response<SandboxConfigRecordVO> sandboxConfigCreate(
            @RequestBody @Valid SandboxConfigSaveReqVO req) {
        return Response.success(partition.createSandboxConfig(req));
    }

    /**
     * 改一个沙箱配置。
     *
     * @param req 配置内容 + ID
     * @return 改完的配置
     */
    @PostMapping("/sandbox/config/update")
    @Operation(summary = "修改沙箱配置", description = "按 ID 修改沙箱配置")
    @ApiOperationLog(description = "修改沙箱配置")
    public Response<SandboxConfigRecordVO> sandboxConfigUpdate(
            @RequestBody @Valid SandboxConfigSaveReqVO req) {
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setId(req.getId());
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setConfig(req.getConfig());
        return Response.success(partition.toSandboxConfig(engine.update(save)));
    }

    /**
     * 删一个沙箱配置。
     *
     * @param req 配置 ID
     * @return true = 删掉了
     */
    @PostMapping("/sandbox/config/delete")
    @Operation(summary = "删除沙箱配置", description = "按 ID 删除沙箱配置")
    @ApiOperationLog(description = "删除沙箱配置")
    public Response<Boolean> sandboxConfigDelete(@RequestBody @Valid EngineIdReqVO req) {
        return Response.success(engine.delete(req.getId()));
    }

    /**
     * 沙箱库存（有多少个沙箱在跑）。
     *
     * <p>⚠️ smartqa 现在<b>没有</b>沙箱运行时，所以永远返回 {@code unverifiable=true} ——
     * 如实说「查不到」，比给一个假的 0 强（假的 0 会让人以为沙箱都被清了）。
     *
     * @param id 沙箱配置 ID
     * @return 库存信息
     */
    @GetMapping("/sandbox/config/inventory")
    @Operation(summary = "沙箱库存", description = "查某个沙箱配置下还挂着多少沙箱（当前无沙箱运行时，返回 unverifiable）")
    @ApiOperationLog(description = "查询沙箱库存")
    public Response<Map<String, Object>> sandboxInventory(@RequestParam(value = "id", required = false) String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sandboxCount", 0);
        out.put("unverifiable", true);
        out.put("userSandboxCount", 0);
        return Response.success(out);
    }

    /**
     * 沙箱探活。
     *
     * <p>⚠️ <b>当前未实现</b>：smartqa 没有沙箱运行时，这个接口恒返回
     * {@code ok=false} + 空 {@code checks} —— 不是「探活失败」，是「压根没探」。
     *
     * @param req 配置或配置 ID
     * @return 探测结果
     */
    @PostMapping("/sandbox/check")
    @Operation(summary = "沙箱探活", description = "测沙箱能不能用（当前未实现：无沙箱运行时，恒返回 ok=false）")
    @ApiOperationLog(description = "沙箱探活")
    public Response<Map<String, Object>> sandboxCheck(@RequestBody SandboxCheckReqVO req) {
        Map<String, Object> config = req.getConfig();
        if (config == null && req.getConfigId() != null) {
            EngineConfigVO row = engine.detail(req.getConfigId());
            config = row.getConfig();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        String provider = config == null ? null : String.valueOf(config.get("sandboxType"));
        out.put("ok", false);
        out.put("provider", provider);
        out.put("checks", List.of());
        out.put("capabilities", new LinkedHashMap<String, Object>());
        return Response.success(out);
    }

    /**
     * 查沙箱模板。
     *
     * <p>⚠️ 没有沙箱运行时 → 模板列表为空、{@code provisioned=false}。
     *
     * @param req 查询条件
     * @return 模板清单
     */
    @PostMapping("/sandbox/template/query")
    @Operation(summary = "沙箱模板查询", description = "查沙箱模板（当前无沙箱运行时，返回空清单）")
    @ApiOperationLog(description = "查询沙箱模板")
    public Response<Map<String, Object>> sandboxTemplateQuery(@RequestBody SandboxCheckReqVO req) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("templates", new ArrayList<>());
        out.put("provisioned", false);
        return Response.success(out);
    }

    // ================================================================ 联网搜索（G-32…G-38）

    /**
     * 联网搜索供应商清单。
     *
     * @return 供应商清单
     */
    @PostMapping("/web-search/list")
    @Operation(summary = "联网搜索供应商列表", description = "列出已配置的联网搜索供应商")
    @ApiOperationLog(description = "查询联网搜索供应商列表")
    public Response<List<WebSearchProviderVO>> webSearchList() {
        return Response.success(partition.listWebSearchProviders());
    }

    /**
     * 联网搜索供应商类型。
     *
     * @return 类型元数据
     */
    @GetMapping("/web-search/types")
    @Operation(summary = "联网搜索供应商类型", description = "支持的联网搜索供应商类型")
    @ApiOperationLog(description = "查询联网搜索供应商类型")
    public Response<List<WebSearchProviderTypeInfoVO>> webSearchTypes() {
        return Response.success(types.webSearchTypes());
    }

    /**
     * 新建一个联网搜索供应商。
     *
     * @param req 供应商配置
     * @return 建好的供应商
     */
    @PostMapping("/web-search/create")
    @Operation(summary = "新建联网搜索供应商", description = "新建一个联网搜索供应商")
    @ApiOperationLog(description = "新建联网搜索供应商")
    public Response<WebSearchProviderVO> webSearchCreate(@RequestBody @Valid WebSearchProviderSaveReqVO req) {
        return Response.success(partition.createWebSearchProvider(req));
    }

    /**
     * 改一个联网搜索供应商。
     *
     * @param req 供应商配置 + ID
     * @return 改完的供应商
     */
    @PostMapping("/web-search/update")
    @Operation(summary = "修改联网搜索供应商", description = "按 ID 修改联网搜索供应商")
    @ApiOperationLog(description = "修改联网搜索供应商")
    public Response<WebSearchProviderVO> webSearchUpdate(@RequestBody @Valid WebSearchProviderSaveReqVO req) {
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setId(req.getId());
        save.setName(req.getName());
        save.setDescription(req.getDescription());
        save.setIsDefault(req.getIsDefault());
        Map<String, Object> config = new LinkedHashMap<>();
        putIfPresent(config, "provider", req.getProvider());
        putIfPresent(config, "description", req.getDescription());
        config.put("parameters", req.getParameters() == null ? new LinkedHashMap<>() : req.getParameters());
        save.setConfig(config);
        return Response.success(partition.toWebSearchProvider(engine.update(save)));
    }

    /**
     * 只改联网搜索供应商的展示属性。
     *
     * @param req ID + 展示属性
     * @return 改完的供应商
     */
    @PostMapping("/web-search/patch")
    @Operation(summary = "修改联网搜索供应商展示属性", description = "只改名字 / 说明 / 是否默认")
    @ApiOperationLog(description = "修改联网搜索供应商展示属性")
    public Response<WebSearchProviderVO> webSearchPatch(@RequestBody @Valid WebSearchProviderPatchReqVO req) {
        EngineConfigVO existing = engine.detail(req.getId());
        Map<String, Object> config = existing.getConfig() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(existing.getConfig());
        if (req.getName() != null) {
            config.put("name", req.getName());
        }
        if (req.getDescription() != null) {
            config.put("description", req.getDescription());
        }
        EngineSaveReqVO save = new EngineSaveReqVO();
        save.setId(req.getId());
        save.setName(req.getName() == null ? existing.getName() : req.getName());
        save.setDescription(req.getDescription());
        save.setIsDefault(req.getIsDefault());
        save.setConfig(config);
        return Response.success(partition.toWebSearchProvider(engine.update(save)));
    }

    /**
     * 删一个联网搜索供应商。
     *
     * @param req 配置 ID
     * @return true = 删掉了
     */
    @PostMapping("/web-search/delete")
    @Operation(summary = "删除联网搜索供应商", description = "按 ID 删除联网搜索供应商")
    @ApiOperationLog(description = "删除联网搜索供应商")
    public Response<Boolean> webSearchDelete(@RequestBody @Valid EngineIdReqVO req) {
        return Response.success(engine.delete(req.getId()));
    }

    /**
     * 测联网搜索供应商的连通性（带超时）。
     *
     * @param req 草稿配置或已存 ID
     * @return 探测结果
     */
    @PostMapping("/web-search/test")
    @Operation(summary = "联网搜索连通性测试", description = "测联网搜索供应商能不能连上（带超时保护）")
    @ApiOperationLog(description = "联网搜索连通性测试")
    public Response<EngineTestResultVO> webSearchTest(@RequestBody EngineTestReqVO req) {
        return Response.success(testEngine(req));
    }

    // ================================================================ 内部

    /**
     * 通用探测：草稿配置优先，没给就用已存的。
     *
     * <p>⚠️ 探测一律带超时（默认 4 秒）。
     */
    private EngineTestResultVO testEngine(EngineTestReqVO req) {
        String url = findProbeUrl(req.getConfig());
        if (url == null && req.getId() != null && !req.getId().isBlank()) {
            EngineConfigVO saved = engine.detail(req.getId());
            url = findProbeUrl(saved.getConfig());
        }
        if (url == null || url.isBlank()) {
            return EngineTestResultVO.builder()
                    .ok(false)
                    .message("没填地址，测不了")
                    .elapsedMs(0L)
                    .build();
        }
        ToolboxProbeService.ProbeOutcome outcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                url, "GET", Map.of(), null, null, ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS));
        return EngineTestResultVO.builder()
                .ok(outcome.ok())
                .message(outcome.ok() ? "连上了" : outcome.error())
                .statusCode(outcome.statusCode())
                .elapsedMs(outcome.elapsedMs())
                .build();
    }

    /**
     * 在配置体里找探测地址 —— 顶层优先，找不到就往下递归。
     *
     * <p>⚠️ <b>必须递归</b>：各分区把地址存的位置不一样 —— 向量库在
     * {@code connectionConfig.url}、存储后端在 {@code connection.endpoint}、
     * 联网搜索在 {@code parameters.baseUrl}。只查顶层的话，三个 test 端点
     * 恒返回「没填地址，测不了」，用户明明填了地址却测不了。
     */
    private static String findProbeUrl(Object node) {
        if (!(node instanceof Map<?, ?> map)) {
            return null;
        }
        for (String key : PROBE_URL_KEYS) {
            Object candidate = map.get(key);
            if (candidate != null) {
                String text = String.valueOf(candidate).trim();
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        for (Object value : map.values()) {
            String nested = findProbeUrl(value);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    /**
     * 解析引擎配置（从分区表读；密钥只给掩码）
     */
    private ParserEngineConfigVO parserConfig() {
        EngineConfigVO row = null;
        for (EngineConfigVO candidate : engine.listByCategory(ToolboxEngineConfigService.CATEGORY_PARSER)) {
            row = candidate;
            break;
        }
        ParserEngineConfigVO config = new ParserEngineConfigVO();
        if (row == null) {
            return config;
        }
        Map<String, Object> body = row.getConfig() == null ? Map.of() : row.getConfig();
        config.setDocreaderAddr(asString(body.get("docreaderAddr")));
        config.setDocreaderTransport(asString(body.get("docreaderTransport")));
        config.setMineruEndpoint(asString(body.get("mineruEndpoint")));
        config.setMineruTier(asString(body.get("mineruTier")));
        config.setMineruModel(asString(body.get("mineruModel")));
        config.setMineruEffort(asString(body.get("mineruEffort")));
        config.setMineruVlmServerUrl(asString(body.get("mineruVlmServerUrl")));
        config.setMineruParseMethod(asString(body.get("mineruParseMethod")));
        config.setMineruLanguage(asString(body.get("mineruLanguage")));
        config.setMineruCloudModel(asString(body.get("mineruCloudModel")));
        config.setMineruCloudLanguage(asString(body.get("mineruCloudLanguage")));
        config.setPaddleocrVlEndpoint(asString(body.get("paddleocrVlEndpoint")));
        config.setPaddleocrVlCloudModel(asString(body.get("paddleocrVlCloudModel")));
        // ⚠️ 和写入侧对齐:布尔开关以前读不回来(前端刷新后开关全灭),密钥以前读不回来
        //    (永远 null,前端没法显示「已配置」)。密钥这里拿到的是**掩码** ——
        //    extractSecrets 写库时已经把明文换成掩码了,凭据表里才是真值。
        config.setMineruEnableFormula(asBoolean(body.get("mineruEnableFormula")));
        config.setMineruEnableTable(asBoolean(body.get("mineruEnableTable")));
        config.setMineruEnableOcr(asBoolean(body.get("mineruEnableOcr")));
        config.setMineruCloudEnableFormula(asBoolean(body.get("mineruCloudEnableFormula")));
        config.setMineruCloudEnableTable(asBoolean(body.get("mineruCloudEnableTable")));
        config.setMineruCloudEnableOcr(asBoolean(body.get("mineruCloudEnableOcr")));
        config.setPaddleocrVlUseSealRecognition(asBoolean(body.get("paddleocrVlUseSealRecognition")));
        config.setPaddleocrVlUseChartRecognition(asBoolean(body.get("paddleocrVlUseChartRecognition")));
        config.setPaddleocrVlCloudUseSealRecognition(asBoolean(body.get("paddleocrVlCloudUseSealRecognition")));
        config.setPaddleocrVlCloudUseChartRecognition(asBoolean(body.get("paddleocrVlCloudUseChartRecognition")));
        config.setMineruApiKey(asString(body.get("mineruApiKey")));
        config.setMineruServerApiKey(asString(body.get("mineruServerApiKey")));
        config.setPaddleocrVlCloudToken(asString(body.get("paddleocrVlCloudToken")));
        return config;
    }

    /**
     * docreader 能不能连上（带超时）
     */
    private boolean docreaderReachable(ParserEngineConfigVO config) {
        if (config == null || config.getDocreaderAddr() == null || config.getDocreaderAddr().isBlank()) {
            return false;
        }
        String addr = config.getDocreaderAddr();
        String url = addr.startsWith("http") ? addr : "http://" + addr;
        ToolboxProbeService.ProbeOutcome outcome = probe.probe(new ToolboxProbeService.ProbeRequest(
                url, "GET", Map.of(), null, null, ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS));
        return outcome.ok();
    }
}

package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.model.vo.toolbox.DownloadTaskVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.OllamaModelVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.OllamaStatusVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ollama 分区服务 —— 本地模型运行时的状态 / 已装模型 / 下载。
 *
 * <p>⚠️ <b>所有对 Ollama 的调用都有超时</b>（默认 4 秒，探测用；下载是长任务，
 * 单独用流式读取 + 进度上报，不受探测超时约束）。
 */
@Service
public class ToolboxOllamaService {

    /**
     * 默认 Ollama 地址
     */
    public static final String DEFAULT_BASE_URL = "http://127.0.0.1:11434";
    /**
     * 分区里 Ollama 配置的唯一键
     */
    public static final String CODE_OLLAMA = "ollama";
    private static final Logger log = LoggerFactory.getLogger(ToolboxOllamaService.class);
    private final ToolboxEngineConfigService engine;

    /**
     * 探测服务（复用同一个实例 —— 每次 new 会多起一个线程池）
     */
    private final ToolboxProbeService probeService;

    /**
     * 下载任务（内存）：taskId → 任务
     *
     * <p>⚠️ <b>未持久化，重启即丢</b> —— 下载到一半重启，进度全没。
     */
    private final Map<String, DownloadTaskVO> tasks = new ConcurrentHashMap<>();

    /**
     * 下载线程池 —— 下载是长任务，不能占着请求线程
     */
    private final ExecutorService downloadExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "toolbox-ollama-pull");
        t.setDaemon(true);
        return t;
    });

    public ToolboxOllamaService(ToolboxEngineConfigService engine, ToolboxProbeService probeService) {
        this.engine = engine;
        this.probeService = probeService;
    }

    /**
     * Ollama 服务状态。
     *
     * @return 连不上也是正常返回（{@code available=false} + 原因）
     */
    public OllamaStatusVO status() {
        String baseUrl = baseUrl();
        ToolboxProbeService.ProbeOutcome outcome = probe(new ToolboxProbeService.ProbeRequest(
                baseUrl + "/api/version", "GET", Map.of(), null, null,
                ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS));
        if (!outcome.ok()) {
            return OllamaStatusVO.builder()
                    .available(false)
                    .error(outcome.error())
                    .baseUrl(baseUrl)
                    .build();
        }
        String version = null;
        try {
            JsonNode root = JsonUtilHolder.mapper().readTree(outcome.body());
            version = root == null || root.get("version") == null ? null : root.get("version").asText();
        } catch (Exception e) {
            log.debug("[toolbox-ollama] 版本号解析失败: {}", e.getMessage());
        }
        return OllamaStatusVO.builder()
                .available(true)
                .version(version)
                .baseUrl(baseUrl)
                .build();
    }

    /**
     * 列出已装的模型。
     *
     * @return 模型清单
     */
    public List<OllamaModelVO> listModels() {
        String baseUrl = baseUrl();
        ToolboxProbeService.ProbeOutcome outcome = probe(new ToolboxProbeService.ProbeRequest(
                baseUrl + "/api/tags", "GET", Map.of(), null, null,
                ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS));
        if (!outcome.ok()) {
            return List.of();
        }
        List<OllamaModelVO> out = new ArrayList<>();
        try {
            JsonNode root = JsonUtilHolder.mapper().readTree(outcome.body());
            JsonNode models = root == null ? null : root.get("models");
            if (models != null && models.isArray()) {
                for (JsonNode item : models) {
                    out.add(OllamaModelVO.builder()
                            .name(item.path("name").asText(null))
                            .size(item.path("size").asLong(0L))
                            .digest(item.path("digest").asText(null))
                            .modifiedAt(item.path("modified_at").asText(null))
                            .build());
                }
            }
        } catch (Exception e) {
            log.warn("[toolbox-ollama] 模型清单解析失败: {}", e.getMessage());
        }
        return out;
    }

    /**
     * 批量检查模型在不在本地。
     *
     * @param models 模型名
     * @return 模型名 → 在不在
     */
    public Map<String, Boolean> checkModels(List<String> models) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        if (models == null || models.isEmpty()) {
            return out;
        }
        Map<String, String> installed = new LinkedHashMap<>();
        listModels().forEach(m -> installed.put(m.getName(), "true"));
        // 「不带 tag」的请求也当装过（Ollama 会把 qwen3 当成 qwen3:latest）
        installed.keySet().forEach(name -> installed.putIfAbsent(name.split(":")[0], "true"));
        for (String model : models) {
            if (model == null || model.isBlank()) {
                continue;
            }
            out.put(model, installed.containsKey(model) || installed.containsKey(model.split(":")[0]));
        }
        return out;
    }

    /**
     * 启动一次模型下载（异步）。
     *
     * @param modelName 模型名
     * @return 任务信息
     */
    public DownloadTaskVO download(String modelName) {
        String taskId = "pull-" + modelName.replaceAll("[^A-Za-z0-9._-]", "_") + "-"
                + Long.toHexString(System.currentTimeMillis());
        DownloadTaskVO task = DownloadTaskVO.builder()
                .taskId(taskId)
                .modelName(modelName)
                .status("pending")
                .progress(0)
                .build();
        tasks.put(taskId, task);
        downloadExecutor.submit(() -> runPull(taskId, modelName));
        return task;
    }

    /**
     * 查下载进度。
     *
     * @param taskId 任务 ID
     * @return 任务信息
     */
    public DownloadTaskVO progress(String taskId) {
        return tasks.get(taskId);
    }

    /**
     * 列出所有下载任务
     */
    public List<DownloadTaskVO> taskList() {
        return new ArrayList<>(tasks.values());
    }

    // ------------------------------------------------------------------ 内部

    /**
     * 跑一次 pull（流式读 NDJSON 进度）
     */
    private void runPull(String taskId, String modelName) {
        String baseUrl = baseUrl();
        AtomicReference<DownloadTaskVO> current = new AtomicReference<>(tasks.get(taskId));
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/pull"))
                    .timeout(Duration.ofMinutes(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"" + modelName + "\",\"stream\":true}"))
                    .build();
            HttpResponse<java.io.InputStream> response = client.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() / 100 != 2) {
                update(taskId, "failed", 0, "Ollama 返回 HTTP " + response.statusCode());
                return;
            }
            update(taskId, "running", 0, null);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        JsonNode node = JsonUtilHolder.mapper().readTree(line);
                        String status = node.path("status").asText(null);
                        if (node.has("error")) {
                            update(taskId, "failed", 0, node.path("error").asText());
                            return;
                        }
                        int percent = 0;
                        if (node.has("total") && node.has("completed")) {
                            long total = node.path("total").asLong(0L);
                            long completed = node.path("completed").asLong(0L);
                            percent = total > 0 ? (int) Math.min(100, completed * 100 / total) : 0;
                        }
                        current.set(DownloadTaskVO.builder()
                                .taskId(taskId).modelName(modelName)
                                .status("running").progress(percent).build());
                        update(taskId, "running", percent, null);
                        if ("success".equalsIgnoreCase(status)) {
                            update(taskId, "success", 100, null);
                            return;
                        }
                    } catch (Exception e) {
                        log.debug("[toolbox-ollama] 进度行解析失败: {}", e.getMessage());
                    }
                }
            }
            update(taskId, "success", 100, null);
        } catch (Exception e) {
            log.warn("[toolbox-ollama] 下载失败({}): {}", modelName, e.getMessage());
            update(taskId, "failed", 0, e.getMessage());
        }
    }

    /**
     * 更新任务状态
     */
    private void update(String taskId, String status, int progress, String error) {
        DownloadTaskVO old = tasks.get(taskId);
        tasks.put(taskId, DownloadTaskVO.builder()
                .taskId(taskId)
                .modelName(old == null ? null : old.getModelName())
                .status(status)
                .progress(progress)
                .error(error)
                .build());
    }

    /**
     * Ollama 地址（从分区配置里读；没配用默认）
     */
    public String baseUrl() {
        com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO row = null;
        for (com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO candidate : engine.listAll()) {
            if (CODE_OLLAMA.equals(candidate.getCategory())) {
                row = candidate;
                break;
            }
        }
        if (row == null) {
            return DEFAULT_BASE_URL;
        }
        Map<String, Object> config = row.getConfig() == null ? Map.of() : row.getConfig();
        Object baseUrl = config.get("baseUrl");
        return baseUrl == null || String.valueOf(baseUrl).isBlank()
                ? DEFAULT_BASE_URL : String.valueOf(baseUrl);
    }

    /**
     * 探一下
     */
    private ToolboxProbeService.ProbeOutcome probe(ToolboxProbeService.ProbeRequest request) {
        return probeService.probe(request);
    }

    /**
     * JSON mapper 的小 holder（避开循环依赖）
     */
    private static final class JsonUtilHolder {
        static tools.jackson.databind.ObjectMapper mapper() {
            return com.smartqa.common.utils.JsonUtil.mapper();
        }
    }
}

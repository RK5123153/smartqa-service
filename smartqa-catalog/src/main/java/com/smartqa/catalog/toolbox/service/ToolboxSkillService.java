package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxSkillCatalogDO;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxSkillInstallDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxEngineConfigMapper;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxSkillCatalogMapper;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxSkillInstallMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 技能目录服务 —— 技能的「注册 → 安装 → 查看文件 → 删除」生命周期。
 *
 * <p><b>包体存在哪</b>：本地目录（{@code app.toolbox.skill-bundle-dir}，默认 {@code ./data/toolbox/skills}），
 * 库里只留摘要（{@code bundle_sha256}）和来源。
 *
 * <p>⚠️ <b>装到沙箱</b>：本期只落<b>安装记录</b>（装到哪个沙箱配置、什么版本、摘要多少）。
 * smartqa 现在还没有真正的沙箱运行时，所以「把技能真的铺到沙箱里」这一步还没接 ——
 * 记录先立起来，沙箱那边接上之后按记录补齐即可。
 */
@Service
public class ToolboxSkillService {

    private static final Logger log = LoggerFactory.getLogger(ToolboxSkillService.class);

    /**
     * 技能包体积上限（20MB）
     */
    private static final int MAX_BUNDLE_BYTES = 20 * 1024 * 1024;

    /**
     * 单个文件内容返回上限（1MB）
     */
    private static final int MAX_FILE_CONTENT_BYTES = 1024 * 1024;

    /**
     * zip 魔数
     */
    private static final byte[] ZIP_MAGIC = {'P', 'K', 3, 4};

    private final ToolboxSkillCatalogMapper catalogMapper;

    private final ToolboxSkillInstallMapper installMapper;

    private final ToolboxEngineConfigMapper engineMapper;

    private final ToolboxProbeService probe;

    /**
     * 技能包存放目录
     */
    private final Path bundleDir;

    public ToolboxSkillService(ToolboxSkillCatalogMapper catalogMapper,
                               ToolboxSkillInstallMapper installMapper,
                               ToolboxEngineConfigMapper engineMapper,
                               ToolboxProbeService probe,
                               @Value("${app.toolbox.skill-bundle-dir:./data/toolbox/skills}") String bundleDir) {
        this.catalogMapper = catalogMapper;
        this.installMapper = installMapper;
        this.engineMapper = engineMapper;
        this.probe = probe;
        this.bundleDir = Paths.get(bundleDir).toAbsolutePath().normalize();
    }

    // ------------------------------------------------------------------ 读

    /**
     * 像不像 zip
     */
    private static boolean looksLikeZip(byte[] content) {
        if (content.length < ZIP_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < ZIP_MAGIC.length; i++) {
            if (content[i] != ZIP_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 从 URL 里取文件名
     */
    private static String fileNameOf(String url) {
        String path = url;
        int q = path.indexOf('?');
        if (q > 0) {
            path = path.substring(0, q);
        }
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.isBlank() ? "skill.zip" : name;
    }

    // ------------------------------------------------------------------ 注册 / 安装 / 删除

    /**
     * 名字 → 安全的短标识
     */
    static String slugify(String name) {
        if (name == null) {
            return "skill";
        }
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            return "skill";
        }
        return slug.length() > 24 ? slug.substring(0, 24) : slug;
    }

    /**
     * sha-256 摘要（十六进制）
     */
    static String sha256Hex(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用:" + e.getMessage(), e);
        }
    }

    /**
     * 是不是二进制（按扩展名 + 是否有 NUL 字节判断）
     */
    private static boolean isBinary(String path, byte[] content) {
        String lower = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".pdf") || lower.endsWith(".zip")
                || lower.endsWith(".woff") || lower.endsWith(".woff2") || lower.endsWith(".ico")) {
            return true;
        }
        int limit = Math.min(content.length, 1024);
        for (int i = 0; i < limit; i++) {
            if (content[i] == 0) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ 文件

    /**
     * 猜 MIME 类型
     */
    private static String mediaType(String path) {
        String lower = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".json")) {
            return "application/json";
        }
        if (lower.endsWith(".md")) {
            return "text/markdown";
        }
        if (lower.endsWith(".txt")) {
            return "text/plain";
        }
        if (lower.endsWith(".py")) {
            return "text/x-python";
        }
        if (lower.endsWith(".yml") || lower.endsWith(".yaml")) {
            return "text/yaml";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".pdf")) {
            return "application/pdf";
        }
        return "application/octet-stream";
    }

    /**
     * Instant → ISO-8601
     */
    static String format(Instant instant) {
        return instant == null ? null : DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    // ------------------------------------------------------------------ 内部

    /**
     * 技能目录清单（带安装记录）
     */
    public List<SkillCatalogItemVO> catalogList() {
        List<ToolboxSkillCatalogDO> rows = catalogMapper.listAll();
        return rows.stream().map(row -> {
            List<SkillInstallVO> installs = installMapper.listByCatalog(row.getId()).stream()
                    .map(this::toInstallVO)
                    .toList();
            return SkillCatalogItemVO.builder()
                    .id(String.valueOf(row.getId()))
                    .name(row.getName())
                    .version(row.getVersion())
                    .description(row.getDescription())
                    .bundleSha256(row.getBundleSha256())
                    .createTime(format(row.getCreateTime()))
                    .updateTime(format(row.getUpdateTime()))
                    .installations(installs)
                    .build();
        }).toList();
    }

    /**
     * 技能清单（{@code POST /v13/toolbox/skill/list}）。
     *
     * <p>⚠️ {@code skillsAvailable=false} 时前端要隐藏 / 置灰技能 UI。
     */
    public SkillListVO skillList(String sandboxConfigId) {
        boolean available = !engineMapper.listByCategory("sandbox").isEmpty();
        List<ToolboxSkillCatalogDO> rows = catalogMapper.listAll();
        if (sandboxConfigId != null && !sandboxConfigId.isBlank()) {
            // 指定了沙箱配置 → 只给「装在这个沙箱上」的技能
            List<ToolboxSkillCatalogDO> all = rows;
            rows = all.stream()
                    .filter(row -> installMapper.listByCatalog(row.getId()).stream()
                            .anyMatch(i -> sandboxConfigId.equals(i.getSandboxConfigId())))
                    .toList();
        }
        List<SkillInfoVO> skills = rows.stream()
                .map(row -> SkillInfoVO.builder().name(row.getName()).description(row.getDescription()).build())
                .toList();
        return SkillListVO.builder().skills(skills).skillsAvailable(available).build();
    }

    /**
     * 注册一个技能包（按 URL 拉下来）。
     *
     * @param source 技能包地址
     * @return 注册结果
     */
    public SkillRegisterResultVO register(String source) {
        String url = source == null ? "" : source.trim();
        if (url.isEmpty()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "技能包地址不能为空");
        }
        ToolboxProbeService.DownloadOutcome outcome =
                probe.download(url, ToolboxProbeService.DEFAULT_TIMEOUT_MILLIS, MAX_BUNDLE_BYTES);
        if (!outcome.ok()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CONNECT_FAILED.getErrorCode(),
                    "技能包拉不下来:" + outcome.error());
        }
        byte[] bundle = outcome.content();
        if (bundle == null || bundle.length == 0) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CONNECT_FAILED.getErrorCode(),
                    "技能包是空的");
        }
        if (!looksLikeZip(bundle)) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CONNECT_FAILED.getErrorCode(),
                    "技能包不是 zip 格式");
        }

        String fileName = fileNameOf(url);
        String name = fileName.replaceAll("\\.zip$", "");
        String code = "skill-" + slugify(name) + "-" + Long.toHexString(System.currentTimeMillis());
        String sha256 = sha256Hex(bundle);
        Map<String, String> manifest = readManifest(bundle);
        if (manifest.get("name") != null && !manifest.get("name").isBlank()) {
            name = manifest.get("name");
        }
        String version = manifest.get("version");
        String description = manifest.get("description");

        storeBundle(code, bundle);

        ToolboxSkillCatalogDO row = ToolboxSkillCatalogDO.builder()
                .code(code)
                .name(name)
                .version(version)
                .description(description)
                .bundleSha256(sha256)
                .source(url)
                .deleted(false)
                .build();
        catalogMapper.insert(row);
        ToolboxSkillCatalogDO saved = catalogMapper.selectByCode(code);

        log.info("[toolbox-skill] 注册技能: {} ({} 字节, sha256={})", name, bundle.length, sha256);
        return SkillRegisterResultVO.builder()
                .id(String.valueOf(saved.getId()))
                .name(saved.getName())
                .version(saved.getVersion())
                .description(saved.getDescription())
                .build();
    }

    /**
     * 把技能装到一批沙箱配置上 —— 落安装记录。
     *
     * @return 装成功 / 装失败的映射（sandboxConfigId → 技能 ID / 错误原因）
     */
    public Map<String, Object> install(SkillInstallReqVO req) {
        ToolboxSkillCatalogDO skill = requireById(req.getCatalogId());
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, String> installs = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        List<String> targets = req.getSandboxConfigIds() == null ? List.of() : req.getSandboxConfigIds();
        for (String sandboxConfigId : targets) {
            if (sandboxConfigId == null || sandboxConfigId.isBlank()) {
                errors.put(String.valueOf(sandboxConfigId), "沙箱配置 ID 为空");
                continue;
            }
            try {
                installMapper.upsert(ToolboxSkillInstallDO.builder()
                        .catalogId(skill.getId())
                        .sandboxConfigId(sandboxConfigId)
                        .sandboxConfigName(req.getSandboxConfigNames() == null
                                ? null : req.getSandboxConfigNames().get(sandboxConfigId))
                        .sandboxType(null)
                        .status("installed")
                        .enabled(true)
                        .error(null)
                        .version(skill.getVersion())
                        .bundleSha256(skill.getBundleSha256())
                        .build());
                installs.put(sandboxConfigId, String.valueOf(skill.getId()));
            } catch (RuntimeException e) {
                log.warn("[toolbox-skill] 装到 {} 失败: {}", sandboxConfigId, e.getMessage());
                errors.put(sandboxConfigId, e.getMessage());
            }
        }
        result.put("installs", installs);
        result.put("errors", errors);
        return result;
    }

    /**
     * 删一个技能（连带删掉它的安装记录和包体）。
     *
     * @return true = 删掉了
     */
    public boolean delete(String catalogId) {
        ToolboxSkillCatalogDO skill = requireById(catalogId);
        installMapper.softDeleteByCatalog(skill.getId());
        boolean deleted = catalogMapper.softDelete(skill.getId()) > 0;
        if (deleted) {
            deleteBundle(skill.getCode());
        }
        return deleted;
    }

    /**
     * 列出技能包里的文件
     */
    public List<SkillFileVO> fileList(String catalogId) {
        ToolboxSkillCatalogDO skill = requireById(catalogId);
        List<SkillFileVO> out = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : readEntries(skill.getCode()).entrySet()) {
            out.add(SkillFileVO.builder()
                    .path(entry.getKey())
                    .size((long) entry.getValue().length)
                    .build());
        }
        return out;
    }

    /**
     * 读技能包里的一个文件。
     *
     * @param catalogId 技能 ID
     * @param path      包内相对路径
     * @return 文件内容（文本给 UTF-8，二进制给 base64）
     */
    public SkillFileContentVO fileContent(String catalogId, String path) {
        ToolboxSkillCatalogDO skill = requireById(catalogId);
        if (path == null || path.isBlank()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "文件路径不能为空");
        }
        Map<String, byte[]> entries = readEntries(skill.getCode());
        byte[] content = entries.get(path);
        if (content == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "文件不存在:" + path);
        }
        boolean binary = isBinary(path, content);
        boolean truncated = content.length > MAX_FILE_CONTENT_BYTES;
        byte[] limited = content;
        if (truncated) {
            limited = new byte[MAX_FILE_CONTENT_BYTES];
            System.arraycopy(content, 0, limited, 0, MAX_FILE_CONTENT_BYTES);
        }
        SkillFileContentVO.SkillFileContentVOBuilder builder = SkillFileContentVO.builder()
                .path(path)
                .size((long) content.length)
                .binary(binary)
                .truncated(truncated)
                .mediaType(mediaType(path));
        if (binary) {
            return builder.encoding("base64")
                    .content(Base64.getEncoder().encodeToString(limited))
                    .build();
        }
        return builder.encoding("utf-8")
                .content(new String(limited, StandardCharsets.UTF_8))
                .build();
    }

    /**
     * 按 id 查技能，查不到抛 20070
     */
    private ToolboxSkillCatalogDO requireById(String catalogId) {
        Long pk;
        try {
            pk = Long.parseLong(catalogId == null ? "" : catalogId.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND);
        }
        ToolboxSkillCatalogDO row = catalogMapper.selectById(pk);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND);
        }
        return row;
    }

    /**
     * 安装记录 → 出参
     */
    private SkillInstallVO toInstallVO(ToolboxSkillInstallDO row) {
        return SkillInstallVO.builder()
                .skillId(String.valueOf(row.getCatalogId()))
                .sandboxConfigId(row.getSandboxConfigId())
                .sandboxConfigName(row.getSandboxConfigName())
                .sandboxType(row.getSandboxType())
                .status(row.getStatus())
                .enabled(row.getEnabled())
                .error(row.getError())
                .version(row.getVersion())
                .bundleSha256(row.getBundleSha256())
                .served(null)
                .updateTime(format(row.getUpdateTime()))
                .build();
    }

    /**
     * 包体落盘
     */
    private void storeBundle(String code, byte[] bundle) {
        try {
            Files.createDirectories(bundleDir);
            Files.write(bundleDir.resolve(code + ".zip"), bundle);
        } catch (IOException e) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CONNECT_FAILED.getErrorCode(),
                    "技能包保存失败:" + e.getMessage());
        }
    }

    /**
     * 删包体
     */
    private void deleteBundle(String code) {
        try {
            Files.deleteIfExists(bundleDir.resolve(code + ".zip"));
        } catch (IOException e) {
            log.warn("[toolbox-skill] 删技能包失败({}): {}", code, e.getMessage());
        }
    }

    /**
     * 读包体里的所有文件（路径 → 内容）
     */
    private Map<String, byte[]> readEntries(String code) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        Path path = bundleDir.resolve(code + ".zip");
        if (!Files.exists(path)) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "技能包不存在");
        }
        try (InputStream in = Files.newInputStream(path);
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                out.put(entry.getName(), zip.readAllBytes());
            }
        } catch (IOException e) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(),
                    "技能包读取失败:" + e.getMessage());
        }
        return out;
    }

    /**
     * 读包里的清单文件（skill.json / manifest.json）
     */
    private Map<String, String> readManifest(byte[] bundle) {
        Map<String, String> out = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bundle))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (!"skill.json".equals(name) && !"manifest.json".equals(name)) {
                    continue;
                }
                byte[] content = zip.readAllBytes();
                Map<?, ?> parsed = JsonUtil.mapper().readValue(content, Map.class);
                parsed.forEach((k, v) -> out.put(String.valueOf(k), v == null ? null : String.valueOf(v)));
                break;
            }
        } catch (Exception e) {
            log.debug("[toolbox-skill] 包里没有可读的清单: {}", e.getMessage());
        }
        return out;
    }
}

package com.smartqa.chat.artifact.support;

import java.util.*;

/**
 * 产物的<b>分类扩展名白名单</b> —— 契约 §5.4 定死的。
 *
 * <p>⚠️ <b>白名单只在这里定义一次</b>:上传/入库时判格式、列表按 {@code fileTypes} 过滤、
 * 分类接口(B-5)返可选的扩展名 —— 三处都以这里为准,加一种格式只改这一处。
 *
 * <p>⚠️ <b>前端占位页只有 4 个分类 tab</b>(全部/文档/图片/表格),WeKnora 有 7 个 ——
 * <b>后端按扩展名白名单过滤</b>,前端后补分类 tab 时接口不用改。
 *
 * <p>⚠️ <b>白名单里的扩展名不一定都能在线预览</b>:
 * {@code docx} / {@code xlsx} / {@code pptx} 这些是二进制,预览接口会返
 * {@code ARTIFACT_TYPE_NOT_SUPPORTED}(20046) —— 能下载,不能在线看。
 */
public final class ArtifactCategories {

    /**
     * 分类 → 扩展名(小写、不带点)。
     *
     * <p>⚠️ 用 {@link Map#of} 的话迭代顺序不确定 —— 这里要的是稳定的顺序(前端 tab 顺序),
     * 所以用 {@code LinkedHashMap} 显式排好。
     */
    private static final Map<String, List<String>> CATEGORY_EXTENSIONS = Map.of(
            "document", List.of("pdf", "doc", "docx", "md", "txt", "rtf", "odt"),
            "spreadsheet", List.of("xlsx", "xls", "csv", "tsv", "ods"),
            "presentation", List.of("pptx", "ppt", "key", "odp"),
            "image", List.of("png", "jpg", "jpeg", "gif", "svg", "webp", "bmp", "avif",
                    "tif", "tiff", "heic", "heif", "apng"),
            "web", List.of("html", "htm"),
            "data", List.of("json", "xml", "yaml", "yml", "zip"));

    /**
     * 能当文本读出来做在线预览的扩展名。
     *
     * <p>⚠️ <b>PDF 不在里面</b>:PDF 是二进制,不当文本读(前端拿下载端点自己渲染),
     * 预览接口对 PDF 返 {@code content=null} 而不是报错。
     */
    private static final Set<String> TEXT_PREVIEW_EXTENSIONS = Set.of(
            "md", "markdown", "txt", "csv", "tsv", "json", "xml", "yaml", "yml",
            "html", "htm", "svg", "log", "sql", "js", "css");

    private ArtifactCategories() {
    }

    /**
     * 全部白名单扩展名(去重,顺序稳定)
     */
    public static List<String> allExtensions() {
        Set<String> all = new LinkedHashSet<>();
        CATEGORY_EXTENSIONS.values().forEach(all::addAll);
        return List.copyOf(all);
    }

    /**
     * 分类 → 扩展名(只读视图)
     */
    public static Map<String, List<String>> categoryExtensions() {
        return CATEGORY_EXTENSIONS;
    }

    /**
     * 这个扩展名在白名单里吗。
     *
     * <p>⚠️ <b>比较前先转小写、去掉前导的点</b>:前端可能传 {@code ".PDF"} 或 {@code "PDF"}。
     */
    public static boolean isWhitelisted(String extension) {
        return extension != null
                && allExtensions().contains(normalize(extension));
    }

    /**
     * 这个扩展名能不能当文本预览。
     */
    public static boolean isTextPreviewable(String extension) {
        return extension != null && TEXT_PREVIEW_EXTENSIONS.contains(normalize(extension));
    }

    /**
     * 扩展名归一化 —— 转小写、去掉前导的点、去掉空白。
     */
    public static String normalize(String extension) {
        if (extension == null) {
            return null;
        }
        String normalized = extension.trim().toLowerCase(Locale.ROOT);
        while (normalized.startsWith(".")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }
}

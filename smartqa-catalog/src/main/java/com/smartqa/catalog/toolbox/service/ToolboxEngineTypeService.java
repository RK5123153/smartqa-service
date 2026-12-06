package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.model.vo.toolbox.FieldSchemaVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ParserEngineInfoVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.VectorStoreTypeInfoVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.WebSearchProviderTypeInfoVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 引擎 / 供应商的<b>类型元数据</b> —— 前端据此渲染「新建配置」的表单。
 *
 * <p>⚠️ 这些是<b>静态</b>的（不落库）：类型有哪些、每个类型要填什么字段，是产品定义，
 * 不是用户配置。用户配的是「我有一个 qdrant 实例，地址是 xxx」——那部分在
 * {@code t_toolbox_engine_config}。
 */
@Service
public class ToolboxEngineTypeService {

    /**
     * 字段 schema 的构造器
     */
    private static FieldSchemaVO field(String name, String type, boolean required, boolean sensitive,
                                       String description, Object defaultValue) {
        return FieldSchemaVO.builder()
                .name(name)
                .type(type)
                .required(required)
                .sensitive(sensitive)
                .description(description)
                .defaultValue(defaultValue)
                .build();
    }

    /**
     * 联网搜索类型的构造器
     */
    private static WebSearchProviderTypeInfoVO webSearchType(String id, String name,
                                                             boolean requiresApiKey,
                                                             boolean supportsOptionalApiKey,
                                                             boolean requiresEngineId,
                                                             boolean requiresBaseUrl,
                                                             boolean supportsProxy,
                                                             String docsUrl) {
        return WebSearchProviderTypeInfoVO.builder()
                .id(id)
                .name(name)
                .requiresApiKey(requiresApiKey)
                .supportsOptionalApiKey(supportsOptionalApiKey)
                .requiresEngineId(requiresEngineId)
                .requiresBaseUrl(requiresBaseUrl)
                .supportsProxy(supportsProxy)
                .description(name)
                .docsUrl(docsUrl)
                .clients(List.of("search"))
                .build();
    }

    /**
     * 向量库引擎类型
     */
    public List<VectorStoreTypeInfoVO> vectorStoreTypes() {
        return List.of(
                VectorStoreTypeInfoVO.builder()
                        .type("elasticsearch")
                        .displayName("Elasticsearch")
                        .connectionFields(List.of(
                                field("url", "string", true, false, "服务地址", null),
                                field("username", "string", false, false, "用户名", null),
                                field("password", "string", false, true, "密码", null),
                                field("indexName", "string", false, false, "索引名", null)))
                        .indexFields(List.of(
                                field("dimension", "number", false, false, "向量维度", null),
                                field("metric", "string", false, false, "距离度量", "cosine")))
                        .build(),
                VectorStoreTypeInfoVO.builder()
                        .type("qdrant")
                        .displayName("Qdrant")
                        .connectionFields(List.of(
                                field("url", "string", true, false, "服务地址", null),
                                field("apiKey", "string", false, true, "API Key", null),
                                field("collectionName", "string", false, false, "集合名", null)))
                        .indexFields(List.of(
                                field("dimension", "number", false, false, "向量维度", null),
                                field("metric", "string", false, false, "距离度量", "cosine")))
                        .build(),
                VectorStoreTypeInfoVO.builder()
                        .type("milvus")
                        .displayName("Milvus")
                        .connectionFields(List.of(
                                field("url", "string", true, false, "服务地址", null),
                                field("username", "string", false, false, "用户名", null),
                                field("password", "string", false, true, "密码", null),
                                field("collectionName", "string", false, false, "集合名", null)))
                        .indexFields(List.of(
                                field("dimension", "number", false, false, "向量维度", null)))
                        .build(),
                VectorStoreTypeInfoVO.builder()
                        .type("pgvector")
                        .displayName("PostgreSQL + pgvector")
                        .connectionFields(List.of(
                                field("host", "string", true, false, "主机", null),
                                field("port", "number", false, false, "端口", 5432),
                                field("database", "string", false, false, "数据库", null),
                                field("username", "string", false, false, "用户名", null),
                                field("password", "string", false, true, "密码", null)))
                        .indexFields(List.of(
                                field("dimension", "number", false, false, "向量维度", null),
                                field("tableName", "string", false, false, "表名", null)))
                        .build());
    }

    /**
     * 存储后端类型
     */
    public List<String> storageTypes() {
        return List.of("minio", "aliyun-oss", "tencent-cos", "s3", "local");
    }

    /**
     * 联网搜索供应商类型
     */
    public List<WebSearchProviderTypeInfoVO> webSearchTypes() {
        return List.of(
                webSearchType("brave", "Brave Search", true, false, false, false, false,
                        "https://api-dashboard.search.brave.com/app/documentation/web-search/get-started"),
                webSearchType("bing", "Bing Web Search", true, false, true, false, false,
                        "https://learn.microsoft.com/bing/search-apis/bing-web-search/overview"),
                webSearchType("google", "Google Programmable Search", true, false, true, false, false,
                        "https://developers.google.com/custom-search/v1/overview"),
                webSearchType("duckduckgo", "DuckDuckGo", false, true, false, false, false,
                        "https://duckduckgo.com/duckduckgo-help-pages/results/duckduckgo-api/"),
                webSearchType("tavily", "Tavily", true, false, false, false, false,
                        "https://docs.tavily.com/"),
                webSearchType("ollama", "Ollama（本地）", false, true, false, true, false,
                        "https://ollama.com/library"),
                webSearchType("baidu", "百度搜索", true, false, false, false, false,
                        "https://ai.baidu.com/"),
                webSearchType("searxng", "SearXNG（自建）", false, true, false, true, true,
                        "https://docs.searxng.org/"),
                webSearchType("zhipu", "智谱 AI 搜索", true, false, false, false, false,
                        "https://open.bigmodel.cn/"),
                webSearchType("metaso", "秘塔 AI 搜索", false, true, false, false, false,
                        "https://metaso.cn/"),
                webSearchType("exa", "Exa", true, false, false, false, false,
                        "https://docs.exa.ai/"),
                webSearchType("bocha", "博查搜索", true, false, false, false, false,
                        "https://open.bochaai.com/"),
                webSearchType("serply", "Serply", true, false, false, false, false,
                        "https://serply.io/docs"),
                webSearchType("deepseek", "DeepSeek 联网搜索", true, false, false, false, false,
                        "https://api-docs.deepseek.com/"),
                webSearchType("searchapi", "SearchApi", true, false, false, false, false,
                        "https://www.searchapi.io/docs"));
    }

    /**
     * 解析引擎清单。
     *
     * @param docreaderAvailable docreader 能不能连上
     * @param docreaderAddr      docreader 地址
     * @return 引擎清单
     */
    public List<ParserEngineInfoVO> parserEngines(boolean docreaderAvailable, String docreaderAddr) {
        List<ParserEngineInfoVO> out = new java.util.ArrayList<>();
        out.add(ParserEngineInfoVO.builder()
                .name("docreader")
                .description("内置文档解析服务（默认引擎）")
                .fileTypes(List.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx",
                        "md", "txt", "html", "csv"))
                .available(docreaderAvailable)
                .unavailableReason(docreaderAvailable ? null
                        : "连不上 docreader(" + (docreaderAddr == null ? "未配置地址" : docreaderAddr) + ")")
                .build());
        out.add(ParserEngineInfoVO.builder()
                .name("mineru")
                .description("MinerU 文档解析")
                .fileTypes(List.of("pdf", "png", "jpg", "jpeg"))
                .available(false)
                .unavailableReason("还没配 MinerU 的地址和密钥")
                .build());
        out.add(ParserEngineInfoVO.builder()
                .name("paddleocr-vl")
                .description("PaddleOCR-VL 版面解析")
                .fileTypes(List.of("pdf", "png", "jpg", "jpeg"))
                .available(false)
                .unavailableReason("还没配 PaddleOCR-VL 的地址")
                .build());
        return out;
    }

    /**
     * 联网搜索供应商的默认参数模板
     */
    public Map<String, Object> defaultParameters(String provider) {
        return switch (provider == null ? "" : provider) {
            case "bing" -> Map.of("engineId", "");
            case "google" -> Map.of("engineId", "");
            case "duckduckgo" -> Map.of("baseUrl", "https://api.duckduckgo.com/");
            case "searxng" -> Map.of("baseUrl", "");
            case "ollama" -> Map.of("baseUrl", "http://127.0.0.1:11434");
            default -> Map.of();
        };
    }
}

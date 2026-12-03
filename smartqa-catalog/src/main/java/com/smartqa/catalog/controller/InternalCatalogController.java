package com.smartqa.catalog.controller;

import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.api.CatalogModelsResponse;
import com.smartqa.catalog.service.AiModelCatalogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 模型目录服务的对外接口 —— <b>只给内部服务调</b>。
 *
 * <p>chat / media 服务要按「模型 ID / 展示名」反查「该调哪个 provider 的哪个模型」,
 * 就来这儿拿清单(拿完在本地缓存 30 秒,见 {@code RemoteModelCatalog})。
 *
 * <p>⚠️ <b>不让 chat 直连 catalog 的数据库</b>:那会打破数据所有权 ——
 * 表结构一变,chat 就跟着要改。
 */
@RestController
@RequestMapping("/internal/catalog")
@Slf4j
public class InternalCatalogController {

    /** 模型清单服务 */
    private final AiModelCatalogService catalogService;

    public InternalCatalogController(AiModelCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    /**
     * 列出所有启用中的模型。
     *
     * @return 模型清单
     */
    @GetMapping("/models")
    public CatalogModelsResponse models() {
        List<CatalogModel> models = catalogService.listEnabled();
        log.info("[catalog-api] 返回模型清单:{} 个", models.size());
        return new CatalogModelsResponse(models);
    }
}

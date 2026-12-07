package com.smartqa.catalog.controller;

import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.api.CatalogModelsResponse;
import com.smartqa.catalog.agent.model.vo.agent.AgentDetailVO;
import com.smartqa.catalog.agent.service.AgentService;
import com.smartqa.catalog.service.AiModelCatalogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    /** 智能体服务(取智能体配置) */
    private final AgentService agentService;

    public InternalCatalogController(AiModelCatalogService catalogService, AgentService agentService) {
        this.catalogService = catalogService;
        this.agentService = agentService;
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

    /**
     * 取一个智能体的完整配置 —— chat 的 {@code agentId} 链路靠它把 {@code AgentConfigVO} 接进对话。
     *
     * <p>⚠️ <b>不带身份、不做归属校验</b>:服务间调用没有用户 token,
     * 「这个用户能不能用这个智能体」要由调用方(chat)在有身份的那一侧判断。
     *
     * <p>⚠️ <b>{@code allowedTools} 的 null / 空列表语义不一样</b>,调用方别混:
     * {@code null} = 没配过,用调用方的默认工具;{@code []} = 一个工具都不开。
     *
     * <p>⚠️ <b>停用中的智能体也返回</b>(字段 {@code enabled=false}),让调用方自己决定怎么退化。
     */
    @GetMapping("/agents/{id}")
    public AgentDetailVO agent(@PathVariable("id") Long id) {
        AgentDetailVO detail = agentService.detailForInternal(id);
        log.info("[catalog-api] 返回智能体配置 id={}", id);
        return detail;
    }
}

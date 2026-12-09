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
import org.springframework.web.bind.annotation.RequestParam;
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
     * <p>⚠️ <b>{@code userId} 选传</b>:
     * <ul>
     *   <li><b>传了</b> → 按该用户的可见性判定(内置谁都能看 / 自己建的才可见 /
     *       历史无主行谁都不可见);不可见回 {@code 20029}(与「不存在」同码,不泄露存在性)。
     *       <b>chat 侧应该带上它</b> —— 否则 A 传 B 的 agentId,对话就会按 B 的智能体配置跑;</li>
     *   <li><b>没传</b> → 只判存在(老调用方行为不变)。</li>
     * </ul>
     *
     * <p>⚠️ <b>{@code allowedTools} 的 null / 空列表语义不一样</b>,调用方别混:
     * {@code null} = 没配过,用调用方的默认工具;{@code []} = 一个工具都不开。
     *
     * <p>⚠️ <b>停用中的智能体也返回</b>(字段 {@code enabled=false}),让调用方自己决定怎么退化。
     *
     * @param id     智能体 ID
     * @param userId 可选:要按「这个用户能不能用」来校验时传它
     */
    @GetMapping("/agents/{id}")
    public AgentDetailVO agent(@PathVariable("id") Long id,
                               @RequestParam(name = "userId", required = false) String userId) {
        AgentDetailVO detail = agentService.detailForInternal(id, userId);
        log.info("[catalog-api] 返回智能体配置 id={} userId={}", id, userId);
        return detail;
    }
}

package com.smartqa.catalog.agent.controller;

import com.smartqa.catalog.agent.model.vo.agent.*;
import com.smartqa.catalog.agent.service.AgentCatalogService;
import com.smartqa.catalog.agent.service.AgentService;
import com.smartqa.catalog.agent.support.AgentCurrentUser;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 智能体接口 —— {@code /v1/agents/**}。
 *
 * <p>网关 {@code v1-catalog} 路由把 {@code /v1/agents/**}(含带 {@code /api} 前缀的那一份)
 * 转到本服务,{@code RewritePath} 只剥 {@code /api}。
 *
 * <p>响应统一走 {@link Response} / {@link PageResponse} 信封;<b>失败不拼错误体</b> ——
 * 抛 {@code BizException},由全项目唯一的 {@code ApiExceptionHandler} 转成 Spring 默认形状。
 */
@RestController
@RequestMapping("/v1/agents")
@Tag(name = "智能体", description = "/v1/agents/** —— 智能体的增删改查 / 启停 / 复制 / 收藏 / 编辑器目录")
public class AgentController {

    private final AgentService agentService;
    private final AgentCatalogService catalogService;
    private final AgentCurrentUser currentUser;

    public AgentController(AgentService agentService, AgentCatalogService catalogService,
                           AgentCurrentUser currentUser) {
        this.agentService = agentService;
        this.catalogService = catalogService;
        this.currentUser = currentUser;
    }

    /**
     * 智能体列表 —— 分页。三个筛选可叠加:{@code creator}(all / mine / others)、
     * {@code keyword}(搜名称/说明/code)、{@code scope}(all / mine / favorites / recents)。
     *
     * <p>分页字段在<b>信封顶层</b>({@code total / size / current / pages}),{@code data} 只是数组。
     */
    @PostMapping("/list")
    @Operation(summary = "智能体列表", description = "按创建者 / 关键字 / 范围(全部/我的/收藏/最近)分页查询智能体")
    @ApiOperationLog(description = "查询智能体列表")
    public PageResponse<AgentVO> list(@RequestBody(required = false) @Valid AgentListReqVO req) {
        return agentService.list(req == null ? new AgentListReqVO() : req);
    }

    /**
     * 智能体详情 —— 列表项 + 配置体。
     */
    @PostMapping("/detail")
    @Operation(summary = "智能体详情", description = "按 ID 查智能体,返回展示字段 + 完整配置体")
    @ApiOperationLog(description = "查询智能体详情")
    public Response<AgentDetailVO> detail(@RequestBody @Valid AgentIdReqVO req) {
        return Response.success(agentService.detail(req));
    }

    /**
     * 新建智能体。
     *
     * <p>名字重了报 {@code 20031 AGENT_NAME_DUPLICATED};配置不合法报 {@code 20035};
     * 绑的模型不存在报 {@code 20036}。
     */
    @PostMapping("/create")
    @Operation(summary = "新建智能体", description = "创建智能体;config 不传就用默认配置")
    @ApiOperationLog(description = "新建智能体")
    public Response<AgentDetailVO> create(@RequestBody @Valid AgentCreateReqVO req) {
        return Response.success(agentService.create(req));
    }

    /**
     * 编辑智能体 —— <b>没带的字段保留原值</b>(全指针语义)。
     *
     * <p>⚠️ 只有创建者能改,别人改报 {@code 20097 AUTH_PERMISSION_DENIED}(403)。
     */
    @PostMapping("/update")
    @Operation(summary = "编辑智能体", description = "编辑智能体;没传的字段保留原值(内置智能体不可改)")
    @ApiOperationLog(description = "编辑智能体")
    public Response<AgentDetailVO> update(@RequestBody @Valid AgentUpdateReqVO req) {
        return Response.success(agentService.update(req));
    }

    /**
     * 删除智能体 —— 软删。内置智能体报 {@code 20032 AGENT_BUILTIN_CANT_DELETE}。
     */
    @PostMapping("/delete")
    @Operation(summary = "删除智能体", description = "软删智能体;内置智能体不允许删除")
    @ApiOperationLog(description = "删除智能体")
    public Response<Boolean> delete(@RequestBody @Valid AgentIdReqVO req) {
        return Response.success(agentService.delete(req));
    }

    /**
     * 复制智能体 —— 副本名字加「副本」后缀,内置标记清掉。
     */
    @PostMapping("/copy")
    @Operation(summary = "复制智能体", description = "复制一个智能体,副本名加「副本」后缀")
    @ApiOperationLog(description = "复制智能体")
    public Response<AgentDetailVO> copy(@RequestBody @Valid AgentIdReqVO req) {
        return Response.success(agentService.copy(req));
    }

    /**
     * 启用 / 停用 —— 改的是 <b>{@code disabledByMe}(对本人停用)</b>,不是全局的 {@code enabled}。
     */
    @PostMapping("/toggle")
    @Operation(summary = "启用/停用智能体", description = "对本人停用或重新启用一个智能体")
    @ApiOperationLog(description = "启用/停用智能体")
    public Response<AgentVO> toggle(@RequestBody @Valid AgentToggleReqVO req) {
        return Response.success(agentService.toggle(req));
    }

    /**
     * 我收藏的智能体 ID 列表 —— 「收藏」tab 用它标星。
     */
    @PostMapping("/favorite/list")
    @Operation(summary = "收藏列表", description = "当前用户收藏的智能体 ID 列表")
    @ApiOperationLog(description = "查询收藏的智能体")
    public Response<List<Long>> favoriteList() {
        return Response.success(agentService.favoriteIds());
    }

    /**
     * 收藏 / 取消收藏。
     */
    @PostMapping("/favorite/toggle")
    @Operation(summary = "收藏/取消收藏", description = "收藏或取消收藏一个智能体")
    @ApiOperationLog(description = "收藏/取消收藏智能体")
    public Response<Boolean> favoriteToggle(@RequestBody @Valid AgentFavoriteToggleReqVO req) {
        return Response.success(agentService.toggleFavorite(req));
    }

    /**
     * 占位符目录 —— 编辑器提示「这里可以填什么」。
     */
    @GetMapping("/placeholders")
    @Operation(summary = "占位符目录", description = "按提示词字段类型分组的占位符清单")
    public Response<PlaceholderVO> placeholders() {
        currentUser.requireAuthenticated();
        return Response.success(catalogService.placeholders());
    }

    /**
     * 智能体类型预设 —— 选类型后自动填系统提示词、工具白名单和知识库范围。
     */
    @GetMapping("/type-presets")
    @Operation(summary = "类型预设", description = "智能体类型预设列表(rag-qa / wiki-qa / hybrid-rag-wiki / data-analysis / custom)")
    public Response<List<TypePresetVO>> typePresets() {
        currentUser.requireAuthenticated();
        return Response.success(catalogService.typePresets());
    }

    /**
     * 工具目录 —— 编辑器的工具勾选列表(含分组、危险标记、知识库能力要求)。
     */
    @GetMapping("/tools")
    @Operation(summary = "工具目录", description = "智能体可勾选的工具清单 + 默认工具 + 开关管理的工具")
    public Response<AgentToolCatalogVO> tools() {
        currentUser.requireAuthenticated();
        return Response.success(catalogService.tools());
    }

    /**
     * 推荐问题 —— 给「快捷提问」用的开场问题。
     */
    @PostMapping("/suggested-questions")
    @Operation(summary = "推荐问题", description = "按智能体取开场推荐问题")
    @ApiOperationLog(description = "查询推荐问题")
    public Response<List<SuggestedQuestionVO>> suggestedQuestions(
            @RequestBody @Valid SuggestedQuestionReqVO req) {
        return Response.success(agentService.suggestedQuestions(req));
    }
}

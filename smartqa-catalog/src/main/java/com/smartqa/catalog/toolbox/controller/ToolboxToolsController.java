package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.toolbox.model.vo.toolbox.ToolCatalogVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ToolSelectionReqVO;
import com.smartqa.catalog.toolbox.service.ToolboxToolCatalogService;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 工具目录接口 —— {@code /v13/toolbox/tools/**}。
 *
 * <p>⚠️ <b>和既有 {@code GET /v2/ai/tools} 无关</b>：那个接口返<b>裸数组</b>、
 * 前端已经在用，<b>一个字都不许改</b>。这里是<b>新增</b>的管理侧接口：
 * 三段式工具目录（照搬 WeKnora 的 {@code AgentToolCatalog}）+ 工具启停的持久化。
 */
@RestController
@RequestMapping("/v13/toolbox/tools")
@Tag(name = "工具箱 · 工具目录", description = "/v13/toolbox/tools —— 三段式工具目录 + 工具启停")
public class ToolboxToolsController {

    /**
     * 工具目录服务
     */
    private final ToolboxToolCatalogService service;

    public ToolboxToolsController(ToolboxToolCatalogService service) {
        this.service = service;
    }

    /**
     * 工具目录（三段式）。
     *
     * @return {@code {tools[], defaultTools[], switchManagedTools[]}}
     */
    @GetMapping("/catalog")
    @Operation(summary = "工具目录", description = "三段式工具目录：全量 / 默认启用 / 开关管理")
    @ApiOperationLog(description = "查询工具目录")
    public Response<ToolCatalogVO> catalog() {
        return Response.success(service.catalog());
    }

    /**
     * 当前生效的工具选择串。
     *
     * @return {@code all} / {@code none} / 逗号分隔；没配过返回 null
     */
    @GetMapping("/selection")
    @Operation(summary = "查询工具选择", description = "查当前生效的工具启停选择串")
    @ApiOperationLog(description = "查询工具选择")
    public Response<String> selection() {
        return Response.success(service.currentSelection());
    }

    /**
     * 保存工具启停选择。
     *
     * @param req {@code all} / {@code none} / 逗号分隔的工具名
     * @return 存进去的选择串
     */
    @PostMapping("/selection")
    @Operation(summary = "保存工具选择", description = "持久化工具启停选择（前端工具开关面板用）")
    @ApiOperationLog(description = "保存工具选择")
    public Response<String> saveSelection(@RequestBody @Valid ToolSelectionReqVO req) {
        return Response.success(service.saveSelection(req.getTools()));
    }
}

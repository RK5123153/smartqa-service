package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.catalog.toolbox.service.ToolboxSkillService;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 技能目录接口 —— {@code /v13/toolbox/skill/**}。
 */
@RestController
@RequestMapping("/v13/toolbox/skill")
@Tag(name = "工具箱 · 技能", description = "/v13/toolbox/skill —— 技能的注册 / 安装 / 文件查看")
public class ToolboxSkillController {

    /**
     * 技能目录服务
     */
    private final ToolboxSkillService service;

    public ToolboxSkillController(ToolboxSkillService service) {
        this.service = service;
    }

    /**
     * 技能清单（某个沙箱上装了哪些技能）。
     *
     * @param req 沙箱配置 ID（不给 = 全部）
     * @return 技能清单 + 技能能力是否可用
     */
    @PostMapping("/list")
    @Operation(summary = "技能清单", description = "列出技能；skillsAvailable=false 时前端要隐藏技能 UI")
    @ApiOperationLog(description = "查询技能清单")
    public Response<SkillListVO> list(@RequestBody SkillListReqVO req) {
        return Response.success(service.skillList(req == null ? null : req.getSandboxConfigId()));
    }

    /**
     * 技能目录清单（标签角标计数用这个）。
     *
     * @return 目录项（含安装记录）
     */
    @PostMapping("/catalog/list")
    @Operation(summary = "技能目录清单", description = "列出已注册的技能包（含安装记录）")
    @ApiOperationLog(description = "查询技能目录清单")
    public Response<List<SkillCatalogItemVO>> catalogList() {
        return Response.success(service.catalogList());
    }

    /**
     * 注册一个技能包（按 URL 拉下来）。
     *
     * @param req 技能包地址
     * @return 注册结果
     */
    @PostMapping("/catalog/register")
    @Operation(summary = "注册技能包", description = "从 URL 拉一个技能包登记进目录")
    @ApiOperationLog(description = "注册技能包")
    public Response<SkillRegisterResultVO> register(@RequestBody @Valid SkillRegisterReqVO req) {
        return Response.success(service.register(req.getSource()));
    }

    /**
     * 把技能装到一批沙箱配置上。
     *
     * @param req 技能 ID + 沙箱配置 ID 列表
     * @return 装成功 / 装失败的映射
     */
    @PostMapping("/catalog/install")
    @Operation(summary = "安装技能", description = "把技能装到一批沙箱配置上")
    @ApiOperationLog(description = "安装技能")
    public Response<Map<String, Object>> install(@RequestBody @Valid SkillInstallReqVO req) {
        return Response.success(service.install(req));
    }

    /**
     * 删一个技能。
     *
     * @param req 技能 ID
     * @return true = 删掉了
     */
    @PostMapping("/catalog/delete")
    @Operation(summary = "删除技能", description = "按 ID 删除技能（连带删安装记录和包体）")
    @ApiOperationLog(description = "删除技能")
    public Response<Boolean> delete(@RequestBody @Valid SkillCatalogIdReqVO req) {
        return Response.success(service.delete(req.getCatalogId()));
    }

    /**
     * 列出技能包里的文件。
     *
     * @param req 技能 ID
     * @return 文件清单
     */
    @PostMapping("/file/list")
    @Operation(summary = "技能包文件清单", description = "列出技能包里的文件")
    @ApiOperationLog(description = "查询技能包文件清单")
    public Response<List<SkillFileVO>> fileList(@RequestBody @Valid SkillCatalogIdReqVO req) {
        return Response.success(service.fileList(req.getCatalogId()));
    }

    /**
     * 读技能包里的一个文件。
     *
     * @param catalogId 技能 ID
     * @param path      包内相对路径
     * @return 文件内容
     */
    @GetMapping("/file/content")
    @Operation(summary = "技能包文件内容", description = "读技能包里的一个文件（文本给 UTF-8，二进制给 base64）")
    @ApiOperationLog(description = "查询技能包文件内容")
    public Response<SkillFileContentVO> fileContent(@RequestParam("catalogId") String catalogId,
                                                    @RequestParam("path") String path) {
        return Response.success(service.fileContent(catalogId, path));
    }
}

package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.catalog.toolbox.service.ToolboxModelAdminService;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 模型管理接口 —— {@code /v13/models/create|update|delete|credential/update}。
 *
 * <p>⚠️ <b>既有 {@code GET /v13/models} 一个字都没动</b>（那是 {@code ModelCatalogController}，
 * 返 {@code ModelInfo[]}，前端已经在用）。这里<b>只新增</b>写接口。
 *
 * <p>⚠️ <b>凭据红线</b>：{@code apiKey} 只在写入时接收，<b>任何响应里都不会有它</b>；
 * 密钥落 {@code t_toolbox_credential}（密文），出参只有 {@code {configured, masked}}。
 */
@RestController
@RequestMapping("/v13/models")
@Tag(name = "工具箱 · 模型管理", description = "/v13/models/create|update|delete —— 模型清单的写接口（读接口 GET /v13/models 是既有的）")
public class ToolboxModelController {

    /**
     * 模型管理服务
     */
    private final ToolboxModelAdminService service;

    public ToolboxModelController(ToolboxModelAdminService service) {
        this.service = service;
    }

    /**
     * 新建一个模型。
     *
     * @param req 模型内容（apiKey 是秘密，不会出现在响应里）
     * @return 建好的模型
     */
    @PostMapping("/create")
    @Operation(summary = "新建模型", description = "在模型清单里加一个模型")
    @ApiOperationLog(description = "新建模型")
    public Response<ModelInfoVO> create(@RequestBody @Valid ModelSaveReqVO req) {
        return Response.success(service.create(req));
    }

    /**
     * 改一个模型。
     *
     * @param req 模型内容 + 模型 ID
     * @return 改完后的模型
     */
    @PostMapping("/update")
    @Operation(summary = "修改模型", description = "按模型 ID 修改模型清单里的一行")
    @ApiOperationLog(description = "修改模型")
    public Response<ModelInfoVO> update(@RequestBody @Valid ModelSaveReqVO req) {
        return Response.success(service.update(req));
    }

    /**
     * 删一个模型。
     *
     * @param req 模型 ID
     * @return true = 删掉了
     */
    @PostMapping("/delete")
    @Operation(summary = "删除模型", description = "按模型 ID 删除模型（当前默认模型不删）")
    @ApiOperationLog(description = "删除模型")
    public Response<Boolean> delete(@RequestBody @Valid ModelCodeReqVO req) {
        return Response.success(service.delete(req.getCode()));
    }

    /**
     * 写模型凭据 —— <b>唯一</b>能写密钥的入口。
     * <p>
     * ⚠️ 故意不加 {@code @ApiOperationLog}：那个注解会把请求体完整打进日志，密钥就漏了。
     *
     * @param req 模型 ID + 字段名 → 密钥明文
     * @return 每个字段的状态（configured / masked）
     */
    @PostMapping("/credential/update")
    @Operation(summary = "配置模型凭据", description = "写入模型的 API Key（密文存储，响应只回 configured / masked）")
    public Response<Map<String, CredentialFieldVO>> credentialUpdate(
            @RequestBody @Valid ModelCredentialUpdateReqVO req) {
        return Response.success(service.updateCredential(req));
    }

    /**
     * 查模型凭据状态。
     *
     * @param req 模型 ID
     * @return 每个字段的状态（configured / masked）
     */
    @PostMapping("/credential/status")
    @Operation(summary = "查询模型凭据状态", description = "查模型的密钥配没配（只回 configured / masked）")
    @ApiOperationLog(description = "查询模型凭据状态")
    public Response<Map<String, CredentialFieldVO>> credentialStatus(@RequestBody @Valid ModelCodeReqVO req) {
        return Response.success(service.credentialStatus(req.getCode()));
    }
}

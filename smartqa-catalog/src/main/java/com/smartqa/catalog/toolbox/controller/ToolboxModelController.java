package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.service.AiModelCatalogService;
import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.catalog.toolbox.service.ToolboxModelAdminService;
import com.smartqa.common.api.CatalogModel;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 模型清单接口 —— {@code /v1/models}（读和写都在这里）。
 *
 * <p>数据源是 PostgreSQL 的 {@code t_ai_model} 表。前端模型选择器用 {@code GET /v1/models} 拉清单：
 * 改数据库（加模型、改展示名、调顺序、停用某个模型）不用改代码、不用发版。
 *
 * <p>⚠️ <b>读接口只给「展示信息」</b>；厂商的 api-key / base-url 仍然在 application-models.yml 里，
 * 不会出现在接口响应里。
 *
 * <p>⚠️ <b>凭据红线</b>：{@code apiKey} 只在写入时接收，<b>任何响应里都不会有它</b>；
 * 密钥落 {@code t_toolbox_credential}（密文），出参只有 {@code {configured, masked}}。
 */
@RestController
@RequestMapping("/v1/models")
@Tag(name = "工具箱 · 模型清单", description = "/v1/models —— 模型清单的读（GET）与增删改 / 凭据（POST）")
public class ToolboxModelController {

    /**
     * 模型清单服务（带 30 秒内存缓存）
     */
    private final AiModelCatalogService catalogService;

    /**
     * 模型管理服务
     */
    private final ToolboxModelAdminService service;

    public ToolboxModelController(AiModelCatalogService catalogService, ToolboxModelAdminService service) {
        this.catalogService = catalogService;
        this.service = service;
    }

    /**
     * 列出所有<b>当前调得通</b>的模型,按排序号排 —— 前端模型选择器用这个。
     *
     * <p>⚠️ 只给「provider 配了 key」的模型 —— 清单里可能列着当前环境连不上的模型
     * (比如 deepseek 的 key 只有生产环境有),用户点一下才发现调不通,白跑一趟还像出了 bug。
     * 不传 {@code model=} 时走的是默认模型,那个永远可用,不在清单里也不影响。
     */
    @GetMapping
    @ApiOperationLog(description = "查询模型清单")
    public Response<List<ModelInfo>> models() {
        return Response.success(catalogService.listUsable().stream()
                .map(ModelInfo::from)
                .toList());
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

    /**
     * 模型条目的对外形状 —— 只暴露前端要用的字段。
     *
     * @param code        模型 ID(调用时 {@code ?model=} 传它)
     * @param name        展示名
     * @param provider    provider 名(对应 application-models.yml 里的 app.models.&lt;provider&gt;)
     * @param description 模型说明(前端展示用;库里没填就是 null)
     * @param webSearch   是否支持联网搜索
     */
    public record ModelInfo(String code, String name, String provider,
                            String description, boolean webSearch) {

        static ModelInfo from(CatalogModel m) {
            return new ModelInfo(
                    m.code(),
                    m.name(),
                    m.provider(),
                    m.description(),
                    Boolean.TRUE.equals(m.webSearch()));
        }
    }
}

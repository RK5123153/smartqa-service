package com.smartqa.catalog.toolbox.controller;

import com.smartqa.catalog.toolbox.model.vo.toolbox.*;
import com.smartqa.catalog.toolbox.service.ToolboxMcpServiceService;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * MCP 服务（连接器）管理接口 —— {@code /v13/toolbox/mcp-service/**}。
 *
 * <p>⚠️ <b>凭据红线</b>：本控制器<b>没有任何一个接口</b>会返回密钥明文。
 * 密钥只能通过 {@code /credential/update} 写进来，出去的时候只有
 * {@code {configured, masked}}。
 *
 * <p>⚠️ 凭据相关接口<b>不加</b> {@code @ApiOperationLog} —— 那个注解会把完整入参打进日志，
 * 密钥会被写进日志文件（等于换个地方又明文落了一次）。
 */
@RestController
@RequestMapping("/v13/toolbox/mcp-service")
@Tag(name = "工具箱 · MCP 服务", description = "/v13/toolbox/mcp-service —— MCP 连接器的增删改查 / 连通性测试 / 凭据保管")
public class ToolboxMcpServiceController {

    /**
     * MCP 服务管理服务
     */
    private final ToolboxMcpServiceService service;

    public ToolboxMcpServiceController(ToolboxMcpServiceService service) {
        this.service = service;
    }

    /**
     * 列出所有 MCP 服务（标签角标计数用这个）。
     *
     * @return 服务清单（凭据只有 configured / masked）
     */
    @PostMapping("/list")
    @Operation(summary = "MCP 服务列表", description = "列出所有 MCP 连接器（不含任何凭据明文）")
    @ApiOperationLog(description = "查询 MCP 服务列表")
    public Response<List<McpServiceVO>> list() {
        return Response.success(service.list());
    }

    /**
     * 查一个 MCP 服务的详情。
     *
     * @param req 服务 ID
     * @return 服务详情
     */
    @PostMapping("/detail")
    @Operation(summary = "MCP 服务详情", description = "按 ID 查一个 MCP 连接器")
    @ApiOperationLog(description = "查询 MCP 服务详情")
    public Response<McpServiceVO> detail(@RequestBody @Valid McpServiceIdReqVO req) {
        return Response.success(service.detail(req.getId()));
    }

    /**
     * 新建一个 MCP 服务。
     *
     * @param req 服务内容
     * @return 建好的服务
     */
    @PostMapping("/create")
    @Operation(summary = "新建 MCP 服务", description = "新建一个 MCP 连接器")
    @ApiOperationLog(description = "新建 MCP 服务")
    public Response<McpServiceVO> create(@RequestBody @Valid McpServiceSaveReqVO req) {
        return Response.success(service.create(req));
    }

    /**
     * 改一个 MCP 服务。
     *
     * @param req 服务内容 + ID
     * @return 改完的服务
     */
    @PostMapping("/update")
    @Operation(summary = "修改 MCP 服务", description = "按 ID 修改 MCP 连接器（传了才改）")
    @ApiOperationLog(description = "修改 MCP 服务")
    public Response<McpServiceVO> update(@RequestBody @Valid McpServiceSaveReqVO req) {
        return Response.success(service.update(req));
    }

    /**
     * 删一个 MCP 服务。
     *
     * @param req 服务 ID
     * @return true = 删掉了
     */
    @PostMapping("/delete")
    @Operation(summary = "删除 MCP 服务", description = "按 ID 删除 MCP 连接器（逻辑删除）")
    @ApiOperationLog(description = "删除 MCP 服务")
    public Response<Boolean> delete(@RequestBody @Valid McpServiceIdReqVO req) {
        return Response.success(service.delete(req.getId()));
    }

    /**
     * 连通性测试 —— 真的去连一下对方（带超时，最多 30 秒）。
     *
     * @param req 服务 ID 或草稿参数
     * @return 测试结果（连不上是结论，不是异常）
     */
    @PostMapping("/test")
    @Operation(summary = "MCP 服务连通性测试", description = "真的去连一次 MCP Server（带超时保护）")
    @ApiOperationLog(description = "MCP 服务连通性测试")
    public Response<McpTestResultVO> test(@RequestBody McpServiceTestReqVO req) {
        return Response.success(service.test(req));
    }

    /**
     * 列出某个 MCP 服务提供的工具。
     *
     * @param req 服务 ID
     * @return 工具清单
     */
    @PostMapping("/tool/list")
    @Operation(summary = "MCP 服务工具清单", description = "实时拉取 MCP Server 提供的工具列表")
    @ApiOperationLog(description = "查询 MCP 服务工具清单")
    public Response<List<McpToolVO>> toolList(@RequestBody @Valid McpServiceIdReqVO req) {
        return Response.success(service.toolList(req.getId()));
    }

    /**
     * 写凭据 —— <b>唯一</b>能写密钥的入口。
     * <p>
     * ⚠️ 故意不加 {@code @ApiOperationLog}：那个注解会把请求体完整打进日志，密钥就漏了。
     *
     * @param req 服务 ID + 字段名 → 密钥明文
     * @return 每个字段的状态（configured / masked）
     */
    @PostMapping("/credential/update")
    @Operation(summary = "配置 MCP 服务凭据", description = "写入 MCP 服务的密钥（密文存储，响应只回 configured / masked）")
    public Response<Map<String, CredentialFieldVO>> credentialUpdate(
            @RequestBody @Valid McpCredentialUpdateReqVO req) {
        return Response.success(service.updateCredential(req));
    }

    /**
     * 删一个凭据字段。
     *
     * @param req 服务 ID + 字段名
     * @return true = 删掉了
     */
    @PostMapping("/credential/delete")
    @Operation(summary = "删除 MCP 服务凭据", description = "按字段名删掉一个密钥")
    @ApiOperationLog(description = "删除 MCP 服务凭据")
    public Response<Boolean> credentialDelete(@RequestBody @Valid McpCredentialDeleteReqVO req) {
        return Response.success(service.deleteCredential(req));
    }
}

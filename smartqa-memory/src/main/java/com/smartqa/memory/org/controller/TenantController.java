package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.org.TenantInfoVO;
import com.smartqa.memory.model.vo.org.TenantUpdateReqVO;
import com.smartqa.memory.org.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 空间(租户)控制器 —— {@code /v1/tenants/**}(契约 E-1 / E-2)。
 *
 * <p>网关 route {@code v1-memory} → {@code lb://smartqa-memory};旧前缀由网关的 legacy
 * 别名改写进来。
 */
@RestController
@RequestMapping("/v1/tenants")
@Tag(name = "空间", description = "/v1/tenants/** —— 空间信息(当前空间、改名改描述)")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    /**
     * 当前空间信息(E-1)。
     *
     * <p>⚠️ <b>没有鉴权层,所以「当前空间」是推导出来的</b>:
     * 请求里给了 {@code tenantId} 就用它,否则按操作者找,再否则退到库里最老的那个空间。
     */
    @GetMapping("/info")
    @Operation(summary = "空间信息", description = "取当前空间信息(名称/描述/存储配额等)")
    @ApiOperationLog(description = "空间信息")
    public Response<TenantInfoVO> info(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestParam(value = "operatorUserId", required = false) String operatorUserId) {
        return Response.success(tenantService.info(operatorUserId, tenantId));
    }

    /**
     * 改空间信息(E-2)—— 只暴露名称和描述。
     */
    @PostMapping("/update")
    @Operation(summary = "更新空间信息", description = "改空间名称 / 描述(只这两个字段可改)")
    @ApiOperationLog(description = "更新空间信息")
    public Response<TenantInfoVO> update(@RequestBody @Valid TenantUpdateReqVO req) {
        return Response.success(tenantService.update(req));
    }
}

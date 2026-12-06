package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.org.*;
import com.smartqa.memory.org.service.ApiKeyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 平台 API 密钥控制器 —— {@code /v1/api-keys/**}(契约 E-8 … E-11)。
 *
 * <p>🔴 <b>安全约定(前端必须知道)</b>:
 * <ul>
 *   <li>{@code POST /v1/api-keys/create} 的响应里<b>多一个 {@code token} 字段</b> ——
 *       那是<b>明文,只出现这一次</b>。前端必须提示用户「立刻保存,关掉就看不到了」;</li>
 *   <li>其它接口(列表 / 更新)里的 {@code apiKey} <b>永远是掩码</b>(前 4 + 后 4);</li>
 *   <li>服务端<b>不存明文</b> —— 丢了只能吊销重发。</li>
 * </ul>
 */
@RestController
@RequestMapping("/v1/api-keys")
@Tag(name = "API 密钥", description = "/v1/api-keys/** —— 平台 API 密钥的签发、列表、更新、吊销")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    /**
     * 密钥列表(E-8)—— <b>只给掩码</b>。
     */
    @PostMapping("/list")
    @Operation(summary = "API 密钥列表", description = "列 API 密钥;apiKey 字段是掩码,不是明文")
    @ApiOperationLog(description = "API 密钥列表")
    public Response<List<ApiKeyVO>> list(@RequestBody @Valid ApiKeyListReqVO req) {
        return Response.success(apiKeyService.list(req));
    }

    /**
     * 签发密钥(E-9)—— <b>明文只在这里返回一次</b>。
     */
    @PostMapping("/create")
    @Operation(summary = "签发 API 密钥",
            description = "签发一把密钥;响应里的 token 是明文且只出现这一次,之后列表只给掩码")
    @ApiOperationLog(description = "签发 API 密钥")
    public Response<ApiKeyCreatedVO> create(@RequestBody @Valid ApiKeyCreateReqVO req) {
        return Response.success(apiKeyService.create(req));
    }

    /**
     * 更新密钥(E-10)—— 改不了凭据本身。
     */
    @PostMapping("/update")
    @Operation(summary = "更新 API 密钥", description = "改名称/范围/能力/过期时间;改不了凭据本身")
    @ApiOperationLog(description = "更新 API 密钥")
    public Response<ApiKeyVO> update(@RequestBody @Valid ApiKeyUpdateReqVO req) {
        return Response.success(apiKeyService.update(req));
    }

    /**
     * 吊销密钥(E-11)。
     */
    @PostMapping("/delete")
    @Operation(summary = "吊销 API 密钥", description = "吊销一把密钥(软删);吊销后这把密钥再也校验不过")
    @ApiOperationLog(description = "吊销 API 密钥")
    public Response<Boolean> delete(@RequestBody @Valid ApiKeyIdReqVO req) {
        return Response.success(apiKeyService.revoke(req));
    }
}

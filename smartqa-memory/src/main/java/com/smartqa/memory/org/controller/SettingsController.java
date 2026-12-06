package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.org.*;
import com.smartqa.memory.org.service.UserSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 设置控制器 —— {@code /v1/settings/**}(契约 E-13 … E-17、I-8 / I-9)。
 *
 * <p>⚠️ <b>根路径与子路径共存</b>:类上是 {@code @RequestMapping("/v1/settings")},
 * 根用 {@code @GetMapping("")},子路径用 {@code @GetMapping("/assistant")} 等。
 * 网关因此要写<b>两条</b>别名:精确的根路径一条、通配的子路径一条。
 */
@RestController
@RequestMapping("/v1/settings")
@Tag(name = "设置", description = "/v1/settings/** —— 系统设置、助手偏好、记忆配置")
public class SettingsController {

    private final UserSettingService userSettingService;

    public SettingsController(UserSettingService userSettingService) {
        this.userSettingService = userSettingService;
    }

    /**
     * 读系统设置(I-8)—— 返一个「键 → 值」的 Map。
     */
    @GetMapping("")
    @Operation(summary = "系统设置", description = "读系统设置(键值对 Map)")
    @ApiOperationLog(description = "系统设置")
    public Response<Map<String, Object>> settings(
            @RequestParam(value = "scopeType", required = false) String scopeType,
            @RequestParam(value = "scopeId", required = false) String scopeId) {
        return Response.success(userSettingService.getSettings(scopeType, scopeId));
    }

    /**
     * 保存系统设置(I-9)—— 一个顶层键存一行。
     */
    @PostMapping("/update")
    @Operation(summary = "保存系统设置", description = "保存系统设置(键值对);一个顶层键存一行")
    @ApiOperationLog(description = "保存系统设置")
    public Response<Boolean> updateSettings(@RequestBody @Valid SettingsUpdateReqVO req) {
        return Response.success(userSettingService.saveSettings(req));
    }

    /**
     * 读助手偏好(E-13)。
     */
    @GetMapping("/assistant")
    @Operation(summary = "助手偏好", description = "读助手显示名和权限上限")
    @ApiOperationLog(description = "助手偏好")
    public Response<AssistantSettingsVO> assistant(
            @RequestParam(value = "operatorUserId", required = false) String operatorUserId) {
        return Response.success(userSettingService.getAssistant(operatorUserId));
    }

    /**
     * 保存助手偏好(E-14)。
     */
    @PostMapping("/assistant/update")
    @Operation(summary = "保存助手偏好", description = "保存助手显示名和权限上限(read_only/confirm/auto_write)")
    @ApiOperationLog(description = "保存助手偏好")
    public Response<AssistantSettingsVO> updateAssistant(
            @RequestBody @Valid AssistantSettingsReqVO req) {
        return Response.success(userSettingService.saveAssistant(req));
    }

    /**
     * 读记忆设置(E-15)。
     */
    @GetMapping("/memory")
    @Operation(summary = "记忆设置", description = "读记忆的运行态设置(是否启用、写入模式、最大条数)")
    @ApiOperationLog(description = "记忆设置")
    public Response<MemorySettingsVO> memory(
            @RequestParam(value = "operatorUserId", required = false) String operatorUserId) {
        return Response.success(userSettingService.getMemorySettings(operatorUserId));
    }

    /**
     * 保存记忆配置(E-16)。
     */
    @PostMapping("/memory/update")
    @Operation(summary = "保存记忆配置", description = "保存记忆配置(11 个字段)")
    @ApiOperationLog(description = "保存记忆配置")
    public Response<MemorySettingsVO> updateMemory(
            @RequestBody @Valid MemorySettingsUpdateReqVO req) {
        return Response.success(userSettingService.saveMemorySettings(req));
    }

    /**
     * 记忆总开关(E-17)。
     */
    @PostMapping("/memory/enabled")
    @Operation(summary = "记忆开关", description = "打开/关闭记忆;返回最新运行态")
    @ApiOperationLog(description = "记忆开关")
    public Response<MemorySettingsVO> memoryEnabled(@RequestBody @Valid MemoryEnabledReqVO req) {
        return Response.success(userSettingService.setMemoryEnabled(req));
    }
}

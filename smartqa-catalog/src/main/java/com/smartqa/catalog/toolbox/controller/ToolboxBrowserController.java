package com.smartqa.catalog.toolbox.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 浏览器连接状态 —— 工具箱页面的第三个标签页（{@code GET /v13/toolbox/browser/status}）。
 *
 * <p>⚠️ smartqa 现在<b>没有</b>浏览器扩展通道，所以永远是「不可用」。
 * 但接口形状先定死 —— 前端照着这个类型实现，以后接上只改后端。
 */
@RestController
@RequestMapping("/v13/toolbox/browser")
@Tag(name = "工具箱 · 浏览器连接", description = "/v13/toolbox/browser —— 本地浏览器扩展的连接状态")
public class ToolboxBrowserController {

    /**
     * 浏览器连接状态。
     *
     * @return {@code {enabled, connected, extensionAvailable}}；有配对设备时多一个 {@code device}
     */
    @GetMapping("/status")
    @Operation(summary = "浏览器连接状态", description = "本地浏览器扩展的连接状态（当前未接入浏览器通道）")
    @ApiOperationLog(description = "查询浏览器连接状态")
    public Response<Map<String, Object>> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", false);
        out.put("connected", false);
        out.put("extensionAvailable", false);
        return Response.success(out);
    }
}

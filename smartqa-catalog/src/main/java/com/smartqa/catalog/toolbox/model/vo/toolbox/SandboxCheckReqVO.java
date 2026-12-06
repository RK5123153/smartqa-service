package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

import java.util.Map;

/**
 * 沙箱探活入参 —— {@code POST /v1/engines/sandbox/check}。
 */
@Data
public class SandboxCheckReqVO {

    /**
     * 草稿配置
     */
    private Map<String, Object> config;

    /**
     * 已存配置 ID（和草稿二选一）
     */
    private String configId;

    /**
     * 是否深探（更慢，但能验到更多能力）
     */
    private Boolean deep;

    /**
     * 模板查询：要保证有标准模板
     */
    private Boolean ensureStandard;

    /**
     * 模板查询：替换标准模板
     */
    private Boolean replaceStandard;

    /**
     * 模板查询：要保证有桌面模板
     */
    private Boolean ensureDesktop;

    /**
     * 模板查询：替换桌面模板
     */
    private Boolean replaceDesktop;
}

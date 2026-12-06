package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 沙箱配置记录 —— {@code /v1/engines/sandbox/config/*} 的返回体。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SandboxConfigRecordVO {

    private String id;

    private String name;

    private String description;

    /**
     * 沙箱类型：docker / e2b / cube …
     */
    private String sandboxType;

    /**
     * 配置体
     */
    private Map<String, Object> config;

    private String createdAt;

    private String updatedAt;
}

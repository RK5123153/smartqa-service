package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Ollama 服务状态 —— {@code GET /v1/engines/ollama/status}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class OllamaStatusVO {

    /**
     * 能不能连上
     */
    private Boolean available;

    /**
     * 版本号
     */
    private String version;

    /**
     * 连不上 / 连上了但不对劲的原因
     */
    private String error;

    /**
     * 服务地址
     */
    private String baseUrl;
}

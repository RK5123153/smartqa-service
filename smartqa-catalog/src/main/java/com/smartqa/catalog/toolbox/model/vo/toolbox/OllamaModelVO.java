package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Ollama 里已装的模型 —— {@code POST /v1/engines/ollama/model/list}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class OllamaModelVO {

    /**
     * 模型名（带 tag，比如 qwen3:8b）
     */
    private String name;

    /**
     * 体积（字节）
     */
    private Long size;

    /**
     * 内容摘要
     */
    private String digest;

    /**
     * 最近修改时间（ISO-8601）
     */
    private String modifiedAt;
}

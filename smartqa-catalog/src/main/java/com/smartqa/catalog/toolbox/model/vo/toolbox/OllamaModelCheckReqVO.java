package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

import java.util.List;

/**
 * 批量检查 Ollama 里有没有这些模型 —— {@code POST /v1/engines/ollama/model/check}。
 */
@Data
public class OllamaModelCheckReqVO {

    /**
     * 要检查的模型名
     */
    private List<String> models;
}

package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 启动一个 Ollama 模型下载 —— {@code POST /v13/engine/ollama/model/download}。
 */
@Data
public class OllamaDownloadReqVO {

    @NotBlank(message = "模型名不能为空")
    private String modelName;
}

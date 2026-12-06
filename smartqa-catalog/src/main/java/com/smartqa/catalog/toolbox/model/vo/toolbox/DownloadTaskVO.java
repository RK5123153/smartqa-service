package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个模型下载任务 —— Ollama 分区的下载进度。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class DownloadTaskVO {

    /**
     * 任务 ID
     */
    private String taskId;

    /**
     * 模型名
     */
    private String modelName;

    /**
     * 状态：pending / running / success / failed
     */
    private String status;

    /**
     * 进度（0-100）
     */
    private Integer progress;

    /**
     * 失败原因
     */
    private String error;
}

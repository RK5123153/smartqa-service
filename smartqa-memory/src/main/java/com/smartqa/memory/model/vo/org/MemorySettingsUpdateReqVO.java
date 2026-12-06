package com.smartqa.memory.model.vo.org;

import lombok.Data;

/**
 * 记忆配置 —— 入参(E-16)。
 *
 * <p>字段与 WeKnora 的 {@code MemoryConfig} 一一对应。
 */
@Data
public class MemorySettingsUpdateReqVO {

    /**
     * 是否启用记忆
     */
    private Boolean enabled;

    /**
     * 写入模式:explicit_only / auto
     */
    private String writeMode;

    /**
     * 抽取用的模型 ID(不透明字符串)
     */
    private String extractModelId;

    /**
     * 最大条数
     */
    private Integer maxItems;

    /**
     * 抽取延迟(秒)
     */
    private Integer extractDelaySeconds;

    /**
     * 抽取最小间隔(秒)
     */
    private Integer extractMinIntervalSeconds;

    /**
     * 抽取指令
     */
    private String extractInstructions;

    /**
     * 兴趣阈值
     */
    private Double interestThreshold;

    /**
     * 是否做检索条件化
     */
    private Boolean retrievalConditioning;

    /**
     * 向量化用的模型 ID(不透明字符串)
     */
    private String embeddingModelId;

    /**
     * 是否开启向量召回
     */
    private Boolean vectorRecall;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

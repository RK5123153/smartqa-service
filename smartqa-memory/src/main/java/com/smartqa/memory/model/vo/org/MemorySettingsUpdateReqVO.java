package com.smartqa.memory.model.vo.org;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import lombok.Data;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 记忆配置 —— 入参(E-16)。
 *
 * <p>字段与 WeKnora 的 {@code MemoryConfig} 一一对应。
 *
 * <p>⚠️ <b>本 VO 是「增量合并」语义,不是「整体覆盖」</b>:请求体里<b>没出现</b>的字段保持原值,
 * 只有<b>显式出现</b>的字段才写库(见 {@link #getPresentFields()})。
 * 早期版本是整体覆盖 —— 后端 new 一个 Map 再 put 全部 11 个字段,
 * 没传的字段被静默写成 null,前端只传 3 个字段就会抹掉另外 8 个高级配置。
 *
 * <p>⚠️ <b>显式传 {@code null} 仍然是「清空这个字段」</b>,和「不传」是两回事:
 * {@code {"extractInstructions": null}} 会把抽取指令清掉,{} 不会动它。
 * 靠 {@code @JsonSetter} 只在属性<b>出现在 JSON 里</b>时才回调来区分
 * (Jackson 对「属性缺失」和「属性为 null」的处理路径不同)。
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

    /**
     * 本次请求里<b>显式出现过</b>的配置字段名(不含 operatorUserId)。
     *
     * <p>服务层据此决定哪些字段要写库:在集合里 → 写(含 null,表示清空);不在 → 保持原值。
     */
    @JsonIgnore
    private final Set<String> presentFields = new LinkedHashSet<>();

    @JsonSetter("enabled")
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
        presentFields.add("enabled");
    }

    @JsonSetter("writeMode")
    public void setWriteMode(String writeMode) {
        this.writeMode = writeMode;
        presentFields.add("writeMode");
    }

    @JsonSetter("extractModelId")
    public void setExtractModelId(String extractModelId) {
        this.extractModelId = extractModelId;
        presentFields.add("extractModelId");
    }

    @JsonSetter("maxItems")
    public void setMaxItems(Integer maxItems) {
        this.maxItems = maxItems;
        presentFields.add("maxItems");
    }

    @JsonSetter("extractDelaySeconds")
    public void setExtractDelaySeconds(Integer extractDelaySeconds) {
        this.extractDelaySeconds = extractDelaySeconds;
        presentFields.add("extractDelaySeconds");
    }

    @JsonSetter("extractMinIntervalSeconds")
    public void setExtractMinIntervalSeconds(Integer extractMinIntervalSeconds) {
        this.extractMinIntervalSeconds = extractMinIntervalSeconds;
        presentFields.add("extractMinIntervalSeconds");
    }

    @JsonSetter("extractInstructions")
    public void setExtractInstructions(String extractInstructions) {
        this.extractInstructions = extractInstructions;
        presentFields.add("extractInstructions");
    }

    @JsonSetter("interestThreshold")
    public void setInterestThreshold(Double interestThreshold) {
        this.interestThreshold = interestThreshold;
        presentFields.add("interestThreshold");
    }

    @JsonSetter("retrievalConditioning")
    public void setRetrievalConditioning(Boolean retrievalConditioning) {
        this.retrievalConditioning = retrievalConditioning;
        presentFields.add("retrievalConditioning");
    }

    @JsonSetter("embeddingModelId")
    public void setEmbeddingModelId(String embeddingModelId) {
        this.embeddingModelId = embeddingModelId;
        presentFields.add("embeddingModelId");
    }

    @JsonSetter("vectorRecall")
    public void setVectorRecall(Boolean vectorRecall) {
        this.vectorRecall = vectorRecall;
        presentFields.add("vectorRecall");
    }

    /**
     * 本次显式传入的字段名(只读视图)。
     */
    @JsonIgnore
    public Set<String> getPresentFields() {
        return Collections.unmodifiableSet(presentFields);
    }
}

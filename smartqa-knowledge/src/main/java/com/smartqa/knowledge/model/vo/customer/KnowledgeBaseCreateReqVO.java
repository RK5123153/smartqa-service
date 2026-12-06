package com.smartqa.knowledge.model.vo.customer;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 新建知识库的入参。
 *
 * <p>⚠️ <b>只传「名字 + 可选字段」,不传 {@code enabled}</b>:新建的知识库默认启用
 * (建完就要能在下拉框里选到,不然用户会以为没建上)。要停用走 update 接口。
 *
 * <p>⚠️ <b>{@code code} 可不传</b>:后端自动生成 {@code kb_时间戳_随机数}。
 * 传了就要全局唯一(表上有唯一约束),而且不能用 {@code default}(系统保留)。
 */
@Data
public class KnowledgeBaseCreateReqVO {

    /**
     * 知识库名称 —— 必填,前端列表 / 下拉框展示用的
     */
    @NotBlank(message = "知识库名称不能为空")
    private String name;

    /**
     * 知识库编码 —— 机器可读的稳定标识;可不传(自动生成),传了必须唯一
     */
    private String code;

    private String description;

    /**
     * 这个库用哪个向量模型 —— 可不传。
     *
     * <p>⚠️ <b>不传时用全局默认模型</b>({@code app.customer-service.embedding.model})。
     * 目前向量化实际走的是全局配置,这一列是给「不同库用不同模型」留的位置
     * (见 {@code AiCsKnowledgeBaseDO#embeddingModel})。
     */
    private String embeddingModel;
}

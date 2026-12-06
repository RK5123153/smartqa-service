package com.smartqa.knowledge.model.vo.customer;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 查知识库详情的入参。
 *
 * <p>⚠️ <b>路径是 POST {@code /v1/knowledge-bases/detail} 而不是
 * GET {@code /v1/knowledge-bases/{id}}</b>:这组接口统一「动词路径 + POST」,
 * 而且 GET 版容易和 {@code GET /v1/knowledge-bases/list} 抢路径 ——
 * <b>一个接口只留一个路径</b>。
 */
@Data
public class KnowledgeBaseDetailReqVO {

    /**
     * 知识库 ID —— 必填
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long id;
}

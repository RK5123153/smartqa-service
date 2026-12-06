package com.smartqa.knowledge.model.vo.customer;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 删除知识库的入参。
 *
 * <p>⚠️ <b>不是想删就能删</b>(服务端会挡):
 * <ul>
 *   <li>默认知识库({@code code='default'})不许删;</li>
 *   <li>库下还有文件(已入库的、还在传的)不许删 —— 先删文件再删库,不然那些文件会变成孤儿。</li>
 * </ul>
 */
@Data
public class KnowledgeBaseDeleteReqVO {

    /**
     * 知识库 ID —— 必填
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long id;
}

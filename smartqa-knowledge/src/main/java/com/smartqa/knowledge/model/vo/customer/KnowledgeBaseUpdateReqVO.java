package com.smartqa.knowledge.model.vo.customer;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 更新知识库的入参。
 *
 * <p>⚠️ <b>动态更新:只改传了的字段</b> —— 没传的字段(null)一律不碰,
 * 别把运营没打算改的值覆盖掉(比如只想改个名字,结果把 enabled 清成了 null)。
 *
 * <p>⚠️ <b>{@code code} 不在可改范围里</b>:编码是「机器可读的稳定标识」,
 * 前端可能拿它做路由/缓存键,改了等于换了把钥匙 —— 要换编码只能删了重建。
 */
@Data
public class KnowledgeBaseUpdateReqVO {

    /**
     * 知识库 ID —— 必填
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long id;

    /**
     * 新名称 —— 不传就不改
     */
    private String name;

    /**
     * 新描述 —— 不传就不改(传空串 = 清空)
     */
    private String description;

    /**
     * 新向量模型 —— 不传就不改
     */
    private String embeddingModel;

    /**
     * 是否启用 —— 不传就不改。
     *
     * <p>⚠️ <b>停用的库不出现在上传页的下拉框里</b>({@code GET /v1/knowledge-bases/list}
     * 只返回启用中的),但它名下的文件还在,按 ID 直接查还是查得到(那是给排查用的)。
     */
    private Boolean enabled;
}

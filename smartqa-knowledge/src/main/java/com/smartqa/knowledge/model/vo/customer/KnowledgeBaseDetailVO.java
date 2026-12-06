package com.smartqa.knowledge.model.vo.customer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 知识库详情 —— 知识库管理页的一行数据。
 *
 * <p>{@code POST /v1/knowledge-bases/create}、{@code POST /v1/knowledge-bases/detail}、
 * {@code POST /v1/knowledge-bases/list-all} 三个接口的响应都用它:
 * <ul>
 *   <li>create —— 刚建出来的库,三个统计数都是 0;</li>
 *   <li>detail —— 单个库,统计数是实时查的;</li>
 *   <li>list-all —— 全部库(含停用的),统计数一次 SQL 带出来。</li>
 * </ul>
 *
 * <p>⚠️ <b>和 {@link KnowledgeBaseVO} 的分工</b>:那个是「上传页下拉框的选项」
 * (只要 id / code / name / description / defaultKb,只含启用中的);这个是「管理页的一行」
 * (多了 embeddingModel / enabled / 统计数 / 时间)。两个接口各用各的,别混用。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeBaseDetailVO {

    /**
     * 知识库 ID
     */
    private Long id;

    /**
     * 知识库编码(机器可读的稳定标识)
     */
    private String code;

    /**
     * 知识库名称
     */
    private String name;

    private String description;

    /**
     * 是不是默认知识库(请求没带知识库 ID 时,文件落到它名下)
     */
    private Boolean defaultKb;

    /**
     * 这个库用的向量模型
     */
    private String embeddingModel;

    /**
     * 是否启用(停用的不出现在上传页下拉框里,但名下的文件还在)
     */
    private Boolean enabled;

    /**
     * 这个库下的已入库文件数
     */
    private Long fileCount;

    /**
     * 这个库下文件的切片总数
     */
    private Long chunkCount;

    /**
     * 这个库下文件的向量总数
     */
    private Long vectorCount;

    private Instant createTime;

    private Instant updateTime;
}

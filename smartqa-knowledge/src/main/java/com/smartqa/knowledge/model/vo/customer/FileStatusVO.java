package com.smartqa.knowledge.model.vo.customer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件处理状态的响应 —— {@code GET /customer-service/file/{id}/status}。
 *
 * <p>⚠️ <b>状态码和文件管理列表是同一套</b>({@code FileListStatusEnum} 的列表统一状态码:
 * 1待处理 2向量化中 3已完成 4失败),前端不用为「单查状态」和「列表里的状态」写两套判断。
 *
 * <p>⚠️ <b>这个接口只认知识库文件</b>({@code t_ai_customer_service_md_storage}):
 * 还没合并完的上传会话({@code recordType=upload})的状态在文件列表里直接带,
 * 不需要单独查。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileStatusVO {

    /**
     * 文件 ID(知识库文件表的主键)
     */
    private Long id;

    /**
     * 处理状态码(列表统一状态码:1待处理 2向量化中 3已完成 4失败)
     */
    private Integer status;

    /**
     * 状态的中文说明(「待处理」「向量化中」「已完成」「失败」)
     */
    private String statusDesc;

    /**
     * 切出来的块数(还没切完时是 0 或之前的值)
     */
    private Integer chunkCount;

    /**
     * 已入库的向量条数(还没向量化完时是 0 或之前的值)
     */
    private Integer vectorCount;

    /**
     * 处理失败的原因(成功时是 null)
     */
    private String errorMsg;
}

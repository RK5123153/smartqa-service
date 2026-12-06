package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 文件夹里的一个文件 —— {@code PageResponse<FileItemVO>} 的元素。
 *
 * <p>⚠️ <b>{@code status} 用的是「文件列表」那套状态码</b>(1待处理 2向量化中 3已完成 4失败),
 * 和既有 {@code POST /customer-service/file/list} <b>完全一致</b>
 * (见 {@code FileListStatusEnum})—— 前端不用为「文件夹里的文件」写第二套状态判断。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FileItemVO {

    /**
     * 知识库文件 ID
     */
    private Long id;

    /**
     * 原始文件名(展示用)
     */
    private String originalFileName;

    /**
     * 文件大小(字节)
     */
    private Long fileSize;

    /**
     * 处理状态码(和 {@code /file/list} 同一套:1待处理 2向量化中 3已完成 4失败)
     */
    private Integer status;

    /**
     * 处理状态的中文说明
     */
    private String statusDesc;

    /**
     * 切分出的块数
     */
    private Integer chunkCount;

    /**
     * 已入库的向量数
     */
    private Integer vectorCount;

    /**
     * 备注
     */
    private String remark;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 所在文件夹路径(空串 = 根目录)
     */
    private String folderPath;

    /**
     * 创建时间
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;
}

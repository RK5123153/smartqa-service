package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 知识库的文件夹树 —— 照抄 WeKnora {@code KnowledgeFolderTree}。
 *
 * <p>⚠️ <b>{@code rootDocumentCount} 是「直接放在根目录」的文件数</b>,
 * 不等于 {@code totalDocumentCount}(全库文件数)——
 * 一个放在 {@code docs/a} 里的文件,前者不数、后者数。
 *
 * <p>⚠️ <b>树是现算的</b>:路径串模型没有「文件夹表」,
 * 每次请求都从文件表聚合一次(一条 GROUP BY,见 Service 的实现说明),不会读到过期快照。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FolderTreeVO {

    /**
     * 直接放在根目录的文件数
     */
    private long rootDocumentCount;

    /**
     * 全库文件数(所有文件夹里的加起来)
     */
    private long totalDocumentCount;

    /**
     * 顶层文件夹(按名字排序)
     */
    private List<FolderNodeVO> folders;
}

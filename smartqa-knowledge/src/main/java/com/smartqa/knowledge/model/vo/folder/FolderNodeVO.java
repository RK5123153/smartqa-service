package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 文件夹树的一个节点 —— 照抄 WeKnora {@code internal/types/knowledge_folder.go} 的
 * {@code KnowledgeFolderNode}。
 *
 * <p>⚠️ <b>两个计数不是一个意思</b>:
 * <ul>
 *   <li>{@code documentCount} = <b>直属</b>在这个文件夹里的文件数(不含子文件夹);</li>
 *   <li>{@code totalCount} = 这个文件夹 + <b>所有子文件夹</b>里的文件数(递归合计)。</li>
 * </ul>
 * 前端树控件要用 {@code totalCount} 显示「这个分支下一共多少文件」,
 * 用 {@code documentCount} 显示「这一层自己放了多少文件」—— 分清这两个,树上才不会显示错。
 *
 * <p>⚠️ <b>{@code path} 是规范路径</b>(没有前导 {@code "/"},根目录是空串),
 * 和 WeKnora 的 {@code folder_path} 一个口径。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FolderNodeVO {

    /**
     * 规范路径(如 {@code docs/spec};根目录是空串)
     */
    private String path;

    /**
     * 路径的最后一段 —— 树上显示的标签
     */
    private String name;

    /**
     * 直属文件数
     */
    private long documentCount;

    /**
     * 含子目录的文件总数
     */
    private long totalCount;

    /**
     * 直接子目录(按名字排序)
     */
    private List<FolderNodeVO> children;
}

package com.smartqa.knowledge.model.vo.folder;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 删除文件夹 —— {@code POST /customer-service/folder/delete}。
 *
 * <p>⚠️ <b>路径串模型下没有「文件夹行」可删</b>(WeKnora 也没有这个接口):
 * 「删除文件夹」的语义是<b>把这个文件夹(含子树)里的文件全部移到根目录</b>。
 * 不会有孤儿行 —— 因为压根就没有文件夹行。
 */
@Data
public class FolderDeleteReqVO {

    /**
     * 知识库 ID
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long kbId;

    /**
     * 要删的文件夹路径 —— 根目录是「系统文件夹」,不许删
     */
    private String path;
}

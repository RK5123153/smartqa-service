package com.smartqa.knowledge.model.vo.folder;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 移动文件到某个文件夹 —— {@code POST /customer-service/folder/move}。
 *
 * <p>⚠️ <b>{@code ids} 是知识库文件(文档)的 id</b>,不是上传会话的 id:
 * 文件夹树挂的是「知识库文档」,不是还没合并完的分片上传会话。
 *
 * <p>⚠️ <b>单批上限 200</b>(和 WeKnora {@code internal/handler/knowledge.go:1666-1675} 一致):
 * 一次搬几千个文件会让一条 UPDATE 锁住几千行,还可能超时。
 */
@Data
public class FolderMoveReqVO {

    /**
     * 目标知识库 ID —— 文件必须属于这个库(不许跨库搬)
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long kbId;

    /**
     * 要移动的文件 ID(单批 ≤ 200)
     */
    @NotEmpty(message = "文件列表不能为空")
    private List<Long> ids;

    /**
     * 目标文件夹路径 —— {@code ""}(空串)表示根目录
     */
    private String targetPath;
}

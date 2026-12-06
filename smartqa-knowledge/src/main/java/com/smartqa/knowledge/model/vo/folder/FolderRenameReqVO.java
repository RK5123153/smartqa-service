package com.smartqa.knowledge.model.vo.folder;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 重命名文件夹 —— {@code POST /customer-service/folder/rename}。
 *
 * <p>⚠️ <b>路径串模型下「重命名」= 给整棵子树换前缀</b>:
 * 把 {@code /a} 改名成 {@code /b},{@code /a} 和 {@code /a/x} 里的文件一起变成 {@code /b} 和 {@code /b/x}。
 * 这是<b>一条 UPDATE</b>(前缀重写),不是「逐个子目录递归改」。
 *
 * <p>⚠️ <b>{@code newName} 是单段名</b>(不能带 {@code "/"}):
 * 要换父目录(把文件夹搬到别处)用 {@link #newPath}。
 */
@Data
public class FolderRenameReqVO {

    /**
     * 知识库 ID
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long kbId;

    /**
     * 要改名的文件夹路径 —— 根目录不能改名
     */
    private String path;

    /**
     * 新的名字(单段,不带分隔符)
     */
    private String newName;

    /**
     * 可选:<b>整条新路径</b> —— 用来把文件夹搬到别的父目录下。
     *
     * <p>⚠️ 传了它就以它为准({@code newName} 忽略),没传才按
     * 「原路径的父目录 + newName」算。
     *
     * <p>⚠️ 新路径<b>不许落在原路径自己底下</b>(把 {@code /a} 移到 {@code /a/b} 是「自己搬进自己」),
     * 服务层会挡(20085)。
     */
    private String newPath;
}

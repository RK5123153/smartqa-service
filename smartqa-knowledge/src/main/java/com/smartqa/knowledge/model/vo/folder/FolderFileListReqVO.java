package com.smartqa.knowledge.model.vo.folder;

import com.smartqa.common.model.common.BasePageQuery;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 列出某个文件夹里的文件 —— {@code POST /customer-service/folder/file/list}。
 *
 * <p>⚠️ <b>子类绝对不许加 {@code @Builder}</b>:Lombok 的 {@code @Builder} 只收集本类字段,
 * 父类的 {@code current} / {@code size} 会被<b>静默丢掉</b>(编译能过,调用方却设不进去)。
 *
 * <p>⚠️ <b>只列「直属」的文件</b>(路径完全等于目标路径),
 * 不含子文件夹里的文件 —— 子文件夹在树上是另一层,前端点进去再调一次这个接口。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class FolderFileListReqVO extends BasePageQuery {

    /**
     * 知识库 ID
     */
    @NotNull(message = "知识库 ID 不能为空")
    private Long kbId;

    /**
     * 文件夹路径 —— 空串(或不传)表示根目录
     */
    private String path;
}

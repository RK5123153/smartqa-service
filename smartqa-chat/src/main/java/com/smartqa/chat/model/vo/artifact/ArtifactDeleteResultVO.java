package com.smartqa.chat.model.vo.artifact;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 产物删除结果 —— {@code POST /v13/artifact/delete}(契约 B-2)的出参。
 *
 * <p>⚠️ <b>{@code deleted} 是「删掉了几行」,不是字节数</b>:一行 = 一份源文件,
 * 按三元组删的时候可能一次删掉多行(历史上同一份文件被拆成多行的老数据)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArtifactDeleteResultVO {

    /**
     * 被删掉的那个产物的文件名
     */
    private String fileName;

    /**
     * 墓碑掉的行数
     */
    private Integer deleted;
}

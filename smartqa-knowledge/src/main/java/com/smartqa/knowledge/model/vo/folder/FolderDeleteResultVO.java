package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 删除文件夹的结果 —— {@code Response<FolderDeleteResultVO>}。
 *
 * <p>⚠️ {@code movedToRoot} = 被移到根目录的文件数(该文件夹直属 + 所有子目录里的)。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FolderDeleteResultVO {

    /**
     * 被移到根目录的文件数
     */
    private long movedToRoot;
}

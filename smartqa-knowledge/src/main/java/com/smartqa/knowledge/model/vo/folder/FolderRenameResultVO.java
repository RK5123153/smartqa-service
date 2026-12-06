package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 重命名的结果 —— {@code Response<FolderRenameResultVO>}。
 *
 * <p>⚠️ {@code path} 是<b>改完之后</b>的新路径,前端拿它刷新树。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FolderRenameResultVO {

    /**
     * 改完之后的文件夹路径
     */
    private String path;
}

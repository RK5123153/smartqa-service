package com.smartqa.knowledge.model.vo.folder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 移动文件的结果 —— {@code Response<FolderMoveResultVO>}。
 *
 * <p>⚠️ {@code moved} 是<b>实际改动的行数</b>,不是请求里的 ID 个数:
 * 请求里可能有已被删掉的 ID(前端页面停留太久),实际搬动的条数会少。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FolderMoveResultVO {

    /**
     * 实际移动的文件数
     */
    private long moved;
}

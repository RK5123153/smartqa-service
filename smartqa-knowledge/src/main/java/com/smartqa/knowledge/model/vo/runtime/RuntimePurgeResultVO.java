package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 清理归档队列的结果 —— {@code Response<RuntimePurgeResultVO>}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RuntimePurgeResultVO {

    /**
     * 是否成功
     */
    private boolean success;

    /**
     * 清掉的条数
     */
    private long deleted;
}

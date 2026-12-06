package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 任务列表的结果 —— {@code Response<RuntimeTaskListVO>}。
 *
 * <p>⚠️ <b>{@code available} 的含义是「这些任务是真的」</b>:
 * 本项目的队列宿主就是 knowledge(向量化 worker 在本模块),
 * 任务是从真实的表里查出来的。取不到时会返回 false + 空列表,而不是编一批假任务。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RuntimeTaskListVO {

    /**
     * 队列数据是否可用
     */
    private boolean available;

    /**
     * 本页任务
     */
    private List<RuntimeTaskVO> tasks;

    /**
     * 本页条数
     */
    private int pageSize;

    /**
     * 还有没有下一页
     */
    private boolean hasMore;

    /**
     * 下一页的游标 —— 没有下一页时为 null
     */
    private String nextCursor;
}

package com.smartqa.knowledge.model.vo.runtime;

import lombok.Data;

/**
 * 列队列里的任务 —— {@code POST /customer-service/runtime/task/list}。
 *
 * <p>⚠️ <b>游标分页</b>(不是页码分页):任务列表是「一直在动的」,
 * 用页码分页的话,翻页期间新任务进来会让页码漂移 —— 游标按 ID 往后翻,不会重复也不会漏。
 */
@Data
public class RuntimeTaskListReqVO {

    /**
     * 队列名:vectorize(向量化的文件) / upload(分片上传会话)
     */
    private String queue;

    /**
     * 状态过滤:pending / active / completed / retry;空 = 不按状态过滤
     */
    private String state;

    /**
     * 游标(上一页最后一条的 ID);不传 = 从头开始
     */
    private String cursor;

    /**
     * 一页多少条(默认 20,上限 100)
     */
    private Integer pageSize;
}

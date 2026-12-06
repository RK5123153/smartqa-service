package com.smartqa.knowledge.model.vo.runtime;

import lombok.Data;

/**
 * 对任务执行一个动作 —— {@code POST /customer-service/runtime/task/action}。
 *
 * <p>⚠️ <b>动作只有三种</b>(和 WeKnora 一致):{@code cancel} / {@code run_now} / {@code delete}。
 */
@Data
public class RuntimeTaskActionReqVO {

    /**
     * 队列名:vectorize / upload
     */
    private String queue;

    /**
     * 任务 ID
     */
    private String taskId;

    /**
     * 动作:cancel(取消) / run_now(立刻重跑) / delete(删除)
     */
    private String action;
}

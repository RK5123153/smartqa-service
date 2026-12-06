package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个工作池的运行态 —— 照抄 WeKnora {@code api/system/index.ts:621-629} 的
 * {@code RuntimeWorkerPool}。
 *
 * <p>⚠️ <b>{@code instances} / {@code clusterCapacity} 恒为 0</b>:
 * 本项目没有接注册中心去统计「集群里有几个实例」「集群总容量是多少」——
 * 与其编一个数字,不如给 0 并在字段说明里写清「0 = 未采集」。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RuntimeWorkerPoolVO {

    /**
     * 池名
     */
    private String name;

    /**
     * 并发度 —— 来自 worker 的真实配置(消费线程数 / 轮询线程数)
     */
    private int concurrency;

    /**
     * 池里的队列条数
     */
    private int queueCount;

    /**
     * 实例数 —— <b>未采集,恒为 0</b>
     */
    private int instances;

    /**
     * 集群总容量 —— <b>未采集,恒为 0</b>
     */
    private long clusterCapacity;

    /**
     * 正在处理的任务数(真实值)
     */
    private long active;

    /**
     * 利用率 = active / concurrency(0 = 空闲)
     */
    private double utilization;
}

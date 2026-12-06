package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 任务队列的运行态总览 —— {@code Response<RuntimeQueuesVO>}。
 *
 * <p>⚠️ <b>{@code available} 的含义是「这些数字是真的」</b>:
 * 本项目里队列的真实宿主就是 knowledge(向量化 worker 在本模块),
 * 所以队列状态是从<b>真实的库表</b>聚合出来的,不是编的。
 * 取不到的时候(比如将来拆成独立队列服务)这个标志会是 false,
 * 前端就知道该显示「不可用」而不是「队列是空的」。
 *
 * <p>⚠️ <b>字段口径说明</b>(哪些是真数据、哪些是「未采集」):
 * <ul>
 *   <li>{@code queues} / {@code pools} 里的计数:<b>全部来自真实表查询</b>;</li>
 *   <li>{@code upstreamConcurrency} / {@code parseConcurrency}:来自 worker 的真实并发配置;</li>
 *   <li>{@code wikiConcurrency}:本项目<b>没有 wiki 通道</b>,恒为 0;</li>
 *   <li>{@code models} / {@code modelLimiterAvailable}:本项目<b>没有模型并发限流器</b>,
 *       恒为 false + 空数组;</li>
 *   <li>{@code pools[].instances} / {@code clusterCapacity}:<b>没有实例注册中心采集</b>,恒为 0
 *       (0 的含义是「未采集」,不是「集群里没有实例」);</li>
 *   <li>{@code queues[].memoryUsageBytes}:<b>没有采集 JVM 内存</b>,恒为 0。</li>
 * </ul>
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RuntimeQueuesVO {

    /**
     * 队列数据是否可用
     */
    private boolean available;

    /**
     * 上游(文件入库流水线)并发度
     */
    private int upstreamConcurrency;

    /**
     * 解析(切分 + 向量化)并发度
     */
    private int parseConcurrency;

    /**
     * Wiki 通道并发度 —— 本项目没有这条通道,恒为 0
     */
    private int wikiConcurrency;

    /**
     * 工作池
     */
    private List<RuntimeWorkerPoolVO> pools;

    /**
     * 各条队列的实时统计
     */
    private List<QueueStatVO> queues;

    /**
     * 模型限流器是否可用 —— 本项目没有,恒为 false
     */
    private boolean modelLimiterAvailable;

    /**
     * 模型运行态 —— 本项目没有模型限流器,恒为空数组
     */
    private List<ModelRuntimeStatVO> models;

    /**
     * 采样时间戳(毫秒)
     */
    private long timestamp;
}

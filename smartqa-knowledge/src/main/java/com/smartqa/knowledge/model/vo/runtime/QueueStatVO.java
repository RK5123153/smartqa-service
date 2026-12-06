package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一条队列的实时统计 —— 照抄 WeKnora {@code api/system/index.ts:603-619} 的 {@code QueueStat}。
 *
 * <p>⚠️ <b>计数全部来自真实表查询</b>,没有一个是编出来的:
 * 「向量化队列」来自知识库文件表的状态分布,「上传队列」来自上传会话表的状态分布。
 *
 * <p>⚠️ <b>{@code scheduled} / {@code retry} / {@code archived} 恒为 0</b>:
 * 本项目的任务状态机是「待处理 → 向量化中 → 已完成/失败」,
 * <b>没有</b>「定时调度」「重试计数」「归档」这三样东西 ——
 * 与其编一个数字上去,不如老老实实给 0(含义是「这个维度不存在」)。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class QueueStatVO {

    /**
     * 队列名(前端按它调后面的接口)
     */
    private String name;

    /**
     * 所属工作池
     */
    private String pool;

    /**
     * 权重(本项目每个队列恒为 1 —— 结构性常量,不是统计值)
     */
    private int weight;

    /**
     * 队列里的任务总数
     */
    private long size;

    /**
     * 待处理
     */
    private long pending;

    /**
     * 处理中
     */
    private long active;

    /**
     * 定时调度中 —— 本项目没有调度器,恒为 0
     */
    private long scheduled;

    /**
     * 重试中 —— 本项目没有重试计数,恒为 0
     */
    private long retry;

    /**
     * 已归档 —— 本项目没有归档状态,恒为 0
     */
    private long archived;

    /**
     * 已完成
     */
    private long completed;

    /**
     * 已处理(累计)
     */
    private long processed;

    /**
     * 失败
     */
    private long failed;

    /**
     * 是否暂停 —— 本项目没有暂停开关,恒为 false
     */
    private boolean paused;

    /**
     * 平均时延(毫秒)—— <b>真实算出来的</b>:已完成任务的
     * 「最后一次状态变更时间 − 入库时间」的均值。
     *
     * <p>⚠️ <b>这是端到端时延,不是纯处理耗时</b>:本项目没有单独记「开始处理 / 处理结束」
     * 两个时刻,所以只能这么近似。排队等待算在里面;而且一个后来被改过备注的老文件,
     * 它的 {@code update_time} 会被刷新,算出来的时延会偏大。
     */
    private long latencyMs;

    /**
     * 队列占用的内存字节数 —— <b>没有采集,恒为 0</b>(0 的含义是「未采集」)
     */
    private long memoryUsageBytes;
}

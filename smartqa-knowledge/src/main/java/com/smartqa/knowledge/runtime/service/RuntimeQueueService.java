package com.smartqa.knowledge.runtime.service;

import com.smartqa.knowledge.model.vo.runtime.*;

/**
 * 任务队列的运行态 —— <b>队列的真实宿主就是 knowledge</b>。
 *
 * <p>⚠️ <b>为什么这一段在 knowledge 而不是别的地方</b>:
 * 向量化 worker(消费者 + 文件处理状态链「待处理 → 向量化中 → 已完成/失败」)
 * 本来就跑在本模块里,队列状态是<b>自家库表里的真实数据</b>。
 * 跨服务去问别人「你的队列什么样」既拿不到,又违反模块边界。
 *
 * <p>⚠️ <b>没有队列表</b>:任务就是「一个知识库文件」或「一次分片上传会话」,
 * 状态就写在它们各自的 {@code status} 列上 —— 不另造一张影子表。
 */
public interface RuntimeQueueService {

    /**
     * 队列总览 —— 各条队列的实时统计 + 工作池 + 并发度。
     */
    RuntimeQueuesVO queues();

    /**
     * 列队列里的任务(游标分页)。
     *
     * @param req 队列名 + 状态(可选)+ 游标(可选)+ 每页条数(可选)
     */
    RuntimeTaskListVO listTasks(RuntimeTaskListReqVO req);

    /**
     * 对任务执行一个动作(cancel / run_now / delete)。
     *
     * @param req 队列名 + 任务 ID + 动作
     * @return true = 动作执行成功
     */
    boolean action(RuntimeTaskActionReqVO req);

    /**
     * 清理归档队列。
     *
     * @param req 队列名
     */
    RuntimePurgeResultVO purgeArchived(RuntimePurgeReqVO req);
}

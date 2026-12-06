package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 队列里的一个任务 —— 照抄 WeKnora {@code api/system/index.ts:661-689} 的 {@code RuntimeTask}。
 *
 * <p>⚠️ <b>本项目的「任务」就是「一个知识库文件」或「一次分片上传会话」</b>:
 * 没有独立的队列表 —— 任务状态就写在文件表 / 上传会话表的 {@code status} 列上,
 * 所以这里的每个字段都是那两张表里的真实列,不是另造的一套影子状态。
 *
 * <p>⚠️ <b>{@code state} 的取值</b>(和 WeKnora 同一套):
 * {@code pending} / {@code active} / {@code completed} / {@code retry}
 * (本项目没有 {@code scheduled} / {@code archived} 这两个状态)。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RuntimeTaskVO {

    /**
     * 任务 ID(该队列内的数字 ID)
     */
    private String id;

    /**
     * 所属队列
     */
    private String queue;

    /**
     * 任务类型(向量化的文件 / 分片上传会话)
     */
    private String type;

    /**
     * 状态:pending / active / completed / retry
     */
    private String state;

    /**
     * 这个任务允许的动作(前端按它渲染按钮)
     */
    private List<String> allowedActions;

    /**
     * 最近一次失败的原因
     */
    private String lastError;

    /**
     * 最近一次失败的时间
     */
    private Instant lastFailedAt;

    /**
     * 下次处理时间 —— 本项目没有调度器,恒为 null
     */
    private Instant nextProcessAt;

    /**
     * 开始处理的时间
     */
    private Instant startedAt;

    /**
     * 完成时间
     */
    private Instant completedAt;

    /**
     * 截止时间 —— 本项目没有任务截止时间,恒为 null
     */
    private Instant deadline;

    /**
     * 入队时间
     */
    private Instant enqueuedAt;

    /**
     * 已重试次数 —— 本项目没有重试计数,恒为 0
     */
    private int retried;

    /**
     * 最大重试次数 —— 同上,恒为 0
     */
    private int maxRetry;

    /**
     * 是不是「孤儿任务」—— <b>真实算出来的</b>:
     * 状态是「向量化中」但已经很久没动静了(超过回收阈值),
     * 说明处理它的进程八成已经没了,这个任务会一直卡着。
     */
    private Boolean isOrphaned;

    /**
     * 归属的 worker 角色(api / worker)
     */
    private String worker;
}

package com.smartqa.knowledge.model.vo.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个模型的运行态 —— WeKnora 的 {@code ModelRuntimeStat}。
 *
 * <p>⚠️ <b>本项目没有模型并发限流器</b>,所以 {@code RuntimeQueuesVO#models} 恒为空数组、
 * {@code modelLimiterAvailable} 恒为 false。这个类型留着是为了让响应结构完整
 * (前端可以先按它写好渲染,将来接上限流器直接填数据)。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ModelRuntimeStatVO {

    /**
     * 模型编码
     */
    private String code;

    /**
     * 模型名
     */
    private String name;

    /**
     * 提供方
     */
    private String provider;

    /**
     * 当前是否可用
     */
    private boolean available;

    /**
     * 正在处理的请求数
     */
    private int inFlight;

    /**
     * 并发上限
     */
    private int limit;
}

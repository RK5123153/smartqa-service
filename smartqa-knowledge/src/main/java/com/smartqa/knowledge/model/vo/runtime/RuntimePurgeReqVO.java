package com.smartqa.knowledge.model.vo.runtime;

import lombok.Data;

/**
 * 清理归档队列 —— {@code POST /customer-service/runtime/task/purge-archived}。
 */
@Data
public class RuntimePurgeReqVO {

    /**
     * 队列名:vectorize / upload
     */
    private String queue;
}

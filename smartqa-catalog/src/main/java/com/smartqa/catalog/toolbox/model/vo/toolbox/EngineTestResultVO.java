package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 连通性探测的通用结果 —— 各引擎分区的 test 接口共用。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class EngineTestResultVO {

    /**
     * 通不通
     */
    private Boolean ok;

    /**
     * 结论 / 失败原因
     */
    private String message;

    /**
     * HTTP 状态码（不是 HTTP 协议时是 null）
     */
    private Integer statusCode;

    /**
     * 探测耗时（毫秒）
     */
    private Long elapsedMs;

    /**
     * 是否真的创建了 bucket（存储分区用）
     */
    private Boolean bucketCreated;
}

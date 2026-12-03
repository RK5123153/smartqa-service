package com.smartqa.common.api;

import java.util.List;

/**
 * 检索响应 —— <b>跨服务契约</b>。
 *
 * @param hits 命中的知识块(按相关度从高到低)
 */
public record RetrievalResponse(List<RagHitVO> hits) {

    /**
     * 没命中 —— 检索得到空列表,不返回 null。
     *
     * <p>⚠️ <b>「没查到」和「查挂了」是两件事</b>:没查到是正常结果(走兜底话术),
     * 查挂了是故障(该报错)。所以契约里只表达「查到了什么」,
     * 故障靠 HTTP 状态码表达 —— 调用方一眼就能分清。
     */
    public static RetrievalResponse empty() {
        return new RetrievalResponse(List.of());
    }
}

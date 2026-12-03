package com.smartqa.common.api;


/**
 * 检索请求 —— <b>跨服务契约</b>。
 *
 * @param question 用户的问题(检索的入口)
 * @param kbId     知识库 ID;null = 不按库过滤(查全部)
 * @param topK     取几条;&lt;=0 表示用服务端的默认值
 */
public record RetrievalQuery(String question, Long kbId, Integer topK) {
}

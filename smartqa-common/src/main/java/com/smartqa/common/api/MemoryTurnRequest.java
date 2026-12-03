package com.smartqa.common.api;

import com.smartqa.common.support.TurnMeta;

/**
 * 一轮对话的落库请求 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么不让 chat 直接写记忆/归档</b>:记忆在 Cassandra、归档在 PostgreSQL,
 * 两套存储的可用性、事务边界、扩展节奏都不一样。把它们圈在 memory 一个服务里,
 * chat 那边就只剩一次 HTTP 调用 —— 记忆服务挂了,聊天链路最多丢一轮上下文,
 * 而不是整个对话服务起不来。
 *
 * @param chatId          会话 ID
 * @param userMessage     用户这一轮说了什么
 * @param assistantAnswer 模型这一轮答了什么(失败轮次可以为空)
 * @param meta            模型名 / token 用量 / 是否联网搜索
 * @param status          这一轮的状态(见 {@code TurnStatus})
 * @param reasoning       思考链;只进归档,不进上下文窗口
 */
public record MemoryTurnRequest(String chatId, String userMessage, String assistantAnswer,
                                 TurnMeta meta, String status, String reasoning) {
}

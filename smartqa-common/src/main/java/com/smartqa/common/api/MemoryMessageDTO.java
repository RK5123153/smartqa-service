package com.smartqa.common.api;


/**
 * 上下文窗口里的一条消息 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>不直接传 Spring AI 的 {@code Message}</b>:那是 memory 服务内部用的类型,
 * 跨服务传会把它变成隐式契约(memory 换个存储实现,chat 就编译不过)。
 * 这里只留「角色 / 消息类型 / 正文」三样 —— 调用方拿它们重建自己的 Message。
 *
 * @param role        user / assistant / system / tool
 * @param messageType USER / ASSISTANT / SYSTEM / TOOL
 * @param content     消息正文
 */
public record MemoryMessageDTO(String role, String messageType, String content) {
}

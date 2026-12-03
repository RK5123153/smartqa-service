package com.smartqa.common.support;


/**
 * 一轮对话的状态常量 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么放在 common</b>:chat 服务判定「这一轮算不算成功」,记忆服务按同一个判定
 * 决定收不收(记忆只收成功轮次)。两边必须用同一套常量,否则会出现
 * 「chat 认为成功了、记忆认为没成功」这种查不出来的偏差。
 *
 * <p>⚠️ <b>状态字符串进库</b>:这些值会写进 {@code t_chat_message.status},
 * 改字面量等于改历史数据 —— 要改得配套写数据迁移。
 */
public final class TurnStatus {

    /** 这一轮正常结束,有正文。 */
    public static final String COMPLETED = "completed";

    /** 这一轮被中断(用户断开 / 流异常),可能只有半截。 */
    public static final String INTERRUPTED = "interrupted";

    /** 这一轮出错,没有正文。 */
    public static final String ERROR = "error";

    /** 消息角色:用户。 */
    public static final String ROLE_USER = "user";

    /** 消息角色:助手。 */
    public static final String ROLE_ASSISTANT = "assistant";

    private TurnStatus() {
    }
}

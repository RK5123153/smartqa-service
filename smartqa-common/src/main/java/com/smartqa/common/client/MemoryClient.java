package com.smartqa.common.client;

import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.api.MemoryTurnRequest;
import java.util.List;

/**
 * 记忆能力 —— <b>跨服务契约</b>。
 *
 * <p>上下文窗口(Cassandra)和完整归档(PostgreSQL)都在 memory 服务里。
 * chat 服务要「读历史」和「记一轮」,只通过这个接口。
 */
public interface MemoryClient {

    /**
     * 记一轮对话(写上下文窗口 + 写归档)—— <b>带身份</b>(T22 配套)。
     *
     * <p>⚠️ <b>失败不该让对话失败</b>:记忆服务挂了,最多丢一轮上下文,
     * 不该让用户看到 500。所以实现方要么吞掉异常、要么把异常降级成
     * 「记不上,但这一轮照样答完了」。
     *
     * <p>🔴 <b>{@code authorization} 必须显式传</b>(team-lead 裁决:不加「不传」的重载):
     * 漏传会让 memory 拿不到身份、归档行继续<b>静默</b>记成无主 —— 正是要修的那个问题。
     * 调用方要在<b>请求线程</b>上把用户的原始 {@code Authorization} 头读成字符串再传进来
     * (SSE 主链路跑在 Reactor 回调线程上,那里 {@code RequestContextHolder} 是空的、
     * {@code AuthContext.runWith} 也传不了原始 token);后台线程 / 无身份就<b>显式传 {@code null}</b>
     * → memory 按「无主」处理({@code AuthContext.currentUserId()} 是可空读法,不会抛 401)。
     *
     * @param request       这一轮的事实(里的 {@code authorization} 字段是同值的镜像,便于序列化与日志脱敏)
     * @param authorization 用户的原始 {@code Authorization} 头;无身份传 {@code null}
     */
    void record(MemoryTurnRequest request, String authorization);

    /**
     * 记一轮对话 —— <b>不带身份</b>(等价于 {@code record(request, null)})。
     *
     * @deprecated <b>新调用点一律用 {@link #record(MemoryTurnRequest, String)}</b>。
     *     不传 {@code authorization} = memory 拿不到身份、<b>归档行会被记成「无主」</b>。
     *     留着它只是为了不让 HEAD 在迁移期编译不过;标 deprecated 让漏传在 IDE 里报警。
     */
    @Deprecated
    default void record(MemoryTurnRequest request) {
        record(request, null);
    }

    /**
     * 读某个会话的上下文窗口。
     *
     * @param chatId 会话 ID
     * @return 历史消息(按时间正序);没有就是空列表
     */
    List<MemoryMessageDTO> history(String chatId);

    /**
     * 读某个会话的上下文窗口 —— <b>带身份</b>(T22 配套)。
     *
     * <p>与 {@link #history(String)} 的区别只有一个:多传一个用户的原始 {@code Authorization} 头,
     * memory 侧据此自己验签、给「读历史」这件事记上是谁(read 侧要不要按人过滤由 memory 决定)。
     *
     * <p>⚠️ <b>默认实现直接退回不带身份那条</b>,所以:
     * <ul>
     *   <li>现有实现方(只有 {@code HttpMemoryClient})不实现这个方法也不会编译不过;</li>
     *   <li>老调用方不传就是「无身份」,行为与现在完全一致(向后兼容)。</li>
     * </ul>
     *
     * @param chatId        会话 ID
     * @param authorization 用户的原始 {@code Authorization} 头(可空;请求线程上抓,别在 Reactor 线程里取)
     * @return 历史消息(按时间正序);没有就是空列表
     */
    default List<MemoryMessageDTO> history(String chatId, String authorization) {
        return history(chatId);
    }
}

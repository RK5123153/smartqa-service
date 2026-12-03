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
     * 记一轮对话(写上下文窗口 + 写归档)。
     *
     * <p>⚠️ <b>失败不该让对话失败</b>:记忆服务挂了,最多丢一轮上下文,
     * 不该让用户看到 500。所以实现方要么吞掉异常、要么把异常降级成
     * 「记不上,但这一轮照样答完了」。
     *
     * @param request 这一轮的事实
     */
    void record(MemoryTurnRequest request);

    /**
     * 读某个会话的上下文窗口。
     *
     * @param chatId 会话 ID
     * @return 历史消息(按时间正序);没有就是空列表
     */
    List<MemoryMessageDTO> history(String chatId);
}

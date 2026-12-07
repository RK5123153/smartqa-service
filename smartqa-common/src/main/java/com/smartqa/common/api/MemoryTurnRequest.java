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
 * <h3>身份转发({@code authorization} 字段,T22 配套)</h3>
 * <ul>
 *   <li><b>为什么需要它</b>:memory 要给归档新建的行写归属,就得知道「这一轮是谁说的」。
 *       而 {@code AuthPrincipal} 只带解析后的身份、<b>不带原始 token</b>,memory 没法自己验签 ——
 *       所以由 chat 把用户的原始 {@code Authorization} 头原样转发过来,memory 侧的
 *       {@code JwtAuthFilter} 自己解析(它对任何路径都解析,{@code /internal/**} 又在免登录名单里:
 *       <b>有 token 就填 AuthContext,没 token 不拦</b>)。</li>
 *   <li><b>必须在请求线程上抓</b>:SSE 主链路跑在 Reactor 回调线程上,那里 {@code RequestContextHolder}
 *       是空的、ThreadLocal 也不跟过去 → 调用方要在<b>请求线程</b>(Controller / 拦截器)把头读成字符串,
 *       再显式往下传;{@code AuthContext.runWith(...)} 传不了原始 token,不够用。</li>
 *   <li><b>可空、向后兼容</b>:不传就是 {@code null} → memory 按「无身份 → 记无主」处理
 *       ({@code AuthContext.currentUserId()} 是可空读法,不会抛 401)。</li>
 *   <li>⚠️ <b>别把它打进日志</b>:这是 bearer token。日志脱敏已经覆盖(键名 {@code authorization} 命中 +
 *       JWT 值兜底,见 {@code LogRedactor}),但别自己再往别处塞。</li>
 *   <li>⚠️ <b>别和 {@code X-User-Id} 之类自报身份头混用</b>:那些头网关会剥掉,而且谁都能填。</li>
 * </ul>
 *
 * @param chatId          会话 ID
 * @param userMessage     用户这一轮说了什么
 * @param assistantAnswer 模型这一轮答了什么(失败轮次可以为空)
 * @param meta            模型名 / token 用量 / 是否联网搜索
 * @param status          这一轮的状态(见 {@code TurnStatus})
 * @param reasoning       思考链;只进归档,不进上下文窗口
 * @param authorization   用户的原始 {@code Authorization} 头(可空;见上面「身份转发」)
 */
public record MemoryTurnRequest(String chatId, String userMessage, String assistantAnswer,
                                 TurnMeta meta, String status, String reasoning,
                                 String authorization) {

    /**
     * 兼容老调用方的 6 参构造器 —— {@code authorization} 传 null(等价于「不转发身份」)。
     *
     * @deprecated <b>新调用点一律用 7 参构造器 / {@link #withAuthorization(String)}</b>。
     *     不传 {@code authorization} = memory 拿不到身份、<b>归档行会被记成「无主」</b>,
     *     等于放弃归属。留着它只是为了不让 HEAD 在迁移期编译不过(team-lead 裁决:不许提交编译不过的 commit);
     *     标 deprecated 是为了让漏传在 IDE 里报警,而不是静默通过。
     */
    @Deprecated
    public MemoryTurnRequest(String chatId, String userMessage, String assistantAnswer,
                             TurnMeta meta, String status, String reasoning) {
        this(chatId, userMessage, assistantAnswer, meta, status, reasoning, null);
    }

    /**
     * 带身份地新建一个请求 —— 等价于 {@code new MemoryTurnRequest(..., authorization)},
     * 只是把「哪几个字段是身份」写得显眼一点,免得调用方把第 7 个参数填错。
     */
    public MemoryTurnRequest withAuthorization(String authorization) {
        return new MemoryTurnRequest(chatId, userMessage, assistantAnswer, meta, status, reasoning, authorization);
    }
}

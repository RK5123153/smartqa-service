package com.smartqa.chat.support;

/**
 * 会话 ID 的<b>身份作用域</b> —— 决定「这次请求的 chatId 到底落成什么」。
 *
 * <p>⚠️ <b>为什么需要它</b>:历史上「不传 chatId 就落 {@code default}」,
 * 于是<b>所有不传 chatId 的用户共用同一个会话</b> —— memory 那边 chatId 直接当
 * Cassandra 的 conversationId,不同用户的上下文会串到同一个记忆窗口里。
 * 这是现存的跨用户数据串味,而且<b>早于身份接线就存在</b>。
 *
 * <p><b>规则只有两条</b>:
 * <ol>
 *   <li><b>没传 chatId</b> → 按用户派生一个<b>稳定</b>的 id(同一用户仍然共享上下文,
 *       不同用户不再串味;不是每次随机,否则每问一句就多一个会话行);</li>
 *   <li><b>传了 chatId</b> → <b>原样透传,一个字符都不加</b>。</li>
 * </ol>
 *
 * <p>⚠️ <b>第 2 条为什么不能加用户前缀</b>:前端传的 chatId 是
 * {@code POST /v1/chats/new} 返回的<b>服务端 UUID</b>,而 memory 的
 * {@code GET|DELETE /v1/chats/{uuid}} 是按这个 uuid 找会话的 ——
 * 一旦这里加上前缀,前端拿到的 uuid 就再也查不到会话了。
 * 「传了别人的 chatId 怎么办」由 memory 侧的归属校验负责(它的
 * {@code currentOwnerId()} 已经是「有身份就写、没有就记无主」的可空读法),
 * <b>不在这里靠改 key 解决</b>。
 */
public final class ChatScope {

    /** 没传 chatId 时派生出来的 id 的固定后缀 —— 同一用户的所有无状态问答共用一个会话。 */
    private static final String DEFAULT_SUFFIX = "default";

    private ChatScope() {
    }

    /**
     * 算出这次请求真正要用的 chatId。
     *
     * @param userId 当前用户 ID(必须非空 —— 入口已经 {@code AuthContext.requireUserId()})
     *               ⚠️ <b>是字符串,不是数字</b>:{@code t_user.id} 是 {@code varchar(64)},
     *               既有值含 {@code default-user} / {@code curl-user-b},新用户是 {@code u_}+十六进制 ——
     *               当数字解析会让这些用户直接 400。
     * @param rawChatId 前端传的 chatId(可为 null / 空串 / 空白)
     * @return 传了就原样返回(trim 后);没传就返回按用户派生的稳定 id
     */
    public static String resolve(String userId, String rawChatId) {
        if (rawChatId != null && !rawChatId.isBlank()) {
            return rawChatId.trim();
        }
        // 稳定派生:同一用户恒定,不同用户互不相同。
        // 用 userId 直接拼(不 hash)—— 出问题时从 chatId 就能看出是哪个用户的会话,便于排查。
        return "u-" + userId + "-" + DEFAULT_SUFFIX;
    }
}

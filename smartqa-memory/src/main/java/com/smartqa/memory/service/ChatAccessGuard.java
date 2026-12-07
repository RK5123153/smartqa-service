package com.smartqa.memory.service;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.memory.config.ChatAccessProperties;
import com.smartqa.memory.domain.dos.ChatDO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * 会话归属 —— 「只能看/改自己的会话」的唯一判定入口。
 *
 * <p>⚠️ <b>身份只从 {@link AuthContext} 取</b>:{@code t_chat.user_id} 是 bigint,
 * 所以用 {@code requireUserIdAsLong()} —— 拿字符串去比 bigint 列,PG 会报
 * 「operator does not exist: bigint = character varying」。
 *
 * <p>⚠️ <b>owner 比对走数值,不走字符串</b>:JWT 里的 sub 是字符串("1"),
 * 而库里的 owner 是 bigint —— 字符串相等当不了归属判定("01" 和 "1" 是同一个用户)。
 */
@Component
public class ChatAccessGuard {

    private final ChatAccessProperties properties;

    public ChatAccessGuard(ChatAccessProperties properties) {
        this.properties = properties;
    }

    /**
     * 当前调用者的可见范围。
     *
     * @param userId        当前登录用户(bigint)
     * @param includeLegacy 能不能看见「无主」的 legacy 会话({@code t_chat.user_id IS NULL})
     */
    public record Scope(long userId, boolean includeLegacy) {
    }

    /** 当前调用者的可见范围 —— 没登录抛 AUTH_REQUIRED(401) */
    public Scope currentScope() {
        long userId = AuthContext.requireUserIdAsLong();
        return new Scope(userId, properties.getLegacyAdminUserIds().contains(userId));
    }

    /**
     * 断言「这个会话归我」—— 会话不存在 → 404;不是本人的 → 403。
     *
     * <p>⚠️ <b>顺序:先查资源再比 owner</b>。反过来(先比再查)有 TOCTOU 窗口。
     *
     * @param chat 查出来的那一行(可以是软删的 —— 归属照样要判)
     * @param scope 当前调用者的可见范围
     * @return 同一个 chat,方便链式调用
     */
    public ChatDO requireOwned(ChatDO chat, Scope scope) {
        if (chat == null) {
            throw new BizException(ResponseCodeEnum.CHAT_NOT_FOUND, HttpStatus.NOT_FOUND);
        }
        Long owner = chat.getUserId();
        // ⚠️ 无主(user_id IS NULL)的 legacy 会话只有运维能看/动 —— 见 ChatAccessProperties
        if (owner == null && scope.includeLegacy()) {
            return chat;
        }
        // 归属判定统一走 common 的口径(数字比数字;"01" 和 "1" 是同一个人);
        // owner 为 null / 不是本人 → 20097 AUTH_PERMISSION_DENIED(403)
        AuthContext.requireOwnerAsLong(owner);
        return chat;
    }
}

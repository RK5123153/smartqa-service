package com.smartqa.catalog.agent.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import org.springframework.stereotype.Component;

/**
 * 「当前用户」的解析 —— <b>唯一入口是 {@link AuthContext}</b>。
 *
 * <p>智能体的「我创建的 / 我收藏的 / 对我停用的」都是<b>按人</b>分的
 * ({@code creator_user_id} / {@code t_user_favorite.user_id} / {@code disabled_by_me}),
 * 所以总得有个「我是谁」。
 *
 * <p>⚠️ <b>不再读 {@code X-User-Id} 请求头</b>:那个头是客户端自己声称的身份,网关已经剥掉;
 * 「取不到就当用户 0」更危险 —— {@code 0} 现在是一个真实存在的种子账号。
 * 没登录就是 {@code 401 / 20090 AUTH_REQUIRED}(见 {@link #id()}),
 * 接线配方见 {@code docs/api/AUTH-WIRING-GUIDE.md} §3.2。
 *
 * @see com.smartqa.catalog.agent.service.AgentService
 */
@Component
public class AgentCurrentUser {

    /**
     * 当前用户 ID —— 没登录抛 {@code 20090 AUTH_REQUIRED}(401)。
     *
     * <p>⚠️ 用字符串形态:本模块的 {@code creator_user_id} / {@code t_user_favorite.user_id}
     * 与 {@code t_user.id} 同型({@code varchar(64)},用户 ID 是不透明字符串),
     * 所以不能用 {@code requireUserIdAsLong()}。
     */
    public String id() {
        return AuthContext.requireUserId();
    }

    /**
     * 当前用户展示名 —— 没登录是 null;有展示名就用展示名,没有就退回登录名。
     *
     * <p>⚠️ 别返回空串:{@code creator_name} 落库后前端会显示「创建者:未记录」。
     */
    public String name() {
        AuthPrincipal principal = AuthContext.current();
        if (principal == null) {
            return null;
        }
        String displayName = principal.displayName();
        if (displayName != null && !displayName.isBlank()) {
            return displayName.trim();
        }
        String username = principal.username();
        return (username == null || username.isBlank()) ? null : username.trim();
    }

    /**
     * 要求已登录 —— 给「静态目录」这类不需要身份的端点用。
     *
     * <p>⚠️ 静态目录也要登录:{@code /internal/**} 之外的对外端点一律要身份
     * (见 {@code docs/api/AUTH-WIRING-GUIDE.md} §4)。
     */
    public void requireAuthenticated() {
        AuthContext.requireUserId();
    }
}

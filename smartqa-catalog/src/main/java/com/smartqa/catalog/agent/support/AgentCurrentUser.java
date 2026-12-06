package com.smartqa.catalog.agent.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 「当前用户」的解析 —— 本项目<b>还没接鉴权</b>,这里给一个能用的占位。
 *
 * <p>⚠️ <b>为什么要有这一层</b>:智能体的「我创建的 / 收藏的 / 对我停用的」都是<b>按人</b>分的
 * ({@code creator_user_id} / {@code t_user_favorite.user_id} / {@code disabled_by_me}),
 * 所以总得有个「我是谁」。
 *
 * <p>⚠️ <b>现在的口径</b>:从请求头 {@code X-User-Id} 取(取不到就用默认用户 {@code 0})。
 * 之所以留这个头,是为了接上鉴权时<b>不用改业务代码</b> ——
 * 以后网关把真实用户 ID 塞进这个头,「我的智能体」「我的收藏」就自动对了。
 *
 * <p>⚠️ <b>本项目尚未接鉴权</b>(全仓没有任何 {@code @RequestHeader} 用法、也没有登录态),
 * 所以所有请求都会落到默认用户 —— 也就是说「对本人停用」目前等价于「全局停用」。
 * 接上鉴权后这段不用动。
 *
 * @see com.smartqa.catalog.agent.service.AgentService
 */
@Component
public class AgentCurrentUser {

    /**
     * 用户 ID 请求头(接鉴权后由网关注入)
     */
    public static final String HEADER_USER_ID = "X-User-Id";

    /**
     * 用户展示名请求头
     */
    public static final String HEADER_USER_NAME = "X-User-Name";

    /**
     * 没有任何身份信息时的默认用户 ID
     */
    public static final long DEFAULT_USER_ID = 0L;

    /**
     * 当前用户 ID —— 取不到就是 {@link #DEFAULT_USER_ID}。
     */
    public long id() {
        String raw = header(HEADER_USER_ID);
        if (raw == null || raw.isBlank()) {
            return DEFAULT_USER_ID;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            // 头里有非数字:当匿名用户处理,别把整个请求打挂
            return DEFAULT_USER_ID;
        }
    }

    /**
     * 当前用户展示名 —— 取不到就是 null(前端显示成「系统」或空)。
     */
    public String name() {
        String raw = header(HEADER_USER_NAME);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > 60 ? trimmed.substring(0, 60) : trimmed;
    }

    private String header(String name) {
        Object attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return null;
        }
        HttpServletRequest request = servletAttributes.getRequest();
        return request == null ? null : request.getHeader(name);
    }
}

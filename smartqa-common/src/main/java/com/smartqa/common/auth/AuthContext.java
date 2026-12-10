package com.smartqa.common.auth;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;

/**
 * 请求域身份上下文 —— <b>「我是谁」的唯一可信来源</b>。
 *
 * <p>由 {@link JwtAuthFilter} 在每个请求进来时填好、请求结束时清掉。
 * 各模块把「从 {@code X-User-Id} 请求头 / body 里的 {@code operatorUserId} 取身份」
 * 全部换成这里的方法(接线配方见 {@code docs/api/AUTH-WIRING-GUIDE.md})。
 *
 * <p>⚠️ <b>为什么用 ThreadLocal 而不是 request attribute</b>:业务代码在 service / mapper 层
 * 也要能拿到身份,层层往下传参数太脏。代价是<b>跨线程拿不到</b> ——
 * SSE / {@code @Async} / RocketMQ 消费线程里 {@link #current()} 是空的,
 * 需要手动用 {@link #runWith(AuthPrincipal, Runnable)} 带过去。
 *
 * <p>⚠️ <b>必须用完就清</b>(过滤器 finally 里做了):Tomcat 工作线程是复用的,
 * 不清的话下一个请求会带着上一个请求的身份 —— 那就是最典型的越权。
 */
@Slf4j
public final class AuthContext {

    private static final ThreadLocal<AuthPrincipal> HOLDER = new ThreadLocal<>();

    /** 组织角色解析器 —— 由 {@link AuthContextInitializer} 在启动时注入;没有实现就是 null */
    private static volatile OrgRoleResolver roleResolver;

    private AuthContext() {
    }

    // ──────────── 写入 / 清理(过滤器用)────────────

    /** 填入当前请求的身份 */
    public static void set(AuthPrincipal principal) {
        if (principal == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(principal);
        }
    }

    /** 清掉当前线程的身份 —— <b>过滤器 finally 里必须调</b> */
    public static void clear() {
        HOLDER.remove();
    }

    /** 注入组织角色解析器(启动期,由 {@link AuthContextInitializer} 调) */
    static void setRoleResolver(OrgRoleResolver resolver) {
        roleResolver = resolver;
    }

    // ──────────── 读 ────────────

    /** 当前身份 —— 没登录就是 null(别直接用它做判断,用下面的 require* 系列) */
    public static AuthPrincipal current() {
        return HOLDER.get();
    }

    /** 当前身份(Optional 版) */
    public static Optional<AuthPrincipal> find() {
        return Optional.ofNullable(HOLDER.get());
    }

    /** 当前请求有没有通过校验的身份 */
    public static boolean isAuthenticated() {
        return HOLDER.get() != null;
    }

    /**
     * 当前用户 ID —— <b>给审计日志用</b>:没登录就是 {@code null}
     * ({@code t_audit_log.actor_user_id} 允许为空,别为了「不留空」编一个假 ID,
     * 那样审计就分不清「匿名」和「某个用户」了)。
     *
     * <p>⚠️ 业务代码<b>不要</b>用它做权限判断 —— 那是 {@link #requireUserId()} 的活。
     */
    public static String currentUserId() {
        AuthPrincipal principal = HOLDER.get();
        return principal == null ? null : principal.userId();
    }

    /**
     * 要求必须登录,拿当前用户 ID —— 没登录抛 {@code AUTH_REQUIRED}(401)。
     *
     * <p>这是各模块「身份接线」的标准入口:
     * 把 {@code req.getOperatorUserId()} / {@code request.getHeader("X-User-Id")}
     * 换成 {@code AuthContext.requireUserId()}。
     */
    public static String requireUserId() {
        AuthPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BizException(ResponseCodeEnum.AUTH_REQUIRED);
        }
        return principal.userId();
    }

    /**
     * 要求必须登录,拿当前用户 ID 的 <b>Long</b> 形态 —— 给 {@code user_id} 是 bigint 的表用
     * ({@code t_chat} / {@code t_ai_agent} / {@code t_ai_customer_service_file_storage} 等)。
     *
     * <p>⚠️ 既有数据里 user_id 有两种类型:varchar(64)(组织域)和 bigint(会话 / 智能体 / 知识库)。
     * {@link #requireUserId()} 给的是字符串,拿它去和 bigint 列比较,PG 会报
     * 「operator does not exist: bigint = character varying」—— 用这个方法拿 Long。
     *
     * @throws BizException 没登录 → AUTH_REQUIRED(401);ID 不是数字 → PARAM_NOT_VALID(400)
     */
    public static Long requireUserIdAsLong() {
        String userId = requireUserId();
        try {
            return Long.parseLong(userId.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    "当前用户 ID 不是数字,不能用于 bigint 列:" + userId);
        }
    }

    // ──────────── 校验工具 ────────────

    /**
     * 要求「资源属于我」—— 身份层越权(token 有效,但 userId 和资源 owner 对不上)。
     *
     * <p>用于「只能改/删自己的东西」:先按 id 查出资源,再拿它的 owner 和当前用户比。
     * ⚠️ 顺序别反:必须<b>先查资源再比 owner</b>,反过来(先比再查)会有 TOCTOU 窗口。
     *
     * @param ownerUserId 资源所属的用户 ID(查出来的那一行的 owner 列)
     * @return 当前用户 ID
     * @throws BizException 不是本人 → {@code AUTH_PERMISSION_DENIED}(20097 / 403)
     */
    public static String requireOwner(String ownerUserId) {
        String me = requireUserId();
        if (ownerUserId == null || !ownerUserId.trim().equals(me)) {
            throw new BizException(ResponseCodeEnum.AUTH_PERMISSION_DENIED);
        }
        return me;
    }

    /**
     * 要求「我在这个组织里的角色 ∈ 允许的角色」—— 组织域角色校验。
     *
     * <p>角色从 {@link OrgRoleResolver} 拿(实现方是 smartqa-memory:查 {@code t_organization_member})。
     * ⚠️ <b>没接解析器就一律拒绝</b>(fail-closed):宁可报「没权限」,也不能因为「忘了接线」就放行。
     *
     * <p>⚠️ 用码分工(arch-api 裁决):这里抛 {@code ORG_PERMISSION_DENIED}(20069),
     * 不用 {@code AUTH_PERMISSION_DENIED}(20097)—— 后者留给「身份层跨用户越权」。
     *
     * @param organizationId 组织 ID
     * @param allowedRoles   允许的角色(admin / editor / viewer);给空 = 只要是成员就行
     * @return 当前用户在该组织里的角色
     * @throws BizException 不是成员 / 角色不够 / 解析器没接线 → {@code ORG_PERMISSION_DENIED}
     */
    public static String requireOrgRole(String organizationId, String... allowedRoles) {
        String me = requireUserId();
        OrgRoleResolver resolver = roleResolver;
        if (resolver == null) {
            log.warn("[auth] requireOrgRole 被调用,但没有 OrgRoleResolver 实现(该模块还没接线)—— 拒绝");
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }
        Optional<String> role = resolver.resolveRole(me, organizationId);
        if (role.isEmpty() || role.get() == null || role.get().isBlank()) {
            // 不是该组织成员
            throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
        }
        if (allowedRoles == null || allowedRoles.length == 0) {
            return role.get();
        }
        for (String allowed : allowedRoles) {
            if (allowed != null && allowed.equalsIgnoreCase(role.get().trim())) {
                return role.get();
            }
        }
        throw new BizException(ResponseCodeEnum.ORG_PERMISSION_DENIED);
    }

    /**
     * 要求「资源属于我」—— <b>owner 是 bigint 的表用这个</b>({@code t_chat.user_id} /
     * {@code t_ai_agent.creator_user_id} / {@code t_ai_artifact.owner_user_id} 等)。
     *
     * <p>⚠️ 为什么单独给一个:那些表的 owner 列查出来是 {@code Long},拿它去和
     * {@link #requireOwner(String)} 比会类型对不上;而 {@link #requireUserIdAsLong()} 又可能因为
     * 当前用户 id 不是数字而抛 10001(历史遗留的非数字账号)—— 这个方法把「取 Long 身份」和
     * 「比 owner」合成一步,失败语义统一成权限错误。
     *
     * @param ownerUserId 资源所属用户 ID(查出来的那一行的 bigint owner 列)
     * @return 当前用户 ID(Long 形态)
     * @throws BizException 不是本人 → {@code AUTH_PERMISSION_DENIED}(20097 / 403);
     *                      当前用户 id 不是数字 → {@code PARAM_NOT_VALID}(10001 / 400)
     */
    public static Long requireOwnerAsLong(Long ownerUserId) {
        Long me = requireUserIdAsLong();
        if (ownerUserId == null || !ownerUserId.equals(me)) {
            throw new BizException(ResponseCodeEnum.AUTH_PERMISSION_DENIED);
        }
        return me;
    }

    // ──────────── 跨线程传递 ────────────

    /**
     * 在另一个线程里「带着某个身份」跑一段逻辑 —— SSE / {@code @Async} / MQ 消费线程里用。
     *
     * <p>例:{@code AuthContext.runWith(principal, () -> chatService.reply(...));}
     */
    public static void runWith(AuthPrincipal principal, Runnable action) {
        AuthPrincipal previous = HOLDER.get();
        set(principal);
        try {
            action.run();
        } finally {
            set(previous);
        }
    }
}

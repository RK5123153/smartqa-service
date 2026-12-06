package com.smartqa.memory.org.service;

import java.util.Set;

/**
 * 组织 / 成员 / 空间 / 审计 / 密钥 这块的常量。
 *
 * <p>角色只有三档({@code admin} / {@code editor} / {@code viewer})—— 照搬 WeKnora
 * ({@code internal/types/organization.go:13-18}),<b>不引入第四档</b>。
 *
 * <p>⚠️ 本项目<b>还没接鉴权</b>(没有 Spring Security、没有全局拦截器),
 * 所以「当前操作者是谁」只能由调用方通过 {@code operatorUserId} 显式传进来。
 * {@link #DEFAULT_OPERATOR} 是兜底值(方便本地联调),接上鉴权后这个字段应该由服务端从会话取。
 */
public final class OrgConstants {

    /**
     * 管理员:完全控制组织
     */
    public static final String ROLE_ADMIN = "admin";

    // ── 角色 ────────────────────────────────────────────────
    /**
     * 编辑者:可编辑内容,不能管理设置
     */
    public static final String ROLE_EDITOR = "editor";
    /**
     * 查看者:只能查看 / 搜索
     */
    public static final String ROLE_VIEWER = "viewer";
    /**
     * 合法角色集合
     */
    public static final Set<String> VALID_ROLES = Set.of(ROLE_ADMIN, ROLE_EDITOR, ROLE_VIEWER);
    /**
     * 已生效
     */
    public static final String MEMBER_STATUS_ACTIVE = "active";

    // ── 成员状态 ────────────────────────────────────────────
    /**
     * 已邀请待接受
     */
    public static final String MEMBER_STATUS_INVITED = "invited";
    /**
     * 已停用
     */
    public static final String MEMBER_STATUS_SUSPENDED = "suspended";
    /**
     * 待审
     */
    public static final String REQUEST_STATUS_PENDING = "pending";

    // ── 申请状态 ────────────────────────────────────────────
    /**
     * 已通过
     */
    public static final String REQUEST_STATUS_APPROVED = "approved";
    /**
     * 已驳回
     */
    public static final String REQUEST_STATUS_REJECTED = "rejected";
    /**
     * 已撤销
     */
    public static final String REQUEST_STATUS_CANCELED = "canceled";
    /**
     * 加入组织
     */
    public static final String REQUEST_TYPE_JOIN = "join";

    // ── 申请类型 ────────────────────────────────────────────
    /**
     * 申请升级角色
     */
    public static final String REQUEST_TYPE_UPGRADE = "upgrade";
    /**
     * 空间级密钥
     */
    public static final String KEY_SCOPE_TENANT = "tenant";

    // ── API 密钥作用域 ──────────────────────────────────────
    /**
     * 平台级密钥
     */
    public static final String KEY_SCOPE_PLATFORM = "platform";
    public static final String ACTION_ORG_CREATE = "org.create";

    // ── 审计:动作(action)规范 {@code <域>.<动作>} ────────────
    public static final String ACTION_ORG_UPDATE = "org.update";
    public static final String ACTION_ORG_DELETE = "org.delete";
    public static final String ACTION_ORG_INVITE_CODE = "org.invite_code";
    public static final String ACTION_ORG_MEMBER_INVITE = "org.member_invite";
    public static final String ACTION_ORG_MEMBER_UPDATE_ROLE = "org.member_update_role";
    public static final String ACTION_ORG_MEMBER_DELETE = "org.member_delete";
    public static final String ACTION_ORG_JOIN = "org.join";
    public static final String ACTION_ORG_JOIN_REQUEST = "org.join_request";
    public static final String ACTION_ORG_JOIN_REQUEST_REVIEW = "org.join_request_review";
    public static final String ACTION_ORG_REQUEST_UPGRADE = "org.request_upgrade";
    public static final String ACTION_ORG_LEAVE = "org.leave";
    public static final String ACTION_ORG_SEARCH = "org.search";
    public static final String ACTION_MEMBER_INVITE = "member.invite";
    public static final String ACTION_MEMBER_UPDATE_ROLE = "member.update_role";
    public static final String ACTION_MEMBER_DELETE = "member.delete";
    public static final String ACTION_MEMBER_LEAVE = "member.leave";
    public static final String ACTION_TENANT_UPDATE = "tenant.update";
    public static final String ACTION_AGENT_SHARE_CREATE = "agent.share_create";
    public static final String ACTION_AGENT_SHARE_DELETE = "agent.share_delete";
    public static final String ACTION_APIKEY_CREATE = "apikey.create";
    public static final String ACTION_APIKEY_UPDATE = "apikey.update";
    public static final String ACTION_APIKEY_REVOKE = "apikey.revoke";
    public static final String ACTION_SYSTEM_SETTING_UPDATE = "system.setting_update";
    public static final String ACTION_SYSTEM_ASSISTANT_UPDATE = "system.assistant_update";
    public static final String ACTION_SYSTEM_MEMORY_UPDATE = "system.memory_update";
    public static final String OUTCOME_ACCEPTED = "accepted";

    // ── 审计:结果(outcome)六档 ──────────────────────────────
    public static final String OUTCOME_SUCCESS = "success";
    public static final String OUTCOME_FAILED = "failed";
    public static final String OUTCOME_PARTIAL = "partial";
    public static final String OUTCOME_CANCELED = "canceled";
    public static final String OUTCOME_DENIED = "denied";
    /**
     * 合法 outcome 集合
     */
    public static final Set<String> VALID_OUTCOMES = Set.of(
            OUTCOME_ACCEPTED, OUTCOME_SUCCESS, OUTCOME_FAILED,
            OUTCOME_PARTIAL, OUTCOME_CANCELED, OUTCOME_DENIED);
    /**
     * 没传操作者时的兜底用户 ID
     */
    public static final String DEFAULT_OPERATOR = "default-user";

    // ── 其它 ────────────────────────────────────────────────
    /**
     * 组织默认成员上限
     */
    public static final int DEFAULT_MEMBER_LIMIT = 50;
    /**
     * 邀请码默认有效天数
     */
    public static final int DEFAULT_INVITE_CODE_VALIDITY_DAYS = 7;

    private OrgConstants() {
    }

    /**
     * 归一化操作者 ID —— 传了就用,没传(空白)用兜底值。
     */
    public static String resolveOperator(String operatorUserId) {
        return (operatorUserId == null || operatorUserId.isBlank())
                ? DEFAULT_OPERATOR
                : operatorUserId.trim();
    }

    /**
     * 角色是否合法。
     */
    public static boolean isValidRole(String role) {
        return role != null && VALID_ROLES.contains(role.trim().toLowerCase());
    }
}

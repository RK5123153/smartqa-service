package com.smartqa.common.auth;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AuthContext} 的单元测试 —— 钉死各模块接线时会用到的校验工具的行为。
 *
 * <p>重点是<b>默认拒绝</b>:没登录 → 401;不是资源 owner → 403;
 * 没接 OrgRoleResolver → 403(忘了接线绝不能等于放行)。
 */
class AuthContextTests {

    private static AuthPrincipal principal(String userId) {
        return new AuthPrincipal(userId, "user-" + userId, "用户", "jti-" + userId,
                Instant.now(), Instant.now().plusSeconds(3600), false);
    }

    @AfterEach
    void clear() {
        AuthContext.clear();
        AuthContext.setRoleResolver(null);
    }

    @Test
    @DisplayName("没登录:currentUserId 是 null(审计留空),requireUserId 抛 401")
    void anonymous() {
        assertFalse(AuthContext.isAuthenticated());
        assertNull(AuthContext.currentUserId());

        BizException ex = assertThrows(BizException.class, AuthContext::requireUserId);
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), ex.getErrorCode());
        assertEquals(401, ex.getHttpStatus().value());
    }

    @Test
    @DisplayName("登录了:requireUserId / requireUserIdAsLong 给当前用户")
    void authenticated() {
        AuthContext.set(principal("12345"));

        assertTrue(AuthContext.isAuthenticated());
        assertEquals("12345", AuthContext.requireUserId());
        assertEquals(12345L, AuthContext.requireUserIdAsLong());
    }

    @Test
    @DisplayName("user_id 是字符串的组织域用户:requireUserIdAsLong 抛参数错(而不是悄悄给 0)")
    void nonNumericUserId() {
        AuthContext.set(principal("default-user"));

        BizException ex = assertThrows(BizException.class, AuthContext::requireUserIdAsLong);
        assertEquals(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("requireOwner:是自己的资源 → 通过;别人的 → 403 + 20097")
    void requireOwner() {
        AuthContext.set(principal("u_1"));

        assertEquals("u_1", AuthContext.requireOwner("u_1"));
        assertEquals("u_1", AuthContext.requireOwner(" u_1 "));

        BizException ex = assertThrows(BizException.class, () -> AuthContext.requireOwner("u_2"));
        assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
        assertEquals(403, ex.getHttpStatus().value());

        // owner 为 null(资源没有 owner 列 / 查不到)也必须拒
        assertThrows(BizException.class, () -> AuthContext.requireOwner(null));
    }

    @Test
    @DisplayName("requireOwnerAsLong:bigint owner 列用它 —— 数字比数字,不绕字符串")
    void requireOwnerAsLong() {
        AuthContext.set(principal("100002"));

        assertEquals(100002L, AuthContext.requireOwnerAsLong(100002L));

        BizException ex = assertThrows(BizException.class, () -> AuthContext.requireOwnerAsLong(100003L));
        assertEquals(ResponseCodeEnum.AUTH_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
        assertEquals(403, ex.getHttpStatus().value());

        // owner 为 null 也必须拒
        assertThrows(BizException.class, () -> AuthContext.requireOwnerAsLong(null));
    }

    @Test
    @DisplayName("requireOwnerAsLong:当前用户 id 不是数字 → 10001(不是 403,免得把「账号形状问题」误报成越权)")
    void requireOwnerAsLongNonNumericUser() {
        AuthContext.set(principal("default-user"));

        BizException ex = assertThrows(BizException.class, () -> AuthContext.requireOwnerAsLong(1L));
        assertEquals(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("requireOrgRole:没接 OrgRoleResolver → 拒绝(20069),不是放行")
    void requireOrgRoleWithoutResolver() {
        AuthContext.set(principal("u_1"));
        AuthContext.setRoleResolver(null);

        BizException ex = assertThrows(BizException.class,
                () -> AuthContext.requireOrgRole("org-1", "admin"));
        assertEquals(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("requireOrgRole:不是成员 / 角色不够 → 20069;角色匹配 → 通过")
    void requireOrgRoleWithResolver() {
        AuthContext.set(principal("u_1"));
        AuthContext.setRoleResolver((userId, orgId) ->
                "org-1".equals(orgId) && "u_1".equals(userId) ? Optional.of("editor") : Optional.empty());

        // 角色在允许列表里
        assertEquals("editor", AuthContext.requireOrgRole("org-1", "admin", "editor"));
        // 不给允许角色 = 只要是成员
        assertEquals("editor", AuthContext.requireOrgRole("org-1"));
        // 角色不够
        BizException denied = assertThrows(BizException.class,
                () -> AuthContext.requireOrgRole("org-1", "admin"));
        assertEquals(ResponseCodeEnum.ORG_PERMISSION_DENIED.getErrorCode(), denied.getErrorCode());
        // 不是这个组织的成员
        assertThrows(BizException.class, () -> AuthContext.requireOrgRole("org-2", "admin"));
    }

    @Test
    @DisplayName("requireOrgRole:没登录先抛 401(不是 403)")
    void requireOrgRoleAnonymous() {
        AuthContext.setRoleResolver((userId, orgId) -> Optional.of("admin"));

        BizException ex = assertThrows(BizException.class,
                () -> AuthContext.requireOrgRole("org-1", "admin"));
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("runWith:在别的线程里带身份,跑完恢复原身份")
    void runWith() {
        AuthContext.set(principal("u_outer"));

        AuthContext.runWith(principal("u_inner"), () -> assertEquals("u_inner", AuthContext.requireUserId()));

        assertEquals("u_outer", AuthContext.requireUserId());
    }

    @Test
    @DisplayName("clear 之后身份必须没了(线程复用不串味)")
    void clearRemovesIdentity() {
        AuthContext.set(principal("u_1"));
        AuthContext.clear();

        assertNull(AuthContext.current());
        assertFalse(AuthContext.isAuthenticated());
    }
}

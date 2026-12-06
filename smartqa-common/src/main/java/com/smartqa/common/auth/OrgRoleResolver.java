package com.smartqa.common.auth;

import java.util.Optional;

/**
 * 组织角色解析器 —— common 只定契约,<b>实现方是 smartqa-memory</b>
 * (它才有 {@code t_organization_member} 的访问权;common 不依赖任何业务模块)。
 *
 * <p>各模块怎么接:在自己的 {@code @Configuration} 里提供一个 {@code @Bean OrgRoleResolver},
 * 查 {@code t_organization_member} 拿 {@code role}({@code deleted = false} 且 {@code status = 'active'})。
 * 没提供实现时 {@link AuthContext#requireOrgRole(String, String...)} 一律拒绝(fail-closed)。
 *
 * <p>⚠️ <b>别把角色写进 JWT</b>:角色会变(升/降级、被移出组织),写进 token 就得等 token 过期才生效 ——
 * 那是「已经被降级的人还能继续用管理员权限」的经典漏洞。每次请求现查才对。
 */
public interface OrgRoleResolver {

    /**
     * 某用户在某组织里的角色。
     *
     * @param userId         用户 ID(来自 {@link AuthContext})
     * @param organizationId 组织 ID
     * @return 角色(admin / editor / viewer);不是成员就返回 {@link Optional#empty()}
     */
    Optional<String> resolveRole(String userId, String organizationId);
}

package com.smartqa.common.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 启动期把「组织角色解析器」注入 {@link AuthContext}(它是静态门面,拿不到 Spring 容器里的 bean)。
 *
 * <p>⚠️ <b>没有实现就不注入</b>:此时 {@code AuthContext.requireOrgRole(...)} 一律拒绝(fail-closed),
 * 并打一条 WARN 提醒「这个模块还没接线」—— 忘了接线绝不能等于放行。
 */
@Slf4j
@Component
public class AuthContextInitializer {

    public AuthContextInitializer(ObjectProvider<OrgRoleResolver> resolverProvider) {
        OrgRoleResolver resolver = resolverProvider.getIfAvailable();
        AuthContext.setRoleResolver(resolver);
        if (resolver == null) {
            log.info("[auth] 没有 OrgRoleResolver 实现:requireOrgRole(...) 一律拒绝(接线配方见 docs/api/AUTH-WIRING-GUIDE.md)");
        } else {
            log.info("[auth] OrgRoleResolver 已接线:{}", resolver.getClass().getName());
        }
    }
}

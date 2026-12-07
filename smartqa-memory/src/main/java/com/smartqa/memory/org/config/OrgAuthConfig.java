package com.smartqa.memory.org.config;

import com.smartqa.common.auth.OrgRoleResolver;
import com.smartqa.memory.domain.dos.OrganizationMemberDO;
import com.smartqa.memory.domain.mapper.OrganizationMemberMapper;
import com.smartqa.memory.org.service.OrgConstants;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 组织域的鉴权接线 —— 提供 {@link OrgRoleResolver}(common 只定契约,实现方是本模块,
 * 因为只有本模块能查 {@code t_organization_member})。
 *
 * <p>⚠️ <b>不提供这个 bean 的话 {@code AuthContext.requireOrgRole(...)} 一律拒绝</b>
 * (common 是故意 fail-closed 的:忘了接线不等于放行)。
 */
@Configuration
public class OrgAuthConfig {

    /**
     * 现查成员表拿角色 —— <b>不把角色写进 JWT</b>:角色会变(升/降级、被移出组织),
     * 写进 token 要等过期才生效,等于「已被降级的人还能继续用管理员权限」。
     */
    @Bean
    public OrgRoleResolver orgRoleResolver(OrganizationMemberMapper orgMemberMapper) {
        return (userId, organizationId) -> {
            if (userId == null || organizationId == null) {
                return Optional.empty();
            }
            OrganizationMemberDO member = orgMemberMapper.selectByOrgAndUser(organizationId, userId);
            // selectByOrgAndUser 已经带了 deleted = false;这里再卡 status:被邀请未接受 /
            // 已停用的成员不算「这个组织的人」。
            if (member == null || !OrgConstants.MEMBER_STATUS_ACTIVE.equals(member.getStatus())) {
                return Optional.empty();
            }
            return Optional.ofNullable(member.getRole());
        };
    }
}

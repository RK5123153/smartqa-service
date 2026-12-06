package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.OrganizationMemberDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 组织成员 —— 出参。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrganizationMemberVO {

    /**
     * 成员记录 ID
     */
    private Long id;

    /**
     * 用户 ID(兼容别名)
     */
    private String userId;

    /**
     * 代表用户 ID
     */
    private String representativeUserId;

    /**
     * 用户名
     */
    private String username;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 头像
     */
    private String avatar;

    /**
     * 角色:admin / editor / viewer
     */
    private String role;

    /**
     * 成员所属空间 ID
     */
    private Long tenantId;

    /**
     * 成员所属空间名
     */
    private String tenantName;

    /**
     * 加入时间
     */
    private LocalDateTime joinedAt;

    /**
     * 从 DO 拼出 VO。
     */
    public static OrganizationMemberVO of(OrganizationMemberDO member) {
        return OrganizationMemberVO.builder()
                .id(member.getId())
                .userId(member.getUserId())
                .representativeUserId(member.getRepresentativeUserId())
                .username(member.getUsername())
                .email(member.getEmail())
                .avatar(member.getAvatar())
                .role(member.getRole())
                .tenantId(member.getTenantId())
                .tenantName(member.getTenantName())
                .joinedAt(DateTimeUtil.toLocalDateTime(member.getJoinedAt()))
                .build();
    }
}

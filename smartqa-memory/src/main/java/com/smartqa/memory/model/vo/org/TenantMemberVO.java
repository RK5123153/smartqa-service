package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.MemberDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 空间成员 —— 出参(E-3 / E-4)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantMemberVO {

    /**
     * 用户 ID
     */
    private String userId;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 用户名
     */
    private String username;

    /**
     * 头像
     */
    private String avatar;

    /**
     * 角色:admin / editor / viewer
     */
    private String role;

    /**
     * 状态:active / invited / suspended
     */
    private String status;

    /**
     * 邀请人
     */
    private String invitedBy;

    /**
     * 加入时间
     */
    private LocalDateTime joinedAt;

    /**
     * 从 DO 拼出 VO。
     */
    public static TenantMemberVO of(MemberDO member) {
        return TenantMemberVO.builder()
                .userId(member.getUserId())
                .email(member.getEmail())
                .username(member.getUsername())
                .avatar(member.getAvatar())
                .role(member.getRole())
                .status(member.getStatus())
                .invitedBy(member.getInvitedBy())
                .joinedAt(DateTimeUtil.toLocalDateTime(member.getJoinedAt()))
                .build();
    }
}

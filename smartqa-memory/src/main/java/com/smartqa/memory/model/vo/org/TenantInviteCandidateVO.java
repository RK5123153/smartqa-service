package com.smartqa.memory.model.vo.org;

import com.smartqa.memory.domain.dos.TenantDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 可邀请的空间候选人 —— 出参(D-21)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantInviteCandidateVO {

    /**
     * 空间 ID
     */
    private Long tenantId;

    /**
     * 空间名
     */
    private String tenantName;

    /**
     * 代表人用户 ID
     */
    private String representativeUserId;

    /**
     * 代表人用户名
     */
    private String representativeUsername;

    /**
     * 代表人邮箱
     */
    private String representativeEmail;

    /**
     * 代表人头像
     */
    private String representativeAvatar;

    /**
     * 从 DO 拼出 VO。
     */
    public static TenantInviteCandidateVO of(TenantDO tenant) {
        return TenantInviteCandidateVO.builder()
                .tenantId(tenant.getId())
                .tenantName(tenant.getName())
                .representativeUserId(tenant.getOwnerUserId())
                .representativeUsername(tenant.getRepresentativeUsername())
                .representativeEmail(tenant.getRepresentativeEmail())
                .representativeAvatar(tenant.getRepresentativeAvatar())
                .build();
    }
}

package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.DateTimeUtil;
import com.smartqa.memory.domain.dos.OrgJoinRequestDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 加入组织 / 角色升级申请 —— 出参。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JoinRequestVO {

    /**
     * 申请 ID(UUID)
     */
    private String id;

    /**
     * 申请人用户 ID
     */
    private String userId;

    /**
     * 申请人用户名
     */
    private String username;

    /**
     * 申请人邮箱
     */
    private String email;

    /**
     * 申请附言
     */
    private String message;

    /**
     * 申请类型:join / upgrade
     */
    private String requestType;

    /**
     * 升级前的角色
     */
    private String prevRole;

    /**
     * 申请的角色
     */
    private String requestedRole;

    /**
     * 状态:pending / approved / rejected / canceled
     */
    private String status;

    /**
     * 申请时间
     */
    private LocalDateTime createTime;

    /**
     * 审批时间
     */
    private LocalDateTime reviewedAt;

    /**
     * 从 DO 拼出 VO。
     */
    public static JoinRequestVO of(OrgJoinRequestDO request) {
        return JoinRequestVO.builder()
                .id(request.getId())
                .userId(request.getUserId())
                .username(request.getUsername())
                .email(request.getEmail())
                .message(request.getMessage())
                .requestType(request.getRequestType())
                .prevRole(request.getPrevRole())
                .requestedRole(request.getRequestedRole())
                .status(request.getStatus())
                .createTime(DateTimeUtil.toLocalDateTime(request.getCreateTime()))
                .reviewedAt(DateTimeUtil.toLocalDateTime(request.getReviewedAt()))
                .build();
    }
}

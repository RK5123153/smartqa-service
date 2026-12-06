package com.smartqa.memory.model.vo.org;

import lombok.Data;

/**
 * 邀请码预览 —— 入参(D-14,走 query 参数)。
 */
@Data
public class OrgPreviewReqVO {

    /**
     * 邀请码
     */
    private String inviteCode;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}

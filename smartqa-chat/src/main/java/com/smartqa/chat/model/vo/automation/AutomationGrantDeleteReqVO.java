package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 撤销授权入参 —— C-14。
 *
 * <p>⚠️ 这里收的是<b>授权 ID</b>,不是自动化 ID。
 */
@Data
public class AutomationGrantDeleteReqVO {

    /**
     * 要撤销的授权 ID(UUID 字符串)
     */
    private String grantId;
}

package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 取消一次运行 —— C-11。
 *
 * <p>⚠️ 这里收的是<b>运行记录 ID</b>,不是自动化 ID。
 */
@Data
public class AutomationRunCancelReqVO {

    /**
     * 要取消的运行记录 ID(UUID 字符串)
     */
    private String runId;
}

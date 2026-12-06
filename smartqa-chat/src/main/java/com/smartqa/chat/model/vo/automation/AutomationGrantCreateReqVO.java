package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 新建授权入参 —— C-13。
 *
 * <p>⚠️ {@link #promptId} 必填:授权就是「批准这条自动化去做某个 prompt 描述的事」,
 * 没有 prompt 就没法在运行记录上标出「这次是凭什么放行的」。
 */
@Data
public class AutomationGrantCreateReqVO {

    /**
     * 属于哪个自动化
     */
    private String id;

    /**
     * 放行的 prompt ID
     */
    private String promptId;
}

package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 只带一个自动化 ID 的入参 —— C-2 详情 / C-5 删除 / C-6 暂停 / C-7 恢复 / C-8 立即运行。
 *
 * <p>⚠️ 路径里带 ID 不好用(前端那边统一是 POST + body),所以这几个接口都收 body。
 */
@Data
public class AutomationIdReqVO {

    /**
     * 自动化 ID(UUID 字符串)
     */
    private String id;
}

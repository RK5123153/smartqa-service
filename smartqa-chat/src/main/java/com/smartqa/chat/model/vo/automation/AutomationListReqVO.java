package com.smartqa.chat.model.vo.automation;

import com.smartqa.common.model.common.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 自动化列表入参 —— C-1。
 *
 * <p>⚠️ <b>子类不许加 {@code @Builder}</b>:Lombok 的 {@code @Builder} 只收集本类字段,
 * 父类的 {@code current} / {@code size} 会被静默丢掉(编译能过,调用方设不进去)。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AutomationListReqVO extends BasePageQuery {

    /**
     * 按启用状态过滤:null = 全部 / true = 启用中 / false = 已暂停
     */
    private Boolean enabled;

    /**
     * 关键词:按任务名或指令内容模糊匹配;null = 不过滤
     */
    private String keyword;
}

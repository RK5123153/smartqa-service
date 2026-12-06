package com.smartqa.catalog.agent.model.vo.agent;

import com.smartqa.common.model.common.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 智能体列表入参(A-1)。
 *
 * <p>⚠️ <b>子类绝对不许加 {@code @Builder}</b>:Lombok 的 {@code @Builder} 只收集本类字段,
 * 父类的 {@code current} / {@code size} 会被<b>静默丢掉</b>(编译能过,调用方却发现设不进去)。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentListReqVO extends BasePageQuery {

    /**
     * 创建者过滤:all | mine | others(不传 = all)
     */
    private String creator;

    /**
     * 关键字:匹配名称 / 说明 / code(不传 = 不过滤)
     */
    private String keyword;

    /**
     * 列表范围:all | mine | favorites | recents(不传 = all)
     */
    private String scope;
}

package com.smartqa.chat.model.vo.automation;

import com.smartqa.common.model.common.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 运行历史入参 —— C-10。
 *
 * <p>⚠️ <b>子类不许加 {@code @Builder}</b>(理由同 {@link AutomationListReqVO})。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AutomationRunsListReqVO extends BasePageQuery {

    /**
     * 看哪个自动化的运行历史
     */
    private String id;
}

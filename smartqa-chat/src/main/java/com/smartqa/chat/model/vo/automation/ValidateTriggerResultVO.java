package com.smartqa.chat.model.vo.automation;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 触发条件校验结果 —— C-9 的响应体。
 *
 * <p>返回<b>未来 3 次</b>触发时间(ISO-8601,UTC),让用户在保存之前就能看到
 * 「这个 cron 到底什么时候会跑」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidateTriggerResultVO {

    /**
     * 未来 3 次触发时间(ISO-8601,UTC)
     */
    private List<String> nextRuns;
}

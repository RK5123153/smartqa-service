package com.smartqa.chat.model.vo.automation;

import lombok.Data;

import java.util.List;

/**
 * 删除通知入参 —— {@code POST /v1/notifications/delete}。
 *
 * <p>⚠️ <b>只按 id 列表删,不提供「清空全部」</b>:通知里混着「等人工放行」的待办,
 * 一条 {@code all=true} 就能把还没人处理的审批请求连同提醒一起抹掉。
 */
@Data
public class NotificationDeleteReqVO {

    /**
     * 要删的通知 ID 列表(bigserial);空列表会被拒
     */
    private List<Long> ids;
}

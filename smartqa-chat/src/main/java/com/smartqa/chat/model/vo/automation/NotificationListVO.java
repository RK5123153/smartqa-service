package com.smartqa.chat.model.vo.automation;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 站内通知列表 —— C-15 的响应体。
 *
 * <p>⚠️ <b>形状是「一个对象」而不是裸数组</b>:除了这一页的通知,还要带上
 * 未读数 / 待处理列表 / 已读数 —— 前端顶栏的小红点直接用这些数字,不用再发一次请求去数。
 *
 * <p>⚠️ <b>{@code pending} 是数组不是数字</b>(契约 §6.3 C-15 + WeKnora 的
 * {@code PendingNotification[]}):「待处理」= 还没人处理的活(目前只有「等人工放行」),
 * 跟「通知历史」是两回事 —— 标记已读**不会**把待处理项清掉。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationListVO {

    /**
     * 本页通知(新的在前)
     */
    private List<NotificationVO> items;

    /**
     * 待处理列表(未读的「待审批」通知)—— 每项 {id, title, kind, link, createTime}
     */
    private List<PendingNotificationVO> pending;

    /**
     * 未读总数
     */
    private long unread;

    /**
     * 已读总数
     */
    private long readCount;

    /**
     * 下一页的游标(= 本页最后一行的 id);没有下一页时为 null
     */
    private String nextCursor;
}

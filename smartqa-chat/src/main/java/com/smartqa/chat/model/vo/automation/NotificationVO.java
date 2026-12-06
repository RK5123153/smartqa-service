package com.smartqa.chat.model.vo.automation;

import com.smartqa.chat.domain.dos.AiNotificationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 站内通知 —— 一条消息。
 *
 * <p>四类({@link #kind}):{@code automation_success} / {@code automation_failed} /
 * {@code automation_approval} / {@code automation_paused}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationVO {

    /**
     * 通知 ID
     */
    private Long id;

    /**
     * 种类:automation_success / automation_failed / automation_approval / automation_paused
     */
    private String kind;

    /**
     * 标题
     */
    private String title;

    /**
     * 正文
     */
    private String content;

    /**
     * 附加数据(automationId / runId 之类)
     */
    private Map<String, Object> payload;

    /**
     * 是否已读
     */
    private Boolean read;

    /**
     * 创建时间(ISO-8601)
     */
    private String createTime;

    /**
     * 从 DO 转成 VO。
     *
     * @param row 通知
     * @return VO;row 为 null 时返回 null
     */
    public static NotificationVO from(AiNotificationDO row) {
        if (row == null) {
            return null;
        }
        return NotificationVO.builder()
                .id(row.getId())
                .kind(row.getKind())
                .title(row.getTitle())
                .content(row.getContent())
                .payload(PayloadSupport.fromJson(row.getPayload()))
                .read(row.getRead())
                .createTime(row.getCreateTime() == null ? null : row.getCreateTime().toString())
                .build();
    }

    /**
     * 批量转换(通知列表用)。
     *
     * @param rows 通知列表
     * @return VO 列表
     */
    public static List<NotificationVO> from(List<AiNotificationDO> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(NotificationVO::from).toList();
    }
}

package com.smartqa.chat.model.vo.automation;

import com.smartqa.chat.domain.dos.AiNotificationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 待处理通知 —— 通知列表里 {@code pending} 数组的元素。
 *
 * <p>⚠️ <b>「待处理」和「通知」是两回事</b>(照搬 WeKnora 的语义):
 * {@code items} 是<b>通知历史</b>(跑完跑败都往里记一条,读完就沉下去),
 * {@code pending} 是<b>还没人处理的活</b>(目前只有「等人工放行」这一种)——
 * 这两条不会被「标记已读」清掉,所以前端要单独渲染一块「等你处理」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingNotificationVO {

    /**
     * 通知 ID
     */
    private Long id;

    /**
     * 标题
     */
    private String title;

    /**
     * 种类(目前只有 {@code automation_approval})
     */
    private String kind;

    /**
     * 前端跳转链接(指向自动化详情)
     */
    private String link;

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
    public static PendingNotificationVO from(AiNotificationDO row) {
        if (row == null) {
            return null;
        }
        return PendingNotificationVO.builder()
                .id(row.getId())
                .title(row.getTitle())
                .kind(row.getKind())
                .link(linkOf(row))
                .createTime(row.getCreateTime() == null ? null : row.getCreateTime().toString())
                .build();
    }

    /**
     * 批量转换(待处理列表用)。
     *
     * @param rows 通知列表
     * @return VO 列表
     */
    public static List<PendingNotificationVO> from(List<AiNotificationDO> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(PendingNotificationVO::from).toList();
    }

    /**
     * 拼前端跳转链接 —— 指向自动化列表页的那条自动化。
     *
     * <p>⚠️ 链接里的 {@code automationId} 从 {@code payload} 里取;
     * 取不到就不给链接(前端渲染成不可点的标题),**不要拼一个假的链接** ——
     * 点进去 404 比不点更糟。
     */
    private static String linkOf(AiNotificationDO row) {
        Map<String, Object> payload = PayloadSupport.fromJson(row.getPayload());
        Object automationId = payload.get("automationId");
        if (automationId == null) {
            return null;
        }
        return "/platform/automations/" + automationId;
    }
}

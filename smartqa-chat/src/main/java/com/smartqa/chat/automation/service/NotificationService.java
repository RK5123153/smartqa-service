package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiNotificationDO;
import com.smartqa.chat.domain.mapper.AiNotificationMapper;
import com.smartqa.chat.model.vo.automation.NotificationListVO;
import com.smartqa.chat.model.vo.automation.NotificationVO;
import com.smartqa.chat.model.vo.automation.PendingNotificationVO;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.JsonUtil;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 站内通知 —— 自动化成功 / 失败 / 待审批 / 被暂停。
 *
 * <p>⚠️ <b>通知写失败绝不能影响自动化的成败</b>:一条通知插不进去,
 * 不该让「这次任务失败了」变成「因为通知失败了所以任务也失败了」。
 * 所以这里吞掉异常,只记一条 WARN。
 */
@Service
public class NotificationService {

    /**
     * 通知种类:运行成功
     */
    public static final String KIND_SUCCESS = "automation_success";

    /**
     * 通知种类:运行失败
     */
    public static final String KIND_FAILED = "automation_failed";

    /**
     * 通知种类:待审批
     */
    public static final String KIND_APPROVAL = "automation_approval";

    /**
     * 通知种类:被暂停
     */
    public static final String KIND_PAUSED = "automation_paused";

    /**
     * 通知列表默认条数
     */
    public static final int DEFAULT_LIMIT = 20;

    /**
     * 通知列表最多一次取多少条
     */
    public static final int MAX_LIMIT = 100;

    /**
     * 待处理列表最多一次取多少条
     */
    public static final int MAX_PENDING = 50;

    private final AiNotificationMapper notificationMapper;

    public NotificationService(AiNotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    /**
     * 写一条通知。
     *
     * @param kind        种类(见 KIND_*)
     * @param title       标题
     * @param content     正文
     * @param payload     附加数据(可空)
     * @param ownerUserId 通知归属谁 —— 取触发它的自动化的 owner,而不是「当前请求的人」:
     *                    通知是后台线程写的,那里没有 AuthContext
     */
    public void notify(String kind, String title, String content, Map<String, Object> payload,
                       Long ownerUserId) {
        try {
            AiNotificationDO row = AiNotificationDO.builder()
                    .kind(kind)
                    .title(title)
                    .content(content)
                    .payload(payload == null || payload.isEmpty() ? null : JsonUtil.toJsonString(payload))
                    .read(false)
                    .ownerUserId(ownerUserId)
                    .deleted(false)
                    .build();
            notificationMapper.insertRow(row);
        } catch (RuntimeException e) {
            // ⚠️ 通知写失败不影响自动化本身的成败
            org.slf4j.LoggerFactory.getLogger(NotificationService.class)
                    .warn("[automation] 写通知失败 kind={}: {}", kind, e.getMessage());
        }
    }

    /**
     * 通知列表(游标分页)—— C-15。
     *
     * @param cursor 游标(上一页最后一行的 id);null = 从最新的一条开始
     * @param limit  本页条数(null = 默认 20)
     * @return 列表 + 未读数 / 待处理列表 / 已读数 / 下一页游标
     */
    public NotificationListVO list(Long cursor, Integer limit) {
        Long owner = AuthContext.requireUserIdAsLong();
        int size = (limit == null || limit < 1) ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        List<AiNotificationDO> rows = notificationMapper.listPage(cursor, size + 1, owner);
        boolean hasMore = rows.size() > size;
        List<AiNotificationDO> page = hasMore ? rows.subList(0, size) : rows;
        String nextCursor = null;
        if (hasMore && !page.isEmpty()) {
            nextCursor = String.valueOf(page.get(page.size() - 1).getId());
        }
        return NotificationListVO.builder()
                .items(NotificationVO.from(page))
                // ⚠️ pending 是**数组**(契约 §6.3 C-15 + WeKnora 的 PendingNotification[]),
                //    不是条数 —— 「待处理」是还没人管的活,前端要单独渲染一块
                .pending(PendingNotificationVO.from(notificationMapper.listPending(MAX_PENDING, owner)))
                .unread(notificationMapper.countUnread(owner))
                .readCount(notificationMapper.countRead(owner))
                .nextCursor(nextCursor)
                .build();
    }

    /**
     * 全部标为已读。
     *
     * @return 影响行数
     */
    public int markAllRead() {
        return notificationMapper.markAllRead(AuthContext.requireUserIdAsLong());
    }

    /**
     * 删掉一批通知(墓碑软删)。
     *
     * @param ids 要删的通知 ID
     * @return 实际删掉的条数(小于请求条数 = 有 id 不存在 / 已经删过)
     * @throws com.smartqa.common.exception.BizException ids 为空(10001)
     */
    public int delete(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), "ids 不能为空");
        }
        return notificationMapper.softDeleteByIds(ids, AuthContext.requireUserIdAsLong());
    }
}

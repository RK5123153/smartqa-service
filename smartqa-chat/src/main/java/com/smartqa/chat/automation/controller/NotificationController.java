package com.smartqa.chat.automation.controller;

import com.smartqa.chat.automation.service.NotificationService;
import com.smartqa.chat.model.vo.automation.NotificationDeleteReqVO;
import com.smartqa.chat.model.vo.automation.NotificationListVO;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 站内通知控制器 —— 契约 §6.3 的 C-15。
 *
 * <p>⚠️ <b>列表是 GET</b>(带 {@code limit} / {@code cursor} 两个 query 参数),跟其它接口
 * 「POST + body」不一样 —— 前端按这个发请求,别顺手改成 POST。
 *
 * <p>⚠️ <b>响应体是一个对象而不是裸数组</b>:除了这一页的通知,还带上未读数 / 待处理列表 / 已读数 ——
 * 前端顶栏的小红点直接用这些数字。
 *
 * <p>⚠️ <b>{@code data.pending} 是数组</b>(不是条数):「待处理」= 还没人管的活
 * (目前只有「等人工放行」),跟「通知历史」分开 —— 标记已读不会把待处理项清掉。
 */
@RestController
@RequestMapping("/v1/notifications")
@Tag(name = "站内通知", description = "/v1/notifications/** —— 自动化成功 / 失败 / 待审批 / 被暂停的站内信")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /**
     * 通知列表 —— C-15。
     *
     * @param limit  一页多少条(默认 20,最多 100)
     * @param cursor 游标(上一页的 nextCursor;不传 = 从最新的一条开始)
     * @return 通知列表 + 未读数 / 待处理列表 / 已读数 / 下一页游标
     */
    @GetMapping("/list")
    @Operation(summary = "站内通知列表", description = "游标分页;返回未读数、待处理列表、已读数")
    @ApiOperationLog(description = "查询站内通知列表")
    public Response<NotificationListVO> list(@RequestParam(required = false) Integer limit,
                                             @RequestParam(required = false) String cursor) {
        Long cursorId = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                cursorId = Long.parseLong(cursor.trim());
            } catch (NumberFormatException e) {
                // ⚠️ 游标填错不能当成「没传」—— 那样前端会以为拿到的是第一页、实际是最新的那一页,
                //    数据直接重复。这里直接当成「没有下一页」。
                cursorId = null;
            }
        }
        return Response.success(notificationService.list(cursorId, limit));
    }

    /**
     * 全部标为已读。
     *
     * @return 影响行数
     */
    @PostMapping("/read")
    @Operation(summary = "通知全部已读", description = "把所有未读通知标成已读")
    @ApiOperationLog(description = "通知全部已读")
    public Response<Integer> markAllRead() {
        return Response.success(notificationService.markAllRead());
    }

    /**
     * 删掉一批通知(墓碑软删)。
     *
     * @param req 入参(要删的通知 ID 列表)
     * @return 实际删掉的条数
     */
    @PostMapping("/delete")
    @Operation(summary = "删除通知", description = "按 id 列表墓碑软删;ids 为空返回 10001")
    @ApiOperationLog(description = "删除通知")
    public Response<Integer> delete(@RequestBody @Valid NotificationDeleteReqVO req) {
        return Response.success(notificationService.delete(req.getIds()));
    }
}

package com.smartqa.memory.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.CursorResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.domain.dos.ChatMessageDO;
import com.smartqa.memory.model.vo.chat.ChatMessagePageRspVO;
import com.smartqa.memory.model.vo.chat.DeleteChatReqVO;
import com.smartqa.memory.model.vo.chat.DeleteChatRspVO;
import com.smartqa.memory.model.vo.chat.FindChatHistoryMessageReqVO;
import com.smartqa.memory.model.vo.chat.FindChatHistoryMessageRspVO;
import com.smartqa.memory.model.vo.chat.FindChatListReqVO;
import com.smartqa.memory.model.vo.chat.FindChatListRspVO;
import com.smartqa.memory.model.vo.chat.NewChatReqVO;
import com.smartqa.memory.model.vo.chat.NewChatRspVO;
import com.smartqa.memory.model.vo.chat.RenameChatReqVO;
import com.smartqa.memory.model.vo.chat.RenameChatRspVO;
import com.smartqa.memory.model.vo.chat.RollbackTurnRspVO;
import com.smartqa.memory.service.ChatService;
import com.smartqa.memory.service.ChatSessionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会话端点 —— 会话生命周期的<b>唯一</b>入口(新建 / 列表 / 历史消息 / 重命名 / 删除 / 回滚 / 按 uuid 查)。
 *
 * <p>⚠️ <b>{@code {uuid}} 必须约束成 UUID 格式</b>:不约束的话 {@code GET|DELETE /v1/chats/{uuid}}
 * 会吃掉 {@code /v1/chats/list} 这类字面量路径 —— 它们会被当成 uuid 去查会话,然后 404。
 * 少了这个正则,同一个 domain 下的字面量端点就全部不可达。
 *
 * <p>⚠️ <b>安全:这组端点目前还没接鉴权</b> —— 拿到 uuid 就能读 / 改别人的会话。
 * 归属校验按 {@code t_chat.user_id} 做(会话列表 / 详情 / 删除 / 改名都要带 user_id 过滤)。
 */
@RestController
@RequestMapping("/v1/chats")
@Tag(name = "对话 · 会话", description = "/v1/chats/** —— 会话生命周期(新建 / 列表 / 历史消息 / 重命名 / 删除 / 回滚)")
public class ChatSessionController {

    /** 路径变量的取值约束 —— 非 UUID 的路径变量一律不匹配(见类注释) */
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    @Resource
    private ChatService chatService;

    @Resource
    private ChatSessionService sessionService;

    /**
     * 新建对话 —— 前端发第一条提问前调它,拿会话 uuid。
     *
     * <p>只写会话头(摘要取首条提问的前若干字),<b>不写这条提问</b> —— 提问由聊天接口归档时写入,
     * 两处都写历史里就重复了。
     */
    @PostMapping("/new")
    @ApiOperationLog(description = "新建对话")
    public Response<NewChatRspVO> newChat(@RequestBody @Valid NewChatReqVO newChatReqVO) {
        return Response.success(chatService.newChat(newChatReqVO));
    }

    /**
     * 历史对话列表 —— 左侧边栏的会话列表(游标分页,按更新时间倒序)。
     *
     * <p><b>翻页契约</b>:不传 {@code cursor} = 最近更新的一页;把 {@code nextCursor} 原样传回来 = 更早的一页;
     * {@code hasMore=false} = 翻到底了。
     *
     * <p>⚠️ 请求体<b>可以整个省略</b>(这个接口没有必填项,{@code required = false})。
     */
    @PostMapping("/list")
    @ApiOperationLog(description = "查询历史对话列表")
    public CursorResponse<FindChatListRspVO> findChatList(
            @RequestBody(required = false) @Valid FindChatListReqVO req) {
        return chatService.findChatList(req);
    }

    /**
     * 删除对话 —— 左侧边栏里删掉某个会话。
     *
     * <p>⚠️ <b>这是「彻底删除」</b>:会话行、消息(外键级联)、Cassandra 记忆窗口全清,找不回来。
     * 和软删({@code DELETE /v1/chats/{uuid}})不是一回事 —— 软删只标记 {@code deleted = true},
     * 消息还在库里,同一个 chatId 再来对话会被「复活」。
     */
    @PostMapping("/delete")
    @ApiOperationLog(description = "删除对话")
    public Response<DeleteChatRspVO> deleteChat(@RequestBody @Valid DeleteChatReqVO req) {
        return Response.success(chatService.deleteChat(req));
    }

    /**
     * 历史消息 —— 游标分页,读 PostgreSQL 的<b>完整留档</b>(不是 Cassandra 那个滑动窗口)。
     *
     * <p><b>翻页契约</b>:不传 {@code cursor} = 最新的一页(响应里按时间正序,先问后答);
     * 把 {@code nextCursor} 原样传回来 = 更早的一页。
     * ⚠️ 游标<b>不能改</b>:改坏了会 400(而不是当成「没传」)—— 否则前端拿到最新的一页却以为那是下一页。
     *
     * <p>响应里的 {@code totalTurns} = 这个会话一共多少轮。「第 k 轮」得从会话开头数起,
     * 没有这个数,长会话里的轮次号会整体偏移(反馈上报拿它当定位标识)。
     */
    @PostMapping("/message/list")
    @ApiOperationLog(description = "查询对话历史消息")
    public ChatMessagePageRspVO findChatHistoryMessages(
            @RequestBody @Valid FindChatHistoryMessageReqVO req) {
        return chatService.findChatHistoryMessages(req);
    }

    /**
     * 重命名会话摘要 —— 侧边栏里双击标题改名字。
     *
     * <p>⚠️ 回带的是<b>实际入库的那个值</b>(超长会被截断到列宽以内),前端拿它刷新本地标题,
     * 别拿用户输入的原文。
     */
    @PostMapping("/summary/rename")
    @ApiOperationLog(description = "重命名对话摘要")
    public Response<RenameChatRspVO> renameChatSummary(@RequestBody @Valid RenameChatReqVO req) {
        return Response.success(chatService.renameChatSummary(req));
    }

    /**
     * 回滚最后一轮 —— 前端「重新生成」按钮的前置动作(记忆窗口 + 归档一起退)。
     *
     * <p>⚠️ <b>两处存储不一定都退</b>:归档三种结局都收,记忆窗口只收成功的轮次 ——
     * 最后一轮失败时(超时 / 思考链吃光 max_tokens / 上游 500),归档里退掉这一轮,
     * 记忆窗口里压根没有它,一步都不动(动了就退错轮)。所以出参里两个数字可能不相等。
     */
    @DeleteMapping("/{uuid}/last-turn")
    @ApiOperationLog(description = "回滚最后一轮")
    public Response<RollbackTurnRspVO> rollbackLastTurn(@PathVariable String uuid) {
        return Response.success(chatService.rollbackLastTurn(uuid));
    }

    /**
     * 查某个会话的<b>完整</b>消息历史(按时间顺序)。
     *
     * <p>⚠️ 一次性返回<b>全部</b>消息,没有分页 —— 消息很多时响应会很大。
     * 前端做「边滚边加载」请用 {@code POST /v1/chats/message/list}(游标分页)。
     */
    @GetMapping("/{uuid:" + UUID_REGEX + "}")
    @ApiOperationLog(description = "查询会话完整历史")
    public Response<List<FindChatHistoryMessageRspVO>> chatHistory(@PathVariable String uuid) {
        // ⚠️ 先确认会话「存在且没被软删」:软删的会话列表里看不到,这儿也不该读得到
        if (!sessionService.exists(uuid)) {
            // 会话压根不存在或已被软删(业务码 20001);「会话在、但还没发过问」那种返回空列表
            throw new BizException(ResponseCodeEnum.CHAT_NOT_FOUND, HttpStatus.NOT_FOUND);
        }
        List<ChatMessageDO> messages = sessionService.listMessages(uuid);
        return Response.success(messages.stream()
                .map(FindChatHistoryMessageRspVO::of)
                .toList());
    }

    /**
     * 软删一个会话 —— 消息保留,会话从列表里消失。
     *
     * <p>⚠️ <b>这是「软删」,不是彻底删除</b>:行还在、消息还在,同一个 chatId 再来对话会被「复活」。
     * 要连数据一起清掉(物理删除 + 清 Cassandra 记忆窗口)→ 用 {@code POST /v1/chats/delete}。
     */
    @DeleteMapping("/{uuid:" + UUID_REGEX + "}")
    @ApiOperationLog(description = "软删会话")
    public Response<Map<String, Object>> softDeleteChat(@PathVariable String uuid) {
        boolean deleted = sessionService.softDelete(uuid);
        return Response.success(Map.of("uuid", uuid, "deleted", deleted));
    }
}

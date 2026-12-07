package com.smartqa.memory.controller;

import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.api.MemoryTurnRequest;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.support.PromptSupport;
import com.smartqa.common.support.TurnRecord;
import com.smartqa.memory.service.ChatSessionService;
import com.smartqa.memory.service.ChatTurnRecorder;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 记忆服务的对外接口 —— <b>只给内部服务调</b>。
 *
 * <p>chat 服务通过它做两件事:读上下文窗口、记一轮对话。
 * 上下文窗口在 Cassandra、归档在 PostgreSQL,都在这个服务里 ——
 * chat 那边只看到一次 HTTP 调用,不用知道底下是两套存储。
 *
 * <p>⚠️ <b>chatId 是客户端可控的</b> —— 所以这两个端点都要判「这个会话归不归当前用户」,
 * 否则「A 传 B 的 chatId」就能读走 / 写进 B 的记忆窗口(模型下一轮就当上下文看)。
 */
@RestController
@RequestMapping("/internal/memory")
@Slf4j
public class InternalMemoryController {

    /** 上下文窗口(Cassandra) */
    private final ChatMemory chatMemory;

    /** 落库编排(记忆 + 归档) */
    private final ChatTurnRecorder turnRecorder;

    /** 归档服务 —— 读/写之前先校验会话归属 */
    private final ChatSessionService sessionService;

    public InternalMemoryController(ChatMemory chatMemory, ChatTurnRecorder turnRecorder,
                                    ChatSessionService sessionService) {
        this.chatMemory = chatMemory;
        this.turnRecorder = turnRecorder;
        this.sessionService = sessionService;
    }

    /**
     * 记一轮对话。
     *
     * <p>⚠️ <b>归属校验在写记忆窗口之前</b>:不校验的话「A 传 B 的 chatId」就能把话写进
     * B 的记忆窗口,模型下一轮就当上下文看。校验见 {@code ChatSessionService#requireSessionAccessible}。
     *
     * @param request        这一轮的事实
     * @param authorization  用户的原始 Authorization 头(可空;chat 服务转发过来的)
     */
    @PostMapping("/turn")
    public void record(@RequestBody MemoryTurnRequest request,
                       @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        // ⚠️ 先判「带了身份却解析不出来」,再判归属,最后才落库
        requireUsableIdentity(request.authorization(), authorization);
        sessionService.requireSessionAccessible(request.chatId());
        turnRecorder.record(new TurnRecord(request.chatId(), request.userMessage(),
                request.assistantAnswer(), request.meta(), request.status(), request.reasoning()));
        log.info("[memory-api] 记一轮: chatId={}, status={}", request.chatId(), request.status());
    }

    /**
     * 读某个会话的上下文窗口。
     *
     * <p>⚠️ <b>同样要判归属</b>:不判的话「A 传 B 的 chatId」就能读走 B 的窗口内容 ——
     * 那段内容会被当成 A 的上下文喂给模型。
     *
     * @param chatId        会话 ID
     * @param authorization 用户的原始 Authorization 头(可空)
     * @return 历史消息(按时间正序)
     */
    @GetMapping("/{chatId}/history")
    public List<MemoryMessageDTO> history(
            @PathVariable String chatId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        requireUsableIdentity(null, authorization);
        sessionService.requireSessionAccessible(chatId);
        List<Message> messages = chatMemory.get(chatId);
        if (messages == null) {
            return List.of();
        }
        List<MemoryMessageDTO> out = new ArrayList<>(messages.size());
        for (Message m : messages) {
            out.add(new MemoryMessageDTO(
                    PromptSupport.roleOf(m),
                    PromptSupport.typeOf(m),
                    PromptSupport.textOf(m)));
        }
        log.info("[memory-api] 读历史: chatId={}, {} 条", chatId, out.size());
        return out;
    }

    /**
     * 「带了身份却解析不出来」→ 401(20091)。
     *
     * <p>⚠️ <b>为什么不能静默当成「无身份」</b>:那会让「两个服务的密钥配不一致」这个配置事故
     * 伪装成「数据没归属」—— 等有人查「为什么这些会话没有 owner」时,根因早被埋掉了。
     * 配置事故应该炸出来。
     *
     * <p>⚠️ <b>完全没带身份</b>(老调用方 / 后台线程)→ 按无身份放行:那种调用记出来的行是无主的,
     * 进不了任何人的列表(见 {@code ChatAccessProperties})。
     *
     * @param bodyAuthorization 请求体里带的身份(chat 服务转发过来的镜像值)
     * @param headerAuthorization 请求头里带的身份
     */
    private static void requireUsableIdentity(String bodyAuthorization, String headerAuthorization) {
        boolean hasToken = (bodyAuthorization != null && !bodyAuthorization.isBlank())
                || (headerAuthorization != null && !headerAuthorization.isBlank());
        if (!hasToken) {
            return;
        }
        if (AuthContext.current() == null) {
            // 带了 token 却解析不出身份:签名不过 / 过期 / 已吊销 / 密钥没配 —— 都是 20091
            throw new BizException(ResponseCodeEnum.AUTH_TOKEN_INVALID);
        }
    }
}

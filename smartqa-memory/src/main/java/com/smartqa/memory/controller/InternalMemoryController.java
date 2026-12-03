package com.smartqa.memory.controller;

import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.api.MemoryTurnRequest;
import com.smartqa.common.support.PromptSupport;
import com.smartqa.common.support.TurnRecord;
import com.smartqa.memory.service.ChatTurnRecorder;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 记忆服务的对外接口 —— <b>只给内部服务调</b>。
 *
 * <p>chat 服务通过它做两件事:读上下文窗口、记一轮对话。
 * 上下文窗口在 Cassandra、归档在 PostgreSQL,都在这个服务里 ——
 * chat 那边只看到一次 HTTP 调用,不用知道底下是两套存储。
 */
@RestController
@RequestMapping("/internal/memory")
@Slf4j
public class InternalMemoryController {

    /** 上下文窗口(Cassandra) */
    private final ChatMemory chatMemory;

    /** 落库编排(记忆 + 归档) */
    private final ChatTurnRecorder turnRecorder;

    public InternalMemoryController(ChatMemory chatMemory, ChatTurnRecorder turnRecorder) {
        this.chatMemory = chatMemory;
        this.turnRecorder = turnRecorder;
    }

    /**
     * 记一轮对话。
     *
     * @param request 这一轮的事实
     */
    @PostMapping("/turn")
    public void record(@RequestBody MemoryTurnRequest request) {
        turnRecorder.record(new TurnRecord(request.chatId(), request.userMessage(),
                request.assistantAnswer(), request.meta(), request.status(), request.reasoning()));
        log.info("[memory-api] 记一轮: chatId={}, status={}", request.chatId(), request.status());
    }

    /**
     * 读某个会话的上下文窗口。
     *
     * @param chatId 会话 ID
     * @return 历史消息(按时间正序)
     */
    @GetMapping("/{chatId}/history")
    public List<MemoryMessageDTO> history(@PathVariable String chatId) {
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
}

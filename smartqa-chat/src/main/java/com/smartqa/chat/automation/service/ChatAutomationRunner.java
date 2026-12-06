package com.smartqa.chat.automation.service;

import com.smartqa.chat.config.ChatClientConfig;
import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.support.ChatPromptFactory;
import com.smartqa.chat.support.ChatSupport;
import com.smartqa.common.config.ChatModelRouter;
import com.smartqa.common.config.ChatModelRouter.Resolved;
import com.smartqa.common.support.ChatContentSupport;
import com.smartqa.common.support.PromptOptionsSupport;
import com.smartqa.common.support.TurnMeta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 自动化执行器 —— <b>每次运行开一个会话</b>(照搬 WeKnora 的 {@code runSession})。
 *
 * <p>执行链:取历史 → 组装请求 → 调模型 → 拿正文 → <b>写回记忆 / 归档</b>。
 * 最后那步是关键:归档那一侧(记忆服务)会顺手把会话头建出来,
 * 所以运行记录里的 {@code sessionId} 落到 {@code t_chat} 上之后就是一条真实的会话 ——
 * 自动化产出的消息和产物天然能挂到会话上,和产物库对齐。
 *
 * <p>⚠️ <b>不传任何工具</b>:自动化的权限档位({@code access_level})默认是
 * {@code read_only},让它拿着工具箱满地跑不是这一期要解决的问题。
 * 需要工具的场景留给 {@code auto_write} 档位后续再放开。
 *
 * <p>⚠️ <b>模型选择</b>:{@code automation.modelId} 走 {@link ChatModelRouter} 解析
 * (认 provider 名 / 别名 / 模型清单里的 code);解析不出来时路由会兜底到默认 provider,
 * 调用失败会抛异常 → 这次运行记成 failed,不会静默跑成「另一个模型」。
 */
@Service
public class ChatAutomationRunner implements AutomationRunner {

    private static final Logger log = LoggerFactory.getLogger(ChatAutomationRunner.class);

    /**
     * 模型路由:把「模型名」解析成 (provider, 模型 ID),再取到对应的 ChatModel
     */
    private final ChatModelRouter router;

    /**
     * 请求组装工厂 —— 「这一轮发给模型的请求长什么样」只有它说了算
     */
    private final ChatPromptFactory promptFactory;

    /**
     * 聊天管线(读历史 / 回写记忆 / 归档)
     */
    private final ChatSupport chatSupport;

    /**
     * key = "provider:model" → ChatClient(同 ChatCompletionService 的做法:缓存起来)
     */
    private final Map<String, ChatClient> clients = new ConcurrentHashMap<>();

    public ChatAutomationRunner(ChatModelRouter router, ChatPromptFactory promptFactory,
                                ChatSupport chatSupport) {
        this.router = router;
        this.promptFactory = promptFactory;
        this.chatSupport = chatSupport;
    }

    @Override
    public String execute(AiAutomationDO automation, String instruction, String sessionId) {
        Resolved resolved = router.resolve(automation == null ? null : automation.getModelId());
        ChatModel chatModel = router.chatModelOf(resolved);
        ChatOptions options = PromptOptionsSupport.merge(chatModel,
                router.thinkingBudgetOf(resolved.provider()), null, null);

        // 会话历史:per_run 模式下会话是新的,这里读到的就是空列表
        List<Message> history = chatSupport.history(sessionId);

        ChatClient.ChatClientRequestSpec spec = promptFactory.build(
                clientOf(resolved, chatModel), options, history, null, instruction, List.of());

        ChatResponse cr = spec.call().chatResponse();
        String answer = ChatContentSupport.extractAnswer(cr);
        if (answer == null || answer.isBlank()) {
            // ⚠️ 没有正文不能当成功:否则运行历史里全是「成功」,但实际上什么都没产出
            String reason = ChatContentSupport.extractFinishReason(cr);
            throw new IllegalStateException("模型没有返回正文(finishReason=" + reason + ")");
        }

        // 写回记忆 + 归档 —— 归档那一侧会顺手把会话头建出来(t_chat)
        TurnMeta meta = chatSupport.metaOf(cr, resolved.model());
        chatSupport.remember(sessionId, instruction, answer, meta, ChatContentSupport.extractReasoning(cr));

        log.info("[automation] 跑完 sessionId={} provider={} model={} 正文 {} 字",
                sessionId, resolved.provider(), resolved.model(), answer.length());
        return answer;
    }

    /**
     * 取(并缓存)这个模型对应的 ChatClient。
     *
     * <p>advisor 链和系统提示词跟默认那个 ChatClient 完全一致,免得同一个模型
     * 在「用户手动聊天」和「自动化跑批」两条路上表现不一样。
     */
    private ChatClient clientOf(Resolved resolved, ChatModel chatModel) {
        return clients.computeIfAbsent(resolved.provider() + ":" + resolved.model(),
                key -> ChatClient.builder(chatModel)
                        .defaultSystem(com.smartqa.common.support.PromptComposer.DEFAULT_SYSTEM)
                        .defaultAdvisors(ChatClientConfig.defaultAdvisors())
                        .build());
    }
}

package com.smartqa.chat.controller;

import com.smartqa.chat.config.FeedbackRepository;
import com.smartqa.chat.support.ChatSupport;
import com.smartqa.chat.tools.ToolRegistry.ToolInfo;
import com.smartqa.chat.tools.ToolRegistry;
import com.smartqa.common.api.MemoryMessageDTO;
import com.smartqa.common.client.MemoryClient;
import com.smartqa.common.support.PromptSupport;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AbstractMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * ChatClient 入口 —— Spring AI 的高层门面写法,带会话记忆、工具调用、回滚与反馈。
 *
 * <p><b>事件分流</b>:正文 {@code event: message}、思考链 {@code event: thinking}、错误 {@code event: error};data 统一是 JSON 信封 {@code {"v":"分片原文"}}(见 {@code StreamPayload}),前端 {@code parseChunkPayload} 新旧格式都认。
 * <p><b>记忆里不写思考链</b>:不用内置 {@code MessageChatMemoryAdvisor}(它会把思考 Generation 也写进记忆,导致模型自我强化用英文思考),改为显式只写「用户提问 + 助手正文」(实现见 {@link ChatSupport},{@code /v1/mcp-chats/**} 复用同一套)。
 */
@RestController
@RequestMapping("/v1/chat")
@Tag(name = "对话 · ChatClient + 会话记忆", description = "/v1/chat/** —— 带记忆的对话、工具调用(Tool Calling)、回滚、历史查询、点赞点踩")
public class ChatClientController {

    private static final Logger log = LoggerFactory.getLogger(ChatClientController.class);

    /**
     * 聊天管线(组装请求 / 跑模型 / 回写记忆 / SSE 输出)——
     * 抽出来是为了让 {@code /v1/mcp-chats/**} 复用同一套逻辑,复制一份迟早漂移。
     */
    @Resource
    private ChatSupport chatSupport;

    /**
     * 记忆仓库(直接操作存储,做记忆的精确增删)—— 分工:{@code chatMemory} 负责「读历史 + 写回正文」,
     * 本字段负责「精确改存储」(回滚最后一轮);MessageWindowChatMemory 没有内存缓存,直接改存储是安全的。
     */
    @Resource
    private MemoryClient memoryClient;

    @Resource
    private FeedbackRepository feedbackRepository;

    /** 把 {@code ?tools=xxx} 解析成真正要交给模型的工具 */
    @Resource
    private ToolRegistry toolRegistry;

    /**
     * @param chatId 对话 ID;相同 ID 共享历史,不同 ID 互不干扰;缺省落 "default",上线建议改必填并用 UUID/用户 ID
     * @param system 系统角色(可选):不传用全局默认身份,传了则本次请求临时换一套角色(只对本次生效,不写进记忆)
     * @param tools  要启用的工具(可选):逗号分隔的短名,{@code all} = 全开,{@code none} = 全关;不传 = 用配置的默认工具(app.tools.default-tools)
     */
    @GetMapping("/generate")
    public String generate(
            @RequestParam(value = "message", defaultValue = "现在是什么模型") String message,
            @RequestParam(value = "chatId", defaultValue = "default") String chatId,
            @RequestParam(value = "system", defaultValue = "") String system,
            @RequestParam(value = "tools", defaultValue = "") String tools) {
        List<Message> history = chatSupport.history(chatId);

        // 正文为空(多半是思考链把 max_tokens 吃光了)时 requireAnswer 直接抛异常,
        // 不返回空串 —— 前端拿到空串只会看到一个空气泡。
        // 记忆回写(Cassandra)+ 归档(PostgreSQL)由 call() 内部统一做,这里不用再 remember 一次。
        return chatSupport.call(chatId, history, system, message, toolRegistry.resolve(tools));
    }

    /**
     * 流式对话:SSE 输出,浏览器 EventSource / 前端 fetch+ReadableStream 都能消费。
     *
     * <p>⚠️ 思考内容的位置按协议不同:Anthropic 模块(minimax 走这条)直接放进 {@code AssistantMessage.content} 并在 metadata 打 {@code {"thinking": true}};OpenAI 协议(deepseek 等)放在 {@code metadata["reasoningContent"]} —— 按这两个约定分流,避免思考草稿污染正文。
     *
     * @param system 系统角色(可选):不传用全局默认身份,传了则本次请求临时换一套角色(只对本次生效,不写进记忆)
     * @param tools  要启用的工具(可选):逗号分隔的短名,{@code all} = 全开,{@code none} = 全关;不传 = 用配置的默认工具(app.tools.default-tools)
     */
    @GetMapping(value = "/generateStream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter generateStream(
            @RequestParam(value = "message", defaultValue = "现在是什么模型") String message,
            @RequestParam(value = "chatId", defaultValue = "default") String chatId,
            @RequestParam(value = "system", defaultValue = "") String system,
            @RequestParam(value = "tools", defaultValue = "") String tools) {
        List<Message> history = chatSupport.history(chatId);
        return chatSupport.stream(history, system, message, toolRegistry.resolve(tools), chatId);
    }

    /**
     * {@code ?tools=} 参数的取值范围。
     *
     * <p>工具按需开启:不在 {@code ?tools=} 里点名的工具不会发给模型(工具定义要占 token,开多了模型还会动不动就调)。
     */
    @GetMapping("/tools")
    public List<ToolRegistry.ToolInfo> tools() {
        return toolRegistry.describe();
    }

    // ────────────────────────── 消息操作栏配套接口 ──────────────────────────
    // ⚠️ 安全:这几个接口目前是裸的,任何人拿到 chatId 就能读别人的会话历史;
    //    生产环境必须加鉴权(至少校验 chatId 的归属)—— UUID 只能算"不好猜",不能算访问控制。
    //
    // ⚠️ 本类<b>不提供</b>「回滚最后一轮」:回滚在 memory 侧(DELETE /v1/chats/{uuid}/last-turn,
    //    见 ChatTurnController),那边的实现会连归档(PostgreSQL)一起退 ——
    //    只退记忆窗口的话,用户刷新页面会看到同一个问题问了两遍,语义不能只做一半。

    /**
     * 查某个会话的历史消息 —— 前端「分享链接」和「刷新页面恢复对话」用。
     *
     * <p>顺序与记忆库里存的一致:[u1,a1,u2,a2,…];{@code turn} = 第 k 条 user + 第 k 条 assistant,assistant 那条带当前轮次(user 固定 0),前端用它把点赞/点踩关联到具体某条回答;每条还带 {@code messageType}(Spring AI 的 MessageType 枚举名),排查时对日志更直观。
     */
    @GetMapping("/chats/{chatId}")
    public List<Map<String, Object>> chatHistory(@PathVariable String chatId) {
        // ⚠️ 记忆在 memory 服务那边 —— 这里是跨服务调用。
        //    拿不到就返回空列表(前端显示「没有历史」),不该让整个接口 500。
        List<MemoryMessageDTO> messages = memoryClient.history(chatId);
        List<Map<String, Object>> out = new ArrayList<>(messages == null ? 0 : messages.size());
        int turn = 0;
        if (messages != null) {
            for (MemoryMessageDTO m : messages) {
                String role = m.role();
                if ("user".equals(role)) turn++;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("role", role);
                item.put("messageType", m.messageType());
                item.put("content", m.content());
                item.put("turn", "assistant".equals(role) ? turn : 0);
                out.add(item);
            }
        }
        return out;
    }

    /**
     * 点赞/点踩上报 —— 前端只上报「点了」,统计按「同一 chatId + turnIndex 的最后一条记录为准」。
     *
     * <p>前端会吞掉本接口的失败,所以出错不要抛 5xx,记日志返回 200 更合适。
     */
    @PostMapping("/feedback")
    public Map<String, Object> feedback(@RequestBody Map<String, Object> body) {
        // ⚠️ 别用 String.valueOf(getOrDefault(...)):显式传 null 时会得到字符串 "null",
        //    反馈记录里会出现一个叫 "null" 的会话。
        Object chatIdRaw = body.get("chatId");
        String chatId = (chatIdRaw instanceof String s) ? s.trim() : "";
        int turnIndex = body.get("turnIndex") instanceof Number n ? n.intValue() : 0;
        String rating = String.valueOf(body.getOrDefault("rating", ""));
        if (!"up".equals(rating) && !"down".equals(rating)) {
            return Map.of("ok", false, "message", "rating 必须是 up 或 down");
        }
        try {
            feedbackRepository.append(chatId, turnIndex, rating);
        } catch (RuntimeException e) {
            log.warn("[feedback] 落盘失败 chatId={} turn={} rating={}: {}", chatId, turnIndex, rating, e.getMessage());
            return Map.of("ok", false, "message", "落盘失败");
        }
        log.info("[feedback] chatId={} turn={} rating={}", chatId, turnIndex, rating);
        return Map.of("ok", true);
    }
}

package com.smartqa.chat.controller;

import com.smartqa.chat.model.vo.chat.AiChatReqVO;
import com.smartqa.chat.service.ChatCompletionService;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.auth.AuthContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 流式对话接口 —— {@code POST /v1/chat/completions}。
 *
 * <p>把「各项能力」整合到一个接口里:<b>动态选模型</b>、<b>会话记忆</b>、<b>联网搜索</b>、<b>工具调用</b>。
 *
 * <p><b>为什么是 POST</b>:GET 的参数长度有上限(网关还不一样),用户贴一大段代码就会被截断或 414;
 * 对话接口天生是「长文本进」,POST + JSON 才靠谱。
 *
 * <p><b>事件分流</b>(和项目里其它对话路径完全一致,前端那套解析逻辑可以直接复用):
 * 正文 {@code event: message}、思考链 {@code event: thinking}、错误 {@code event: error};
 * data 是 JSON 信封 {@code {"v":"分片原文"}}(由 {@code StreamPayload} 统一生成)。
 *
 * <p><b>联网搜索的来源</b>:传 {@code networkSearch=true} 时,厂商服务端搜完会把来源(标题 + 链接)
 * 一并带回来,后端在正文之后补一个 {@code event: source},data 是 JSON 数组
 * {@code [{"title":"…","url":"…"}]} —— 前端不监听这个事件也不影响正常对话。
 *
 * <p>⚠️ produces 不能带 {@code ;charset=UTF-8}:浏览器原生 EventSource 固定发不带参数的 Accept,
 * 带参数会匹配失败 → 406。
 */
@RestController
@RequestMapping("/v1/chat")
@Tag(name = "对话 · 流式对话", description = "/v1/chat/completions —— POST 入参的 SSE 流式对话(动态模型 + 记忆 + 联网搜索 + 工具)")
public class ChatCompletionController {

    @Resource
    private ChatCompletionService chatCompletionService;

    /**
     * @param aiChatReqVO 入参(消息 / 会话 ID / 模型名 / 联网搜索 / 温度 / 工具);message 为空会被校验拦下 → 400
     */
    @PostMapping(value = "/completions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ApiOperationLog(description = "流式对话")
    public SseEmitter completion(@RequestBody @Valid AiChatReqVO aiChatReqVO, HttpServletRequest request) {
        // ⚠️ 身份与原始 token 都必须在**请求线程**上取:SSE 的流式输出跑在 reactor 回调线程上,
        //    那边 AuthContext / RequestContextHolder 都是空的;而 AuthPrincipal 不带原始 token,
        //    memory 侧没法验签 —— 所以原始 Authorization 头要在这里抓成 String 显式往下传。
        // ⚠️ 用 requireUserId() 而不是 requireUserIdAsLong():t_user.id 是 varchar(64),
        //    既有值有 default-user / curl-user-b,新用户是 u_+十六进制 —— 当数字解析会 400。
        String userId = AuthContext.requireUserId();
        String authorization = request.getHeader("Authorization");
        return chatCompletionService.complete(aiChatReqVO, userId, authorization);
    }
}

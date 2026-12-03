package com.smartqa.chat.controller;

import com.smartqa.chat.model.vo.customer.CustomerChatReqVO;
import com.smartqa.chat.service.CustomerChatService;
import com.smartqa.common.api.RagHitVO;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.client.RetrievalClient;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * AI 客服问答 —— <b>在 chat 服务这边</b>。
 *
 * <p>⚠️ <b>为什么从 knowledge 服务挪过来了</b>:这两个接口要的是「检索 + 拼提示词 + 调模型 + SSE 输出」,
 * 整条链路都在 chat 那边。留在 knowledge 服务里,就得让 knowledge 依赖 chat
 * (或者反过来让 chat 依赖 knowledge)—— 两个服务互相依赖,谁都不好发版。
 * knowledge 服务只管「文件」,chat 服务只管「问答」,边界就清楚了。
 *
 * <p>⚠️ <b>对外路径一个字没变</b>(还是 {@code /customer-service/**}):
 * 网关按路径把 {@code /customer-service/chat}、{@code /customer-service/md/search}
 * 路由到本服务,其余的路由到 knowledge 服务。前端零改动。
 */
@RestController
@RequestMapping("/customer-service")
@Tag(name = "AI 客服 · 问答", description = "/customer-service/chat、/customer-service/md/search —— 检索知识库后作答")
@Slf4j
public class CustomerChatController {

    /** 检索客户端 —— 跨服务调 retrieval */
    private final RetrievalClient retrievalClient;

    /** 客服问答服务 */
    private final CustomerChatService customerChatService;

    public CustomerChatController(RetrievalClient retrievalClient, CustomerChatService customerChatService) {
        this.retrievalClient = retrievalClient;
        this.customerChatService = customerChatService;
    }

    /**
     * 检索知识库(只检索,不调大模型)。
     *
     * <p>给「猜你想问」这类推荐位用,也方便排查「为什么没检索到」。
     *
     * @return 命中的知识块(最近的在前)
     */
    @PostMapping("/md/search")
    @Operation(summary = "检索知识库", description = "只做向量检索,不调用大模型")
    @ApiOperationLog(description = "检索知识库")
    public Response<List<RagHitVO>> search(@RequestBody @Valid CustomerChatReqVO req) {
        List<RagHitVO> hits = retrievalClient.search(
                new RetrievalQuery(req.getQuestion(), req.getKbId(),
                        (req.getTopK() == null) ? 0 : req.getTopK())).hits();
        return Response.success(hits);
    }

    /**
     * AI 客服问答 —— 检索知识库 + 用检索结果问大模型,SSE 流式返回。
     *
     * <p>事件协议和项目里其它对话接口一致:正文 {@code event: message}、
     * 思考链 {@code event: thinking}、错误 {@code event: error}。
     *
     * <p>⚠️ <b>路径为什么是 {@code /chat},不带 {@code /completion}</b>:
     * 客服问答是<b>无状态</b>的 —— 每一问独立检索、独立作答,不接聊天记忆、
     * 没有「一个会话」可以被「续写」,也就没有 completion(补全)可言。
     */
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "AI 客服问答", description = "检索知识库后作答,SSE 流式返回")
    @ApiOperationLog(description = "AI 客服问答")
    public SseEmitter chat(@RequestBody @Valid CustomerChatReqVO req) {
        return customerChatService.chat(req);
    }
}

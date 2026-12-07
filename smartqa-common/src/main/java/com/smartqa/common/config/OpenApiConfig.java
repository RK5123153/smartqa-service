package com.smartqa.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI(Swagger 3.1)文档的全局元信息 —— 由 springdoc 自动扫描 {@code @RestController} 生成。
 *
 * <p>入口:/scalar(UI)、/v3/api-docs(JSON,给 Apifox / Postman / SDK 生成用)。
 * 不少接口直接返回 {@code String} / {@code Map},spec 只能给粗粒度 schema —— 要精确到字段得先抽 DTO。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI smartqaOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SmartQA 智能问答 API")
                        .version("v1")
                        .description("""
                                多模型对话 / 会话记忆 / 提示词角色 / 反馈上报 的 HTTP 接口。

                                **对话路径**(2026-12-07 路径统一到 `/v1/**` 后的口径):
                                - `/v1/chat-models/**` —— ChatModel 直连,多模型路由(`?model=`),无记忆
                                - `/v1/chat/**`   —— ChatClient + 会话记忆(`?chatId=`),Cassandra 版,重启不丢
                                - `/v1/prompts/**` —— Prompt 说明书(`GET /v1/prompts` 看结构、`/v1/prompts/roles` 看角色)
                                - `/v1/manual-memories/**` —— 手写版聊天记忆(不依赖 Spring AI 的 ChatMemory),
                                                  内存版、重启即丢;`/v1/manual-memories/chats/{chatId}` 能直接看存了什么
                                - `/v1/prompt-templates/**` —— 提示词模板(`.st` 文件 + 占位符),
                                                  支持自定义占位符定界符(`#!delimiters=<>`)与多角色
                                                  (`#!role=system/user/assistant`);
                                                  `/v1/prompt-templates/templates` 看模板清单、
                                                  `/v1/prompt-templates/template` 预览渲染结果
                                - `/v1/structured-outputs/**` —— 结构化输出:模型吐 JSON,直接转成 Bean / Map / List
                                                  (`BeanOutputConverter` / `MapOutputConverter` / `ListOutputConverter`)
                                - `/v1/multimodal-chats/**` —— 多模态(看图说话):上传图片 + SSE 流式
                                - `/v1/mcp-chats/**` —— 带 MCP 工具的对话(默认把所有 MCP 工具打开)
                                - `/v1/chat/completions` —— 会话对话(SSE);会话管理在 memory 的 `/v1/chats/**`
                                                  (`/v1/chats/list` 游标分页、`/v1/chats/{uuid}/last-turn` 回滚最后一轮)
                                - `/v1/customer-services/**` —— AI 客服问答(SSE);知识库与文件管理在
                                                  `/v1/knowledge-bases/**`、`/v1/files/**`、`/v1/folders/**`、`/v1/queues/**`
                                - 媒体生成:`/v1/images/**`(文生图)、`/v1/audios/**`(文生音频)、`/v1/videos/**`(图生视频)、
                                                  `/v1/speeches`(语音合成)
                                ⚠️ `/v1/chat/**`(chat 服务)与 `/v1/chats/**`(memory 服务)**只差一个字母**,别写错。

                                **流式接口说明**:`/v1/chat-models/generateStream`、`/v1/chat/generateStream`、
                                `/v1/prompts/generateStream`、`/v1/manual-memories/generateStream`、
                                `/v1/prompt-templates/generateStream`、
                                `/v1/multimodal-chats/generateStream`、`/v1/mcp-chats/generateStream`、
                                `/v1/chat/completions`、`/v1/customer-services/chat`
                                返回 SSE(`text/event-stream`),事件名分四种:
                                - `message`  —— 正文分片,data 是 JSON 信封 `{"v":"分片原文"}`
                                - `thinking` —— 思考链分片(可选监听,不监听会被浏览器忽略)
                                - `source`   —— 联网搜索的来源(标题 + 链接),data 是 JSON 数组
                                - `error`    —— 错误说明(模型没吐出正文时补发)

                                ⚠️ `/v1/videos/text2video/stream` 也是 SSE,但**协议刻意不同**:
                                事件名是 `progress` / `result` / `error`,不复用上面那套。

                                在 Scalar UI 里点「Try it」能直接看到 SSE 原始流。
                                """)
                        .contact(new Contact().name("smartqa-service")))
                .servers(List.of(
                        new Server().url("http://localhost:8080").description("本地开发")));
    }
}

# Controller 全量清单（扫描生成）

> 由 `docs/_scan_ctrl.py` 扫描源码生成，勿手改。
> 共 47 个 Controller。

| # | 模块 | 类 | 类级 @RequestMapping | 方法数 | @Tag |
|---|---|---|---|---|---|
| 1 | smartqa-auth | AuthController | `/v1/auth` | 5 | 鉴权 |
| 2 | smartqa-catalog | InternalCatalogController | `/internal/catalog` | 2 |  |
| 3 | smartqa-catalog | ModelCatalogController | `/v13` | 2 | 模型清单 · PostgreSQL |
| 4 | smartqa-catalog | AgentController | `/v13/agent` | 14 | 智能体 |
| 5 | smartqa-catalog | ToolboxEngineController | `/v13/engine` | 39 | 工具箱 · 引擎配置 |
| 6 | smartqa-catalog | ToolboxModelController | `/v13/models` | 6 | 工具箱 · 模型管理 |
| 7 | smartqa-catalog | ToolboxBrowserController | `/v13/toolbox/browser` | 2 | 工具箱 · 浏览器连接 |
| 8 | smartqa-catalog | ToolboxMcpServiceController | `/v13/toolbox/mcp-service` | 10 | 工具箱 · MCP 服务 |
| 9 | smartqa-catalog | ToolboxSkillController | `/v13/toolbox/skill` | 8 | 工具箱 · 技能 |
| 10 | smartqa-catalog | ToolboxToolsController | `/v13/toolbox/tools` | 4 | 工具箱 · 工具目录 |
| 11 | smartqa-catalog | PromptController | `/v3/ai` | 5 | 对话 · Prompt 与消息角色 |
| 12 | smartqa-catalog | PromptTemplateController | `/v7/ai` | 5 | 对话 · 提示词模板 |
| 13 | smartqa-chat | ChatController | `/ai` | 3 | 对话 · ChatModel 直连 |
| 14 | smartqa-chat | ChatCompletionController | `/chat` | 2 | 对话 · 流式对话 |
| 15 | smartqa-chat | CustomerChatController | `/customer-service` | 3 | AI 客服 · 问答 |
| 16 | smartqa-chat | McpChatClientController | `/mcp/ai` | 3 | 对话 · MCP 工具 |
| 17 | smartqa-chat | ArtifactController | `/v13/artifact` | 6 | 产物库 |
| 18 | smartqa-chat | AutomationController | `/v13/automation` | 16 | 自动化 · 定时任务 |
| 19 | smartqa-chat | NotificationController | `/v13/notification` | 3 | 站内通知 |
| 20 | smartqa-chat | ChatClientController | `/v2/ai` | 6 | 对话 · ChatClient + 会话记忆 |
| 21 | smartqa-chat | ManualMemoryController | `/v4/ai` | 6 | 对话 · 手写聊天记忆 |
| 22 | smartqa-chat | StructuredOutputController | `/v8/ai` | 5 | 对话 · 结构化输出 |
| 23 | smartqa-knowledge | AiCustomerServiceController | `/customer-service` | 18 | AI 智能客服 |
| 24 | smartqa-knowledge | PreviewController | `/customer-service/file` | 3 | 文件预览 |
| 25 | smartqa-knowledge | FolderController | `/customer-service/folder` | 6 | 知识库文件夹 |
| 26 | smartqa-knowledge | RuntimeController | `/customer-service/runtime` | 5 | 任务队列 |
| 27 | smartqa-media | Text2ImgController | `/v10/ai` | 4 | 对话 · 文生图 |
| 28 | smartqa-media | Text2AudioController | `/v11/ai` | 5 | 语音 · 文生音频 |
| 29 | smartqa-media | Text2VideoController | `/v12/ai` | 6 | 视频 · 图生视频 |
| 30 | smartqa-media | SpeechController | `/v2/ai` | 2 | 语音 · TTS |
| 31 | smartqa-media | MultimodalController | `/v9/ai` | 4 | 对话 · 多模态(看图说话) |
| 32 | smartqa-memory | AdminController | `/admin` | 6 | 管理 · 内部运维 |
| 33 | smartqa-memory | ChatDeleteController | `/chat` | 2 | 对话 · 删除 |
| 34 | smartqa-memory | ChatListController | `/chat` | 2 | 对话 · 历史对话列表 |
| 35 | smartqa-memory | ChatMessageController | `/chat` | 2 | 对话 · 历史消息 |
| 36 | smartqa-memory | ChatTurnController | `/chat` | 2 | 对话 · 回滚最后一轮 |
| 37 | smartqa-memory | NewChatController | `/chat` | 2 | 对话 · 新建会话 |
| 38 | smartqa-memory | ChatSummaryController | `/chat/summary` | 2 | 对话 · 摘要 |
| 39 | smartqa-memory | InternalMemoryController | `/internal/memory` | 3 |  |
| 40 | smartqa-memory | ChatSessionController | `/v13` | 3 | 会话历史 · PostgreSQL |
| 41 | smartqa-memory | ApiKeyController | `/v13/apikey` | 5 | API 密钥 |
| 42 | smartqa-memory | AuditLogController | `/v13/audit` | 2 | 审计日志 |
| 43 | smartqa-memory | MemberController | `/v13/member` | 6 | 成员 |
| 44 | smartqa-memory | OrganizationController | `/v13/org` | 23 | 组织 |
| 45 | smartqa-memory | SettingsController | `/v13/settings` | 8 | 设置 |
| 46 | smartqa-memory | TenantController | `/v13/tenant` | 3 | 空间 |
| 47 | smartqa-retrieval | RetrievalController | `/internal/retrieval` | 4 |  |

## 明细

### 1. AuthController — `/v1/auth`

- 文件：`smartqa-auth/src/main/java/com/smartqa/auth/controller/AuthController.java`
- @Tag：鉴权
  - `ANY /v1/auth`
  - `POST /login`
  - `GET /me`
  - `POST /logout`
  - `POST /password`

### 2. InternalCatalogController — `/internal/catalog`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/InternalCatalogController.java`
  - `ANY /internal/catalog`
  - `GET /models`

### 3. ModelCatalogController — `/v13`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/ModelCatalogController.java`
- @Tag：模型清单 · PostgreSQL
  - `ANY /v13`
  - `GET /models`

### 4. AgentController — `/v13/agent`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/agent/controller/AgentController.java`
- @Tag：智能体
  - `ANY /v13/agent`
  - `POST /list`
  - `POST /detail`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /copy`
  - `POST /toggle`
  - `POST /favorite/list`
  - `POST /favorite/toggle`
  - `GET /placeholders`
  - `GET /type-presets`
  - `GET /tools`
  - `POST /suggested-questions`

### 5. ToolboxEngineController — `/v13/engine`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxEngineController.java`
- @Tag：工具箱 · 引擎配置
  - `ANY /v13/engine`
  - `GET /ollama/status`
  - `POST /ollama/model/list`
  - `POST /ollama/model/check`
  - `POST /ollama/model/download`
  - `GET /ollama/download/progress`
  - `POST /ollama/download/task/list`
  - `GET /vector-store/types`
  - `POST /vector-store/list`
  - `POST /vector-store/create`
  - `POST /vector-store/update`
  - `POST /vector-store/delete`
  - `POST /vector-store/test`
  - `GET /parser/list`
  - `GET /parser/config`
  - `POST /parser/config/update`
  - `POST /parser/check`
  - `POST /parser/reconnect`
  - `POST /storage/list`
  - `GET /storage/types`
  - `POST /storage/create`
  - `POST /storage/update`
  - `POST /storage/delete`
  - `POST /storage/set-default`
  - `POST /storage/test`
  - `POST /sandbox/config/list`
  - `POST /sandbox/config/create`
  - `POST /sandbox/config/update`
  - `POST /sandbox/config/delete`
  - `GET /sandbox/config/inventory`
  - `POST /sandbox/check`
  - `POST /sandbox/template/query`
  - `POST /web-search/list`
  - `GET /web-search/types`
  - `POST /web-search/create`
  - `POST /web-search/update`
  - `POST /web-search/patch`
  - `POST /web-search/delete`
  - `POST /web-search/test`

### 6. ToolboxModelController — `/v13/models`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxModelController.java`
- @Tag：工具箱 · 模型管理
  - `ANY /v13/models`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /credential/update`
  - `POST /credential/status`

### 7. ToolboxBrowserController — `/v13/toolbox/browser`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxBrowserController.java`
- @Tag：工具箱 · 浏览器连接
  - `ANY /v13/toolbox/browser`
  - `GET /status`

### 8. ToolboxMcpServiceController — `/v13/toolbox/mcp-service`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxMcpServiceController.java`
- @Tag：工具箱 · MCP 服务
  - `ANY /v13/toolbox/mcp-service`
  - `POST /list`
  - `POST /detail`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /test`
  - `POST /tool/list`
  - `POST /credential/update`
  - `POST /credential/delete`

### 9. ToolboxSkillController — `/v13/toolbox/skill`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxSkillController.java`
- @Tag：工具箱 · 技能
  - `ANY /v13/toolbox/skill`
  - `POST /list`
  - `POST /catalog/list`
  - `POST /catalog/register`
  - `POST /catalog/install`
  - `POST /catalog/delete`
  - `POST /file/list`
  - `GET /file/content`

### 10. ToolboxToolsController — `/v13/toolbox/tools`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxToolsController.java`
- @Tag：工具箱 · 工具目录
  - `ANY /v13/toolbox/tools`
  - `GET /catalog`
  - `GET /selection`
  - `POST /selection`

### 11. PromptController — `/v3/ai`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptController.java`
- @Tag：对话 · Prompt 与消息角色
  - `ANY /v3/ai`
  - `GET /prompt`
  - `GET /roles`
  - `GET /generate`
  - `GET /generateStream`

### 12. PromptTemplateController — `/v7/ai`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptTemplateController.java`
- @Tag：对话 · 提示词模板
  - `ANY /v7/ai`
  - `GET /generateStream`
  - `POST /generate`
  - `GET /template`
  - `GET /templates`

### 13. ChatController — `/ai`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatController.java`
- @Tag：对话 · ChatModel 直连
  - `ANY /ai`
  - `GET /generate`
  - `GET /generateStream`

### 14. ChatCompletionController — `/chat`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatCompletionController.java`
- @Tag：对话 · 流式对话
  - `ANY /chat`
  - `POST /completion`

### 15. CustomerChatController — `/customer-service`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/CustomerChatController.java`
- @Tag：AI 客服 · 问答
  - `ANY /customer-service`
  - `POST /md/search`
  - `POST /chat`

### 16. McpChatClientController — `/mcp/ai`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/McpChatClientController.java`
- @Tag：对话 · MCP 工具
  - `ANY /mcp/ai`
  - `GET /generateStream`
  - `GET /generate`

### 17. ArtifactController — `/v13/artifact`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/artifact/controller/ArtifactController.java`
- @Tag：产物库
  - `ANY /v13/artifact`
  - `POST /list`
  - `POST /delete`
  - `GET /download`
  - `GET /content`
  - `GET /categories`

### 18. AutomationController — `/v13/automation`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/AutomationController.java`
- @Tag：自动化 · 定时任务
  - `ANY /v13/automation`
  - `GET /options`
  - `POST /list`
  - `POST /detail`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /pause`
  - `POST /resume`
  - `POST /run`
  - `POST /validate-trigger`
  - `POST /runs/list`
  - `POST /run/cancel`
  - `POST /grant/list`
  - `POST /grant/create`
  - `POST /grant/delete`

### 19. NotificationController — `/v13/notification`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/NotificationController.java`
- @Tag：站内通知
  - `ANY /v13/notification`
  - `GET /list`
  - `POST /read`

### 20. ChatClientController — `/v2/ai`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatClientController.java`
- @Tag：对话 · ChatClient + 会话记忆
  - `ANY /v2/ai`
  - `GET /generate`
  - `GET /generateStream`
  - `GET /tools`
  - `GET /chats/{chatId}`
  - `POST /feedback`

### 21. ManualMemoryController — `/v4/ai`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ManualMemoryController.java`
- @Tag：对话 · 手写聊天记忆
  - `ANY /v4/ai`
  - `GET /generate`
  - `GET /generateStream`
  - `GET /chats`
  - `GET /chats/{chatId}`
  - `DELETE /chats/{chatId}`

### 22. StructuredOutputController — `/v8/ai`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/StructuredOutputController.java`
- @Tag：对话 · 结构化输出
  - `ANY /v8/ai`
  - `GET /actor/films`
  - `GET /language-info`
  - `GET /city-list`
  - `GET /book-info`

### 23. AiCustomerServiceController — `/customer-service`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/controller/AiCustomerServiceController.java`
- @Tag：AI 智能客服
  - `ANY /customer-service`
  - `GET /knowledge-base/list`
  - `POST /knowledge-base/list-all`
  - `POST /knowledge-base/create`
  - `POST /knowledge-base/update`
  - `POST /knowledge-base/delete`
  - `POST /knowledge-base/detail`
  - `POST /md/upload`
  - `POST /file/check`
  - `POST /file/upload-chunk`
  - `POST /file/merge-chunk`
  - `POST /file/list`
  - `POST /file/remark`
  - `POST /file/re-vectorize`
  - `POST /file/delete`
  - `POST /file/delete-upload`
  - `GET /file/{id}/content`
  - `GET /file/{id}/status`

### 24. PreviewController — `/customer-service/file`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/preview/controller/PreviewController.java`
- @Tag：文件预览
  - `ANY /customer-service/file`
  - `GET /{id}/pdf`
  - `GET /{id}/preview`

### 25. FolderController — `/customer-service/folder`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/folder/controller/FolderController.java`
- @Tag：知识库文件夹
  - `ANY /customer-service/folder`
  - `GET /tree`
  - `POST /move`
  - `POST /rename`
  - `POST /file/list`
  - `POST /delete`

### 26. RuntimeController — `/customer-service/runtime`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/runtime/controller/RuntimeController.java`
- @Tag：任务队列
  - `ANY /customer-service/runtime`
  - `GET /queue/list`
  - `POST /task/list`
  - `POST /task/action`
  - `POST /task/purge-archived`

### 27. Text2ImgController — `/v10/ai`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2ImgController.java`
- @Tag：对话 · 文生图
  - `ANY /v10/ai`
  - `GET /text2img`
  - `POST /text2img`
  - `GET /image/{name}`

### 28. Text2AudioController — `/v11/ai`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2AudioController.java`
- @Tag：语音 · 文生音频
  - `ANY /v11/ai`
  - `GET /text2audio`
  - `POST /text2audio`
  - `GET /audio/{name}`
  - `GET /voices`

### 29. Text2VideoController — `/v12/ai`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2VideoController.java`
- @Tag：视频 · 图生视频
  - `ANY /v12/ai`
  - `GET /text2video`
  - `POST /text2video`
  - `GET /text2video/stream`
  - `GET /task/{taskId}`
  - `GET /file/{name}`

### 30. SpeechController — `/v2/ai`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/SpeechController.java`
- @Tag：语音 · TTS
  - `ANY /v2/ai`
  - `POST /speech`

### 31. MultimodalController — `/v9/ai`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/MultimodalController.java`
- @Tag：对话 · 多模态(看图说话)
  - `ANY /v9/ai`
  - `GET /generateStream`
  - `POST /generateStream`
  - `GET /generate`

### 32. AdminController — `/admin`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/AdminController.java`
- @Tag：管理 · 内部运维
  - `ANY /admin`
  - `GET /chats`
  - `DELETE /chats/{chatId}`
  - `GET /chats/{chatId}/memory`
  - `DELETE /chats`
  - `POST /chats/migrate-from-files`

### 33. ChatDeleteController — `/chat`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatDeleteController.java`
- @Tag：对话 · 删除
  - `ANY /chat`
  - `POST /delete`

### 34. ChatListController — `/chat`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatListController.java`
- @Tag：对话 · 历史对话列表
  - `ANY /chat`
  - `POST /list`

### 35. ChatMessageController — `/chat`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatMessageController.java`
- @Tag：对话 · 历史消息
  - `ANY /chat`
  - `POST /message/list`

### 36. ChatTurnController — `/chat`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatTurnController.java`
- @Tag：对话 · 回滚最后一轮
  - `ANY /chat`
  - `DELETE /{uuid}/last-turn`

### 37. NewChatController — `/chat`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/NewChatController.java`
- @Tag：对话 · 新建会话
  - `ANY /chat`
  - `POST /new`

### 38. ChatSummaryController — `/chat/summary`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatSummaryController.java`
- @Tag：对话 · 摘要
  - `ANY /chat/summary`
  - `POST /rename`

### 39. InternalMemoryController — `/internal/memory`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/InternalMemoryController.java`
  - `ANY /internal/memory`
  - `POST /turn`
  - `GET /{chatId}/history`

### 40. ChatSessionController — `/v13`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatSessionController.java`
- @Tag：会话历史 · PostgreSQL
  - `ANY /v13`
  - `GET /chats/{uuid}`
  - `DELETE /chats/{uuid}`

### 41. ApiKeyController — `/v13/apikey`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/ApiKeyController.java`
- @Tag：API 密钥
  - `ANY /v13/apikey`
  - `POST /list`
  - `POST /create`
  - `POST /update`
  - `POST /delete`

### 42. AuditLogController — `/v13/audit`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/AuditLogController.java`
- @Tag：审计日志
  - `ANY /v13/audit`
  - `POST /list`

### 43. MemberController — `/v13/member`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/MemberController.java`
- @Tag：成员
  - `ANY /v13/member`
  - `POST /list`
  - `POST /invite`
  - `POST /update-role`
  - `POST /delete`
  - `POST /leave`

### 44. OrganizationController — `/v13/org`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/OrganizationController.java`
- @Tag：组织
  - `ANY /v13/org`
  - `POST /list`
  - `POST /detail`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /invite-code`
  - `GET /preview`
  - `POST /search`
  - `POST /member/list`
  - `POST /member/invite`
  - `POST /member/update-role`
  - `POST /member/delete`
  - `POST /join`
  - `POST /join-by-id`
  - `POST /leave`
  - `POST /join-request/list`
  - `POST /join-request/review`
  - `POST /request-upgrade`
  - `POST /agent-share/list`
  - `POST /agent-share/create`
  - `POST /agent-share/delete`
  - `POST /tenant-search`

### 45. SettingsController — `/v13/settings`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/SettingsController.java`
- @Tag：设置
  - `ANY /v13/settings`
  - `GET `
  - `POST /update`
  - `GET /assistant`
  - `POST /assistant/update`
  - `GET /memory`
  - `POST /memory/update`
  - `POST /memory/enabled`

### 46. TenantController — `/v13/tenant`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/TenantController.java`
- @Tag：空间
  - `ANY /v13/tenant`
  - `GET /info`
  - `POST /update`

### 47. RetrievalController — `/internal/retrieval`

- 文件：`smartqa-retrieval/src/main/java/com/smartqa/retrieval/controller/RetrievalController.java`
  - `ANY /internal/retrieval`
  - `POST /search`
  - `POST /projection`
  - `DELETE /projection/{mdStorageId}`

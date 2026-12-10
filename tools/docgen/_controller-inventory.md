# Controller 全量清单（扫描生成）

> 由 `tools/docgen/_scan_ctrl.py` 扫描源码生成，勿手改。
> 共 **41** 个 Controller · **238** 个方法级端点（**不含**类级 `@RequestMapping`）。
>
> ⚠️ **端点数口径**：只数方法级映射（`@GetMapping` / `@PostMapping` / …）。
> 类级 `@RequestMapping` 是前缀、**不是端点**，早先被误记成 `ANY /<base>` 条目，
> 导致每个 Controller 的端点数都 +1 —— 已修。
>
> ⚠️ 注释剥离与注解解析见 `tools/docgen/_javaparse.py`（字符串字面量里的 `/*` 不算注释；
> 注解参数带 `produces` / `consumes` 也能正确解析）。

| # | 模块 | 类 | 类级 @RequestMapping | 端点数 | @Tag |
|---|---|---|---|---|---|
| 1 | smartqa-auth | AuthController | `/v1/auth` | 4 | 鉴权 |
| 2 | smartqa-catalog | InternalCatalogController | `/internal/catalog` | 2 |  |
| 3 | smartqa-catalog | AgentController | `/v1/agents` | 13 | 智能体 |
| 4 | smartqa-catalog | ToolboxBrowserController | `/v1/browsers` | 1 | 工具箱 · 浏览器连接 |
| 5 | smartqa-catalog | ToolboxEngineController | `/v1/engines` | 38 | 工具箱 · 引擎配置 |
| 6 | smartqa-catalog | ToolboxMcpServiceController | `/v1/mcp-services` | 9 | 工具箱 · MCP 服务 |
| 7 | smartqa-catalog | ToolboxModelController | `/v1/models` | 6 | 工具箱 · 模型清单 |
| 8 | smartqa-catalog | PromptTemplateController | `/v1/prompt-templates` | 4 | 对话 · 提示词模板 |
| 9 | smartqa-catalog | PromptController | `/v1/prompts` | 4 | 对话 · Prompt 与消息角色 |
| 10 | smartqa-catalog | ToolboxSkillController | `/v1/skills` | 7 | 工具箱 · 技能 |
| 11 | smartqa-catalog | ToolboxToolsController | `/v1/tools` | 3 | 工具箱 · 工具目录 |
| 12 | smartqa-chat | ArtifactController | `/v1/artifacts` | 5 | 产物库 |
| 13 | smartqa-chat | AutomationController | `/v1/automations` | 15 | 自动化 · 定时任务 |
| 14 | smartqa-chat | ChatClientController | `/v1/chat` | 5 | 对话 · ChatClient + 会话记忆 |
| 15 | smartqa-chat | ChatCompletionController | `/v1/chat` | 1 | 对话 · 流式对话 |
| 16 | smartqa-chat | ChatController | `/v1/chat-models` | 2 | 对话 · ChatModel 直连 |
| 17 | smartqa-chat | CustomerChatController | `/v1/customer-services` | 2 | AI 客服 · 问答 |
| 18 | smartqa-chat | ManualMemoryController | `/v1/manual-memories` | 5 | 对话 · 手写聊天记忆 |
| 19 | smartqa-chat | McpChatClientController | `/v1/mcp-chats` | 2 | 对话 · MCP 工具 |
| 20 | smartqa-chat | NotificationController | `/v1/notifications` | 3 | 站内通知 |
| 21 | smartqa-chat | StructuredOutputController | `/v1/structured-outputs` | 4 | 对话 · 结构化输出 |
| 22 | smartqa-knowledge | KnowledgeFileController | `/v1/files` | 11 | 知识库文件 |
| 23 | smartqa-knowledge | PreviewController | `/v1/files` | 2 | 文件预览 |
| 24 | smartqa-knowledge | FolderController | `/v1/folders` | 5 | 知识库文件夹 |
| 25 | smartqa-knowledge | KnowledgeBaseController | `/v1/knowledge-bases` | 6 | 知识库 |
| 26 | smartqa-knowledge | RuntimeController | `/v1/queues` | 4 | 任务队列 |
| 27 | smartqa-media | Text2AudioController | `/v1/audios` | 4 | 语音 · 文生音频 |
| 28 | smartqa-media | Text2ImgController | `/v1/images` | 3 | 对话 · 文生图 |
| 29 | smartqa-media | MultimodalController | `/v1/multimodal-chats` | 3 | 对话 · 多模态(看图说话) |
| 30 | smartqa-media | SpeechController | `/v1/speeches` | 1 | 语音 · TTS |
| 31 | smartqa-media | Text2VideoController | `/v1/videos` | 5 | 视频 · 图生视频 |
| 32 | smartqa-memory | InternalMemoryController | `/internal/memory` | 2 |  |
| 33 | smartqa-memory | AdminController | `/v1/admins` | 5 | 管理 · 内部运维 |
| 34 | smartqa-memory | ApiKeyController | `/v1/api-keys` | 4 | API 密钥 |
| 35 | smartqa-memory | AuditLogController | `/v1/audit-logs` | 1 | 审计日志 |
| 36 | smartqa-memory | ChatSessionController | `/v1/chats` | 8 | 对话 · 会话 |
| 37 | smartqa-memory | MemberController | `/v1/members` | 5 | 成员 |
| 38 | smartqa-memory | OrganizationController | `/v1/organizations` | 22 | 组织 |
| 39 | smartqa-memory | SettingsController | `/v1/settings` | 7 | 设置 |
| 40 | smartqa-memory | TenantController | `/v1/tenants` | 2 | 空间 |
| 41 | smartqa-retrieval | RetrievalController | `/internal/retrieval` | 3 |  |

## 明细

### 1. AuthController — `/v1/auth`

- 文件：`smartqa-auth/src/main/java/com/smartqa/auth/controller/AuthController.java`
- @Tag：鉴权
- 端点数：**4**
  - `POST /login`
  - `GET /me`
  - `POST /logout`
  - `POST /password`

### 2. InternalCatalogController — `/internal/catalog`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/InternalCatalogController.java`
- 端点数：**2**
  - `GET /models`
  - `GET /agents/{id}`

### 3. AgentController — `/v1/agents`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/agent/controller/AgentController.java`
- @Tag：智能体
- 端点数：**13**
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

### 4. ToolboxBrowserController — `/v1/browsers`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxBrowserController.java`
- @Tag：工具箱 · 浏览器连接
- 端点数：**1**
  - `GET /status`

### 5. ToolboxEngineController — `/v1/engines`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxEngineController.java`
- @Tag：工具箱 · 引擎配置
- 端点数：**38**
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

### 6. ToolboxMcpServiceController — `/v1/mcp-services`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxMcpServiceController.java`
- @Tag：工具箱 · MCP 服务
- 端点数：**9**
  - `POST /list`
  - `POST /detail`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /test`
  - `POST /tool/list`
  - `POST /credential/update`
  - `POST /credential/delete`

### 7. ToolboxModelController — `/v1/models`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxModelController.java`
- @Tag：工具箱 · 模型清单
- 端点数：**6**
  - `GET `
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /credential/update`
  - `POST /credential/status`

### 8. PromptTemplateController — `/v1/prompt-templates`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptTemplateController.java`
- @Tag：对话 · 提示词模板
- 端点数：**4**
  - `GET /generateStream`
  - `POST /generate`
  - `GET /template`
  - `GET /templates`

### 9. PromptController — `/v1/prompts`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptController.java`
- @Tag：对话 · Prompt 与消息角色
- 端点数：**4**
  - `GET `
  - `GET /roles`
  - `GET /generate`
  - `GET /generateStream`

### 10. ToolboxSkillController — `/v1/skills`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxSkillController.java`
- @Tag：工具箱 · 技能
- 端点数：**7**
  - `POST /list`
  - `POST /catalog/list`
  - `POST /catalog/register`
  - `POST /catalog/install`
  - `POST /catalog/delete`
  - `POST /file/list`
  - `GET /file/content`

### 11. ToolboxToolsController — `/v1/tools`

- 文件：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxToolsController.java`
- @Tag：工具箱 · 工具目录
- 端点数：**3**
  - `GET /catalog`
  - `GET /selection`
  - `POST /selection`

### 12. ArtifactController — `/v1/artifacts`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/artifact/controller/ArtifactController.java`
- @Tag：产物库
- 端点数：**5**
  - `POST /list`
  - `POST /delete`
  - `GET /download`
  - `GET /content`
  - `GET /categories`

### 13. AutomationController — `/v1/automations`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/AutomationController.java`
- @Tag：自动化 · 定时任务
- 端点数：**15**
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

### 14. ChatClientController — `/v1/chat`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatClientController.java`
- @Tag：对话 · ChatClient + 会话记忆
- 端点数：**5**
  - `GET /generate`
  - `GET /generateStream`
  - `GET /tools`
  - `GET /chats/{chatId}`
  - `POST /feedback`

### 15. ChatCompletionController — `/v1/chat`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatCompletionController.java`
- @Tag：对话 · 流式对话
- 端点数：**1**
  - `POST /completions`

### 16. ChatController — `/v1/chat-models`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatController.java`
- @Tag：对话 · ChatModel 直连
- 端点数：**2**
  - `GET /generate`
  - `GET /generateStream`

### 17. CustomerChatController — `/v1/customer-services`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/CustomerChatController.java`
- @Tag：AI 客服 · 问答
- 端点数：**2**
  - `POST /md/search`
  - `POST /chat`

### 18. ManualMemoryController — `/v1/manual-memories`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ManualMemoryController.java`
- @Tag：对话 · 手写聊天记忆
- 端点数：**5**
  - `GET /generate`
  - `GET /generateStream`
  - `GET /chats`
  - `GET /chats/{chatId}`
  - `DELETE /chats/{chatId}`

### 19. McpChatClientController — `/v1/mcp-chats`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/McpChatClientController.java`
- @Tag：对话 · MCP 工具
- 端点数：**2**
  - `GET /generateStream`
  - `GET /generate`

### 20. NotificationController — `/v1/notifications`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/NotificationController.java`
- @Tag：站内通知
- 端点数：**3**
  - `GET /list`
  - `POST /read`
  - `POST /delete`

### 21. StructuredOutputController — `/v1/structured-outputs`

- 文件：`smartqa-chat/src/main/java/com/smartqa/chat/controller/StructuredOutputController.java`
- @Tag：对话 · 结构化输出
- 端点数：**4**
  - `GET /actor/films`
  - `GET /language-info`
  - `GET /city-list`
  - `GET /book-info`

### 22. KnowledgeFileController — `/v1/files`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/controller/KnowledgeFileController.java`
- @Tag：知识库文件
- 端点数：**11**
  - `POST /md/upload`
  - `POST /check`
  - `POST /upload-chunk`
  - `POST /merge-chunk`
  - `POST /list`
  - `POST /remark`
  - `POST /re-vectorize`
  - `POST /delete`
  - `POST /delete-upload`
  - `GET /{id}/content`
  - `GET /{id}/status`

### 23. PreviewController — `/v1/files`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/preview/controller/PreviewController.java`
- @Tag：文件预览
- 端点数：**2**
  - `GET /{id}/pdf`
  - `GET /{id}/preview`

### 24. FolderController — `/v1/folders`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/folder/controller/FolderController.java`
- @Tag：知识库文件夹
- 端点数：**5**
  - `GET /tree`
  - `POST /move`
  - `POST /rename`
  - `POST /file/list`
  - `POST /delete`

### 25. KnowledgeBaseController — `/v1/knowledge-bases`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/controller/KnowledgeBaseController.java`
- @Tag：知识库
- 端点数：**6**
  - `GET /list`
  - `POST /list-all`
  - `POST /create`
  - `POST /update`
  - `POST /delete`
  - `POST /detail`

### 26. RuntimeController — `/v1/queues`

- 文件：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/runtime/controller/RuntimeController.java`
- @Tag：任务队列
- 端点数：**4**
  - `GET /list`
  - `POST /task/list`
  - `POST /task/action`
  - `POST /task/purge-archived`

### 27. Text2AudioController — `/v1/audios`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2AudioController.java`
- @Tag：语音 · 文生音频
- 端点数：**4**
  - `GET /text2audio`
  - `POST /text2audio`
  - `GET /{name}`
  - `GET /voices`

### 28. Text2ImgController — `/v1/images`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2ImgController.java`
- @Tag：对话 · 文生图
- 端点数：**3**
  - `GET /text2img`
  - `POST /text2img`
  - `GET /{name}`

### 29. MultimodalController — `/v1/multimodal-chats`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/MultimodalController.java`
- @Tag：对话 · 多模态(看图说话)
- 端点数：**3**
  - `GET /generateStream`
  - `POST /generateStream`
  - `GET /generate`

### 30. SpeechController — `/v1/speeches`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/SpeechController.java`
- @Tag：语音 · TTS
- 端点数：**1**
  - `POST `

### 31. Text2VideoController — `/v1/videos`

- 文件：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2VideoController.java`
- @Tag：视频 · 图生视频
- 端点数：**5**
  - `GET /text2video`
  - `POST /text2video`
  - `GET /text2video/stream`
  - `GET /task/{taskId}`
  - `GET /file/{name}`

### 32. InternalMemoryController — `/internal/memory`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/InternalMemoryController.java`
- 端点数：**2**
  - `POST /turn`
  - `GET /{chatId}/history`

### 33. AdminController — `/v1/admins`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/AdminController.java`
- @Tag：管理 · 内部运维
- 端点数：**5**
  - `GET /chats`
  - `DELETE /chats/{chatId}`
  - `GET /chats/{chatId}/memory`
  - `DELETE /chats`
  - `POST /chats/migrate-from-files`

### 34. ApiKeyController — `/v1/api-keys`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/ApiKeyController.java`
- @Tag：API 密钥
- 端点数：**4**
  - `POST /list`
  - `POST /create`
  - `POST /update`
  - `POST /delete`

### 35. AuditLogController — `/v1/audit-logs`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/AuditLogController.java`
- @Tag：审计日志
- 端点数：**1**
  - `POST /list`

### 36. ChatSessionController — `/v1/chats`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatSessionController.java`
- @Tag：对话 · 会话
- 端点数：**8**
  - `POST /new`
  - `POST /list`
  - `POST /delete`
  - `POST /message/list`
  - `POST /summary/rename`
  - `DELETE /{uuid}/last-turn`
  - `GET /{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}`
  - `DELETE /{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}`

### 37. MemberController — `/v1/members`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/MemberController.java`
- @Tag：成员
- 端点数：**5**
  - `POST /list`
  - `POST /invite`
  - `POST /update-role`
  - `POST /delete`
  - `POST /leave`

### 38. OrganizationController — `/v1/organizations`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/OrganizationController.java`
- @Tag：组织
- 端点数：**22**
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

### 39. SettingsController — `/v1/settings`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/SettingsController.java`
- @Tag：设置
- 端点数：**7**
  - `GET `
  - `POST /update`
  - `GET /assistant`
  - `POST /assistant/update`
  - `GET /memory`
  - `POST /memory/update`
  - `POST /memory/enabled`

### 40. TenantController — `/v1/tenants`

- 文件：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/TenantController.java`
- @Tag：空间
- 端点数：**2**
  - `GET /info`
  - `POST /update`

### 41. RetrievalController — `/internal/retrieval`

- 文件：`smartqa-retrieval/src/main/java/com/smartqa/retrieval/controller/RetrievalController.java`
- 端点数：**3**
  - `POST /search`
  - `POST /projection`
  - `DELETE /projection/{mdStorageId}`


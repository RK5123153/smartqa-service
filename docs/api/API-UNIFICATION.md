# API-UNIFICATION —— 后端接口路径统一规范

> **本文件是路径统一的唯一真相。** 各模块负责人按 §3 的映射表改自己的 `@RequestMapping`；
> 网关按 §3 + §4 改 `smartqa-gateway/src/main/resources/application.yml`；前端按 §3 改 `src/api/**`。
>
> **范围**：smartqa-service 全部 **47 个 Controller**（清单与扫描脚本见 §3.0）。
> **不改**：HTTP 动词语义、请求体 / 响应体字段、错误码、`/internal/**`。
>
> **生成时间**：2026-12-06 · **扫描脚本**：`tools/docgen/_scan_ctrl.py` → `docs/api/_controller-inventory.md`
>
> ⚠️ **46 → 47**：本文件初稿按 46 个 Controller 写（与任务书一致）。扫描期间 be-auth 落地了
> `smartqa-auth` 模块（任务 #2），带来第 47 个 —— `AuthController`，base **`/v1/auth`**。
> 它**直接就是新规范**（不需要映射、无需旧路径别名），已并入 §3.8 与 §3.9。

---

## 1. 为什么要统一

现状是 13 个互不相干的对外前缀（`/v2/ai`、`/v3/ai`、`/v4/ai`、`/v7/ai`、`/v8/ai`、`/v9/ai`、`/v10/ai`、
`/v11/ai`、`/v12/ai`、`/v13/**`、`/chat`、`/ai`、`/customer-service`、`/admin`、`/mcp/ai`），
版本号一路从 v2 涨到 v13 但**没有任何一个版本号对应过一次真实的 API 版本变更** —— 它们是「每加一批接口就顺手 +1」的结果。
这带来四个实际问题：

| 问题 | 实际后果 |
|---|---|
| **版本号是假的** | 前端/第三方看到 `/v13/` 会以为有 13 个版本的兼容承诺，实际一个都没有。也不敢删任何一条，因为不知道谁在用。 |
| **同前缀跨服务** | `/v2/ai/**` 挂在两个服务上（chat 的 ChatClient + media 的 Speech）；`/chat/**` 挂在两个服务上（chat 的 completion + memory 的会话管理）；`/customer-service/**` 挂在两个服务上（chat 的客服问答 + knowledge 的知识库）。网关只能靠「更具体的路径排在前面」硬掰，**顺序一改就静默 404**（已经踩过一次，见 §7.1）。 |
| **命名空间没有语义** | `/customer-service/knowledge-base/list` 里的 `customer-service` 和知识库毫无关系，是历史包袱；`/v13/audit` 是审计日志、`/v13/apikey` 是密钥、`/v13/settings` 是设置 —— 靠 `/v13` 这一个前缀硬塞了 8 个不相干的领域。 |
| **无法按领域授权 / 限流** | 鉴权层要写规则时，粒度只能是 `/v13/**`，没法区分「组织管理」和「审计日志」；网关限流同理。 |

---

## 2. 统一路径规范

### 2.1 形式

```
对外：  /v1/<domain>/<action>[/<sub>...]
内部：  /internal/<service>/<action>      ← 本轮不动
```

### 2.2 规则

| # | 规则 | 说明 |
|---|---|---|
| **R1** | 对外一律 `/v1/` 开头 | 只有 `/v1` 这一个版本。**本轮不做 v2 的预留** —— 真要出 v2 时再开。 |
| **R2** | `<domain>` 用**小写复数名词**，多词用**连字符** | `agents` / `organizations` / `api-keys` / `audit-logs` / `prompt-templates` / `mcp-services` / `multimodal-chats`。**不用下划线、不用驼峰、不用单数**（`settings` 本身是复数形态，保留）。 |
| **R3** | `<domain>` 是**资源集合**，不是服务名、不是功能名 | 反例：`/v1/toolbox/tools`（`toolbox` 是功能分组不是资源）→ 正解 `/v1/tools`；`/v1/customer-service/knowledge-base/list` → `/v1/knowledge-bases/list`。 |
| **R4** | `<action>` 段**原样保留**现有的动作语义（`list` / `detail` / `create` / `update` / `delete` / `toggle` / …） | **本轮不改 HTTP 动词语义**：`POST /v13/agent/list` 变成 `POST /v1/agents/list`，不是 `GET /v1/agents`。**不新造动词**、**不把 POST 改 GET**。 |
| **R5** | **旧前缀整体替换为新 domain，其余路径段一字不改** | 唯一例外见 R6。这条规则是**故意选机械方案**的：一个旧端点 → 一个新端点，一一对应，模块负责人可以逐条自查，网关别名可以机械生成，**不可能意外把两个端点合并成一个**。 |
| **R6** | 若旧路径里某一段与 `<domain>` 是**同一个词**（单复数差异算同一个词），**删掉这一段** | 避免自重复：`/customer-service/knowledge-base/list` → domain `knowledge-bases`，`knowledge-base` 段删掉 → `/v1/knowledge-bases/list`；`/v10/ai/image/{name}` → `/v1/images/{name}`（不写成 `/v1/images/image/{name}`）。**只有这一种情况允许删段。** |
| **R7** | **不做跨端点的合并或拆分** | 一个旧端点 → 一个新端点。例外只有 1 处（`AiCustomerServiceController`，见 §3.4），且已在表里逐条列出。 |
| **R8** | `/internal/**` **完全不变** | 服务间调用接口，网关继续 403 拦截。 |
| **R9** | `<domain>` 之后可以有任意多层子路径 | 例：`/v1/engines/vector-store/list`、`/v1/engines/sandbox/config/inventory`、`/v1/automations/grant/create`。 |

### 2.3 明确不做的事（本轮）

- **不改 HTTP 动词**：`POST /v1/agents/list` 仍然是 POST（不是 RESTful 的 `GET /v1/agents`）。
- **不改请求体 / 响应体**：字段名、嵌套结构、信封形状全部不动。
- **不改错误码**：见 §6。
- **不删任何端点**：死端点只做**盘点标注**（§8），删除另立任务。
- **不改 `/internal/**`**。

### 2.4 遗留的不优雅（下轮可瘦身，不在本轮范围）

机械方案会留下几个自重复的路径，**本轮故意不改**，避免把「路径统一」和「动作名重构」两件事混在一起：

| 新路径 | 为什么不优雅 | 下轮可改成 |
|---|---|---|
| `/v1/prompt-templates/template`、`/v1/prompt-templates/templates` | `template` / `templates` 与 domain `prompt-templates` **不是同一个词**（R6 判定不成立），所以两个都保留了 —— 语义上也对：一个是「取单个模板」一个是「取模板列表」 | 保持，或改成 `/v1/prompt-templates` + `/v1/prompt-templates/list` |
| `/v1/customer-services/chat` | `customer-services` 是服务名不是资源（R3 的反例），但机械替换的结果 | 拆到 `/v1/customer-chats/ask` 之类 |
| `/v1/files/md/upload` | `md` 是格式不是资源 | `/v1/files/upload?format=md` 或独立 domain |
| `/v1/admins/chats` | `admins` 语义弱 | `/v1/chat-memories` 之类 |

> ⚠️ **`/v3/ai/prompt` 已按 R6 删段**（`prompt` 与 domain `prompts` 只差单复数，算同词）→
> `GET /v1/prompts`。和 `ModelCatalogController` 的 `/v13/models → /v1/models` 同一个道理。
> **网关别名因此要分两条**：`/v3/ai/prompt`（精确，→ `/v1/prompts`）必须排在
> `/v3/ai/**`（→ `/v1/prompts/**`）前面。

---

## 3. 全量清单（**现状表** + **历史 old→new 映射**）

> ⚠️ **本节是派生数据，由 `tools/docgen/_gen_unification_tables.py` 生成，不要手改。**
> 重新生成：`python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py`
>
> **为什么拆成两张表**：路径统一**已经落地**，源码里现在只有 `/v1/**` 和 `/internal/**`。
> 「现状表」回答「现在有什么」；「历史映射」回答「旧调用方打到哪」—— 后者只在
> **网关别名还没下线**的这一个周期里有意义，下线后整张表都可以删。

### 3.0 口径

| 项 | 数量 |
|---|---|
| Controller 类 | **41** |
| 方法级端点 | **238**（对外 **231** + 内部 **7**） |
| 网关路由 | **51** 条（6 条业务 + 2 条 403 拦截 + 43 条旧路径别名） |

- **端点数只数方法级映射**（`@GetMapping` / `@PostMapping` / …）。类级 `@RequestMapping`
  是前缀、**不是端点** —— 早先被误记成 `ANY /<base>` 条目，导致每个 Controller 的端点数都 +1，已修。
- **`/internal/**` 本轮不动**，网关继续 403（`block-internal`）。
- 完整逐端点明细见 `docs/api/_controller-inventory.md`（由 `tools/docgen/_scan_ctrl.py` 生成）。

### 3.1 现状表 —— 每个 Controller 现在挂在哪

**`smartqa-auth`**（1 个类 / 4 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `AuthController` | `/v1/auth` | 4 | 鉴权 |

**`smartqa-catalog`**（10 个类 / 87 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `InternalCatalogController` | `/internal/catalog` | 2 | — |
| `AgentController` | `/v1/agents` | 13 | 智能体 |
| `ToolboxBrowserController` | `/v1/browsers` | 1 | 工具箱 · 浏览器连接 |
| `ToolboxEngineController` | `/v1/engines` | 38 | 工具箱 · 引擎配置 |
| `ToolboxMcpServiceController` | `/v1/mcp-services` | 9 | 工具箱 · MCP 服务 |
| `ToolboxModelController` | `/v1/models` | 6 | 工具箱 · 模型清单 |
| `PromptTemplateController` | `/v1/prompt-templates` | 4 | 对话 · 提示词模板 |
| `PromptController` | `/v1/prompts` | 4 | 对话 · Prompt 与消息角色 |
| `ToolboxSkillController` | `/v1/skills` | 7 | 工具箱 · 技能 |
| `ToolboxToolsController` | `/v1/tools` | 3 | 工具箱 · 工具目录 |

**`smartqa-chat`**（10 个类 / 44 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `ArtifactController` | `/v1/artifacts` | 5 | 产物库 |
| `AutomationController` | `/v1/automations` | 15 | 自动化 · 定时任务 |
| `ChatClientController` | `/v1/chat` | 5 | 对话 · ChatClient + 会话记忆 |
| `ChatCompletionController` | `/v1/chat` | 1 | 对话 · 流式对话 |
| `ChatController` | `/v1/chat-models` | 2 | 对话 · ChatModel 直连 |
| `CustomerChatController` | `/v1/customer-services` | 2 | AI 客服 · 问答 |
| `ManualMemoryController` | `/v1/manual-memories` | 5 | 对话 · 手写聊天记忆 |
| `McpChatClientController` | `/v1/mcp-chats` | 2 | 对话 · MCP 工具 |
| `NotificationController` | `/v1/notifications` | 3 | 站内通知 |
| `StructuredOutputController` | `/v1/structured-outputs` | 4 | 对话 · 结构化输出 |

**`smartqa-knowledge`**（5 个类 / 28 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `KnowledgeFileController` | `/v1/files` | 11 | 知识库文件 |
| `PreviewController` | `/v1/files` | 2 | 文件预览 |
| `FolderController` | `/v1/folders` | 5 | 知识库文件夹 |
| `KnowledgeBaseController` | `/v1/knowledge-bases` | 6 | 知识库 |
| `RuntimeController` | `/v1/queues` | 4 | 任务队列 |

**`smartqa-media`**（5 个类 / 16 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `Text2AudioController` | `/v1/audios` | 4 | 语音 · 文生音频 |
| `Text2ImgController` | `/v1/images` | 3 | 对话 · 文生图 |
| `MultimodalController` | `/v1/multimodal-chats` | 3 | 对话 · 多模态(看图说话) |
| `SpeechController` | `/v1/speeches` | 1 | 语音 · TTS |
| `Text2VideoController` | `/v1/videos` | 5 | 视频 · 图生视频 |

**`smartqa-memory`**（9 个类 / 56 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `InternalMemoryController` | `/internal/memory` | 2 | — |
| `AdminController` | `/v1/admins` | 5 | 管理 · 内部运维 |
| `ApiKeyController` | `/v1/api-keys` | 4 | API 密钥 |
| `AuditLogController` | `/v1/audit-logs` | 1 | 审计日志 |
| `ChatSessionController` | `/v1/chats` | 8 | 对话 · 会话 |
| `MemberController` | `/v1/members` | 5 | 成员 |
| `OrganizationController` | `/v1/organizations` | 22 | 组织 |
| `SettingsController` | `/v1/settings` | 7 | 设置 |
| `TenantController` | `/v1/tenants` | 2 | 空间 |

**`smartqa-retrieval`**（1 个类 / 3 个端点）

| Controller | base | 端点数 | @Tag |
|---|---|---|---|
| `RetrievalController` | `/internal/retrieval` | 3 | — |

### 3.2 现状表里必须知道的三件事

#### ① 两个 base 被两个 Controller 共用（**已批准，靠方法段错开**）

| base | 共用的类 | 端点数 | 为什么不冲突 |
|---|---|---|---|
| `/v1/chat` | `ChatClientController` + `ChatCompletionController` | 5 / 1 | 方法段完全错开，Spring 不会 ambiguous mapping；由 `ControllerPathTests` 的 `SHARED_DOMAIN_ALLOWLIST` 钉住 |
| `/v1/files` | `KnowledgeFileController` + `PreviewController` | 11 / 2 | 方法段完全错开，Spring 不会 ambiguous mapping；由 `ControllerPathTests` 的 `SHARED_DOMAIN_ALLOWLIST` 钉住 |

⚠️ **新增共用 base 必须先在本文件立项**，然后加进
`smartqa-chat/src/test/java/com/smartqa/chat/controller/ControllerPathTests.java`
的 `SHARED_DOMAIN_ALLOWLIST` —— 否则 `noDomainSharedAcrossControllerClasses` 会红。
同一个 domain 归两个类意味着「谁负责这个 domain」要靠读方法段才能看出来，很容易撞车。

#### ② `/v1/chats/{uuid}` 会吃掉字面量路径

`ChatSessionController`（memory）的 `GET|DELETE /v1/chats/{uuid}` 在 Spring 里会匹配
`/v1/chats/completion`、`/v1/chats/new`、`/v1/chats/list` 等字面量路径。
**memory 侧必须把路径变量约束成 UUID 格式**：
`@GetMapping("/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}")`。
（注意：主聊天接口已经迁到 `/v1/chat/completions`，不在 `/v1/chats` 下，
所以**跨服务抢路由**的风险已经没了；剩下的是 **memory 内部**的遮蔽。）

#### ③ `/v1/settings` 根路径与子路径共存

`SettingsController` 同时提供 `GET /v1/settings`（根）和 `POST /v1/settings/update`、
`GET /v1/settings/assistant` 等子路径。网关别名因此要写**两条**
（`legacy-v13-settings-root` 精确匹配根 + `legacy-v13-settings` 通配子路径）。

### 3.3 domain → 服务 对照

| domain | 服务 | 声明它的 Controller |
|---|---|---|
| `admins` | memory | `AdminController` |
| `agents` | catalog | `AgentController` |
| `api-keys` | memory | `ApiKeyController` |
| `artifacts` | chat | `ArtifactController` |
| `audios` | media | `Text2AudioController` |
| `audit-logs` | memory | `AuditLogController` |
| `auth` | auth | `AuthController` |
| `automations` | chat | `AutomationController` |
| `browsers` | catalog | `ToolboxBrowserController` |
| `chat` | chat | `ChatClientController`、`ChatCompletionController` |
| `chat-models` | chat | `ChatController` |
| `chats` | memory | `ChatSessionController` |
| `customer-services` | chat | `CustomerChatController` |
| `engines` | catalog | `ToolboxEngineController` |
| `files` | knowledge | `KnowledgeFileController`、`PreviewController` |
| `folders` | knowledge | `FolderController` |
| `images` | media | `Text2ImgController` |
| `knowledge-bases` | knowledge | `KnowledgeBaseController` |
| `manual-memories` | chat | `ManualMemoryController` |
| `mcp-chats` | chat | `McpChatClientController` |
| `mcp-services` | catalog | `ToolboxMcpServiceController` |
| `members` | memory | `MemberController` |
| `models` | catalog | `ToolboxModelController` |
| `multimodal-chats` | media | `MultimodalController` |
| `notifications` | chat | `NotificationController` |
| `organizations` | memory | `OrganizationController` |
| `prompt-templates` | catalog | `PromptTemplateController` |
| `prompts` | catalog | `PromptController` |
| `queues` | knowledge | `RuntimeController` |
| `settings` | memory | `SettingsController` |
| `skills` | catalog | `ToolboxSkillController` |
| `speeches` | media | `SpeechController` |
| `structured-outputs` | chat | `StructuredOutputController` |
| `tenants` | memory | `TenantController` |
| `tools` | catalog | `ToolboxToolsController` |
| `videos` | media | `Text2VideoController` |

⚠️ **`chat` 这个 domain 的两个 Controller 分属两个服务**：
`ChatClientController` + `ChatCompletionController`（chat 服务）都在 `/v1/chat` 下，
而 `/v1/chats`（**多个 s**）是 memory 的会话域 —— **别把这两个 domain 搞混**，
它们只差一个字母。

### 3.4 历史 old→new 映射（**仅在别名存续期间有效**）

> **真源是网关 `application.yml` 的 `legacy-*` 路由** —— 每条 `RewritePath` 就是一次 old→new。
> 前端 / 运维脚本要判断「旧路径现在打到哪」，看这张表；
> 要判断「能不能删别名」，看 §4.3 的下线清单与判定条件。

| # | 旧路径 | → | 新路径 | 服务 | 网关 route id |
|---|---|---|---|---|---|
| 1 | `/chat/completion` | → | `/v1/chat/completions` | chat | `legacy-chat-completion` |
| 2 | `/chat/**` | → | `/v1/chats/**` | memory | `legacy-chat` |
| 3 | `/customer-service/chat / /customer-service/md/search` | → | `/v1/customer-services/**` | chat | `legacy-cs-chat` |
| 4 | `/customer-service/knowledge-base/**` | → | `/v1/knowledge-bases/**` | knowledge | `legacy-cs-knowledge-base` |
| 5 | `/customer-service/md/upload` | → | `/v1/files/md/upload` | knowledge | `legacy-cs-md-upload` |
| 6 | `/customer-service/file/**` | → | `/v1/files/**` | knowledge | `legacy-cs-file` |
| 7 | `/customer-service/folder/**` | → | `/v1/folders/**` | knowledge | `legacy-cs-folder` |
| 8 | `/customer-service/runtime/queue/**` | → | `/v1/queues/**` | knowledge | `legacy-cs-runtime-queue` |
| 9 | `/customer-service/runtime/task/**` | → | `/v1/queues/task/**` | knowledge | `legacy-cs-runtime-task` |
| 10 | `/v13/models` | → | `/v1/models` | catalog | `legacy-v13-models-root` |
| 11 | `/v13/models/**` | → | `/v1/models/**` | catalog | `legacy-v13-models` |
| 12 | `/v13/agent/**` | → | `/v1/agents/**` | catalog | `legacy-v13-agent` |
| 13 | `/v13/engine/**` | → | `/v1/engines/**` | catalog | `legacy-v13-engine` |
| 14 | `/v13/toolbox/tools/**` | → | `/v1/tools/**` | catalog | `legacy-v13-toolbox-tools` |
| 15 | `/v13/toolbox/mcp-service/**` | → | `/v1/mcp-services/**` | catalog | `legacy-v13-toolbox-mcp-service` |
| 16 | `/v13/toolbox/skill/**` | → | `/v1/skills/**` | catalog | `legacy-v13-toolbox-skill` |
| 17 | `/v13/toolbox/browser/**` | → | `/v1/browsers/**` | catalog | `legacy-v13-toolbox-browser` |
| 18 | `/v13/artifact/**` | → | `/v1/artifacts/**` | chat | `legacy-v13-artifact` |
| 19 | `/v13/automation/**` | → | `/v1/automations/**` | chat | `legacy-v13-automation` |
| 20 | `/v13/notification/**` | → | `/v1/notifications/**` | chat | `legacy-v13-notification` |
| 21 | `/v13/org/**` | → | `/v1/organizations/**` | memory | `legacy-v13-org` |
| 22 | `/v13/member/**` | → | `/v1/members/**` | memory | `legacy-v13-member` |
| 23 | `/v13/tenant/**` | → | `/v1/tenants/**` | memory | `legacy-v13-tenant` |
| 24 | `/v13/audit/**` | → | `/v1/audit-logs/**` | memory | `legacy-v13-audit` |
| 25 | `/v13/apikey/**` | → | `/v1/api-keys/**` | memory | `legacy-v13-apikey` |
| 26 | `/v13/settings` | → | `/v1/settings` | memory | `legacy-v13-settings-root` |
| 27 | `/v13/settings/**` | → | `/v1/settings/**` | memory | `legacy-v13-settings` |
| 28 | `/v13/chats/**` | → | `/v1/chats/**` | memory | `legacy-v13-chats` |
| 29 | `/v2/ai/speech` | → | `/v1/speeches` | media | `legacy-v2ai-speech` |
| 30 | `/v2/ai/**` | → | `/v1/chat/**` | chat | `legacy-v2ai` |
| 31 | `/v3/ai/prompt` | → | `/v1/prompts` | catalog | `legacy-v3ai-prompt` |
| 32 | `/v3/ai/**` | → | `/v1/prompts/**` | catalog | `legacy-v3ai` |
| 33 | `/v4/ai/**` | → | `/v1/manual-memories/**` | chat | `legacy-v4ai` |
| 34 | `/v7/ai/**` | → | `/v1/prompt-templates/**` | catalog | `legacy-v7ai` |
| 35 | `/v8/ai/**` | → | `/v1/structured-outputs/**` | chat | `legacy-v8ai` |
| 36 | `/v9/ai/**` | → | `/v1/multimodal-chats/**` | media | `legacy-v9ai` |
| 37 | `/v10/ai/image/**` | → | `/v1/images/**` | media | `legacy-v10ai-image` |
| 38 | `/v10/ai/**` | → | `/v1/images/**` | media | `legacy-v10ai` |
| 39 | `/v11/ai/audio/**` | → | `/v1/audios/**` | media | `legacy-v11ai-audio` |
| 40 | `/v11/ai/**` | → | `/v1/audios/**` | media | `legacy-v11ai` |
| 41 | `/v12/ai/**` | → | `/v1/videos/**` | media | `legacy-v12ai` |
| 42 | `/mcp/ai/**` | → | `/v1/mcp-chats/**` | chat | `legacy-mcp-ai` |
| 43 | `/ai/**` | → | `/v1/chat-models/**` | chat | `legacy-ai` |

**403 拦截（不对外）**：`block-internal`、`block-admin`

- `block-internal` 挡 `/internal/**`（含 `/api/internal/**`）—— 服务间接口，不该暴露到公网。
- `block-admin` 挡 `/admin/**` **和** `/v1/admins/**`（含 `/api` 前缀）—— 运维接口从公网摘掉，
  需要时**直连 memory 8085**；`AdminController` 的代码**保留未删**。见 §7.3。
- ⚠️ 别名表里**没有** `/admin/**` —— 因为它已被 `block-admin` 挡掉，不是「忘了写」。

**为什么旧前缀是逐条枚举、而不是 `/v13/**` 通配兜底**：
漏掉的旧前缀会 **404（带 `requestId`，一眼看出是网关没命中）**，
比「静默打到另一个服务」好排查。


## 4. 旧路径兼容策略与下线计划

### 4.1 策略：网关 `RewritePath` 别名，保留一个周期

- **业务模块只改自己的 `@RequestMapping` 到新路径**（§3）。旧路径在服务里**不再存在**。
- **网关为每一条旧前缀加一条 `RewritePath` 别名路由**，把旧路径改写成新路径再转发。
  旧调用方（前端未改完、第三方、脚本）**一个周期内不断**。
- **别名与新路径指向同一个服务、同一个端点** —— 不存在「两套实现」，只是入口多一个。
- ⚠️ 别名**只做路径改写**，不改 HTTP 动词、不改请求体、不改响应体。
- ⚠️ 别名路由**同样要剥身份 header**（§5.3）—— 兼容入口不能成为绕过身份剥离的后门。

### 4.2 网关路由表的三条硬约束（改完必须逐条确认）

| # | 约束 | 为什么 |
|---|---|---|
| **G1** | **路由顺序 = 匹配顺序，更具体的必须排在更宽泛的前面** | Spring Cloud Gateway 第一条命中的生效。**新路径 `/v1/**` 已经不需要靠顺序区分** —— `/v1/chat/**` 整段归 chat、`/v1/chats/**` 整段归 memory，跨服务同 domain 的情况降到 0（这正是本次重构的目的）。**顺序约束只剩在旧路径别名上**：`/chat/completion` 必须在 `/chat/**` 前；`/v2/ai/speech` 必须在 `/v2/ai/**` 前；`/customer-service/chat`+`/md/search` 必须在 knowledge 的几条前；`/v3/ai/prompt` 必须在 `/v3/ai/**` 前；`/v10/ai/image/**` 与 `/v11/ai/audio/**` 必须在各自通配前。**顺序反了 = 静默 404「No static resource」**（已实测踩过，见 §7.1）。 |
| **G2** | **`/api` 前缀剥离必须保留** | 前端所有请求都带 `/api`（`src/utils/request.ts` 的 `API_BASE_URL = '/api'`），开发期由 vite 代理剥掉、生产期由 nginx 剥掉；但直连网关（`VITE_API_BASE=http://host:8080`）时前缀还在。每条路由都要有 `RewritePath=/api/(?<seg>.*), /${seg}` —— 路径以 `/api/` 开头就剥掉，没前缀时正则不匹配、原样通过。**一条路由吃两种形态**。 |
| **G3** | **`/internal/**` 必须 403 拦截** | 服务间内部接口（检索 / 记忆 / 清单），暴露到公网等于把内部 API 敞开。保留 `block-internal` 路由（`Path=/internal/**,/api/internal/**` + `SetStatus=403`），且**必须排在所有路由最前面**。 |
| **G4** | **`/admin/**` 与 `/v1/admins/**` 必须 403 拦截**（team-lead 2026-12-06 裁决） | 运维接口原本公开且完全无鉴权（§7.3）。现在和 `/internal/**` 一样从公网摘掉，运维需要时**直连 memory 8085**。`AdminController` 代码**保留不删**。**新旧路径都要挡**（`/admin/**`、`/api/admin/**`、`/v1/admins/**`、`/api/v1/admins/**`），否则新路径照样通。**这是行为变更**，见 §5.4。 |

### 4.3 旧路径下线清单与判定条件

> **本节是「下轮删别名」的依据。** 别名清单本身（43 条 old→new）见 **§3.4**，那是从网关 yml 生成的。
> 本节回答三个问题：**现在还有谁在用？** **怎么判断？** **什么条件下可以删？**

#### 4.3.1 当前调用方盘点（**只写核实过的，没核实的写清怎么核**）

| 调用方 | 状态 | 核实方式 / 结论 |
|---|---|---|
| **前端 `smartqa-web`** | ✅ **0 处真实调用** | 已跑自查（见下方命令）。`grep` 命中的 12 处 `/customer-service` **全是 `/v1/customer-services` 的子串**、1 处 `/admin` 是角色名注释 —— **不是调用** |
| **后端 Java 源码** | ✅ **0 处** | 服务间调用全走 `/internal/**`（本轮未动）+ `GET /internal/catalog/agents/{id}`；已 `grep` 全仓 `smartqa-*/src/main`，无旧路径字面量 |
| **外部系统 / 运维脚本 / curl 手册** | ⚠️ **未知 —— 必须实测** | 这类调用方不在两个仓库里，**grep 查不到**。判断方法见 §4.3.2 |
| **网关自身的健康检查 / 探针** | ⚠️ **未知** | 若有外部 LB 打旧路径探针，同样只能靠日志发现 |

**前端自查命令**（应输出为空）：

```bash
cd smartqa-web
grep -rnoE "(^|[^a-zA-Z0-9_-])/(v13|v2|v3|v4|v7|v8|v9|v10|v11|v12)/[A-Za-z0-9_{}/*-]*" src/   | grep -v customer-services
grep -rnoE "/(mcp/ai|customer-service|admin)/[A-Za-z0-9_{}/*-]*" src/ | grep -v customer-services
```

**后端自查命令**（应输出为空）：

```bash
cd smartqa-service
grep -rnoE "\"/(v13|v2|v3|v4|v7|v8|v9|v10|v11|v12)/[A-Za-z0-9_{}/*.-]*\""   --include=*.java smartqa-*/src/main | grep -v customer-services
```

#### 4.3.2 「外部还有没有人用」怎么判断

**别猜 —— 观察一个周期。** 两种办法，任选其一（推荐同时做）：

1. **网关路由日志**（零改动，推荐）
   把 `application.yml` 的 `logging.level.org.springframework.cloud.gateway` 临时调成 `DEBUG`，
   观察一个周期。**只看 `legacy-*` 路由的命中记录** —— 新路径（`v1-*`）命中多少都不用管。
   > ⚠️ 生产别长期开：每请求一行，日志会被刷爆。**观察完记得改回 `INFO`。**

2. **临时加一条只计数不改写的 route**（需要改 yml，改完要重跑 `tools/docgen/_verify_gateway_routes.py`）
   在所有 `legacy-*` 之前插一条只 `SetStatus=404` 的探针 route 记录命中数 ——
   **本轮不做**，因为它会让旧路径直接不可用，等于提前下线。

**观察周期建议**：至少覆盖「一个完整工作周」，且期间要有真实用户流量。
少于这个长度会把「月底才跑的报表脚本」漏掉。

#### 4.3.3 判定条件（**四条全满足才能删**）

| # | 条件 | 怎么验 |
|---|---|---|
| **D1** | 端点快照里该旧前缀**连续两次零命中** | qa 的端点快照 diff（任务 #13 / #25 那一套） |
| **D2** | 网关路由日志里该前缀**一个周期零请求** | §4.3.2 的方法 1 |
| **D3** | 两个仓库 `grep` **零结果** | §4.3.1 的四条自查命令 |
| **D4** | 团队确认**没有外部调用方** | 这一条**只能人工确认** —— 脚本查不到仓库外的东西 |

⚠️ **D1~D3 是脚本能验的，D4 不是。** 别因为「三条都绿了」就删 ——
外部系统 / 运维脚本 / 手工 curl 手册都可能是 D4 的漏网之鱼。

#### 4.3.4 下线清单（按前缀，删的时候整条 route 一起删）

> 逐条 old→new 见 **§3.4**（生成，勿手改）。这里按「下线的最小单位」分组 ——
> **同一组的 route 要一起删**，因为它们共享同一个旧前缀语义。

| 组 | 旧前缀 | 涉及 route | 备注 |
|---|---|---|---|
| G1 | `/v13/**`（19 条） | `legacy-v13-agent`、`legacy-v13-engine`、`legacy-v13-models`、`legacy-v13-models-root`、`legacy-v13-toolbox-tools`、`legacy-v13-toolbox-mcp-service`、`legacy-v13-toolbox-skill`、`legacy-v13-toolbox-browser`、`legacy-v13-artifact`、`legacy-v13-automation`、`legacy-v13-notification`、`legacy-v13-org`、`legacy-v13-member`、`legacy-v13-tenant`、`legacy-v13-audit`、`legacy-v13-apikey`、`legacy-v13-settings`、`legacy-v13-settings-root`、`legacy-v13-chats` | ⚠️ `-models` 与 `-models-root`、`-settings` 与 `-settings-root` **成对**：根路径那条精确匹配、子路径那条通配，**删一条留一条会让根路径（或子路径）直接 404** |
| G2 | `/v2/ai/**` | `legacy-v2ai` / `legacy-v2ai-speech` | ⚠️ **顺序敏感**：`speech`（media）必须排在 `legacy-v2ai`（chat）前面，删的时候别把顺序弄乱 |
| G3 | `/v3/ai/**` | `legacy-v3ai` / `legacy-v3ai-prompt` | ⚠️ `prompt` 那条精确匹配（R6 删段），与通配那条成对 |
| G4 | `/v4/ai/**` | `legacy-v4ai` | |
| G5 | `/v7/ai/**` | `legacy-v7ai` | |
| G6 | `/v8/ai/**` | `legacy-v8ai` | ⚠️ 这 4 个端点疑似演示代码（§8），**先确认前端没在用** |
| G7 | `/v9/ai/**` | `legacy-v9ai` | |
| G8 | `/v10/ai/**` | `legacy-v10ai` / `legacy-v10ai-image` | ⚠️ `image` 那条因 R6 删段而独立，成对 |
| G9 | `/v11/ai/**` | `legacy-v11ai` / `legacy-v11ai-audio` | ⚠️ 同 G8 |
| G10 | `/v12/ai/**` | `legacy-v12ai` | |
| G11 | `/mcp/ai/**` | `legacy-mcp-ai` | |
| G12 | `/ai/**` | `legacy-ai` | |
| G13 | `/chat/**` | `legacy-chat` / `legacy-chat-completion` | ⚠️ **顺序敏感**：`completion`（chat）必须排在 `legacy-chat`（memory）前面 |
| G14 | `/customer-service/**`（7 条） | `legacy-cs-chat`、`legacy-cs-knowledge-base`、`legacy-cs-md-upload`、`legacy-cs-file`、`legacy-cs-folder`、`legacy-cs-runtime-queue`、`legacy-cs-runtime-task` | ⚠️ **最复杂的一组**：跨 chat + knowledge 两个服务；`legacy-cs-runtime-queue` 与 `legacy-cs-runtime-task` 因 R6 删段必须成对 |

**不在下线清单里的**：

- `/internal/**` —— **永不下线**（服务间接口，网关继续 403）。
- `/admin/**` 与 `/v1/admins/**` —— 已被 `block-admin` 挡掉，**没有别名**，不需要下线动作。

#### 4.3.5 下线后要同步改的地方

删别名不是只删 yml —— 这几处要一起改，否则文档和代码立刻对不上：

1. `smartqa-gateway/src/main/resources/application.yml` —— 删对应 `legacy-*` route；
2. **重跑** `python tools/docgen/_verify_gateway_routes.py` —— 它会按源码端点逐个校验，
   **删错一条就会红**（旧路径没有别名 = 报错）；
3. **重跑** `python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py` ——
   §3.4 的别名表是从 yml 生成的，不重跑就残留；
4. **重跑** `python tools/docgen/_verify_doc_consistency.py` —— 它会比对 §3.4 与网关 yml；
5. `docs/api/API-UNIFICATION.md` §4.1「保留一个周期」的措辞改成「已下线」。

## 5. 身份规则

### 5.1 唯一真相：身份只从 `AuthContext` 取

**当前状态（改造前）有两套互相矛盾的口径**：

| 模块 | 现在怎么认「当前操作者」 | 缺省值 | 出处 |
|---|---|---|---|
| catalog（智能体 `/v13/agent/**`） | 请求头 **`X-User-Id`**（数字） | `0` | `AgentCurrentUser.HEADER_USER_ID` |
| memory（组织 / 成员 / 空间 / 审计 / 密钥 / 设置） | 请求体字段 **`operatorUserId`**（字符串） | `default-user` | 42 个文件里都有这个字段 |
| chat（产物 / 自动化 / 通知）、knowledge（文件夹 / 队列 / 预览） | **完全不认** —— 谁调都能看全部数据 | — | |

**这两套都是「客户端自己声称自己是谁」** —— 改一个 header / body 字段就能冒充任何人。

**改造后的唯一规则**：

> **身份只从 `AuthContext` 取。** `AuthContext` 由鉴权层从 **JWT** 解析后填充，
> 业务代码**禁止**再从请求头或请求体里读身份。

### 5.2 各来源的处置

| 来源 | 处置 | 理由 |
|---|---|---|
| **JWT（`Authorization: Bearer <token>`）** | ✅ **唯一身份来源**，网关原样透传 | 签名可验证，客户端改不了 |
| 请求头 `X-User-Id` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 客户端可伪造。剥离后 catalog 的 `AgentCurrentUser` 读不到 → 必须改成读 `AuthContext`（**这是显式行为变更**） |
| 请求头 `X-User-Name` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 同上（`AgentCurrentUser.HEADER_USER_NAME`） |
| 请求头 `X-Auth-*` / `X-Operator-Id` / `X-Operator-User-Id` / `X-Identity-User-Id` / `X-Org-Id` / `X-Tenant-Id` / `X-Role` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 目前后端没在用，但**防御性剥离**：鉴权层将来若要「网关解析 JWT 后注入受信 header」，必须保证这些 header 只能由网关自己注入，客户端传的一律丢掉 |
| 请求体字段 `operatorUserId` | ⚠️ **字段保留，但不再作为身份依据** | 42 个文件、几十个 VO 都有这个字段，删掉是破坏性变更。**保留字段**（前端照传不报错、Swagger 文档不残缺），但**服务端忽略它** —— 身份一律从 `AuthContext` 取。**这是显式行为变更**（§5.4） |
| 请求头 `X-Request-Id` | ✅ **保留，不剥离** | 链路追踪用（10 处引用），不是身份 |
| 请求头 `X-Api-Key` / `X-Client-Secret` / `X-Custom` | ✅ **保留，不剥离** | ⚠️ 这三个是 smartqa **往外调第三方 MCP 服务**时自己加的出站 header（`ToolboxMcpServiceService` / `ToolboxSecretCipher`），**不是入站身份**。别误剥 |

### 5.3 网关必须剥离的 header 全集（10 个）

```
X-User-Id
X-User-Name
X-Auth-User-Id
X-Auth-User
X-Auth-Name
X-Auth-Role
X-Auth-Org-Id
X-Auth-Tenant-Id
X-Operator-Id
X-Operator-User-Id
X-Identity-User-Id
X-Org-Id
X-Tenant-Id
X-Role
```

⚠️ **`RemoveRequestHeader` 只接受精确的 header 名，不支持通配** —— 所以 `X-Auth-*` 必须逐个枚举。
上面这张表是**白名单式枚举**，加新 header 时必须同步改这里。

⚠️ **每条 route 都要加**（包括 §4 的旧路径别名路由）。用 `default-filters` 声明一次虽然更省事，
但**安全控制不能靠「声明一次就以为都生效」** —— 逐条写出来才能 grep 审计、才能在 review 时看出哪条漏了。

### 5.4 身份改造带来的行为变更（显式列出）

| # | 变更 | 影响面 | 谁负责 |
|---|---|---|---|
| **I1** | catalog 的 `AgentCurrentUser` 从「读 `X-User-Id` 头」改成「读 `AuthContext`」 | 网关剥离后，**没带 JWT 的请求会从「以 user 0 身份成功」变成 401 + `20090`**。`AuthContext.requireUserId()` 没 principal 就抛（口径见 `docs/api/AUTH-WIRING-GUIDE.md` §0.1） | be-catalog-agent（任务 #17） |
| **I2** | memory 组织域忽略请求体 `operatorUserId` | 以前 `operatorUserId: "别人的id"` 能冒充别人操作；现在一律按 JWT 里的身份 | be-memory-org（任务 #19） |
| **I3** | chat 产物 / 自动化 / 通知、knowledge 文件夹 / 队列 / 预览**从「无身份」变成「必须有身份 + 按归属过滤」** | 以前能看全部数据，现在只能看自己的。**前端要处理 401** | be-chat-auto（#21）、be-knowledge（#23） |
| **I4** | ~~`/admin/**` 变成「需要运维身份」~~ → **改为网关直接 403**（见 I5） | — | — |
| **I6** | **用户 ID 形状不统一**：7 个历史账号里 6 个是非数字 id（`default-user` / `curl-user-*` / `stranger-x` / `u_01daf2b30b24`），被历史行真实引用、**改不了**。bigint 列上 `requireUserIdAsLong()` 遇到非数字 id 抛 `PARAM_NOT_VALID`(10001) → **这 6 个账号在 bigint 列的功能上回 400**。**过渡期这是已知且可接受的行为**，前端要能提示。终态统一 varchar(64)，见 `deploy/db/60_user_id_unify.sql`（**本轮不执行**）与 `docs/api/AUTH-WIRING-GUIDE.md` §2.1.1 | bigint 列：`t_ai_artifact` / `t_ai_automation` / `t_ai_notification` 的 `owner_user_id`（pg_chat），以及**不在 `deploy/db/` 里、需先核实**的 `t_chat.user_id`、`t_ai_customer_service_{file,md}_storage.user_id`。**catalog 那两个已迁 varchar**（`c26898b`） | be-auth（DDL 已备）+ 各模块 owner（改 DO 字段类型）+ qa（排停服窗口） |
| **I5** | **`/admin/**` 与 `/v1/admins/**` 从「公开可调」变成「网关一律 403」**（team-lead 2026-12-06 裁决） | 已核实**前端零调用 `/admin`**（全仓只有组织角色注释里的 "admin" 字样），后端也只有文档引用 —— **零影响**。`AdminController` 代码**保留不删**，运维需要时**直连 memory 8085** | arch-api（#11 网关）+ qa（#13 验证 403） |

**统一验收口径**：改造后，任何**不带合法 JWT** 的对外请求都必须回 **401 + `20090 AUTH_REQUIRED`**，
不允许再有「缺省用户 0 / default-user 兜底成功」的路径。

---

## 6. 错误码段位表

**总约定**（`ResponseCodeEnum` 的类注释）：`1xxxx` = 通用异常（系统级），`2xxxx` = 业务异常。
**加新码只加枚举项，不改老码的文案和 `httpStatus`** —— 前端可能已经按老文案做提示了。

| 段位 | 领域 | 归属 | 已用 | 空闲 |
|---|---|---|---|---|
| `10000` | 系统内部错误（兜底） | 公共 | 1 | `10002`-`10099` |
| `10001` | 参数错误（`PARAM_NOT_VALID`） | 公共 | 1 | |
| `20001`-`20002` | 会话不存在 / 游标无效 | 公共 | 2 | |
| `20003`-`20028` | AI 智能客服（上传 / 分片 / 知识库管理） | knowledge | 26 | |
| **`20029`-`20039`** | **智能体** | impl-agents（be-catalog-agent） | 11 | 0 |
| **`20040`-`20049`** | **产物与文档预览** | impl-artifacts（be-chat-auto） | 10 | 0 |
| **`20050`-`20059`** | **自动化** | impl-automation（be-chat-auto） | 10 | 0 |
| **`20060`-`20069`** | **组织与成员** | impl-org（be-memory-org） | 10 | 0 |
| **`20070`-`20079`** | **工具箱与引擎配置** | impl-toolbox（be-catalog-toolbox） | 10 | 0 |
| **`20080`-`20089`** | **知识库文件夹 / 任务队列** | impl-kbfolder（be-knowledge） | 10 | 0 |
| **`20090`-`20099`** | **鉴权与身份** | **impl-auth（be-auth）** | 0 → **10** | **0（已满）** |

### 6.1 铁律

1. **不许硬塞别人段里的码。** 要用别人段里的码 → 先找 api-architect 挪段。
   （例：自动化的枚举校验需要「参数不合法」，**没有新造 20090**，而是用了通用的 `10001` —— 因为自动化段 20050-20059 已满，而 20090 段当时还没分配。）
2. **段满了就申请新段**，不要往别人的段尾塞。
3. **码的语义边界要清楚**，不能两个码含义重叠。已裁决的一组：
   - `20097 AUTH_PERMISSION_DENIED`（403）= **身份层**越权：token 有效，但 userId 和资源 owner 对不上。
   - `20069 ORG_PERMISSION_DENIED`（400）= **组织域**权限不够：不是该组织成员 / 角色不够。
   - `20065 ORG_MEMBER_NOT_FOUND` = 成员不存在；`20067 ORG_MEMBER_LAST_OWNER` = 最后一个管理员。
   - **common 的 `requireOrgRole(...)` 直接抛 `20069`，不用 20097**（common 能直接引用 `ResponseCodeEnum`，没有依赖问题），memory 组织域不需要再 catch 换码。
4. **HTTP 状态码是给客户端的说明书**：默认 400（「你的请求不对，重试没用」）；**只有服务端自己出问题的码才给 500**（磁盘 IO 失败、数据库抖了一下）。前端靠这个决定要不要重试。

### 6.2 智能体可见性：`20029` 与 `20097` 的分工（源码级）

> 来源：be-catalog-agent 的 T16 身份接线（`AgentService.java`，代码已写好、测试全绿）。
> **按方法名定位，不按行号** —— 那个文件还在改。

**读类端点**（`detail` / `copy` / `favorite-toggle` / `suggested-questions`）走
`AgentService.requireVisibleAgent(id)` → 不可见就抛 **`20029 AGENT_NOT_FOUND`**。

> ⚠️ **「不是你的」和「不存在」回同一个码 —— 刻意不泄露该 ID 是否存在。**
> 读类端点一旦对「别人的智能体」回 403，等于泄露别人的资产清单。

可见性规则（`visibleToCurrentUser(AiAgentDO row)`）：

| 条件 | 可见 |
|---|---|
| `is_builtin = true`（内置智能体） | ✅ 谁都能看 |
| `creator_user_id` == 当前用户 | ✅ |
| `creator_user_id IS NULL` 且非内置（**历史无主行**） | ❌ **对谁都不可见** |
| `creator_user_id` 是别人 | ❌ |

⚠️ **catalog 没有 admin 概念** ——「只有 admin 可见」那条**待角色体系补齐**，现在不成立。

**写类端点**（`update` / `delete` / `toggle`）走 `requireOwner(row)` →
`AuthContext.requireOwner(row.getCreatorUserId())` → 非创建者抛
**`20097 AUTH_PERMISSION_DENIED`（403）**。

> ✅ **同一个「别人的智能体」：读 = `20029`（不泄露存在性），写 = `20097`（明确越权）。**
> 这条分工是我裁决的用码边界的具体落点（§6.1 第 3 条）。

`20029` 另有两个**与归属无关**的来源：
- `requireAgent(id)`：`id == null` / 行不存在 / 已软删（`deleted = true`）
- `create()` / `copy()` 插入后按 code 反查主键查不到（**写完读不回来**的兜底）

**无 token**：13 个 agent 端点全部 **401 + `20090 AUTH_REQUIRED`**
—— `AuthContext.requireUserId()` 没 principal 就抛（**鉴权已无 shadow/enforced 开关，一律强制**）
（口径见 `docs/api/AUTH-WIRING-GUIDE.md` §0.1）。

### 6.3 已分配的 20090-20099（be-auth，本轮新增）

| 码 | 名称 | HTTP | 语义 |
|---|---|---|---|
| `20090` | `AUTH_REQUIRED` | 401 | 没带 token / token 缺失 |
| `20091` | `AUTH_TOKEN_INVALID` | 401 | token 解析失败、签名不对、已过期 |
| `20092` | `AUTH_LOGIN_FAILED` | 401 | 用户名或密码错 |
| `20093` | `AUTH_ACCOUNT_DISABLED` | 403 | 账号被停用 / 锁定 |
| `20094` | `AUTH_PASSWORD_MUST_CHANGE` | 403 | 初始密码未改，除改密接口外一律拒绝 |
| `20095` | `AUTH_OLD_PASSWORD_WRONG` | 400 | 改密时旧密码不对 |
| `20096` | `AUTH_PASSWORD_INVALID` | 400 | 新密码不满足规则 |
| `20097` | `AUTH_PERMISSION_DENIED` | 403 | 身份层越权（跨用户；只给 `AuthContext.requireOwner` 用） |
| `20098` | `AUTH_TOO_MANY_ATTEMPTS` | 429 | 登录防爆破：窗口内失败达 `smartqa.auth.login.max-attempts`（默认 5）次就锁 `lock-duration`（默认 15 分钟），锁定期间不管密码对不对一律 429 |
| `20099` | `AUTH_SERVICE_UNAVAILABLE` | 503 | 鉴权依赖（Redis）不可用时 **fail-closed 拒绝**：吊销记录查不了 / 登录失败次数记不了都回 503。⚠️ **无模式开关，一律 fail-closed**（`eca41f8` 删掉了 shadow 的「降级放行」；抛点在 `AuthService:155/206`、`LoginAttemptGuard:133/144`） |

---

## 7. 发现的额外问题（本轮扫描出来的，需要单独处理）

### 7.1 ⚠️ 网关路由顺序已经踩过坑，注释里记着但没沉淀成机制

`application.yml` 第 86-93 行记录了实测事故：`/chat/**` 挂在 chat 和 memory 两个服务上，
`/chat/completion`（chat）被宽泛的 `/chat/**`（memory）抢走 → 404 "No static resource chat/completion."。

**统一到 `/v1` 之后这个风险从 1 处变成 3 处**（`/v1/chats/**`、`/v1/customer-services/**` 不跨服务但 `/customer-service/**` 别名跨服务、`/v1/files/**` 不跨服务）。
**建议**：写一个 ArchUnit / 反射测试，断言「同一 domain 的路径不允许跨两个 Controller 类 + 跨两个模块」，
或者至少在网关 yml 里维护一张「跨服务 domain 清单」，CI 检查每条都在前面有更具体的 route。
**本轮不做**（网关只做配置级验证），但要记进 T26 的定稿检查项。

### 7.2 ⚠️ `/v1/chats/{uuid}` 会吃掉字面量路径（**必须处理，不是建议**）

见 §3.3 的说明。`ChatSessionController` 的 `GET|DELETE /v1/chats/{uuid}` 与
`ChatCompletionController` 的 `POST /v1/chats/completion`、`ChatListController` 的 `POST /v1/chats/list`、
`NewChatController` 的 `POST /v1/chats/new` 落在**同一个 domain**。

- **POST 侧今天不冲突**（`/v1/chats/{uuid}` 只注册了 GET 和 DELETE）。
- **GET / DELETE 侧会冲突**：`GET /v1/chats/completion` 会被 memory 的 `{uuid}` 吃掉（返回 404 或错数据），而不是被网关路由到 chat。
- ✅ **已修**：`ChatSessionController` 加了 `UUID_REGEX`（`:52`）并用在 `:146` / `:158`。
  **残留问题**：`POST /v1/chats/delete` 的 `DeleteChatReqVO.uuid` 仍只有 `@NotBlank`、不校验格式 ——
  两条删除路径约束不一致，见 §3.2 ②。

### 7.3 🔴 **P0 安全问题：`/admin/**` 完全裸奔**

`AdminController`（memory）的类注释自己写着：

> 「生产环境务必加认证（Spring Security + API key 之类），这里因为是本地 dev 演示，先开放着。」

但**网关把 `/admin/**` 公开路由到了 memory**（`memory-chats` 那条 route），而当前**没有任何鉴权层**。
也就是说，任何能访问网关 8080 的人都能：

| 端点 | 能干什么 |
|---|---|
| `GET /admin/chats` | 列出 Cassandra 里所有会话分区 |
| `DELETE /admin/chats` | **删掉全部会话** |
| `DELETE /admin/chats/{chatId}` | 删掉任意一个会话的全部消息 |
| `GET /admin/chats/{chatId}/memory` | 看任意会话的记忆窗口（模型实际吃进去的上下文） |
| `POST /admin/chats/migrate-from-files` | 触发一次性数据迁移 |

**这是本轮扫描发现的最高优先级问题。**

✅ **已裁决（team-lead，2026-12-06）：采纳方案 1 —— 网关直接 403。**
`/admin/**`、`/api/admin/**`、`/v1/admins/**`、`/api/v1/admins/**` 全部从公开路由摘掉，
和 `/internal/**` 一样处理（网关硬约束 **G4**）。**运维需要时直连 memory 8085。**

- **`AdminController` 代码保留不删** —— 直连仍可用，只是不再走公网入口。
- **零影响已核实**：前端全仓**零调用** `/admin`（只有组织角色注释里的 "admin" 字样），后端也只有文档引用。
- **这是行为变更**，已登记为 §5.4 的 **I5**。
- 网关侧实现：`block-admin` route（`uri: no://op` + `SetStatus=403`），**紧跟 `block-internal`**。
  离线校验脚本 `tools/docgen/_verify_gateway_routes.py` 会断言：
  ① `block-admin` 存在且排在第 2 位；② 任何业务 route 都不再公开匹配 `/admin*` 或 `/v1/admins*`；
  ③ `/admin/chats`、`/v1/admins/chats` 等新旧路径都命中 `block-admin`。

### 7.4 ⚠️ `ControllerPathTests` 是个**永远通过的空测试**

`smartqa-chat/src/test/java/com/smartqa/chat/controller/ControllerPathTests.java` 声称检查
「没有哪个接口挂着多个路径」，但它扫的包是：

```java
private static final String BASE_PACKAGE = "com.smartqa.service";
```

**全仓没有 `com.smartqa.service` 这个包** —— 实际包名是 `com.smartqa.chat` / `com.smartqa.catalog` /
`com.smartqa.memory` / `com.smartqa.knowledge` / `com.smartqa.media` / `com.smartqa.retrieval`。
`findCandidateComponents` 扫不到任何类 → `offenders` 永远为空 → **断言永远通过**。

**这是典型的「假绿测试」**：它给人「路径规矩有人守着」的错觉，实际什么都没检查。
本轮 46 个 Controller 全部要改路径，正是这个测试该起作用的时候。

**建议**（不在我的独占范围，交给 team-lead 派活）：
- 把 `BASE_PACKAGE` 改成 `com.smartqa`（或逐模块扫描）；
- **或者**把这条规则改成 ArchUnit 断言放进 `smartqa-integration-tests`，这样能跨模块扫。

### 7.5 ⚠️ `StructuredOutputController` 的 4 个端点看起来是演示代码

`/v8/ai/actor/films`、`/v8/ai/language-info`、`/v8/ai/city-list`、`/v8/ai/book-info` ——
「演员的电影」「语言信息」「城市列表」「书籍信息」，和 SmartQA 的业务（智能问答平台）没有任何关系，
是 Spring AI 结构化输出的官方示例照抄。任务 #10（知识库/媒体/检索：死端点盘点）里应该确认有没有前端在用，
**没有就删**。本轮按 R7「不删任何端点」保留，映射到 `/v1/structured-outputs/**`。

### 7.6 ✅ 两个模型 Controller 已批准收敛为单类（原「共用 base」结论作废）

`ModelCatalogController`（`GET /v1/models` 清单）与 `ToolboxModelController`
（`POST /v1/models/create|update|delete`、`POST /v1/models/credential/*`）
映射的是**同一张表 `t_ai_model`**（`AiModelDO.java:25` / `ToolboxModelDO.java:27`）——
本来就是一份数据的读写两半，分两个类只是历史遗留。**已批准收敛为单个 Controller 类**，
统一挂 `/v1/models`。

- **过渡期（收敛前）两个类共存也安全**：方法路径不重叠（`GET /v1/models` vs `POST /v1/models/create` 等），
  Spring 能正常启动。**但不要把「共享 base」当长期结论** —— 收敛后这个问题不存在。
- 收敛由 be-catalog-toolbox 在任务 #5 里做。

### 7.8 ✅ `GET /internal/catalog/agents/{id}` —— **已由 `9258b8a` 补齐**（T16 身份接线）

> **状态**：~~端点没丢，是还没提交~~ → **已由 commit `9258b8a`（`feat(auth): catalog agent 身份改从 AuthContext 取`）落地**，HEAD 上已可核对。

**来龙去脉**：`InternalAgentController` 这个独立类**从来没进过任何 commit** ——
它只存在于 be-catalog-agent 的工作树里，后来按 team-lead 的要求
「挂在 `InternalCatalogController`（`/internal/catalog`），写法跟现有的 `/internal/catalog/models` 完全一致」
**挪进了 `InternalCatalogController`**，独立类删掉。

**落地后的形态**（`InternalCatalogController.java`）：

```java
@RestController
@RequestMapping("/internal/catalog")     // 和 /models 同一个 base、同一个类
public class InternalCatalogController {
    @GetMapping("/models")      public CatalogModelsResponse models() { … }

    @GetMapping("/agents/{id}")                      // 新增
    public AgentDetailVO agent(@PathVariable("id") Long id) {
        return agentService.detailForInternal(id);
    }
}
```

**完整路径 = `GET /internal/catalog/agents/{id}`**，与 chat 侧
`HttpAgentConfigClient.java:73` 调的 `base + "/internal/catalog/agents/" + agentId` 一致。

**不做归属校验** ✅ —— `AgentService.detailForInternal(id)` 是**独立于公网 `detail()` 的第二条路**：
只按 id 查、返回 `AgentDetailVO`，**不查「这个用户能不能用这个智能体」**。
代码注释写明了原因：「服务间调用没有用户 token，真正的『能不能用』要由调用方（chat）在有身份的那一侧判断」。
公网侧 `detail()` 仍然走可见性校验（读类端点对「不是你的」回 20029，见 §6.2）。

**⚠️ 排查要点：现在调它是真 404，不是 403。**
chat 侧的 `base` 是 `resolver.resolve("smartqa-catalog", fallbackUrl)` 拿到的**实例直连地址**，
**不走网关** —— 所以不会被网关的 `block-internal`（`Path=/internal/**`）403 挡。
（早先我误判成 403，已更正。）

**当前影响可控**：be-chat-core 的 `AgentConfigClient` 找不到端点 → `Optional.empty()`
→ 退化成「与现在完全一致」的行为，**不会 500**。T16 落地 + 重建 catalog 后才真生效。

**已核对（HEAD，源码级）**：

```bash
# 1) 端点在 HEAD 里
git show HEAD:.../InternalCatalogController.java | grep -n "agents/{id}"
  → 64:    @GetMapping("/agents/{id}")        # base = /internal/catalog

# 2) 不做归属校验 —— 走 requireAgent（只判存在），不是 requireVisibleAgent
git show HEAD:.../AgentService.java | grep -n -A5 "detailForInternal"
  → 408:  public AgentDetailVO detailForInternal(Long id) {
  → 409:      return toDetail(requireAgent(id));      // ← 只按 id 查，无可见性校验
  → 410:  }

# 3) 读类端点的可见性判定（§6.2 写的就是这个）
git show HEAD:.../AgentService.java | grep -n -A8 "private boolean visibleToCurrentUser"
  → 741:  if (Boolean.TRUE.equals(row.getIsBuiltin())) return true;
  → 745:  // ⚠️ creator 为 null = 历史无主行(既不是我建的,也不是内置的)—— 对谁都不可见
  → 746:  return creator != null && creator.equals(currentUser.id());
```

✅ 三条全部与 §6.2 / 本节描述一致。

**落地后已做的**：
- §3.0.1 内部端点 **6 → 7**（`/internal/catalog` 从 1 条变 2 条）、对外 **232 → 231**；
- `docs/api/_controller-inventory.md` 已重跑（41 类 / 238 端点）。

### 7.7 ⚠️ `SettingsController` 的「根路径与子路径共存」要保留

`GET /v1/settings`（根）和 `POST /v1/settings/update`、`GET /v1/settings/assistant` 等子路径共存。
`GET /v1/settings` 走**精确路径**匹配，不会被 `/v1/settings/**` 抢走 —— 但网关别名要写**两条**
（`/v13/settings` 和 `/v13/settings/**`），不能只写通配。

---

## 8. 死端点盘点（只标注，本轮不删）

按任务书「不删任何端点」，本轮只做标注，删除另立任务。已确认的候选：

| 端点 | 疑似死因 | 待确认 |
|---|---|---|
| `/v8/ai/actor/films`、`/language-info`、`/city-list`、`/book-info` | Spring AI 官方示例照抄，与业务无关（§7.5） | 前端 `grep` + 网关日志一个周期 |
| `/v4/ai/**`（`ManualMemoryController` 全部 5 条） | 「手写聊天记忆」，与 `/v2/ai/**` 的会话记忆功能重叠 | 前端是否在用 |
| `/ai/**`（`ChatController` 2 条） | 「ChatModel 直连」，可能是早期调试端点 | 前端是否在用 |
| `/mcp/ai/**`（`McpChatClientController` 2 条） | 「MCP 工具」，功能已由 `/v13/toolbox/mcp-service` 覆盖？ | 需 be-chat-core 确认 |
| `/v13/toolbox/browser/status` | 只有 1 个 GET，前端注释说「角标计数接浏览器状态」 | 确认前端接没接 |

**盘点方法**（qa 可执行）：网关开 `org.springframework.cloud.gateway: DEBUG` 观察一个周期，
零命中的端点进候选；再和前端 `src/api/**` 的实际调用对一遍。

---

## 9. 注释清理规则

**背景**：仓库里注释密度极高，且**存在过时注释**（描述的是已经不成立的代码状态）。
本轮任务书明确要求「过时注释不要信、长注释按重要程度删或简化」。

### 9.1 铁律：注释必须和它注释的代码在同一处、同时改

> **改代码时，同一个 commit 里把它的注释一起改对。**
> 发现过时注释：**要么修，要么删** —— 不许留着。
> **不许**在注释里写「以前是 X，现在改成 Y」然后不删 X 的描述（那是 commit message 的活，不是注释的活）。

### 9.2 保留（这些是资产，不是噪音）

| 类型 | 判据 | 例子 |
|---|---|---|
| **踩坑记录** | 说明了「为什么不能那样写」+ 有具体后果 | 「`RewritePath` 写成老版本的 `spring.cloud.gateway.routes` 在 5.x 里不生效 —— 路由全不加载，所有请求都变成 404 "No static resource"」 |
| **非显然的约束** | 从代码本身读不出来的外部约束 | 「cron 一律 6 段（秒起），`@daily` 不支持 —— 与 WeKnora 的 5 段不兼容」 |
| **业务口径** | 产品决策，代码里看不出来 | 「根目录 = 空串（不是 `/`），`NULL` ≡ 根目录」 |
| **数据/迁移风险** | 会静默丢数据的语义 | 「`config` 是**深合并**，不是整体替换 —— 浅合并会把 `useSsl` 之类的一并丢掉」 |
| **跨模块契约** | 别的模块依赖的行为 | 「`nextCursor` 为 `0` 表示没有更老的行」 |

**统一格式**（沿用仓库现有风格，别发明新的）：
- 警示用 `⚠️` 开头；
- 关键结论用 `**加粗**`；
- 引用具体位置用 `{@link}` / 反引号路径 + 行号。

### 9.3 删除（这些是噪音）

| 类型 | 判据 | 处理 |
|---|---|---|
| **复述代码** | 注释说的和代码写的是同一件事 | 删。`/** 获取列表 */ public List<X> list()` 这种直接删 |
| **过时描述** | 描述的状态已经不成立 | **删或改**。例：网关 yml 里「2026-12-06 契约冻结新增的 5 条 route」「memory-chats 已经收窄成 `/v13/chats/**`」—— 路径统一后这些历史决策记录**全部失效**，改写成「路由顺序为什么这样排」的几行说明 |
| **变更流水账** | 「以前是 A，后来改成 B，现在是 C」 | 删（git log 里有）。保留**最终状态的约束**，不保留演变过程 |
| **空泛的架构宣言** | 「本模块遵循高内聚低耦合」「为了可维护性」 | 删 |
| **和代码不一致的 TODO** | 「TODO: 待实现」但已经实现了 | 删 |
| **重复的段归属说明** | 同一个码段归属在 3 个文件里各写一遍 | 留一处（`ResponseCodeEnum`），其余指向它 |

### 9.4 简化（保留信息，压掉字数）

长注释按这个顺序砍：

1. **先砍演变过程**：只留「现在是什么」+「为什么不能改」。
2. **再砍举例**：一个例子够了，别举三个。
3. **再砍排比**：「既不读也不写」「列表展示不了、编辑回填不了」这类同义反复合并成一句。
4. **最后砍寒暄**：「请注意」「需要特别说明的是」「值得注意的是」全删。

**目标**：单个方法 / 字段的注释**不超过 5 行**；超过就说明里面混了不该在注释里的东西
（演变过程该去 commit message，业务背景该去 `docs/`）。

**例外**：§9.2 里「踩坑记录」和「数据/迁移风险」两类允许长，因为它们的信息密度确实高 —— 但也要按上面 4 步砍过一遍。

### 9.5 各模块的注释清理 checklist

改路径时顺手做，不用单独开任务：

- [ ] 类级 javadoc 里写的**旧路径**（`@RequestMapping("/v13/agent")` 之类）全部更新成新路径
- [ ] 方法级 javadoc / `@Operation(description)` 里出现的**旧路径**全部更新
- [ ] 注释里「这个端点在网关的哪条 route」的描述按新网关表更新
- [ ] 删掉所有「以前是 X 现在是 Y」的演变记录
- [ ] 删掉所有复述代码的注释
- [ ] 长注释按 §9.4 四步砍一遍
- [ ] **注释里提到的行为如果和代码不一致，以代码为准改注释**（不要反过来）

---

## 10. 各模块名下的 Controller（**现状**）

> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 生成**（Controller 清单来自源码，任务号手工维护）。
>
> 路径统一**已落地**，本节不再是「谁要做什么」的动作清单，而是**交接与复验用的归属表**：
> T26 定稿时按这张表逐个核对各模块实际交付的 base 与端点数。
>
> ⚠️ **原「动作清单」里列的 8 个 Controller 已不存在**（路径统一过程中被合并/拆分）：
> `AiCustomerServiceController` → 拆成 `KnowledgeBaseController` + `KnowledgeFileController`；
> `NewChatController` / `ChatListController` / `ChatDeleteController` / `ChatMessageController` /
> `ChatTurnController` / `ChatSummaryController` → 收敛进 `ChatSessionController`；
> `ModelCatalogController` → 收敛进 `ToolboxModelController`。
> **以本表为准**，别再照旧清单找那些类。

| 模块 | 负责 | 任务 | Controller | base | 端点 |
|---|---|---|---|---|---|
| `smartqa-auth` | be-auth | #2 / #24 | `AuthController` | `/v1/auth` | 4 |
| `smartqa-catalog` | be-catalog-agent / be-catalog-toolbox | #4 / #5 / #17 / #18 | `InternalCatalogController` | `/internal/catalog` | 2 |
|  |  |  | `AgentController` | `/v1/agents` | 13 |
|  |  |  | `ToolboxBrowserController` | `/v1/browsers` | 1 |
|  |  |  | `ToolboxEngineController` | `/v1/engines` | 38 |
|  |  |  | `ToolboxMcpServiceController` | `/v1/mcp-services` | 9 |
|  |  |  | `ToolboxModelController` | `/v1/models` | 6 |
|  |  |  | `PromptTemplateController` | `/v1/prompt-templates` | 4 |
|  |  |  | `PromptController` | `/v1/prompts` | 4 |
|  |  |  | `ToolboxSkillController` | `/v1/skills` | 7 |
|  |  |  | `ToolboxToolsController` | `/v1/tools` | 3 |
| `smartqa-chat` | be-chat-core / be-chat-auto | #8 / #9 / #21 / #22 | `ArtifactController` | `/v1/artifacts` | 5 |
|  |  |  | `AutomationController` | `/v1/automations` | 15 |
|  |  |  | `ChatClientController` | `/v1/chat` | 5 |
|  |  |  | `ChatCompletionController` | `/v1/chat` | 1 |
|  |  |  | `ChatController` | `/v1/chat-models` | 2 |
|  |  |  | `CustomerChatController` | `/v1/customer-services` | 2 |
|  |  |  | `ManualMemoryController` | `/v1/manual-memories` | 5 |
|  |  |  | `McpChatClientController` | `/v1/mcp-chats` | 2 |
|  |  |  | `NotificationController` | `/v1/notifications` | 3 |
|  |  |  | `StructuredOutputController` | `/v1/structured-outputs` | 4 |
| `smartqa-knowledge` | be-knowledge | #10 / #23 | `KnowledgeFileController` | `/v1/files` | 11 |
|  |  |  | `PreviewController` | `/v1/files` | 2 |
|  |  |  | `FolderController` | `/v1/folders` | 5 |
|  |  |  | `KnowledgeBaseController` | `/v1/knowledge-bases` | 6 |
|  |  |  | `RuntimeController` | `/v1/queues` | 4 |
| `smartqa-media` | be-knowledge（T10 一并负责） | #10 / #23 | `Text2AudioController` | `/v1/audios` | 4 |
|  |  |  | `Text2ImgController` | `/v1/images` | 3 |
|  |  |  | `MultimodalController` | `/v1/multimodal-chats` | 3 |
|  |  |  | `SpeechController` | `/v1/speeches` | 1 |
|  |  |  | `Text2VideoController` | `/v1/videos` | 5 |
| `smartqa-memory` | be-memory-org / be-memory-chat | #6 / #7 / #19 / #20 | `InternalMemoryController` | `/internal/memory` | 2 |
|  |  |  | `AdminController` | `/v1/admins` | 5 |
|  |  |  | `ApiKeyController` | `/v1/api-keys` | 4 |
|  |  |  | `AuditLogController` | `/v1/audit-logs` | 1 |
|  |  |  | `ChatSessionController` | `/v1/chats` | 8 |
|  |  |  | `MemberController` | `/v1/members` | 5 |
|  |  |  | `OrganizationController` | `/v1/organizations` | 22 |
|  |  |  | `SettingsController` | `/v1/settings` | 7 |
|  |  |  | `TenantController` | `/v1/tenants` | 2 |
| `smartqa-retrieval` | （本轮不动） | — | `RetrievalController` | `/internal/retrieval` | 3 |

**合计**：41 个 Controller / 238 个端点（对外 231 + 内部 7）。


## 11. 验收口径

改完之后，下面这些必须全部成立（qa 负责实测）：

1. **41 个 Controller 的新路径全部可达**（口径见 §3.0：41 类 / 238 端点 = 对外 231 + 内部 7）（走网关 `http://127.0.0.1:8080/api<新路径>`）；
2. **§4.3 的每一条旧路径别名仍然可达**，且响应与新路径**逐字节一致**（除 `path` 字段）；
   （`/v1/auth/**` 无旧路径，不需要别名）
3. **三条网关语义成立**：路由顺序 = 匹配顺序（G1）、`/api` 前缀剥离（G2）、`/internal/**` 403（G3）；
4. **身份 header 被剥离**：带 `X-User-Id: 999` 请求网关，后端 `AuthContext` 里**不是** 999；
5. **不带 JWT 的对外请求一律 401 + `20090`**，没有「缺省用户兜底成功」的路径；
6. **错误码没有新增到别人的段里**（`ResponseCodeEnum` 的段归属注释与 §6 一致）；
7. **注释里没有残留的旧路径** —— ⚠️ **不只清 Controller，VO / service 的 javadoc 也要一起清**。
   be-catalog-toolbox 实测：catalog 一个模块就命中 **54 处**，其中约 20 个 VO 文件 + 2 个 service 文件的
   javadoc 写着旧路径（如 `ModelInfoVO.java:11` 写「密钥走凭据子资源（`/v13/models/credential/update`）」、
   `EngineConfigVO.java:14`、`McpServiceVO.java:11,15`、`ToolboxModelAdminService.java:21`）。
   自查命令：
   ```bash
   grep -rn "/v13/\|/v2/ai\|/v3/ai\|/v4/ai\|/v7/ai\|/v8/ai\|/v9/ai\|/v10/ai\|/v11/ai\|/v12/ai\|/customer-service\|/mcp/ai" \
     --include=*.java smartqa-*/src/main
   ```
   改完后应该只剩 `/internal/**` 和 `/v1/**`（`/admin`、`/chat/`、`/ai` 这三个词太短容易误伤，
   要人工看命中项）。

## 12. 部署事实：服务 / 端口 / domain

> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 从 `deploy/start-all.sh` 生成**。
> **端口的真源是启动参数，不是各模块 yml 的默认值** —— 两者已经不一致，见下表「yml 默认」列。

### 12.1 端口总表

| 服务 | 启动端口（start-all.sh） | yml 默认 | 一致? | 对外 domain |
|---|---|---|---|---|
| `smartqa-gateway` | `8080` | — | — | （不对外） |
| `smartqa-auth` | `8088` | `8088` | ✅ | `auth` |
| `smartqa-chat` | `8082` | `8082` | ✅ | `artifacts`、`automations`、`chat`、`chat-models`、`customer-services`、`manual-memories`、`mcp-chats`、`notifications`、`structured-outputs` |
| `smartqa-retrieval` | `8083` | `8083` | ✅ | （不对外） |
| `smartqa-knowledge` | `8084` | `8084` | ✅ | `files`、`folders`、`knowledge-bases`、`queues` |
| `smartqa-memory` | `8085` | `8085` | ✅ | `admins`、`api-keys`、`audit-logs`、`chats`、`members`、`organizations`、`settings`、`tenants` |
| `smartqa-catalog` | `8086` | `8086` | ✅ | `agents`、`browsers`、`engines`、`mcp-services`、`models`、`prompt-templates`、`prompts`、`skills`、`tools` |
| `smartqa-media` | `8089` | `8087` | ❌ **不一致** | `audios`、`images`、`multimodal-chats`、`speeches`、`videos` |
| `smartqa-knowledge-worker` | `8087` | — | — | （不对外，消费 RocketMQ） |

**读表须知**

- `smartqa-auth` 已纳入 `start-all.sh` 与 `docker-compose.services.yml`（本轮补的，见 §12.2 ③）。
- `smartqa-media` 是**唯一 yml 默认值与实际启动端口不一致**的服务（yml `8087` / 实际 `8089`）。
- 网关自己不对外暴露 domain（它是入口），knowledge-worker 也不对外。

### 12.2 ⚠️ 三个必须知道的运维坑

#### ① **8087 是 knowledge-worker，不是 media**

`smartqa-media/src/main/resources/application.yml` 的默认值写的是 `8087`，
但 `start-all.sh` 实际把 media 起在 **8089**，8087 给了 knowledge-worker
（同一个 `smartqa-knowledge` jar 换主类 + `--app.knowledge.role=worker` +
`--spring.application.name=smartqa-knowledge-worker`）。

**照 yml 默认值去连 8087 会连到 worker 上** —— 排查时先看这张表，别看 yml。

#### ② **worker 必须用独立日志文件**

worker（8087）和 knowledge（8084）是**同一个 jar 的两个进程**。
**共用日志文件时，Windows 下第二个进程打不开（文件被占用）→ worker 静默起不来**，
表现为 `ECONNREFUSED` 且日志里什么都没有。

`start-all.sh` 现在写的是 `> "$LOG_DIR/knowledge-worker.log"`（独立文件）—— **别把它改回共享**。

#### ③ ✅ `start-all.sh` / compose 曾漏掉 auth（8088）—— **本轮已修**，见 §13.6

**修之前**（T24 实测踩出来的）：`SERVICES` 数组里**没有** `smartqa-auth`，
`stop_all()` 和末尾自检的端口循环也**不含 8088**。
也就是说 `bash start-all.sh` **不会启动 auth**、`bash start-all.sh stop` **不会停 auth**、
自检也**不会检查 auth**。而网关有 `/v1/auth/** → lb://smartqa-auth` 的路由 ——
auth 没起时，登录请求会得到 503（`lb://` 找不到实例），**不是 401**，且自检「看起来全绿」。

**现在**：`SERVICES` 里有 `smartqa-auth 8088 256m`，两个端口循环都含 `8088`；
`docker-compose.services.yml` 也加了 `auth` service（`gateway.depends_on` 同步加了）。
密钥不进脚本 —— `SMARTQA_AUTH_JWT_SECRET` 由调用方注入，compose 里用 `${SMARTQA_AUTH_JWT_SECRET:?...}`，
没设就**启动失败**，不会静默用空密钥。

⚠️ **验证范围要说准**：`start-all.sh` 与 `docker-compose.services.yml` **仍未实跑验证** ——
qa 复验时用的是另一条路径 `tools/qa/services.ps1`（那个脚本原本也只列了 8 个服务、缺 auth，
是 qa 自己补的）。**但 8088 本身已实测能起来并正常服务**（2026-12-10 qa 实测：
9/9 healthy、登录 200、enforced 生效、无 token `POST /v1/members/list` → 401/20090）。
也就是说：**auth 这条修对了，只是没经由 start-all.sh 这条路验证**。

#### ④ 🔴 **WMI 起的进程共用控制台 → 一次 Ctrl+C 全灭**（qa 2026-12-10 实测踩到）

**现象**：9 个 JVM 被**一次**控制台 Ctrl+C 全部带走（8 个 `t24.err` 末行都是 `^C`）。

**成因**：用 WMI `Win32_Process.Create` + `cmd /c ... java ...` 起进程时，
所有子进程**落在同一个控制台**里 —— 控制台收到 Ctrl+C 会广播给所有附属进程。

**诊断特征**：`logs/*.err` **末行是 `^C`**。
这能把它和另外两种死法区分开：

| 死法 | `*.err` 末行 |
|---|---|
| **Ctrl+C 带走** | 裸 `^C`，**没有堆栈** |
| 崩溃（OOM / 启动失败） | 有 Java 堆栈 / `Exception` |
| 被 `Stop-Process` 杀 | **不留 `^C`**，日志直接截断 |

**修法**：每服务一个独立控制台 —— `cmd /c start "name" cmd /c "..."`。
⚠️ **`start` 不带 `/b` 才是新控制台**；带了 `/b` 还是落在当前控制台，等于没改。

**⚠️ 同一个坑的另一种失败方式（更隐蔽）**：
直接写 `cmd /c start $name $launcher` 时，**PowerShell 会把标题的引号吃掉**，
`start` 于是把 `gateway` 当成**文件名**去执行，报 `The system cannot find the file gateway.`
—— **9 个服务一个都没起来，但脚本照样打印了 "launched"，看着像成功**。
qa 改成**先写一个 dispatcher `.cmd` 文件**（里面是带引号的 `start "gateway" "..."`）再执行才正常。

> **这类坑的共同点**：命令行引号 / 控制台语义写错时，**失败方式都很安静** ——
> 要么「一个都没起但报成功」，要么「起了一大堆但一按 Ctrl+C 全灭」。
> 判断「真的起来了吗」只看 healthy 计数，**别信脚本自己的 `launched` 输出**。




## 13. #25 复验确认的契约行为（qa 实测 + arch-api 逐条核实）

> 来源：qa 的 #25 最终复验（跑 `dfbbe8f` 的包，9 个 JVM，enforced）。
> 每条都**回到源码核实过**，不是照抄报告。核实失败的会标出来。

### 13.1 端点快照 diff（463 条：新路径 + 旧别名）

```
same 12 | auth-change 443 | OTHER 1 | 5xx 0 | 404 0 | BYPASS 0 | onlyInNew 0 | onlyInOld 0
```

| 分类 | 条数 | 含义 |
|---|---|---|
| `auth-change` | 443 | 200 → `401/20090`。按 module/controller 分组后**范围正好等于已接线域** —— 没有漏接的模块，也没有误伤无鉴权端点 |
| `same` | 12 | 6 个 `/internal/**` + 6 个 `/admin/**`，都是 403 |
| `OTHER` | 1 | `POST /v1/auth/login` 503 → 400(10001) —— **auth 服务起来了，是改善不是回归** |
| `5xx` / `404` / `BYPASS` | **0 / 0 / 0** | 硬门禁全绿：`/internal/**` 仍 403、`/v1/**` 无 404、**无任何旧 401/403 变 2xx** |

### 13.2 `POST /v1/members/update-role` 校验的是**操作者**，不是目标

`MemberService.java:134-137`：

```java
public boolean updateRole(MemberRoleReqVO req) {
    String operator = AuthContext.requireUserId();
    Long tenantId = tenantService.resolveCurrentTenantId(req.getTenantId());
    tenantService.requireTenantAdmin(tenantId, operator);   // ← 操作者
    ...
```

**所以 viewer 改自己的角色也会被 `20069 ORG_PERMISSION_DENIED` 挡掉**（自我提权实测被拒）。
这是有意的：**先判「你有没有资格改」，再判「改的是谁」**。

⚠️ 与之相关的三条码分工（别混）：
- `20069 ORG_PERMISSION_DENIED` = 不是该空间 admin（**操作者**不够格）
- `20065 ORG_MEMBER_NOT_FOUND` = 目标成员不在这个空间（**目标**不存在）
- `20067 ORG_MEMBER_LAST_OWNER` = 会把最后一个 admin 降级 / 移除（`guardNotLastAdmin`）

### 13.3 CORS：**只有 chat 服务有，网关和 common 零 CORS 代码**

| 服务 | 有 `CorsConfig`？ |
|---|---|
| `smartqa-chat` | ✅ 唯一（读 `app.cors`） |
| catalog / knowledge / knowledge-worker / media | ❌ 无 |
| **网关 / common** | ❌ **零 CORS 代码** |

- 直连这 4 个服务发预检：返回 **200 但不带 `Access-Control-Allow-Origin`** —— **这是预期，不是缺陷**。
- ⚠️ **别在文档里写「跨域由网关负责」** —— 仓库里没有这个依据（网关和 common 都搜不到 CORS 代码）。
- ⚠️ **预检放行是条件性的**：`CorsUtils.isPreFlightRequest` 要求 **Origin + Access-Control-Request-Method 两个头都在**；
  **裸 OPTIONS 仍然走鉴权闸门**（实测 401/20090）。

### 13.4 设置分区：**21 个**，不是 13 个

> ⚠️ **口径修正**（arch-api 从 `src/views/settings/settingsConfig.ts` 逐个数出来的，不是转述）：

| 分类 | 数量 | 是哪些 |
|---|---|---|
| **渲染真实后端数据** | **18** | assistant、mymemory、tenant、members、models、tools、roles、voice、ollama、vectorstore、parser、storage、sandbox、websearch、system、runtime-queues、platform-api-keys、system-audit-log |
| **localStorage-only（设计如此）** | **2** | `常规设置`（`GeneralSettings.vue`）、`默认对话设置`（`DefaultSettings.vue`） |
| **显式「未接入」占位** | **1** | `发布集成`（`integrations`，`disabled: true`，reason：「后端暂无发布集成（Webhook / 第三方渠道）接口。」） |
| **合计** | **21** | `ENABLED_SETTINGS_SECTIONS` 有 **20** 项 + 1 个 disabled |

⚠️ **那 2 个 localStorage-only 不是缺陷，是设计如此** —— 别当成「后端漏了」去补。
它们是**用户本机偏好**（默认模型、对话参数之类），本来就不该跨设备同步。
`/v1/settings`（`SettingsController`，7 个端点）覆盖的是助手偏好 / 记忆配置 / 空间设置，
**不含**这两个分区 —— 这是有意的边界。

⚠️ **`发布集成` 是唯一真正的能力缺口**，且前端已经用 `disabled + reason` 显式标注了，
不是「悄悄不工作」。要补另立任务。

### 13.5 产物库目前**没有写入方**

`t_ai_artifact` **0 行**，`POST /v1/artifacts/list` 返回 `total: 0`。
与「`register()` 无生产调用方」一致 —— **契约上这是个还没有写入方的端点**。
读侧（`/list` `/download` `/content` `/categories`）行为正常，只是永远空。
（任务 #16「产物登记接线」本轮已关闭，理由正是前提不成立。）

### 13.6 ✅ 部署脚本缺口：**已修**（本轮补）

**原问题**（qa #25 发现）：auth 是本轮新建的服务，但两个部署脚本都没跟上。

| 文件 | 修之前 | 修之后 |
|---|---|---|
| `deploy/start-all.sh` | `SERVICES` 没有 auth；`stop_all()` 与自检循环是 `…8087 8089`，**不含 8088** | `SERVICES` 加 `smartqa-auth 8088 256m`；两个循环都加 `8088` |
| `deploy/docker-compose.services.yml` | 没有 auth | 新增 `auth` service（8088）；`gateway.depends_on` 加 `auth` |

**原后果**：8088 靠 be-auth 手工起；机器重启后不起 → `/v1/auth/**` 全部 **503
（`lb://` 找不到实例，不是 401）** → 登录不可用，而**自检不会报**（循环里没有 8088）。

**已修**（team-lead 放行）。**密钥绝不进脚本**：`SMARTQA_AUTH_JWT_SECRET` 由调用方注入，
compose 里用 `${SMARTQA_AUTH_JWT_SECRET:?...}` —— 没设就**启动失败**，不会静默用空密钥。

⚠️ **验证范围要说准**：`start-all.sh` 与 `docker-compose.services.yml` **仍未实跑验证** ——
qa 复验用的是另一条路径 `tools/qa/services.ps1`（那个脚本原本也只列了 8 个服务、缺 auth，是 qa 自己补的）。
**但 8088 本身已实测能起来并正常服务**（2026-12-10 qa 实测：9/9 healthy、登录 200、enforced 生效、
无 token `POST /v1/members/list` → 401/20090）。**auth 这条修对了，只是没经由 start-all.sh 验证。**

⚠️ 另见 §12.2 ④：qa 这次重启还踩到「WMI 起的进程共用控制台 → 一次 Ctrl+C 9 个全灭」，
诊断特征是 `logs/*.err` 末行 `^C`。

### 13.7 本轮**未做**项（照实记录，别当成已交付）

| # | 未做项 | 状态 | 说明 |
|---|---|---|---|
| ~~1~~ | ~~shadow 分支删除~~ | ✅ **已做（`eca41f8`）** | 删 `AuthMode` / `smartqa.auth.mode` / `AuthProperties.mode`；`JwtAuthFilter` 一律强制；密钥缺失或短于 32 字符**启动失败**；Redis 不可用一律 fail-closed。验证 `mvn -o clean test -pl smartqa-common,smartqa-auth -am` → common 118 / auth 23 全绿。⚠️ **回滚口径变了**：不能「改环境变量切回 shadow + 重启」—— **只能换回含 shadow 的上一个包**（`dfbbe8f` 及之前），而那是**降级到无鉴权**。线上没重启也不需要重启：enforced 下行为与删除后等价 |
| 2 | **终态 A：6 个 bigint `user_id` 列改 varchar** | ❌ 未做 | `t_ai_agent.creator_user_id` / `t_user_favorite.user_id` 已迁 varchar(64)（与 `t_user.id` 同型）；但 **chat 的 `t_ai_automation.owner_user_id` / `t_ai_notification.owner_user_id` 还是 bigint** —— 下一轮迁 |
| 3 | **产物登记接线（任务 #16）** | ❌ **本轮关闭** | 前提不成立：**`register()` 无生产调用方**，`t_ai_artifact` 0 行（§13.5）。不是没做完，是**没有写入方** |
| 4 | **`POST /v1/chats/delete` 的 uuid 格式校验** | ❌ 未做 | 与 `DELETE /v1/chats/{uuid}` 的 `UUID_REGEX` 约束不一致（§3.2 ②）。属 memory 会话域 |
| 5 | **`发布集成` 后端接口** | ❌ 未做 | 前端已显式标「未接入」（§13.4） |

⚠️ 第 3 条容易被误读成「任务没做完」—— **它是「前提不成立」**：
没有产物产出点，接了线也没有数据可登记。要恢复得先有写入方。

### 13.8 定稿声明

本文件在 **#25 最终复验全绿（7/7）** 后定稿：

- §3 / §10 / §12 由 `tools/docgen/_gen_unification_tables.py` 生成，**与源码和网关 yml 逐条核过**；
- §4.3 / §13 为手写，内容来自源码核实 + qa 实测；
- 三个校验脚本全绿：`tools/docgen/_verify_doc_consistency.py`、`tools/docgen/_verify_gateway_routes.py`、
  `tools/docgen/_scan_ctrl.py`（41 类 / 238 端点）。

**下轮改动前先重跑**：
```bash
python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py
python tools/docgen/_verify_doc_consistency.py && python tools/docgen/_verify_gateway_routes.py
```

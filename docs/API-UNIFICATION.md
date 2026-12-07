# API-UNIFICATION —— 后端接口路径统一规范

> **本文件是路径统一的唯一真相。** 各模块负责人按 §3 的映射表改自己的 `@RequestMapping`；
> 网关按 §3 + §4 改 `smartqa-gateway/src/main/resources/application.yml`；前端按 §3 改 `src/api/**`。
>
> **范围**：smartqa-service 全部 **47 个 Controller**（清单与扫描脚本见 §3.0）。
> **不改**：HTTP 动词语义、请求体 / 响应体字段、错误码、`/internal/**`。
>
> **生成时间**：2026-12-06 · **扫描脚本**：`docs/_scan_ctrl.py` → `docs/_controller-inventory.md`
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

## 3. 全量映射表（46 个 Controller，一个不漏）

### 3.0 清单来源

`docs/_scan_ctrl.py` 扫描 `smartqa-*/src/main/java/**/*Controller.java`（排除 `/src/test/`、
`@RestControllerAdvice`、`OpenApiConfig`，**并先剥掉注释** —— javadoc 里也会写
`@RequestMapping("/v13/settings")` 这类例子，不剥会被当成真端点），结果写入
`docs/_controller-inventory.md`。**实测 47 个**（46 个既有 + be-auth 新增的 `AuthController`）。重新扫描：

```bash
cd smartqa-service && python docs/_scan_ctrl.py
```

⚠️ 扫描会漏掉**没有类级 `@RequestMapping`、方法级路径又带完整前缀**的写法。
本轮已核对：47 个 Controller 全部有类级 `@RequestMapping`（或 `/internal` 前缀），
所以基线是完整的。**改完后请重跑一次扫描**，把 `_controller-inventory.md` 的行数和本表逐行对一遍。

⚠️ **扫描脚本踩过的两个坑**（已修，写在这里免得下次重犯）：
1. **注解参数带 `produces` / `consumes` 会被漏掉**。`@PostMapping(value = "/completion", produces = MediaType.TEXT_EVENT_STREAM_VALUE)`
   这种写法，正则如果要求「路径后面紧跟 `)`」就一个都扫不到 —— 实际漏了
   `ChatCompletionController`（整个 Controller）、`SpeechController`（整个 Controller）、
   `CustomerChatController` 的 `/chat`、`AiCustomerServiceController` 的 `/md/upload`。
   现在手动配平括号拿整个参数串，再从里面挑**第一个以 `/` 开头**的引号串。
2. **必须先剥注释再扫注解**，否则 javadoc 里的示例路径会被记成真端点。

#### 3.0.1 ⚠️ 三个「端点数」口径必须分清，否则文档会继续骗人

| 口径 | 数量 | 含义 |
|---|---|---|
| **源码端点总数** | **238** | 全仓 **41** 个 Controller 的全部方法级映射（T04~T10 落地后 consolidations 少了 6 个类） |
| ├ **对外端点** | **231** | **本轮要统一路径的就是这批** |
| └ **内部端点** | **7** | `/internal/catalog`(**2**：`/models` + `/agents/{id}`) + `/internal/memory`(2) + `/internal/retrieval`(3) —— **本轮不动**，网关继续 403。<br>`GET /internal/catalog/agents/{id}` 已由 `9258b8a` 补齐（见 §7.8） |
| **回填端点** | **149** | 旧 `BACKFILL-API.md` 覆盖的那批 —— **是 230 的子集，不是全集** |

⚠️ **旧文档说「149 个端点全部实测 LIVE」是对的，但只覆盖了回填能力**。
源码里另外还有 **81 个对外端点**（`/v2`~`/v12/ai`、`/ai`、`/chat`、`/admin`、`/mcp/ai`、
`/customer-service/**` 等）**从来没进过任何接口文档** —— 前端按旧文档写就会漏掉这些能力。
`_gen_api_doc.py` 现在按 **236 全量**生成，并把「文档有源码没有（幽灵端点）/ 源码有文档没记（漏记端点）」
的 diff 单独列成一节（见 `BACKFILL-API.md` 的「已知偏差」）。

⚠️ **数法会随代码变**：be-auth 落地前是 232（= 236 − auth 的 4 个）。
qa 的 `tools/qa/extract-endpoints.ps1` 是独立实现，可以交叉验证 —— 两边数不一致就说明有一方漏扫。

按模块分布（实测，T04~T10 落地后）：catalog 87 · memory 56 · chat 44 · knowledge 28 · media 16 · retrieval 3 · auth 4 = **238**。

### 3.1 smartqa-catalog（11 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 1 | `InternalCatalogController` | `/internal/catalog` | **不变** | — |
| 2 | `ModelCatalogController` | `/v13` | **`/v1/models`** | 唯一方法 `GET /models` 的段与 domain 同词（R6）→ **删掉**，变成 `GET /v1/models` |
| 3 | `AgentController` | `/v13/agent` | **`/v1/agents`** | 原样（**13 条**） |
| 4 | `ToolboxEngineController` | `/v13/engine` | **`/v1/engines`** | 原样（38 条） |
| 5 | `ToolboxModelController` | `/v13/models` | **`/v1/models`** | 原样（5 条） |
| 6 | `ToolboxBrowserController` | `/v13/toolbox/browser` | **`/v1/browsers`** | 原样（`GET /status`） |
| 7 | `ToolboxMcpServiceController` | `/v13/toolbox/mcp-service` | **`/v1/mcp-services`** | 原样（9 条） |
| 8 | `ToolboxSkillController` | `/v13/toolbox/skill` | **`/v1/skills`** | 原样（7 条） |
| 9 | `ToolboxToolsController` | `/v13/toolbox/tools` | **`/v1/tools`** | 原样（`GET /catalog`、`GET /selection`、`POST /selection`） |
| 10 | `PromptController` | `/v3/ai` | **`/v1/prompts`** | `GET /prompt` 的 `prompt` 段与 domain 同词（R6）→ **删掉**，变成 `GET /v1/prompts`；其余原样（`/roles`、`/generate`、`/generateStream`） |
| 11 | `PromptTemplateController` | `/v7/ai` | **`/v1/prompt-templates`** | 原样（`/generateStream`、`/generate`、`/template`、`/templates`） |

> ✅ **#2 与 #5 已批准收敛为单个 Controller 类。**
> `AiModelDO`（`AiModelDO.java:25`）与 `ToolboxModelDO`（`ToolboxModelDO.java:27`）映射的是**同一张表 `t_ai_model`**
> —— `ModelCatalogController`（GET 清单）与 `ToolboxModelController`（增删改 + 凭据）本来就是**一份数据的读写两半**，
> 分两个类只是历史遗留。**收敛后统一挂 `/v1/models`**：
> `GET /v1/models`（清单）、`POST /v1/models/create|update|delete`、`POST /v1/models/credential/update|status`。
>
> ⚠️ **收敛前（过渡期）两个类共存也安全**：方法路径不重叠（`GET /v1/models` vs `POST /v1/models/create` 等），
> Spring 能正常启动。**但不要把「共享 base」当长期结论** —— 收敛后就不存在这个问题了。
>
> ⚠️ **`roles` 不单开 domain**（team-lead 裁决）：`/v3/ai/roles` → `GET /v1/prompts/roles`，
> 和 `GET /v1/prompts`、`GET /v1/prompts/generate` 同属一条「取角色 → 取提示词 → 生成」链路，拆开反而割裂。
>
> ⚠️ **`/v7/ai/**` 必须独立成 `/v1/prompt-templates`，不许并进 `/v1/prompts`**：
> `PromptTemplateController` 的 `POST /v7/ai/generate` 和 `PromptController` 的 `GET /v3/ai/generate`
> 如果都落到 `/v1/prompts/generate`，同一个路径上会挂**两个不同 Controller 的不同动词方法** —— 收敛成一个类之前
> 这在 Spring 里是 ambiguous mapping（启动直接失败），收敛之后也会让前端分不清该用哪个。

### 3.2 smartqa-chat（10 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 12 | `ChatController` | `/ai` | **`/v1/chat-models`** | 原样（`GET /generate`、`GET /generateStream`） |
| 13 | `ChatCompletionController` | `/chat` | **`/v1/chat`** | `POST /completion` → **`POST /v1/chat/completions`**（team-lead 裁决，见下） |
| 14 | `CustomerChatController` | `/customer-service` | **`/v1/customer-services`** | 原样（`POST /md/search`、`POST /chat`） |
| 15 | `McpChatClientController` | `/mcp/ai` | **`/v1/mcp-chats`** | 原样（`GET /generateStream`、`GET /generate`） |
| 16 | `ArtifactController` | `/v13/artifact` | **`/v1/artifacts`** | 原样（`/list`、`/delete`、`GET /download`、`GET /content`、`GET /categories`） |
| 17 | `AutomationController` | `/v13/automation` | **`/v1/automations`** | 原样（15 条，含 `GET /options`、`/runs/list`、`/run/cancel`、`/grant/*`） |
| 18 | `NotificationController` | `/v13/notification` | **`/v1/notifications`** | 原样（`GET /list`、`POST /read`） |
| 19 | `ChatClientController` | `/v2/ai` | **`/v1/chat`** | 原样（`GET /generate`、`GET /generateStream`、`GET /tools`、`GET /chats/{chatId}`、`POST /feedback`） |
| 20 | `ManualMemoryController` | `/v4/ai` | **`/v1/manual-memories`** | 原样（`GET /generate`、`GET /generateStream`、`GET /chats`、`GET /chats/{chatId}`、`DELETE /chats/{chatId}`） |
| 21 | `StructuredOutputController` | `/v8/ai` | **`/v1/structured-outputs`** | 原样（`GET /actor/films`、`/language-info`、`/city-list`、`/book-info`） |

> ⚠️ **#19 改走 `/v1/chat`（team-lead 裁决）**：早先映射成 `/v1/chat-clients`，但 chat 的
> `GET /v2/ai/tools`（`ChatClientController.toolRegistry.describe()`）会和 catalog 的
> `/v13/toolbox/tools/**` → `/v1/tools/**` **抢同一个 `/v1/tools` 前缀** —— 两个服务只能路由给一个。
> 现在 chat 整段走 `/v1/chat/**`，`/v1/tools/**` 留给 catalog 的工具目录与启停选择。
>
> ⚠️ **`/v1/chat/**`（chat 服务）与 `/v1/chats/**`（memory + chat 的 completion）只差一个字母**，
> 路径不重叠（`/v1/chat/**` 不匹配 `/v1/chats/...`），但**极易写错**。
> 前端 / 网关 / 文档里看到 `/v1/chat` 请确认是不是想写 `/v1/chats`。
>
> ✅ **#13 已改挂 `/v1/chat/completions`（team-lead 2026-12-06 裁决）**，**不再和 memory 抢 `/v1/chats`**。
> 理由：memory 的 `/v1/chats/**` 上有 `ChatSessionController` 的 `GET|DELETE /v1/chats/{uuid}` 会吃字面量路径（§7.2），
> 把 completion 挂在 `/v1/chats` 就得再加一条「网关必须把更具体的路由排在前面」的硬约束 ——
> **而本次重构的目的正是消灭这类陷阱**。
>
> 现在：**`/v1/chat/**` 整段归 chat 服务，`/v1/chats/**` 整段归 memory 服务**，跨服务同 domain 的情况从 1 处降到 **0 处**。
> ⚠️ 但 `/v1/chat` 与 `/v1/chats` **只差一个字母**，极易写错 —— 前端 / 网关 / 文档里看到请确认。
> ⚠️ **旧路径别名仍然要靠顺序区分**：`/chat/completion`（chat）必须排在 `/chat/**`（memory）前面（§4.2 G1）。

### 3.3 smartqa-memory（15 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 22 | `AdminController` | `/admin` | **`/v1/admins`** | 原样（`GET /chats`、`DELETE /chats/{chatId}`、`GET /chats/{chatId}/memory`、`DELETE /chats`、`POST /chats/migrate-from-files`） |
| 23 | `ChatDeleteController` | `/chat` | **`/v1/chats`** | 原样（`POST /delete`） |
| 24 | `ChatListController` | `/chat` | **`/v1/chats`** | 原样（`POST /list`） |
| 25 | `ChatMessageController` | `/chat` | **`/v1/chats`** | 原样（`POST /message/list`） |
| 26 | `ChatTurnController` | `/chat` | **`/v1/chats`** | 原样（`DELETE /{uuid}/last-turn`） |
| 27 | `NewChatController` | `/chat` | **`/v1/chats`** | 原样（`POST /new`） |
| 28 | `ChatSummaryController` | `/chat/summary` | **`/v1/chats/summary`** | 原样（`POST /rename`） |
| 29 | `InternalMemoryController` | `/internal/memory` | **不变** | — |
| 30 | `ChatSessionController` | `/v13` | **`/v1/chats`** | 唯一方法 `/chats/{uuid}` 的 `chats` 段与 domain 同词（R6）→ **删掉**，变成 `GET /v1/chats/{uuid}`、`DELETE /v1/chats/{uuid}` |
| 31 | `ApiKeyController` | `/v13/apikey` | **`/v1/api-keys`** | 原样（`/list`、`/create`、`/update`、`/delete`） |
| 32 | `AuditLogController` | `/v13/audit` | **`/v1/audit-logs`** | 原样（`POST /list`） |
| 33 | `MemberController` | `/v13/member` | **`/v1/members`** | 原样（`/list`、`/invite`、`/update-role`、`/delete`、`/leave`） |
| 34 | `OrganizationController` | `/v13/org` | **`/v1/organizations`** | 原样（22 条，含 `/member/*`、`/join-request/*`、`/agent-share/*`、`/tenant-search`） |
| 35 | `SettingsController` | `/v13/settings` | **`/v1/settings`** | 原样（`GET ""`（根）、`POST /update`、`GET /assistant`、`POST /assistant/update`、`GET /memory`、`POST /memory/update`、`POST /memory/enabled`） |
| 36 | `TenantController` | `/v13/tenant` | **`/v1/tenants`** | 原样（`GET /info`、`POST /update`） |

> ⚠️ **`/v1/chats/{uuid}`（#30）会吃掉字面量路径**。`ChatSessionController` 的
> `GET|DELETE /v1/chats/{uuid}` 在 Spring 里会匹配 `/v1/chats/completion`、`/v1/chats/new`、`/v1/chats/list`。
> 今天 `GET /v13/chats/{uuid}` 也有同样的问题，但那时候 `/v13/chats` 和 `/chat` 是两个前缀，**撞不到**；
> 统一到 `/v1/chats` 之后**风险变成真实的**。**强烈建议 memory 侧把路径变量约束成 UUID 格式**：
> `@GetMapping("/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}")`。
> 这条**不是可选项** —— 见 §7.2。

### 3.4 smartqa-knowledge（4 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 37 | `AiCustomerServiceController` | `/customer-service` | **拆成两个**（见下） | 见下 |
| 38 | `PreviewController` | `/customer-service/file` | **`/v1/files`** | 原样（`GET /{id}/pdf`、`GET /{id}/preview`） |
| 39 | `FolderController` | `/customer-service/folder` | **`/v1/folders`** | 原样（`GET /tree`、`POST /move`、`POST /rename`、`POST /file/list`、`POST /delete`） |
| 40 | `RuntimeController` | `/customer-service/runtime` | **`/v1/queues`** | `GET /queue/list` 的 `queue` 段与 domain 同词（R6）→ 删 → `GET /v1/queues/list`；其余原样（`POST /task/list`、`POST /task/action`、`POST /task/purge-archived`） |

**#37 `AiCustomerServiceController` 是全表唯一需要拆 base 的 Controller**（**17** 条方法分属两个资源集合）：

| 旧路径 | 新路径 | 说明 |
|---|---|---|
| `GET /customer-service/knowledge-base/list` | `GET /v1/knowledge-bases/list` | `knowledge-base` 段与 domain 同词 → 删 |
| `POST /customer-service/knowledge-base/list-all` | `POST /v1/knowledge-bases/list-all` | 同上 |
| `POST /customer-service/knowledge-base/create` | `POST /v1/knowledge-bases/create` | 同上 |
| `POST /customer-service/knowledge-base/update` | `POST /v1/knowledge-bases/update` | 同上 |
| `POST /customer-service/knowledge-base/delete` | `POST /v1/knowledge-bases/delete` | 同上 |
| `POST /customer-service/knowledge-base/detail` | `POST /v1/knowledge-bases/detail` | 同上 |
| `POST /customer-service/md/upload` | `POST /v1/files/md/upload` | `md` 不是 domain 同词 → 保留 |
| `POST /customer-service/file/check` | `POST /v1/files/check` | `file` 段与 domain 同词 → 删 |
| `POST /customer-service/file/upload-chunk` | `POST /v1/files/upload-chunk` | 同上 |
| `POST /customer-service/file/merge-chunk` | `POST /v1/files/merge-chunk` | 同上 |
| `POST /customer-service/file/list` | `POST /v1/files/list` | 同上 |
| `POST /customer-service/file/remark` | `POST /v1/files/remark` | 同上 |
| `POST /customer-service/file/re-vectorize` | `POST /v1/files/re-vectorize` | 同上 |
| `POST /customer-service/file/delete` | `POST /v1/files/delete` | 同上 |
| `POST /customer-service/file/delete-upload` | `POST /v1/files/delete-upload` | 同上 |
| `GET /customer-service/file/{id}/content` | `GET /v1/files/{id}/content` | 同上 |
| `GET /customer-service/file/{id}/status` | `GET /v1/files/{id}/status` | 同上 |

⚠️ **这是显式的行为变更点**：`AiCustomerServiceController` 的类级 `@RequestMapping` **必须拆掉**，
改成方法级 `@RequestMapping`（或拆成两个 Controller）。**怎么拆由 be-knowledge 决定**，
但**上面 17 条目标路径一个都不能变** —— 网关别名和前端都按这张表写。

### 3.5 smartqa-media（5 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 41 | `Text2ImgController` | `/v10/ai` | **`/v1/images`** | `GET/POST /text2img` 原样；`GET /image/{name}` 的 `image` 段与 domain 同词（R6）→ 删 → `GET /v1/images/{name}` |
| 42 | `Text2AudioController` | `/v11/ai` | **`/v1/audios`** | `GET/POST /text2audio` 原样；`GET /audio/{name}` 的 `audio` 段同词 → 删 → `GET /v1/audios/{name}`；`GET /voices` 原样 |
| 43 | `Text2VideoController` | `/v12/ai` | **`/v1/videos`** | 原样（`GET/POST /text2video`、`GET /text2video/stream`、`GET /task/{taskId}`、`GET /file/{name}`） |
| 44 | `SpeechController` | `/v2/ai` | **`/v1/speeches`** | 唯一方法 `POST /speech` 的段与 domain 同词（R6）→ **删掉** → `POST /v1/speeches` |
| 45 | `MultimodalController` | `/v9/ai` | **`/v1/multimodal-chats`** | 原样（`GET/POST /generateStream`、`GET /generate`） |

### 3.6 smartqa-retrieval（1 个）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 46 | `RetrievalController` | `/internal/retrieval` | **不变** | — |

### 3.7 smartqa-auth（1 个 · be-auth 本轮新建）

| # | Controller | 旧 base | 新 base | 方法段处理 |
|---|---|---|---|---|
| 47 | `AuthController` | **无**（直接按新规范落地） | **`/v1/auth`** | 原样（`POST /login`、`GET /me`、`POST /logout`、`POST /password`） |

> ✅ **这个 Controller 不需要任何映射**：be-auth 落地时直接就用了 `/v1/auth`，符合本规范。
> **不需要旧路径别名**（从来没有旧调用方）。网关只需要一条 `/v1/auth/** → lb://smartqa-auth` 的新路由。
>
> ⚠️ **R2 的一个已批准例外**：`auth` 不是复数名词（它是抽象名词）。
> 本规范对**已在用的 domain** 不追溯改写 —— `/v1/auth` 是业界通行写法（`/auth/login`、`/auth/me`），
> 改成 `auths` 反而更别扭。**记为「R2 的例外，单独批准」**，下轮不重开。
>
> 服务信息：`spring.application.name=smartqa-auth`、端口 **8088**、t_user 落在 `pg_chat`。

### 3.8 新 domain 全集（36 个）与归属服务

| domain | 服务 | domain | 服务 |
|---|---|---|---|
| `auth` | **auth** | `artifacts` | chat |
| `agents` | catalog | `automations` | chat |
| `models` | catalog | `notifications` | chat |
| `engines` | catalog | `knowledge-bases` | knowledge |
| `tools` | catalog | `files` | knowledge |
| `mcp-services` | catalog | `folders` | knowledge |
| `skills` | catalog | `queues` | knowledge |
| `browsers` | catalog | `images` | media |
| `prompts` | catalog | `audios` | media |
| `prompt-templates` | catalog | `videos` | media |
| `chats` | **chat（`/completion`）+ memory（其余）** | `speeches` | media |
| `customer-services` | chat | `multimodal-chats` | media |
| `chat-models` | chat | `admins` | memory |
| `chat` | chat | `api-keys` | memory |
| `manual-memories` | chat | `audit-logs` | memory |
| `mcp-chats` | chat | `members` | memory |
| `structured-outputs` | chat | `organizations` | memory |
| | | `settings` | memory |
| | | `tenants` | memory |

---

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

### 4.3 下线清单

别名保留**一个周期**。周期结束时按下面的判定条件逐条决定删还是留。

**判定条件（全部满足才能删）**：

1. qa 的端点快照（任务 #13 / #25）显示该旧前缀**连续两次快照零命中**；
2. 网关访问日志里该前缀**零请求**（`org.springframework.cloud.gateway` 打到 INFO 也能看到路由命中；需要更细的话临时开 DEBUG 观察一个周期）；
3. 前端仓库 `src/api/**` 里 `grep -r "<旧前缀>"` **零结果**；
4. 后端仓库 `grep -r "<旧前缀>"` 在 `docs/` 之外的**零结果**（文档里保留历史记录是允许的）。

**下线清单（按前缀，删的时候整条 route 一起删）**：

| 旧前缀 | 别名目标 | 备注 |
|---|---|---|
| `/v2/ai/**` | `/v1/chat/**` | 但 `/v2/ai/speech` → `/v1/speeches`，**两条独立 route** |
| `/v3/ai/**` | `/v1/prompts/**` | |
| `/v4/ai/**` | `/v1/manual-memories/**` | |
| `/v7/ai/**` | `/v1/prompt-templates/**` | |
| `/v8/ai/**` | `/v1/structured-outputs/**` | |
| `/v9/ai/**` | `/v1/multimodal-chats/**` | |
| `/v10/ai/**` | `/v1/images/**` | |
| `/v11/ai/**` | `/v1/audios/**` | |
| `/v12/ai/**` | `/v1/videos/**` | |
| `/mcp/ai/**` | `/v1/mcp-chats/**` | |
| `/ai/**` | `/v1/chat-models/**` | ⚠️ 别名 `Path=/ai/**` 很宽，但它是**精确前缀**匹配（不是 `/**`），不会吃到 `/v1/**` |
| `/chat/**` | `/v1/chats/**`（memory） | ⚠️ `/chat/completion` → **`/v1/chat/completions`**（chat）**独立 route，排在前面** |
| ~~`/admin/**`~~ | **已 403，不再有别名** | ✅ G4 裁决：运维接口从公网摘掉（§7.3 / §5.4）。`AdminController` 代码保留，运维直连 memory 8085 |
| `/customer-service/**` | 按子路径分 5 条（见下） | ⚠️ 最复杂的一组 |
| `/v13/agent/**` | `/v1/agents/**` | |
| `/v13/models`、`/v13/models/**` | `/v1/models`、`/v1/models/**` | 两条都要（一条吃根路径） |
| `/v13/engine/**` | `/v1/engines/**` | |
| `/v13/toolbox/tools/**` | `/v1/tools/**` | |
| `/v13/toolbox/mcp-service/**` | `/v1/mcp-services/**` | |
| `/v13/toolbox/skill/**` | `/v1/skills/**` | |
| `/v13/toolbox/browser/**` | `/v1/browsers/**` | |
| `/v13/artifact/**` | `/v1/artifacts/**` | |
| `/v13/automation/**` | `/v1/automations/**` | |
| `/v13/notification/**` | `/v1/notifications/**` | |
| `/v13/org/**` | `/v1/organizations/**` | |
| `/v13/member/**` | `/v1/members/**` | |
| `/v13/tenant/**` | `/v1/tenants/**` | |
| `/v13/audit/**` | `/v1/audit-logs/**` | |
| `/v13/apikey/**` | `/v1/api-keys/**` | |
| `/v13/settings`、`/v13/settings/**` | `/v1/settings`、`/v1/settings/**` | 两条都要（一条吃根路径） |
| `/v13/chats/**` | `/v1/chats/**` | |

**`/customer-service/**` 的 5 条别名（顺序敏感）**：

| # | 旧路径 | 目标 | 服务 | 顺序 |
|---|---|---|---|---|
| 1 | `/customer-service/chat` | `/v1/customer-services/chat` | chat | **必须在前** |
| 2 | `/customer-service/md/search` | `/v1/customer-services/md/search` | chat | **必须在前** |
| 3 | `/customer-service/knowledge-base/**` | `/v1/knowledge-bases/**` | knowledge | |
| 4 | `/customer-service/md/upload` | `/v1/files/md/upload` | knowledge | ⚠️ 与 #2 同前缀不同服务，靠**完整路径**区分 |
| 5 | `/customer-service/file/**` | `/v1/files/**` | knowledge | |
| 6 | `/customer-service/folder/**` | `/v1/folders/**` | knowledge | |
| 7 | `/customer-service/runtime/**` | `/v1/queues/**` | knowledge | |

⚠️ **注意 #4 与 #5**：`/customer-service/md/upload` 改写成 `/v1/files/md/upload`，而 `/customer-service/file/check` 改写成 `/v1/files/check`。
两条别名**改写结果不同**，不能用一条 `/customer-service/**` 通配糊过去。

---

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
| **I1** | catalog 的 `AgentCurrentUser` 从「读 `X-User-Id` 头」改成「读 `AuthContext`」 | 网关剥离后，**没带 JWT 的请求会从「以 user 0 身份成功」变成 401 + `20090`**。⚠️ **shadow 模式下无 token 同样是 401** —— `AuthContext.requireUserId()` 不看模式（口径见 `docs/AUTH-WIRING-GUIDE.md` §0.1） | be-catalog-agent（任务 #17） |
| **I2** | memory 组织域忽略请求体 `operatorUserId` | 以前 `operatorUserId: "别人的id"` 能冒充别人操作；现在一律按 JWT 里的身份 | be-memory-org（任务 #19） |
| **I3** | chat 产物 / 自动化 / 通知、knowledge 文件夹 / 队列 / 预览**从「无身份」变成「必须有身份 + 按归属过滤」** | 以前能看全部数据，现在只能看自己的。**前端要处理 401** | be-chat-auto（#21）、be-knowledge（#23） |
| **I4** | ~~`/admin/**` 变成「需要运维身份」~~ → **改为网关直接 403**（见 I5） | — | — |
| **I6** | **用户 ID 形状不统一**：7 个历史账号里 6 个是非数字 id（`default-user` / `curl-user-*` / `stranger-x` / `u_01daf2b30b24`），被历史行真实引用、**改不了**。bigint 列上 `requireUserIdAsLong()` 遇到非数字 id 抛 `PARAM_NOT_VALID`(10001) → **这 6 个账号在 bigint 列的功能上回 400**。**过渡期这是已知且可接受的行为**，前端要能提示。终态统一 varchar(64)，见 `db/60_user_id_unify.sql`（**本轮不执行**）与 `docs/AUTH-WIRING-GUIDE.md` §2.1.1 | bigint 列：`t_ai_artifact` / `t_ai_automation` / `t_ai_notification` 的 `owner_user_id`（pg_chat），以及**不在 `db/` 里、需先核实**的 `t_chat.user_id`、`t_ai_customer_service_{file,md}_storage.user_id`。**catalog 那两个已迁 varchar**（`c26898b`） | be-auth（DDL 已备）+ 各模块 owner（改 DO 字段类型）+ qa（排停服窗口） |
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
—— `AuthContext.requireUserId()` **不看 shadow / enforced 模式**，没 principal 就抛
（口径见 `docs/AUTH-WIRING-GUIDE.md` §0.1）。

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
| `20099` | `AUTH_SERVICE_UNAVAILABLE` | 503 | 鉴权依赖（Redis）不可用且处于 **enforced** 模式时 fail-closed 拒绝：吊销记录查不了 / 登录失败次数记不了都回 503（**shadow** 模式仍降级放行） |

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
- **修复**：`be-memory-chat` 把路径变量约束成 UUID 格式（正则写在 `{uuid:...}` 里）。**任务 #7（memory 会话域收敛）必须包含这一条。**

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
  离线校验脚本 `docs/_verify_gateway_routes.py` 会断言：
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
- `docs/_controller-inventory.md` 已重跑（41 类 / 238 端点）。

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

## 10. 各模块负责人的动作清单

| 模块 | 任务 | 要做的事 |
|---|---|---|
| **be-auth** | #2 + #24 | ✅ `AuthController` 已是 `/v1/auth`（**无需改路径**）；`AuthContext` 落地；错误码 20090-20099（§6.2）；切 enforced 后各模块的 401 行为要一起验 |
| be-catalog-agent | #4 + #17 | `AgentController` → `/v1/agents`；`AgentCurrentUser` 改读 `AuthContext`（**行为变更 I1**） |
| be-catalog-toolbox | #5 + #18 | `ToolboxEngineController` → `/v1/engines`；`ToolboxModelController` → `/v1/models`；`ToolboxBrowserController` → `/v1/browsers`；`ToolboxMcpServiceController` → `/v1/mcp-services`；`ToolboxSkillController` → `/v1/skills`；`ToolboxToolsController` → `/v1/tools`；`ModelCatalogController` → `/v1/models`（**方法路径删成空**）；`PromptController` → `/v1/prompts`；`PromptTemplateController` → `/v1/prompt-templates` |
| be-memory-org | #6 + #19 | `OrganizationController` → `/v1/organizations`；`MemberController` → `/v1/members`；`TenantController` → `/v1/tenants`；`AuditLogController` → `/v1/audit-logs`；`ApiKeyController` → `/v1/api-keys`；`SettingsController` → `/v1/settings`（**保留根路径**）；忽略 `operatorUserId`（**行为变更 I2**） |
| be-memory-chat | #7 + #20 | `NewChatController` / `ChatListController` / `ChatDeleteController` / `ChatMessageController` / `ChatTurnController` / `ChatSummaryController` / `ChatSessionController` / `AdminController` → `/v1/chats*` / `/v1/admins`；**必须把 `{uuid}` 约束成 UUID 正则**（§7.2） |
| be-chat-auto | #8 + #21 | `AutomationController` → `/v1/automations`；`NotificationController` → `/v1/notifications`；`ArtifactController` → `/v1/artifacts`；接身份 + 产物归属过滤（**行为变更 I3**） |
| be-chat-core | #9 + #22 | `ChatController` → `/v1/chat-models`；**`ChatCompletionController` → `/v1/chat`（`POST /completion` → `POST /v1/chat/completions`，见 §3.2 #13 裁决）**；`ChatClientController` → `/v1/chat`；`ManualMemoryController` → `/v1/manual-memories`；`McpChatClientController` → `/v1/mcp-chats`；`StructuredOutputController` → `/v1/structured-outputs`；`CustomerChatController` → `/v1/customer-services`；修 `ControllerPathTests` 假绿测试（§7.4） |
| be-knowledge | #10 + #23 | `AiCustomerServiceController` **拆 base**（§3.4，17 条逐条对照）；`PreviewController` → `/v1/files`；`FolderController` → `/v1/folders`；`RuntimeController` → `/v1/queues`（`/queue/list` → `/v1/queues/list`）；接身份（**行为变更 I3**） |
| be-memory-org / be-knowledge / be-chat-core / be-catalog-* | #10（媒体部分归 be-knowledge? 需 team-lead 确认） | `Text2ImgController` → `/v1/images`；`Text2AudioController` → `/v1/audios`；`Text2VideoController` → `/v1/videos`；`SpeechController` → `/v1/speeches`；`MultimodalController` → `/v1/multimodal-chats` |
| fe-api | #12 | `src/api/**` 全部按 §3 切新路径；**旧路径保留一个周期由网关别名兜底**，前端可以分批切 |
| **arch-api（本文件作者）** | #11 | 网关 `application.yml` 按 §3 + §4 重写；`RemoveRequestHeader` 按 §5.3 |
| qa | #13 / #25 | 端点快照 diff：确认新路径 100% 可达、旧路径别名 100% 仍通、身份 header 被剥离 |

---

## 11. 验收口径

改完之后，下面这些必须全部成立（qa 负责实测）：

1. **47 个 Controller 的新路径全部可达**（走网关 `http://127.0.0.1:8080/api<新路径>`）；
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

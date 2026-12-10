# BACKFILL-API —— 后端接口清单（给前端）

> **本文件由 `tools/docgen/_gen_api_doc.py` 从源码生成，不要手改机械部分。**
> 手写章节（§前端须知 / §checklist / §待办）在文件尾部，脚本**原样保留**、不覆盖。
> **路径统一规范见 `docs/api/API-UNIFICATION.md`** —— 本表的「新路径」列就是那张映射表的落地结果。
> **完整字段契约 / 错误码段 / 表结构**见 `docs/api/BACKFILL-CONTRACT.md`。

| 项 | 数量 |
|---|---|
| Controller | 41 |
| **源码端点总数** | **238** |
| ├ 对外端点（本轮统一路径的对象） | 231 |
| └ 内部端点 `/internal/**`（不动，网关 403） | 7 |
| VO 类（含继承字段） | 214 |

> ⚠️ **上一版文档的「149 个端点」是「回填能力」的口径，不是全仓口径** —— 它是上表「对外端点」的**子集**。
> 源码里另有 82 个对外端点（`/v2`~`/v12/ai`、`/ai`、`/chat`、`/admin`、`/mcp/ai`、`/customer-service/**` 等）
> **从来没进过任何接口文档**。本文件现在按全仓生成，diff 见文末「已知偏差」。

---

## 接入要点

| 项 | 约定 |
|---|---|
| 前缀 | 一律带 `/api`（开发期 vite 代理剥掉；直连网关时保留）—— 网关每条路由都有 `RewritePath=/api/(?<seg>.*), /${seg}` |
| 统一信封 | `{"success":true,"message":null,"errorCode":null,"data":…}` |
| 分页 | 页码分页用 `PageResponse`：**`data` 是数组，`total`/`size`/`current`/`pages` 在信封顶层**（不在 `data` 里）；游标分页信封顶层是 `size`/`hasMore`/`nextCursor` |
| 失败 | HTTP 400 + Spring 默认错误体 `{timestamp,status,error,message,path,errorCode}`；前端读 `message` |
| 鉴权 | **身份只从 `AuthContext` 取（JWT）**。请求体里的 `operatorUserId` 字段**保留但服务端忽略**；`X-User-Id` / `X-User-Name` / `X-Auth-*` / `X-Operator-Id` 等身份 header **由网关剥离**，客户端传的一律无效 |
| 路径 | 对外一律 `/v1/<domain>/<action>`；`/internal/**` 不对外（网关 403）；旧路径由网关 `RewritePath` 别名兼容一个周期 |

---

## 0. 通用约定

### 0.1 响应信封（**一个字都不要改**）

```jsonc
// 单对象 / 数组
{ "success": true, "message": null, "errorCode": null, "data": { } }
// 页码分页 —— 分页字段在信封顶层,不在 data 里
{ "success": true, "message": null, "errorCode": null,
  "data": [ ], "total": 0, "size": 10, "current": 1, "pages": 0 }
// 游标分页(只有审计日志用)
{ "success": true, "data": [ ], "size": 10, "hasMore": false, "nextCursor": null }
```

- 成功时 `success=true`、`errorCode=null`；**失败不走信封**，返回 `{timestamp,status,error,message,path,errorCode}`，前端读 `message`。
- `pages` 一条都没有时是 **0**（不是 1）。
- 游标分页 `nextCursor` 为 **`0`** 表示没有更老的行（不是 `null`）。

### 0.2 时间字段序列化 —— ⚠️ **两种格式，不是一种**

> **上一版文档这里写错了**：通篇写「时间字段是 ISO-8601 字符串（后端 `java.time.Instant`）」。
> 实际 `smartqa-common/.../config/JacksonConfig.java` 只给 `LocalDateTime` / `LocalDate` /
> `LocalTime` / `YearMonth` 注册了自定义序列化器，`Instant` 才走 Jackson 默认。
> 本次扫描 VO 字段得到：**24 处 `LocalDateTime`、21 处 `Instant`、2 处 `LocalDate`** —— 是两种（及以上）不同的线上格式。

| Java 类型 | 线上 JSON 形态 | 备注 |
|---|---|---|
| `LocalDateTime` | `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） | `JacksonConfig` 显式注册 |
| `LocalDate` | `yyyy-MM-dd`（例 `2026-12-06`） | `JacksonConfig` 显式注册 |
| `LocalTime` | `HH:mm:ss`（例 `02:29:11`） | `JacksonConfig` 显式注册 |
| `YearMonth` | `yyyy-MM`（例 `2026-12`） | `JacksonConfig` 显式注册 |
| `Instant` | ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） | **Jackson 默认，本项目没动它** |

- 时区：`JacksonConfig` 把 `defaultTimeZone` 设成 `Asia/Shanghai`（`DateConstants.DISPLAY_ZONE`）。
- `LocalDateTime` **没有时区信息**，序列化时不做换算 —— 前端直接当本地时间字符串显示即可，**不要** `new Date(...)`（会按浏览器时区再解释一次，服务器在 UTC 上跑时会差 8 小时）。
- `Instant` **带 Z**，前端 `new Date(...)` 能直接解析。
- 下面每个 VO 表的「序列化 / 备注」列已经**逐字段**标了实际格式，⏱ 开头的是时间字段。

### 0.3 布尔

- 布尔是 JSON 原生 `true` / `false`（不是 `"true"` 字符串、不是 `0/1`）。
- ⚠️ 有几个字段用**三态** `Boolean`（`null` / `true` / `false`）表达「没配过 / 开 / 关」——
  比如 `ToolboxEngineController` 的解析引擎开关。**`null` ≠ `false`**：前端别用 `!!value` 一刀切。

### 0.4 分页入参基类 —— ⚠️ **上一版文档完全没有这一节**

> 上一版只扫 VO **本类**的 `private` 字段，而分页字段全在父类里，
> 于是所有分页入参在文档里**一个分页字段都没有**。现在把继承字段补上，并标注来源。

**`BasePageQuery`**（页码分页 —— 所有「按页翻」的列表入参都继承它）

| 字段 | 类型 | 约束 | 默认 |
|---|---|---|---|
| `current` | `Integer` | `@Min(1)` —— **从 1 开始，不是 0** | `1` |
| `size` | `Integer` | `@Min(1)` `@Max(100)` —— **上限 100** | `10` |

- ⚠️ **`current` 从 1 开始**：第一页是 `current = 1`，前端**不要**做「页码减 1」的换算（换算错了就是「第一页点不出来」）。
- ⚠️ **`size` 上限 100**：传超过 100 会被 `@Max` 拦掉回 400；`sizeOrDefault()` 内部也会 `Math.min(size, 100)`。
- ⚠️ **校验要靠控制器上的 `@Valid` 才生效**（级联校验父类字段）。

**`BaseCursorQuery`**（游标分页 —— 「一直往下翻」的列表用）

| 字段 | 类型 | 约束 | 默认 |
|---|---|---|---|
| `size` | `Integer` | `@Min(1)` `@Max(100)` —— **上限 100** | `10` |
| `cursor` | `String` | 上一页返回的 `nextCursor`；**不传 = 从最新一页开始** | `null` |

- ⚠️ **游标不能乱填**：填错直接 400（不是当成「没传」），否则前端以为拿到的是下一页、实际是最新的第一页 —— 数据直接重复。
- ⚠️ 审计日志用的是游标分页（`afterId` + `limit`），其余列表用页码分页。

**哪些入参继承了分页基类**：

| 基类 | 入参 VO |
|---|---|
| `BasePageQuery` | `AgentListReqVO`、`AgentShareListReqVO`、`ArtifactListReqVO`、`AutomationListReqVO`、`AutomationRunsListReqVO`、`FolderFileListReqVO`、`MdFileListReqVO`、`MemberListReqVO`、`OrgJoinRequestListReqVO`、`OrgListReqVO`、`OrgMemberListReqVO` |
| `BaseCursorQuery` | `FindChatHistoryMessageReqVO`、`FindChatListReqVO` |

### 0.5 方法与路径

- 对外一律 `/v1/<domain>/<action>`；`<domain>` 小写复数名词、多词连字符；
  `<action>` 段维持现有 `list`/`detail`/`create`/`update`/`delete` 风格，**HTTP 动词本轮不变**。
- 前端**带不带 `/api` 前缀都能通** —— 网关的 `RewritePath` 会剥掉 `/api`。
- **旧路径（`/v13/**`、`/v2/ai/**`、`/customer-service/**` …）由网关别名兼容一个周期**，
  前端可以分批切；下线条件见 `docs/api/API-UNIFICATION.md` §4.3。

### 0.6 404 判别法（实测有效）

| 404 响应体 | 含义 |
|---|---|
| **带 `requestId` + `exception`** | **网关没命中路由** → 路径写错了 |
| **不带 `requestId`**（`No static resource xxx.`） | **路由已通、请求已到目标服务**，只是该端点不存在 |

---

## `AuthController` —— 鉴权

- **模块**：`smartqa-auth` · **文件**：`smartqa-auth/src/main/java/com/smartqa/auth/controller/AuthController.java`
- **旧 base**：`/v1/auth` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/auth/login` | `/v1/auth/login` | 登录 | LoginReqVO | `Response<LoginRspVO>` | — |
| 2 | `GET` | `/v1/auth/me` | `/v1/auth/me` | 当前用户 | — | `Response<UserVO>` | — |
| 3 | `POST` | `/v1/auth/logout` | `/v1/auth/logout` | 登出 | — | `Response<Boolean>` | — |
| 4 | `POST` | `/v1/auth/password` | `/v1/auth/password` | 修改密码 | ChangePasswordReqVO | `Response<Boolean>` | — |

### VO 字典

**`ChangePasswordReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `oldPassword` | `String` | 本类 | — |
| `newPassword` | `String` | 本类 | — |

**`LoginReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `username` | `String` | 本类 | — |
| `password` | `String` | 本类 | — |

**`LoginRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `token` | `String` | 本类 | — |
| `tokenType` | `String` | 本类 | — |
| `expiresAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `mustChangePassword` | `Boolean` | 本类 | — |
| `user` | `UserVO` | 本类 | — |

**`UserVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `username` | `String` | 本类 | — |
| `displayName` | `String` | 本类 | — |
| `email` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `mustChangePassword` | `Boolean` | 本类 | — |

---

## `InternalCatalogController` —— /internal/catalog

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/InternalCatalogController.java`
- **旧 base**：`/internal/catalog` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/internal/catalog/models` | `/internal/catalog/models` | — | — | `CatalogModelsResponse` | — |
| 2 | `GET` | `/internal/catalog/agents/{id}` | `/internal/catalog/agents/{id}` | — | query：`userId`、`{id}` | `AgentDetailVO` | — |

### VO 字典

**`AgentConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `agentMode` | `String` | 本类 | — |
| `agentType` | `String` | 本类 | — |
| `systemPrompt` | `String` | 本类 | — |
| `systemPromptId` | `String` | 本类 | — |
| `contextTemplateId` | `String` | 本类 | — |
| `contextTemplate` | `String` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `rerankModelId` | `String` | 本类 | — |
| `temperature` | `Double` | 本类 | — |
| `maxCompletionTokens` | `Integer` | 本类 | — |
| `thinking` | `Boolean` | 本类 | — |
| `reasoningEffort` | `String` | 本类 | — |
| `citationEnabled` | `Boolean` | 本类 | — |
| `maxIterations` | `Integer` | 本类 | — |
| `llmCallTimeout` | `Integer` | 本类 | — |
| `allowedTools` | `List<String>` | 本类 | — |
| `reflectionEnabled` | `Boolean` | 本类 | — |
| `accessLevel` | `String` | 本类 | — |
| `mcpSelectionMode` | `String` | 本类 | — |
| `mcpServices` | `List<String>` | 本类 | — |
| `skillsSelectionMode` | `String` | 本类 | — |
| `selectedSkills` | `List<String>` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `knowledgeBases` | `List<String>` | 本类 | — |
| `retrieveKbOnlyWhenMentioned` | `Boolean` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |
| `webSearchProviderId` | `String` | 本类 | — |
| `webSearchMaxResults` | `Integer` | 本类 | — |
| `multiTurnEnabled` | `Boolean` | 本类 | — |
| `historyTurns` | `Integer` | 本类 | — |
| `memoryEnabled` | `Boolean` | 本类 | — |
| `embeddingTopK` | `Integer` | 本类 | — |
| `keywordThreshold` | `Double` | 本类 | — |
| `vectorThreshold` | `Double` | 本类 | — |
| `rerankTopK` | `Integer` | 本类 | — |
| `rerankThreshold` | `Double` | 本类 | — |
| `enableQueryExpansion` | `Boolean` | 本类 | — |
| `enableRewrite` | `Boolean` | 本类 | — |
| `fallbackStrategy` | `String` | 本类 | — |
| `fallbackResponse` | `String` | 本类 | — |
| `starterQuestions` | `List<String>` | 本类 | — |

**`AgentDetailVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `isBuiltin` | `Boolean` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `disabledByMe` | `Boolean` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `agentMode` | `String` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `knowledgeBases` | `List<String>` | 本类 | — |
| `multiTurnEnabled` | `Boolean` | 本类 | — |
| `mcpSelectionMode` | `String` | 本类 | — |
| `mcpServices` | `List<String>` | 本类 | — |
| `skillsSelectionMode` | `String` | 本类 | — |
| `selectedSkills` | `List<String>` | 本类 | — |
| `creatorName` | `String` | 本类 | — |
| `lastUsedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `config` | `AgentConfigVO` | 本类 | — |

---

## `AgentController` —— 智能体

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/agent/controller/AgentController.java`
- **旧 base**：`/v1/agents` · **新 base**：见下表「新路径」列
- **端点数**：13

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/agents/list` | `/v1/agents/list` | 智能体列表 | — | `PageResponse<AgentVO>` | — |
| 2 | `POST` | `/v1/agents/detail` | `/v1/agents/detail` | 智能体详情 | AgentIdReqVO | `Response<AgentDetailVO>` | — |
| 3 | `POST` | `/v1/agents/create` | `/v1/agents/create` | 新建智能体 | AgentCreateReqVO | `Response<AgentDetailVO>` | — |
| 4 | `POST` | `/v1/agents/update` | `/v1/agents/update` | 编辑智能体 | AgentUpdateReqVO | `Response<AgentDetailVO>` | — |
| 5 | `POST` | `/v1/agents/delete` | `/v1/agents/delete` | 删除智能体 | AgentIdReqVO | `Response<Boolean>` | — |
| 6 | `POST` | `/v1/agents/copy` | `/v1/agents/copy` | 复制智能体 | AgentIdReqVO | `Response<AgentDetailVO>` | — |
| 7 | `POST` | `/v1/agents/toggle` | `/v1/agents/toggle` | 启用/停用智能体 | AgentToggleReqVO | `Response<AgentVO>` | — |
| 8 | `POST` | `/v1/agents/favorite/list` | `/v1/agents/favorite/list` | 收藏列表 | — | `Response<List<Long>>` | — |
| 9 | `POST` | `/v1/agents/favorite/toggle` | `/v1/agents/favorite/toggle` | 收藏/取消收藏 | AgentFavoriteToggleReqVO | `Response<Boolean>` | — |
| 10 | `GET` | `/v1/agents/placeholders` | `/v1/agents/placeholders` | 占位符目录 | — | `Response<PlaceholderVO>` | — |
| 11 | `GET` | `/v1/agents/type-presets` | `/v1/agents/type-presets` | 类型预设 | — | `Response<List<TypePresetVO>>` | — |
| 12 | `GET` | `/v1/agents/tools` | `/v1/agents/tools` | 工具目录 | — | `Response<AgentToolCatalogVO>` | — |
| 13 | `POST` | `/v1/agents/suggested-questions` | `/v1/agents/suggested-questions` | 推荐问题 | SuggestedQuestionReqVO | `Response<List<SuggestedQuestionVO>>` | — |

### VO 字典

**`AgentConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `agentMode` | `String` | 本类 | — |
| `agentType` | `String` | 本类 | — |
| `systemPrompt` | `String` | 本类 | — |
| `systemPromptId` | `String` | 本类 | — |
| `contextTemplateId` | `String` | 本类 | — |
| `contextTemplate` | `String` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `rerankModelId` | `String` | 本类 | — |
| `temperature` | `Double` | 本类 | — |
| `maxCompletionTokens` | `Integer` | 本类 | — |
| `thinking` | `Boolean` | 本类 | — |
| `reasoningEffort` | `String` | 本类 | — |
| `citationEnabled` | `Boolean` | 本类 | — |
| `maxIterations` | `Integer` | 本类 | — |
| `llmCallTimeout` | `Integer` | 本类 | — |
| `allowedTools` | `List<String>` | 本类 | — |
| `reflectionEnabled` | `Boolean` | 本类 | — |
| `accessLevel` | `String` | 本类 | — |
| `mcpSelectionMode` | `String` | 本类 | — |
| `mcpServices` | `List<String>` | 本类 | — |
| `skillsSelectionMode` | `String` | 本类 | — |
| `selectedSkills` | `List<String>` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `knowledgeBases` | `List<String>` | 本类 | — |
| `retrieveKbOnlyWhenMentioned` | `Boolean` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |
| `webSearchProviderId` | `String` | 本类 | — |
| `webSearchMaxResults` | `Integer` | 本类 | — |
| `multiTurnEnabled` | `Boolean` | 本类 | — |
| `historyTurns` | `Integer` | 本类 | — |
| `memoryEnabled` | `Boolean` | 本类 | — |
| `embeddingTopK` | `Integer` | 本类 | — |
| `keywordThreshold` | `Double` | 本类 | — |
| `vectorThreshold` | `Double` | 本类 | — |
| `rerankTopK` | `Integer` | 本类 | — |
| `rerankThreshold` | `Double` | 本类 | — |
| `enableQueryExpansion` | `Boolean` | 本类 | — |
| `enableRewrite` | `Boolean` | 本类 | — |
| `fallbackStrategy` | `String` | 本类 | — |
| `fallbackResponse` | `String` | 本类 | — |
| `starterQuestions` | `List<String>` | 本类 | — |

**`AgentCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `config` | `AgentConfigVO` | 本类 | — |

**`AgentDetailVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `isBuiltin` | `Boolean` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `disabledByMe` | `Boolean` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `agentMode` | `String` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `knowledgeBases` | `List<String>` | 本类 | — |
| `multiTurnEnabled` | `Boolean` | 本类 | — |
| `mcpSelectionMode` | `String` | 本类 | — |
| `mcpServices` | `List<String>` | 本类 | — |
| `skillsSelectionMode` | `String` | 本类 | — |
| `selectedSkills` | `List<String>` | 本类 | — |
| `creatorName` | `String` | 本类 | — |
| `lastUsedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `config` | `AgentConfigVO` | 本类 | — |

**`AgentFavoriteToggleReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `favorite` | `Boolean` | 本类 | — |

**`AgentIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

**`AgentToggleReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `disabled` | `Boolean` | 本类 | — |

**`AgentToolCatalogVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `tools` | `List<AgentToolVO>` | 本类 | — |
| `defaultTools` | `List<String>` | 本类 | — |
| `switchManagedTools` | `List<String>` | 本类 | — |

**`AgentToolVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `label` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `group` | `String` | 本类 | — |
| `danger` | `Boolean` | 本类 | — |
| `requirement` | `ToolRequirementVO` | 本类 | — |

**`AgentUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `config` | `AgentConfigVO` | 本类 | — |

**`AgentVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `isBuiltin` | `Boolean` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `disabledByMe` | `Boolean` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `agentMode` | `String` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `knowledgeBases` | `List<String>` | 本类 | — |
| `multiTurnEnabled` | `Boolean` | 本类 | — |
| `mcpSelectionMode` | `String` | 本类 | — |
| `mcpServices` | `List<String>` | 本类 | — |
| `skillsSelectionMode` | `String` | 本类 | — |
| `selectedSkills` | `List<String>` | 本类 | — |
| `creatorName` | `String` | 本类 | — |
| `lastUsedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |

**`KbFilterVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `anyOf` | `List<String>` | 本类 | — |
| `allOf` | `List<String>` | 本类 | — |
| `noneOf` | `List<String>` | 本类 | — |

**`PlaceholderItemVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `label` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |

**`PlaceholderVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `all` | `List<PlaceholderItemVO>` | 本类 | — |
| `systemPrompt` | `List<PlaceholderItemVO>` | 本类 | — |
| `agentSystemPrompt` | `List<PlaceholderItemVO>` | 本类 | — |
| `contextTemplate` | `List<PlaceholderItemVO>` | 本类 | — |
| `rewriteSystemPrompt` | `List<PlaceholderItemVO>` | 本类 | — |
| `rewritePrompt` | `List<PlaceholderItemVO>` | 本类 | — |
| `fallbackPrompt` | `List<PlaceholderItemVO>` | 本类 | — |

**`SuggestedQuestionReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `knowledgeBaseIds` | `List<String>` | 本类 | — |
| `knowledgeIds` | `List<String>` | 本类 | — |
| `limit` | `Integer` | 本类 | — |

**`SuggestedQuestionVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `question` | `String` | 本类 | — |
| `source` | `String` | 本类 | — |
| `knowledgeBaseId` | `String` | 本类 | — |
| `knowledgeId` | `String` | 本类 | — |

**`ToolRequirementVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `anyOf` | `List<String>` | 本类 | — |
| `allOf` | `List<String>` | 本类 | — |

**`TypePresetConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `systemPromptId` | `String` | 本类 | — |
| `temperature` | `Double` | 本类 | — |
| `maxIterations` | `Integer` | 本类 | — |
| `allowedTools` | `List<String>` | 本类 | — |
| `kbSelectionMode` | `String` | 本类 | — |
| `webSearchEnabled` | `Boolean` | 本类 | — |

**`TypePresetI18nVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `label` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |

**`TypePresetVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `i18n` | `TypePresetI18nVO` | 本类 | — |
| `config` | `TypePresetConfigVO` | 本类 | — |
| `kbFilter` | `KbFilterVO` | 本类 | — |

---

## `ToolboxBrowserController` —— 工具箱 · 浏览器连接

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxBrowserController.java`
- **旧 base**：`/v1/browsers` · **新 base**：见下表「新路径」列
- **端点数**：1

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/browsers/status` | `/v1/browsers/status` | 浏览器连接状态 | — | `Response<Map<String, Object>>` | — |

---

## `ToolboxEngineController` —— 工具箱 · 引擎配置

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxEngineController.java`
- **旧 base**：`/v1/engines` · **新 base**：见下表「新路径」列
- **端点数**：38

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/engines/ollama/status` | `/v1/engines/ollama/status` | Ollama 状态 | — | `Response<OllamaStatusVO>` | — |
| 2 | `POST` | `/v1/engines/ollama/model/list` | `/v1/engines/ollama/model/list` | Ollama 已装模型 | — | `Response<List<OllamaModelVO>>` | — |
| 3 | `POST` | `/v1/engines/ollama/model/check` | `/v1/engines/ollama/model/check` | 检查 Ollama 模型 | OllamaModelCheckReqVO | `Response<Map<String, Boolean>>` | — |
| 4 | `POST` | `/v1/engines/ollama/model/download` | `/v1/engines/ollama/model/download` | 下载 Ollama 模型 | OllamaDownloadReqVO | `Response<DownloadTaskVO>` | — |
| 5 | `GET` | `/v1/engines/ollama/download/progress` | `/v1/engines/ollama/download/progress` | Ollama 下载进度 | query：`taskId` | `Response<DownloadTaskVO>` | — |
| 6 | `POST` | `/v1/engines/ollama/download/task/list` | `/v1/engines/ollama/download/task/list` | Ollama 下载任务列表 | — | `Response<List<DownloadTaskVO>>` | — |
| 7 | `GET` | `/v1/engines/vector-store/types` | `/v1/engines/vector-store/types` | 向量库引擎类型 | — | `Response<List<VectorStoreTypeInfoVO>>` | — |
| 8 | `POST` | `/v1/engines/vector-store/list` | `/v1/engines/vector-store/list` | 向量库实体列表 | — | `Response<List<VectorStoreEntityVO>>` | — |
| 9 | `POST` | `/v1/engines/vector-store/create` | `/v1/engines/vector-store/create` | 新建向量库实体 | EngineSaveReqVO | `Response<VectorStoreEntityVO>` | — |
| 10 | `POST` | `/v1/engines/vector-store/update` | `/v1/engines/vector-store/update` | 修改向量库实体 | EngineSaveReqVO | `Response<VectorStoreEntityVO>` | — |
| 11 | `POST` | `/v1/engines/vector-store/delete` | `/v1/engines/vector-store/delete` | 删除向量库实体 | EngineIdReqVO | `Response<Boolean>` | — |
| 12 | `POST` | `/v1/engines/vector-store/test` | `/v1/engines/vector-store/test` | 向量库连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |
| 13 | `GET` | `/v1/engines/parser/list` | `/v1/engines/parser/list` | 解析引擎列表 | — | `Response<Map<String, Object>>` | — |
| 14 | `GET` | `/v1/engines/parser/config` | `/v1/engines/parser/config` | 解析引擎配置 | — | `Response<ParserEngineConfigVO>` | — |
| 15 | `POST` | `/v1/engines/parser/config/update` | `/v1/engines/parser/config/update` | 保存解析引擎配置 | ParserEngineConfigVO | `Response<ParserEngineConfigVO>` | — |
| 16 | `POST` | `/v1/engines/parser/check` | `/v1/engines/parser/check` | 解析引擎可用性检查 | ParserEngineConfigVO | `Response<Map<String, Object>>` | — |
| 17 | `POST` | `/v1/engines/parser/reconnect` | `/v1/engines/parser/reconnect` | 重连 docreader | ParserReconnectReqVO | `Response<Map<String, Object>>` | — |
| 18 | `POST` | `/v1/engines/storage/list` | `/v1/engines/storage/list` | 存储后端列表 | — | `Response<Map<String, Object>>` | — |
| 19 | `GET` | `/v1/engines/storage/types` | `/v1/engines/storage/types` | 存储后端类型 | — | `Response<List<String>>` | — |
| 20 | `POST` | `/v1/engines/storage/create` | `/v1/engines/storage/create` | 新建存储后端 | StorageBackendSaveReqVO | `Response<StorageBackendVO>` | — |
| 21 | `POST` | `/v1/engines/storage/update` | `/v1/engines/storage/update` | 修改存储后端 | StorageBackendSaveReqVO | `Response<StorageBackendVO>` | — |
| 22 | `POST` | `/v1/engines/storage/delete` | `/v1/engines/storage/delete` | 删除存储后端 | EngineIdReqVO | `Response<Boolean>` | — |
| 23 | `POST` | `/v1/engines/storage/set-default` | `/v1/engines/storage/set-default` | 设默认存储后端 | EngineIdReqVO | `Response<Boolean>` | — |
| 24 | `POST` | `/v1/engines/storage/test` | `/v1/engines/storage/test` | 存储后端连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |
| 25 | `POST` | `/v1/engines/sandbox/config/list` | `/v1/engines/sandbox/config/list` | 沙箱配置列表 | — | `Response<Map<String, Object>>` | — |
| 26 | `POST` | `/v1/engines/sandbox/config/create` | `/v1/engines/sandbox/config/create` | 新建沙箱配置 | SandboxConfigSaveReqVO | `Response<SandboxConfigRecordVO>` | — |
| 27 | `POST` | `/v1/engines/sandbox/config/update` | `/v1/engines/sandbox/config/update` | 修改沙箱配置 | SandboxConfigSaveReqVO | `Response<SandboxConfigRecordVO>` | — |
| 28 | `POST` | `/v1/engines/sandbox/config/delete` | `/v1/engines/sandbox/config/delete` | 删除沙箱配置 | EngineIdReqVO | `Response<Boolean>` | — |
| 29 | `GET` | `/v1/engines/sandbox/config/inventory` | `/v1/engines/sandbox/config/inventory` | 沙箱库存 | query：`id` | `Response<Map<String, Object>>` | — |
| 30 | `POST` | `/v1/engines/sandbox/check` | `/v1/engines/sandbox/check` | 沙箱探活 | SandboxCheckReqVO | `Response<Map<String, Object>>` | — |
| 31 | `POST` | `/v1/engines/sandbox/template/query` | `/v1/engines/sandbox/template/query` | 沙箱模板查询 | SandboxCheckReqVO | `Response<Map<String, Object>>` | — |
| 32 | `POST` | `/v1/engines/web-search/list` | `/v1/engines/web-search/list` | 联网搜索供应商列表 | — | `Response<List<WebSearchProviderVO>>` | — |
| 33 | `GET` | `/v1/engines/web-search/types` | `/v1/engines/web-search/types` | 联网搜索供应商类型 | — | `Response<List<WebSearchProviderTypeInfoVO>>` | — |
| 34 | `POST` | `/v1/engines/web-search/create` | `/v1/engines/web-search/create` | 新建联网搜索供应商 | WebSearchProviderSaveReqVO | `Response<WebSearchProviderVO>` | — |
| 35 | `POST` | `/v1/engines/web-search/update` | `/v1/engines/web-search/update` | 修改联网搜索供应商 | WebSearchProviderSaveReqVO | `Response<WebSearchProviderVO>` | — |
| 36 | `POST` | `/v1/engines/web-search/patch` | `/v1/engines/web-search/patch` | 修改联网搜索供应商展示属性 | WebSearchProviderPatchReqVO | `Response<WebSearchProviderVO>` | — |
| 37 | `POST` | `/v1/engines/web-search/delete` | `/v1/engines/web-search/delete` | 删除联网搜索供应商 | EngineIdReqVO | `Response<Boolean>` | — |
| 38 | `POST` | `/v1/engines/web-search/test` | `/v1/engines/web-search/test` | 联网搜索连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |

### VO 字典

**`CredentialFieldVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `configured` | `Boolean` | 本类 | — |
| `masked` | `String` | 本类 | — |

**`DownloadTaskVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `taskId` | `String` | 本类 | — |
| `modelName` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `progress` | `Integer` | 本类 | — |
| `error` | `String` | 本类 | — |

**`EngineIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |

**`EngineSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `code` | `String` | 本类 | — |
| `category` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `config` | `Map<String, Object>` | 本类 | — |
| `indexConfig` | `Map<String, Object>` | 本类 | — |
| `status` | `String` | 本类 | — |
| `isDefault` | `Boolean` | 本类 | — |

**`EngineTestReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `category` | `String` | 本类 | — |
| `config` | `Map<String, Object>` | 本类 | — |
| `engineType` | `String` | 本类 | — |

**`EngineTestResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `ok` | `Boolean` | 本类 | — |
| `message` | `String` | 本类 | — |
| `statusCode` | `Integer` | 本类 | — |
| `elapsedMs` | `Long` | 本类 | — |
| `bucketCreated` | `Boolean` | 本类 | — |

**`FieldSchemaVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `type` | `String` | 本类 | — |
| `required` | `Boolean` | 本类 | — |
| `sensitive` | `Boolean` | 本类 | — |
| `description` | `String` | 本类 | — |
| `defaultValue` | `Object` | 本类 | — |
| `min` | `Double` | 本类 | — |
| `max` | `Double` | 本类 | — |
| `enumValues` | `List<String>` | 本类 | — |
| `immutable` | `Boolean` | 本类 | — |

**`OllamaDownloadReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `modelName` | `String` | 本类 | — |

**`OllamaModelCheckReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `models` | `List<String>` | 本类 | — |

**`OllamaModelVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `size` | `Long` | 本类 | — |
| `digest` | `String` | 本类 | — |
| `modifiedAt` | `String` | 本类 | — |

**`OllamaStatusVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `available` | `Boolean` | 本类 | — |
| `version` | `String` | 本类 | — |
| `error` | `String` | 本类 | — |
| `baseUrl` | `String` | 本类 | — |

**`ParserEngineConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `docreaderAddr` | `String` | 本类 | — |
| `docreaderTransport` | `String` | 本类 | — |
| `mineruEndpoint` | `String` | 本类 | — |
| `mineruApiKey` | `String` | 本类 | — |
| `mineruServerApiKey` | `String` | 本类 | — |
| `mineruTier` | `String` | 本类 | — |
| `mineruModel` | `String` | 本类 | — |
| `mineruEffort` | `String` | 本类 | — |
| `mineruVlmServerUrl` | `String` | 本类 | — |
| `mineruEnableFormula` | `Boolean` | 本类 | — |
| `mineruEnableTable` | `Boolean` | 本类 | — |
| `mineruParseMethod` | `String` | 本类 | — |
| `mineruEnableOcr` | `Boolean` | 本类 | — |
| `mineruLanguage` | `String` | 本类 | — |
| `mineruCloudModel` | `String` | 本类 | — |
| `mineruCloudEnableFormula` | `Boolean` | 本类 | — |
| `mineruCloudEnableTable` | `Boolean` | 本类 | — |
| `mineruCloudEnableOcr` | `Boolean` | 本类 | — |
| `mineruCloudLanguage` | `String` | 本类 | — |
| `paddleocrVlEndpoint` | `String` | 本类 | — |
| `paddleocrVlUseSealRecognition` | `Boolean` | 本类 | — |
| `paddleocrVlUseChartRecognition` | `Boolean` | 本类 | — |
| `paddleocrVlCloudToken` | `String` | 本类 | — |
| `paddleocrVlCloudModel` | `String` | 本类 | — |
| `paddleocrVlCloudUseSealRecognition` | `Boolean` | 本类 | — |
| `paddleocrVlCloudUseChartRecognition` | `Boolean` | 本类 | — |

**`ParserReconnectReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `addr` | `String` | 本类 | — |

**`SandboxCheckReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `config` | `Map<String, Object>` | 本类 | — |
| `configId` | `String` | 本类 | — |
| `deep` | `Boolean` | 本类 | — |
| `ensureStandard` | `Boolean` | 本类 | — |
| `replaceStandard` | `Boolean` | 本类 | — |
| `ensureDesktop` | `Boolean` | 本类 | — |
| `replaceDesktop` | `Boolean` | 本类 | — |

**`SandboxConfigRecordVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `sandboxType` | `String` | 本类 | — |
| `config` | `Map<String, Object>` | 本类 | — |
| `createdAt` | `String` | 本类 | — |
| `updatedAt` | `String` | 本类 | — |

**`SandboxConfigSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `sandboxType` | `String` | 本类 | — |
| `config` | `Map<String, Object>` | 本类 | — |

**`StorageBackendConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `mode` | `String` | 本类 | — |
| `endpoint` | `String` | 本类 | — |
| `region` | `String` | 本类 | — |
| `accessKeyId` | `String` | 本类 | — |
| `secretAccessKey` | `String` | 本类 | — |
| `bucketName` | `String` | 本类 | — |
| `pathPrefix` | `String` | 本类 | — |
| `appId` | `String` | 本类 | — |
| `useSsl` | `Boolean` | 本类 | — |
| `forcePathStyle` | `Boolean` | 本类 | — |
| `useTempBucket` | `Boolean` | 本类 | — |
| `tempBucketName` | `String` | 本类 | — |
| `tempRegion` | `String` | 本类 | — |

**`StorageBackendSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `config` | `StorageBackendConfigVO` | 本类 | — |
| `status` | `String` | 本类 | — |
| `isDefault` | `Boolean` | 本类 | — |

**`StorageBackendVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `config` | `StorageBackendConfigVO` | 本类 | — |
| `source` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `legacyAlias` | `Boolean` | 本类 | — |
| `createdAt` | `String` | 本类 | — |
| `updatedAt` | `String` | 本类 | — |

**`VectorStoreEntityVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `engineType` | `String` | 本类 | — |
| `connectionConfig` | `Map<String, Object>` | 本类 | — |
| `indexConfig` | `Map<String, Object>` | 本类 | — |
| `source` | `String` | 本类 | — |
| `readonly` | `Boolean` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `createdAt` | `String` | 本类 | — |
| `updatedAt` | `String` | 本类 | — |

**`VectorStoreTypeInfoVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `type` | `String` | 本类 | — |
| `displayName` | `String` | 本类 | — |
| `connectionFields` | `List<FieldSchemaVO>` | 本类 | — |
| `indexFields` | `List<FieldSchemaVO>` | 本类 | — |

**`WebSearchProviderPatchReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `isDefault` | `Boolean` | 本类 | — |

**`WebSearchProviderSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `parameters` | `Map<String, Object>` | 本类 | — |
| `isDefault` | `Boolean` | 本类 | — |

**`WebSearchProviderTypeInfoVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `requiresApiKey` | `Boolean` | 本类 | — |
| `supportsOptionalApiKey` | `Boolean` | 本类 | — |
| `requiresEngineId` | `Boolean` | 本类 | — |
| `requiresBaseUrl` | `Boolean` | 本类 | — |
| `supportsProxy` | `Boolean` | 本类 | — |
| `description` | `String` | 本类 | — |
| `docsUrl` | `String` | 本类 | — |
| `clients` | `List<String>` | 本类 | — |

**`WebSearchProviderVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `parameters` | `Map<String, Object>` | 本类 | — |
| `isDefault` | `Boolean` | 本类 | — |
| `credentials` | `Map<String, CredentialFieldVO>` | 本类 | — |
| `createdAt` | `String` | 本类 | — |
| `updatedAt` | `String` | 本类 | — |

---

## `ToolboxMcpServiceController` —— 工具箱 · MCP 服务

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxMcpServiceController.java`
- **旧 base**：`/v1/mcp-services` · **新 base**：见下表「新路径」列
- **端点数**：9

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/mcp-services/list` | `/v1/mcp-services/list` | MCP 服务列表 | — | `Response<List<McpServiceVO>>` | — |
| 2 | `POST` | `/v1/mcp-services/detail` | `/v1/mcp-services/detail` | MCP 服务详情 | McpServiceIdReqVO | `Response<McpServiceVO>` | — |
| 3 | `POST` | `/v1/mcp-services/create` | `/v1/mcp-services/create` | 新建 MCP 服务 | McpServiceSaveReqVO | `Response<McpServiceVO>` | — |
| 4 | `POST` | `/v1/mcp-services/update` | `/v1/mcp-services/update` | 修改 MCP 服务 | McpServiceSaveReqVO | `Response<McpServiceVO>` | — |
| 5 | `POST` | `/v1/mcp-services/delete` | `/v1/mcp-services/delete` | 删除 MCP 服务 | McpServiceIdReqVO | `Response<Boolean>` | — |
| 6 | `POST` | `/v1/mcp-services/test` | `/v1/mcp-services/test` | MCP 服务连通性测试 | McpServiceTestReqVO | `Response<McpTestResultVO>` | — |
| 7 | `POST` | `/v1/mcp-services/tool/list` | `/v1/mcp-services/tool/list` | MCP 服务工具清单 | McpServiceIdReqVO | `Response<List<McpToolVO>>` | — |
| 8 | `POST` | `/v1/mcp-services/credential/update` | `/v1/mcp-services/credential/update` | 配置 MCP 服务凭据 | McpCredentialUpdateReqVO | `Response<Map<String, CredentialFieldVO>>` | — |
| 9 | `POST` | `/v1/mcp-services/credential/delete` | `/v1/mcp-services/credential/delete` | 删除 MCP 服务凭据 | McpCredentialDeleteReqVO | `Response<Boolean>` | — |

### VO 字典

**`CredentialFieldVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `configured` | `Boolean` | 本类 | — |
| `masked` | `String` | 本类 | — |

**`McpAdvancedConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `timeout` | `Integer` | 本类 | — |
| `retryCount` | `Integer` | 本类 | — |
| `retryDelay` | `Integer` | 本类 | — |

**`McpAuthConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `authType` | `String` | 本类 | — |
| `apiKey` | `String` | 本类 | — |
| `apiKeyHeader` | `String` | 本类 | — |
| `token` | `String` | 本类 | — |
| `customHeaders` | `Map<String, String>` | 本类 | — |
| `scopes` | `List<String>` | 本类 | — |
| `authServerMetadataUrl` | `String` | 本类 | — |
| `clientId` | `String` | 本类 | — |
| `clientSecret` | `String` | 本类 | — |

**`McpCatalogVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `toolCount` | `Integer` | 本类 | — |
| `stale` | `Boolean` | 本类 | — |
| `syncedAt` | `String` | 本类 | — |

**`McpCredentialDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `field` | `String` | 本类 | — |

**`McpCredentialUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `body` | `Map<String, String>` | 本类 | — |

**`McpResourceVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `uri` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `mimeType` | `String` | 本类 | — |

**`McpServiceIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |

**`McpServiceSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `usageInstructions` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `transportType` | `String` | 本类 | — |
| `url` | `String` | 本类 | — |
| `headers` | `Map<String, String>` | 本类 | — |
| `authConfig` | `McpAuthConfigVO` | 本类 | — |
| `advancedConfig` | `McpAdvancedConfigVO` | 本类 | — |
| `stdioConfig` | `McpStdioConfigVO` | 本类 | — |
| `envVars` | `Map<String, String>` | 本类 | — |

**`McpServiceTestReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `parameters` | `McpServiceSaveReqVO` | 本类 | — |

**`McpServiceVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `usageInstructions` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `transportType` | `String` | 本类 | — |
| `url` | `String` | 本类 | — |
| `headers` | `Map<String, String>` | 本类 | — |
| `authConfig` | `McpAuthConfigVO` | 本类 | — |
| `advancedConfig` | `McpAdvancedConfigVO` | 本类 | — |
| `stdioConfig` | `McpStdioConfigVO` | 本类 | — |
| `envVars` | `Map<String, String>` | 本类 | — |
| `isBuiltin` | `Boolean` | 本类 | — |
| `credentials` | `Map<String, CredentialFieldVO>` | 本类 | — |
| `createTime` | `String` | 本类 | — |
| `updateTime` | `String` | 本类 | — |
| `catalog` | `McpCatalogVO` | 本类 | — |

**`McpStdioConfigVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `command` | `String` | 本类 | — |
| `args` | `List<String>` | 本类 | — |

**`McpTestResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `success` | `Boolean` | 本类 | — |
| `message` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `oauthRequired` | `Boolean` | 本类 | — |
| `tools` | `List<McpToolVO>` | 本类 | — |
| `resources` | `List<McpResourceVO>` | 本类 | — |

**`McpToolVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `inputSchema` | `Map<String, Object>` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |

---

## `ToolboxModelController` —— 工具箱 · 模型清单

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxModelController.java`
- **旧 base**：`/v1/models` · **新 base**：见下表「新路径」列
- **端点数**：6

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/models` | `/v1/models` | 新建模型 | — | `Response<List<ModelInfo>>` | — |
| 2 | `POST` | `/v1/models/create` | `/v1/models/create` | 新建模型 | ModelSaveReqVO | `Response<ModelInfoVO>` | — |
| 3 | `POST` | `/v1/models/update` | `/v1/models/update` | 修改模型 | ModelSaveReqVO | `Response<ModelInfoVO>` | — |
| 4 | `POST` | `/v1/models/delete` | `/v1/models/delete` | 删除模型 | ModelCodeReqVO | `Response<Boolean>` | — |
| 5 | `POST` | `/v1/models/credential/update` | `/v1/models/credential/update` | 配置模型凭据 | ModelCredentialUpdateReqVO | `Response<Map<String, CredentialFieldVO>>` | — |
| 6 | `POST` | `/v1/models/credential/status` | `/v1/models/credential/status` | 查询模型凭据状态 | ModelCodeReqVO | `Response<Map<String, CredentialFieldVO>>` | — |

### VO 字典

**`CredentialFieldVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `configured` | `Boolean` | 本类 | — |
| `masked` | `String` | 本类 | — |

**`ModelCodeReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `code` | `String` | 本类 | — |

**`ModelCredentialUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `code` | `String` | 本类 | — |
| `body` | `Map<String, String>` | 本类 | — |

**`ModelInfoVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `webSearch` | `Boolean` | 本类 | — |

**`ModelSaveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `apiKey` | `String` | 本类 | — |
| `baseUrl` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `webSearch` | `Boolean` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |

---

## `PromptTemplateController` —— 对话 · 提示词模板

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptTemplateController.java`
- **旧 base**：`/v1/prompt-templates` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/prompt-templates/generateStream` | `/v1/prompt-templates/generateStream` | — | query：`template`、`model`、`system` | `SseEmitter` | — |
| 2 | `POST` | `/v1/prompt-templates/generate` | `/v1/prompt-templates/generate` | — | Map | `String` | — |
| 3 | `GET` | `/v1/prompt-templates/template` | `/v1/prompt-templates/template` | — | query：`template`、`system` | `Map<String, Object>` | — |
| 4 | `GET` | `/v1/prompt-templates/templates` | `/v1/prompt-templates/templates` | — | — | `List<Map<String, Object>>` | — |

---

## `PromptController` —— 对话 · Prompt 与消息角色

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/controller/PromptController.java`
- **旧 base**：`/v1/prompts` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/prompts` | `/v1/prompts` | — | query：`message`、`system`、`model`、`temperature`、`maxTokens` | `Map<String, Object>` | — |
| 2 | `GET` | `/v1/prompts/roles` | `/v1/prompts/roles` | — | — | `List<PromptSupport.RoleDoc>` | — |
| 3 | `GET` | `/v1/prompts/generate` | `/v1/prompts/generate` | — | query：`message`、`system`、`model`、`temperature`、`maxTokens` | `String` | — |
| 4 | `GET` | `/v1/prompts/generateStream` | `/v1/prompts/generateStream` | — | query：`message`、`system`、`model`、`temperature`、`maxTokens` | `SseEmitter` | — |

---

## `ToolboxSkillController` —— 工具箱 · 技能

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxSkillController.java`
- **旧 base**：`/v1/skills` · **新 base**：见下表「新路径」列
- **端点数**：7

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/skills/list` | `/v1/skills/list` | 技能清单 | SkillListReqVO | `Response<SkillListVO>` | — |
| 2 | `POST` | `/v1/skills/catalog/list` | `/v1/skills/catalog/list` | 技能目录清单 | — | `Response<List<SkillCatalogItemVO>>` | — |
| 3 | `POST` | `/v1/skills/catalog/register` | `/v1/skills/catalog/register` | 注册技能包 | SkillRegisterReqVO | `Response<SkillRegisterResultVO>` | — |
| 4 | `POST` | `/v1/skills/catalog/install` | `/v1/skills/catalog/install` | 安装技能 | SkillInstallReqVO | `Response<Map<String, Object>>` | — |
| 5 | `POST` | `/v1/skills/catalog/delete` | `/v1/skills/catalog/delete` | 删除技能 | SkillCatalogIdReqVO | `Response<Boolean>` | — |
| 6 | `POST` | `/v1/skills/file/list` | `/v1/skills/file/list` | 技能包文件清单 | SkillCatalogIdReqVO | `Response<List<SkillFileVO>>` | — |
| 7 | `GET` | `/v1/skills/file/content` | `/v1/skills/file/content` | 技能包文件内容 | query：`catalogId`、`path` | `Response<SkillFileContentVO>` | — |

### VO 字典

**`SkillCatalogIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `catalogId` | `String` | 本类 | — |

**`SkillCatalogItemVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `version` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `bundleSha256` | `String` | 本类 | — |
| `createTime` | `String` | 本类 | — |
| `updateTime` | `String` | 本类 | — |
| `installations` | `List<SkillInstallVO>` | 本类 | — |

**`SkillFileContentVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `path` | `String` | 本类 | — |
| `size` | `Long` | 本类 | — |
| `encoding` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |
| `mediaType` | `String` | 本类 | — |
| `truncated` | `Boolean` | 本类 | — |
| `binary` | `Boolean` | 本类 | — |

**`SkillFileVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `path` | `String` | 本类 | — |
| `size` | `Long` | 本类 | — |

**`SkillInfoVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |

**`SkillInstallReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `catalogId` | `String` | 本类 | — |
| `sandboxConfigIds` | `List<String>` | 本类 | — |
| `sandboxConfigNames` | `Map<String, String>` | 本类 | — |

**`SkillInstallVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `skillId` | `String` | 本类 | — |
| `sandboxConfigId` | `String` | 本类 | — |
| `sandboxConfigName` | `String` | 本类 | — |
| `sandboxType` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `error` | `String` | 本类 | — |
| `version` | `String` | 本类 | — |
| `bundleSha256` | `String` | 本类 | — |
| `served` | `Map<String, String>` | 本类 | — |
| `updateTime` | `String` | 本类 | — |

**`SkillListReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `sandboxConfigId` | `String` | 本类 | — |

**`SkillListVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `skills` | `List<SkillInfoVO>` | 本类 | — |
| `skillsAvailable` | `Boolean` | 本类 | — |

**`SkillRegisterReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `source` | `String` | 本类 | — |

**`SkillRegisterResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `version` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |

---

## `ToolboxToolsController` —— 工具箱 · 工具目录

- **模块**：`smartqa-catalog` · **文件**：`smartqa-catalog/src/main/java/com/smartqa/catalog/toolbox/controller/ToolboxToolsController.java`
- **旧 base**：`/v1/tools` · **新 base**：见下表「新路径」列
- **端点数**：3

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/tools/catalog` | `/v1/tools/catalog` | 工具目录 | — | `Response<ToolCatalogVO>` | — |
| 2 | `GET` | `/v1/tools/selection` | `/v1/tools/selection` | 查询工具选择 | — | `Response<String>` | — |
| 3 | `POST` | `/v1/tools/selection` | `/v1/tools/selection` | 保存工具选择 | ToolSelectionReqVO | `Response<String>` | — |

### VO 字典

**`AvailableToolVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `label` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `group` | `String` | 本类 | — |
| `danger` | `Boolean` | 本类 | — |
| `requirement` | `ToolRequirementVO` | 本类 | — |
| `defaultEnabled` | `Boolean` | 本类 | — |
| `available` | `Boolean` | 本类 | — |
| `unavailableReason` | `String` | 本类 | — |
| `connector` | `String` | 本类 | — |

**`ToolCatalogVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `tools` | `List<AvailableToolVO>` | 本类 | — |
| `defaultTools` | `List<String>` | 本类 | — |
| `switchManagedTools` | `List<String>` | 本类 | — |

**`ToolRequirementVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `anyOf` | `List<String>` | 本类 | — |
| `allOf` | `List<String>` | 本类 | — |

**`ToolSelectionReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `tools` | `String` | 本类 | — |

---

## `ArtifactController` —— 产物库

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/artifact/controller/ArtifactController.java`
- **旧 base**：`/v1/artifacts` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/artifacts/list` | `/v1/artifacts/list` | 产物列表 | ArtifactListReqVO | `PageResponse<ArtifactVO>` | — |
| 2 | `POST` | `/v1/artifacts/delete` | `/v1/artifacts/delete` | 删除产物 | ArtifactDeleteReqVO | `Response<ArtifactDeleteResultVO>` | — |
| 3 | `GET` | `/v1/artifacts/download` | `/v1/artifacts/download` | 下载产物 | query：`id`、`sessionId`、`messageId`、`index` | `ResponseEntity<byte[]>` | — |
| 4 | `GET` | `/v1/artifacts/content` | `/v1/artifacts/content` | 产物内容预览 | query：`id`、`sessionId`、`messageId`、`index` | `Response<ArtifactContentVO>` | — |
| 5 | `GET` | `/v1/artifacts/categories` | `/v1/artifacts/categories` | 产物分类扩展名 | — | `Response<List<String>>` | — |

### VO 字典

**`ArtifactContentVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `fileName` | `String` | 本类 | — |
| `fileType` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |

**`ArtifactDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `sessionId` | `String` | 本类 | — |
| `messageId` | `String` | 本类 | — |
| `index` | `Integer` | 本类 | — |

**`ArtifactDeleteResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `fileName` | `String` | 本类 | — |
| `deleted` | `Integer` | 本类 | — |

**`ArtifactListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `keyword` | `String` | 本类 | — |
| `fileTypes` | `List<String>` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`ArtifactVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `sessionId` | `String` | 本类 | — |
| `sessionTitle` | `String` | 本类 | — |
| `messageId` | `String` | 本类 | — |
| `index` | `Integer` | 本类 | — |
| `handle` | `String` | 本类 | — |
| `fileName` | `String` | 本类 | — |
| `fileType` | `String` | 本类 | — |
| `fileSize` | `Long` | 本类 | — |
| `sourcePath` | `String` | 本类 | — |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `versionCount` | `Integer` | 本类 | — |

---

## `AutomationController` —— 自动化 · 定时任务

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/AutomationController.java`
- **旧 base**：`/v1/automations` · **新 base**：见下表「新路径」列
- **端点数**：15

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/automations/options` | `/v1/automations/options` | 枚举取值域 | — | `Response<Map<String, Object>>` | — |
| 2 | `POST` | `/v1/automations/list` | `/v1/automations/list` | 自动化任务列表 | AutomationListReqVO | `PageResponse<AutomationVO>` | — |
| 3 | `POST` | `/v1/automations/detail` | `/v1/automations/detail` | 自动化任务详情 | AutomationIdReqVO | `Response<AutomationVO>` | — |
| 4 | `POST` | `/v1/automations/create` | `/v1/automations/create` | 新建自动化任务 | AutomationCreateReqVO | `Response<AutomationVO>` | — |
| 5 | `POST` | `/v1/automations/update` | `/v1/automations/update` | 编辑自动化任务 | AutomationUpdateReqVO | `Response<AutomationVO>` | — |
| 6 | `POST` | `/v1/automations/delete` | `/v1/automations/delete` | 删除自动化任务 | AutomationIdReqVO | `Response<Boolean>` | — |
| 7 | `POST` | `/v1/automations/pause` | `/v1/automations/pause` | 暂停自动化任务 | AutomationIdReqVO | `Response<AutomationVO>` | — |
| 8 | `POST` | `/v1/automations/resume` | `/v1/automations/resume` | 恢复自动化任务 | AutomationIdReqVO | `Response<AutomationVO>` | — |
| 9 | `POST` | `/v1/automations/run` | `/v1/automations/run` | 立即运行自动化任务 | AutomationIdReqVO | `Response<AutomationRunVO>` | — |
| 10 | `POST` | `/v1/automations/validate-trigger` | `/v1/automations/validate-trigger` | 校验触发条件 | AutomationValidateTriggerReqVO | `Response<ValidateTriggerResultVO>` | — |
| 11 | `POST` | `/v1/automations/runs/list` | `/v1/automations/runs/list` | 自动化运行历史 | AutomationRunsListReqVO | `PageResponse<AutomationRunVO>` | — |
| 12 | `POST` | `/v1/automations/run/cancel` | `/v1/automations/run/cancel` | 取消一次运行 | AutomationRunCancelReqVO | `Response<AutomationRunVO>` | — |
| 13 | `POST` | `/v1/automations/grant/list` | `/v1/automations/grant/list` | 自动化授权列表 | AutomationIdReqVO | `Response<List<AutomationGrantVO>>` | — |
| 14 | `POST` | `/v1/automations/grant/create` | `/v1/automations/grant/create` | 新增自动化授权 | AutomationGrantCreateReqVO | `Response<AutomationGrantVO>` | — |
| 15 | `POST` | `/v1/automations/grant/delete` | `/v1/automations/grant/delete` | 撤销自动化授权 | AutomationGrantDeleteReqVO | `Response<Boolean>` | — |

### VO 字典

**`AutomationCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `instruction` | `String` | 本类 | — |
| `trigger` | `AutomationTriggerVO` | 本类 | — |
| `sessionMode` | `String` | 本类 | — |
| `carryLastResult` | `Boolean` | 本类 | — |
| `misfirePolicy` | `String` | 本类 | — |
| `overlapPolicy` | `String` | 本类 | — |
| `accessLevel` | `String` | 本类 | — |
| `approvalTimeoutMinutes` | `Integer` | 本类 | — |
| `limits` | `AutomationLimitsVO` | 本类 | — |
| `notifyOnSuccess` | `Boolean` | 本类 | — |

**`AutomationGrantCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `promptId` | `String` | 本类 | — |

**`AutomationGrantDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `grantId` | `String` | 本类 | — |

**`AutomationGrantVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `grantKey` | `String` | 本类 | — |
| `label` | `String` | 本类 | — |
| `risk` | `String` | 本类 | — |
| `promptId` | `String` | 本类 | — |
| `createTime` | `String` | 本类 | — |
| `lastUsedAt` | `String` | 本类 | — |
| `lapse` | `String` | 本类 | — |

**`AutomationIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |

**`AutomationLimitsVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `maxDurationMinutes` | `Integer` | 本类 | — |

**`AutomationListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `enabled` | `Boolean` | 本类 | — |
| `keyword` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`AutomationRunCancelReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `runId` | `String` | 本类 | — |

**`AutomationRunVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `automationId` | `String` | 本类 | — |
| `scheduledAt` | `String` | 本类 | — |
| `triggerKind` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `sessionId` | `String` | 本类 | — |
| `userMessageId` | `String` | 本类 | — |
| `assistantMessageId` | `String` | 本类 | — |
| `pendingPromptId` | `String` | 本类 | — |
| `cancelRequested` | `Boolean` | 本类 | — |
| `answer` | `String` | 本类 | — |
| `error` | `String` | 本类 | — |
| `startedAt` | `String` | 本类 | — |
| `finishedAt` | `String` | 本类 | — |
| `createTime` | `String` | 本类 | — |

**`AutomationRunsListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`AutomationTriggerVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `type` | `String` | 本类 | — |
| `expr` | `String` | 本类 | — |
| `at` | `String` | 本类 | — |
| `timezone` | `String` | 本类 | — |

**`AutomationUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `instruction` | `String` | 本类 | — |
| `trigger` | `AutomationTriggerVO` | 本类 | — |
| `sessionMode` | `String` | 本类 | — |
| `carryLastResult` | `Boolean` | 本类 | — |
| `misfirePolicy` | `String` | 本类 | — |
| `overlapPolicy` | `String` | 本类 | — |
| `accessLevel` | `String` | 本类 | — |
| `approvalTimeoutMinutes` | `Integer` | 本类 | — |
| `limits` | `AutomationLimitsVO` | 本类 | — |
| `notifyOnSuccess` | `Boolean` | 本类 | — |

**`AutomationVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `modelId` | `String` | 本类 | — |
| `instruction` | `String` | 本类 | — |
| `trigger` | `AutomationTriggerVO` | 本类 | — |
| `sessionMode` | `String` | 本类 | — |
| `persistentSessionId` | `String` | 本类 | — |
| `carryLastResult` | `Boolean` | 本类 | — |
| `misfirePolicy` | `String` | 本类 | — |
| `overlapPolicy` | `String` | 本类 | — |
| `accessLevel` | `String` | 本类 | — |
| `approvalTimeoutMinutes` | `Integer` | 本类 | — |
| `limits` | `AutomationLimitsVO` | 本类 | — |
| `notifyOnSuccess` | `Boolean` | 本类 | — |
| `nextRunAt` | `String` | 本类 | — |
| `lastRunAt` | `String` | 本类 | — |
| `lastSuccessAt` | `String` | 本类 | — |
| `lastRunStatus` | `String` | 本类 | — |
| `activeRunStatus` | `String` | 本类 | — |
| `consecutiveFailures` | `Integer` | 本类 | — |
| `pausedReason` | `String` | 本类 | — |
| `createTime` | `String` | 本类 | — |
| `updateTime` | `String` | 本类 | — |

**`AutomationValidateTriggerReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `trigger` | `AutomationTriggerVO` | 本类 | — |

**`ValidateTriggerResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `nextRuns` | `List<String>` | 本类 | — |

---

## `ChatClientController` —— 对话 · ChatClient + 会话记忆

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatClientController.java`
- **旧 base**：`/v1/chat` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/chat/generate` | `/v1/chat/generate` | — | query：`message`、`chatId`、`system`、`tools` | `String` | — |
| 2 | `GET` | `/v1/chat/generateStream` | `/v1/chat/generateStream` | — | query：`message`、`chatId`、`system`、`tools` | `SseEmitter` | — |
| 3 | `GET` | `/v1/chat/tools` | `/v1/chat/tools` | — | — | `List<ToolRegistry.ToolInfo>` | — |
| 4 | `GET` | `/v1/chat/chats/{chatId}` | `/v1/chat/chats/{chatId}` | — | — | `List<Map<String, Object>>` | — |
| 5 | `POST` | `/v1/chat/feedback` | `/v1/chat/feedback` | — | Map | `Map<String, Object>` | — |

---

## `ChatCompletionController` —— 对话 · 流式对话

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatCompletionController.java`
- **旧 base**：`/v1/chat` · **新 base**：见下表「新路径」列
- **端点数**：1

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/chat/completions` | `/v1/chat/completions` | — | AiChatReqVO | `SseEmitter` | — |

### VO 字典

**`AiChatReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `message` | `String` | 本类 | — |
| `chatId` | `String` | 本类 | — |
| `modelName` | `String` | 本类 | — |
| `networkSearch` | `Boolean` | 本类 | — |
| `temperature` | `Double` | 本类 | — |
| `tools` | `String` | 本类 | — |
| `agentId` | `Long` | 本类 | — |

---

## `ChatController` —— 对话 · ChatModel 直连

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ChatController.java`
- **旧 base**：`/v1/chat-models` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/chat-models/generate` | `/v1/chat-models/generate` | — | query：`message`、`model` | `String` | — |
| 2 | `GET` | `/v1/chat-models/generateStream` | `/v1/chat-models/generateStream` | — | query：`message`、`model` | `SseEmitter` | — |

---

## `CustomerChatController` —— AI 客服 · 问答

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/CustomerChatController.java`
- **旧 base**：`/v1/customer-services` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/customer-services/md/search` | `/v1/customer-services/md/search` | 检索知识库 | CustomerChatReqVO | `Response<List<RagHitVO>>` | — |
| 2 | `POST` | `/v1/customer-services/chat` | `/v1/customer-services/chat` | AI 客服问答 | CustomerChatReqVO | `SseEmitter` | — |

### VO 字典

**`CustomerChatReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `question` | `String` | 本类 | — |
| `chatId` | `String` | 本类 | — |
| `kbId` | `Long` | 本类 | — |
| `model` | `String` | 本类 | — |
| `topK` | `Integer` | 本类 | — |
| `temperature` | `Double` | 本类 | — |

---

## `ManualMemoryController` —— 对话 · 手写聊天记忆

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/ManualMemoryController.java`
- **旧 base**：`/v1/manual-memories` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/manual-memories/generate` | `/v1/manual-memories/generate` | — | query：`message`、`chatId`、`system`、`model` | `String` | — |
| 2 | `GET` | `/v1/manual-memories/generateStream` | `/v1/manual-memories/generateStream` | — | query：`message`、`chatId`、`system`、`model` | `SseEmitter` | — |
| 3 | `GET` | `/v1/manual-memories/chats` | `/v1/manual-memories/chats` | — | — | `List<Map<String, Object>>` | — |
| 4 | `GET` | `/v1/manual-memories/chats/{chatId}` | `/v1/manual-memories/chats/{chatId}` | — | — | `List<Map<String, Object>>` | — |
| 5 | `DELETE` | `/v1/manual-memories/chats/{chatId}` | `/v1/manual-memories/chats/{chatId}` | — | — | `Map<String, Object>` | — |

---

## `McpChatClientController` —— 对话 · MCP 工具

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/McpChatClientController.java`
- **旧 base**：`/v1/mcp-chats` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/mcp-chats/generateStream` | `/v1/mcp-chats/generateStream` | — | query：`message`、`chatId`、`system`、`tools` | `SseEmitter` | — |
| 2 | `GET` | `/v1/mcp-chats/generate` | `/v1/mcp-chats/generate` | — | query：`message`、`chatId`、`system`、`tools` | `String` | — |

---

## `NotificationController` —— 站内通知

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/automation/controller/NotificationController.java`
- **旧 base**：`/v1/notifications` · **新 base**：见下表「新路径」列
- **端点数**：3

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/notifications/list` | `/v1/notifications/list` | 站内通知列表 | — | `Response<NotificationListVO>` | — |
| 2 | `POST` | `/v1/notifications/read` | `/v1/notifications/read` | 通知全部已读 | — | `Response<Integer>` | — |
| 3 | `POST` | `/v1/notifications/delete` | `/v1/notifications/delete` | 删除通知 | NotificationDeleteReqVO | `Response<Integer>` | — |

### VO 字典

**`NotificationDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `ids` | `List<Long>` | 本类 | — |

**`NotificationListVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `items` | `List<NotificationVO>` | 本类 | — |
| `pending` | `List<PendingNotificationVO>` | 本类 | — |
| `unread` | `long` | 本类 | — |
| `readCount` | `long` | 本类 | — |
| `nextCursor` | `String` | 本类 | — |

**`NotificationVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `kind` | `String` | 本类 | — |
| `title` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |
| `payload` | `Map<String, Object>` | 本类 | — |
| `read` | `Boolean` | 本类 | — |
| `createTime` | `String` | 本类 | — |

**`PendingNotificationVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `title` | `String` | 本类 | — |
| `kind` | `String` | 本类 | — |
| `link` | `String` | 本类 | — |
| `createTime` | `String` | 本类 | — |

---

## `StructuredOutputController` —— 对话 · 结构化输出

- **模块**：`smartqa-chat` · **文件**：`smartqa-chat/src/main/java/com/smartqa/chat/controller/StructuredOutputController.java`
- **旧 base**：`/v1/structured-outputs` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/structured-outputs/actor/films` | `/v1/structured-outputs/actor/films` | — | query：`name`、`model` | `ActorFilmography` | — |
| 2 | `GET` | `/v1/structured-outputs/language-info` | `/v1/structured-outputs/language-info` | — | query：`lang`、`model` | `Map<String, Object>` | — |
| 3 | `GET` | `/v1/structured-outputs/city-list` | `/v1/structured-outputs/city-list` | — | query：`country`、`model` | `List<String>` | — |
| 4 | `GET` | `/v1/structured-outputs/book-info` | `/v1/structured-outputs/book-info` | — | query：`name`、`model` | `Book` | — |

---

## `KnowledgeFileController` —— 知识库文件

- **模块**：`smartqa-knowledge` · **文件**：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/controller/KnowledgeFileController.java`
- **旧 base**：`/v1/files` · **新 base**：见下表「新路径」列
- **端点数**：11

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/files/md/upload` | `/v1/files/md/upload` | 上传问答文件 | query：`kbId` | `Response<MdUploadRspVO>` | — |
| 2 | `POST` | `/v1/files/check` | `/v1/files/check` | 文件检查（秒传/断点续传） | CheckFileReqVO | `Response<CheckFileRspVO>` | — |
| 3 | `POST` | `/v1/files/upload-chunk` | `/v1/files/upload-chunk` | 分片上传 | query：`fileMd5`、`chunkNumber`、`totalChunks`、`fileSize`、`chunkSize`、`fileName`、`kbId` | `Response<ChunkUploadRspVO>` | — |
| 4 | `POST` | `/v1/files/merge-chunk` | `/v1/files/merge-chunk` | 分片合并 | MergeFileReqVO | `Response<MergeFileRspVO>` | — |
| 5 | `POST` | `/v1/files/list` | `/v1/files/list` | 查询问答文件列表 | — | `PageResponse<MdFileVO>` | — |
| 6 | `POST` | `/v1/files/remark` | `/v1/files/remark` | 修改问答文件备注 | MdRemarkReqVO | `Response<Boolean>` | — |
| 7 | `POST` | `/v1/files/re-vectorize` | `/v1/files/re-vectorize` | 重新切分并向量化 | MdReVectorizeReqVO | `Response<Boolean>` | — |
| 8 | `POST` | `/v1/files/delete` | `/v1/files/delete` | 删除问答文件 | MdDeleteReqVO | `Response<Boolean>` | — |
| 9 | `POST` | `/v1/files/delete-upload` | `/v1/files/delete-upload` | 删除上传会话 | UploadDeleteReqVO | `Response<Boolean>` | — |
| 10 | `GET` | `/v1/files/{id}/content` | `/v1/files/{id}/content` | 文件内容预览 | query：`{id}` | `Response<FileContentVO>` | — |
| 11 | `GET` | `/v1/files/{id}/status` | `/v1/files/{id}/status` | 文件处理状态 | query：`{id}` | `Response<FileStatusVO>` | — |

### VO 字典

**`CheckFileReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `fileMd5` | `String` | 本类 | — |
| `kbId` | `Long` | 本类 | — |

**`CheckFileRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `exists` | `Boolean` | 本类 | — |
| `needUpload` | `Boolean` | 本类 | — |
| `needMerge` | `Boolean` | 本类 | — |
| `uploadedChunks` | `List<Integer>` | 本类 | — |
| `totalChunks` | `Integer` | 本类 | — |
| `uploadId` | `String` | 本类 | — |

**`ChunkUploadRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `uploadId` | `String` | 本类 | — |
| `chunkNumber` | `Integer` | 本类 | — |
| `uploadedChunks` | `Integer` | 本类 | — |
| `totalChunks` | `Integer` | 本类 | — |

**`FileContentVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `originalFileName` | `String` | 本类 | — |
| `fileType` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |

**`FileStatusVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `status` | `Integer` | 本类 | — |
| `statusDesc` | `String` | 本类 | — |
| `chunkCount` | `Integer` | 本类 | — |
| `vectorCount` | `Integer` | 本类 | — |
| `errorMsg` | `String` | 本类 | — |

**`MdDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

**`MdFileVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `recordType` | `String` | 本类 | — |
| `id` | `Long` | 本类 | — |
| `originalFileName` | `String` | 本类 | — |
| `newFileName` | `String` | 本类 | — |
| `fileSize` | `Long` | 本类 | — |
| `fileSizeText` | `String` | 本类 | — |
| `fileHash` | `String` | 本类 | — |
| `fileMd5` | `String` | 本类 | — |
| `status` | `Integer` | 本类 | — |
| `statusDesc` | `String` | 本类 | — |
| `remark` | `String` | 本类 | — |
| `chunkCount` | `Integer` | 本类 | — |
| `vectorCount` | `Integer` | 本类 | — |
| `errorMsg` | `String` | 本类 | — |
| `embeddingModel` | `String` | 本类 | — |
| `kbId` | `Long` | 本类 | — |
| `uploadId` | `String` | 本类 | — |
| `uploadedChunks` | `Integer` | 本类 | — |
| `totalChunks` | `Integer` | 本类 | — |
| `expireTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |

**`MdReVectorizeReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

**`MdRemarkReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `remark` | `String` | 本类 | — |

**`MdUploadRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `originalFileName` | `String` | 本类 | — |
| `newFileName` | `String` | 本类 | — |
| `fileSize` | `Long` | 本类 | — |
| `fileHash` | `String` | 本类 | — |
| `fileMd5` | `String` | 本类 | — |
| `status` | `Integer` | 本类 | — |
| `statusDesc` | `String` | 本类 | — |

**`MergeFileReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `fileMd5` | `String` | 本类 | — |
| `kbId` | `Long` | 本类 | — |

**`MergeFileRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `mdStorageId` | `Long` | 本类 | — |
| `fileName` | `String` | 本类 | — |
| `fileSize` | `Long` | 本类 | — |
| `status` | `Integer` | 本类 | — |
| `statusDesc` | `String` | 本类 | — |
| `duplicated` | `Boolean` | 本类 | — |

**`UploadDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

---

## `PreviewController` —— 文件预览

- **模块**：`smartqa-knowledge` · **文件**：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/preview/controller/PreviewController.java`
- **旧 base**：`/v1/files` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/files/{id}/pdf` | `/v1/files/{id}/pdf` | PDF 预览字节流 | query：`{id}` | `ResponseEntity<byte[]>` | — |
| 2 | `GET` | `/v1/files/{id}/preview` | `/v1/files/{id}/preview` | 文件预览信息 | query：`{id}` | `Response<FileContentVO>` | — |

### VO 字典

**`FileContentVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `originalFileName` | `String` | 本类 | — |
| `fileType` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |

---

## `FolderController` —— 知识库文件夹

- **模块**：`smartqa-knowledge` · **文件**：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/folder/controller/FolderController.java`
- **旧 base**：`/v1/folders` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/folders/tree` | `/v1/folders/tree` | 知识库文件夹树 | query：`kbId` | `Response<FolderTreeVO>` | — |
| 2 | `POST` | `/v1/folders/move` | `/v1/folders/move` | 移动文件到文件夹 | FolderMoveReqVO | `Response<FolderMoveResultVO>` | — |
| 3 | `POST` | `/v1/folders/rename` | `/v1/folders/rename` | 重命名文件夹 | FolderRenameReqVO | `Response<FolderRenameResultVO>` | — |
| 4 | `POST` | `/v1/folders/file/list` | `/v1/folders/file/list` | 文件夹里的文件列表 | FolderFileListReqVO | `PageResponse<FileItemVO>` | — |
| 5 | `POST` | `/v1/folders/delete` | `/v1/folders/delete` | 删除文件夹 | FolderDeleteReqVO | `Response<FolderDeleteResultVO>` | — |

### VO 字典

**`FileItemVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `originalFileName` | `String` | 本类 | — |
| `fileSize` | `Long` | 本类 | — |
| `status` | `Integer` | 本类 | — |
| `statusDesc` | `String` | 本类 | — |
| `chunkCount` | `Integer` | 本类 | — |
| `vectorCount` | `Integer` | 本类 | — |
| `remark` | `String` | 本类 | — |
| `errorMsg` | `String` | 本类 | — |
| `folderPath` | `String` | 本类 | — |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |

**`FolderDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `kbId` | `Long` | 本类 | — |
| `path` | `String` | 本类 | — |

**`FolderDeleteResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `movedToRoot` | `long` | 本类 | — |

**`FolderFileListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `kbId` | `Long` | 本类 | — |
| `path` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`FolderMoveReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `kbId` | `Long` | 本类 | — |
| `ids` | `List<Long>` | 本类 | — |
| `targetPath` | `String` | 本类 | — |

**`FolderMoveResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `moved` | `long` | 本类 | — |

**`FolderNodeVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `path` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `documentCount` | `long` | 本类 | — |
| `totalCount` | `long` | 本类 | — |
| `children` | `List<FolderNodeVO>` | 本类 | — |

**`FolderRenameReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `kbId` | `Long` | 本类 | — |
| `path` | `String` | 本类 | — |
| `newName` | `String` | 本类 | — |
| `newPath` | `String` | 本类 | — |

**`FolderRenameResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `path` | `String` | 本类 | — |

**`FolderTreeVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `rootDocumentCount` | `long` | 本类 | — |
| `totalDocumentCount` | `long` | 本类 | — |
| `folders` | `List<FolderNodeVO>` | 本类 | — |

---

## `KnowledgeBaseController` —— 知识库

- **模块**：`smartqa-knowledge` · **文件**：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/controller/KnowledgeBaseController.java`
- **旧 base**：`/v1/knowledge-bases` · **新 base**：见下表「新路径」列
- **端点数**：6

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/knowledge-bases/list` | `/v1/knowledge-bases/list` | 知识库清单 | — | `Response<List<KnowledgeBaseVO>>` | — |
| 2 | `POST` | `/v1/knowledge-bases/list-all` | `/v1/knowledge-bases/list-all` | 知识库管理列表 | — | `Response<List<KnowledgeBaseDetailVO>>` | — |
| 3 | `POST` | `/v1/knowledge-bases/create` | `/v1/knowledge-bases/create` | 新建知识库 | KnowledgeBaseCreateReqVO | `Response<KnowledgeBaseDetailVO>` | — |
| 4 | `POST` | `/v1/knowledge-bases/update` | `/v1/knowledge-bases/update` | 更新知识库 | KnowledgeBaseUpdateReqVO | `Response<Boolean>` | — |
| 5 | `POST` | `/v1/knowledge-bases/delete` | `/v1/knowledge-bases/delete` | 删除知识库 | KnowledgeBaseDeleteReqVO | `Response<Boolean>` | — |
| 6 | `POST` | `/v1/knowledge-bases/detail` | `/v1/knowledge-bases/detail` | 知识库详情 | KnowledgeBaseDetailReqVO | `Response<KnowledgeBaseDetailVO>` | — |

### VO 字典

**`KnowledgeBaseCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `code` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `embeddingModel` | `String` | 本类 | — |

**`KnowledgeBaseDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

**`KnowledgeBaseDetailReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |

**`KnowledgeBaseDetailVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `defaultKb` | `Boolean` | 本类 | — |
| `embeddingModel` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |
| `fileCount` | `Long` | 本类 | — |
| `chunkCount` | `Long` | 本类 | — |
| `vectorCount` | `Long` | 本类 | — |
| `createTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `updateTime` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |

**`KnowledgeBaseUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `embeddingModel` | `String` | 本类 | — |
| `enabled` | `Boolean` | 本类 | — |

**`KnowledgeBaseVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `defaultKb` | `Boolean` | 本类 | — |

---

## `RuntimeController` —— 任务队列

- **模块**：`smartqa-knowledge` · **文件**：`smartqa-knowledge/src/main/java/com/smartqa/knowledge/runtime/controller/RuntimeController.java`
- **旧 base**：`/v1/queues` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/queues/list` | `/v1/queues/list` | 任务队列总览 | — | `Response<RuntimeQueuesVO>` | — |
| 2 | `POST` | `/v1/queues/task/list` | `/v1/queues/task/list` | 列队列里的任务 | RuntimeTaskListReqVO | `Response<RuntimeTaskListVO>` | — |
| 3 | `POST` | `/v1/queues/task/action` | `/v1/queues/task/action` | 任务动作 | RuntimeTaskActionReqVO | `Response<Boolean>` | — |
| 4 | `POST` | `/v1/queues/task/purge-archived` | `/v1/queues/task/purge-archived` | 清理归档队列 | RuntimePurgeReqVO | `Response<RuntimePurgeResultVO>` | — |

### VO 字典

**`ModelRuntimeStatVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `code` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `provider` | `String` | 本类 | — |
| `available` | `boolean` | 本类 | — |
| `inFlight` | `int` | 本类 | — |
| `limit` | `int` | 本类 | — |

**`QueueStatVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `pool` | `String` | 本类 | — |
| `weight` | `int` | 本类 | — |
| `size` | `long` | 本类 | — |
| `pending` | `long` | 本类 | — |
| `active` | `long` | 本类 | — |
| `scheduled` | `long` | 本类 | — |
| `retry` | `long` | 本类 | — |
| `archived` | `long` | 本类 | — |
| `completed` | `long` | 本类 | — |
| `processed` | `long` | 本类 | — |
| `failed` | `long` | 本类 | — |
| `paused` | `boolean` | 本类 | — |
| `latencyMs` | `long` | 本类 | — |
| `memoryUsageBytes` | `long` | 本类 | — |

**`RuntimePurgeReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `queue` | `String` | 本类 | — |

**`RuntimePurgeResultVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `success` | `boolean` | 本类 | — |
| `deleted` | `long` | 本类 | — |

**`RuntimeQueuesVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `available` | `boolean` | 本类 | — |
| `upstreamConcurrency` | `int` | 本类 | — |
| `parseConcurrency` | `int` | 本类 | — |
| `wikiConcurrency` | `int` | 本类 | — |
| `pools` | `List<RuntimeWorkerPoolVO>` | 本类 | — |
| `queues` | `List<QueueStatVO>` | 本类 | — |
| `modelLimiterAvailable` | `boolean` | 本类 | — |
| `models` | `List<ModelRuntimeStatVO>` | 本类 | — |
| `timestamp` | `long` | 本类 | — |

**`RuntimeTaskActionReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `queue` | `String` | 本类 | — |
| `taskId` | `String` | 本类 | — |
| `action` | `String` | 本类 | — |

**`RuntimeTaskListReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `queue` | `String` | 本类 | — |
| `state` | `String` | 本类 | — |
| `cursor` | `String` | 本类 | — |
| `pageSize` | `Integer` | 本类 | — |

**`RuntimeTaskListVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `available` | `boolean` | 本类 | — |
| `tasks` | `List<RuntimeTaskVO>` | 本类 | — |
| `pageSize` | `int` | 本类 | — |
| `hasMore` | `boolean` | 本类 | — |
| `nextCursor` | `String` | 本类 | — |

**`RuntimeTaskVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `queue` | `String` | 本类 | — |
| `type` | `String` | 本类 | — |
| `state` | `String` | 本类 | — |
| `allowedActions` | `List<String>` | 本类 | — |
| `lastError` | `String` | 本类 | — |
| `lastFailedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `nextProcessAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `startedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `completedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `deadline` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `enqueuedAt` | `Instant` | 本类 | ⏱ ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`） |
| `retried` | `int` | 本类 | — |
| `maxRetry` | `int` | 本类 | — |
| `isOrphaned` | `Boolean` | 本类 | — |
| `worker` | `String` | 本类 | — |

**`RuntimeWorkerPoolVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `concurrency` | `int` | 本类 | — |
| `queueCount` | `int` | 本类 | — |
| `instances` | `int` | 本类 | — |
| `clusterCapacity` | `long` | 本类 | — |
| `active` | `long` | 本类 | — |
| `utilization` | `double` | 本类 | — |

---

## `Text2AudioController` —— 语音 · 文生音频

- **模块**：`smartqa-media` · **文件**：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2AudioController.java`
- **旧 base**：`/v1/audios` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/audios/text2audio` | `/v1/audios/text2audio` | — | query：`prompt`、`voice`、`speed`、`vol`、`pitch`、`emotion` | `Map<String, Object>` | — |
| 2 | `POST` | `/v1/audios/text2audio` | `/v1/audios/text2audio` | — | Text2AudioRequest | `Map<String, Object>` | — |
| 3 | `GET` | `/v1/audios/{name}` | `/v1/audios/{name}` | — | — | `ResponseEntity<org.springframework.core.io.Resource>` | — |
| 4 | `GET` | `/v1/audios/voices` | `/v1/audios/voices` | — | — | `List<TtsProperties.Voice>` | — |

---

## `Text2ImgController` —— 对话 · 文生图

- **模块**：`smartqa-media` · **文件**：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2ImgController.java`
- **旧 base**：`/v1/images` · **新 base**：见下表「新路径」列
- **端点数**：3

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/images/text2img` | `/v1/images/text2img` | — | query：`prompt`、`provider`、`model`、`size`、`n`、`persist` | `Map<String, Object>` | — |
| 2 | `POST` | `/v1/images/text2img` | `/v1/images/text2img` | — | Text2ImgRequest | `Map<String, Object>` | — |
| 3 | `GET` | `/v1/images/{name}` | `/v1/images/{name}` | — | — | `ResponseEntity<org.springframework.core.io.Resource>` | — |

---

## `MultimodalController` —— 对话 · 多模态(看图说话)

- **模块**：`smartqa-media` · **文件**：`smartqa-media/src/main/java/com/smartqa/media/controller/MultimodalController.java`
- **旧 base**：`/v1/multimodal-chats` · **新 base**：见下表「新路径」列
- **端点数**：3

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/multimodal-chats/generateStream` | `/v1/multimodal-chats/generateStream` | — | query：`message`、`image`、`model`、`system`、`temperature`、`maxTokens` | `SseEmitter` | — |
| 2 | `POST` | `/v1/multimodal-chats/generateStream` | `/v1/multimodal-chats/generateStream` | — | query：`file`、`message`、`model`、`system`、`temperature`、`maxTokens` | `SseEmitter` | — |
| 3 | `GET` | `/v1/multimodal-chats/generate` | `/v1/multimodal-chats/generate` | — | query：`message`、`image`、`model`、`system`、`temperature`、`maxTokens` | `String` | — |

---

## `SpeechController` —— 语音 · TTS

- **模块**：`smartqa-media` · **文件**：`smartqa-media/src/main/java/com/smartqa/media/controller/SpeechController.java`
- **旧 base**：`/v1/speeches` · **新 base**：见下表「新路径」列
- **端点数**：1

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/speeches` | `/v1/speeches` | — | Map | `ResponseEntity<byte[]>` | — |

---

## `Text2VideoController` —— 视频 · 图生视频

- **模块**：`smartqa-media` · **文件**：`smartqa-media/src/main/java/com/smartqa/media/controller/Text2VideoController.java`
- **旧 base**：`/v1/videos` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/videos/text2video` | `/v1/videos/text2video` | — | query：`prompt`、`image`、`provider`、`duration`、`resolution` | `Map<String, Object>` | — |
| 2 | `POST` | `/v1/videos/text2video` | `/v1/videos/text2video` | — | Text2VideoRequest | `Map<String, Object>` | — |
| 3 | `GET` | `/v1/videos/text2video/stream` | `/v1/videos/text2video/stream` | — | query：`prompt`、`image`、`provider`、`duration`、`resolution` | `SseEmitter` | — |
| 4 | `GET` | `/v1/videos/task/{taskId}` | `/v1/videos/task/{taskId}` | — | query：`provider` | `Map<String, Object>` | — |
| 5 | `GET` | `/v1/videos/file/{name}` | `/v1/videos/file/{name}` | — | — | `ResponseEntity<org.springframework.core.io.Resource>` | — |

---

## `InternalMemoryController` —— /internal/memory

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/controller/InternalMemoryController.java`
- **旧 base**：`/internal/memory` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/internal/memory/turn` | `/internal/memory/turn` | — | MemoryTurnRequest | `void` | — |
| 2 | `GET` | `/internal/memory/{chatId}/history` | `/internal/memory/{chatId}/history` | — | — | `List<MemoryMessageDTO>` | — |

---

## `AdminController` —— 管理 · 内部运维

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/controller/AdminController.java`
- **旧 base**：`/v1/admins` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/admins/chats` | `/v1/admins/chats` | — | — | `List<String>` | — |
| 2 | `DELETE` | `/v1/admins/chats/{chatId}` | `/v1/admins/chats/{chatId}` | — | — | `Map<String, Object>` | — |
| 3 | `GET` | `/v1/admins/chats/{chatId}/memory` | `/v1/admins/chats/{chatId}/memory` | — | — | `Map<String, Object>` | — |
| 4 | `DELETE` | `/v1/admins/chats` | `/v1/admins/chats` | — | — | `Map<String, Object>` | — |
| 5 | `POST` | `/v1/admins/chats/migrate-from-files` | `/v1/admins/chats/migrate-from-files` | — | — | `Map<String, Object>` | — |

---

## `ApiKeyController` —— API 密钥

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/ApiKeyController.java`
- **旧 base**：`/v1/api-keys` · **新 base**：见下表「新路径」列
- **端点数**：4

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/api-keys/list` | `/v1/api-keys/list` | API 密钥列表 | ApiKeyListReqVO | `Response<List<ApiKeyVO>>` | — |
| 2 | `POST` | `/v1/api-keys/create` | `/v1/api-keys/create` | 签发 API 密钥 | ApiKeyCreateReqVO | `Response<ApiKeyCreatedVO>` | — |
| 3 | `POST` | `/v1/api-keys/update` | `/v1/api-keys/update` | 更新 API 密钥 | ApiKeyUpdateReqVO | `Response<ApiKeyVO>` | — |
| 4 | `POST` | `/v1/api-keys/delete` | `/v1/api-keys/delete` | 吊销 API 密钥 | ApiKeyIdReqVO | `Response<Boolean>` | — |

### VO 字典

**`ApiKeyCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `fullAccess` | `Boolean` | 本类 | — |
| `knowledgeBaseIds` | `List<String>` | 本类 | — |
| `capabilities` | `List<String>` | 本类 | — |
| `expiresAtUnix` | `Long` | 本类 | — |
| `scopeType` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`ApiKeyCreatedVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `scopeType` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `apiKey` | `String` | 本类 | — |
| `token` | `String` | 本类 | — |
| `fullAccess` | `Boolean` | 本类 | — |
| `knowledgeBaseIds` | `List<String>` | 本类 | — |
| `capabilities` | `List<String>` | 本类 | — |
| `expiresAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`ApiKeyIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`ApiKeyListReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `scopeType` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`ApiKeyUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `fullAccess` | `Boolean` | 本类 | — |
| `knowledgeBaseIds` | `List<String>` | 本类 | — |
| `capabilities` | `List<String>` | 本类 | — |
| `expiresAtUnix` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`ApiKeyVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `scopeType` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `apiKey` | `String` | 本类 | — |
| `fullAccess` | `Boolean` | 本类 | — |
| `knowledgeBaseIds` | `List<String>` | 本类 | — |
| `capabilities` | `List<String>` | 本类 | — |
| `lastUsedAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `expiresAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

---

## `AuditLogController` —— 审计日志

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/AuditLogController.java`
- **旧 base**：`/v1/audit-logs` · **新 base**：见下表「新路径」列
- **端点数**：1

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/audit-logs/list` | `/v1/audit-logs/list` | 审计日志列表 | AuditListReqVO | `CursorResponse<AuditLogVO>` | — |

### VO 字典

**`AuditListReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `afterId` | `Long` | 本类 | — |
| `limit` | `Integer` | 本类 | — |
| `action` | `String` | 本类 | — |
| `outcome` | `String` | 本类 | — |
| `actor` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`AuditLogVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `actorUserId` | `String` | 本类 | — |
| `actorRole` | `String` | 本类 | — |
| `action` | `String` | 本类 | — |
| `scopeType` | `String` | 本类 | — |
| `scopeId` | `String` | 本类 | — |
| `targetType` | `String` | 本类 | — |
| `targetId` | `String` | 本类 | — |
| `targetUserId` | `String` | 本类 | — |
| `requestPath` | `String` | 本类 | — |
| `requestMethod` | `String` | 本类 | — |
| `outcome` | `String` | 本类 | — |
| `details` | `Map<String, Object>` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

---

## `ChatSessionController` —— 对话 · 会话

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/controller/ChatSessionController.java`
- **旧 base**：`/v1/chats` · **新 base**：见下表「新路径」列
- **端点数**：8

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/chats/new` | `/v1/chats/new` | — | NewChatReqVO | `Response<NewChatRspVO>` | — |
| 2 | `POST` | `/v1/chats/list` | `/v1/chats/list` | — | — | `CursorResponse<FindChatListRspVO>` | — |
| 3 | `POST` | `/v1/chats/delete` | `/v1/chats/delete` | — | DeleteChatReqVO | `Response<DeleteChatRspVO>` | — |
| 4 | `POST` | `/v1/chats/message/list` | `/v1/chats/message/list` | — | FindChatHistoryMessageReqVO | `ChatMessagePageRspVO` | — |
| 5 | `POST` | `/v1/chats/summary/rename` | `/v1/chats/summary/rename` | — | RenameChatReqVO | `Response<RenameChatRspVO>` | — |
| 6 | `DELETE` | `/v1/chats/{uuid}/last-turn` | `/v1/chats/{uuid}/last-turn` | — | — | `Response<RollbackTurnRspVO>` | — |
| 7 | `GET` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` | — | — | `Response<List<FindChatHistoryMessageRspVO>>` | — |
| 8 | `DELETE` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` | — | — | `Response<Map<String, Object>>` | — |

### VO 字典

**`ChatMessagePageRspVO`** —— 继承 `extends FindChatHistoryMessageRspVO`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `totalTurns` | `long` | 本类 | — |
| `id` | `Long` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `chatId` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `content` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `role` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `model` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `webSearch` | `Boolean` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `reasoning` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `status` | `String` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `tokenCount` | `Integer` | 继承自 `FindChatHistoryMessageRspVO` | — |
| `createTime` | `LocalDateTime` | 继承自 `FindChatHistoryMessageRspVO` | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`DeleteChatReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `uuid` | `String` | 本类 | — |

**`DeleteChatRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `uuid` | `String` | 本类 | — |
| `deleted` | `Boolean` | 本类 | — |

**`FindChatHistoryMessageReqVO`** —— 继承 `extends BaseCursorQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `chatId` | `String` | 本类 | — |
| `size` | `Integer` | 继承自 `BaseCursorQuery` | — |
| `cursor` | `String` | 继承自 `BaseCursorQuery` | — |

**`FindChatHistoryMessageRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `chatId` | `String` | 本类 | — |
| `content` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `model` | `String` | 本类 | — |
| `webSearch` | `Boolean` | 本类 | — |
| `reasoning` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `tokenCount` | `Integer` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`FindChatListRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `uuid` | `String` | 本类 | — |
| `summary` | `String` | 本类 | — |
| `model` | `String` | 本类 | — |
| `webSearch` | `Boolean` | 本类 | — |
| `messageCount` | `Integer` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `updateTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`NewChatReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `message` | `String` | 本类 | — |

**`NewChatRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `summary` | `String` | 本类 | — |
| `uuid` | `String` | 本类 | — |

**`RenameChatReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `summary` | `String` | 本类 | — |

**`RenameChatRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `summary` | `String` | 本类 | — |

**`RollbackTurnRspVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `uuid` | `String` | 本类 | — |
| `memoryMessages` | `Integer` | 本类 | — |
| `archivedMessages` | `Integer` | 本类 | — |

---

## `MemberController` —— 成员

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/MemberController.java`
- **旧 base**：`/v1/members` · **新 base**：见下表「新路径」列
- **端点数**：5

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/members/list` | `/v1/members/list` | 空间成员列表 | MemberListReqVO | `PageResponse<TenantMemberVO>` | — |
| 2 | `POST` | `/v1/members/invite` | `/v1/members/invite` | 邀请空间成员 | MemberInviteReqVO | `Response<TenantMemberVO>` | — |
| 3 | `POST` | `/v1/members/update-role` | `/v1/members/update-role` | 改空间成员角色 | MemberRoleReqVO | `Response<Boolean>` | — |
| 4 | `POST` | `/v1/members/delete` | `/v1/members/delete` | 移除空间成员 | MemberIdReqVO | `Response<Boolean>` | — |
| 5 | `POST` | `/v1/members/leave` | `/v1/members/leave` | 退出空间 | MemberIdReqVO | `Response<Boolean>` | — |

### VO 字典

**`MemberIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `userId` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`MemberInviteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `email` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`MemberListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `q` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`MemberRoleReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `userId` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`TenantMemberVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `userId` | `String` | 本类 | — |
| `email` | `String` | 本类 | — |
| `username` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `invitedBy` | `String` | 本类 | — |
| `joinedAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

---

## `OrganizationController` —— 组织

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/OrganizationController.java`
- **旧 base**：`/v1/organizations` · **新 base**：见下表「新路径」列
- **端点数**：22

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/v1/organizations/list` | `/v1/organizations/list` | 组织列表 | OrgListReqVO | `OrganizationPageResponse` | — |
| 2 | `POST` | `/v1/organizations/detail` | `/v1/organizations/detail` | 组织详情 | OrgDetailReqVO | `Response<OrganizationVO>` | — |
| 3 | `POST` | `/v1/organizations/create` | `/v1/organizations/create` | 新建组织 | OrgCreateReqVO | `Response<OrganizationVO>` | — |
| 4 | `POST` | `/v1/organizations/update` | `/v1/organizations/update` | 更新组织 | OrgUpdateReqVO | `Response<OrganizationVO>` | — |
| 5 | `POST` | `/v1/organizations/delete` | `/v1/organizations/delete` | 删除组织 | OrgIdReqVO | `Response<Boolean>` | — |
| 6 | `POST` | `/v1/organizations/invite-code` | `/v1/organizations/invite-code` | 生成邀请码 | OrgIdReqVO | `Response<InviteCodeVO>` | — |
| 7 | `GET` | `/v1/organizations/preview` | `/v1/organizations/preview` | 预览邀请码对应的组织 | query：`inviteCode`、`operatorUserId` | `Response<OrganizationPreviewVO>` | — |
| 8 | `POST` | `/v1/organizations/search` | `/v1/organizations/search` | 搜索组织 | OrgSearchReqVO | `PageResponse<SearchableOrganizationVO>` | — |
| 9 | `POST` | `/v1/organizations/member/list` | `/v1/organizations/member/list` | 组织成员列表 | OrgMemberListReqVO | `PageResponse<OrganizationMemberVO>` | — |
| 10 | `POST` | `/v1/organizations/member/invite` | `/v1/organizations/member/invite` | 邀请组织成员 | OrgMemberInviteReqVO | `Response<Boolean>` | — |
| 11 | `POST` | `/v1/organizations/member/update-role` | `/v1/organizations/member/update-role` | 改组织成员角色 | OrgMemberRoleReqVO | `Response<Boolean>` | — |
| 12 | `POST` | `/v1/organizations/member/delete` | `/v1/organizations/member/delete` | 移除组织成员 | OrgMemberDeleteReqVO | `Response<Boolean>` | — |
| 13 | `POST` | `/v1/organizations/join` | `/v1/organizations/join` | 用邀请码加入组织 | OrgJoinReqVO | `Response<OrganizationVO>` | — |
| 14 | `POST` | `/v1/organizations/join-by-id` | `/v1/organizations/join-by-id` | 按 ID 申请加入组织 | OrgJoinByIdReqVO | `Response<OrganizationVO>` | — |
| 15 | `POST` | `/v1/organizations/leave` | `/v1/organizations/leave` | 退出组织 | OrgIdReqVO | `Response<Boolean>` | — |
| 16 | `POST` | `/v1/organizations/join-request/list` | `/v1/organizations/join-request/list` | 加入申请列表 | OrgJoinRequestListReqVO | `PageResponse<JoinRequestVO>` | — |
| 17 | `POST` | `/v1/organizations/join-request/review` | `/v1/organizations/join-request/review` | 审批加入申请 | OrgJoinRequestReviewReqVO | `Response<Boolean>` | — |
| 18 | `POST` | `/v1/organizations/request-upgrade` | `/v1/organizations/request-upgrade` | 申请升级角色 | OrgRequestUpgradeReqVO | `Response<Boolean>` | — |
| 19 | `POST` | `/v1/organizations/agent-share/list` | `/v1/organizations/agent-share/list` | 组织共享的智能体列表 | AgentShareListReqVO | `PageResponse<AgentShareVO>` | — |
| 20 | `POST` | `/v1/organizations/agent-share/create` | `/v1/organizations/agent-share/create` | 共享智能体到组织 | AgentShareCreateReqVO | `Response<AgentShareVO>` | — |
| 21 | `POST` | `/v1/organizations/agent-share/delete` | `/v1/organizations/agent-share/delete` | 取消智能体共享 | AgentShareDeleteReqVO | `Response<Boolean>` | — |
| 22 | `POST` | `/v1/organizations/tenant-search` | `/v1/organizations/tenant-search` | 搜索可邀请的空间 | OrgTenantSearchReqVO | `Response<List<TenantInviteCandidateVO>>` | — |

### VO 字典

**`AgentShareCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `organizationId` | `String` | 本类 | — |
| `permission` | `String` | 本类 | — |
| `agentName` | `String` | 本类 | — |
| `agentAvatar` | `String` | 本类 | — |
| `scopeKb` | `List<String>` | 本类 | — |
| `scopeWebSearch` | `Boolean` | 本类 | — |
| `scopeMcp` | `List<String>` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`AgentShareDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `shareId` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`AgentShareListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`AgentShareVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `agentId` | `String` | 本类 | — |
| `agentName` | `String` | 本类 | — |
| `organizationId` | `String` | 本类 | — |
| `organizationName` | `String` | 本类 | — |
| `sharedByUserId` | `String` | 本类 | — |
| `sharedByUsername` | `String` | 本类 | — |
| `sourceTenantId` | `Long` | 本类 | — |
| `permission` | `String` | 本类 | — |
| `myRoleInOrg` | `String` | 本类 | — |
| `myPermission` | `String` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `scopeKb` | `List<String>` | 本类 | — |
| `scopeKbCount` | `Integer` | 本类 | — |
| `scopeWebSearch` | `Boolean` | 本类 | — |
| `scopeMcp` | `List<String>` | 本类 | — |
| `scopeMcpCount` | `Integer` | 本类 | — |
| `agentAvatar` | `String` | 本类 | — |

**`InviteCodeVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `inviteCode` | `String` | 本类 | — |

**`JoinRequestVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `userId` | `String` | 本类 | — |
| `username` | `String` | 本类 | — |
| `email` | `String` | 本类 | — |
| `message` | `String` | 本类 | — |
| `requestType` | `String` | 本类 | — |
| `prevRole` | `String` | 本类 | — |
| `requestedRole` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `reviewedAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`OrgCreateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `inviteCodeValidityDays` | `Integer` | 本类 | — |
| `memberLimit` | `Integer` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |
| `searchable` | `Boolean` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgDetailReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgJoinByIdReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `organizationId` | `String` | 本类 | — |
| `message` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgJoinReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `inviteCode` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgJoinRequestListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`OrgJoinRequestReviewReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `requestId` | `String` | 本类 | — |
| `approved` | `Boolean` | 本类 | — |
| `message` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `scope` | `String` | 本类 | — |
| `keyword` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`OrgMemberDeleteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `userId` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgMemberInviteReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `userId` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgMemberListReqVO`** —— 继承 `extends BasePageQuery`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `current` | `Integer` | 继承自 `BasePageQuery` | — |
| `size` | `Integer` | 继承自 `BasePageQuery` | — |

**`OrgMemberRoleReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `userId` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgRequestUpgradeReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `requestedRole` | `String` | 本类 | — |
| `message` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgSearchReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `q` | `String` | 本类 | — |
| `limit` | `Integer` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgTenantSearchReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `q` | `String` | 本类 | — |
| `limit` | `Integer` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrgUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `inviteCodeValidityDays` | `Integer` | 本类 | — |
| `memberLimit` | `Integer` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |
| `searchable` | `Boolean` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`OrganizationMemberVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `userId` | `String` | 本类 | — |
| `representativeUserId` | `String` | 本类 | — |
| `username` | `String` | 本类 | — |
| `email` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `role` | `String` | 本类 | — |
| `tenantId` | `Long` | 本类 | — |
| `tenantName` | `String` | 本类 | — |
| `joinedAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`OrganizationPageResponse`** —— 继承 `extends OrganizationVO`

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `resourceCounts` | `Map<String, Object>` | 本类 | — |
| `id` | `String` | 继承自 `OrganizationVO` | — |
| `name` | `String` | 继承自 `OrganizationVO` | — |
| `description` | `String` | 继承自 `OrganizationVO` | — |
| `avatar` | `String` | 继承自 `OrganizationVO` | — |
| `ownerId` | `String` | 继承自 `OrganizationVO` | — |
| `ownerTenantId` | `Long` | 继承自 `OrganizationVO` | — |
| `inviteCode` | `String` | 继承自 `OrganizationVO` | — |
| `inviteCodeExpiresAt` | `LocalDateTime` | 继承自 `OrganizationVO` | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `inviteCodeValidityDays` | `Integer` | 继承自 `OrganizationVO` | — |
| `requireApproval` | `Boolean` | 继承自 `OrganizationVO` | — |
| `searchable` | `Boolean` | 继承自 `OrganizationVO` | — |
| `memberLimit` | `Integer` | 继承自 `OrganizationVO` | — |
| `memberCount` | `Integer` | 继承自 `OrganizationVO` | — |
| `shareCount` | `Integer` | 继承自 `OrganizationVO` | — |
| `agentShareCount` | `Integer` | 继承自 `OrganizationVO` | — |
| `pendingJoinRequestCount` | `Integer` | 继承自 `OrganizationVO` | — |
| `isOwner` | `Boolean` | 继承自 `OrganizationVO` | — |
| `myRole` | `String` | 继承自 `OrganizationVO` | — |
| `hasPendingUpgrade` | `Boolean` | 继承自 `OrganizationVO` | — |
| `createTime` | `LocalDateTime` | 继承自 `OrganizationVO` | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `updateTime` | `LocalDateTime` | 继承自 `OrganizationVO` | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`OrganizationPreviewVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `memberCount` | `Integer` | 本类 | — |
| `shareCount` | `Integer` | 本类 | — |
| `agentShareCount` | `Integer` | 本类 | — |
| `isAlreadyMember` | `Boolean` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`OrganizationVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `ownerId` | `String` | 本类 | — |
| `ownerTenantId` | `Long` | 本类 | — |
| `inviteCode` | `String` | 本类 | — |
| `inviteCodeExpiresAt` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `inviteCodeValidityDays` | `Integer` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |
| `searchable` | `Boolean` | 本类 | — |
| `memberLimit` | `Integer` | 本类 | — |
| `memberCount` | `Integer` | 本类 | — |
| `shareCount` | `Integer` | 本类 | — |
| `agentShareCount` | `Integer` | 本类 | — |
| `pendingJoinRequestCount` | `Integer` | 本类 | — |
| `isOwner` | `Boolean` | 本类 | — |
| `myRole` | `String` | 本类 | — |
| `hasPendingUpgrade` | `Boolean` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `updateTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`SearchableOrganizationVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `String` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `avatar` | `String` | 本类 | — |
| `memberCount` | `Integer` | 本类 | — |
| `memberLimit` | `Integer` | 本类 | — |
| `shareCount` | `Integer` | 本类 | — |
| `agentShareCount` | `Integer` | 本类 | — |
| `isAlreadyMember` | `Boolean` | 本类 | — |
| `requireApproval` | `Boolean` | 本类 | — |

**`TenantInviteCandidateVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `tenantId` | `Long` | 本类 | — |
| `tenantName` | `String` | 本类 | — |
| `representativeUserId` | `String` | 本类 | — |
| `representativeUsername` | `String` | 本类 | — |
| `representativeEmail` | `String` | 本类 | — |
| `representativeAvatar` | `String` | 本类 | — |

---

## `SettingsController` —— 设置

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/SettingsController.java`
- **旧 base**：`/v1/settings` · **新 base**：见下表「新路径」列
- **端点数**：7

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/settings` | `/v1/settings` | 系统设置 | query：`scopeType`、`scopeId` | `Response<Map<String, Object>>` | — |
| 2 | `POST` | `/v1/settings/update` | `/v1/settings/update` | 保存系统设置 | SettingsUpdateReqVO | `Response<Boolean>` | — |
| 3 | `GET` | `/v1/settings/assistant` | `/v1/settings/assistant` | 助手偏好 | query：`operatorUserId` | `Response<AssistantSettingsVO>` | — |
| 4 | `POST` | `/v1/settings/assistant/update` | `/v1/settings/assistant/update` | 保存助手偏好 | AssistantSettingsReqVO | `Response<AssistantSettingsVO>` | — |
| 5 | `GET` | `/v1/settings/memory` | `/v1/settings/memory` | 记忆设置 | query：`operatorUserId` | `Response<MemorySettingsVO>` | — |
| 6 | `POST` | `/v1/settings/memory/update` | `/v1/settings/memory/update` | 保存记忆配置 | MemorySettingsUpdateReqVO | `Response<MemorySettingsVO>` | — |
| 7 | `POST` | `/v1/settings/memory/enabled` | `/v1/settings/memory/enabled` | 记忆开关 | MemoryEnabledReqVO | `Response<MemorySettingsVO>` | — |

### VO 字典

**`AssistantSettingsReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `displayName` | `String` | 本类 | — |
| `maxAccessLevel` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`AssistantSettingsVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `displayName` | `String` | 本类 | — |
| `maxAccessLevel` | `String` | 本类 | — |

**`MemoryEnabledReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `enabled` | `Boolean` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

**`MemorySettingsUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `enabled` | `Boolean` | 本类 | — |
| `writeMode` | `String` | 本类 | — |
| `extractModelId` | `String` | 本类 | — |
| `maxItems` | `Integer` | 本类 | — |
| `extractDelaySeconds` | `Integer` | 本类 | — |
| `extractMinIntervalSeconds` | `Integer` | 本类 | — |
| `extractInstructions` | `String` | 本类 | — |
| `interestThreshold` | `Double` | 本类 | — |
| `retrievalConditioning` | `Boolean` | 本类 | — |
| `embeddingModelId` | `String` | 本类 | — |
| `vectorRecall` | `Boolean` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |
| `presentFields` | `Set<String>` | 本类 | — |

**`MemorySettingsVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `workspaceEnabled` | `Boolean` | 本类 | — |
| `userEnabled` | `Boolean` | 本类 | — |
| `effective` | `Boolean` | 本类 | — |
| `writeMode` | `String` | 本类 | — |
| `itemCount` | `Integer` | 本类 | — |
| `maxItems` | `Integer` | 本类 | — |

**`SettingsUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `settings` | `Map<String, Object>` | 本类 | — |
| `scopeType` | `String` | 本类 | — |
| `scopeId` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

---

## `TenantController` —— 空间

- **模块**：`smartqa-memory` · **文件**：`smartqa-memory/src/main/java/com/smartqa/memory/org/controller/TenantController.java`
- **旧 base**：`/v1/tenants` · **新 base**：见下表「新路径」列
- **端点数**：2

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `GET` | `/v1/tenants/info` | `/v1/tenants/info` | 空间信息 | query：`tenantId`、`operatorUserId` | `Response<TenantInfoVO>` | — |
| 2 | `POST` | `/v1/tenants/update` | `/v1/tenants/update` | 更新空间信息 | TenantUpdateReqVO | `Response<TenantInfoVO>` | — |

### VO 字典

**`TenantInfoVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `id` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `status` | `String` | 本类 | — |
| `business` | `String` | 本类 | — |
| `storageQuota` | `Long` | 本类 | — |
| `storageUsed` | `Long` | 本类 | — |
| `createTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |
| `updateTime` | `LocalDateTime` | 本类 | ⏱ `yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`） |

**`TenantUpdateReqVO`**

| 字段 | 类型 | 来源 | 序列化 / 备注 |
|---|---|---|---|
| `tenantId` | `Long` | 本类 | — |
| `name` | `String` | 本类 | — |
| `description` | `String` | 本类 | — |
| `operatorUserId` | `String` | 本类 | — |

---

## `RetrievalController` —— /internal/retrieval

- **模块**：`smartqa-retrieval` · **文件**：`smartqa-retrieval/src/main/java/com/smartqa/retrieval/controller/RetrievalController.java`
- **旧 base**：`/internal/retrieval` · **新 base**：见下表「新路径」列
- **端点数**：3

### 接口表

| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |
|---|---|---|---|---|---|---|---|
| 1 | `POST` | `/internal/retrieval/search` | `/internal/retrieval/search` | — | RetrievalQuery | `RetrievalResponse` | — |
| 2 | `POST` | `/internal/retrieval/projection` | `/internal/retrieval/projection` | — | ProjectionRequest | `void` | — |
| 3 | `DELETE` | `/internal/retrieval/projection/{mdStorageId}` | `/internal/retrieval/projection/{mdStorageId}` | — | — | `void` | — |

---

## 已知偏差（脚本实测，勿手改）

> ⚠️ **本节的口径已经变了**：T04~T10 落地后，源码里的 Controller 全部迁到了 `/v1/**`，
> 所以「上一版文档的旧路径 vs 当前源码」这个 diff **不再可算**（旧路径在源码里已经不存在了）。
> 旧路径是否仍可达，现在由**网关别名**保证，校验见 `tools/docgen/_verify_gateway_routes.py`。
> 历史对照请查 git：`git show efe2e8b:docs/BACKFILL-API.md`（T01 定稿时的版本）。

> 本节由脚本对比「上一版 `BACKFILL-API.md` 的端点表」与「当前源码」得出，
> 每一行都可以用 `grep` 复核。**能修的已经在上面修掉了**（时间格式、分页基类、嵌套 VO、
> 返回类型泛型解析），**剩下的是脚本修不了、必须人工确认的**。

### 文档里有、源码里没有（幽灵端点 0 条）

（无）

### 源码里有、文档里没记（漏记端点 238 条）

> 源码里存在但上一版文档**完全没提**的端点 —— 前端按旧文档写就会漏掉这些能力。

| 方法 | 路径 |
|---|---|
| `DELETE` | `/internal/retrieval/projection/{mdStorageId}` |
| `DELETE` | `/v1/admins/chats` |
| `DELETE` | `/v1/admins/chats/{chatId}` |
| `DELETE` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` |
| `DELETE` | `/v1/chats/{uuid}/last-turn` |
| `DELETE` | `/v1/manual-memories/chats/{chatId}` |
| `GET` | `/internal/catalog/agents/{id}` |
| `GET` | `/internal/catalog/models` |
| `GET` | `/internal/memory/{chatId}/history` |
| `GET` | `/v1/admins/chats` |
| `GET` | `/v1/admins/chats/{chatId}/memory` |
| `GET` | `/v1/agents/placeholders` |
| `GET` | `/v1/agents/tools` |
| `GET` | `/v1/agents/type-presets` |
| `GET` | `/v1/artifacts/categories` |
| `GET` | `/v1/artifacts/content` |
| `GET` | `/v1/artifacts/download` |
| `GET` | `/v1/audios/text2audio` |
| `GET` | `/v1/audios/voices` |
| `GET` | `/v1/audios/{name}` |
| `GET` | `/v1/auth/me` |
| `GET` | `/v1/automations/options` |
| `GET` | `/v1/browsers/status` |
| `GET` | `/v1/chat-models/generate` |
| `GET` | `/v1/chat-models/generateStream` |
| `GET` | `/v1/chat/chats/{chatId}` |
| `GET` | `/v1/chat/generate` |
| `GET` | `/v1/chat/generateStream` |
| `GET` | `/v1/chat/tools` |
| `GET` | `/v1/chats/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}` |
| `GET` | `/v1/engines/ollama/download/progress` |
| `GET` | `/v1/engines/ollama/status` |
| `GET` | `/v1/engines/parser/config` |
| `GET` | `/v1/engines/parser/list` |
| `GET` | `/v1/engines/sandbox/config/inventory` |
| `GET` | `/v1/engines/storage/types` |
| `GET` | `/v1/engines/vector-store/types` |
| `GET` | `/v1/engines/web-search/types` |
| `GET` | `/v1/files/{id}/content` |
| `GET` | `/v1/files/{id}/pdf` |
| `GET` | `/v1/files/{id}/preview` |
| `GET` | `/v1/files/{id}/status` |
| `GET` | `/v1/folders/tree` |
| `GET` | `/v1/images/text2img` |
| `GET` | `/v1/images/{name}` |
| `GET` | `/v1/knowledge-bases/list` |
| `GET` | `/v1/manual-memories/chats` |
| `GET` | `/v1/manual-memories/chats/{chatId}` |
| `GET` | `/v1/manual-memories/generate` |
| `GET` | `/v1/manual-memories/generateStream` |
| `GET` | `/v1/mcp-chats/generate` |
| `GET` | `/v1/mcp-chats/generateStream` |
| `GET` | `/v1/models` |
| `GET` | `/v1/multimodal-chats/generate` |
| `GET` | `/v1/multimodal-chats/generateStream` |
| `GET` | `/v1/notifications/list` |
| `GET` | `/v1/organizations/preview` |
| `GET` | `/v1/prompt-templates/generateStream` |
| `GET` | `/v1/prompt-templates/template` |
| `GET` | `/v1/prompt-templates/templates` |
| `GET` | `/v1/prompts` |
| `GET` | `/v1/prompts/generate` |
| `GET` | `/v1/prompts/generateStream` |
| `GET` | `/v1/prompts/roles` |
| `GET` | `/v1/queues/list` |
| `GET` | `/v1/settings` |
| `GET` | `/v1/settings/assistant` |
| `GET` | `/v1/settings/memory` |
| `GET` | `/v1/skills/file/content` |
| `GET` | `/v1/structured-outputs/actor/films` |
| `GET` | `/v1/structured-outputs/book-info` |
| `GET` | `/v1/structured-outputs/city-list` |
| `GET` | `/v1/structured-outputs/language-info` |
| `GET` | `/v1/tenants/info` |
| `GET` | `/v1/tools/catalog` |
| `GET` | `/v1/tools/selection` |
| `GET` | `/v1/videos/file/{name}` |
| `GET` | `/v1/videos/task/{taskId}` |
| `GET` | `/v1/videos/text2video` |
| `GET` | `/v1/videos/text2video/stream` |
| `POST` | `/internal/memory/turn` |
| `POST` | `/internal/retrieval/projection` |
| `POST` | `/internal/retrieval/search` |
| `POST` | `/v1/admins/chats/migrate-from-files` |
| `POST` | `/v1/agents/copy` |
| `POST` | `/v1/agents/create` |
| `POST` | `/v1/agents/delete` |
| `POST` | `/v1/agents/detail` |
| `POST` | `/v1/agents/favorite/list` |
| `POST` | `/v1/agents/favorite/toggle` |
| `POST` | `/v1/agents/list` |
| `POST` | `/v1/agents/suggested-questions` |
| `POST` | `/v1/agents/toggle` |
| `POST` | `/v1/agents/update` |
| `POST` | `/v1/api-keys/create` |
| `POST` | `/v1/api-keys/delete` |
| `POST` | `/v1/api-keys/list` |
| `POST` | `/v1/api-keys/update` |
| `POST` | `/v1/artifacts/delete` |
| `POST` | `/v1/artifacts/list` |
| `POST` | `/v1/audios/text2audio` |
| `POST` | `/v1/audit-logs/list` |
| `POST` | `/v1/auth/login` |
| `POST` | `/v1/auth/logout` |
| `POST` | `/v1/auth/password` |
| `POST` | `/v1/automations/create` |
| `POST` | `/v1/automations/delete` |
| `POST` | `/v1/automations/detail` |
| `POST` | `/v1/automations/grant/create` |
| `POST` | `/v1/automations/grant/delete` |
| `POST` | `/v1/automations/grant/list` |
| `POST` | `/v1/automations/list` |
| `POST` | `/v1/automations/pause` |
| `POST` | `/v1/automations/resume` |
| `POST` | `/v1/automations/run` |
| `POST` | `/v1/automations/run/cancel` |
| `POST` | `/v1/automations/runs/list` |
| `POST` | `/v1/automations/update` |
| `POST` | `/v1/automations/validate-trigger` |
| `POST` | `/v1/chat/completions` |
| `POST` | `/v1/chat/feedback` |
| `POST` | `/v1/chats/delete` |
| `POST` | `/v1/chats/list` |
| `POST` | `/v1/chats/message/list` |
| `POST` | `/v1/chats/new` |
| `POST` | `/v1/chats/summary/rename` |
| `POST` | `/v1/customer-services/chat` |
| `POST` | `/v1/customer-services/md/search` |
| `POST` | `/v1/engines/ollama/download/task/list` |
| `POST` | `/v1/engines/ollama/model/check` |
| `POST` | `/v1/engines/ollama/model/download` |
| `POST` | `/v1/engines/ollama/model/list` |
| `POST` | `/v1/engines/parser/check` |
| `POST` | `/v1/engines/parser/config/update` |
| `POST` | `/v1/engines/parser/reconnect` |
| `POST` | `/v1/engines/sandbox/check` |
| `POST` | `/v1/engines/sandbox/config/create` |
| `POST` | `/v1/engines/sandbox/config/delete` |
| `POST` | `/v1/engines/sandbox/config/list` |
| `POST` | `/v1/engines/sandbox/config/update` |
| `POST` | `/v1/engines/sandbox/template/query` |
| `POST` | `/v1/engines/storage/create` |
| `POST` | `/v1/engines/storage/delete` |
| `POST` | `/v1/engines/storage/list` |
| `POST` | `/v1/engines/storage/set-default` |
| `POST` | `/v1/engines/storage/test` |
| `POST` | `/v1/engines/storage/update` |
| `POST` | `/v1/engines/vector-store/create` |
| `POST` | `/v1/engines/vector-store/delete` |
| `POST` | `/v1/engines/vector-store/list` |
| `POST` | `/v1/engines/vector-store/test` |
| `POST` | `/v1/engines/vector-store/update` |
| `POST` | `/v1/engines/web-search/create` |
| `POST` | `/v1/engines/web-search/delete` |
| `POST` | `/v1/engines/web-search/list` |
| `POST` | `/v1/engines/web-search/patch` |
| `POST` | `/v1/engines/web-search/test` |
| `POST` | `/v1/engines/web-search/update` |
| `POST` | `/v1/files/check` |
| `POST` | `/v1/files/delete` |
| `POST` | `/v1/files/delete-upload` |
| `POST` | `/v1/files/list` |
| `POST` | `/v1/files/md/upload` |
| `POST` | `/v1/files/merge-chunk` |
| `POST` | `/v1/files/re-vectorize` |
| `POST` | `/v1/files/remark` |
| `POST` | `/v1/files/upload-chunk` |
| `POST` | `/v1/folders/delete` |
| `POST` | `/v1/folders/file/list` |
| `POST` | `/v1/folders/move` |
| `POST` | `/v1/folders/rename` |
| `POST` | `/v1/images/text2img` |
| `POST` | `/v1/knowledge-bases/create` |
| `POST` | `/v1/knowledge-bases/delete` |
| `POST` | `/v1/knowledge-bases/detail` |
| `POST` | `/v1/knowledge-bases/list-all` |
| `POST` | `/v1/knowledge-bases/update` |
| `POST` | `/v1/mcp-services/create` |
| `POST` | `/v1/mcp-services/credential/delete` |
| `POST` | `/v1/mcp-services/credential/update` |
| `POST` | `/v1/mcp-services/delete` |
| `POST` | `/v1/mcp-services/detail` |
| `POST` | `/v1/mcp-services/list` |
| `POST` | `/v1/mcp-services/test` |
| `POST` | `/v1/mcp-services/tool/list` |
| `POST` | `/v1/mcp-services/update` |
| `POST` | `/v1/members/delete` |
| `POST` | `/v1/members/invite` |
| `POST` | `/v1/members/leave` |
| `POST` | `/v1/members/list` |
| `POST` | `/v1/members/update-role` |
| `POST` | `/v1/models/create` |
| `POST` | `/v1/models/credential/status` |
| `POST` | `/v1/models/credential/update` |
| `POST` | `/v1/models/delete` |
| `POST` | `/v1/models/update` |
| `POST` | `/v1/multimodal-chats/generateStream` |
| `POST` | `/v1/notifications/delete` |
| `POST` | `/v1/notifications/read` |
| `POST` | `/v1/organizations/agent-share/create` |
| `POST` | `/v1/organizations/agent-share/delete` |
| `POST` | `/v1/organizations/agent-share/list` |
| `POST` | `/v1/organizations/create` |
| `POST` | `/v1/organizations/delete` |
| `POST` | `/v1/organizations/detail` |
| `POST` | `/v1/organizations/invite-code` |
| `POST` | `/v1/organizations/join` |
| `POST` | `/v1/organizations/join-by-id` |
| `POST` | `/v1/organizations/join-request/list` |
| `POST` | `/v1/organizations/join-request/review` |
| `POST` | `/v1/organizations/leave` |
| `POST` | `/v1/organizations/list` |
| `POST` | `/v1/organizations/member/delete` |
| `POST` | `/v1/organizations/member/invite` |
| `POST` | `/v1/organizations/member/list` |
| `POST` | `/v1/organizations/member/update-role` |
| `POST` | `/v1/organizations/request-upgrade` |
| `POST` | `/v1/organizations/search` |
| `POST` | `/v1/organizations/tenant-search` |
| `POST` | `/v1/organizations/update` |
| `POST` | `/v1/prompt-templates/generate` |
| `POST` | `/v1/queues/task/action` |
| `POST` | `/v1/queues/task/list` |
| `POST` | `/v1/queues/task/purge-archived` |
| `POST` | `/v1/settings/assistant/update` |
| `POST` | `/v1/settings/memory/enabled` |
| `POST` | `/v1/settings/memory/update` |
| `POST` | `/v1/settings/update` |
| `POST` | `/v1/skills/catalog/delete` |
| `POST` | `/v1/skills/catalog/install` |
| `POST` | `/v1/skills/catalog/list` |
| `POST` | `/v1/skills/catalog/register` |
| `POST` | `/v1/skills/file/list` |
| `POST` | `/v1/skills/list` |
| `POST` | `/v1/speeches` |
| `POST` | `/v1/tenants/update` |
| `POST` | `/v1/tools/selection` |
| `POST` | `/v1/videos/text2video` |

### 脚本修不了、必须人工确认的偏差

| # | 偏差 | 为什么脚本修不了 | 谁来确认 |
|---|---|---|---|
| 1 | 上一版文档「验证：149 个端点全部实测 LIVE」—— **现在源码扫出 238 个端点** | 「实测 LIVE」是运行时结论，脚本只能看源码 | qa（任务 #13 / #25 重跑快照） |
| 2 | 上一版文档「接入要点 · 鉴权」写的是**两套口径**（catalog 走 `X-User-Id` 缺省 `0`、memory 走 body `operatorUserId` 缺省 `default-user`） | 已按 `docs/api/API-UNIFICATION.md` §5 改写成「身份只从 `AuthContext` 取」，但**改造尚未落地**，文档现在描述的是**目标态** | be-auth（#2）+ 各模块身份接线任务 |
| 3 | 上一版文档「§0.2 统一 `POST /v13/<资源>/<动作>`」 | 路径统一后全部变成 `/v1/**`，已改写 | — |
| 4 | `AiCustomerServiceController` 的 18 个端点**分属两个新 domain**（`knowledge-bases` / `files`），类级 `@RequestMapping` 必须拆 | 脚本只能给出目标路径，**怎么拆（方法级注解 vs 拆两个类）由实现者决定** | be-knowledge（#10） |
| 5 | `SpeechController` 旧 base `/v2/ai` 与 `ChatClientController` **撞前缀但分属两个服务** | 新路径已分开（`/v1/speeches` vs `/v1/chat-clients`），但**网关旧路径别名必须分两条 route 且顺序敏感** | arch-api（#11）+ qa |
| 6 | `ChatSessionController` 的 `GET|DELETE /v1/chats/{uuid}` 会吃掉 `/v1/chats/completion`、`/v1/chats/list`、`/v1/chats/new` 等字面量路径 | 脚本给不出修复，**必须把路径变量约束成 UUID 正则**（`{uuid:[0-9a-fA-F-]{36}}`） | be-memory-chat（#7）**必做** |
| 7 | `ControllerPathTests`（`smartqa-chat/src/test`）扫的包是 `com.smartqa.service`，**全仓不存在这个包** → 断言永远通过 | 改包名 / 改成 ArchUnit 是测试改造，超出文档生成范围 | team-lead 派活 |
| 8 | `/admin/**`（新 `/v1/admins/**`）当前**完全无鉴权**且网关公开路由，`DELETE /admin/chats` 能删光全部会话 | 安全决策不能由脚本做 | **team-lead 拍板**（`docs/api/API-UNIFICATION.md` §7.3） |
| 9 | 上一版文档「前端须知：12 处必须知道的口径」里引用的**全是旧路径** | 路径统一落地后需要整节更新，脚本不做语义改写 | T26 定稿时统一改 |
| 10 | 上一版文档「十四个未接入设置分区 → 端点」表里的路径全是旧路径 | 同上 | T26 |

---

<!-- 以下为手写章节，由 _gen_api_doc.py 从上一版 BACKFILL-API.md 原样保留，脚本不生成也不改写。 -->
<!-- ⚠️ 本节引用的路径全部是**旧路径**（/v13/**、/v2/ai/**、/customer-service/** …）。
     路径统一落地后由 T26 统一更新；在此之前请以本文档上方各 Controller 的「新路径」列为准。 -->

## 前端须知：12 处**必须知道**的口径（照着写就不会对不上）

> 这一节是**实现者实测后回写的**，有的是实现时才发现的细节，比契约文档更贴近真实代码。

| # | 能力 | 口径 | 出处 |
|---|---|---|---|
| 1 | 智能体 | `AgentVO.disabledByMe` 落在 `t_ai_agent.disabled_by_me`（**A-7「对本人停用」**的落点，**≠ 全局 `enabled`**） | `deploy/db/10_catalog_agent.sql` |
| 2 | 智能体 | `AgentConfigVO` 比契约 §4.2 **多 4 个可选字段** `mcpSelectionMode` / `mcpServices` / `skillsSelectionMode` / `selectedSkills`（`AgentVO` 的四个徽章要它们）+ `starterQuestions`（A-13 用）。**都是新增，前端照契约抄字段不受影响** | `AgentConfigVO` |
| 3 | 智能体 | ⚠️ **`lastUsedAt` 列在，但目前没有任何代码写它** —— 智能体实际运行在 chat 服务，catalog 收不到「用过」信号。**「最近使用」tab 现在会一直是空的**，等 chat 侧接上写入才有数据 | `t_ai_agent.last_used_at` |
| 4 | 自动化 | ⚠️ **cron 一律 6 段（秒起）** `秒 分 时 日 月 周`，例 `0 0 9 * * MON-FRI`。**`@daily` 这类 descriptor 不支持**（非法 → `20054`）。**与 WeKnora 的 5 段不兼容** —— 表单默认给 6 段模板 | Spring `CronExpression`（零依赖） |
| 5 | 自动化 | `trigger.timezone` 是 **IANA 名**（如 `Asia/Shanghai`），**空 = UTC** | |
| 6 | 自动化 | ⚠️ **`GET /v13/notification/list` 的 `data` 是一个对象** `{items[], pending, unread, readCount, nextCursor}`，**不是裸数组** —— 拆信封那段要单独处理这一条 | `NotificationController` |
| 7 | 产物 | ⚠️ **`fileType` 同名两义，两个 VO 不要混用**：<br>· `ArtifactVO.fileType`（**列表项**）= **扩展名**（`pdf`/`docx`/`png`…）→ 支撑分类 tab 和 `fileTypes` 过滤<br>· `FileContentVO.fileType`（**B-4 / B-7 预览载荷**）= **预览类型**（`markdown`/`pdf`/`text`）→ 决定怎么渲染<br>后者是**前端已有的 A 类类型**（`api.d.ts:414-421`），**一个字不许改** | `ArtifactVO` / `FileContentVO` |
| 8 | 产物 | `index` 是**对外协议名**；数据库列叫 `artifact_idx`、DO 字段叫 `artifactIdx`。**前端只用 `index`** | `t_ai_artifact` |
| 9 | 产物 | ⚠️ **PDF 的 `content` 是 `null`，不是报错**；`docx/xlsx/pptx`/图片 → `20046`（**能下载，不能在线看**） | `ArtifactController` |
| 10 | 产物 | **列表不返 URL** —— 下载走独立端点，**下载时服务端重新校验归属**。`sourcePath` 是存储相对路径，不是可访问 URL | |
| 11 | 文件夹 | ⚠️ **路径串模型，不是文件夹表**：根目录 = **空串**（**不是 `/`**），`NULL` ≡ 根目录，无前导斜杠；层级 ≤16 / 单段 ≤128 / 总长 ≤1024，超了抛 `20085`（**不截断**）。**没有「新建空文件夹」这个能力**（路径串模型表达不了，WeKnora 也没有） | `deploy/db/30_knowledge_folder.sql` |
| 12 | 文件夹 | `POST /customer-service/folder/rename` 比契约多一个**可选 `newPath`** —— 只带 `path`+`newName` 是原地改末段，带 `newPath` 才能「换父目录」。`POST /customer-service/folder/delete` = 把该文件夹（含子树）里的文件**全部挪到根目录**，**不删文件**（根目录删不了 → `20084`） | |

### 另外 4 条通用口径

- **组织角色只有 `admin` / `editor` / `viewer` 三档**（lead 拍板）。前端 scout 原稿里的 `owner/admin/contributor/viewer` **已作废**。**不能移除最后一个 `admin`**（`20067`）。
- **审计日志**用**游标分页**：请求 `afterId` + `limit`，响应顶层 `size` / `hasMore` / `nextCursor`；**`nextCursor` 为 `0` 表示没有更老的行**。
- **API 密钥**：列表只给**掩码**（`sk-h…b68d`）；**明文 `token` 只在创建那一次响应里返回**，之后永远拿不回。
- **MCP / 模型 / 引擎凭据**：出参只有 `{ configured: boolean }`，**明文永不回下发**（写入走独立的 credential 子资源）。

---

## 前端接入 checklist（展开）

### 五个占位页

| 页面 | 前端要改的点 | 端点 |
|---|---|---|
| `agents/AgentList.vue` | 加 `#default` 插槽放卡片网格；4 个 tab 接 `scope`；搜索接 `keyword`；「新建」去掉 `disabled` | §智能体 13 条 |
| `artifacts/ArtifactLibrary.vue` | 加列表插槽；分类 tab 接 `fileTypes`（**扩展名数组**）；搜索接 `keyword`；下载 / 删除 / 预览 | §产物库 5 条 |
| `automation/AutomationList.vue` | 加列表插槽；两个 tab 接 `enabled`；搜索接 `keyword`；运行 / 编辑 / 删除 / 暂停 | §自动化与通知 |
| `organization/OrganizationList.vue` | 加列表插槽；3 个 tab 接 `scope`；搜索接 `keyword`；卡片菜单 | §组织/成员 41 条 |
| `toolbox/Toolbox.vue` | 3 个 tab 各自渲染面板；角标计数接技能目录 / MCP 列表 / 浏览器状态 | §工具箱 63 条 |

### 产物分类 tab → 扩展名数组（**后端按扩展名白名单过滤**，前端照抄）

| 类别 | 扩展名 |
|---|---|
| document | `pdf` `doc` `docx` `md` `txt` `rtf` `odt` |
| spreadsheet | `xlsx` `xls` `csv` `tsv` `ods` |
| presentation | `pptx` `ppt` `key` `odp` |
| image | `png` `jpg` `jpeg` `gif` `svg` `webp` `bmp` `avif` `tif` `tiff` `heic` `heif` `apng` |
| web | `html` `htm` |
| data | `json` `xml` `yaml` `yml` `zip` |

### 十四个未接入设置分区 → 端点

| 分区 key | 端点 | 能力 |
|---|---|---|
| `assistant` 助手偏好 | `GET/POST /v13/settings/assistant[/update]` | 组织成员与设置 |
| `mymemory` 我的记忆 | `GET/POST /v13/settings/memory[/update|enabled]`（**只有配置**，条目 CRUD 本期不做） | 组织成员与设置 |
| `tenant` 空间信息 | `GET /v13/tenant/info`、`POST /v13/tenant/update` | 组织成员与设置 |
| `members` 成员管理 | `/v13/member/list|invite|update-role|delete|leave` | 组织成员与设置 |
| `ollama` Ollama | `/v13/engine/ollama/**` | 工具箱与引擎配置 |
| `vectorstore` 向量库引擎 | `/v13/engine/vector-store/**` | 工具箱与引擎配置 |
| `parser` 解析引擎 | `/v13/engine/parser/**` | 工具箱与引擎配置 |
| `storage` 存储后端 | `/v13/engine/storage/**` | 工具箱与引擎配置 |
| `sandbox` 沙箱 | `/v13/engine/sandbox/**` | 工具箱与引擎配置 |
| `websearch` 联网搜索 | `/v13/engine/web-search/**` | 工具箱与引擎配置 |
| `runtime-queues` 任务队列 | `/customer-service/runtime/**` | 任务队列 |
| `platform-api-keys` 平台 API 密钥 | `/v13/apikey/list|create|update|delete` | 组织成员与设置 |
| `system-audit-log` 审计日志 | `POST /v13/audit/list`（**游标分页**） | 组织成员与设置 |
| `integrations` 发布集成 | ❌ **本期不做** | — |

### 三个「不要自己发挥」的地方

1. **别把分页信息塞进 `data`** —— `data` 是数组，`total`/`size`/`current`/`pages` 在信封顶层（前端已有 `unwrapEnvelopeWithMeta` 能直接用）。
2. **别自己拼错误体** —— 后端失败返回 Spring 形状 `{timestamp,status,error,message,path,errorCode}`，前端读 `message`。
3. **别在 `src/types/` 里找这 5 个领域的类型** —— 前端**一个都没有**（`src/types/` 只覆盖 chat/knowledge/catalog/media/SSE），字段以**本文档的 VO 字典**为准。

---

## 前端待办（本轮未做）

5 个占位页 + 14 个设置分区的前端接入是**下一轮**任务。前端 scout 已给出逐页 checklist：

- 占位页要加 `#default` 插槽、去掉控件的 `disabled`、侧边栏去掉 `pending: true`
- 5 个占位页**前端目前连列表结构都没有**（只有 `<EmptyState>`），接上后要从零写列表区 —— 后端响应字段已按「直接支撑列定义」设计

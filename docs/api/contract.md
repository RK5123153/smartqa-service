# 后端接口契约

> **本文件是「字段口径 / 错误码」的权威说明。**
> 逐端点明细（每个端点的请求/响应字段）在 [`endpoints.md`](endpoints.md)，由脚本从源码生成。

| 想看什么 | 去哪 |
|---|---|
| 逐端点清单 + VO 字段 | [`endpoints.md`](endpoints.md) |
| 路径规范 / 旧路径映射 | [`paths.md`](paths.md) |
| 身份与鉴权 | [`auth.md`](auth.md) |
| 建表 DDL | [`../../deploy/db/README.md`](../../deploy/db/README.md) |

---

## 1. 全局约定



### 1.1 响应信封（一个字都不许改）

| 场景 | 后端类型 | 形状 |
|---|---|---|
| 单对象 / 数组 | `Response<T>`（`com.smartqa.common.utils.Response`） | `{success, message, errorCode, data}` |
| **页码分页** | **`PageResponse<T>`** | `{success, message, errorCode, data:[…], total, size, current, pages}` |
| 游标分页 | `CursorResponse<T>` | `{success, message, errorCode, data:[…], size, hasMore, nextCursor}` |

- 造法**只有** `Response.success(data)` / `PageResponse.of(data, total, current, size)` / `CursorResponse.of(data, size, hasMore, nextCursor)`。
- ⚠️ **分页字段在信封顶层**。`data` 只是数组。
  不许写成 `data: {files: [...], total: 42}` —— 前端每次都要多解一层。
- ⚠️ `pages` 一条都没有时是 **0** 不是 1。
- ⚠️ **失败不走信封**：抛 `BizException(ResponseCodeEnum.X)`，由唯一的全局 advice
  （`com.smartqa.common.controller.ApiExceptionHandler`）转成 Spring 形状
  `{timestamp, status, error, message, path, errorCode}`。**新代码不许自己拼错误体，不许新写 `@RestControllerAdvice`。**

### 1.2 分页入参

- 入参 VO **继承 `com.smartqa.common.model.common.BasePageQuery`**（字段 `current` / `size`）。
- ⚠️ **子类绝对不许加 `@Builder`** —— Lombok 的 `@Builder` 只收集本类字段，
  父类的 `current`/`size` 会被**静默丢掉**（编译能过，调用方设不进去）。
- Service 层写法照抄：
  ```java
  int current = query.currentOrDefault();
  int size = query.sizeOrDefault();
  long offset = (long) (current - 1) * size;   // ⚠️ 用 long,int 会溢出成负数
  return PageResponse.of(rows, total, current, size);
  ```
- ⚠️ **没装分页插件** —— 手写 `LIMIT #{limit} OFFSET #{offset}`，**禁止** `PaginationInnerInterceptor`。
- ⚠️ **count 查询的过滤条件必须和列表查询完全一致**（少一个 → 「共 30 条」但翻到底只有 8 条）。

### 1.3 路径与方法

- **方法**：统一 `POST /v1/<资源>/<动作>`（对齐现有 `/customer-service/knowledge-base/create` 的「资源+动作」风格）。
  只有「下载二进制」「读单条」「树形结构」用 `GET`。
- **前缀**：见 §1 表 + §2 网关路由。**路径段不许自创**，要加新前缀先确认网关路由表。
- **前端两种形态都发**：带 `/api` 前缀和不带 `/api` 前缀。网关的 `RewritePath` 会剥掉 `/api`。

### 1.4 字段命名口径（两类，必须分清）

| 类别 | 范围 | 要求 |
|---|---|---|
| **A 类：前端已有类型** | `ModelInfo` / `ToolInfo` / `RoleDoc` / `VoiceInfo` / `KnowledgeBaseDetailVO` / `FileContentResponse` / `ToolsSelection` / `CatalogModel` … | **一字不改照抄**。前端已有同名类型的（见前端 `api.d.ts`）就是这类 |
| **B 类：新领域建议名** | 5 个占位页（智能体/产物库/自动化/组织/工具箱）+ 14 个未接入设置分区 | 前端 `src/types/` 下**一个类型都没有**，scout 给的是建议名（camelCase，逐字段标了 WeKnora 来源行号）。**本契约把这些名字定死，前端将按此实现** |

> ⚠️ **B 类字段是「定死的」，不是「建议」** —— 前端会照抄，写错就是两边对不上。
> 字段来源：以 [`endpoints.md`](endpoints.md) 里各 Controller 的「VO 字典」为准。

### 1.5 跨服务引用一律存不透明字符串（**硬性**）

> 依据：[`../development/boundaries.md`](../development/boundaries.md) §1 —— 业务模块之间**只依赖 common**，
> 跨模块 import 连**编译**都过不了（更别说 ArchUnit）。

- 智能体配置里的**知识库 ID / MCP 服务 ID / 工具名 / 技能名** → `string[]`，
  **不建外键、不跨服务校验**（照抄 WeKnora 的 `knowledge_bases: string[]`）。
- 产物的 `sessionId` / `messageId` → **不透明字符串**，不 JOIN memory 的 `t_chat`。
- 自动化的 `agentId` / `modelId` → 不透明字符串。
- 需要跨服务拿数据 → 只能走 `com.smartqa.common.client.*` 的契约接口
  （`ModelCatalog` / `MemoryClient` / `RetrievalClient`），
  **不许** import `com.smartqa.common.client.http..`（ArchUnit 规则 4）。

### 1.6 时间 / 布尔 / 软删

- 时间列 `timestamptz` → Java 侧 **一律 `java.time.Instant`**（**不用 `LocalDateTime`**，pgjdbc 拒绝转）。
- 软删：`deleted boolean NOT NULL DEFAULT false` + `deleted_time timestamptz`。
  ⚠️ **禁用 `@TableLogic`**（PG boolean 报错），条件手写。
- 列表索引带 `WHERE (deleted = false)`（部分索引）。

### 1.7 已知限制（**写进每个人的交付报告**）

1. **项目没有自动建表机制**（无 Flyway / Liquibase / `schema-locations`）——
   **建表失败 = 接口 500 = 任务不算完成**。DDL 必须**手工执行**（命令见 [`../db/README.md`](../../deploy/db/README.md)）。
2. **没有分页插件**（见 §1.2）。
3. **没有 XML mapper** —— SQL 用 Java 文本块 `"""` + `@Select`/`@Insert`/`@Update`。
4. **没有自动填充** —— 时间列靠 DB 默认值，DO 里别指望 `@TableField(fill=…)`。
5. **只有一个 `@RestControllerAdvice`** —— 不许新增。
6. **全仓 0 处 `@Schema`** —— VO 文档用 **Javadoc**。
7. **PG 可空参数必须 CAST**（`CAST(#{x} AS text) IS NULL OR …`）。
8. **`@Insert` 里不许写 `RETURNING id`**（MyBatis 映射不可靠，实测返回 -1）；插重用 `ON CONFLICT … DO UPDATE`。
9. **DDL 目录不能被 gitignore 掉** —— DDL **必须**放 `deploy/db/`（见 [`../db/README.md`](../../deploy/db/README.md)）。
   （本条原文写的是「gitignore 掉的是 `docs/`」——那是 2026-12-06 的状态，`docs/` 现已进版本库。）

## 2. 网关路由



### 2.1 最终 route 表（**顺序 = 匹配顺序，第一条命中的生效**）

| # | route id | Path 谓词（成对写 /xxx 与 /api/xxx） | 打到 | 归属 |
|---|---|---|---|---|
| 1 | `block-internal` | `/internal/**` | 403 | 既有 |
| 2 | `customer-service-chat` | `/customer-service/chat`、`/customer-service/md/search` | chat | 既有 |
| 3 | `chat-completion` | `/v1/v1/v1/chat/completionsss` | chat | 既有 ⚠️必须在 `memory-chats` 前 |
| 4 | `customer-service-knowledge` | `/customer-service/**` | knowledge | 既有 |
| 5 | `catalog-models` | `/v1/models`、`/v1/prompts/**`、`/v1/prompt-templates/**` | catalog | 既有 |
| 6 | **`agent-config`** | `/v1/agents/**` | catalog | **新增** |
| 7 | **`toolbox-config`** | `/v13/toolbox/**`、`/v1/engines/**`、`/v1/models/**` | catalog | **新增** |
| 8 | **`artifact-library`** | `/v1/artifacts/**` | chat | **新增** |
| 9 | **`automation-tasks`** | `/v1/automations/**`、`/v1/notifications/**` | chat | **新增** |
| 10 | **`org-members`** | `/v1/organizations/**`、`/v1/members/**`、`/v1/tenants/**`、`/v1/audit-logs/**`、`/v1/api-keys/**`、`/v1/settings/**` | memory | **新增** |
| 11 | `memory-chats` | **`/v1/chats/**`**、`/v1/chats/**`、`/admin/**` | memory | 既有 ⚠️**`/v13/**` 已收窄成 `/v1/chats/**`** |
| 12 | `media-speech` | `/v1/speeches`、`/v9|10|11|12/v1/chat-models/**` | media | 既有 |
| 13 | `chat-rest` | `/v1/chat-models/**`、`/v2|4|8/v1/chat-models/**`、`/v1/mcp-chats/**` | chat | 既有 |

> **6 条新 route 里只有 5 条** —— 知识库文件夹那条 **不新增**（`/customer-service/**` 已经整体指向 knowledge）。


### 2.3 路径前缀禁区（**新接口一律不许落在这些前缀下**）

| 禁落前缀 | 会被谁抢走 | 表现 |
|---|---|---|
| `/admin/**` | `memory-chats` | 404 "No static resource" |
| `/v1/chats/**` | `memory-chats` | 同上 |
| `/v1/chats/**` | `memory-chats` | 同上 |
| `/v1/v1/chats/**` `/v1/manual-memories/**` `/v1/structured-outputs/**` `/v1/mcp-chats/**` `/v1/chat-models/**` | `chat-rest` | 同上 |
| `/v1/multimodal-chats/**` `/v1/images/**` `/v1/audios/**` `/v1/videos/**` | `media-speech` | 同上 |
| `/v1/prompts/**` `/v1/prompt-templates/**` | `catalog-models` | 同上 |
| `/customer-service/chat` `/customer-service/md/search` | `customer-service-chat`（→ chat） | 同上 |
| `/internal/**` | `block-internal` | **403** |

> ⚠️ 组织域特别提醒：「成员管理」很容易顺手写成 `/admin/member/**` ——
> **`/admin/**` 是 memory 服务的**，必须用 `/v1/members/**`。

### 2.4 排障速查（**实测过的真实响应体，2026-12-06**）

⚠️ **两种 404 的响应体形状不一样，这是最快的判别方法 —— 看有没有 `requestId` 字段**：

| 响应体长什么样 | 含义 | 怎么修 |
|---|---|---|
| `{"timestamp":…,"path":…,"status":404,"error":"Not Found","requestId":"331d3e1d-13","message":"No static resource v13/xxx for request 'http://…'","exception":"org.springframework.web.reactive.resource.NoResourceFoundException"}` | **网关自己返的 404 = 没命中任何 route**。`requestId` + `exception` + `message` 带 "for request" | 路径前缀写错了 / 忘了写 `/api` 那一份 / route 漏了 |
| `{"timestamp":…,"status":404,"error":"Not Found","message":"No static resource v13/agent/list.","path":"/v13/agent/list"}` | **命中了 route，但目标服务里没这个端点**。**没有 `requestId`、没有 `exception`**，`message` 结尾就是一个句点 | Controller 没写 / `@RequestMapping` 路径和前端调的不一致 |

> 换句话说：**有 `requestId` = 路由问题；没有 `requestId` = 代码问题。**

| 现象 | 含义 |
|---|---|
| **503** | 未命中任何 route 时的另一种响应形态（yml:55-56 注释）。**别误判成「服务没起」**，先查路由表 |
| **404 但服务是活的** | 见上表第二行 |
| 404 `No static resource chat/completion.` | 老坑：`chat-completion` 掉到 `memory-chats` 后面了（现已修好） |

## 3. 错误码

### 3.1 段位分配（谁归谁）



**总约定**（`ResponseCodeEnum` 的类注释）：`1xxxx` = 通用异常（系统级），`2xxxx` = 业务异常。
**加新码只加枚举项，不改老码的文案和 `httpStatus`** —— 前端可能已经按老文案做提示了。

| 段位 | 领域 | 归属 | 已用 | 空闲 |
|---|---|---|---|---|
| `10000` | 系统内部错误（兜底） | 公共 | 1 | `10002`-`10099` |
| `10001` | 参数错误（`PARAM_NOT_VALID`） | 公共 | 1 | |
| `20001`-`20002` | 会话不存在 / 游标无效 | 公共 | 2 | |
| `20003`-`20028` | AI 智能客服（上传 / 分片 / 知识库管理） | knowledge | 26 | |
| **`20029`-`20039`** | **智能体** | 智能体（catalog 模块） | 11 | 0 |
| **`20040`-`20049`** | **产物与文档预览** | 产物（chat 模块） | 10 | 0 |
| **`20050`-`20059`** | **自动化** | 自动化（chat 模块） | 10 | 0 |
| **`20060`-`20069`** | **组织与成员** | 组织（memory 模块） | 10 | 0 |
| **`20070`-`20079`** | **工具箱与引擎配置** | 工具箱（catalog 模块） | 10 | 0 |
| **`20080`-`20089`** | **知识库文件夹 / 任务队列** | 知识库文件夹（knowledge 模块） | 10 | 0 |
| **`20090`-`20099`** | **鉴权与身份** | **auth 模块** | 0 → **10** | **0（已满）** |

### 4.1 铁律

1. **不许硬塞别人段里的码。** 要用别人段里的码 → 先找 api-architect 挪段。
   （例：自动化的枚举校验需要「参数不合法」，**没有新造 20090**，而是用了通用的 `10001` —— 因为自动化段 20050-20059 已满，而 20090 段当时还没分配。）
2. **段满了就申请新段**，不要往别人的段尾塞。
3. **码的语义边界要清楚**，不能两个码含义重叠。已裁决的一组：
   - `20097 AUTH_PERMISSION_DENIED`（403）= **身份层**越权：token 有效，但 userId 和资源 owner 对不上。
   - `20069 ORG_PERMISSION_DENIED`（400）= **组织域**权限不够：不是该组织成员 / 角色不够。
   - `20065 ORG_MEMBER_NOT_FOUND` = 成员不存在；`20067 ORG_MEMBER_LAST_OWNER` = 最后一个管理员。
   - **common 的 `requireOrgRole(...)` 直接抛 `20069`，不用 20097**（common 能直接引用 `ResponseCodeEnum`，没有依赖问题），memory 组织域不需要再 catch 换码。
4. **HTTP 状态码是给客户端的说明书**：默认 400（「你的请求不对，重试没用」）；**只有服务端自己出问题的码才给 500**（磁盘 IO 失败、数据库抖了一下）。前端靠这个决定要不要重试。

### 4.2 智能体可见性：`20029` 与 `20097` 的分工（源码级）

> 来源：catalog 模块的身份接线（`AgentService.java`，代码已写好、测试全绿）。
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
> 这条分工是我裁决的用码边界的具体落点（§4.1 第 3 条）。

`20029` 另有两个**与归属无关**的来源：
- `requireAgent(id)`：`id == null` / 行不存在 / 已软删（`deleted = true`）
- `create()` / `copy()` 插入后按 code 反查主键查不到（**写完读不回来**的兜底）

**无 token**：13 个 agent 端点全部 **401 + `20090 AUTH_REQUIRED`**
—— `AuthContext.requireUserId()` 没 principal 就抛（**鉴权已无 shadow/enforced 开关，一律强制**）
（口径见 `auth.md` §0.1）。

### 4.3 已分配的 20090-20099（be-auth，当前新增）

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

### 3.2 全表（每个码的含义）



> ✅ 已核对：**无重号**、**不与已有 10000-10001 / 20001-20028 冲突**、每段都有
> `NOT_FOUND` / `NAME_DUPLICATED` / `CANT_DELETE` 三类。

### 4.1 智能体 20029-20039

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20029 | `AGENT_NOT_FOUND` | 智能体不存在 | 400 |
| 20030 | `AGENT_NAME_EMPTY` | 智能体名称不能为空 | 400 |
| 20031 | `AGENT_NAME_DUPLICATED` | 已经有同名的智能体了，换一个名字吧 | 400 |
| 20032 | `AGENT_BUILTIN_CANT_DELETE` | 内置智能体不允许删除 | 400 |
| 20033 | `AGENT_BUILTIN_CANT_UPDATE` | 内置智能体不允许修改 | 400 |
| 20034 | `AGENT_DISABLED` | 这个智能体已停用，先启用才能用 | 400 |
| 20035 | `AGENT_CONFIG_INVALID` | 智能体配置不合法，请检查后重试 | 400 |
| 20036 | `AGENT_MODEL_NOT_FOUND` | 智能体绑定的模型不存在 | 400 |
| 20037 | `AGENT_SHARE_NOT_FOUND` | 共享记录不存在 | 400 |
| 20038 | `AGENT_SHARE_DUPLICATED` | 已经共享过了，不用再共享一次 | 400 |
| 20039 | `AGENT_FAVORITE_FAILED` | 收藏失败，请稍后重试 | **500** |

### 4.2 产物与文档预览 20040-20049

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20040 | `ARTIFACT_NOT_FOUND` | 产物不存在 | 400 |
| 20041 | `ARTIFACT_FILE_MISSING` | 产物文件已丢失，无法下载 | 400 |
| 20042 | `ARTIFACT_DOWNLOAD_FAILED` | 产物下载失败，请稍后重试 | **500** |
| 20043 | `ARTIFACT_DELETE_FAILED` | 产物删除失败，请稍后重试 | **500** |
| 20044 | `ARTIFACT_CANT_DELETE` | 这个产物正在被引用，删不掉 | 400 |
| 20045 | `ARTIFACT_NAME_DUPLICATED` | 已经有同名的产物了，换一个名字吧 | 400 |
| 20046 | `ARTIFACT_TYPE_NOT_SUPPORTED` | 暂不支持预览这种文件格式 | 400 |
| 20047 | `ARTIFACT_CONTENT_READ_FAILED` | 产物内容读取失败 | **500** |
| 20048 | `PREVIEW_NOT_FOUND` | 文件不存在，无法预览 | 400 |
| 20049 | `PREVIEW_FAILED` | 文件预览失败，请稍后重试 | **500** |

### 4.3 自动化 20050-20059

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20050 | `AUTOMATION_NOT_FOUND` | 自动化任务不存在 | 400 |
| 20051 | `AUTOMATION_NAME_EMPTY` | 自动化任务名称不能为空 | 400 |
| 20052 | `AUTOMATION_NAME_DUPLICATED` | 已经有同名的自动化任务了 | 400 |
| 20053 | `AUTOMATION_INSTRUCTION_EMPTY` | 自动化任务的指令不能为空 | 400 |
| 20054 | `AUTOMATION_TRIGGER_INVALID` | 触发条件不合法，请检查 cron 表达式 | 400 |
| 20055 | `AUTOMATION_RUN_NOT_FOUND` | 运行记录不存在 | 400 |
| 20056 | `AUTOMATION_ALREADY_RUNNING` | 上一个任务还没跑完，请等它结束 | 400 |
| 20057 | `AUTOMATION_CANT_DELETE` | 运行中的自动化不能删除，请先暂停 | 400 |
| 20058 | `AUTOMATION_RUN_FAILED` | 自动化执行失败，请查看运行记录 | 400 |
| 20059 | `AUTOMATION_GRANT_NOT_FOUND` | 授权记录不存在 | 400 |

### 4.4 组织与成员 20060-20069

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20060 | `ORG_NOT_FOUND` | 组织不存在 | 400 |
| 20061 | `ORG_NAME_EMPTY` | 组织名称不能为空 | 400 |
| 20062 | `ORG_NAME_DUPLICATED` | 已经有同名的组织了 | 400 |
| 20063 | `ORG_CANT_DELETE` | 组织下还有成员，请先清空成员 | 400 |
| 20064 | `ORG_INVITE_CODE_INVALID` | 邀请码无效或已过期 | 400 |
| 20065 | `ORG_MEMBER_NOT_FOUND` | 成员不存在 | 400 |
| 20066 | `ORG_MEMBER_ALREADY_JOINED` | 你已经是组织成员了 | 400 |
| 20067 | `ORG_MEMBER_LAST_OWNER` | 至少要保留一个管理员，不能移除最后一个 | 400 |
| 20068 | `ORG_ROLE_INVALID` | 角色不合法，只能是 admin / editor / viewer | 400 |
| 20069 | `ORG_PERMISSION_DENIED` | 没有权限做这个操作 | 400 |

### 4.5 工具箱与引擎配置 20070-20079

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20070 | `TOOLBOX_SERVICE_NOT_FOUND` | 服务不存在 | 400 |
| 20071 | `TOOLBOX_NAME_EMPTY` | 名称不能为空 | 400 |
| 20072 | `TOOLBOX_NAME_DUPLICATED` | 已经有同名的服务了 | 400 |
| 20073 | `TOOLBOX_CONNECT_FAILED` | 连不上对方服务，请检查地址和凭据 | **500** |
| 20074 | `TOOLBOX_CREDENTIAL_NOT_CONFIGURED` | 凭据还没配，请先填上密钥 | 400 |
| 20075 | `TOOLBOX_TOOL_NOT_FOUND` | 找不到这个工具 | 400 |
| 20076 | `TOOLBOX_TEST_FAILED` | 连通性测试没通过 | 400 |
| 20077 | `TOOLBOX_CANT_DELETE` | 这个服务正在被智能体使用，删不掉 | 400 |
| 20078 | `ENGINE_CONFIG_NOT_FOUND` | 引擎配置不存在 | 400 |
| 20079 | `ENGINE_CONFIG_INVALID` | 引擎配置不合法 | 400 |

### 4.6 知识库文件夹 / 任务队列 20080-20089

| 码 | 枚举名 | 文案 | HTTP |
|---|---|---|---|
| 20080 | `FOLDER_NOT_FOUND` | 文件夹不存在 | 400 |
| 20081 | `FOLDER_NAME_EMPTY` | 文件夹名称不能为空 | 400 |
| 20082 | `FOLDER_NAME_DUPLICATED` | 同一层下已经有同名文件夹了 | 400 |
| 20083 | `FOLDER_NOT_EMPTY` | 文件夹里还有文件，请先移走 | 400 |
| 20084 | `FOLDER_CANT_DELETE` | 系统文件夹不允许删除 | 400 |
| 20085 | `FOLDER_PATH_INVALID` | 文件夹路径不合法 | 400 |
| 20086 | `FILE_MOVE_FAILED` | 文件移动失败，请稍后重试 | **500** |
| 20087 | `QUEUE_NOT_FOUND` | 队列不存在 | 400 |
| 20088 | `TASK_NOT_FOUND` | 任务不存在 | 400 |
| 20089 | `TASK_ACTION_FAILED` | 任务操作失败，请稍后重试 | **500** |

---

## 4. 给前端的对照说明



### 5.1 5 个占位页（前端目前**连列表结构都没有**）

| 页面 | 前端要改的点 | 对应接口 |
|---|---|---|
| `agents/AgentList.vue` | 加 `#default` 插槽放卡片网格；4 个 tab 接 `scope`；搜索接 `keyword`；「新建」去掉 `disabled` | A-1…A-13 |
| `artifacts/ArtifactLibrary.vue` | 加列表插槽；4 个分类 tab 接 `fileTypes`；下载接 B-3；删除接 B-2；预览接 B-4 | B-1…B-5 |
| `automation/AutomationList.vue` | 加列表插槽；两个 tab 接 `enabled`；搜索接 `keyword`；运行/编辑/删除/开关接 C-8/C-4/C-5/C-6+C-7 | C-1…C-15 |
| `organization/OrganizationList.vue` | 加列表插槽；3 个 tab 接 `scope`；搜索接 `keyword`；卡片菜单接 D-4/D-12/D-5 | D-1…D-21 |
| `toolbox/Toolbox.vue` | 3 个 tab 各自渲染面板；角标计数接 F-2/F-8/F-17 | F-1…F-17 |

### 5.2 ⚠️ 前端必须知道的 3 处**改名 / 口径变更**

| # | 变更 | 说明 |
|---|---|---|
| 1 | **成员角色只有 `admin` / `editor` / `viewer` 三档** | 角色只有三档（不是四档）。「不能移除最后一个 admin」的 409 铁律保留 |
| 2 | **`AgentVO` 多了 `lastUsedAt`** | 「最近使用」tab 的排序依据 |
| 3 | **产物按 `id` 删，不按三元组** | 产物有独立主键（lead 分歧 2）；三元组仍兼容传入 |

### 5.3 14 个未接入设置分区 → 接口映射

| 分区 key | 接口 | 开发者 |
|---|---|---|
| `assistant` 助手偏好 | E-13 / E-14 | 组织 |
| `mymemory` 我的记忆 | E-15 / E-16 / E-17（P1）；条目 CRUD 本期不做 | 组织 |
| `tenant` 空间信息 | E-1 / E-2 | 组织 |
| `members` 成员管理 | E-3…E-7 | 组织 |
| `ollama` Ollama | G-1…G-6（P1） | 工具箱 |
| `vectorstore` 向量库引擎 | G-7…G-12（P1） | 工具箱 |
| `parser` 解析引擎 | G-13…G-17（P1） | 工具箱 |
| `storage` 存储后端 | G-18…G-24（P1） | 工具箱 |
| `sandbox` 沙箱 | G-25…G-31（P1） | 工具箱 |
| `websearch` 联网搜索 | G-32…G-38（P1） | 工具箱 |
| `runtime-queues` 任务队列 | QUEUE-1…QUEUE-4（P1） | 知识库文件夹 |
| `platform-api-keys` 平台 API 密钥 | E-8…E-11 | 组织 |
| `system-audit-log` 审计日志 | E-12 | 组织 |
| `integrations` 发布集成 | **本期不做**（WeKnora 的 7 个集成标签超出范围） | — |

> 前端还有 7 个**已接入**分区：`models` → I-2…I-5、`tools` → I-7、`system` → I-8/I-9。
> **I-7（`POST /v1/tools/selection`，持久化「默认启用的工具集合」）**
> → 归 **工具箱**（catalog，`/v1/models/**` 那条 route 不覆盖它 → **需要加进 `toolbox-config` 的 Path**）。

### 5.4 前端约定的 5 个写死路径（**全部采纳**）

`POST /v1/models/create`、`POST /v1/models/update`、`POST /v1/models/delete`、
`GET /v1/settings`、`POST /v1/settings/update` —— 前端零改动。

---


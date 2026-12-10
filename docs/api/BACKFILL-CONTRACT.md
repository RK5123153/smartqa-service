# BACKFILL-CONTRACT —— 后端回填能力契约（**唯一真相**）

> **冻结人**：api-architect · **冻结日期**：2026-12-06 · **任务**：T4
> **适用范围**：6 个并行实现者（impl-agents / impl-artifacts / impl-automation / impl-org / impl-toolbox / impl-kbfolder）
>
> ⚠️ **本文件是「唯一真相」**。任何人（包括架构师自己）在实现期间要改这里的约定，
> **必须先在群里说清楚并同步改本文件**，不许口头改、代码里各写各的。

---

## 0. 怎么用这份文档

### 0.1 四份必读前置（**以它们为准，本文件不重复解释**）

| # | 文档 | 管什么 | 谁写的 |
|---|---|---|---|
| 1 | `docs/api/BACKFILL-CODE-RULES.md` | **代码风格**：六层骨架 / 分页写法 / SQL 写法 / 异常 / 时间字段 / 7 条硬规则 | lead 实测 |
| 2 | `docs/api/BACKFILL-DB-CONVENTIONS.md` | **数据库**：5 个 PG 库的拓扑 / 建表 SQL 模板 / DO 模板 / DDL 怎么真正跑上去 | lead 实测 |
| 3 | `docs/api/BACKFILL-CONSTRAINT-ADDENDUM.md` | **边界**：ArchUnit 5 条规则原文 / 各模块包结构现状 / `deploy/db/` 落点 / 测试的两个坑 | lead 实测 |
| 4 | `.ai-memory/20261205/scout-frontend.md` **§6** | **接口清单与字段**：153 条，每条带请求/响应字段与来源行号 | frontend-scout |

> ⚠️ **本文件与上面 4 份冲突时，以上面 4 份为准**（它们是实测出来的，本文件是推导出来的）。
> 但**本文件在「路径 / 错误码段 / 包名 / 表名 / DDL 文件名」这 5 项上是最终裁决** —— 这 5 项只能看本文件。

### 0.2 红线：只有架构师能改的文件

> 以下文件**任何人都不许改**，包括想「顺手优化一下」的：

| 文件 | 为什么锁死 |
|---|---|
| `smartqa-common/src/main/java/com/smartqa/common/enums/ResponseCodeEnum.java` | 错误码总目录，改了老码前端提示就飘 |
| `smartqa-gateway/src/main/resources/application.yml` | 网关路由表，改了顺序 = 全线 404 |
| 根 `pom.xml` | 依赖树 + 插件版本 |
| `deploy/db/**` 目录下的**别人**的 DDL 文件 | 一个能力一个文件，撞了必冲突 |
| `smartqa-integration-tests/**`（ArchUnit 边界测试） | **门禁资产**，改它来凑通过 = 作弊 |

> 另外这 3 个也归架构师：`smartqa-chat/.../ChatApplication.java`（已由架构师加好 `@MapperScan`）、
> `smartqa-common` 下的**任何**公共类（`Response` / `PageResponse` / `CursorResponse` / `BasePageQuery` / `BizException` …）。

### 0.3 五条铁律（背下来）

1. **严禁**修改 `WeKnora/**` 和 `smartqa-web/**` 的任何文件（只读参考）。
2. **严禁** `git commit` / `git push` / `git add`。
3. **严禁**改已有 `ResponseCodeEnum` 条目的文案；**严禁**改已有接口的签名/响应形态（向后兼容）。
4. **严禁**改门禁资产（断言脚本 / ArchUnit 测试）来凑通过。
5. 响应信封 `{success, message, errorCode, data}`；**分页字段在信封顶层，不在 `data` 里**。

### 0.4 本轮做 / 不做（范围冻结）

| 标记 | 含义 |
|---|---|
| **P0** | **本轮必交付**。缺一条 = 交付不完整 |
| **P1** | 本轮尽量做。做不完**不算失败**，但必须在交付报告里逐条列出「哪些没做、为什么」 |
| **不做** | 本轮明确不做。**实现了算越界**（会污染 DDL 和验收面） |

---

## 1. 总表：6 个实现者一览

> **这张表就是分工的边界。任何一条接口都必须能在这张表里找到自己的行。**

| 实现者 | 业务线 | 网关前缀 | route id | 模块 | 包前缀 | 库 | DDL 文件 | 错误码段 | 接口数 |
|---|---|---|---|---|---|---|---|---|---|
| **impl-agents** | 智能体 | `/v13/agent/**` | `agent-config` | smartqa-**catalog** | `com.smartqa.catalog.agent` | **pg_catalog** | `deploy/db/10_catalog_agent.sql` | **20029-20039** | 13（P0 10 / P1 3） |
| **impl-toolbox** | 工具箱 / 引擎配置 / 模型管理 | `/v13/toolbox/**`<br>`/v13/engine/**`<br>`/v13/models/**` | `toolbox-config` | smartqa-**catalog** | `com.smartqa.catalog.toolbox` | **pg_catalog** | `deploy/db/11_catalog_toolbox.sql` | **20070-20079** | 60（P0 15 / P1 45） |
| **impl-artifacts** | 产物库 / 文档预览 / PDF 预览 | `/v13/artifact/**`<br>`/customer-service/file/{id}/pdf`<br>`/customer-service/file/{id}/preview` | `artifact-library` | smartqa-**chat**<br>（预览段落 **knowledge**） | `com.smartqa.chat.artifact`<br>`com.smartqa.knowledge.preview` | **pg_chat**<br>（预览段 **pg_knowledge**） | `deploy/db/20_chat_artifact.sql` | **20040-20049** | 7（P0 5 / P1 2） |
| **impl-automation** | 自动化 / 定时任务 / 通知 | `/v13/automation/**`<br>`/v13/notification/**` | `automation-tasks` | smartqa-**chat** | `com.smartqa.chat.automation` | **pg_chat** | `deploy/db/21_chat_automation.sql` | **20050-20059** | 15（P0 11 / P1 4） |
| **impl-org** | 组织 / 成员 / 空间 / 审计 / 密钥 / 设置 | `/v13/org/**`<br>`/v13/member/**`<br>`/v13/tenant/**`<br>`/v13/audit/**`<br>`/v13/apikey/**`<br>`/v13/settings/**` | `org-members` | smartqa-**memory** | `com.smartqa.memory.org` | **pg_chat** | `deploy/db/40_memory_org.sql` | **20060-20069** | 52（P0 34 / P1 8 / 不做 10） |
| **impl-kbfolder** | 知识库文件夹树 / 任务队列 | `/customer-service/folder/**`<br>`/customer-service/runtime/**` | **不新增**（复用 `customer-service-knowledge`） | smartqa-**knowledge** | `com.smartqa.knowledge.folder`<br>`com.smartqa.knowledge.runtime` | **pg_knowledge** | `deploy/db/30_knowledge_folder.sql` | **20080-20089** | 9（P0 4 / P1 5） |

### 1.1 两个「同模块多实现者」的编译冲突提醒

| 模块 | 谁在里面 | 冲突面 | 怎么办 |
|---|---|---|---|
| smartqa-catalog | impl-agents、impl-toolbox | 同模块不同包，**不会撞文件** | 各自 `-pl smartqa-catalog compile` 会看到对方的代码 → **保证自己的代码任何时候单独都编译得过** |
| smartqa-chat | impl-artifacts、impl-automation | 同上 | 同上 |
| smartqa-knowledge | **impl-kbfolder**、**impl-artifacts（预览段）** | 同上 | 同上 |
| smartqa-memory | impl-org | — | — |

> **「任何时候单独都编译得过」的含义**：你提交的文件不能依赖对方还没写完的类。
> 跨实现者要用的东西 → 走 `com.smartqa.common.client.*` 的**契约接口**（现成有 `ModelCatalog` / `MemoryClient` / `RetrievalClient`），
> 或者干脆**存不透明字符串**（见 §2.5）。

### 1.2 `@MapperScan` 覆盖规则（**跨实现者最隐蔽的一个坑**）

> ⚠️ **Mapper 放错包 = 编译通过、启动失败**（`NoSuchBeanDefinitionException`，而且是**用到时才炸**，不是启动期）。
> 实测踩过两回（catalog 的两个实现者各踩一次）。

| 模块 | 既有 `@MapperScan` 扫的包 | 新能力的 Mapper 放哪 | 要不要另建 `@MapperScan` 配置类 |
|---|---|---|---|
| **catalog** | `com.smartqa.catalog.domain.mapper`（`CatalogApplication:26`）—— **只盖既有那一包** | `catalog.agent.domain.mapper`<br>`catalog.toolbox.domain.mapper` | ✅ **各带一个**：`agent/config/AgentMybatisConfig`、`toolbox/config/ToolboxMybatisConfig` |
| **chat** | —— 本轮由**架构师**加在 `ChatApplication:33`：`com.smartqa.chat.domain.mapper` | `chat.domain.mapper` | ❌ 不用（架构师已加好） |
| **memory** | `com.smartqa.memory.domain.mapper`（`MemoryApplication:26`） | `memory.domain.mapper` | ❌ 不用（放在既有包里就被扫到） |
| **knowledge** | `com.smartqa.knowledge.domain.mapper`（`KnowledgeApplication:29`） | `knowledge.domain.mapper` | ❌ 不用（放在既有包里就被扫到） |

> **规则**：`@MapperScan` 的路径必须**和 Mapper 接口所在包完全一致**。
> 新能力把 Mapper 放到**自己能力的子包**（`<能力>.domain.mapper`）时，
> **必须自带一个 `@Configuration` + `@MapperScan`**，否则 Mapper 不注册成 Bean。
> 多个 `@MapperScan` 各扫各的包，**互不重叠**即可。

---

## 2. 全局约定（所有实现者都适用）

### 2.1 响应信封（一个字都不许改）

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

### 2.2 分页入参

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

### 2.3 路径与方法

- **方法**：统一 `POST /v13/<资源>/<动作>`（对齐现有 `/customer-service/knowledge-base/create` 的「资源+动作」风格）。
  只有「下载二进制」「读单条」「树形结构」用 `GET`。
- **前缀**：见 §1 表 + §3 网关路由。**路径段不许自创**，要加新前缀先找架构师。
- **前端两种形态都发**：带 `/api` 前缀和不带 `/api` 前缀。网关的 `RewritePath` 会剥掉 `/api`。

### 2.4 字段命名口径（两类，必须分清）

| 类别 | 范围 | 要求 |
|---|---|---|
| **A 类：前端已有类型** | `ModelInfo` / `ToolInfo` / `RoleDoc` / `VoiceInfo` / `KnowledgeBaseDetailVO` / `FileContentResponse` / `ToolsSelection` / `CatalogModel` … | **一字不改照抄**。前端 scout 在 §6 里标了 `api.d.ts:行号` 的就是这类 |
| **B 类：新领域建议名** | 5 个占位页（智能体/产物库/自动化/组织/工具箱）+ 14 个未接入设置分区 | 前端 `src/types/` 下**一个类型都没有**，scout 给的是建议名（camelCase，逐字段标了 WeKnora 来源行号）。**本契约把这些名字定死，前端将按此实现** |

> ⚠️ **B 类字段是「定死的」，不是「建议」** —— 前端会照抄，写错就是两边对不上。
> 字段来源：`scout-frontend.md` §6.1.1 / 6.1.2 / 6.2.1 / 6.3.1 / 6.3.2 / 6.4.1 / 6.4.2 / 6.5.1 / 6.5.2 + §3.2。

### 2.5 跨服务引用一律存不透明字符串（**硬性**）

> 依据：`BACKFILL-CONSTRAINT-ADDENDUM.md` §1 —— 业务模块之间**只依赖 common**，
> 跨模块 import 连**编译**都过不了（更别说 ArchUnit）。

- 智能体配置里的**知识库 ID / MCP 服务 ID / 工具名 / 技能名** → `string[]`，
  **不建外键、不跨服务校验**（照抄 WeKnora 的 `knowledge_bases: string[]`）。
- 产物的 `sessionId` / `messageId` → **不透明字符串**，不 JOIN memory 的 `t_chat`。
- 自动化的 `agentId` / `modelId` → 不透明字符串。
- 需要跨服务拿数据 → 只能走 `com.smartqa.common.client.*` 的契约接口
  （`ModelCatalog` / `MemoryClient` / `RetrievalClient`），
  **不许** import `com.smartqa.common.client.http..`（ArchUnit 规则 4）。

### 2.6 时间 / 布尔 / 软删

- 时间列 `timestamptz` → Java 侧 **一律 `java.time.Instant`**（**不用 `LocalDateTime`**，pgjdbc 拒绝转）。
- 软删：`deleted boolean NOT NULL DEFAULT false` + `deleted_time timestamptz`。
  ⚠️ **禁用 `@TableLogic`**（PG boolean 报错），条件手写。
- 列表索引带 `WHERE (deleted = false)`（部分索引）。

### 2.7 已知限制（**写进每个人的交付报告**）

1. **项目没有自动建表机制**（无 Flyway / Liquibase / `schema-locations`）——
   **建表失败 = 接口 500 = 任务不算完成**。DDL 必须**手工执行**（命令见 §6.2）。
2. **没有分页插件**（见 §2.2）。
3. **没有 XML mapper** —— SQL 用 Java 文本块 `"""` + `@Select`/`@Insert`/`@Update`。
4. **没有自动填充** —— 时间列靠 DB 默认值，DO 里别指望 `@TableField(fill=…)`。
5. **只有一个 `@RestControllerAdvice`** —— 不许新增。
6. **全仓 0 处 `@Schema`** —— VO 文档用 **Javadoc**。
7. **PG 可空参数必须 CAST**（`CAST(#{x} AS text) IS NULL OR …`）。
8. **`@Insert` 里不许写 `RETURNING id`**（MyBatis 映射不可靠，实测返回 -1）；插重用 `ON CONFLICT … DO UPDATE`。
9. **DDL 目录不能被 gitignore 掉** —— DDL **必须**放 `deploy/db/`（见 §6.1）。
   （本条原文写的是「gitignore 掉的是 `docs/`」——那是 2026-12-06 的状态，`docs/` 现已进版本库。）

### 2.8 「当前操作者是谁」—— **本轮有两套口径，按模块分**（接鉴权层时必改）

> ⚠️ **本项目尚未接鉴权层**（全仓没有任何登录态、没有 `@RequestHeader` 鉴权用法）。
> 但有几个能力**必须按人分**（智能体的「我创建的 / 收藏的 / 对我停用」，
> 组织的「成员列表 / 权限判定」），所以各实现者自己定了取身份的方式 —— **结果出了两套**。

| 模块 / 能力 | 从哪取 | 类型 | 取不到时的缺省 | 出处 |
|---|---|---|---|---|
| **catalog**（智能体 `/v13/agent/**`） | **请求头 `X-User-Id`**（另有 `X-User-Name` 显示名） | 数字（`Long`） | **`0L`** | `smartqa-catalog/src/main/java/com/smartqa/catalog/agent/support/AgentCurrentUser.java:29,33` |
| **memory**（组织/成员/空间/审计/密钥/设置） | **请求体字段 `operatorUserId`** | 字符串 | **`"default-user"`** | `smartqa-memory/src/main/java/com/smartqa/memory/org/service/OrgConstants.java:126` |
| chat（产物/自动化）、knowledge（文件夹/队列/预览） | 不涉及操作者 | — | — | — |

- ⚠️ **这两套不一样,而且类型都不一样**（`Long` vs `String`、头 vs 体）。
  **接上鉴权层时两边都会改成「服务端从会话取」** —— 届时前端统一改成从登录态拿，前端不用再传。
- 📌 **catalog 留请求头的理由**（写在其类注释里）：接鉴权时**网关把真实用户 ID 塞进这个头**，
  业务代码**一行都不用改** —— 「我的智能体」「我的收藏」就自动对了。
- ⚠️ **当前的实际后果**：catalog 侧所有请求都落到默认用户 `0` ——
  **「对本人停用」目前等价于「全局停用」**（`disabled_by_me` 对所有人都是同一个值）。
  这是**已知缺口**，不是 bug。

---

## 3. 网关路由（已冻结，架构师已改好 `application.yml`）

### 3.1 最终 route 表（**顺序 = 匹配顺序，第一条命中的生效**）

| # | route id | Path 谓词（成对写 /xxx 与 /api/xxx） | 打到 | 归属 |
|---|---|---|---|---|
| 1 | `block-internal` | `/internal/**` | 403 | 既有 |
| 2 | `customer-service-chat` | `/customer-service/chat`、`/customer-service/md/search` | chat | 既有 |
| 3 | `chat-completion` | `/chat/completion` | chat | 既有 ⚠️必须在 `memory-chats` 前 |
| 4 | `customer-service-knowledge` | `/customer-service/**` | knowledge | 既有 |
| 5 | `catalog-models` | `/v13/models`、`/v3/ai/**`、`/v7/ai/**` | catalog | 既有 |
| 6 | **`agent-config`** | `/v13/agent/**` | catalog | **新增 · impl-agents** |
| 7 | **`toolbox-config`** | `/v13/toolbox/**`、`/v13/engine/**`、`/v13/models/**` | catalog | **新增 · impl-toolbox** |
| 8 | **`artifact-library`** | `/v13/artifact/**` | chat | **新增 · impl-artifacts** |
| 9 | **`automation-tasks`** | `/v13/automation/**`、`/v13/notification/**` | chat | **新增 · impl-automation** |
| 10 | **`org-members`** | `/v13/org/**`、`/v13/member/**`、`/v13/tenant/**`、`/v13/audit/**`、`/v13/apikey/**`、`/v13/settings/**` | memory | **新增 · impl-org** |
| 11 | `memory-chats` | **`/v13/chats/**`**、`/chat/**`、`/admin/**` | memory | 既有 ⚠️**`/v13/**` 已收窄成 `/v13/chats/**`** |
| 12 | `media-speech` | `/v2/ai/speech`、`/v9|10|11|12/ai/**` | media | 既有 |
| 13 | `chat-rest` | `/ai/**`、`/v2|4|8/ai/**`、`/mcp/ai/**` | chat | 既有 |

> **6 条新 route 里只有 5 条** —— impl-kbfolder **不新增**（`/customer-service/**` 已经整体指向 knowledge）。

### 3.2 为什么把 `memory-chats` 的 `/v13/**` 收窄成 `/v13/chats/**`

- **原状**：`memory-chats` 匹配整段 `/v13/**` → 任何挂在 `/v13/` 下的新接口都会被**静默打到 memory** →
  404 `No static resource`（`chat-completion` 就是这么坏的，已修过）。
- **实测依据**（全仓逐个核过）：后端除 catalog 的 `/v13/models` 和 memory 的 `/v13/chats/**` 外，
  **再没有第三处 `/v13/*`**；前端 `src/api/` 也只用 `/v13/models` 和 `/v13/chats/{id}`。
  → 收窄是**零风险**的，`/v13/` 命名空间就此释放给 6 个新能力。
- ⚠️ **副作用**：memory 以后新增 `/v13/xxx` 端点，**必须自己加 route**（yml 注释里已写提醒）。

### 3.3 路径前缀禁区（**新接口一律不许落在这些前缀下**）

| 禁落前缀 | 会被谁抢走 | 表现 |
|---|---|---|
| `/admin/**` | `memory-chats` | 404 "No static resource" |
| `/chat/**` | `memory-chats` | 同上 |
| `/v13/chats/**` | `memory-chats` | 同上 |
| `/v2/ai/**` `/v4/ai/**` `/v8/ai/**` `/mcp/ai/**` `/ai/**` | `chat-rest` | 同上 |
| `/v9/ai/**` `/v10/ai/**` `/v11/ai/**` `/v12/ai/**` | `media-speech` | 同上 |
| `/v3/ai/**` `/v7/ai/**` | `catalog-models` | 同上 |
| `/customer-service/chat` `/customer-service/md/search` | `customer-service-chat`（→ chat） | 同上 |
| `/internal/**` | `block-internal` | **403** |

> ⚠️ impl-org 特别提醒：「成员管理」很容易顺手写成 `/admin/member/**` ——
> **`/admin/**` 是 memory 服务的**，必须用 `/v13/member/**`。

### 3.4 排障速查（**实测过的真实响应体，2026-12-06**）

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

### 3.5 实现者自检方法（交付前必做）

```bash
# 1. 走网关打自己的前缀,应该命中自己的服务
curl -s -m 5 -o /dev/null -w "%{http_code}\n" -X POST http://127.0.0.1:8080/v13/agent/list \
     -H "Content-Type: application/json" -d '{"current":1,"size":10}'

# 2. 带 /api 前缀的形态也要通(前端就是这么发的)
curl -s -m 5 -o /dev/null -w "%{http_code}\n" -X POST http://127.0.0.1:8080/api/v13/agent/list \
     -H "Content-Type: application/json" -d '{"current":1,"size":10}'
```

> ⚠️ **Git Bash 下 curl 发中文 JSON body 会被编码搞坏** —— 测接口 body **一律用纯 ASCII**。
> ⚠️ **改了 `application.yml` 必须重启网关**（路由不热加载）。

### 3.6 架构师已实测的路由基线（2026-12-06）

网关已用新配置重启（PID 19944），**13 条 route 全部生效**，逐条 curl 实测：

| 路径 | 结果 | 判定 |
|---|---|---|
| `/v13/models` | **200** + 真实模型数据 | 既有 `catalog-models` 路由**没被破坏** ✓ |
| `/v13/agent/list`、`/api/v13/agent/list` | 404 `No static resource v13/agent/list.`（**无 requestId**） | → 已到 **catalog**，`agent-config` 路由生效 ✓ |
| `/v13/toolbox/mcp-service/list` | 同上 | → 已到 **catalog**，`toolbox-config` 生效 ✓ |
| `/v13/artifact/list` | 同上 | → 已到 **chat**，`artifact-library` 生效 ✓ |
| `/v13/automation/list`、`/v13/org/list`、`/v13/settings/assistant` | 同上 | → 已到 **chat / memory / memory** ✓ |
| `/customer-service/folder/tree` | 同上 | → 已到 **knowledge**（复用既有 route）✓ |
| `/v13/chats/xxx` | 404 + **`"message":"会话不存在"`** | → 已到 **memory**，`memory-chats` 收窄后 `/v13/chats/**` 仍正常 ✓ |
| `/admin/xxx` | 404 `No static resource admin/xxx.`（无 requestId） | → 已到 **memory**，`/admin/**` 未被抢走 ✓ |
| `/v13/unknown-prefix` | 404 **带 `requestId` + `exception`** | → 网关自己返的，**证明判别方法有效** ✓ |

> **结论**：所有新前缀**都已正确路由到目标服务**；现在返回 404 只是因为**实现者的 Controller 还没写**。
> 实现者写完后，同一条 curl 应该从 404 变成 200。

---

## 4. impl-agents —— 智能体

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**catalog** / `com.smartqa.catalog.agent`（子包 `controller` `service` `model.vo.agent` `domain.dos` `domain.mapper`） |
| 库 / DDL | **pg_catalog** / `deploy/db/10_catalog_agent.sql` |
| 网关 route | `agent-config` → `lb://smartqa-catalog` |
| 前缀 | `/v13/agent/**` |
| 错误码段 | **20029-20039**（`AGENT_*` / `AGENT_SHARE_*` / `AGENT_FAVORITE_*`） |
| VO 风格 | **新建 `model/vo/` 包**（lead 拍板 Q1）。入参 `@Data`；出参 `@Data @AllArgsConstructor @NoArgsConstructor @Builder`；文档用 **Javadoc** |

> ⚠️ **catalog 原来没有 `model/` 包**（只有 `ModelCatalogController.java:54` 一个内嵌 record `ModelInfo`）。
> **既有 `ModelInfo` 保持原样不许动**；新的智能体 VO 走新建的 `com.smartqa.catalog.model.vo.agent` 包。
> ⚠️ catalog **没有 service 接口/Impl 的习惯** —— 逻辑简单就一个 `@Service` 类，构造器注入。

### 4.1 `AgentVO`（列表项 / 详情共用 · B 类建议名已定死）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | `number` | 主键（后端 `Long`） |
| `code` | `string` | 机器可读标识 |
| `name` | `string` | 展示名 |
| `description` | `string \| null` | |
| `avatar` | `string \| null` | |
| `isBuiltin` | `boolean` | 内置智能体不可删 |
| `enabled` | `boolean` | 全局软开关 |
| `disabledByMe` | `boolean` | **对本人停用**（≠ `enabled`） |
| `modelId` | `string \| null` | |
| `agentMode` | `quick-answer \| smart-reasoning` | 卡片运行模式徽章 |
| `webSearchEnabled` | `boolean` | 联网搜索徽章 |
| `kbSelectionMode` | `all \| selected \| none` | 知识库徽章 |
| `knowledgeBases` | `string[]` | **不透明字符串数组**，不建外键 |
| `multiTurnEnabled` | `boolean` | 多轮徽章 |
| `mcpSelectionMode` | `all \| selected \| none` | MCP 徽章 |
| `mcpServices` | `string[]` | 不透明字符串数组 |
| `skillsSelectionMode` | `all \| selected \| none` | |
| `selectedSkills` | `string[]` | |
| `creatorName` | `string \| null` | 来源徽章 |
| **`lastUsedAt`** | `string \| null` | ⚠️ **本契约新增**（scout §6.8 Q5）——「最近使用」tab 的排序依据 |
| `createTime` | `string \| null` | |
| `updateTime` | `string \| null` | |

### 4.2 `AgentConfigVO`（配置体 · 新建/编辑用 · **PATCH 全指针语义**）

> ⚠️ **全指针语义（照搬 WeKnora `custom_agent.go:214-222`）**：
> **没带的字段 = 保留原值**，不是「置空」。
> Java 侧用**包装类型**（`Boolean` / `Integer` / `String`）而不是基本类型，才能区分「没传」和「传了 false/0」。
> `avatar` 尤其注意：**没传 = 保留**，传空串 `""` = 清空。

| 字段 | 类型 |
|---|---|
| `agentMode` | `quick-answer \| smart-reasoning` |
| `agentType` | `rag-qa \| wiki-qa \| hybrid-rag-wiki \| data-analysis \| custom` |
| `systemPrompt` | `string \| null` |
| `systemPromptId` | `string \| null` |
| `contextTemplateId` | `string \| null` |
| `contextTemplate` | `string \| null` |
| `modelId` | `string \| null` |
| `rerankModelId` | `string \| null` |
| `temperature` | `number \| null` |
| `maxCompletionTokens` | `number \| null` |
| `thinking` | `boolean` |
| `reasoningEffort` | `string \| null` |
| `citationEnabled` | `boolean` |
| `maxIterations` | `number \| null` |
| `llmCallTimeout` | `number \| null` |
| `allowedTools` | `string[] \| null` |
| `reflectionEnabled` | `boolean` |
| `accessLevel` | `read_only \| confirm \| auto_write` |
| `kbSelectionMode` / `knowledgeBases` | `all\|selected\|none` / `string[]` |
| `retrieveKbOnlyWhenMentioned` | `boolean` |
| `webSearchEnabled` | `boolean` |
| `webSearchProviderId` | `string \| null` |
| `webSearchMaxResults` | `number \| null` |
| `multiTurnEnabled` | `boolean` |
| `historyTurns` | `number \| null` |
| `memoryEnabled` | `boolean` |
| `embeddingTopK` | `number \| null` |
| `keywordThreshold` | `number \| null` |
| `vectorThreshold` | `number \| null` |
| `rerankTopK` | `number \| null` |
| `rerankThreshold` | `number \| null` |
| `enableQueryExpansion` | `boolean` |
| `enableRewrite` | `boolean` |
| `fallbackStrategy` | `fixed \| model` |
| `fallbackResponse` | `string \| null` |

### 4.3 接口清单（13 条）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| A-1 | **P0** | POST | `/v13/agent/list` | `creator?: all\|mine\|others`、`keyword?: string`、`scope?: all\|mine\|favorites\|recents`、`current?` `size?` | `PageResponse<AgentVO[]>`（顶层 `total/size/current/pages`） | `AGENT_NOT_FOUND` 不适用；参数错走 `10001` |
| A-2 | **P0** | POST | `/v13/agent/detail` | `id: number` | `Response<AgentDetailVO>`（= `AgentVO` + `config: AgentConfigVO`） | `20029 AGENT_NOT_FOUND` |
| A-3 | **P0** | POST | `/v13/agent/create` | `name: string`、`description?`、`avatar?`、`config?: AgentConfigVO` | `Response<AgentDetailVO>` | `20030 AGENT_NAME_EMPTY` / `20031 AGENT_NAME_DUPLICATED` / `20035 AGENT_CONFIG_INVALID` / `20036 AGENT_MODEL_NOT_FOUND` |
| A-4 | **P0** | POST | `/v13/agent/update` | `id: number`、`name?`、`description?`、`avatar?`、`config?: AgentConfigVO`（**全指针**：没带=保留） | `Response<AgentDetailVO>` | `20029` / `20031` / `20033 AGENT_BUILTIN_CANT_UPDATE` / `20035` |
| A-5 | **P0** | POST | `/v13/agent/delete` | `id: number` | `Response<boolean>` | `20029` / `20032 AGENT_BUILTIN_CANT_DELETE` |
| A-6 | **P0** | POST | `/v13/agent/copy` | `id: number` | `Response<AgentDetailVO>`（副本 `name` 加「副本」后缀，`isBuiltin=false`） | `20029` |
| A-7 | **P0** | POST | `/v13/agent/toggle` | `id: number`、`disabled: boolean` | `Response<AgentVO>`（改的是 `disabledByMe`，**不是** `enabled`） | `20029` |
| A-8 | **P0** | POST | `/v13/agent/favorite/list` | 无（当前用户） | `Response<number[]>`（被收藏的 agent id 列表） | — |
| A-9 | **P0** | POST | `/v13/agent/favorite/toggle` | `id: number`、`favorite: boolean` | `Response<boolean>` | `20039 AGENT_FAVORITE_FAILED`（500） |
| A-10 | P1 | GET | `/v13/agent/placeholders` | — | `Response<PlaceholderVO>`：`{ all[], systemPrompt[], agentSystemPrompt[], contextTemplate[], rewriteSystemPrompt[], rewritePrompt[], fallbackPrompt[] }`，每项 `{ name, label, description }` | — |
| A-11 | P1 | GET | `/v13/agent/type-presets` | — | `Response<TypePresetVO[]>`：`{ id, i18n, config?, kbFilter? }` | — |
| A-12 | **P0** | GET | `/v13/agent/tools` | — | `Response<AgentToolCatalogVO>`：`{ tools[], defaultTools[], switchManagedTools[] }`，tool = `{ name, label, description, group, danger?, requirement }`；`group` ∈ `base/rag/wiki_read/wiki_edit/wiki_issue/data`；**破坏性工具 `danger:true`**（`wiki_edit` 全是 danger）；`requirement = { anyOf[], allOf[] }` | — |
| A-13 | P1 | POST | `/v13/agent/suggested-questions` | `id: number`、`knowledgeBaseIds?: string[]`、`knowledgeIds?: string[]`、`limit?: number` | `Response<SuggestedQuestionVO[]>`：`{ question, source, knowledgeBaseId?, knowledgeId? }` | `20029` |

> **A-12 是 P0 的原因**：智能体卡片上的工具徽章要靠它。
> **A-8/A-9 用全局收藏表** `t_user_favorite(resource_type, resource_id)`（lead 拍板 Q6）——
> 现在只有智能体在用，但表是通用的，将来知识库收藏可以直接复用。

### 4.4 表（`deploy/db/10_catalog_agent.sql` · pg_catalog）

```sql
-- ============ t_ai_agent ============
CREATE TABLE IF NOT EXISTS t_ai_agent (
    id              bigserial     PRIMARY KEY,
    code            varchar(64)   NOT NULL,
    name            varchar(60)   NOT NULL,
    description     varchar(255),
    avatar          varchar(512),
    agent_type      varchar(32)   NOT NULL DEFAULT 'rag-qa',
    agent_mode      varchar(32)   NOT NULL DEFAULT 'quick-answer',
    model_id        varchar(128),
    rerank_model_id varchar(128),
    is_builtin      boolean       NOT NULL DEFAULT false,
    enabled         boolean       NOT NULL DEFAULT true,
    disabled_by_me  boolean       NOT NULL DEFAULT false,
    config          jsonb,
    creator_user_id bigint,
    creator_name    varchar(60),
    last_used_at    timestamptz,
    sort_no         integer       NOT NULL DEFAULT 0,
    deleted         boolean       NOT NULL DEFAULT false,
    deleted_time    timestamptz,
    create_time     timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_agent_code   ON t_ai_agent (code);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_list   ON t_ai_agent (enabled, deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_creator ON t_ai_agent (creator_user_id, deleted) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_lastused ON t_ai_agent (creator_user_id, last_used_at DESC) WHERE (deleted = false);

-- ============ t_user_favorite（全局收藏, 现在只有智能体用）============
CREATE TABLE IF NOT EXISTS t_user_favorite (
    id           bigserial    PRIMARY KEY,
    user_id      bigint       NOT NULL,
    resource_type varchar(32) NOT NULL,          -- 'agent' | 'kb' | 'artifact' …
    resource_id  varchar(64)  NOT NULL,
    deleted      boolean      NOT NULL DEFAULT false,
    create_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_favorite ON t_user_favorite (user_id, resource_type, resource_id) WHERE (deleted = false);
```

- DO：`AiAgentDO` / `UserFavoriteDO` —— **`com.smartqa.catalog.agent.domain.dos`**（`@TableName("t_ai_agent")` / `("t_user_favorite")`）
- Mapper：`AiAgentMapper` / `UserFavoriteMapper` —— **`com.smartqa.catalog.agent.domain.mapper`**
  ⚠️ **必须自带 `@MapperScan("com.smartqa.catalog.agent.domain.mapper")`**（实现在
  `com.smartqa.catalog.agent.config.AgentMybatisConfig`）：本模块既有的
  `CatalogApplication` 上只有 `@MapperScan("com.smartqa.catalog.domain.mapper")`，**只盖既有那一包** ——
  Mapper 放在 `agent.domain.mapper` 下若不另扫，**不注册成 Bean，服务直接起不来**。
- ⚠️ `config jsonb` → Java 侧 **DO 字段用 `String`**，Service 层用 Jackson 读写（DB-CONVENTIONS §3 的口径）。
  **PATCH 全指针语义**：读出 jsonb → 反序列化 → 只覆盖非 null 字段 → 序列化写回。

> ⚠️ **实现后回写的 3 处订正（impl-agents 交付时发现，已落到实码）**:
> 1. **`t_ai_agent` 多一列 `disabled_by_me boolean NOT NULL DEFAULT false`** ——
>    `AgentVO.disabledByMe`（A-7「对本人停用」）必须有落点,否则没地方存。
>    ⚠️ 它和 `enabled`（全局软开关）**是两个东西**:A-7 改的是 `disabled_by_me`。
> 2. **`AgentConfigVO` 多一批可选字段**:`mcpSelectionMode` / `mcpServices` /
>    `skillsSelectionMode` / `selectedSkills`（§4.1 的 `AgentVO` 要这四个徽章,§4.2 的配置体表原本漏了）
>    + `starterQuestions`（A-13 用）。**全是新增,前端照 §4.1/§4.2 抄字段不受影响。**
> 3. **`lastUsedAt` 列在,但目前没有任何代码写它** —— 智能体实际运行在 chat 服务,
>    catalog 收不到「用过」信号。**「最近使用」tab 现在会是空的**,等 chat 侧接上写入才有数据。
>    ⚠️ **这是本轮遗留的已知缺口**,不是实现遗漏 —— 跨服务写信号要动 chat 模块,超出 impl-agents 边界。

> ⚠️ **智能体共享（A-14/A-15/A-16）不在 impl-agents 这里** —— 见 §6.4（归 impl-org）。
> 共享是「组织域」的数据，两边都做就会两个库各存一份、互相看不见。

---

## 5. impl-artifacts —— 产物库 / 文档预览 / PDF 预览

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**chat** / `com.smartqa.chat.artifact`（子包 `controller` `service` `model.vo.artifact` `domain.dos` `domain.mapper`）<br>**+** smartqa-**knowledge** / `com.smartqa.knowledge.preview`（PDF/文档预览段） |
| 库 / DDL | **pg_chat** / `deploy/db/20_chat_artifact.sql`（预览段只读 pg_knowledge，**不建表**） |
| 网关 route | `artifact-library` → `lb://smartqa-chat`（`/customer-service/file/{id}/pdf\|preview` 已被 `customer-service-knowledge` 覆盖，**不用新 route**） |
| 前缀 | `/v13/artifact/**` + `/customer-service/file/{id}/pdf` + `/customer-service/file/{id}/preview` |
| 错误码段 | **20040-20049**（`ARTIFACT_*` / `PREVIEW_*`） |

> ⚠️ **chat 模块原来没有 `domain/` 层**（无 DO、无 Mapper）—— 本能力**自建**
> `com.smartqa.chat.domain.dos` + `com.smartqa.chat.domain.mapper`。
> `@MapperScan("com.smartqa.chat.domain.mapper")` **架构师已经加到 `ChatApplication` 上了**，你不用改。

### 5.1 核心模型决策（lead 拍板 · 不可再议）

- **产物有独立 `id`**（`bigserial`），**同时保留来源三元组** `session_id` / `message_id` / `idx`（**都可空**）。
  理由：产物库是独立页面；而且**自动化任务也会产产物**（不来自会话）—— 没有独立 id 就没法做全局列表和独立删除。
- **列表不返存储 URL** —— 字节走**单独的下载端点**，下载时**重新校验归属**。
- **删除用墓碑**（软删行 + GC 回收 blob）。
- 同源文件合并成 `version_count`。
- **TTL 本期不做**（WeKnora 也没有），但表里**留 `expires_at` 位置**（标注「预留未启用」）。
- ⚠️ `sessionId` / `messageId` 是**不透明字符串** —— chat 不能 import memory（ArchUnit 规则 1 + Maven 限制）。

### 5.2 `ArtifactVO`（列表项 / 详情 · B 类建议名已定死）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | `number` | **产物独立主键** |
| `sessionId` | `string` | 来源会话（可空）—— 行尾「跳回会话」链接要用 |
| `sessionTitle` | `string` | 会话标题（快照，可空） |
| `messageId` | `string` | 来源消息（可空） |
| `index` | `number` | 来源消息内的序号（可空） |
| `handle` | `string \| null` | `resource://<handle>` 形式 |
| `fileName` | `string` | |
| `fileType` | `string` | 扩展名（小写，不带点） |
| `fileSize` | `number` | 字节 |
| `sourcePath` | `string` | 存储相对路径 |
| `createTime` | `string` | |
| `versionCount` | `number` | 版本徽章（>1 才显示） |

### 5.3 接口清单（7 条）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| B-1 | **P0** | POST | `/v13/artifact/list` | `keyword?: string`、`fileTypes?: string[]`（**扩展名白名单**，如 `["pdf","docx"]`）、`current?` `size?` | `PageResponse<ArtifactVO[]>` | `10001 PARAM_NOT_VALID` |
| B-2 | **P0** | POST | `/v13/artifact/delete` | `id: number`（**必填**，独立 id）；`sessionId?` `messageId?` `index?`（兼容旧三元组调用） | `Response<{ fileName: string, deleted: number }>` | `20040 ARTIFACT_NOT_FOUND` / `20043 ARTIFACT_DELETE_FAILED`(500) / `20044 ARTIFACT_CANT_DELETE` |
| B-3 | **P0** | GET | `/v13/artifact/download` | query：`id`（必填）或 `sessionId`&`messageId`&`index` | **二进制**，`Content-Disposition: attachment; filename=…` | `20040` / `20041 ARTIFACT_FILE_MISSING` / `20042 ARTIFACT_DOWNLOAD_FAILED`(500) |
| B-4 | **P0** | GET | `/v13/artifact/content` | query：同 B-3 | `Response<{ fileName, fileType, content: string \| null }>` | `20040` / `20046 ARTIFACT_TYPE_NOT_SUPPORTED` / `20047 ARTIFACT_CONTENT_READ_FAILED`(500) |
| B-5 | **P0** | GET | `/v13/artifact/categories` | — | `Response<string[]>`（**扩展名**列表，不是类别名） | — |
| B-6 | P1 | GET | `/customer-service/file/{id}/pdf` | path：`id` | **二进制**，`application/pdf` | `20048 PREVIEW_NOT_FOUND` / `20049 PREVIEW_FAILED`(500) |
| B-7 | P1 | GET | `/customer-service/file/{id}/preview` | path：`id` | `Response<FileContentResponse>` —— **A 类，前端已有类型**（`api.d.ts:414-421`）：`id` / `originalFileName` / `fileType` / `content`，**一字不改** | `20048` / `20046` |

> ⚠️ **B-7 是 A 类字段**（前端 `FileContentResponse` 已存在），**不许改名**。
> ⚠️ **B-4 的 `content` 对 PDF 是 `null`** —— 对齐前端 `FileContentResponse` 的既有口径。

### 5.4 分类扩展名白名单（**直接采纳，后端据此过滤 `fileTypes`**）

| 类别 | 扩展名 |
|---|---|
| document | `.pdf` `.doc` `.docx` `.md` `.txt` `.rtf` `.odt` |
| spreadsheet | `.xlsx` `.xls` `.csv` `.tsv` `.ods` |
| presentation | `.pptx` `.ppt` `.key` `.odp` |
| image | `.png` `.jpg` `.jpeg` `.gif` `.svg` `.webp` `.bmp` `.avif` `.tif` `.tiff` `.heic` `.heif` `.apng` |
| web | `.html` `.htm` |
| data | `.json` `.xml` `.yaml` `.yml` `.zip` |

> ⚠️ 前端占位页只有 4 个分类 tab（全部/文档/图片/表格），WeKnora 有 7 个 ——
> **后端按扩展名白名单过滤**，前端后补分类时接口不用改。

### 5.5 表（`deploy/db/20_chat_artifact.sql` · pg_chat）

```sql
-- ============ t_ai_artifact ============
CREATE TABLE IF NOT EXISTS t_ai_artifact (
    id           bigserial      PRIMARY KEY,
    session_id   varchar(64),                       -- 来源会话(可空, 不透明字符串)
    session_title varchar(255),                     -- ⚠️ 会话标题快照(实现时补的列, 见下)
    message_id   varchar(64),                       -- 来源消息(可空)
    idx          integer,                           -- 来源消息内序号(可空)
    handle       varchar(512),
    file_name    varchar(255)  NOT NULL,
    file_type    varchar(32)   NOT NULL,
    file_size    bigint       NOT NULL DEFAULT 0,
    source_path  varchar(1024),
    version_count integer      NOT NULL DEFAULT 1,
    owner_user_id bigint,
    expires_at   timestamptz,                       -- ⚠️ 预留未启用(本期不做 TTL)
    deleted      boolean       NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time  timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_artifact_source ON t_ai_artifact (session_id, message_id, idx) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_ai_artifact_list   ON t_ai_artifact (deleted, create_time DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_ai_artifact_type   ON t_ai_artifact (file_type, deleted) WHERE (deleted = false);
```

- DO：`AiArtifactDO`；Mapper：`AiArtifactMapper`（`com.smartqa.chat.domain.mapper`）
- ⚠️ `idx` 是 PG 保留词吗？不是，但它是「index」的缩写 —— **列名用 `idx` 可以，但 SQL 里建议写成 `artifact_idx` 更保险**。
  → **契约定死：列名用 `artifact_idx`**，DO 字段 `artifactIdx`，VO 里仍然叫 `index`（前端字段名不变）。

> ⚠️ **实现后回写的 3 处订正（impl-artifacts 交付时发现，已落到实码）**:
> 1. **多一列 `session_title varchar(255)`** —— `ArtifactVO.sessionTitle` 必须有值可返,
>    而 chat **不能 JOIN memory 的 `t_chat`**（ArchUnit 规则 1 + Maven 限制）→ 只能存**标题快照**。
>    架构师**认可这一列**（不加就没有这个字段的值源）。
> 2. ⚠️ **`fileType` 同名两义 —— 前端必须分清**:
>    - `ArtifactVO.fileType`（**列表项**）= **文件扩展名**（`pdf`/`docx`/`png`…）→ 用来支撑分类 tab 和 `fileTypes` 过滤。
>    - `FileContentVO.fileType`（**B-4 / B-7 的预览载荷**）= **预览类型**（`markdown`/`pdf`/`text`）→
>      前端按它决定怎么渲染（`markdown` 走 Markdown 渲染器 / `pdf` 提示不能在线看 / `text` 纯文本）。
>    - 后者是**前端已有的 A 类类型**（`api.d.ts:414-421`），**一个字都不许改**；
>      前者沿用 WeKnora `api/artifacts.ts:17` 的扩展名口径。**两个 VO 不要混用。**
> 3. **`20044`（被引用删不掉）/ `20045`（同名产物）本轮未使用** —— 契约的 7 条接口里既没有批量删除也没有重命名,
>    本轮也无跨服务引用判定依据。**两个码在段内预留**,后续加接口时直接用。

---

## 6. impl-automation —— 自动化 / 定时任务 / 通知

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**chat** / `com.smartqa.chat.automation`（子包 `controller` `service` `model.vo.automation` `domain.dos` `domain.mapper`） |
| 库 / DDL | **pg_chat** / `deploy/db/21_chat_automation.sql` |
| 网关 route | `automation-tasks` → `lb://smartqa-chat` |
| 前缀 | `/v13/automation/**` + `/v13/notification/**` |
| 错误码段 | **20050-20059**（`AUTOMATION_*`） |

> ⚠️ **chat 受 ArchUnit 规则 1 约束**（不能 import 其它 5 个服务）
> → **智能体 ID / 知识库 ID / 工具名一律存不透明字符串数组**，不建外键、不跨服务校验。
> ⚠️ **执行上下文（lead 拍板 · 不可再议）**：**每次运行开一个会话**（照搬 WeKnora 的 `runSession`）。
> `AutomationRun` 记 `sessionId` / `userMessageId` / `assistantMessageId`，
> 这样自动化产出的消息和产物天然能挂到会话上，与产物库（§5）对齐。
> ⚠️ **`id` 是字符串（UUID）不是 number** —— WeKnora 就是 UUID 字符串，前端 `AutomationVO.id: string` 已按此写。

### 6.1 `AutomationVO`

| 字段 | 类型 |
|---|---|
| `id` | `string`（UUID） |
| `name` | `string` |
| `description` | `string` |
| `enabled` | `boolean` —— 「启用中 / 已暂停」两个 tab 的依据 |
| `modelId` | `string` |
| `instruction` | `string` —— 搜索字段之一 |
| `trigger` | `{ type: cron \| once, expr?: string, at?: string, timezone?: string }` |
| `sessionMode` | `per_run \| persistent` |
| `persistentSessionId` | `string` |
| `carryLastResult` | `boolean` |
| `misfirePolicy` | `skip \| run_once` |
| `overlapPolicy` | `skip \| queue` |
| `accessLevel` | `read_only \| confirm \| auto_write` |
| `approvalTimeoutMinutes` | `number` |
| `limits` | `{ maxDurationMinutes?: number }` |
| `notifyOnSuccess` | `boolean` |
| `nextRunAt` | `string \| null` —— 卡片底「下次运行」 |
| `lastRunAt` | `string \| null` |
| `lastSuccessAt` | `string \| null` |
| `lastRunStatus` | `queued \| running \| awaiting_approval \| succeeded \| failed \| cancelled \| skipped \| needs_attention`（空串 = 从未跑过） |
| `activeRunStatus` | `queued \| running \| awaiting_approval`（可选） |
| `consecutiveFailures` | `number` |
| `pausedReason` | `string` —— 卡片上的暂停原因文案 |
| `createTime` | `string` |
| `updateTime` | `string` |

> ⚠️ **状态枚举 8 个值**（WeKnora `api/automation.ts:11-19`）—— 前端状态标签组件按这 8 个写。

### 6.2 `AutomationRunVO`

| 字段 | 类型 |
|---|---|
| `id` | `string`（UUID） |
| `automationId` | `string` |
| `scheduledAt` | `string` |
| `triggerKind` | `schedule \| manual \| misfire` |
| `status` | 同 `lastRunStatus` 的 8 值枚举 |
| `sessionId` | `string` |
| `userMessageId` | `string` |
| `assistantMessageId` | `string` |
| `pendingPromptId` | `string` |
| `cancelRequested` | `boolean` |
| `answer` | `string` |
| `error` | `string` |
| `startedAt` | `string \| null` |
| `finishedAt` | `string \| null` |
| `createTime` | `string` |

### 6.3 接口清单（15 条）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| C-1 | **P0** | POST | `/v13/automation/list` | `enabled?: boolean`、`keyword?: string`、`current?` `size?` | `PageResponse<AutomationVO[]>` | `10001` |
| C-2 | **P0** | POST | `/v13/automation/detail` | `id: string` | `Response<AutomationVO>` | `20050 AUTOMATION_NOT_FOUND` |
| C-3 | **P0** | POST | `/v13/automation/create` | `name: string`、`description?`、`modelId: string`、`instruction: string`、`trigger: {type, expr?, at?, timezone?}`、`sessionMode?`、`carryLastResult?`、`misfirePolicy?`、`overlapPolicy?`、`accessLevel?`、`approvalTimeoutMinutes?`、`limits?`、`notifyOnSuccess?` | `Response<AutomationVO>` | `20051 AUTOMATION_NAME_EMPTY` / `20052 AUTOMATION_NAME_DUPLICATED` / `20053 AUTOMATION_INSTRUCTION_EMPTY` / `20054 AUTOMATION_TRIGGER_INVALID` |
| C-4 | **P0** | POST | `/v13/automation/update` | `id: string` + C-3 的**可选**字段（**没带=保留原值**） | `Response<AutomationVO>` | `20050` / `20052` / `20054` |
| C-5 | **P0** | POST | `/v13/automation/delete` | `id: string` | `Response<boolean>` | `20050` / `20057 AUTOMATION_CANT_DELETE` |
| C-6 | **P0** | POST | `/v13/automation/pause` | `id: string` | `Response<AutomationVO>`（`enabled=false`，写 `pausedReason`） | `20050` |
| C-7 | **P0** | POST | `/v13/automation/resume` | `id: string` | `Response<AutomationVO>`（**重新从现在排期，不补跑错过的**） | `20050` |
| C-8 | **P0** | POST | `/v13/automation/run` | `id: string` | `Response<AutomationRunVO>`（立即运行，`triggerKind=manual`） | `20050` / `20056 AUTOMATION_ALREADY_RUNNING` |
| C-9 | **P0** | POST | `/v13/automation/validate-trigger` | `trigger: { type, expr?, at?, timezone? }` | `Response<{ nextRuns: string[] }>`（**未来 3 次触发时间，UTC**） | `20054` |
| C-10 | **P0** | POST | `/v13/automation/runs/list` | `id: string`、`current?` `size?` | `PageResponse<AutomationRunVO[]>` | `20050` |
| C-11 | **P0** | POST | `/v13/automation/run/cancel` | `runId: string` | `Response<AutomationRunVO>` | `20055 AUTOMATION_RUN_NOT_FOUND` |
| C-12 | P1 | POST | `/v13/automation/grant/list` | `id: string` | `Response<AutomationGrantVO[]>`：`{ id, grantKey, label, risk, promptId, createTime, lastUsedAt?, lapse? }` | `20050` |
| C-13 | P1 | POST | `/v13/automation/grant/create` | `id: string`、`promptId: string` | `Response<AutomationGrantVO>` | `20050` |
| C-14 | P1 | POST | `/v13/automation/grant/delete` | `grantId: string` | `Response<boolean>` | `20059 AUTOMATION_GRANT_NOT_FOUND` |
| C-15 | P1 | GET | `/v13/notification/list` | query：`limit?: number`、`cursor?: string` | `Response<{ items[], pending[], unread, readCount, nextCursor }>`（`kind` ∈ `automation_success/automation_failed/automation_approval/automation_paused`） | — |

> ⚠️ **C-15 是 GET**（带 query），不是 POST —— 它在 `/v13/notification/**` 前缀下，由 `automation-tasks` 这条 route 覆盖。
> ⚠️ **C-15 的 `data` 是一个对象**（`{items[], pending, unread, readCount, nextCursor}`），**不是裸数组** ——
> 前端拆信封那段要单独处理这一条。
> ⚠️ **实现时另加了 `POST /v13/notification/read`**（标记已读）—— 契约没列但接口表里有,
> 属于同一能力域，**已计入实测的 149 个端点**。

> ⚠️ **实现后回写的 2 处订正（impl-automation 交付时发现，已落到实码）**:
> 1. ⚠️ **cron 一律 6 段（秒起）** `秒 分 时 日 月 周`，例 `0 0 9 * * MON-FRI`。
>    **`@daily` 这类 descriptor 不支持**（非法 → `20054 AUTOMATION_TRIGGER_INVALID`）。
>    **与 WeKnora 的 5 段不兼容** —— 前端表单默认给 6 段模板。
>    实现用 Spring `CronExpression`（零额外依赖）。
> 2. **`trigger.timezone` 是 IANA 名**（如 `Asia/Shanghai`），**空 = UTC**。

### 6.4 表（`deploy/db/21_chat_automation.sql` · pg_chat）

```sql
-- ============ t_ai_automation ============
CREATE TABLE IF NOT EXISTS t_ai_automation (
    id                      uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code                    varchar(64)  NOT NULL,
    name                    varchar(120) NOT NULL,
    description             varchar(512),
    enabled                 boolean      NOT NULL DEFAULT true,
    model_id                varchar(128),
    instruction             text,
    trigger                 jsonb,
    session_mode            varchar(16)  NOT NULL DEFAULT 'per_run',
    persistent_session_id   varchar(64),
    carry_last_result       boolean      NOT NULL DEFAULT false,
    misfire_policy          varchar(16)  NOT NULL DEFAULT 'skip',
    overlap_policy          varchar(16)  NOT NULL DEFAULT 'skip',
    access_level            varchar(16)  NOT NULL DEFAULT 'read_only',
    approval_timeout_minutes integer     NOT NULL DEFAULT 30,
    limits                  jsonb,
    notify_on_success       boolean      NOT NULL DEFAULT false,
    next_run_at             timestamptz,
    last_run_at             timestamptz,
    last_success_at         timestamptz,
    last_run_status         varchar(32)  NOT NULL DEFAULT '',
    active_run_status       varchar(32),
    consecutive_failures    integer      NOT NULL DEFAULT 0,
    paused_reason           varchar(255),
    owner_user_id           bigint,
    deleted                 boolean      NOT NULL DEFAULT false,
    deleted_time            timestamptz,
    create_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_automation_code ON t_ai_automation (code);
CREATE INDEX        IF NOT EXISTS idx_ai_automation_list ON t_ai_automation (enabled, deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_ai_automation_next ON t_ai_automation (enabled, next_run_at) WHERE (deleted = false);

-- ============ t_ai_automation_run ============
CREATE TABLE IF NOT EXISTS t_ai_automation_run (
    id                  uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    automation_id       uuid        NOT NULL,
    scheduled_at        timestamptz,
    trigger_kind        varchar(16),
    status              varchar(32) NOT NULL DEFAULT 'queued',
    session_id          varchar(64),
    user_message_id     varchar(64),
    assistant_message_id varchar(64),
    pending_prompt_id   varchar(64),
    cancel_requested    boolean     NOT NULL DEFAULT false,
    answer              text,
    error               text,
    started_at          timestamptz,
    finished_at         timestamptz,
    deleted             boolean     NOT NULL DEFAULT false,
    create_time         timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_automation_run_list ON t_ai_automation_run (automation_id, create_time DESC) WHERE (deleted = false);

-- ============ t_ai_automation_grant ============
CREATE TABLE IF NOT EXISTS t_ai_automation_grant (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    automation_id uuid        NOT NULL,
    grant_key     varchar(128) NOT NULL,
    label         varchar(255),
    risk          varchar(32),
    prompt_id     varchar(64),
    lapse         timestamptz,
    last_used_at  timestamptz,
    deleted       boolean     NOT NULL DEFAULT false,
    create_time   timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_automation_grant ON t_ai_automation_grant (automation_id, grant_key) WHERE (deleted = false);

-- ============ t_ai_notification ============
CREATE TABLE IF NOT EXISTS t_ai_notification (
    id            bigserial    PRIMARY KEY,
    kind          varchar(32)  NOT NULL,   -- automation_success / automation_failed / automation_approval / automation_paused
    title         varchar(255),
    content       text,
    payload       jsonb,
    read          boolean      NOT NULL DEFAULT false,
    owner_user_id bigint,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_notification_owner ON t_ai_notification (owner_user_id, read, create_time DESC) WHERE (deleted = false);
```

- DO：`AiAutomationDO` / `AiAutomationRunDO` / `AiAutomationGrantDO` / `AiNotificationDO`
- Mapper：`AiAutomationMapper` / `AiAutomationRunMapper` / `AiAutomationGrantMapper` / `AiNotificationMapper`
- ⚠️ **`id` 是 `uuid` 列 → Java 侧用 `String`**（前端要 string；PG 的 `uuid` ↔ Java `UUID` 也能用，但**统一用 String 免得 Jackson 序列化成对象**）。
- ⚠️ **`gen_random_uuid()` 需要 PG 13+**（PG13 起内置，不需要装 pgcrypto）。本机 PG 版本请在建表前确认；
  不确定就改成 `DEFAULT md5(random()::text || clock_timestamp()::text)::uuid`。

---

## 7. impl-org —— 组织 / 成员 / 空间 / 审计 / 密钥 / 设置

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**memory** / `com.smartqa.memory.org`（子包 `controller` `service` `model.vo.org` `domain.dos` `domain.mapper`） |
| 库 / DDL | **pg_chat**（memory 模块连的就是 pg_chat） / `deploy/db/40_memory_org.sql` |
| 网关 route | `org-members` → `lb://smartqa-memory` |
| 前缀 | `/v13/org/**`、`/v13/member/**`、`/v13/tenant/**`、`/v13/audit/**`、`/v13/apikey/**`、`/v13/settings/**` |
| 错误码段 | **20060-20069**（`ORG_*`） |

> ⚠️ **`/v13/settings/**` 整个命名空间归 impl-org**（助���偏好 / 我的记忆配置 / 系统设置）。
> 这条不在 lead 的前缀表里 —— 是前端 scout §6.4.5 + §6.6.3 要求的，架构师划给 impl-org，
> **理由：一个命名空间只留一个主人，避免两边抢路由。**

### 7.1 核心模型决策（lead 拍板 · 不可再议）

**「组织 → 空间 → 成员(用户)」两层半**：

```
t_organization  (组织)
      └─ t_tenant  (空间)
              └─ t_member (tenant_id, user_id, role, status)   ← 成员挂在空间下, 单位是「用户」
```

- **角色只有三档**：`admin` / `editor` / `viewer`（照搬 WeKnora 的三档）。
  ⚠️ 前端 scout 的 `TenantMemberVO.role` 写的是 WeKnora 的 `owner|admin|contributor|viewer` ——
  **后端只认 `admin/editor/viewer` 三档**，前端按本契约实现（这一条要在前端同步）。
- **「降级 / 移除最后一个 owner → 409」的铁律保留**，判定档位改为 **`admin`**。
- **审计游标分页用 `afterId`**（不是 offset）—— `nextCursor` 为 0 表示没有更老的行。

### 7.2 `OrganizationVO`

| 字段 | 类型 |
|---|---|
| `id` | `string`（UUID） |
| `name` | `string` |
| `description` | `string` |
| `avatar` | `string \| null` |
| `ownerId` | `string` |
| `ownerTenantId` | `number` |
| `inviteCode` | `string \| null` |
| `inviteCodeExpiresAt` | `string \| null` |
| `inviteCodeValidityDays` | `number` |
| `requireApproval` | `boolean` |
| `searchable` | `boolean` |
| `memberLimit` | `number`（0 = 不限） |
| `memberCount` | `number` —— 卡片徽章 1 |
| `shareCount` | `number` —— 卡片徽章 2 |
| `agentShareCount` | `number` —— 卡片徽章 3 |
| `pendingJoinRequestCount` | `number` —— 待审徽章 |
| `isOwner` | `boolean` —— 「我创建的」分组依据 |
| `myRole` | `string` |
| `hasPendingUpgrade` | `boolean` |
| `createTime` | `string` |
| `updateTime` | `string` |

### 7.3 `OrganizationMemberVO`

| 字段 | 类型 |
|---|---|
| `id` | `string` |
| `userId` | `string` |
| `representativeUserId` | `string \| null` |
| `username` | `string` |
| `email` | `string` |
| `avatar` | `string \| null` |
| `role` | `admin \| editor \| viewer` |
| `tenantId` | `number` |
| `tenantName` | `string \| null` |
| `joinedAt` | `string` |

### 7.4 其它 VO

**`TenantInfoVO`**：`id: number`、`name: string`、`description?: string`、`status?: string`、`business?: string`、`storageQuota?: number`、`storageUsed?: number`、`createTime: string`、`updateTime: string`

**`TenantMemberVO`**：`userId: string`、`email: string`、`username: string`、`avatar?: string`、**`role: admin|editor|viewer`**、`status: active|invited|suspended`、`invitedBy?: string`、`joinedAt: string`

**`AuditLogVO`**：`id: number`、`tenantId: number`、`actorUserId: string`、`actorRole: string`、`action: string`、`scopeType: string`、`scopeId: string`、`targetType: string`、`targetId: string`、`targetUserId: string`、`requestPath: string`、`requestMethod: string`、`outcome: accepted|success|failed|partial|canceled|denied`、`details: Record<string, unknown>`、`createTime: string`

**`ApiKeyVO`**：`id: number`、`scopeType?: tenant|platform`、`name: string`、`apiKey: string`（**掩码**，如 `sk-…abcd`）、`fullAccess: boolean`、`knowledgeBaseIds: string[]`、`capabilities?: string[]`、`lastUsedAt?: string`、`expiresAt?: string`、`createTime: string`

> ⚠️ **审计 `action` 规范 `<域>.<动作>`**：`rbac.*` / `org.*` / `kb.*` / `knowledge.*` / `system.*` / `agent.*` …
> **`outcome` 六档**：`accepted` / `success` / `failed` / `partial` / `canceled` / `denied`。
> ⚠️ **API 密钥的明文只在创建时返回一次**（`token` 字段），列表里只给掩码。

### 7.5 接口清单（31 条）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| D-1 | **P0** | POST | `/v13/org/list` | `scope?: all\|mine\|shared`、`keyword?: string`、`current?` `size?` | `PageResponse<OrganizationVO[]>` + **顶层可选 `resourceCounts`** | `10001` |
| D-2 | **P0** | POST | `/v13/org/detail` | `id: string` | `Response<OrganizationVO>` | `20060 ORG_NOT_FOUND` |
| D-3 | **P0** | POST | `/v13/org/create` | `name: string`、`description?`、`avatar?`、`inviteCodeValidityDays?: number`（0/1/7/30）、`memberLimit?: number`（0=不限，默认 50） | `Response<OrganizationVO>` | `20061 ORG_NAME_EMPTY` / `20062 ORG_NAME_DUPLICATED` |
| D-4 | **P0** | POST | `/v13/org/update` | `id: string` + D-3 可选字段 + `requireApproval?` `searchable?` | `Response<OrganizationVO>` | `20060` / `20062` |
| D-5 | **P0** | POST | `/v13/org/delete` | `id: string` | `Response<boolean>` | `20060` / `20063 ORG_CANT_DELETE` |
| D-6 | **P0** | POST | `/v13/org/member/list` | `id: string`、`current?` `size?` | `PageResponse<OrganizationMemberVO[]>` | `20060` |
| D-7 | **P0** | POST | `/v13/org/member/invite` | `id: string`、`tenantId?: number`、`userId: string`、`role: admin\|editor\|viewer` | `Response<boolean>` | `20060` / `20068 ORG_ROLE_INVALID` |
| D-8 | **P0** | POST | `/v13/org/member/update-role` | `id: string`、`tenantId: number`、`role: admin\|editor\|viewer` | `Response<boolean>` | `20065 ORG_MEMBER_NOT_FOUND` / `20067 ORG_MEMBER_LAST_OWNER` / `20068` |
| D-9 | **P0** | POST | `/v13/org/member/delete` | `id: string`、`tenantId: number` | `Response<boolean>` | `20065` / `20067` |
| D-10 | **P0** | POST | `/v13/org/join` | `inviteCode: string` | `Response<OrganizationVO>` | `20064 ORG_INVITE_CODE_INVALID` / `20066 ORG_MEMBER_ALREADY_JOINED` |
| D-11 | **P0** | POST | `/v13/org/join-by-id` | `organizationId: string`、`message?`、`role?` | `Response<OrganizationVO>` | `20060` / `20066` |
| D-12 | **P0** | POST | `/v13/org/leave` | `id: string` | `Response<boolean>` | `20060` / `20067` |
| D-13 | P1 | POST | `/v13/org/search` | `q?: string`、`limit?: number` | `PageResponse<SearchableOrganizationVO[]>`：`{ id, name, description, avatar?, memberCount, memberLimit, shareCount, agentShareCount?, isAlreadyMember, requireApproval }` | `10001` |
| D-14 | P1 | GET | `/v13/org/preview` | query：`inviteCode` | `Response<OrganizationPreviewVO>`：`{ id, name, description, avatar?, memberCount, shareCount, agentShareCount?, isAlreadyMember, requireApproval, createTime }` | `20064` |
| D-15 | P1 | POST | `/v13/org/invite-code` | `id: string` | `Response<{ inviteCode: string }>` | `20060` |
| D-16 | **P0** | POST | `/v13/org/join-request/list` | `id: string`、`current?` `size?` | `PageResponse<JoinRequestVO[]>`：`{ id, userId, username, email, message, requestType, prevRole?, requestedRole, status, createTime, reviewedAt? }` | `20060` |
| D-17 | **P0** | POST | `/v13/org/join-request/review` | `id: string`、`requestId: string`、`approved: boolean`、`message?`、`role?` | `Response<boolean>` | `20060` / `20068` |
| D-18 | P1 | POST | `/v13/org/request-upgrade` | `id: string`、`requestedRole`、`message?` | `Response<boolean>` | `20060` / `20068` |
| D-19 | **不做** | — | ~~`/v13/org/share/list`~~ | — | — | 知识库共享本期不做（**别实现**） |
| D-20 | **P0** | POST | `/v13/org/agent-share/list` | `id: string`、`current?` `size?` | `PageResponse<AgentShareVO[]>`：`{ id, agentId, agentName?, organizationId, organizationName?, sharedByUserId, sharedByUsername?, sourceTenantId, permission, myRoleInOrg?, myPermission?, createTime, scopeKb?, scopeKbCount?, scopeWebSearch?, scopeMcp?, scopeMcpCount?, agentAvatar? }` | `20060` |
| D-21 | P1 | POST | `/v13/org/tenant-search` | `id: string`、`q: string`、`limit?: number` | `Response<TenantInviteCandidateVO[]>`：`{ tenantId, tenantName, representativeUserId, representativeUsername, representativeEmail, representativeAvatar? }` | `10001` |
| **A-14** | **P0** | POST | `/v13/org/agent-share/list` | 同 D-20（**同接口，编号沿用前端 scout**） | 同 D-20 | `20060` |
| **A-15** | **P0** | POST | `/v13/org/agent-share/create` | `id: number`（agentId）、`organizationId: string`、`permission: admin\|editor\|viewer` | `Response<AgentShareVO>` | `20060` / `20037 AGENT_SHARE_NOT_FOUND` / `20038 AGENT_SHARE_DUPLICATED` |
| **A-16** | **P0** | POST | `/v13/org/agent-share/delete` | `id: number`、`shareId: string` | `Response<boolean>` | `20037` |
| E-1 | **P0** | GET | `/v13/tenant/info` | — | `Response<TenantInfoVO>` | `20060` |
| E-2 | **P0** | POST | `/v13/tenant/update` | `name?: string`、`description?: string` | `Response<TenantInfoVO>` | `20060` |
| E-3 | **P0** | POST | `/v13/member/list` | `current?` `size?`、`q?: string` | `PageResponse<TenantMemberVO[]>` | `10001` |
| E-4 | **P0** | POST | `/v13/member/invite` | `email: string`、`role: admin\|editor\|viewer` | `Response<TenantMemberVO>` | `20068` |
| E-5 | **P0** | POST | `/v13/member/update-role` | `userId: string`、`role: admin\|editor\|viewer` | `Response<boolean>` | `20065` / `20067` |
| E-6 | **P0** | POST | `/v13/member/delete` | `userId: string` | `Response<boolean>` | `20065` / `20067` |
| E-7 | **P0** | POST | `/v13/member/leave` | — | `Response<boolean>` | `20065` / `20067` |
| E-8 | **P0** | POST | `/v13/apikey/list` | `scopeType?: tenant\|platform` | `Response<ApiKeyVO[]>`（**apiKey 掩码**） | `10001` |
| E-9 | **P0** | POST | `/v13/apikey/create` | `name: string`、`fullAccess?: boolean`、`knowledgeBaseIds?: string[]`、`capabilities?: string[]`、`expiresAtUnix?: number` | `Response<ApiKeyVO & { token?: string }>`（**token 只在这里返回一次**） | `20069 ORG_PERMISSION_DENIED` |
| E-10 | **P0** | POST | `/v13/apikey/update` | `id: number` + E-9 字段 | `Response<ApiKeyVO>` | `20060` |
| E-11 | **P0** | POST | `/v13/apikey/delete` | `id: number` | `Response<boolean>` | `20060` |
| E-12 | **P0** | POST | `/v13/audit/list` | `afterId?: number`、`limit?: number`、`action?: string`、`outcome?: string`、`actor?: string` | **`CursorResponse<AuditLogVO[]>`**（顶层 `size`/`hasMore`/`nextCursor`） | `10001` |
| E-13 | **P0** | GET | `/v13/settings/assistant` | — | `Response<{ displayName: string, maxAccessLevel: read_only\|confirm\|auto_write }>` | — |
| E-14 | **P0** | POST | `/v13/settings/assistant/update` | `displayName: string`、`maxAccessLevel` | 同上 | `10001` |
| E-15 | P1 | GET | `/v13/settings/memory` | — | `Response<MemorySettingsVO>`：`{ workspaceEnabled, userEnabled, effective, writeMode, itemCount, maxItems }` | — |
| E-16 | P1 | POST | `/v13/settings/memory/update` | `MemoryConfigVO`：`{ enabled, writeMode: explicit_only\|auto, extractModelId, maxItems, extractDelaySeconds, extractMinIntervalSeconds, extractInstructions, interestThreshold, retrievalConditioning, embeddingModelId, vectorRecall }` | `Response<MemorySettingsVO>` | `10001` |
| E-17 | P1 | POST | `/v13/settings/memory/enabled` | `enabled: boolean` | `Response<MemorySettingsVO>` | `10001` |
| E-18…E-26 | **不做** | — | 我的记忆**条目** CRUD / 确认 / 驳回 / 清空 / 导出 / 合并整理 | — | — | 超出本轮范围（lead 拍板 Q8） |
| I-8 | **P0** | GET | `/v13/settings` | — | `Response<Record<string, unknown>>` | — |
| I-9 | **P0** | POST | `/v13/settings/update` | `Record<string, unknown>` | `Response<boolean>` | `10001` |

> ⚠️ **A-14 与 D-20 是同一个接口**（前端 scout 两处都列了），**只实现一次**，路径 `/v13/org/agent-share/list`。
> ⚠️ **A-15 的 `id` 是 agentId（number）**，A-16 的 `id` 同理、`shareId` 是共享记录 id。
> ⚠️ **`/v13/settings`（根）与 `/v13/settings/assistant`（子）共存**：
> 同一个 Controller，`@RequestMapping("/v13/settings")`，根用 `@GetMapping("")` / `@PostMapping("/update")`，
> 子路径用 `@GetMapping("/assistant")` —— **不许把 `@RequestMapping` 写成 `/v13/settings` 根再配子路径**（会撞）。
> ⚠️ **E-12 用 `CursorResponse` 不是 `PageResponse`** —— 审计是游标分页（`afterId`）。

### 7.6 表（`deploy/db/40_memory_org.sql` · pg_chat）

```sql
-- ============ t_organization ============
CREATE TABLE IF NOT EXISTS t_organization (
    id                      uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code                    varchar(64)  NOT NULL,
    name                    varchar(120) NOT NULL,
    description             varchar(512),
    avatar                  varchar(512),
    owner_user_id           varchar(64),
    owner_tenant_id         bigint,
    invite_code             varchar(32),
    invite_code_expires_at  timestamptz,
    invite_code_validity_days integer    NOT NULL DEFAULT 7,
    require_approval        boolean      NOT NULL DEFAULT false,
    searchable              boolean      NOT NULL DEFAULT true,
    member_limit            integer      NOT NULL DEFAULT 50,
    deleted                 boolean      NOT NULL DEFAULT false,
    deleted_time            timestamptz,
    create_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_organization_code ON t_organization (code);
CREATE INDEX        IF NOT EXISTS idx_organization_list ON t_organization (deleted, id) WHERE (deleted = false);

-- ============ t_tenant（空间）============
CREATE TABLE IF NOT EXISTS t_tenant (
    id            bigserial    PRIMARY KEY,
    code          varchar(64)  NOT NULL,
    name          varchar(120) NOT NULL,
    description   varchar(512),
    status        varchar(16),
    business      varchar(64),
    storage_quota bigint,
    storage_used  bigint,
    owner_user_id varchar(64),
    deleted       boolean      NOT NULL DEFAULT false,
    deleted_time  timestamptz,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tenant_code ON t_tenant (code);

-- ============ t_member（空间下的成员, 单位=用户）============
CREATE TABLE IF NOT EXISTS t_member (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    user_id     varchar(64)  NOT NULL,
    username    varchar(60),
    email       varchar(120),
    avatar      varchar(512),
    role        varchar(16)  NOT NULL DEFAULT 'viewer',   -- admin | editor | viewer
    status      varchar(16)  NOT NULL DEFAULT 'active',   -- active | invited | suspended
    invited_by  varchar(64),
    joined_at   timestamptz,
    deleted     boolean      NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_member_tenant_user ON t_member (tenant_id, user_id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_member_user        ON t_member (user_id, deleted) WHERE (deleted = false);

-- ============ t_organization_member ============
CREATE TABLE IF NOT EXISTS t_organization_member (
    id                     bigserial    PRIMARY KEY,
    organization_id        uuid         NOT NULL,
    tenant_id              bigint,
    user_id                varchar(64)  NOT NULL,
    representative_user_id varchar(64),
    username               varchar(60),
    email                  varchar(120),
    avatar                 varchar(512),
    role                   varchar(16)  NOT NULL DEFAULT 'viewer',
    status                 varchar(16)  NOT NULL DEFAULT 'active',
    joined_at              timestamptz,
    deleted                boolean      NOT NULL DEFAULT false,
    deleted_time           timestamptz,
    create_time            timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time            timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_org_member ON t_organization_member (organization_id, user_id) WHERE (deleted = false);

-- ============ t_org_join_request ============
CREATE TABLE IF NOT EXISTS t_org_join_request (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL,
    user_id         varchar(64)  NOT NULL,
    username        varchar(60),
    email           varchar(120),
    message         varchar(512),
    request_type    varchar(32),
    prev_role       varchar(16),
    requested_role  varchar(16),
    status          varchar(16)  NOT NULL DEFAULT 'pending',   -- pending | approved | rejected | canceled
    reviewed_at     timestamptz,
    reviewed_by     varchar(64),
    deleted         boolean      NOT NULL DEFAULT false,
    create_time     timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_org_join_request_list ON t_org_join_request (organization_id, status, create_time DESC) WHERE (deleted = false);

-- ============ t_org_agent_share（智能体共享; agent_id 是不透明字符串）============
CREATE TABLE IF NOT EXISTS t_org_agent_share (
    id                uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id   uuid         NOT NULL,
    agent_id          varchar(64)  NOT NULL,          -- 不透明字符串, 不建外键
    agent_name        varchar(120),
    agent_avatar      varchar(512),
    permission        varchar(16)  NOT NULL DEFAULT 'viewer',
    shared_by_user_id varchar(64),
    shared_by_username varchar(60),
    source_tenant_id  bigint,
    scope_kb          jsonb,
    scope_kb_count    integer      NOT NULL DEFAULT 0,
    scope_web_search  boolean      NOT NULL DEFAULT false,
    scope_mcp         jsonb,
    scope_mcp_count   integer      NOT NULL DEFAULT 0,
    deleted           boolean      NOT NULL DEFAULT false,
    create_time       timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time       timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_org_agent_share ON t_org_agent_share (organization_id, agent_id) WHERE (deleted = false);

-- ============ t_api_key ============
CREATE TABLE IF NOT EXISTS t_api_key (
    id                bigserial    PRIMARY KEY,
    scope_type        varchar(16)  NOT NULL DEFAULT 'tenant',  -- tenant | platform
    name              varchar(120) NOT NULL,
    key_prefix        varchar(32),
    key_hash          varchar(128) NOT NULL,       -- ⚠️ 只存 hash, 明文只在创建时返回一次
    full_access       boolean      NOT NULL DEFAULT false,
    knowledge_base_ids jsonb,
    capabilities      jsonb,
    last_used_at      timestamptz,
    expires_at        timestamptz,
    owner_user_id     varchar(64),
    deleted           boolean      NOT NULL DEFAULT false,
    create_time       timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time       timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_api_key_hash ON t_api_key (key_hash);

-- ============ t_audit_log ============
CREATE TABLE IF NOT EXISTS t_audit_log (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint,
    actor_user_id  varchar(64),
    actor_role     varchar(32),
    action         varchar(64)  NOT NULL,      -- 规范: <域>.<动作>
    scope_type     varchar(32),
    scope_id       varchar(64),
    target_type    varchar(32),
    target_id      varchar(64),
    target_user_id varchar(64),
    request_path   varchar(255),
    request_method varchar(16),
    outcome        varchar(16)  NOT NULL,      -- accepted|success|failed|partial|canceled|denied
    details        jsonb,
    deleted        boolean      NOT NULL DEFAULT false,
    create_time    timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_audit_log_cursor ON t_audit_log (id DESC) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_audit_log_tenant ON t_audit_log (tenant_id, id DESC) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_audit_log_action ON t_audit_log (action, id DESC) WHERE (deleted = false);

-- ============ t_user_setting（系统设置 / 助手偏好 / 记忆配置）============
CREATE TABLE IF NOT EXISTS t_user_setting (
    id            bigserial    PRIMARY KEY,
    scope_type    varchar(16)  NOT NULL,   -- system | tenant | user
    scope_id      varchar(64)  NOT NULL DEFAULT '',
    setting_key   varchar(64)  NOT NULL,
    setting_value jsonb,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_setting ON t_user_setting (scope_type, scope_id, setting_key) WHERE (deleted = false);
```

- DO：`OrganizationDO` / `TenantDO` / `MemberDO` / `OrganizationMemberDO` / `OrgJoinRequestDO` /
  `OrgAgentShareDO` / `ApiKeyDO` / `AuditLogDO` / `UserSettingDO`
- Mapper：同名 + `Mapper` —— **`com.smartqa.memory.domain.mapper`**（**放在既有包里**，
  `MemoryApplication:26` 的 `@MapperScan` 正好扫到 → **不用另建 `@MapperScan` 配置类**，
  也不用改 `MemoryApplication`。见 §1.2）

---

## 8. impl-toolbox —— 工具箱 / 引擎配置 / 模型管理

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**catalog** / `com.smartqa.catalog.toolbox`（子包 `controller` `service` `model.vo.toolbox` `domain.dos` `domain.mapper`） |
| 库 / DDL | **pg_catalog** / `deploy/db/11_catalog_toolbox.sql` |
| 网关 route | `toolbox-config` → `lb://smartqa-catalog` |
| 前缀 | `/v13/toolbox/**` + `/v13/engine/**` + `/v13/models/**`（写接口） |
| 错误码段 | **20070-20079**（`TOOLBOX_*` / `ENGINE_*`） |

> ⚠️ **catalog 没有 `model/` 包**（lead 拍板 Q1：**新建 `com.smartqa.catalog.model.vo.toolbox` 包**）。
> 既有 `ModelInfo`（`ModelCatalogController.java:54` 的内嵌 record）**保持原样不许动**。
> ⚠️ **凭据永不回明文**（照搬 WeKnora 规则 2）：
> - API Key / Token / ClientSecret **只在写入时接收**，出参只有 `{ configured: boolean }`；
> - MCP 密钥走**独立子资源**（`/v13/toolbox/mcp-service/credential/update`），**不是主表的一个字段**。

### 8.1 `SkillCatalogItemVO`（技能目录）

`id: string`、`name: string`、`version: string|null`、`description: string|null`、`bundleSha256: string|null`、`createTime: string`、`updateTime: string`、`installations: SkillInstallVO[]`

`SkillInstallVO`：`skillId`、`sandboxConfigId`、`sandboxConfigName?`、`sandboxType?`、`status`、`enabled`、`error?`、`version?`、`bundleSha256?`、`served?: { version?: string }`、`updateTime`

### 8.2 `McpServiceVO`

`id: string`、`tenantId: number|null`、`name: string`、`description: string`、`usageInstructions: string|null`、`enabled: boolean`、`transportType: sse|http-streamable|stdio`、`url: string|null`、`headers: Record<string,string>|null`、`authConfig`、`advancedConfig: { timeout?, retryCount?, retryDelay? }`、`stdioConfig: { command: uvx|npx, args: string[] }`、`envVars: Record<string,string>|null`、`isBuiltin: boolean`、**`credentials: Record<string, { configured: boolean }>`**、`createTime: string|null`、`updateTime: string|null`、`catalog: { toolCount: number, stale: boolean, syncedAt: string }`

`authConfig` 子字段：`authType?: ''|api_key|bearer|oauth`、`apiKey?`、`apiKeyHeader?`、`token?`、`customHeaders?`、`scopes?: string[]`、`authServerMetadataUrl?`、`clientId?`、`clientSecret?`
⚠️ **`apiKey` / `token` / `clientSecret` 永不返回**。

`McpToolVO`：`name`、`description`、`inputSchema`、`requireApproval?`、`enabled?`
`McpResourceVO`：`uri`、`name`、`description?`、`mimeType?`
`McpTestResultVO`：`success`、`message?`、`description?`、`oauthRequired?`、`tools?: McpToolVO[]`、`resources?: McpResourceVO[]`

### 8.3 接口清单（60 条）

#### 8.3.1 工具箱（F-1…F-17 · 17 条）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| F-1 | P1 | POST | `/v13/toolbox/skill/list` | `sandboxConfigId?: string` | `Response<{ skills: { name, description }[], skillsAvailable: boolean }>`（**`skillsAvailable=false` 时前端要隐藏技能 UI**） | `10001` |
| F-2 | **P0** | POST | `/v13/toolbox/skill/catalog/list` | — | `Response<SkillCatalogItemVO[]>`（标签角标计数） | — |
| F-3 | P1 | POST | `/v13/toolbox/skill/catalog/register` | `source: string`（URL）或 multipart 文件 | `Response<{ id, name, version?, description? }>` | `20070 TOOLBOX_SERVICE_NOT_FOUND` / `20073 TOOLBOX_CONNECT_FAILED` |
| F-4 | P1 | POST | `/v13/toolbox/skill/catalog/install` | `catalogId: string`、`sandboxConfigIds: string[]` | `Response<{ installs: Record<string,string>, errors?: Record<string,string> }>` | `20070` |
| F-5 | P1 | POST | `/v13/toolbox/skill/catalog/delete` | `catalogId: string` | `Response<boolean>` | `20070` |
| F-6 | P1 | POST | `/v13/toolbox/skill/file/list` | `catalogId: string` | `Response<{ path: string, size: number }[]>` | `20070` |
| F-7 | P1 | GET | `/v13/toolbox/skill/file/content` | query：`catalogId`、`path` | `Response<{ path, size, encoding, content?, mediaType?, truncated?, binary? }>` | `20070` |
| F-8 | **P0** | POST | `/v13/toolbox/mcp-service/list` | — | `Response<McpServiceVO[]>`（标签角标计数） | — |
| F-9 | **P0** | POST | `/v13/toolbox/mcp-service/detail` | `id: string` | `Response<McpServiceVO>` | `20070` |
| F-10 | **P0** | POST | `/v13/toolbox/mcp-service/create` | `name`、`description?`、`usageInstructions?`、`enabled`、`transportType`、`url?`、`headers?`、`authConfig?`、`advancedConfig?`、`stdioConfig?`、`envVars?` | `Response<McpServiceVO>` | `20071 TOOLBOX_NAME_EMPTY` / `20072 TOOLBOX_NAME_DUPLICATED` |
| F-11 | **P0** | POST | `/v13/toolbox/mcp-service/update` | `id: string` + F-10 的可选字段 | `Response<McpServiceVO>` | `20070` / `20072` |
| F-12 | **P0** | POST | `/v13/toolbox/mcp-service/delete` | `id: string` | `Response<boolean>` | `20070` / `20077 TOOLBOX_CANT_DELETE`（被智能体引用时） |
| F-13 | **P0** | POST | `/v13/toolbox/mcp-service/test` | `id: string`（或草稿 `parameters`） | `Response<McpTestResultVO>` | `20073 TOOLBOX_CONNECT_FAILED`(500) / `20074 TOOLBOX_CREDENTIAL_NOT_CONFIGURED` / `20076 TOOLBOX_TEST_FAILED` |
| F-14 | **P0** | POST | `/v13/toolbox/mcp-service/tool/list` | `id: string` | `Response<McpToolVO[]>` | `20070` |
| F-15 | **P0** | POST | `/v13/toolbox/mcp-service/credential/update` | `id: string`、`body: Record<string, string>` | `Response<{ fields: Record<string, { configured: boolean }> }>` | `20070` / `20074` |
| F-16 | **P0** | POST | `/v13/toolbox/mcp-service/credential/delete` | `id: string`、`field: string` | `Response<boolean>` | `20070` |
| F-17 | **P0** | GET | `/v13/toolbox/browser/status` | — | `Response<{ enabled: boolean, connected: boolean, device?: { id, label, lastSeenAt }, extensionAvailable: boolean }>` | — |

#### 8.3.2 模型管理（I-1…I-5 · 5 条）

> ⚠️ **前端已经把路径写死了**（`src/api/settings/index.ts:8-13`）—— **直接采纳，前端零改动**。

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| I-1 | — | GET | `/v13/models` | — | `Response<ModelInfo[]>` —— **A 类，前端已有类型**（`api.d.ts:477-485`）：`code` `name` `provider` `description` `webSearch`，**一字不改**。⚠️ **已存在**，不用新写 | — |
| I-2 | **P0** | POST | `/v13/models/create` | `code`、`name`、`provider`、`apiKey`、`baseUrl`、`description?`、`webSearch?` | `Response<ModelInfo>`（⚠️ **列表/详情不许回显 `apiKey`**） | `20071` / `20072` / `20079 ENGINE_CONFIG_INVALID` |
| I-3 | **P0** | POST | `/v13/models/update` | `code`（主键）+ 其余可变字段 | `Response<ModelInfo>` | `20070` / `20079` |
| I-4 | **P0** | POST | `/v13/models/delete` | `code` | `Response<boolean>` | `20070` / `20077`（模型被引用时不能删） |
| I-5 | **P0** | POST | `/v13/models/credential/update` | `code`、`body: { apiKey?, appSecret? }` | `Response<{ fields: Record<string, { configured: boolean }> }>` | `20070` / `20074` |
| I-6 | — | GET | `/v2/ai/tools` | — | **裸数组** `ToolInfo[]` —— **A 类，前端已有类型**（`api.d.ts:491-503`：`name` `label` `description` `impl` `defaultEnabled` `available` `unavailableReason`），**一字不改**。⚠️ **已存在**，不用新写 | — |
| I-7 | P1 | POST | **`/v13/toolbox/tools/selection`** | `{ tools: string }`（`all` / `none` / 逗号分隔工具名 —— **A 类，前端已有类型 `ToolsSelection`**，`api.d.ts:25`） | `Response<string>`（当前生效的选择串） | `10001` |

> ⚠️ **I-7 的路径定死在 `/v13/toolbox/tools/selection`**（不是 `/v13/tools/selection` ——
> 后者不在任何 route 的 Path 谓词里，请求会 404）。
> ⚠️ **I-6（`GET /v2/ai/tools` → 裸数组 `ToolInfo[]`）已存在**，前端已有类型 `ToolInfo`
> （`api.d.ts:491-503`：`name` `label` `description` `impl` `defaultEnabled` `available` `unavailableReason`），
> **一个字都不许改**。

#### 8.3.3 引擎配置（G-1…G-38 · 38 条 · **全部 P1**）

> ⚠️ **G 段全是 P1** —— 6 个引擎分区（ollama / vectorstore / parser / storage / sandbox / websearch）工作量最大。
> **P0 的实现者可以只交付 F 段 + I 段**；G 段做不完不算失败，但要在交付报告里逐条列明。
> ⚠️ 引擎配置**统一落一张表** `t_toolbox_engine_config`（`code` 区分引擎类型），字段体一律 `jsonb`。

**G-1…G-6（Ollama）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-1 | GET | `/v13/engine/ollama/status` | — | `{ available: boolean, version?: string, error?: string, baseUrl?: string }` |
| G-2 | POST | `/v13/engine/ollama/model/list` | — | `{ name: string, size: number, digest: string, modifiedAt: string }[]` |
| G-3 | POST | `/v13/engine/ollama/model/check` | `models: string[]` | `{ models: Record<string, boolean> }` |
| G-4 | POST | `/v13/engine/ollama/model/download` | `modelName: string` | `{ taskId: string, modelName: string, status: string, progress: number }` |
| G-5 | GET | `/v13/engine/ollama/download/progress` | query `taskId` | `DownloadTaskVO` |
| G-6 | POST | `/v13/engine/ollama/download/task/list` | — | `DownloadTaskVO[]` |

**G-7…G-12（向量库引擎）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-7 | GET | `/v13/engine/vector-store/types` | — | `VectorStoreTypeInfoVO[]`：`{ type, displayName, connectionFields[], indexFields[] }` |
| G-8 | POST | `/v13/engine/vector-store/list` | — | `VectorStoreEntityVO[]`：`{ id?, name, engineType, connectionConfig, indexConfig, source: env\|user, readonly, tenantId?, createdAt?, updatedAt? }` |
| G-9 | POST | `/v13/engine/vector-store/create` | 上表可写子集 | `VectorStoreEntityVO` |
| G-10 | POST | `/v13/engine/vector-store/update` | `id: string` + 可写子集 | `VectorStoreEntityVO` |
| G-11 | POST | `/v13/engine/vector-store/delete` | `id: string` | `boolean` |
| G-12 | POST | `/v13/engine/vector-store/test` | `engineType: string` + `connectionConfig` 或 `id: string` | `any` |

**G-13…G-17（解析引擎）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-13 | GET | `/v13/engine/parser/list` | — | `{ engines: ParserEngineInfoVO[], docreaderAddr?, docreaderTransport?, connected? }`；`ParserEngineInfoVO` = `{ name, description, fileTypes: string[], available?, unavailableReason? }`（⚠️ **小写开头**） |
| G-14 | GET | `/v13/engine/parser/config` | — | `ParserEngineConfigVO` |
| G-15 | POST | `/v13/engine/parser/config/update` | `ParserEngineConfigVO` | `ParserEngineConfigVO` |
| G-16 | POST | `/v13/engine/parser/check` | `ParserEngineConfigVO` | 同 G-13 |
| G-17 | POST | `/v13/engine/parser/reconnect` | `addr: string` | `{ msg?: string }` |

`ParserEngineConfigVO` 字段：`docreaderAddr?`、`docreaderTransport?`(grpc/http)、`mineruEndpoint?`、`mineruApiKey?`、`mineruServerApiKey?`、`mineruTier?`(flash/basic/standard/advanced)、`mineruModel?`、`mineruEffort?`(medium/high)、`mineruVlmServerUrl?`、`mineruEnableFormula?`、`mineruEnableTable?`、`mineruParseMethod?`(auto/ocr/txt)、`mineruEnableOcr?`、`mineruLanguage?`、`mineruCloudModel?`、`mineruCloudEnableFormula?`、`mineruCloudEnableTable?`、`mineruCloudEnableOcr?`、`mineruCloudLanguage?`、`paddleocrVlEndpoint?`、`paddleocrVlUseSealRecognition?`、`paddleocrVlUseChartRecognition?`、`paddleocrVlCloudToken?`、`paddleocrVlCloudModel?`、`paddleocrVlCloudUseSealRecognition?`、`paddleocrVlCloudUseChartRecognition?`

**G-18…G-24（存储后端）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-18 | POST | `/v13/engine/storage/list` | — | `{ storageBackends: StorageBackendVO[], defaultStorageBackendId?: string }`；`StorageBackendVO` = `{ id, tenantId?, name, provider, config: StorageBackendConfig, source: user\|env, status: active\|disabled, legacyAlias?, createdAt?, updatedAt? }` |
| G-19 | GET | `/v13/engine/storage/types` | — | `string[]` |
| G-20 | POST | `/v13/engine/storage/create` | 可写子集 | `StorageBackendVO` |
| G-21 | POST | `/v13/engine/storage/update` | `id: string` + 可写子集 | `StorageBackendVO` |
| G-22 | POST | `/v13/engine/storage/delete` | `id: string` | `boolean` |
| G-23 | POST | `/v13/engine/storage/set-default` | `id: string` | `boolean` |
| G-24 | POST | `/v13/engine/storage/test` | 草稿 config 或 `id: string` | `{ ok: boolean, message: string, bucketCreated?: boolean }` |

`StorageBackendConfig` 字段：`mode?`、`endpoint?`、`region?`、`accessKeyId?`、`secretAccessKey?`、`bucketName?`、`pathPrefix?`、`appId?`、`useSsl?`、`forcePathStyle?`、`useTempBucket?`、`tempBucketName?`、`tempRegion?`

**G-25…G-31（沙箱）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-25 | POST | `/v13/engine/sandbox/config/list` | — | `{ sandboxConfigs: SandboxConfigRecordVO[], workspaceScriptsDisabled?: boolean }` |
| G-26 | POST | `/v13/engine/sandbox/config/create` | `{ name, description?, config: SandboxConfigVO }` | `SandboxConfigRecordVO` |
| G-27 | POST | `/v13/engine/sandbox/config/update` | `id: string` + G-26 字段 | `SandboxConfigRecordVO` |
| G-28 | POST | `/v13/engine/sandbox/config/delete` | `id: string`、`force?: boolean` | `boolean` |
| G-29 | GET | `/v13/engine/sandbox/config/inventory` | query `id` | `{ sandboxCount: number, sessionIds?: string[], agentNames?: string[], unverifiable?: boolean, userSandboxCount?: number }` |
| G-30 | POST | `/v13/engine/sandbox/check` | `{ config?, configId?, deep? }` | `{ ok, provider, checks[], capabilities? }` |
| G-31 | POST | `/v13/engine/sandbox/template/query` | `{ config, configId?, ensureStandard?, replaceStandard?, ensureDesktop?, replaceDesktop? }` | `{ templates: SandboxTemplateVO[], standardTemplateId?, desktopTemplateId?, provisioned: boolean }` |

`SandboxConfigRecordVO` = `{ id, name, description?, sandboxType, config: SandboxConfigVO, createdAt, updatedAt }`
`SandboxConfigVO` = `sandboxType?`、`defaultTimeoutSec?`、`terminalIdleDisconnectSec?`、`desktopEnabled?`、`allowPrivateEndpoints?`、`envVars?: Record<string,string>`、`volumeMount?: {enabled, mountPath?, provider?, volumeId?, volumeName?, volumeOwnerFingerprint?}`、`skillImage?: {snapshotId?, generation?, builtAt?, baseTemplateId?, ownerFingerprint?}`、`skillRollout?`(next_turn/new_session)、`allocationMode?`(session/user)、`userSandboxEmptyRetentionDays?`、`network?`、`cube?`、`e2b?`、`docker?`
`SandboxTemplateVO` = `{ id, name, status?, version?, image?, createdAt?, updatedAt?, standard: boolean, desktop?, error?, instanceType?, networkType?, allowInternetAccess? }`

**G-32…G-38（联网搜索）**

| # | 方法 | 路径 | 请求 | 响应 |
|---|---|---|---|---|
| G-32 | POST | `/v13/engine/web-search/list` | — | `WebSearchProviderVO[]`：`{ id?, tenantId?, name, provider, description?, parameters: { apiKey?, engineId?, baseUrl?, proxyUrl?, extraConfig? }, isDefault?, credentials?: { api_key: { configured: boolean } }, createdAt?, updatedAt? }` |
| G-33 | GET | `/v13/engine/web-search/types` | — | `WebSearchProviderTypeInfoVO[]` |
| G-34 | POST | `/v13/engine/web-search/create` | 可写子集 | `WebSearchProviderVO` |
| G-35 | POST | `/v13/engine/web-search/update` | `id: string` + 可写子集 | `WebSearchProviderVO` |
| G-36 | POST | `/v13/engine/web-search/patch` | `id: string`、`name?`、`description?`、`isDefault?` | `WebSearchProviderVO`（只改展示属性） |
| G-37 | POST | `/v13/engine/web-search/delete` | `id: string` | `boolean` |
| G-38 | POST | `/v13/engine/web-search/test` | `id?: string` 或 `{ provider: string, parameters: any }` | `any` |

> `provider` 取值：`brave/bing/google/duckduckgo/tavily/ollama/baidu/searxng/keenable/zhipu/metaso/exa/bocha/serply/deepseek/searchapi`

### 8.4 表（`deploy/db/11_catalog_toolbox.sql` · pg_catalog）

```sql
-- ============ t_toolbox_mcp_service ============
CREATE TABLE IF NOT EXISTS t_toolbox_mcp_service (
    id                 bigserial    PRIMARY KEY,
    code               varchar(64)  NOT NULL,
    name               varchar(120) NOT NULL,
    description        varchar(512),
    usage_instructions text,
    enabled            boolean      NOT NULL DEFAULT true,
    transport_type     varchar(32),
    url                varchar(512),
    headers            jsonb,
    auth_config        jsonb,
    advanced_config    jsonb,
    stdio_config       jsonb,
    env_vars           jsonb,
    is_builtin         boolean      NOT NULL DEFAULT false,
    tenant_id          bigint,
    deleted            boolean      NOT NULL DEFAULT false,
    deleted_time       timestamptz,
    create_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_mcp_service_code ON t_toolbox_mcp_service (code);
CREATE INDEX        IF NOT EXISTS idx_toolbox_mcp_service_list ON t_toolbox_mcp_service (enabled, deleted, id) WHERE (deleted = false);

-- ============ t_toolbox_skill_catalog ============
CREATE TABLE IF NOT EXISTS t_toolbox_skill_catalog (
    id           bigserial    PRIMARY KEY,
    code         varchar(64)  NOT NULL,
    name         varchar(120) NOT NULL,
    version      varchar(32),
    description  varchar(512),
    bundle_sha256 varchar(64),
    source       varchar(512),
    deleted      boolean      NOT NULL DEFAULT false,
    create_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_skill_catalog_code ON t_toolbox_skill_catalog (code);

-- ============ t_toolbox_skill_install ============
CREATE TABLE IF NOT EXISTS t_toolbox_skill_install (
    id                 bigserial    PRIMARY KEY,
    catalog_id         bigint       NOT NULL,
    sandbox_config_id  varchar(64),
    sandbox_config_name varchar(120),
    sandbox_type       varchar(32),
    status             varchar(32),
    enabled            boolean      NOT NULL DEFAULT true,
    error              varchar(512),
    version            varchar(32),
    bundle_sha256      varchar(64),
    deleted            boolean      NOT NULL DEFAULT false,
    create_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_skill_install ON t_toolbox_skill_install (catalog_id, sandbox_config_id) WHERE (deleted = false);

-- ============ t_toolbox_engine_config（6 类引擎统一表）============
CREATE TABLE IF NOT EXISTS t_toolbox_engine_config (
    id           bigserial    PRIMARY KEY,
    code         varchar(64)  NOT NULL,     -- 行唯一键: <分区> 或 <分区>:<业务标识>
    category     varchar(32)  NOT NULL,     -- 分区归属: ollama|vectorstore|parser|storage|sandbox|websearch
    name         varchar(120) NOT NULL,
    description  varchar(512),
    config       jsonb,
    index_config jsonb,
    source       varchar(16)  NOT NULL DEFAULT 'user',   -- env | user
    status       varchar(16)  NOT NULL DEFAULT 'active',  -- active | disabled
    is_default   boolean      NOT NULL DEFAULT false,
    readonly     boolean      NOT NULL DEFAULT false,
    tenant_id    bigint,
    deleted      boolean      NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_engine_config_code ON t_toolbox_engine_config (code);
CREATE INDEX        IF NOT EXISTS idx_toolbox_engine_config_list ON t_toolbox_engine_config (category, deleted, id) WHERE (deleted = false);

-- ============ t_toolbox_credential（凭据永不回明文）============
CREATE TABLE IF NOT EXISTS t_toolbox_credential (
    id            bigserial    PRIMARY KEY,
    owner_type    varchar(32)  NOT NULL,   -- mcp_service | engine | web_search | model
    owner_id      varchar(64)  NOT NULL,
    field_name    varchar(64)  NOT NULL,
    secret_cipher text,                    -- ⚠️ 密文/加密后存储, 出参只给 configured
    configured    boolean      NOT NULL DEFAULT true,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_credential ON t_toolbox_credential (owner_type, owner_id, field_name) WHERE (deleted = false);
```

- DO：`ToolboxMcpServiceDO` / `ToolboxSkillCatalogDO` / `ToolboxSkillInstallDO` / `ToolboxEngineConfigDO` / `ToolboxCredentialDO` —— **`com.smartqa.catalog.toolbox.domain.dos`**
- Mapper：同名 + `Mapper` —— **`com.smartqa.catalog.toolbox.domain.mapper`**
  ⚠️ **必须自带 `@MapperScan("com.smartqa.catalog.toolbox.domain.mapper")`**（实现在
  `com.smartqa.catalog.toolbox.config.ToolboxMybatisConfig`）—— 理由同 §4.4：
  `CatalogApplication` 的 `@MapperScan("com.smartqa.catalog.domain.mapper")` **只盖既有那一包**。
- ⚠️ **模型管理的 I-2…I-5 用的是已有表 `t_ai_model`**（pg_catalog，已存在）——
  **只新增一列 `base_url`**（`t_ai_model` 已有 `sort_no` / `enabled`）。
  → `ALTER TABLE t_ai_model ADD COLUMN IF NOT EXISTS base_url varchar(512);`
  **DO `AiModelDO` 要加 `baseUrl` 字段** —— ⚠️ 但 `AiModelDO` 是**既有文件**，
  **改它之前先在群里说一声**（它归 catalog，但可能已有别人在动）。

> ⚠️ **实现后回写的 2 处订正（impl-toolbox 交付时发现，架构师全盘接受）**:
> 1. ⚠️ **契约 §8.4 原写「给 `t_ai_model` 加 `api_key` / `base_url` 两列」—— 这条是错的,已订正。**
>    `api_key` 是**秘密**，「模型清单表」留一个明文密钥列与「凭据不得明文落库」的红线直接冲突。
>    → **模型 API Key 改走 `t_toolbox_credential`**（`owner_type='model'`），
>    和 MCP 服务、联网搜索**同一套保管逻辑**（AES-256-GCM 密文 + 出参只给 `{configured, masked}`）。
>    契约 §8.4 的 `t_toolbox_credential.owner_type` 本来就含 `model`，这条路是通的；
>    `I-5 /v13/models/credential/update` 也是按这个实现的。
> 2. **`t_toolbox_engine_config` 多一列 `category varchar(32) NOT NULL`** ——
>    契约原想靠 `code` 区分引擎类型，但**一个分区下可以有多个实体**（vectorstore 分区下可以有好几个向量库），
>    而 `code` 又得全局唯一 → 划不出「这一行属于哪个分区」。
>    → 拆成两列：`code`（**行唯一键**，`<分区>` 或 `<分区>:<业务标识>`）+
>    `category`（**分区归属**：ollama/vectorstore/parser/storage/sandbox/websearch）。
>    分区内的业务标识（向量库 `engineType`、存储 `provider`、沙箱 `sandboxType`）都在 `config` 里。
>    列表索引相应从 `(code, …)` 改成 `(category, …)`。
>
> **另新增 3 条契约外路径**（都在 impl-toolbox 的前缀内、不与任何既有路径冲突，已计入实测的 149 个端点）:
> - `GET /v13/toolbox/tools/catalog` —— WeKnora 三段式工具目录
>   （`tools[]` / `defaultTools[]` / `switchManagedTools[]`；`AvailableTool{name,label,description,group,danger}` +
>   `requirement{anyOf,allOf}`；分组枚举 `base/rag/wiki_read/wiki_edit/wiki_issue/data` 照搬，**`wiki_edit` 整组 `danger=true`**；
>   另加 `connector` 分组放 MCP 连接器提供的工具）。
> - `GET /v13/toolbox/tools/selection` —— 读当前生效的工具选择串（写的那条是契约里的 I-7）。
> - `POST /v13/models/credential/status` —— 查模型凭据状态。

---

## 9. impl-kbfolder —— 知识库文件夹树 / 任务队列

| 项 | 值 |
|---|---|
| 模块 / 包 | smartqa-**knowledge** / `com.smartqa.knowledge.folder` + `com.smartqa.knowledge.runtime` |
| 库 / DDL | **pg_knowledge** / `deploy/db/30_knowledge_folder.sql` |
| 网关 route | **不新增** —— `/customer-service/**` 已整体指向 knowledge（`customer-service-knowledge`） |
| 前缀 | `/customer-service/folder/**` + `/customer-service/runtime/**` |
| 错误码段 | **20080-20089**（`FOLDER_*` / `QUEUE_*` / `TASK_*`） |

> ⚠️ **唯一禁忌**：别撞上 `customer-service-chat` 那条（`/customer-service/chat`、`/customer-service/md/search`）。
> 你的前缀是 `/customer-service/folder/` 和 `/customer-service/runtime/` —— **不重叠**。

### 9.1 核心模型决策（lead 拍板 · 不可再议）

- **WeKnora 根本没有「文件夹表」** —— 它是文档上的 `folder_path` **字符串**（varchar 1024）+ 聚合查询现算。
  → **本项目照抄：路径串模型，不新建文件夹表。**
- → **好处**：成环在结构上**不可能**（没有父子指针），不需要成环校验。
- → **代价**：**「新建空文件夹」表达不了**（路径必须挂在至少一个文件上）→ **本期不做**。
- 给已有文件表加 `folder_path` 列即可。

### 9.2 接口清单（9 条 = FOLDER 5 + QUEUE 4）

| # | P | 方法 | 路径 | 请求字段 | 响应字段 | 错误码 |
|---|---|---|---|---|---|---|
| FOLDER-1 | **P0** | GET | `/customer-service/folder/tree` | query：`kbId: number` | `Response<FolderTreeVO>`：`{ rootDocumentCount: number, totalDocumentCount: number, folders: FolderNodeVO[] }`；`FolderNodeVO` = `{ path: string, name: string, documentCount: number, totalCount: number, children: FolderNodeVO[] }` | `20022 KB_NOT_FOUND` / `10001` |
| FOLDER-2 | **P0** | POST | `/customer-service/folder/move` | `kbId: number`、`ids: number[]`（**单批 ≤ 200**）、`targetPath: string`（`""` = 根目录） | `Response<{ moved: number }>` | `20022` / `20085 FOLDER_PATH_INVALID` / `20086 FILE_MOVE_FAILED`(500) |
| FOLDER-3 | **P0** | POST | `/customer-service/folder/rename` | `kbId: number`、`path: string`、`newName: string`、**`newPath?: string`** | `Response<{ path: string }>`（新路径） | `20022` / `20080 FOLDER_NOT_FOUND` / `20081 FOLDER_NAME_EMPTY` / `20082 FOLDER_NAME_DUPLICATED` / `20085` |
| FOLDER-4 | **P0** | POST | `/customer-service/folder/file/list` | `kbId: number`、`path: string`、`current?` `size?` | `PageResponse<FileItemVO[]>` | `20022` / `10001` |
| FOLDER-5 | P1 | POST | `/customer-service/folder/delete` | `kbId: number`、`path: string` | `Response<{ movedToRoot: number }>` | `20084 FOLDER_CANT_DELETE` / `20080` |
| QUEUE-1 | P1 | GET | `/customer-service/runtime/queue/list` | — | `Response<RuntimeQueuesVO>`：`{ available, upstreamConcurrency, parseConcurrency, wikiConcurrency, pools: RuntimeWorkerPool[], queues: QueueStat[], modelLimiterAvailable, models: ModelRuntimeStat[], timestamp }`；`QueueStat` = `{ name, pool, weight, size, pending, active, scheduled, retry, archived, completed, processed, failed, paused, latencyMs, memoryUsageBytes }`；`RuntimeWorkerPool` = `{ name, concurrency, queueCount, instances, clusterCapacity, active, utilization }` | `20087 QUEUE_NOT_FOUND` |
| QUEUE-2 | P1 | POST | `/customer-service/runtime/task/list` | `queue: string`、`state: string`、`cursor?: string`、`pageSize?: number` | `Response<{ available, tasks: RuntimeTaskVO[], pageSize, hasMore, nextCursor? }>`；`RuntimeTaskVO` = `{ id, queue, type, state, allowedActions[], lastError?, lastFailedAt?, nextProcessAt?, startedAt?, completedAt?, deadline?, enqueuedAt?, retried, maxRetry, isOrphaned?, worker? }` | `20087` / `20088 TASK_NOT_FOUND` |
| QUEUE-3 | P1 | POST | `/customer-service/runtime/task/action` | `queue: string`、`taskId: string`、`action: cancel\|run_now\|delete` | `Response<boolean>` | `20088` / `20089 TASK_ACTION_FAILED`(500) |
| QUEUE-4 | P1 | POST | `/customer-service/runtime/task/purge-archived` | `queue: string` | `Response<{ success: boolean, deleted: number }>` | `20087` / `20089` |

> ⚠️ **QUEUE 段是 P1**：
> 队列的真实宿主是 knowledge 的 RocketMQ worker，**跨服务取不到指标**（chat 拿 knowledge 的 MQ 状态 = 违反 ArchUnit 规则 1）。
> 所以 **QUEUE 段落 knowledge（本模块）**，取不到就返回 `available: false` + 空列表，**不许硬编数字**。

### 9.3 表（`deploy/db/30_knowledge_folder.sql` · pg_knowledge）

```sql
-- ============ 给已有文件表加 folder_path（路径串模型, 不新建文件夹表）============
-- ⚠️ **真正承载「文档」的是 md_storage**（带 chunk_count / vector_count = 前端「切片·向量」列的数据源）
ALTER TABLE t_ai_customer_service_md_storage
    ADD COLUMN IF NOT EXISTS folder_path varchar(1024);
ALTER TABLE t_ai_customer_service_md_storage
    ADD COLUMN IF NOT EXISTS deleted_time timestamptz;

CREATE INDEX IF NOT EXISTS idx_cs_md_folder
    ON t_ai_customer_service_md_storage (kb_id, folder_path) WHERE (deleted = false);

-- ⚠️ file_storage 是「分片上传会话表」,不是文档表 —— 这里的 folder_path 只是预留列,本期不写不读
ALTER TABLE t_ai_customer_service_file_storage
    ADD COLUMN IF NOT EXISTS folder_path varchar(1024);
ALTER TABLE t_ai_customer_service_file_storage
    ADD COLUMN IF NOT EXISTS deleted_time timestamptz;

CREATE INDEX IF NOT EXISTS idx_cs_file_folder
    ON t_ai_customer_service_file_storage (kb_id, folder_path) WHERE (deleted = false);
```

- ⚠️ **DO 要加 `folderPath`（String）和 `deletedTime`（Instant）两个字段**：
  `AiCustomerServiceMdStorageDO`（**主**）+ `AiCustomerServiceFileStorageDO`（预留列）——
  都是**既有文件**，改之前**先在群里说一声**（knowledge 模块还有 impl-artifacts 的预览段）。
- **Mapper 放在既有的 `com.smartqa.knowledge.domain.mapper` 包**（`KnowledgeFolderMapper` / `RuntimeQueueMapper`）——
  `KnowledgeApplication:29` 的 `@MapperScan` 正好扫到 → **不用另建 `@MapperScan` 配置类**，
  也不用改 `KnowledgeApplication`。见 §1.2。
- **不新建文件夹表**（路径串模型）。
- 任务队列：**不新建表** —— 从 `t_file_chunk_info` + knowledge 的 MQ 消费者状态聚合。
  若确实需要持久化队列快照，**可以**在同一个 `deploy/db/30_knowledge_folder.sql` 里加一张 `t_runtime_queue_snapshot`（可选，非必须）。

> ⚠️ **实现后回写的 3 处订正（impl-kbfolder 交付时发现，lead 已连库复核认可）**:
> 1. ⚠️ **契约 §9.3 表订正 —— 真正的文档表是 `t_ai_customer_service_md_storage`**，
>    契约原先点名的 `t_ai_customer_service_file_storage` 是**分片上传会话表**。
>    → **两张表都加了 `folder_path`,但树 / 移动 / 重命名 / 列文件全部只走 md_storage**；
>    `file_storage.folder_path` 是**预留列,本期不写不读**（实测库里被写过的行 = 0）。
> 2. **`FOLDER-3` 多了可选 `newPath`** —— 契约的 `path + newName` 只能原地改末段，
>    补一个可选 `newPath` 才能「换父目录」（WeKnora 是 from/to 完整路径）。
>    **契约字段一个没删**,前端照契约实现不受影响。
> 3. **`FOLDER-5` 语义确认** = 该文件夹（含子树）里的文件**全部挪到根目录**（出参字段就叫 `movedToRoot`），
>    **不删文件**；根目录删不了 → `20084`。

> ⚠️ **建模口径（前端要照这个）**：路径串模型，**不建文件夹表**；
> **根目录 = 空串**（不是 `/`），**NULL ≡ 根目录**；无前导斜杠；
> 层级 ≤16 / 单段 ≤128 / 总长 ≤1024，超了抛 `20085`（**不截断**）。
> → **「新建空文件夹」表达不了，本期不做**（WeKnora 也没有）。
> **两个校验**（有单测 + 网关实测证明）：跨库移动禁止（`20085`）、
> 「把文件夹搬进自己」禁止（`20085`，按**段边界**判断 —— `ab` 不算 `a` 的子目录）。
> 路径串模型没有父子指针，**成环结构上不可能**。

---

## 10. DDL 怎么真正落库（**每个实现者必做**）

### 10.1 文件落点

> ⚠️ **DDL 必须在 `deploy/db/` 目录** —— DDL 是「库结构的唯一真相」，必须进版本库。
> （本条原文依据的是「`docs/` 整个目录不进版本库」的旧状态；2026-12-10 目录整理后
> `docs/` 已进版本库，DDL 由仓库根 `db/` 迁到 `deploy/db/`。）

| 实现者 | 文件（**一个能力一个文件，6 个人互不撞车**） | 库 |
|---|---|---|
| impl-agents | `deploy/db/10_catalog_agent.sql` | pg_catalog |
| impl-toolbox | `deploy/db/11_catalog_toolbox.sql` | pg_catalog |
| impl-artifacts | `deploy/db/20_chat_artifact.sql` | pg_chat |
| impl-automation | `deploy/db/21_chat_automation.sql` | pg_chat |
| impl-kbfolder | `deploy/db/30_knowledge_folder.sql` | pg_knowledge |
| impl-org | `deploy/db/40_memory_org.sql` | pg_chat |

> ⚠️ **文件内容 = 纯 SQL**（`;` 分隔），多张表用 `-- ============ <表名> ============` 分段。
> ⚠️ **不要往别人的文件里加表**，也不要把两个文件合并。

### 10.2 手工执行（本机没有 `psql`，用 Python + psycopg2）

```bash
cd F:/SystemFiles/Desktop/claudeAIGC/smartqa-service
python - <<'PY'
import psycopg2, pathlib
db = 'pg_catalog'                                   # ← 改成你的库
sql = pathlib.Path('deploy/db/10_catalog_agent.sql').read_text(encoding='utf-8')
c = psycopg2.connect(host='192.168.100.101', port=5432, dbname=db,
                      user='postgres', password='postgres', connect_timeout=5)
cur = c.cursor()
cur.execute(sql)
c.commit()
print('OK:', db)
PY
```

### 10.3 建完必须验（**把真实输出贴进交付报告**）

```bash
python -c "
import psycopg2
c=psycopg2.connect(host='192.168.100.101',port=5432,dbname='pg_catalog',user='postgres',password='postgres')
cur=c.cursor(); cur.execute(\"select table_name from information_schema.tables where table_schema='public' order by 1\")
print([r[0] for r in cur.fetchall()])"
```

> 🔴 **没建表 = 接口 500 = 任务不算完成。**
> 建表失败 → 真库测试全红 → 交付不通过。

### 10.4 测试的两个坑

1. **不起 Spring 上下文、不连 Cassandra**，手工搭 `SqlSessionFactory` 连真 PG（`MybatisTestSupport`）。
2. ⚠️ **`MybatisTestSupport` 默认连的库是 `robot`，不是 `pg_*` 库** —— 必须显式传 `-Dpostgres.url=...`，
   否则打到错误的库（里面没有你的新表 → 全红）。
3. 命令：`./mvnw -pl <模块> test -Dtest=XxxTests -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/<库名>`
4. **交付标准必须包含「真库测试跑绿」的输出** —— 不许只跑编译。

---

## 11. 交付标准（**每个实现者都一样**）

### 11.1 必须交的东西

| # | 交付物 | 判定方式 |
|---|---|---|
| 1 | **代码**：Controller / Service / VO / DO / Mapper，在**自己专属包**里 | `./mvnw -q -pl <模块> -am -DskipTests compile` 通过 |
| 2 | **DDL 文件**：在自己那个 `db/*.sql` 里 | 文件存在 + 纯 SQL + 分段注释 |
| 3 | **建表成功**：手工执行 DDL 并**验证表真的存在** | 贴 §10.3 的真实输出 |
| 4 | **真库测试跑绿**（不是只跑编译） | 贴 `./mvnw -pl <模块> test -Dtest=… -Dpostgres.url=…` 的输出 |
| 5 | **网关实测**：走 `http://127.0.0.1:8080`（**带和不带 `/api` 各一次**） | 贴真实状态码 + 响应体（**body 一律纯 ASCII**） |
| 6 | **成功路径 + 一个错误码路径**（如查不存在的 id → 业务码） | 贴真实状态码 + 响应体 |
| 7 | **未完成清单**：P1 里没做的逐条列出 + 原因 | 写在交付报告里 |

### 11.2 编码风格自检（**逐条对照 `BACKFILL-CODE-RULES.md`**）

- [ ] VO 文档用 **Javadoc**，**没有** `@Schema`
- [ ] 出参 VO 有 `@NoArgsConstructor`（否则 Jackson 映射直接炸）
- [ ] 分页入参 VO 继承 `BasePageQuery`、**没有** `@Builder`
- [ ] 分页用 `PageResponse.of(data, total, current, size)`，offset 用 `long`
- [ ] **没有** `PaginationInnerInterceptor`
- [ ] **没有** 新增 `@RestControllerAdvice`
- [ ] SQL 用 Java 文本块 `"""` + `@Select`/`@Insert`/`@Update`，**没有 XML mapper**
- [ ] PG 可空参数**都 CAST 了**
- [ ] `@Insert` **没有** `RETURNING id`
- [ ] 时间字段用 `Instant`，**不是** `LocalDateTime`
- [ ] **没有** `@TableLogic`
- [ ] 软删条件手写 `deleted = false`
- [ ] 没有 import 其它服务的包；没有 import `com.smartqa.common.client.http..`
- [ ] 错误码只用**自己那一段**（20029-20089 里自己那段）
- [ ] 没有改任何既有接口的签名 / 既有枚举文案

### 11.3 交付报告模板（**照这个写，别少项**）

```
## <实现者> 交付报告
### 代码
- 新增包 / 类清单
- 改了哪些既有文件（必须是 0 个，或列出并说明原因）
### DDL
- 文件：db/xx.sql
- 建表输出：<真实输出>
- 表清单：t_xxx（列数 / 索引数）
### 测试
- 命令 + 真实输出（真库，跑绿）
### 网关实测
| 接口 | 方法 | 路径 | 状态码 | 响应体（截断） |
### 错误码路径
- <接口> → <状态码> + <响应体>（证明抛的是 BizException，不是 500）
### 未完成
- P1 里没做的，逐条列
### 已知问题
```

---

## 12. 附录 A：错误码全表（**新增 20029-20089，共 61 个**）

> ✅ 已核对：**无重号**、**不与已有 10000-10001 / 20001-20028 冲突**、每段都有
> `NOT_FOUND` / `NAME_DUPLICATED` / `CANT_DELETE` 三类。

### 12.1 智能体 20029-20039（impl-agents）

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

### 12.2 产物与文档预览 20040-20049（impl-artifacts）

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

### 12.3 自动化 20050-20059（impl-automation）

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

### 12.4 组织与成员 20060-20069（impl-org）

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

### 12.5 工具箱与引擎配置 20070-20079（impl-toolbox）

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

### 12.6 知识库文件夹 / 任务队列 20080-20089（impl-kbfolder）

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

## 13. 附录 B：接口总表（scout §6 153 条 → 本契约 **158 条：P0 79 / P1 67 / 不做 10 / 已存在不用写 2**）

| 组 | 编号段 | 条数 | 前缀 | 实现者 | P0 | P1 | 不做 |
|---|---|---|---|---|---|---|---|
| A | A-1…A-13 | **13** | `/v13/agent/**` | impl-agents | 10 | 3 | — |
| A | A-14…A-16 | 3 | `/v13/org/agent-share/**` | **impl-org** | 3 | — | — |
| B | B-1…B-7 | **7** | `/v13/artifact/**` + `/customer-service/file/{id}/*` | impl-artifacts | 5 | 2 | — |
| C | C-1…C-15 | **15** | `/v13/automation/**` + `/v13/notification/**` | impl-automation | 11 | 4 | — |
| D | D-1…D-21 | 21 | `/v13/org/**` | impl-org | 15 | 5 | 1（D-19） |
| E | E-1…E-26 | 26 | `/v13/tenant/**` `/v13/member/**` `/v13/apikey/**` `/v13/audit/**` `/v13/settings/**` | impl-org | 14 | 3 | 9（E-18…E-26） |
| F | F-1…F-17 | **17** | `/v13/toolbox/**` | impl-toolbox | 11 | 6 | — |
| G | G-1…G-38 | 38 | `/v13/engine/**` | impl-toolbox | 0 | 38 | — |
| H | H-1…H-4 | 4 | `/customer-service/runtime/**` | **impl-kbfolder** | 0 | 4 | — |
| I | I-1…I-9 | 9 | `/v13/models/**` `/v13/settings` `/v13/settings/update` `/v13/toolbox/tools/selection` | impl-toolbox / impl-org | 6 | 1 | —（I-1 / I-6 已存在） |
| — | FOLDER-1…FOLDER-5 | 5 | `/customer-service/folder/**` | **impl-kbfolder** | 4 | 1 | — |

> **合计**：A 13 + A-share 3 + B 7 + C 15 + D 21 + E 26 + F 17 + G 38 + H 4 + I 9 + FOLDER 5 = **158**
> （scout §6 是 153 条 —— 差 5 条是 **FOLDER-1…FOLDER-5**：scout 没单列文件夹接口，只在 §2 里提了一句；
> 这里补齐成 5 条。）
> **P0 = 79 条 / P1 = 67 条 / 不做 = 10 条 / 已存在不用写 = 2 条（I-1 `GET /v13/models`、I-6 `GET /v2/ai/tools`）**

---

## 14. 附录 C：给前端的对照说明（**前端实现时按这个来**）

### 14.1 5 个占位页（前端目前**连列表结构都没有**）

| 页面 | 前端要改的点 | 对应接口 |
|---|---|---|
| `agents/AgentList.vue` | 加 `#default` 插槽放卡片网格；4 个 tab 接 `scope`；搜索接 `keyword`；「新建」去掉 `disabled` | A-1…A-13 |
| `artifacts/ArtifactLibrary.vue` | 加列表插槽；4 个分类 tab 接 `fileTypes`；下载接 B-3；删除接 B-2；预览接 B-4 | B-1…B-5 |
| `automation/AutomationList.vue` | 加列表插槽；两个 tab 接 `enabled`；搜索接 `keyword`；运行/编辑/删除/开关接 C-8/C-4/C-5/C-6+C-7 | C-1…C-15 |
| `organization/OrganizationList.vue` | 加列表插槽；3 个 tab 接 `scope`；搜索接 `keyword`；卡片菜单接 D-4/D-12/D-5 | D-1…D-21 |
| `toolbox/Toolbox.vue` | 3 个 tab 各自渲染面板；角标计数接 F-2/F-8/F-17 | F-1…F-17 |

### 14.2 ⚠️ 前端必须知道的 3 处**改名 / 口径变更**

| # | 变更 | 说明 |
|---|---|---|
| 1 | **成员角色只有 `admin` / `editor` / `viewer` 三档** | scout §3.2 #6 写的是 WeKnora 的 `owner/admin/contributor/viewer` —— **本契约按 lead 拍板收窄成三档**。「不能移除最后一个 admin」的 409 铁律保留 |
| 2 | **`AgentVO` 多了 `lastUsedAt`** | 「最近使用」tab 的排序依据（scout §6.8 Q5） |
| 3 | **产物按 `id` 删，不按三元组** | 产物有独立主键（lead 分歧 2）；三元组仍兼容传入 |

### 14.3 14 个未接入设置分区 → 接口映射

| 分区 key | 接口 | 实现者 |
|---|---|---|
| `assistant` 助手偏好 | E-13 / E-14 | impl-org |
| `mymemory` 我的记忆 | E-15 / E-16 / E-17（P1）；条目 CRUD 本期不做 | impl-org |
| `tenant` 空间信息 | E-1 / E-2 | impl-org |
| `members` 成员管理 | E-3…E-7 | impl-org |
| `ollama` Ollama | G-1…G-6（P1） | impl-toolbox |
| `vectorstore` 向量库引擎 | G-7…G-12（P1） | impl-toolbox |
| `parser` 解析引擎 | G-13…G-17（P1） | impl-toolbox |
| `storage` 存储后端 | G-18…G-24（P1） | impl-toolbox |
| `sandbox` 沙箱 | G-25…G-31（P1） | impl-toolbox |
| `websearch` 联网搜索 | G-32…G-38（P1） | impl-toolbox |
| `runtime-queues` 任务队列 | QUEUE-1…QUEUE-4（P1） | impl-kbfolder |
| `platform-api-keys` 平台 API 密钥 | E-8…E-11 | impl-org |
| `system-audit-log` 审计日志 | E-12 | impl-org |
| `integrations` 发布集成 | **本期不做**（WeKnora 的 7 个集成标签超出范围） | — |

> 前端还有 7 个**已接入**分区：`models` → I-2…I-5、`tools` → I-7、`system` → I-8/I-9。
> **I-7（`POST /v13/tools/selection`，持久化「默认启用的工具集合」）**
> → 归 **impl-toolbox**（catalog，`/v13/models/**` 那条 route 不覆盖它 → **需要加进 `toolbox-config` 的 Path**）。

### 14.4 前端约定的 5 个写死路径（**全部采纳**）

`POST /v13/models/create`、`POST /v13/models/update`、`POST /v13/models/delete`、
`GET /v13/settings`、`POST /v13/settings/update` —— 前端零改动。

---

## 15. 附录 D：本契约改了什么（**决策记录，含撤销条件**）

| # | 决策 | 依据 | 撤销条件 |
|---|---|---|---|
| 1 | 成员单位 = **用户**，挂空间下；角色三档 `admin/editor/viewer` | lead 拍板（WeKnora 是「空间即成员」） | 需要「空间本身即用户」的用法时 |
| 2 | 产物有**独立 id** + 保留来源三元组 | lead 拍板（自动化也产产物） | 不做自动化产物时 |
| 3 | 自动化**每次运行开一个会话** | lead 拍板（照搬 WeKnora `runSession`） | 改成工作流上下文时 |
| 4 | catalog **新建 `model/vo/` 包**（不动既有 `ModelInfo`） | lead 拍板 Q1 | — |
| 5 | 任务队列 → **knowledge**（impl-kbfolder） | lead 拍板 Q3（真实宿主是 MQ worker） | 队列宿主迁出 knowledge 时 |
| 6 | 收藏做**全局表** `t_user_favorite` | lead 拍板 Q6 | — |
| 7 | `memory-chats` 的 `/v13/**` **收窄成 `/v13/chats/**`** | 全仓实测：除 catalog `/v13/models` 与 memory `/v13/chats/**` 外**零处** `/v13/*` | 有人往 memory 加了 `/v13/xxx` 端点（**必须自己加 route**） |
| 8 | 文件夹 = **路径串模型**，不新建表 | WeKnora 没有文件夹表 | 要支持「空文件夹」时（本期明确不做） |
| 9 | `/v13/settings/**` **整个命名空间归 impl-org** | scout §6.4.5 + §6.6.3；一个命名空间只留一个主人 | 有人要拆给别的模块时 |
| 10 | 智能体共享（A-14…A-16）归 **impl-org** | 共享是组织域数据，两边都做会各存一份 | — |
| 11 | **`t_ai_agent` 加 `disabled_by_me` 列** | `AgentVO.disabledByMe`（A-7「对本人停用」）必须有落点；它 ≠ 全局 `enabled` | 要做全局停用语义时（改成用 `enabled`） |
| 12 | **`t_ai_artifact` 加 `session_title` 列** | chat 不能 JOIN memory 的 `t_chat`（ArchUnit 规则 1）→ 只能存标题快照 | chat 拿到合法的跨服务查询契约时 |
| 13 | **`fileType` 同名两义，两个 VO 都保留** | `ArtifactVO.fileType`=扩展名（分类 tab）；`FileContentVO.fileType`=`markdown\|pdf\|text`（渲染方式，A 类不许改） | 统一成一套（要改前端已有的 `DocumentPreview` 组件） |
| 14 | **文件夹的真正文档表是 `md_storage`**，`file_storage.folder_path` 只是预留列 | `file_storage` 是分片上传会话表；`md_storage` 带 chunk/vector 计数，是「文档」的真相源 | 把上传会话也纳入文件夹体系时 |
| 15 | **`FOLDER-3` 加可选 `newPath`** | 只带 `path`+`newName` 只能原地改末段；WeKnora 是 from/to 完整路径 | — |
| 16 | **cron 统一 6 段秒起，不支持 `@daily`** | 用 Spring `CronExpression`（零依赖）；WeKnora 是 5 段 → **不兼容是已知的** | 引入 cron 库支持 descriptor / 改成 5 段 |
| 17 | **`lastUsedAt` 列在但无写入方** | 智能体实际运行在 chat，catalog 收不到「用过」信号；跨服务写要动 chat 模块，超出 impl-agents 边界 | chat 侧接入「运行即写 lastUsedAt」时 |
| 18 | ⚠️ **契约 §8.4「给 `t_ai_model` 加 `api_key` 列」作废** | **契约写错了** —— 明文密钥列违反「凭据不得明文落库」红线。模型 API Key 统一走 `t_toolbox_credential`（`owner_type='model'`），AES-256-GCM 密文 | 永不作废（红线）；要改的是加密方案本身 |
| 19 | **`t_toolbox_engine_config` 拆 `code` + `category` 两列** | 一个分区下可有多个实体（多个向量库），`code` 全局唯一 → 划不出分区归属 | 引擎类型收敛成一分区一实体时 |
| 20 | **`t_ai_artifact` 用 `session_title` 存标题快照** | chat 不能 JOIN memory 的 `t_chat`（ArchUnit 规则 1） | chat 拿到合法的跨服务查询契约时 |

---

## 16. 附录 E：架构师已经替你改好的东西（**你不用改，也别改**）

| # | 文件 | 改了什么 |
|---|---|---|
| 1 | `smartqa-common/.../enums/ResponseCodeEnum.java` | **追加** 61 个枚举项（20029-20089），已有项**一个字没动** |
| 2 | `smartqa-gateway/src/main/resources/application.yml` | ① `memory-chats` 的 `/v13/**` → `/v13/chats/**`；② **新增 5 条 route**（`agent-config` / `toolbox-config` / `artifact-library` / `automation-tasks` / `org-members`）；③ 既有 route 的**顺序没动** |
| 3 | `smartqa-chat/.../ChatApplication.java` | 加 `@MapperScan("com.smartqa.chat.domain.mapper")`（chat 原来没有 domain 层） |

> ⚠️ **impl-toolbox 还要提一嘴**：`I-7` 的路径**已定死在 `/v13/toolbox/tools/selection`**
> （原 scout 建议的 `/v13/tools/selection` 不在任何 route 的 Path 谓词里，请求会 404）。
> **`toolbox-config` 这条 route 的 Path 不用改** —— `/v13/toolbox/**` 已经覆盖它。

---

**契约冻结完毕。** 有任何歧义：**先问，再改** —— 别自己发挥。

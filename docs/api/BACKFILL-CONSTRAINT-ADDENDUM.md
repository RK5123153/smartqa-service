# BACKFILL-CONSTRAINT-ADDENDUM —— 契约冻结前的补充约束（lead 实测）

> 依据：`scout-backend.md` 第 7/8/9/10 节 + lead 对 `.gitignore`、catalog 模块、包命名的复核。
> **api-architect 在写 `docs/api/BACKFILL-CONTRACT.md` 前必须逐条吃进去。**
> 与 `BACKFILL-DB-CONVENTIONS.md`、`BACKFILL-CODE-RULES.md` 同级。

---

## 1. ArchUnit 边界规则原文（`smartqa-integration-tests/src/test/java/com/smartqa/it/ServiceBoundaryTests.java`）

全项目**只有这一个** ArchUnit 测试类，`@AnalyzeClasses(packages = "com.smartqa")`，5 条规则：

| # | 规则 | 原文位置 |
|---|---|---|
| 1 | `com.smartqa.chat..` **不得**依赖 `retrieval..` / `knowledge..` / `memory..` / `catalog..` / `media..` | `:35-46` |
| 2 | `com.smartqa.retrieval..` **不得**依赖 `knowledge..` / `memory..` / `catalog..` / `media..` | `:49-59` |
| 3 | `com.smartqa.knowledge..` **不得**依赖 `memory..` / `catalog..` / `media..` | `:62-71` |
| 4 | **任何**非 common 的类**不得**依赖 `com.smartqa.common.client.http..`（那是 common 的内部实现） | `:85-92` |
| 5 | Mapper **不得**跨服务 import 别人的 `domain..` 包 | `:100-109` |

### 翻译成「每个实现者能写什么」

- **Maven 层面更硬**：业务模块之间**只依赖 `smartqa-common`**，跨模块 import 连编译都过不了。所以真正的红线是：**你只能 import 自己的模块 + `com.smartqa.common`**。
- 跨服务取数据 → 只能用 `com.smartqa.common.client.*` 的**契约接口**（`CatalogModel` / `ModelCatalog` / `MemoryClient` / `RetrievalClient` 等），**不能**碰 `com.smartqa.common.client.http..`（规则 4）。
- **⚠️ 知识库文件夹树（放 knowledge）不能直接 import `com.smartqa.catalog.*`** —— 要用模型清单必须走 `com.smartqa.common.client` 的 `ModelCatalog` 契约（规则 3 + Maven 双重限制）。
- **⚠️ 智能体/自动化若放 chat，不能 import catalog**（规则 1）。WeKnora 的做法正好可以抄：**知识库 ID / MCP 服务名 / 工具名一律存成不透明字符串数组**，不建外键、不跨服务校验（WeKnora `kb_selection_mode` + `knowledge_bases []string` 就是这个套路）。
- 别钻 chat↔memory 的空子：规则 1 只写了 chat 一侧，但 **chat↔memory 加依赖会成环**，memory 已经依赖 common 了。

---

## 2. 包命名与各模块现状（**各模块 VO 习惯不一样，契约要逐模块写明**）

| 模块 | 包根 | Controller | Service | VO | DO | Mapper | 其他 |
|---|---|---|---|---|---|---|---|
| knowledge | `com.smartqa.knowledge` | `.controller` | `.service` | `.model.vo.<业务线>` | `.domain.dos` | `.domain.mapper` | `.enums` `.event` `.mq` `.support` `.config` |
| catalog | `com.smartqa.catalog` | `.controller` | `.service` | **—（无 VO 包）** | `.domain.dos` | `.domain.mapper` | — |
| memory | `com.smartqa.memory` | `.controller` | `.service` | `.model.vo.chat` | `.domain.dos` | `.domain.mapper` | `.config` |
| chat | `com.smartqa.chat` | `.controller` | `.service` | `.model.vo.<业务线>` | **—** | **—** | `.advisor` `.config` `.model` `.support` `.tools` |
| media | `com.smartqa.media` | `.controller` | **—** | — | **—** | **—** | `.config` `.support` |

### ⚠️ catalog 的 VO 习惯不一样（实测 `smartqa-catalog/src/main/java/com/smartqa/catalog/`）
catalog **没有 `model/` 包、没有 VO 类、没有 service 接口/Impl**。它的写法是：
- 跨服务契约 → `com.smartqa.common.api.CatalogModel`（common 里）
- 自己对外的响应 → **Controller 内部的 `record`**：`ModelCatalogController.java:54` → `public record ModelInfo(String code, String name, String provider, ...)`

→ **契约里如果把智能体/工具箱放在 catalog,必须明确写「VO 用 Controller 内嵌 record 还是新建 `model/vo/` 包」**,否则 6 个人会写出 3 种风格。

### chat 也没有 DO/Mapper 层
chat 模块**没有 `domain/`**（无 DO、无 Mapper）。所以**产物库如果放 chat,要么自己建 `domain/dos` + `domain/mapper`（新增约定),要么走别的路子** —— 契约要定死。

---

## 3. 数据库落点：**`deploy/db/` 目录（不是 `docs/sql/`）**

⚠️ **lead 更正**：早期 `.gitignore` 忽略过整个 `docs/` —— **`docs/` 当时不进版本库**。DDL 是「库结构的唯一真相」,必须**进版本库**,否则换台机器建不了表。

> 📌 **2026-12-10 目录整理**：本条当时的结论是「DDL 放仓库根 `db/`」（因为 `docs/` 被忽略）。
> 同日目录重组后 DDL 迁到 **`deploy/db/`**，`docs/` 也已进版本库 —— **结论不变，只是位置变了**。

**决定**:DDL 落到 **`deploy/db/`** 目录(未被 gitignore),命名:

```
deploy/db/10_catalog.sql     ← impl-agents + impl-toolbox 的表
deploy/db/20_chat.sql        ← impl-artifacts + impl-automation 的表
deploy/db/30_knowledge.sql   ← impl-kbfolder 的表(新建表 + ALTER)
deploy/db/40_memory.sql      ← impl-org 的表
deploy/db/50_media.sql       ← 若有
```

- **一个模块一个文件** → 同一模块的多个实现者仍可能冲突(impl-agents 和 impl-toolbox 同在 catalog)。**改成一个能力一个文件**更安全:
```
deploy/db/10_catalog_agent.sql
deploy/db/11_catalog_toolbox.sql
deploy/db/20_chat_artifact.sql
deploy/db/21_chat_automation.sql
deploy/db/30_knowledge_folder.sql
deploy/db/40_memory_org.sql
```
- 文件里用 `-- ============ <表名> ============` 分段,便于合并。

---

## 4. 测试的两个坑（实测）

1. **测试约定**：**不起 Spring 上下文、不连 Cassandra**,手工搭 `SqlSessionFactory` 连真 PG(`MybatisTestSupport`)。
2. ⚠️ **`MybatisTestSupport` 默认连的库是 `robot`,不是 `pg_*` 库** —— 必须显式传 `-Dpostgres.url=...`,否则测试会打到错误的库(而且 `robot` 库里没有新表 → 建表测试全红)。
3. 命令:`./mvnw -pl <模块> test -Dtest=XxxTests`。
4. 跨服务测试放 `smartqa-integration-tests`。
5. **每个实现者的交付标准里必须包含「真库测试跑绿」的输出** —— 不许只跑编译。

---

## 5. 端口与服务名（实测，含 start-all.sh 的覆盖）

| 服务名 | yml 默认端口 | **实际跑的端口** | 库 |
|---|---|---|---|
| smartqa-gateway | 8080 | 8080 | — |
| smartqa-chat | 8082 | 8082 | pg_chat |
| smartqa-retrieval | 8083 | 8083 | pg_retrieval |
| smartqa-knowledge | 8084 | 8084 | pg_knowledge |
| smartqa-memory | 8085 | 8085 | pg_chat |
| smartqa-catalog | 8086 | 8086 | pg_catalog |
| smartqa-media | 8087 | **8089**（8087 让给 knowledge-worker） | pg_catalog |
| smartqa-knowledge-worker | 8087 | 8087 | pg_knowledge |

- 网关按 `lb://<spring.application.name>` 走 Nacos(`192.168.100.101:8848`,ns=`smartqa`,group=`SMARTQA_GROUP`)。
- ⚠️ **网关 `/actuator/health` 返 404 不代表挂了** —— 用业务路由验(实测 `/v13/models` 和 `/customer-service/knowledge-base/list` 都是 200)。

---

## 6. 模块归属建议（供契约采纳或推翻）

| 实现者 | 建议模块 | 建议包 | 理由 / 受哪条 ArchUnit 约束 |
|---|---|---|---|
| impl-agents（智能体） | smartqa-catalog | `com.smartqa.catalog.agent` | 模型清单(`t_ai_model`)就在 catalog;智能体是配置型资源;**无 ArchUnit 禁止方向** |
| impl-toolbox（工具/连接器） | smartqa-catalog | `com.smartqa.catalog.toolbox` | 工具注册表与模型清单同性质 |
| impl-artifacts（产物库） | smartqa-chat | `com.smartqa.chat.artifact` | 产物绑定会话,`t_chat` 在 chat;**受规则 1 约束**(不能 import 其它 5 个服务) |
| impl-automation（自动化） | smartqa-chat | `com.smartqa.chat.automation` | 执行宿主是会话/智能体;**受规则 1 约束** → 智能体 ID 存不透明字符串 |
| impl-org（组织/成员/审计/密钥） | smartqa-memory | `com.smartqa.memory.org` | 身份与归属靠近 memory 的用户/会话;**无 ArchUnit 禁止方向** |
| impl-kbfolder（文件夹树） | smartqa-knowledge | `com.smartqa.knowledge.folder` | 文件夹属于知识库;**受规则 3 约束**(不能 import catalog/memory/media) |
| PDF 预览 | 归 impl-artifacts,但落 **smartqa-knowledge** `com.smartqa.knowledge.preview` | | PDF 源文件与元数据在 `pg_knowledge`;knowledge 不依赖 media(规则 3)→ 解析要用现有依赖,不许跨模块调 media |

⚠️ **契约必须把「每个实现者落在哪个模块 + 哪个包 + 哪个库」写死**,否则 6 个人可能都往同一个模块塞,包名/表名撞车。

---

## 7. 其它已定死的边界

- `@TableLogic` **禁用**(PG boolean 报错);软删字段手写 `deleted` / `deleted_time` 条件。
- **无自动填充** —— 时间列靠 DB 默认值 + 触发器,DO 里别指望 `@TableField(fill=...)`。
- 网关配置在 **`spring.cloud.gateway.server.webflux.routes`** 下（Spring Cloud Gateway 5.x;写老的 `spring.cloud.gateway.routes` **不生效**,会全量 404)。
- 新 route **只允许插入,不许改既有顺序**;若新前缀是 `/v13/**`、`/chat/**`、`/customer-service/**` 的子集,**必须插在 `memory-chats`(:118) / `customer-service-knowledge`(:102) 之前**。
- `/customer-service/**` 已经整体指向 knowledge → **impl-kbfolder 不需要新增网关路由**,挂在 `/customer-service/folder/**` 即可。
- 既有接口签名**一律不改**;`ResponseCodeEnum` **只加不改**;新码从 **20029** 起往后排。

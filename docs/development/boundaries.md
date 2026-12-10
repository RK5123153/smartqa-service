# 架构边界

> 全项目**只有这一个** ArchUnit 测试类（`smartqa-integration-tests/src/test/java/com/smartqa/it/ServiceBoundaryTests.java`），
> 下面的规则就是它的原文。**改依赖前先看这里** —— 边界破了，`mvn test` 会直接红。

---

## 1. ArchUnit 边界规则原文


全项目**只有这一个** ArchUnit 测试类，`@AnalyzeClasses(packages = "com.smartqa")`，5 条规则：

| # | 规则 | 原文位置 |
|---|---|---|
| 1 | `com.smartqa.chat..` **不得**依赖 `retrieval..` / `knowledge..` / `memory..` / `catalog..` / `media..` | `:35-46` |
| 2 | `com.smartqa.retrieval..` **不得**依赖 `knowledge..` / `memory..` / `catalog..` / `media..` | `:49-59` |
| 3 | `com.smartqa.knowledge..` **不得**依赖 `memory..` / `catalog..` / `media..` | `:62-71` |
| 4 | **任何**非 common 的类**不得**依赖 `com.smartqa.common.client.http..`（那是 common 的内部实现） | `:85-92` |
| 5 | Mapper **不得**跨服务 import 别人的 `domain..` 包 | `:100-109` |

### 翻译成「每个开发者能写什么」

- **Maven 层面更硬**：业务模块之间**只依赖 `smartqa-common`**，跨模块 import 连编译都过不了。所以真正的红线是：**你只能 import 自己的模块 + `com.smartqa.common`**。
- 跨服务取数据 → 只能用 `com.smartqa.common.client.*` 的**契约接口**（`CatalogModel` / `ModelCatalog` / `MemoryClient` / `RetrievalClient` 等），**不能**碰 `com.smartqa.common.client.http..`（规则 4）。
- **⚠️ 知识库文件夹树（放 knowledge）不能直接 import `com.smartqa.catalog.*`** —— 要用模型清单必须走 `com.smartqa.common.client` 的 `ModelCatalog` 契约（规则 3 + Maven 双重限制）。
- **⚠️ 智能体/自动化若放 chat，不能 import catalog**（规则 1）。WeKnora 的做法正好可以抄：**知识库 ID / MCP 服务名 / 工具名一律存成不透明字符串数组**，不建外键、不跨服务校验（WeKnora `kb_selection_mode` + `knowledge_bases []string` 就是这个套路）。
- 别钻 chat↔memory 的空子：规则 1 只写了 chat 一侧，但 **chat↔memory 加依赖会成环**，memory 已经依赖 common 了。

---

## 2. 包命名与各模块现状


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

## 3. 数据库落点


⚠️ **更正**：早期 `.gitignore` 忽略过整个 `docs/` —— **`docs/` 当时不进版本库**。DDL 是「库结构的唯一真相」,必须**进版本库**,否则换台机器建不了表。

> 📌 **2026-12-10 目录整理**：本条当时的结论是「DDL 放仓库根 `db/`」（因为 `docs/` 被忽略）。
> 同日目录重组后 DDL 迁到 **`deploy/db/`**，`docs/` 也已进版本库 —— **结论不变，只是位置变了**。

**决定**:DDL 落到 **`deploy/db/`** 目录(未被 gitignore),命名:

```
deploy/db/10_catalog.sql     ← 智能体 + 工具箱的表
deploy/db/20_chat.sql        ← 产物 + 自动化的表
deploy/db/30_knowledge.sql   ← 知识库文件夹的表(新建表 + ALTER)
deploy/db/40_memory.sql      ← 组织域的表
deploy/db/50_media.sql       ← 若有
```

- **一个模块一个文件** → 同一模块的多个开发者仍可能冲突(智能体和工具箱同在 catalog)。**改成一个能力一个文件**更安全:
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

## 4. 其它已定死的边界


- `@TableLogic` **禁用**(PG boolean 报错);软删字段手写 `deleted` / `deleted_time` 条件。
- **无自动填充** —— 时间列靠 DB 默认值 + 触发器,DO 里别指望 `@TableField(fill=...)`。
- 网关配置在 **`spring.cloud.gateway.server.webflux.routes`** 下（Spring Cloud Gateway 5.x;写老的 `spring.cloud.gateway.routes` **不生效**,会全量 404)。
- 新 route **只允许插入,不许改既有顺序**;若新前缀是 `/v13/**`、`/chat/**`、`/customer-service/**` 的子集,**必须插在 `memory-chats`(:118) / `customer-service-knowledge`(:102) 之前**。
- `/customer-service/**` 已经整体指向 knowledge → **知识库文件夹那条不需要新增网关路由**,挂在 `/customer-service/folder/**` 即可。
- 既有接口签名**一律不改**;`ResponseCodeEnum` **只加不改**;新码从 **20029** 起往后排。


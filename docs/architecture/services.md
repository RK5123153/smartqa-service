# 服务 · 端口 · 中间件

> 跑起来要准备什么、跑起来之后各占哪些端口、哪些东西容易踩坑。

| 想看什么 | 去哪 |
|---|---|
| 怎么部署（编排文件 / .env / 建库） | [`../../deploy/README.md`](../../deploy/README.md) |
| 架构总览 | [`README.md`](README.md) |
| 接口在哪个服务上 | [`../api/endpoints.md`](../api/endpoints.md) |

---

## 服务与端口（部署事实）

> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 从 `deploy/start-all.sh` 生成**。
> **端口的真源是启动参数**（`deploy/start-all.sh` / compose 里的 `SERVER_PORT`）；各模块 application.yml 的默认值现在与它一致 —— 两列对不上就说明有一边改了。

### 端口总表

| 服务 | 启动端口（start-all.sh） | yml 默认 | 一致? | 对外 domain |
|---|---|---|---|---|
| `smartqa-gateway` | `8080` | — | — | （不对外） |
| `smartqa-auth` | `8088` | `8088` | ✅ | `auth` |
| `smartqa-chat` | `8082` | `8082` | ✅ | `artifacts`、`automations`、`chat`、`chat-models`、`customer-services`、`manual-memories`、`mcp-chats`、`notifications`、`structured-outputs` |
| `smartqa-retrieval` | `8083` | `8083` | ✅ | （不对外） |
| `smartqa-knowledge` | `8084` | `8084` | ✅ | `files`、`folders`、`knowledge-bases`、`queues` |
| `smartqa-memory` | `8085` | `8085` | ✅ | `admins`、`api-keys`、`audit-logs`、`chats`、`members`、`organizations`、`settings`、`tenants` |
| `smartqa-catalog` | `8086` | `8086` | ✅ | `agents`、`browsers`、`engines`、`mcp-services`、`models`、`prompt-templates`、`prompts`、`skills`、`tools` |
| `smartqa-media` | `8089` | `8089` | ✅ | `audios`、`images`、`multimodal-chats`、`speeches`、`videos` |
| `smartqa-knowledge-worker` | `8087` | — | — | （不对外，消费 RocketMQ） |

**读表须知**

- `smartqa-auth` 已纳入 `start-all.sh` 与 `docker-compose.services.yml`。
- `smartqa-knowledge`（8084）与 `smartqa-knowledge-worker`（8087）是**同一个 jar 的两个角色**，端口别搞混。
- 网关自己不对外暴露 domain（它是入口），knowledge-worker 也不对外。

### 三个容易踩的坑

> 这三条都发生在**本机开发**这条路上（Windows + `start-all.sh` / `tools/qa/services.ps1`）。

#### ① `smartqa-knowledge` 和 `smartqa-knowledge-worker` 是同一个 jar 的两个角色

| 角色 | 端口 | 干什么 |
|---|---|---|
| `smartqa-knowledge`（api 角色） | 8084 | 接上传请求、落库、发 MQ 消息 |
| `smartqa-knowledge-worker` | 8087 | 消费 RocketMQ 消息做向量化（不接 HTTP 请求） |

⚠️ **yml 里只能有一个端口，所以那个端口必须是 api 角色的** ——
`smartqa-knowledge/src/main/resources/application.yml` 里是 `port: ${SERVER_PORT:8084}`、
`role: ${KNOWLEDGE_ROLE:api}`，默认值给的是 **api 角色**。
worker 的值放在**另一个 profile 文件**里：`smartqa-knowledge/src/main/resources/application-worker.yml`
（8087 / `role: worker` / 服务名 `smartqa-knowledge-worker`），
由 `KnowledgeWorkerApplication` 主类 `setAdditionalProfiles("worker")` 激活。

> 于是 **IDEA 里直接右键 Run `KnowledgeWorkerApplication` 就能起对**，不用手填启动参数；
> `deploy/start-all.sh` 仍然显式传 `--server.port=8087 --app.knowledge.role=worker`（命令行优先级更高，一样生效）。
>
> ⚠️ 服务名必须区分开：worker 若也叫 `smartqa-knowledge`，Nacos 里会有两个同名实例，
> 网关的负载均衡会把请求打到不接业务请求的 worker 上。
>
> ⚠️ 只给端口不给 role 更坑：worker 会变成「另一个 api」（有 producer 没 consumer），
> 上传的文件永远排不上队，**向量化不会完成且不报错**。

#### ② worker 必须写独立的日志文件

worker（8087）与 knowledge（8084）是**同一个 jar 的两个进程**。
**共用一个日志文件时，Windows 下第二个进程打不开（文件被占用）→ worker 静默起不来**，
表现为 `ECONNREFUSED` 且日志里什么都没有。

`deploy/start-all.sh` 写的是 `> "$LOG_DIR/knowledge-worker.log"`（独立文件）—— **别把它改回共享**。

#### ③ auth（8088）没起时，登录返回的是 503 不是 401

网关的 `/v1/auth/** → lb://smartqa-auth` 是**服务发现**路由：
auth 没注册上去 → 网关找不到实例 → **503**。
这跟「token 无效」的 401 是两回事，看到 503 先去查 auth 起没起（`deploy/logs/knowledge-worker.log` 旁边的 `auth.log`）。

`start-all.sh` 的启停与末尾自检都覆盖 8088；`docker-compose.services.yml` 里 gateway 也 `depends_on` auth。

#### 附：三种「服务莫名其妙没了」的区分

| 死法 | 日志末行 |
|---|---|
| **控制台 Ctrl+C 带走** | 裸 `^C`，**没有堆栈** |
| 崩溃（OOM / 启动失败） | 有 Java 堆栈 / `Exception` |
| 被 `Stop-Process` 杀 | **不留 `^C`**，日志直接截断 |

> 「一次 Ctrl+C 把 9 个服务一起带走」的原因是**它们共用同一个控制台**。
`tools/qa/services.ps1` 现在给每个服务写一个 launcher `.cmd`，再用
`cmd /c start "标题" "launcher"` 起 —— `start` **不带 `/b`** 才是新控制台；
带了 `/b` 还是共用当前控制台。
> ⚠️ 直接写 `cmd /c start $name $launcher` 会被 PowerShell 吃掉标题的引号，
`start` 于是把服务名当**文件名**去执行（报「找不到文件 gateway」）——
**一个都没起来，但脚本照样打印 launched，看着像成功**。
判断「真的起来了吗」只看 healthy 计数，**别信脚本自己的 launched 输出**。


## 中间件依赖

| 中间件 | 谁在用 | 存什么 |
|---|---|---|
| PostgreSQL + pgvector | 除网关外的全部 | 业务数据 + 向量表 `t_vector_store`（4 个库：`pg_chat` / `pg_catalog` / `pg_knowledge` / `pg_retrieval`） |
| Redis | 除网关外的全部 | token 吊销记录、登录失败计数、限流 |
| Cassandra | memory | 多轮对话上下文（键空间 `smartqa_ai_robot`，表 `t_ai_chat_memory`） |
| Elasticsearch | retrieval | 文档块索引 `rag_chunk`（**必须装 IK 分词插件**） |
| RocketMQ | knowledge | 知识入库的异步通道（topic `smartqa-knowledge-md-ready`） |
| Nacos | 全部 | 服务注册发现（namespace `smartqa`、group `SMARTQA_GROUP`） |
| Zipkin | 全部 | 链路追踪 |
| SearXNG | chat（可选） | 联网搜索的**降级出口** |

中间件的编排与部署见 [`../../deploy/README.md`](../../deploy/README.md)。

---

## 一眼看懂的依赖关系

```mermaid
flowchart LR
    subgraph 必需
        PG[("PostgreSQL")]
        REDIS[("Redis")]
        CASS[("Cassandra")]
        ES[("Elasticsearch")]
        MQ[["RocketMQ"]]
        NACOS[("Nacos")]
        ZIPKIN[("Zipkin")]
    end
    subgraph 可选
        SEARXNG["SearXNG"]
    end
    PG --> 业务数据
    REDIS --> 吊销/限流
    CASS --> 对话上下文
    ES --> 关键词召回
    MQ --> 入库异步
    NACOS --> 服务发现
    ZIPKIN --> 链路追踪
    SEARXNG -.降级通道.-> 联网搜索
```

**哪几个是「少了就功能不成立」的**：PostgreSQL（业务数据 + 向量）、Redis（token 吊销，吊销存储不可用直接 503）、
Cassandra（对话上下文）、Elasticsearch（关键词召回那一路）、RocketMQ（入库异步）、Nacos（服务发现）。
**Zipkin** 不影响功能，只影响排障；**SearXNG** 只在降级通道打开时用。

---

## 端口速查

| 端口 | 谁 | 对外？ |
|---|---|---|
| 8080 | 网关 | ✅ 唯一对外入口 |
| 8082 | chat | 经网关 |
| 8083 | retrieval | ❌ 只走 `/internal/retrieval/**` |
| 8084 | knowledge(api) | 经网关 |
| 8085 | memory | 经网关（`/internal/memory/**` 除外） |
| 8086 | catalog | 经网关 |
| 8087 | knowledge-worker | ❌ 不接 HTTP，只消费 MQ |
| 8088 | auth | 经网关 |
| 8089 | media | 经网关 |

中间件端口见 [`../../deploy/README.md`](../../deploy/README.md) §2。

# 软件架构

> 一个把「知识库 → 检索 → 对话 → 记忆 → 多模态」串成闭环的客服后端。
> 事件驱动：网关统一入口 + Nacos 服务发现 + RocketMQ 异步编排。

| 想看什么 | 去哪 |
|---|---|
| 一次问答内部发生了什么 | [`../business/`](../business/README.md) |
| 服务 / 端口 / 中间件 | [`services.md`](services.md) |
| 怎么把它跑起来 | [`../usage/`](../usage/README.md) |
| 接口与字段 | [`../api/`](../api/README.md) |

---

## 1. 一句话架构

前端只跟**网关**说话；网关按路径把请求转给后端服务，服务之间**不互调 HTTP**（除了知识入库那一跳），
要么查库、要么走消息队列。异步的重活（切块、向量化）交给 worker 进程，不占着 API 进程。

```mermaid
flowchart LR
    FE["前端<br/>smartqa-web"]
    GW["smartqa-gateway<br/>:8080<br/>路由 / 服务发现 / SSE 透传"]
    NACOS[("Nacos :8848<br/>服务注册发现")]

    subgraph SVC["业务服务(8 个 + 1 个 worker)"]
        AUTH["auth :8088<br/>登录 / JWT"]
        CHAT["chat :8082<br/>对话编排"]
        REQ["retrieval :8083<br/>向量·关键词召回"]
        KB["knowledge :8084<br/>上传 / 切块"]
        KBW["knowledge-worker :8087<br/>向量化"]
        MEM["memory :8085<br/>记忆"]
        CAT["catalog :8086<br/>模型目录 / 工具箱"]
        MEDIA["media :8089<br/>多模态"]
    end

    subgraph STORE["存储与中间件"]
        PG[("PostgreSQL<br/>业务库 + pgvector")]
        ES[("Elasticsearch<br/>BM25 召回")]
        REDIS[("Redis<br/>token 吊销 / 限流")]
        CASS[("Cassandra<br/>对话上下文")]
        MQ[["RocketMQ<br/>入库异步通道"]]
    end

    FE -->|"/api/**"| GW
    GW <-->|注册 / 发现| NACOS
    GW --> AUTH & CHAT & KB & MEM & CAT & MEDIA
    CHAT --> REQ
    KB -->|发消息| MQ
    MQ --> KBW
    KBW --> REQ
    REQ --> PG & ES
    CHAT --> PG & REDIS & CASS
    MEM --> PG & CASS
    AUTH --> PG & REDIS
    CAT --> PG
    MEDIA --> PG
```

> ⚠️ **服务之间不走 HTTP**（`/internal/**` 只有检索那一跳是例外，且网关一律 403）。
> 边界规则由 ArchUnit 强制，改依赖前先看 [`../development/boundaries.md`](../development/boundaries.md)。

---

## 2. 模块职责

| 模块 | 端口 | 职责 |
|---|---|---|
| `smartqa-gateway` | 8080 | **唯一对外入口**：按路径路由、服务发现、SSE 流式透传、剥 `/api` 前缀、挡 `/internal/**` |
| `smartqa-auth` | 8088 | 登录 / 当前用户 / 登出 / 改密（BCrypt + JWT HS256） |
| `smartqa-chat` | 8082 | 对话编排：advisor 链、工具调用、Rerank、SSE 输出 |
| `smartqa-retrieval` | 8083 | 检索：向量 / 关键词三路召回 + RRF 融合 + Rerank 精排（**检索侧索引的唯一写者**） |
| `smartqa-knowledge` | 8084 / worker 8087 | 知识库：文件上传 / 切块 / 向量化编排；向量化经 RocketMQ 异步执行 |
| `smartqa-memory` | 8085 | 记忆：Cassandra 上下文窗口 + PostgreSQL 完整归档 |
| `smartqa-catalog` | 8086 | 模型目录 / 智能体 / 工具箱配置 |
| `smartqa-media` | 8089 | 多模态：看图 / 文生图 / 图生视频 / TTS |
| `smartqa-common` | — | 公共层：跨服务 DTO、HTTP 客户端、`AuthContext`、日志与追踪基建 |

> ⚠️ **`smartqa-knowledge` 是同一个 jar 的两个角色**：`api` 角色接上传、落库、发消息；
> `worker` 角色消费 RocketMQ 消息做向量化。
> 两者**必须挂同一个数据卷** —— worker 是从本地磁盘读 api 传过来的文件的。

---

## 3. 几条关键设计决策

| 决策 | 为什么 |
|---|---|
| **鉴权一律强制，没有 shadow 开关** | 半吊子的鉴权比没有更危险 —— 用户以为传了 token 就安全了。回滚只能换回上一个包 |
| **身份只从 JWT 来** | 请求头 / body 里自报身份（`X-User-Id`、`operatorUserId`）一律不信 —— 那是客户端说了算 |
| **向量检索永远返回 top-k，靠距离门槛筛** | 不设门槛的话，不相关的块也会进提示词，模型拿它当依据编答案 |
| **联网搜索不支持就 400，不静默降级** | 「照常回答、只是没搜」会让用户以为搜过了。降级必须是**真搜了**（见 §4） |
| **检索侧索引的唯一写者是 retrieval** | 多写一处就会出现「库里查得到、检索查不到」的不一致 |
| **重活放 worker 进程** | 向量化要几十秒（调 embedding 接口），放在 API 进程里会占着它的线程和内存 |

---

## 4. 联网搜索的两条路

```mermaid
flowchart TD
    A["请求 networkSearch=true"] --> B{"模型/provider<br/>支持服务端搜索?"}
    B -->|是| C["厂商 web_search<br/>(MiniMax / 百炼)"]
    B -->|否| D{"SearXNG 降级通道<br/>开着吗?"}
    D -->|是| E["SearXNG 自己搜<br/>结果拼进提示词"]
    D -->|否| F["400 模型不支持联网搜索"]
    C --> G{"厂商侧调用失败?<br/>(欠费 / 限流)"}
    G -->|否| H["正常返回<br/>来源走 event: source"]
    G -->|是| I{"降级通道开着<br/>且一个字都没吐?"}
    I -->|是| E
    I -->|否| J["报错"]
    E --> K{"SearXNG 也搜不到?"}
    K -->|否| H
    K -->|是| J
```

降级通道的实现细节见 [`../api/contract.md`](../api/contract.md) 与
[`../../deploy/README.md`](../../deploy/README.md) §5.2。

---

## 5. 相关文档

| 文档 | 内容 |
|---|---|
| [`services.md`](services.md) | 服务 / 端口 / 中间件 / 运维坑 |
| [`../business/`](../business/README.md) | 四条主业务流程 |
| [`../usage/`](../usage/README.md) | 怎么跑起来、怎么调接口 |
| [`../api/paths.md`](../api/paths.md) | 路径规范与旧路径兼容映射 |
| [`../api/contract.md`](../api/contract.md) | 字段口径 / 错误码 |
| [`../api/auth.md`](../api/auth.md) | 鉴权与身份 |
| [`../development/boundaries.md`](../development/boundaries.md) | 模块之间的依赖红线 |

# 知识入库

> 上传 → 落库 → 异步向量化 → 可检索。

```mermaid
sequenceDiagram
    autonumber
    participant FE as 前端
    participant KB as knowledge(api) :8084
    participant MQ as RocketMQ
    participant W as knowledge-worker :8087
    participant R as retrieval :8083
    participant PG as PostgreSQL
    participant ES as Elasticsearch

    FE->>KB: POST /v1/files/md/upload
    KB->>KB: 落盘原文 + 落库（文件状态=已就绪）
    KB->>MQ: 发 smartqa-knowledge-md-ready(md-ready)
    KB-->>FE: 200（返回文件 id，状态=待处理）

    MQ-->>W: 消费到消息
    W->>W: 从磁盘读文件（与 api 同一个数据卷）
    W->>W: 切块（结构化切分 + 可选 token 切分）
    loop 每批 10 块
        W->>R: 写块（向量 + 索引）
        R->>PG: embedding 向量 → t_vector_store
        R->>ES: 文档块 → 索引 rag_chunk（ik_max_word 建 / ik_smart 查）
    end
    W->>PG: 更新文件状态=已向量化
```

## 关键点

| 点 | 说明 |
|---|---|
| **上传不等向量化** | 上传接口立刻返回，向量化在 worker 里慢慢跑（embedding 按量计费，别让用户干等） |
| **api 与 worker 必须共享数据卷** | worker 是从**本地磁盘**读 api 传过来的文件（`MdVectorizeService#readDocuments`）。两边文件系统不通 → 永远「文件不存在」 |
| **索引只有一个写者** | 写 PGVector 和 ES 的是 **retrieval**（`/internal/retrieval/**`，网关 403，外部调不到） |
| **ES 必须装 IK 插件** | 建索引用 `ik_max_word`、查询用 `ik_smart`；没装插件建索引直接失败 |
| **幂等靠状态机** | 同一个文件可能被重复投递；领任务时把状态从「待处理」改成「向量化中」，改成功的人才处理 |
| **兜底轮询不是常规通路** | `app.customer-service.vectorize.poll-interval-ms`（默认 60 秒）是 MQ 失灵时的备用通路，间隔故意放得很长，免得它抢在 worker 前面把活领走 |

## 排查

| 现象 | 查什么 |
|---|---|
| 文件传上去了但检索不到 | worker 日志有没有「文件不存在」→ 卷没挂对；ES 里有没有 `rag_chunk` 的新块 |
| 一直停在「待处理」 | MQ 通了没（`mqadmin topicList`）、worker 起了没（8087） |
| 建索引报 `analyzer [ik_max_word] not found` | ES 没装 IK 插件 → `es-plugin-init` 那个一次性容器 |
| 报 `Main Dict not found` | 插件的词典文件没拷进插件目录（只拷 jar 不够） |

## 相关

- 检索侧怎么用这些块：[`retrieval-qa.md`](retrieval-qa.md)
- 表结构：`deploy/db/30_knowledge_folder.sql`（其余知识库表见 `deploy/db/README.md`）
- 端点清单：[`../api/endpoints.md`](../api/endpoints.md)

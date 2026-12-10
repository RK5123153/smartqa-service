# 检索问答

> 三路召回 → RRF 融合 → Rerank 精排 → 流式作答。

```mermaid
flowchart TD
    A["POST /v1/chat/completions<br/>{message, chatId?, model?, networkSearch?, tools?}"] --> B["网关：路由 + 剥 /api 前缀"]
    B --> C["chat：读历史（Cassandra 滑动窗口）"]
    C --> D["路由到模型（provider + 模型 ID）"]
    D --> E["组装提示词<br/>[系统提示词] + [历史] + [本轮提问] + [工具]"]
    E --> F{"客户问答?<br/>(带知识库 ID)"}
    F -->|是| G["retrieval 检索"]
    F -->|否| H["advisor 链"]
    G --> G1["向量召回（PGVector / HNSW）"]
    G --> G2["关键词召回（PostgreSQL 全文）"]
    G --> G3["BM25 召回（Elasticsearch）"]
    G1 & G2 & G3 --> I["RRF 融合（各路取深 20 条）"]
    I --> J["Rerank 精排（百炼 qwen3-rerank，候选 5 → 留 3）"]
    J --> K["拼进本轮提问 + 通知前端 event: knowledge"]
    K --> H
    H --> L["模型流式输出"]
    L --> M["SSE 转发（event: message / thinking / source）"]
    M --> N["写记忆（Cassandra）+ 归档（PostgreSQL）"]
```

## 三路召回为什么要三路

| 路 | 擅长 | 短板 |
|---|---|---|
| 向量（PGVector） | 语义相近的问法 | 型号 / 错误码这类「一个字都不能差」的查询不行 |
| 关键词（PostgreSQL 全文） | 字面精确匹配 | 同义不同字就不行 |
| BM25（Elasticsearch） | 字面 + 词频（README 那种） | 换个说法就不行 |

三路结果用 **RRF**（Reciprocal Rank Fusion，`rrf-k=60`）融合 —— 只看名次、不看分数，
所以不同路的分数不可比的问题就绕开了。融合后再过一遍 **Rerank**（Cross-Encoder 看正文判断相关性），
最后取 top-3 进提示词。

## 门槛（都是防止「不相关也硬凑」）

- **绝对门槛**：余弦距离 > `max-distance`（默认 0.4）直接丢
- **相对门槛**：比「这次最好的那条」差 `distance-margin`（默认 0.12）以上的一律丢
- **同节去重**：同一小节最多留 `max-chunks-per-section`（默认 2）块

> ⚠️ 阈值**跟着 embedding 模型走**。换模型（百炼 text-embedding-v3 1024 维 ↔ MiniMax embo-01 1536 维）
> 就得重量一遍，别照抄。

## SSE 事件

| event | 什么时候发 |
|---|---|
| `message` | 正文分片 |
| `thinking` | 思考链分片（前端不监听就忽略） |
| `source` | 联网搜索的来源 |
| `knowledge` | 知识库命中的条目 |
| `retry` | 厂商挂起了这一轮，自动重试 |
| `error` | 出错 |

## 联网搜索

首选是**厂商服务端搜索**（MiniMax / 百炼）；走不通时降级到 SearXNG。
判定流程见 [`../architecture/README.md`](../architecture/README.md) §4。

## 相关

- 块从哪来：[`knowledge-ingest.md`](knowledge-ingest.md)
- 记忆怎么存：[`memory.md`](memory.md)
- 端点与字段：[`../api/endpoints.md`](../api/endpoints.md)

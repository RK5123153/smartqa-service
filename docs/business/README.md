# 业务流程

> 四条主流程，一流程一篇。架构全景见 [`../architecture/`](../architecture/README.md)。

| 流程 | 文档 | 关键点 |
|---|---|---|
| 知识入库（上传 → 向量化 → 可检索） | [`knowledge-ingest.md`](knowledge-ingest.md) | 上传不等向量化；api 与 worker 共享数据卷；索引只有 retrieval 写 |
| 检索问答（三路召回 → 融合 → 重排 → 作答） | [`retrieval-qa.md`](retrieval-qa.md) | 三路召回各管一段；RRF 只看名次；门槛跟着 embedding 模型走 |
| 登录鉴权（登录 → JWT → 身份） | [`auth-flow.md`](auth-flow.md) | 身份只从 JWT 来；auth 没起是 503 不是 401 |
| 记忆归档（上下文窗口 + 全量归档） | [`memory.md`](memory.md) | Cassandra 只留最近 50 条；思考链不进上下文 |

## 概览

```mermaid
flowchart LR
    subgraph 入库
        A["上传文件"] --> B["knowledge 落盘落库"] --> C["发 RocketMQ 消息"]
        C --> D["worker 消费"] --> E["切块 + 向量化"] --> F["retrieval 写入<br/>PGVector + ES"]
    end
    subgraph 问答
        G["提问"] --> H["读记忆<br/>Cassandra"]
        H --> I["检索<br/>向量 / 关键词 / BM25"]
        I --> J["RRF 融合 + Rerank"]
        J --> K["拼提示词"]
        K --> L["模型流式作答"]
        L --> M["写记忆 + 归档"]
    end
    F -.可检索.-> I
    E -.可检索.-> I
```

## 全局约定

| 约定 | 说明 |
|---|---|
| **只有网关对外** | 所有外部请求先进网关（`/api` 前缀由网关剥） |
| **服务之间不走 HTTP** | 唯一的例外是知识入库那一跳（worker → retrieval 的 `/internal/retrieval/**`），且网关对它一律 403 |
| **鉴权一律强制** | 没有「观察模式」；无有效 token 一律 401 |
| **失败要明说** | 「搜过了但没搜到」「没搜过」是两回事，不能混 |

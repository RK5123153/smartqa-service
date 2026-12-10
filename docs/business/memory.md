# 记忆归档

> 对话上下文（滑动窗口）+ 全量归档。

```mermaid
flowchart LR
    subgraph 写入
        A["一轮问答结束"] --> B["Cassandra<br/>t_ai_chat_memory<br/>滑动窗口 50 条"]
        A --> C["PostgreSQL<br/>完整正文 + 思考链"]
    end
    subgraph 读取
        D["下一轮请求"] --> E["读 Cassandra<br/>（最近 50 条 ≈ 25 轮）"]
    end
    B --> E
```

| 点 | 说明 |
|---|---|
| 滑动窗口 | `app.chat-memory.max-messages=50`（用户 + 助手算 2 条 ≈ 25 轮），超出的老消息淘汰 |
| 思考链不写进上下文 | 只写「用户提问 + 助手正文」；思考链单独存 PostgreSQL，供前端刷新页面回看 |
| 归档是全量 | Cassandra 只留最近的；完整历史在 PostgreSQL |
| 旧版文件记忆 | `app.chat-memory.storage-path` 只是**一次性迁移**的数据源（`POST /admin/chats/migrate-from-files`），新数据不再落文件 |

## 为什么上下文与归档分两个地方

- **Cassandra**：按「会话 + 时间」写入，读的时候只取最近 N 条 —— 写入是**每轮一次**，读也是**每轮一次**，
  访问模式极其规律，适合列式存储；而且聊天上下文天然会淘汰旧数据，TTL 回收正合适。
- **PostgreSQL**：完整正文 + 思考链，**只写不读**（除了人工回看）—— 用关系库存最省事，
  前端「刷新页面回看当时的思考过程」直接查它。

## 排查

| 现象 | 查什么 |
|---|---|
| 上下文丢了 | Cassandra 的 `t_ai_chat_memory` 有没有行；键空间是不是 `smartqa_ai_robot` |
| 服务重启后上下文没了 | 正常 —— Cassandra 里就有，重启不影响；只有「归档」能跨会话回看 |
| 思考链在归档里看不到 | 归档表里的思考链列；确认不是「只有正文被写进去」 |

## 相关

- 问答流程里的位置：[`retrieval-qa.md`](retrieval-qa.md)
- Cassandra 键空间与表结构：`application-common.yml` → `spring.ai.chat.memory.repository.cassandra`

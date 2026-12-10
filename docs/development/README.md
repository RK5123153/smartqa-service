# 开发约定

> 改代码前扫一眼这里。**违反了不会立刻报错，但评审会被打回 / 测试会红。**

| 文档 | 管什么 |
|---|---|
| [`code-style.md`](code-style.md) | 代码风格硬规则：分层骨架、分页、SQL 写法、异常、时间字段 |
| [`database.md`](database.md) | 数据库约定：5 个 PG 库的拓扑、建表 SQL 模板、DO 模板、DDL 怎么落库 |
| [`boundaries.md`](boundaries.md) | 架构边界：模块之间**不许**互相依赖（ArchUnit 强制，破了 `mvn test` 直接红） |

## 三条最容易写错的

1. **数据库是 PostgreSQL，不是 MySQL** —— DDL 用 PG 语法（`bigserial` / `timestamptz` / `boolean` / `jsonb`），
   **不要** `AUTO_INCREMENT`、`ENGINE=InnoDB`、`COMMENT '…'` 内联注释。
2. **Java 侧时间字段用 `Instant`，不是 `LocalDateTime`** —— 列是 `timestamptz`，
   pgjdbc 拒绝转 `LocalDateTime`。
3. **没有分页插件** —— 项目没装 MyBatis-Plus 的 `PaginationInnerInterceptor`，
   手写 `LIMIT #{limit} OFFSET #{offset}`。

## 加一个端点之前

- 路径前缀**不许自创** —— 看 [`../api/paths.md`](../api/paths.md) §1 的规范与 §2 的现状表
- 字段命名、错误码段位 —— [`../api/contract.md`](../api/contract.md)
- 身份从哪来 —— [`../api/auth.md`](../api/auth.md)
- 改完记得重生成接口文档（见 [`../README.md`](../README.md) 末尾）

# smartqa-service

> **AI 智能客服微服务平台** —— 事件驱动架构：网关统一入口 + Nacos 服务发现 + RocketMQ 异步编排。
> 8 个业务服务 + 1 个异步 worker，Spring Boot 4 / Java 21 / Spring AI 2.0。

一个把「知识库 → 检索 → 对话 → 记忆 → 多模态」串成闭环的客服后端：
文档进来自动切块向量化，提问时三路召回 + RRF 融合 + Rerank 精排，答案经 advisor 链
挂工具、流式吐字，会话上下文落 Cassandra 做滚动窗口、全量归档落 PostgreSQL。

---

## 模块

| 模块 | 端口 | 职责 |
|---|---|---|
| `smartqa-gateway` | 8080 | **唯一对外入口**：路由 + 服务发现 + SSE 流式透传 + 剥 `/api` 前缀 + 旧路径别名 |
| `smartqa-auth` | 8088 | 登录 / 当前用户 / 登出 / 改密（BCrypt + JWT HS256），身份上下文在 `smartqa-common` |
| `smartqa-chat` | 8082 | 对话编排：advisor 链、工具调用、SSE 输出 |
| `smartqa-retrieval` | 8083 | 检索：向量 / 关键词三路召回 + RRF 融合 + Rerank 精排（检索侧索引的唯一写者） |
| `smartqa-knowledge` | 8084 / worker 8087 | 知识库：文件上传 / 切块 / 向量化编排，向量化经 RocketMQ 异步执行 |
| `smartqa-memory` | 8085 | 记忆：Cassandra 上下文窗口 + PostgreSQL 完整归档 |
| `smartqa-catalog` | 8086 | 模型目录 / 智能体 / 工具箱配置 |
| `smartqa-media` | 8089 | 多模态：看图 / 文生图 / 图生视频 / TTS |
| `smartqa-common` | — | 公共层：跨服务 DTO、HTTP 客户端、`AuthContext`、日志与追踪基建 |
| `smartqa-integration-tests` | — | 跨服务架构约束测试（ArchUnit）+ 集成测试 |

## 技术栈

Java 21 · Spring Boot 4.1.1 · Spring Cloud 2025.1.5 · Spring Cloud Alibaba 2025.1.0.0（Nacos）·
Spring AI 2.0.1 · MyBatis-Plus 3.5.16 · PostgreSQL · Redis · Cassandra · RocketMQ 5.3.2 ·
Zipkin · DashScope（百炼）

## 目录结构

```
smartqa-service/
├── README.md                    ← 本文件：项目介绍
├── docs/                        ← 项目文档
│   └── api/                     ← 接口 / 契约文档（前后端都看这里）
├── deploy/                      ← 部署相关
│   ├── db/                      ← DDL：库结构的唯一真相
│   ├── start-all.sh             ← 本机一键启停 9 个 JVM
│   └── docker-compose.services.yml
├── tools/
│   ├── qa/                      ← 验证工具：端点快照 / 报告 / CORS 探测
│   └── docgen/                  ← 文档生成与校验脚本
└── smartqa-*/                   ← 10 个 Maven 模块
```

## 快速开始

```bash
# 1. 打全量包（各模块产出 *-exec.jar）
mvn -DskipTests install

# 2. 建库 —— 项目没有 Flyway/Liquibase，DDL 必须手工执行
#    怎么连库、怎么验表见 deploy/db/README.md

# 3. 起服务（本机开发用，日志落在 deploy/logs/）
bash deploy/start-all.sh
bash deploy/start-all.sh stop      # 全停
```

网关入口：**http://127.0.0.1:8080**（带不带 `/api` 前缀都能通）。
密钥（`SMARTQA_AUTH_JWT_SECRET`）由调用方注入，仓库里不放值。

## 文档索引

| 想看什么 | 去哪 |
|---|---|
| 接口清单（前端接入用） | [`docs/api/BACKFILL-API.md`](docs/api/BACKFILL-API.md) |
| 路径规范 + 全量 old→new 映射 | [`docs/api/API-UNIFICATION.md`](docs/api/API-UNIFICATION.md) |
| 完整契约（字段 / 错误码 / 表结构） | [`docs/api/BACKFILL-CONTRACT.md`](docs/api/BACKFILL-CONTRACT.md) |
| 鉴权接线配方 | [`docs/api/AUTH-WIRING-GUIDE.md`](docs/api/AUTH-WIRING-GUIDE.md) |
| 建库（DDL / 连库 / 验表） | [`deploy/db/README.md`](deploy/db/README.md) |
| 容器编排 | [`deploy/docker-compose.services.yml`](deploy/docker-compose.services.yml) |

`docs/api/` 下以 `_` 开头的两份（`_api-vo-dict.md`、`_controller-inventory.md`）是**脚本生成物**，
改代码后用 `tools/docgen/` 里的脚本重跑，不要手改。

# docs/ —— 项目文档

> 按「**你是谁、现在要干什么**」组织。挑一份读就行，不用通读。

## 文档地图

### 了解项目

| 文档 | 内容 |
|---|---|
| [`architecture/README.md`](architecture/README.md) | 软件架构：模块划分、依赖边界、关键设计决策（带架构图） |
| [`architecture/services.md`](architecture/services.md) | 服务 / 端口 / 中间件 / 运维坑 |
| [`business/`](business/README.md) | 业务流程：知识入库 / 检索问答 / 登录鉴权 / 记忆归档（一流程一篇，带流程图） |

### 用起来

| 文档 | 内容 |
|---|---|
| [`usage/README.md`](usage/README.md) | 用法索引 |
| [`usage/getting-started.md`](usage/getting-started.md) | 环境要求、密钥怎么配、打包、建库、起服务 |
| [`usage/calling-api.md`](usage/calling-api.md) | 怎么调接口（登录 / SSE / 在线文档 / 工具开关） |
| [`usage/troubleshooting.md`](usage/troubleshooting.md) | 常见问题速查 |
| [`usage/container-middleware.md`](usage/container-middleware.md) | 中间件容器编排：逐服务说明、每个配置项为什么这么设、启动与验证 |
| [`../deploy/README.md`](../deploy/README.md) | 虚拟机部署：中间件编排、建库、验证、故障排查 |

### 接口文档

见 [`api/README.md`](api/README.md)。

### 改代码

见 [`development/README.md`](development/README.md)。

---

## 约定

| 位置 | 放什么 | 不放什么 |
|---|---|---|
| `docs/`（顶层） | 项目介绍类文档：架构、流程、上手指南 | 接口契约、部署脚本、可执行脚本 |
| `docs/architecture/` | 架构与运行形态 | 部署步骤 |
| `docs/business/` | 一条流程一篇 | 接口字段 |
| `docs/usage/` | 怎么用、怎么调、怎么排查 | 接口清单 |
| `docs/api/` | 接口 / 契约类文档：端点清单、路径规范、字段口径、鉴权 | 部署产物 |
| `docs/development/` | 改代码的约定：代码风格、数据库约定、架构边界 | 部署产物 |
| `deploy/` | 部署相关：DDL、启停脚本、容器编排 | 项目介绍 |
| `tools/` | 可执行脚本：验证工具、文档生成与校验 | 文档正文 |

⚠️ **判断依据是「这份东西是给人读的说明，还是机器读/跑的东西」**：
说明 → `docs/`；接口契约 → `docs/api/`；脚本 → `tools/`；部署产物 → `deploy/`。

---

## 生成物不要手改

`api/endpoints.md` 由 `tools/docgen/_gen_api_doc.py` 从源码生成，
`api/paths.md` 的 §2 与 `architecture/services.md` 的「服务与端口」由
`tools/docgen/_gen_unification_tables.py` 生成。

改完源码后重跑：

```bash
python tools/docgen/_scan_ctrl.py              # 扫 Controller → tools/docgen/_controller-inventory.md
python tools/docgen/_gen_api_doc.py            # 源码 → api/endpoints.md
python tools/docgen/_gen_unification_tables.py # 源码 + 网关 yml → api/paths.md / architecture/services.md
```

改完可以跑校验脚本确认「文档 == 真源」：

```bash
python tools/docgen/_verify_doc_consistency.py
python tools/docgen/_verify_gateway_routes.py
```

# docs/ —— 项目文档

## 目录约定

| 位置 | 放什么 | 不放什么 |
|---|---|---|
| `docs/`（顶层） | 项目介绍类文档：架构说明、模块职责、上手指南 | 接口清单、DDL、部署脚本、可执行脚本 |
| `docs/api/` | 接口 / 契约类文档：端点清单、字段契约、错误码、路径规范 | 部署产物 |
| `deploy/` | 部署相关：DDL、启停脚本、容器编排 | 项目介绍 |
| `tools/` | 可执行脚本：验证工具（`qa/`）、文档生成与校验（`docgen/`） | 文档正文 |

⚠️ **判断依据是「这份东西是给人读的说明，还是机器读/跑的东西」**：
说明 → `docs/`；接口契约 → `docs/api/`；脚本 → `tools/`；部署产物 → `deploy/`。

## 当前内容

`docs/api/` 下 7 份手写文档 + 2 份脚本生成物：

| 文件 | 内容 |
|---|---|
| [`api/BACKFILL-API.md`](api/BACKFILL-API.md) | 后端接口清单（给前端）—— 机械部分由脚本生成 |
| [`api/BACKFILL-CONTRACT.md`](api/BACKFILL-CONTRACT.md) | 完整契约：字段 / 错误码段 / 包路径 / 表结构（唯一真相） |
| [`api/API-UNIFICATION.md`](api/API-UNIFICATION.md) | 路径统一规范 + 47 个 Controller 的 old→new 映射表 |
| [`api/AUTH-WIRING-GUIDE.md`](api/AUTH-WIRING-GUIDE.md) | 各模块身份接线配方 |
| [`api/BACKFILL-CODE-RULES.md`](api/BACKFILL-CODE-RULES.md) | 新增后端能力的代码约定（硬规则） |
| [`api/BACKFILL-DB-CONVENTIONS.md`](api/BACKFILL-DB-CONVENTIONS.md) | 建表 SQL 模板 / DO 模板 / DDL 怎么真正跑上去 |
| [`api/BACKFILL-CONSTRAINT-ADDENDUM.md`](api/BACKFILL-CONSTRAINT-ADDENDUM.md) | 契约冻结前的边界约束（ArchUnit 规则原文 / 包结构现状） |
| `api/_api-vo-dict.md` | **生成物** —— 请求 / 响应字段速查（VO 字典） |
| `api/_controller-inventory.md` | **生成物** —— Controller 全量清单与逐端点明细 |

## 生成物不要手改

以 `_` 开头的两份由 `tools/docgen/` 的脚本产出，改完源码后重跑：

```bash
python tools/docgen/_scan_ctrl.py            # 源码 → _controller-inventory.md
python tools/docgen/_gen_api_doc.py          # 源码 → BACKFILL-API.md（机械部分）
python tools/docgen/_gen_unification_tables.py   # → API-UNIFICATION.md §3 / §10 / §12
```

改完可以跑两个校验脚本确认「文档 == 真源」：

```bash
python tools/docgen/_verify_doc_consistency.py
python tools/docgen/_verify_gateway_routes.py
```

# 接口文档

> **在线查**（推荐）：服务起来后开 http://127.0.0.1:8080/scalar（Scalar UI）或
> `/v3/api-docs`（OpenAPI JSON）—— 那是**跟着代码走**的，永远不会过期。
> 这几份是**离线速查**，适合不想起服务的时候翻。

| 文档 | 内容 | 谁维护 |
|---|---|---|
| [`endpoints.md`](endpoints.md) | **端点全量清单**：每个端点的路径、方法、入参、返回、VO 字段字典 | 脚本生成，勿手改 |
| [`paths.md`](paths.md) | **路径规范** + 旧路径→新路径映射 + 别名下线条件 | 规范手写，§2 生成 |
| [`contract.md`](contract.md) | **字段口径**（信封/分页/命名）、网关路由、**错误码**（段位 + 全表）、给前端的对照说明 | 手写 |
| [`auth.md`](auth.md) | **鉴权与身份**：token 怎么拿、哪些端点要登录、身份怎么取、逐模块接线配方 | 手写 |

---

## 先看这三条

1. **统一信封**：`{"success":true,"message":null,"errorCode":null,"data":…}`；
   分页信息（`total` / `size` / `current` / `pages`）在**信封顶层**，不在 `data` 里。
2. **路径**：规范是 `/v1/**`；前端习惯带 `/api` 前缀，**网关两条都吃**（`/api/v1/xxx` 与 `/v1/xxx` 等价）。
3. **鉴权**：除 `permit-paths` 外一律要 `Authorization: Bearer <token>`，无 token → 401。

## 端点速查

- 全部端点：**[`endpoints.md`](endpoints.md)**
- 错误码（谁归谁 + 每个码的含义）：**[`contract.md`](contract.md) §3**

## 老路径怎么办

`/v2/ai/**`、`/customer-service/**`、`/admin/**` 这些**老路径还在**（网关的 `legacy-*` 别名路由），
但**只保证兼容、不保证长期可用**。新代码一律用 `/v1/**`。
什么时候能删、怎么判断，见 [`paths.md`](paths.md) §2 / §3。

## 生成与校验

```bash
python tools/docgen/_scan_ctrl.py              # 扫 Controller
python tools/docgen/_gen_api_doc.py            # → endpoints.md
python tools/docgen/_gen_unification_tables.py # → paths.md / architecture/services.md
python tools/docgen/_verify_doc_consistency.py # 校验 paths.md 的别名表 == 网关 yml
python tools/docgen/_verify_gateway_routes.py  # 校验网关路由 == 文档
```

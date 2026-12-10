# 调接口

## 1. 入口

**只有网关对外**：`http://<host>:8080`。带不带 `/api` 前缀都能通（网关自己剥）。

```
/api/v1/chat/completions   ==   /v1/chat/completions
```

---

## 2. 登录拿 token

```bash
curl -X POST http://127.0.0.1:8080/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"<用户名>","password":"<密码>"}'
```

返回 `{"success":true,"data":{"token":"...","tokenType":"Bearer","expiresAt":"...","mustChangePassword":false}}`。

> ⚠️ `mustChangePassword=true` 就得**先改密**（`POST /v1/auth/password`）——
> 初始密码没改时只放行改密 / 查自己 / 登出，别的端点全被拦。

---

## 3. 带 token 提问（SSE）

```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"<用户名>","password":"<密码>"}' \
  | python -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")

curl -N -X POST http://127.0.0.1:8080/v1/chat/completions \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"message":"你好"}'
```

### SSE 事件类型

| event | 什么时候发 | 载荷 |
|---|---|---|
| `message` | 正文分片 | `{"v":"分片原文"}` |
| `thinking` | 思考链分片（前端不监听就忽略） | `{"v":"思考链原文"}` |
| `source` | 联网搜索的来源 | `[{"title":"…","url":"…"}]` |
| `knowledge` | 知识库命中的条目 | 数组 |
| `retry` | 厂商挂起了这一轮，自动重试 | `{"v":"提示文案"}` |
| `error` | 出错 | `{"v":"原因"}` |

### 常用请求字段

| 字段 | 说明 |
|---|---|
| `message` | 本轮提问 |
| `chatId` | 会话 id（不传就按用户派生一个稳定的） |
| `model` | 模型别名或完整 ID（不传走默认 provider 的默认模型） |
| `networkSearch` | 是否联网搜索 |
| `tools` | 要开的工具（也可用 URL 参数 `?tools=`） |
| `agentId` | 用哪个智能体的配置 |
| `temperature` | 采样温度（不传用默认） |

---

## 4. 在线查接口

服务起来后，本机打开：

- **Scalar UI**：http://127.0.0.1:8080/scalar
- **OpenAPI JSON**：http://127.0.0.1:8080/v3/api-docs

> ⚠️ 这两个默认**关着**（`springdoc.api-docs.enabled=false`），开发时在 `application-local.yml` 里打开。
> 生产别开 —— `/v3/api-docs` 会完整暴露接口清单、参数名、内部路径，本身就是一份攻击面地图。

离线查：[`../api/endpoints.md`](../api/endpoints.md)（脚本从源码生成）。

---

## 5. 工具开关

`GET /v1/chat/tools` 返回当前可用的工具（前端做工具开关用）。

请求时 `?tools=` 可以点名要哪些：

| 写法 | 含义 |
|---|---|
| 不传 | 用配置的默认工具集（`app.tools.default-tools`） |
| `?tools=weather,searxng` | 只要这两个 |
| `?tools=all` | 全开 |
| `?tools=none` | 全关 |

---

## 6. 常用命令

```bash
# 端点快照（回归基准：对全部 Controller 端点发一遍请求，记录状态与信封形状）
node tools/qa/snapshot.mjs --base http://127.0.0.1:8080 --out snapshot.json --label "本轮"

# 文档与源码一致性校验（不碰服务）
python tools/docgen/_verify_doc_consistency.py
python tools/docgen/_verify_gateway_routes.py

# 改完代码后重生成接口清单
python tools/docgen/_scan_ctrl.py
python tools/docgen/_gen_api_doc.py
python tools/docgen/_gen_unification_tables.py
```

---

## 相关

- 端点与字段：[`../api/endpoints.md`](../api/endpoints.md)
- 路径规范与旧路径：[`../api/paths.md`](../api/paths.md)
- 鉴权细则：[`../api/auth.md`](../api/auth.md)

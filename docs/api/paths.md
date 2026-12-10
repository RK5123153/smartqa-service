# API 路径规范与兼容映射

> **本文件是「接口路径」的唯一真相。** 前端按 `/v1/**` 调,老调用方按 §2 的映射过渡。

| 想看什么 | 去哪 |
|---|---|
| 端点有哪些、每个端点的请求/响应字段 | [`endpoints.md`](endpoints.md)（脚本生成） |
| 字段口径 / 错误码全表 | [`contract.md`](contract.md) |
| 身份从哪来、哪些端点要登录 | [`auth.md`](auth.md) |
| 在线查接口（OpenAPI / Scalar） | [`README.md`](README.md) |

**范围**：smartqa-service 全部 **47 个 Controller**。
**不改**：HTTP 动词语义、请求体 / 响应体字段、错误码、`/internal/**`。

---

## 1. 统一路径规范



### 1.1 形式

```
对外：  /v1/<domain>/<action>[/<sub>...]
内部：  /internal/<service>/<action>      ← 当前不动
```

### 1.2 规则

| # | 规则 | 说明 |
|---|---|---|
| **R1** | 对外一律 `/v1/` 开头 | 只有 `/v1` 这一个版本。**当前不做 v2 的预留** —— 真要出 v2 时再开。 |
| **R2** | `<domain>` 用**小写复数名词**，多词用**连字符** | `agents` / `organizations` / `api-keys` / `audit-logs` / `prompt-templates` / `mcp-services` / `multimodal-chats`。**不用下划线、不用驼峰、不用单数**（`settings` 本身是复数形态，保留）。 |
| **R3** | `<domain>` 是**资源集合**，不是服务名、不是功能名 | 反例：`/v1/toolbox/tools`（`toolbox` 是功能分组不是资源）→ 正解 `/v1/tools`；`/v1/customer-service/knowledge-base/list` → `/v1/knowledge-bases/list`。 |
| **R4** | `<action>` 段**原样保留**现有的动作语义（`list` / `detail` / `create` / `update` / `delete` / `toggle` / …） | **当前不改 HTTP 动词语义**：`POST /v13/agent/list` 变成 `POST /v1/agents/list`，不是 `GET /v1/agents`。**不新造动词**、**不把 POST 改 GET**。 |
| **R5** | **旧前缀整体替换为新 domain，其余路径段一字不改** | 唯一例外见 R6。这条规则是**故意选机械方案**的：一个旧端点 → 一个新端点，一一对应，模块负责人可以逐条自查，网关别名可以机械生成，**不可能意外把两个端点合并成一个**。 |
| **R6** | 若旧路径里某一段与 `<domain>` 是**同一个词**（单复数差异算同一个词），**删掉这一段** | 避免自重复：`/customer-service/knowledge-base/list` → domain `knowledge-bases`，`knowledge-base` 段删掉 → `/v1/knowledge-bases/list`；`/v10/ai/image/{name}` → `/v1/images/{name}`（不写成 `/v1/images/image/{name}`）。**只有这一种情况允许删段。** |
| **R7** | **不做跨端点的合并或拆分** | 一个旧端点 → 一个新端点。例外只有 1 处（`AiCustomerServiceController`，见 §2.4），且已在表里逐条列出。 |
| **R8** | `/internal/**` **完全不变** | 服务间调用接口，网关继续 403 拦截。 |
| **R9** | `<domain>` 之后可以有任意多层子路径 | 例：`/v1/engines/vector-store/list`、`/v1/engines/sandbox/config/inventory`、`/v1/automations/grant/create`。 |

### 1.3 明确不做的事（当前）

- **不改 HTTP 动词**：`POST /v1/agents/list` 仍然是 POST（不是 RESTful 的 `GET /v1/agents`）。
- **不改请求体 / 响应体**：字段名、嵌套结构、信封形状全部不动。
- **不改错误码**：见 §6。
- **不删任何端点**：死端点只做**盘点标注**，删除另立任务。
- **不改 `/internal/**`**。

### 1.4 遗留的不优雅（下轮可瘦身，不在当前范围）

机械方案会留下几个自重复的路径，**当前故意不改**，避免把「路径统一」和「动作名重构」两件事混在一起：

| 新路径 | 为什么不优雅 | 下轮可改成 |
|---|---|---|
| `/v1/prompt-templates/template`、`/v1/prompt-templates/templates` | `template` / `templates` 与 domain `prompt-templates` **不是同一个词**（R6 判定不成立），所以两个都保留了 —— 语义上也对：一个是「取单个模板」一个是「取模板列表」 | 保持，或改成 `/v1/prompt-templates` + `/v1/prompt-templates/list` |
| `/v1/customer-services/chat` | `customer-services` 是服务名不是资源（R3 的反例），但机械替换的结果 | 拆到 `/v1/customer-chats/ask` 之类 |
| `/v1/files/md/upload` | `md` 是格式不是资源 | `/v1/files/upload?format=md` 或独立 domain |
| `/v1/admins/chats` | `admins` 语义弱 | `/v1/chat-memories` 之类 |

> ⚠️ **`/v3/ai/prompt` 已按 R6 删段**（`prompt` 与 domain `prompts` 只差单复数，算同词）→
> `GET /v1/prompts`。和 `ModelCatalogController` 的 `/v13/models → /v1/models` 同一个道理。
> **网关别名因此要分两条**：`/v3/ai/prompt`（精确，→ `/v1/prompts`）必须排在
> `/v3/ai/**`（→ `/v1/prompts/**`）前面。

---

## 2. 旧路径 → 新路径映射（**仅在别名存续期间有效**）

> ⚠️ **本节是派生数据，由 `tools/docgen/_gen_unification_tables.py` 生成，不要手改。**
> 重新生成：`python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py`
>
> 路径统一**已经落地**，源码里现在只有 `/v1/**` 和 `/internal/**`；
> 这张表回答的是「**旧调用方现在打到哪**」。别名下线之后，整张表都可以删。
> 「现在有哪些端点」见 [`endpoints.md`](endpoints.md)。

| 项 | 数量 |
|---|---|
| Controller 类 | **41** |
| 方法级端点 | **238**（对外 **231** + 内部 **7**） |
| 网关路由 | **51** 条（6 条业务 + 2 条 403 拦截 + 43 条旧路径别名） |

| # | 旧路径 | → | 新路径 | 服务 | 网关 route id |
|---|---|---|---|---|---|
| 1 | `/chat/completion` | → | `/v1/chat/completions` | chat | `legacy-chat-completion` |
| 2 | `/chat/**` | → | `/v1/chats/**` | memory | `legacy-chat` |
| 3 | `/customer-service/chat / /customer-service/md/search` | → | `/v1/customer-services/**` | chat | `legacy-cs-chat` |
| 4 | `/customer-service/knowledge-base/**` | → | `/v1/knowledge-bases/**` | knowledge | `legacy-cs-knowledge-base` |
| 5 | `/customer-service/md/upload` | → | `/v1/files/md/upload` | knowledge | `legacy-cs-md-upload` |
| 6 | `/customer-service/file/**` | → | `/v1/files/**` | knowledge | `legacy-cs-file` |
| 7 | `/customer-service/folder/**` | → | `/v1/folders/**` | knowledge | `legacy-cs-folder` |
| 8 | `/customer-service/runtime/queue/**` | → | `/v1/queues/**` | knowledge | `legacy-cs-runtime-queue` |
| 9 | `/customer-service/runtime/task/**` | → | `/v1/queues/task/**` | knowledge | `legacy-cs-runtime-task` |
| 10 | `/v13/models` | → | `/v1/models` | catalog | `legacy-v13-models-root` |
| 11 | `/v13/models/**` | → | `/v1/models/**` | catalog | `legacy-v13-models` |
| 12 | `/v13/agent/**` | → | `/v1/agents/**` | catalog | `legacy-v13-agent` |
| 13 | `/v13/engine/**` | → | `/v1/engines/**` | catalog | `legacy-v13-engine` |
| 14 | `/v13/toolbox/tools/**` | → | `/v1/tools/**` | catalog | `legacy-v13-toolbox-tools` |
| 15 | `/v13/toolbox/mcp-service/**` | → | `/v1/mcp-services/**` | catalog | `legacy-v13-toolbox-mcp-service` |
| 16 | `/v13/toolbox/skill/**` | → | `/v1/skills/**` | catalog | `legacy-v13-toolbox-skill` |
| 17 | `/v13/toolbox/browser/**` | → | `/v1/browsers/**` | catalog | `legacy-v13-toolbox-browser` |
| 18 | `/v13/artifact/**` | → | `/v1/artifacts/**` | chat | `legacy-v13-artifact` |
| 19 | `/v13/automation/**` | → | `/v1/automations/**` | chat | `legacy-v13-automation` |
| 20 | `/v13/notification/**` | → | `/v1/notifications/**` | chat | `legacy-v13-notification` |
| 21 | `/v13/org/**` | → | `/v1/organizations/**` | memory | `legacy-v13-org` |
| 22 | `/v13/member/**` | → | `/v1/members/**` | memory | `legacy-v13-member` |
| 23 | `/v13/tenant/**` | → | `/v1/tenants/**` | memory | `legacy-v13-tenant` |
| 24 | `/v13/audit/**` | → | `/v1/audit-logs/**` | memory | `legacy-v13-audit` |
| 25 | `/v13/apikey/**` | → | `/v1/api-keys/**` | memory | `legacy-v13-apikey` |
| 26 | `/v13/settings` | → | `/v1/settings` | memory | `legacy-v13-settings-root` |
| 27 | `/v13/settings/**` | → | `/v1/settings/**` | memory | `legacy-v13-settings` |
| 28 | `/v13/chats/**` | → | `/v1/chats/**` | memory | `legacy-v13-chats` |
| 29 | `/v2/ai/speech` | → | `/v1/speeches` | media | `legacy-v2ai-speech` |
| 30 | `/v2/ai/**` | → | `/v1/chat/**` | chat | `legacy-v2ai` |
| 31 | `/v3/ai/prompt` | → | `/v1/prompts` | catalog | `legacy-v3ai-prompt` |
| 32 | `/v3/ai/**` | → | `/v1/prompts/**` | catalog | `legacy-v3ai` |
| 33 | `/v4/ai/**` | → | `/v1/manual-memories/**` | chat | `legacy-v4ai` |
| 34 | `/v7/ai/**` | → | `/v1/prompt-templates/**` | catalog | `legacy-v7ai` |
| 35 | `/v8/ai/**` | → | `/v1/structured-outputs/**` | chat | `legacy-v8ai` |
| 36 | `/v9/ai/**` | → | `/v1/multimodal-chats/**` | media | `legacy-v9ai` |
| 37 | `/v10/ai/image/**` | → | `/v1/images/**` | media | `legacy-v10ai-image` |
| 38 | `/v10/ai/**` | → | `/v1/images/**` | media | `legacy-v10ai` |
| 39 | `/v11/ai/audio/**` | → | `/v1/audios/**` | media | `legacy-v11ai-audio` |
| 40 | `/v11/ai/**` | → | `/v1/audios/**` | media | `legacy-v11ai` |
| 41 | `/v12/ai/**` | → | `/v1/videos/**` | media | `legacy-v12ai` |
| 42 | `/mcp/ai/**` | → | `/v1/mcp-chats/**` | chat | `legacy-mcp-ai` |
| 43 | `/ai/**` | → | `/v1/chat-models/**` | chat | `legacy-ai` |

**403 拦截（不对外）**：`block-internal`、`block-admin`

- `block-internal` 挡 `/internal/**`（含 `/api/internal/**`）—— 服务间接口，不该暴露到公网。
- `block-admin` 挡 `/admin/**` **和** `/v1/admins/**`（含 `/api` 前缀）—— 运维接口从公网摘掉，
  需要时**直连 memory 8085**；`AdminController` 的代码**保留未删**。
- ⚠️ 别名表里**没有** `/admin/**` —— 因为它已被 `block-admin` 挡掉，不是「忘了写」。

**为什么旧前缀是逐条枚举、而不是 `/v13/**` 通配兜底**：
漏掉的旧前缀会 **404（带 `requestId`，一眼看出是网关没命中）**，
比「静默打到另一个服务」好排查。


## 3. 旧路径兼容策略与下线



### 3.1 策略：网关 `RewritePath` 别名，保留一个周期

- **业务模块只改自己的 `@RequestMapping` 到新路径**（§3）。旧路径在服务里**不再存在**。
- **网关为每一条旧前缀加一条 `RewritePath` 别名路由**，把旧路径改写成新路径再转发。
  旧调用方（前端未改完、第三方、脚本）**一个周期内不断**。
- **别名与新路径指向同一个服务、同一个端点** —— 不存在「两套实现」，只是入口多一个。
- ⚠️ 别名**只做路径改写**，不改 HTTP 动词、不改请求体、不改响应体。
- ⚠️ 别名路由**同样要剥身份 header**（auth.md §1.3）—— 兼容入口不能成为绕过身份剥离的后门。

### 3.2 网关路由表的三条硬约束（改完必须逐条确认）

| # | 约束 | 为什么 |
|---|---|---|
| **G1** | **路由顺序 = 匹配顺序，更具体的必须排在更宽泛的前面** | Spring Cloud Gateway 第一条命中的生效。**新路径 `/v1/**` 已经不需要靠顺序区分** —— `/v1/chat/**` 整段归 chat、`/v1/chats/**` 整段归 memory，跨服务同 domain 的情况降到 0（这正是本次重构的目的）。**顺序约束只剩在旧路径别名上**：`/chat/completion` 必须在 `/chat/**` 前；`/v2/ai/speech` 必须在 `/v2/ai/**` 前；`/customer-service/chat`+`/md/search` 必须在 knowledge 的几条前；`/v3/ai/prompt` 必须在 `/v3/ai/**` 前；`/v10/ai/image/**` 与 `/v11/ai/audio/**` 必须在各自通配前。**顺序反了 = 静默 404「No static resource」**。 |
| **G2** | **`/api` 前缀剥离必须保留** | 前端所有请求都带 `/api`（`src/utils/request.ts` 的 `API_BASE_URL = '/api'`），开发期由 vite 代理剥掉、生产期由 nginx 剥掉；但直连网关（`VITE_API_BASE=http://host:8080`）时前缀还在。每条路由都要有 `RewritePath=/api/(?<seg>.*), /${seg}` —— 路径以 `/api/` 开头就剥掉，没前缀时正则不匹配、原样通过。**一条路由吃两种形态**。 |
| **G3** | **`/internal/**` 必须 403 拦截** | 服务间内部接口（检索 / 记忆 / 清单），暴露到公网等于把内部 API 敞开。保留 `block-internal` 路由（`Path=/internal/**,/api/internal/**` + `SetStatus=403`），且**必须排在所有路由最前面**。 |
| **G4** | **`/admin/**` 与 `/v1/admins/**` 必须 403 拦截**（2026-12-06 决定） | 运维接口原本公开且完全无鉴权。现在和 `/internal/**` 一样从公网摘掉，运维需要时**直连 memory 8085**。`AdminController` 代码**保留不删**。**新旧路径都要挡**（`/admin/**`、`/api/admin/**`、`/v1/admins/**`、`/api/v1/admins/**`），否则新路径照样通。**这是行为变更**，见 auth.md §1.4。 |

### 3.3 旧路径下线清单与判定条件

> **本节是「下轮删别名」的依据。** 别名清单本身（43 条 old→new）见 **§2.4**，那是从网关 yml 生成的。
> 本节回答三个问题：**现在还有谁在用？** **怎么判断？** **什么条件下可以删？**

#### 3.3.1 当前调用方盘点（**只写核实过的，没核实的写清怎么核**）

| 调用方 | 状态 | 核实方式 / 结论 |
|---|---|---|
| **前端 `smartqa-web`** | ✅ **0 处真实调用** | 已跑自查（见下方命令）。`grep` 命中的 12 处 `/customer-service` **全是 `/v1/customer-services` 的子串**、1 处 `/admin` 是角色名注释 —— **不是调用** |
| **后端 Java 源码** | ✅ **0 处** | 服务间调用全走 `/internal/**`（当前未动）+ `GET /internal/catalog/agents/{id}`；已 `grep` 全仓 `smartqa-*/src/main`，无旧路径字面量 |
| **外部系统 / 运维脚本 / curl 手册** | ⚠️ **未知 —— 必须实测** | 这类调用方不在两个仓库里，**grep 查不到**。判断方法见 §3.3.2 |
| **网关自身的健康检查 / 探针** | ⚠️ **未知** | 若有外部 LB 打旧路径探针，同样只能靠日志发现 |

**前端自查命令**（应输出为空）：

```bash
cd smartqa-web
grep -rnoE "(^|[^a-zA-Z0-9_-])/(v13|v2|v3|v4|v7|v8|v9|v10|v11|v12)/[A-Za-z0-9_{}/*-]*" src/   | grep -v customer-services
grep -rnoE "/(mcp/ai|customer-service|admin)/[A-Za-z0-9_{}/*-]*" src/ | grep -v customer-services
```

**后端自查命令**（应输出为空）：

```bash
cd smartqa-service
grep -rnoE "\"/(v13|v2|v3|v4|v7|v8|v9|v10|v11|v12)/[A-Za-z0-9_{}/*.-]*\""   --include=*.java smartqa-*/src/main | grep -v customer-services
```

#### 3.3.2 「外部还有没有人用」怎么判断

**别猜 —— 观察一个周期。** 两种办法，任选其一（推荐同时做）：

1. **网关路由日志**（零改动，推荐）
   把 `application.yml` 的 `logging.level.org.springframework.cloud.gateway` 临时调成 `DEBUG`，
   观察一个周期。**只看 `legacy-*` 路由的命中记录** —— 新路径（`v1-*`）命中多少都不用管。
   > ⚠️ 生产别长期开：每请求一行，日志会被刷爆。**观察完记得改回 `INFO`。**

2. **临时加一条只计数不改写的 route**（需要改 yml，改完要重跑 `tools/docgen/_verify_gateway_routes.py`）
   在所有 `legacy-*` 之前插一条只 `SetStatus=404` 的探针 route 记录命中数 ——
   **当前不做**，因为它会让旧路径直接不可用，等于提前下线。

**观察周期建议**：至少覆盖「一个完整工作周」，且期间要有真实用户流量。
少于这个长度会把「月底才跑的报表脚本」漏掉。

#### 3.3.3 判定条件（**四条全满足才能删**）

| # | 条件 | 怎么验 |
|---|---|---|
| **D1** | 端点快照里该旧前缀**连续两次零命中** | 端点快照 diff（`tools/qa/snapshot.mjs`） |
| **D2** | 网关路由日志里该前缀**一个周期零请求** | §3.3.2 的方法 1 |
| **D3** | 两个仓库 `grep` **零结果** | §3.3.1 的四条自查命令 |
| **D4** | 团队确认**没有外部调用方** | 这一条**只能人工确认** —— 脚本查不到仓库外的东西 |

⚠️ **D1~D3 是脚本能验的，D4 不是。** 别因为「三条都绿了」就删 ——
外部系统 / 运维脚本 / 手工 curl 手册都可能是 D4 的漏网之鱼。

#### 3.3.4 下线清单（按前缀，删的时候整条 route 一起删）

> 逐条 old→new 见 **§2.4**（生成，勿手改）。这里按「下线的最小单位」分组 ——
> **同一组的 route 要一起删**，因为它们共享同一个旧前缀语义。

| 组 | 旧前缀 | 涉及 route | 备注 |
|---|---|---|---|
| G1 | `/v13/**`（19 条） | `legacy-v13-agent`、`legacy-v13-engine`、`legacy-v13-models`、`legacy-v13-models-root`、`legacy-v13-toolbox-tools`、`legacy-v13-toolbox-mcp-service`、`legacy-v13-toolbox-skill`、`legacy-v13-toolbox-browser`、`legacy-v13-artifact`、`legacy-v13-automation`、`legacy-v13-notification`、`legacy-v13-org`、`legacy-v13-member`、`legacy-v13-tenant`、`legacy-v13-audit`、`legacy-v13-apikey`、`legacy-v13-settings`、`legacy-v13-settings-root`、`legacy-v13-chats` | ⚠️ `-models` 与 `-models-root`、`-settings` 与 `-settings-root` **成对**：根路径那条精确匹配、子路径那条通配，**删一条留一条会让根路径（或子路径）直接 404** |
| G2 | `/v2/ai/**` | `legacy-v2ai` / `legacy-v2ai-speech` | ⚠️ **顺序敏感**：`speech`（media）必须排在 `legacy-v2ai`（chat）前面，删的时候别把顺序弄乱 |
| G3 | `/v3/ai/**` | `legacy-v3ai` / `legacy-v3ai-prompt` | ⚠️ `prompt` 那条精确匹配（R6 删段），与通配那条成对 |
| G4 | `/v4/ai/**` | `legacy-v4ai` | |
| G5 | `/v7/ai/**` | `legacy-v7ai` | |
| G6 | `/v8/ai/**` | `legacy-v8ai` | ⚠️ 这 4 个端点疑似演示代码，**先确认前端没在用** |
| G7 | `/v9/ai/**` | `legacy-v9ai` | |
| G8 | `/v10/ai/**` | `legacy-v10ai` / `legacy-v10ai-image` | ⚠️ `image` 那条因 R6 删段而独立，成对 |
| G9 | `/v11/ai/**` | `legacy-v11ai` / `legacy-v11ai-audio` | ⚠️ 同 G8 |
| G10 | `/v12/ai/**` | `legacy-v12ai` | |
| G11 | `/mcp/ai/**` | `legacy-mcp-ai` | |
| G12 | `/ai/**` | `legacy-ai` | |
| G13 | `/chat/**` | `legacy-chat` / `legacy-chat-completion` | ⚠️ **顺序敏感**：`completion`（chat）必须排在 `legacy-chat`（memory）前面 |
| G14 | `/customer-service/**`（7 条） | `legacy-cs-chat`、`legacy-cs-knowledge-base`、`legacy-cs-md-upload`、`legacy-cs-file`、`legacy-cs-folder`、`legacy-cs-runtime-queue`、`legacy-cs-runtime-task` | ⚠️ **最复杂的一组**：跨 chat + knowledge 两个服务；`legacy-cs-runtime-queue` 与 `legacy-cs-runtime-task` 因 R6 删段必须成对 |

**不在下线清单里的**：

- `/internal/**` —— **永不下线**（服务间接口，网关继续 403）。
- `/admin/**` 与 `/v1/admins/**` —— 已被 `block-admin` 挡掉，**没有别名**，不需要下线动作。

#### 3.3.5 下线后要同步改的地方

删别名不是只删 yml —— 这几处要一起改，否则文档和代码立刻对不上：

1. `smartqa-gateway/src/main/resources/application.yml` —— 删对应 `legacy-*` route；
2. **重跑** `python tools/docgen/_verify_gateway_routes.py` —— 它会按源码端点逐个校验，
   **删错一条就会红**（旧路径没有别名 = 报错）；
3. **重跑** `python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py` ——
   §2.4 的别名表是从 yml 生成的，不重跑就残留；
4. **重跑** `python tools/docgen/_verify_doc_consistency.py` —— 它会比对 §2.4 与网关 yml；
5. `paths.md` §3.1「保留一个周期」的措辞改成「已下线」。


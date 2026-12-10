# 鉴权与身份

> **一句话**：身份只从 JWT 来 —— `AuthContext.requireUserId()`,不从请求头 / body 里自报。

| 想看什么 | 去哪 |
|---|---|
| 哪些端点要登录 / 前端怎么带 token | 本文 |
| 端点清单里的鉴权标记 | [`endpoints.md`](endpoints.md) |

---

## 1. 身份从哪来


1. **身份只从 `AuthContext` 取**：`X-User-Id` 请求头、body/query 里的 `operatorUserId` **一律不再作为身份依据**（字段可以留着兼容，但不许再读它做判断）。
2. **要登录的接口用 `AuthContext.requireUserId()`**（bigint 列用 `requireUserIdAsLong()`）；「只能动自己的东西」用 `requireOwner(...)`；组织角色用 `requireOrgRole(...)`。
3. **鉴权一律强制**（🔴 2026-12-09 起**没有模式开关**了）：无有效 token 一律 401（`permit-paths` 除外）、吊销存储不可用 503（fail-closed）。
   曾经有个 `smartqa.auth.mode=shadow|enforced` 的分阶段开关，#25 复验全绿后已删除、不留长期开关 —— **回滚只能换回上一个包/镜像**。

### 1.1 🔴 重要修正（**历史**，shadow 已删除）：**接线本身就是拦截点**（2026-12-07，memory 模块 实测发现）

（当时）`shadow` 只作用于 `JwtAuthFilter` **那一层**（没带 / 无效 token 也放行）。**现在这一层也一律强制了** —— 下面这段是当时的结论，结论本身仍然成立：
但业务代码里的 `AuthContext.requireUserId()` / `requireUserIdAsLong()` / `requireOwner()` / `requireOrgRole()`
**不看模式** —— 没有 principal 就直接抛 `AUTH_REQUIRED`(20090) / `ORG_PERMISSION_DENIED`(20069)。

**后果**：某个模块一旦完成身份接线，它的入口对**无 token 请求一律 401/20090**，与 `shadow` / `enforced` 无关。
- 所以「先接线、靠 shadow 让带 token / 不带 token 混跑观察一段时间」这个窗口**不存在**（我早先在交接里说「shadow 下接线不会打成 401」是错的，以此为准）；
- rollout 顺序：**先打包「最后一个不含接线的 commit」**，接线跟着一起上；
- 好处：后来切强制时**没有额外冲击** —— 接了线的入口本来就已经在拦了。

---

## 2. 身份规则（服务与网关那一层）


### 2.1 唯一真相：身份只从 `AuthContext` 取

**当前状态（改造前）有两套互相矛盾的口径**：

| 模块 | 现在怎么认「当前操作者」 | 缺省值 | 出处 |
|---|---|---|---|
| catalog（智能体 `/v1/agents/**`） | 请求头 **`X-User-Id`**（数字） | `0` | `AgentCurrentUser.HEADER_USER_ID` |
| memory（组织 / 成员 / 空间 / 审计 / 密钥 / 设置） | 请求体字段 **`operatorUserId`**（字符串） | `default-user` | 42 个文件里都有这个字段 |
| chat（产物 / 自动化 / 通知）、knowledge（文件夹 / 队列 / 预览） | **完全不认** —— 谁调都能看全部数据 | — | |

**这两套都是「客户端自己声称自己是谁」** —— 改一个 header / body 字段就能冒充任何人。

**改造后的唯一规则**：

> **身份只从 `AuthContext` 取。** `AuthContext` 由鉴权层从 **JWT** 解析后填充，
> 业务代码**禁止**再从请求头或请求体里读身份。

### 2.2 各来源的处置

| 来源 | 处置 | 理由 |
|---|---|---|
| **JWT（`Authorization: Bearer <token>`）** | ✅ **唯一身份来源**，网关原样透传 | 签名可验证，客户端改不了 |
| 请求头 `X-User-Id` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 客户端可伪造。剥离后 catalog 的 `AgentCurrentUser` 读不到 → 必须改成读 `AuthContext`（**这是显式行为变更**） |
| 请求头 `X-User-Name` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 同上（`AgentCurrentUser.HEADER_USER_NAME`） |
| 请求头 `X-Auth-*` / `X-Operator-Id` / `X-Operator-User-Id` / `X-Identity-User-Id` / `X-Org-Id` / `X-Tenant-Id` / `X-Role` | ⛔ **网关 `RemoveRequestHeader` 剥离** | 目前后端没在用，但**防御性剥离**：鉴权层将来若要「网关解析 JWT 后注入受信 header」，必须保证这些 header 只能由网关自己注入，客户端传的一律丢掉 |
| 请求体字段 `operatorUserId` | ⚠️ **字段保留，但不再作为身份依据** | 42 个文件、几十个 VO 都有这个字段，删掉是破坏性变更。**保留字段**（前端照传不报错、Swagger 文档不残缺），但**服务端忽略它** —— 身份一律从 `AuthContext` 取。**这是显式行为变更**（见 §2） |
| 请求头 `X-Request-Id` | ✅ **保留，不剥离** | 链路追踪用（10 处引用），不是身份 |
| 请求头 `X-Api-Key` / `X-Client-Secret` / `X-Custom` | ✅ **保留，不剥离** | ⚠️ 这三个是 smartqa **往外调第三方 MCP 服务**时自己加的出站 header（`ToolboxMcpServiceService` / `ToolboxSecretCipher`），**不是入站身份**。别误剥 |

### 2.3 网关必须剥离的 header 全集（10 个）

```
X-User-Id
X-User-Name
X-Auth-User-Id
X-Auth-User
X-Auth-Name
X-Auth-Role
X-Auth-Org-Id
X-Auth-Tenant-Id
X-Operator-Id
X-Operator-User-Id
X-Identity-User-Id
X-Org-Id
X-Tenant-Id
X-Role
```

⚠️ **`RemoveRequestHeader` 只接受精确的 header 名，不支持通配** —— 所以 `X-Auth-*` 必须逐个枚举。
上面这张表是**白名单式枚举**，加新 header 时必须同步改这里。

⚠️ **每条 route 都要加**（包括 [`paths.md`](paths.md) §3 里的旧路径别名路由）。用 `default-filters` 声明一次虽然更省事，
但**安全控制不能靠「声明一次就以为都生效」** —— 逐条写出来才能 grep 审计、才能在 review 时看出哪条漏了。

### 2.4 身份改造带来的行为变更（显式列出）

| # | 变更 | 影响面 | 谁负责 |
|---|---|---|---|
| **I1** | catalog 的 `AgentCurrentUser` 从「读 `X-User-Id` 头」改成「读 `AuthContext`」 | 网关剥离后，**没带 JWT 的请求会从「以 user 0 身份成功」变成 401 + `20090`**。`AuthContext.requireUserId()` 没 principal 就抛（口径见本文 §1） | catalog 模块 |
| **I2** | memory 组织域忽略请求体 `operatorUserId` | 以前 `operatorUserId: "别人的id"` 能冒充别人操作；现在一律按 JWT 里的身份 | memory 模块 |
| **I3** | chat 产物 / 自动化 / 通知、knowledge 文件夹 / 队列 / 预览**从「无身份」变成「必须有身份 + 按归属过滤」** | 以前能看全部数据，现在只能看自己的。**前端要处理 401** | chat / knowledge 模块 |
| **I4** | ~~`/admin/**` 变成「需要运维身份」~~ → **改为网关直接 403**（见 I5） | — | — |
| **I6** | **用户 ID 形状不统一**：7 个历史账号里 6 个是非数字 id（`default-user` / `curl-user-*` / `stranger-x` / `u_01daf2b30b24`），被历史行真实引用、**改不了**。bigint 列上 `requireUserIdAsLong()` 遇到非数字 id 抛 `PARAM_NOT_VALID`(10001) → **这 6 个账号在 bigint 列的功能上回 400**。**过渡期这是已知且可接受的行为**，前端要能提示。终态统一 varchar(64)，见 `deploy/db/60_user_id_unify.sql`（**当前不执行**）与本文 §3.1.1 | bigint 列：`t_ai_artifact` / `t_ai_automation` / `t_ai_notification` 的 `owner_user_id`（pg_chat），以及**不在 `deploy/db/` 里、需先核实**的 `t_chat.user_id`、`t_ai_customer_service_{file,md}_storage.user_id`。**catalog 那两个已迁 varchar**（`c26898b`） | auth 模块（DDL 已备）+ 各模块 owner（改 DO 字段类型）+ qa（排停服窗口） |
| **I5** | **`/admin/**` 与 `/v1/admins/**` 从「公开可调」变成「网关一律 403」**（维护者 2026-12-06 裁决） | 已核实**前端零调用 `/admin`**（全仓只有组织角色注释里的 "admin" 字样），后端也只有文档引用 —— **零影响**。`AdminController` 代码**保留不删**，运维需要时**直连 memory 8085** |  |

**统一验收口径**：改造后，任何**不带合法 JWT** 的对外请求都必须回 **401 + `20090 AUTH_REQUIRED`**，
不允许再有「缺省用户 0 / default-user 兜底成功」的路径。

---

## 3. common 提供的 API


| 类 | 作用 |
|---|---|
| `AuthProperties` | 配置 `smartqa.auth.*`（jwt.secret / jwt.ttl / permit-paths / password-change-paths / login.*；**mode 已删除**） |
| `JwtTokenProvider` | HS256 签发 + 校验（零新依赖，手写 HMAC）；密钥只从环境变量读 |
| `JwtAuthFilter` | Servlet 过滤器：解析 `Authorization: Bearer <token>` 填 `AuthContext`；**无有效 token 一律拦 401/403**（`permit-paths` 除外） |
| `AuthContext` | **请求域身份上下文**（ThreadLocal）—— 各模块唯一要碰的类 |
| `OrgRoleResolver` | 组织角色解析契约，**实现方是 smartqa-memory**（查 `t_organization_member`） |
| `TokenRevocationStore` | 登出 / 改密的 token 吊销（Redis 实现；**Redis 不可用 → 一律 fail-closed 抛 503**，不再降级） |

### 3.1 `AuthContext` 方法（接线就靠这几个）

| 方法 | 返回 | 没登录时 | 用途 |
|---|---|---|---|
| `requireUserId()` | `String` | 抛 `AUTH_REQUIRED`(20090/401) | **默认用这个**。组织域 / 审计 / 字符串 `user_id` 列 |
| `requireUserIdAsLong()` | `Long` | 抛 401；ID 不是数字抛 `PARAM_NOT_VALID`(10001/400) | `user_id` 是 **bigint** 的表（实测 2026-12-07：`t_chat.user_id`、`t_ai_artifact.owner_user_id`、`t_ai_automation.owner_user_id`、`t_ai_notification.owner_user_id`、`t_ai_customer_service_{file,md}_storage.user_id`）—— **先查真实列类型再选 accessor**，见下面那句提醒 |
| `currentUserId()` | `String`（可 null） | 返回 `null` | **只给审计日志用**（`t_audit_log.actor_user_id` 允许为空；别编假 ID） |
| `requireOwner(ownerUserId)` | 当前用户 ID | 抛 401；owner 对不上抛 `AUTH_PERMISSION_DENIED`(20097/403) | 「只能改 / 删 / 看自己的东西」——**先查资源再比 owner**（owner 是**字符串**列时用，如 `t_ai_agent.creator_user_id` / `t_user_favorite.user_id` —— 这两列**已经是 varchar**） |
| `requireOwnerAsLong(ownerUserId)` | 当前用户 ID(Long) | 抛 401；owner 对不上抛 20097/403；当前用户 id 不是数字抛 10001 | 同上，但 owner 是 **bigint** 列（`t_chat.user_id` / `t_ai_artifact.owner_user_id` / `t_ai_automation.owner_user_id` / `t_ai_notification.owner_user_id` / `t_ai_customer_service_*`）—— 数字比数字，不绕字符串 |
| `requireOrgRole(orgId, roles...)` | 该用户角色 | 抛 401；不是成员 / 角色不够 / 解析器没接线抛 `ORG_PERMISSION_DENIED`(20069/400) | 组织域角色校验 |
| `isAuthenticated()` / `current()` / `find()` | — | — | 需要「匿名也放行」的只读接口（尽量少用） |
| `runWith(principal, runnable)` | — | — | 跨线程带身份（`@Async` / SSE 异步写 / MQ 消费） |

> ⚠️ **bigint vs varchar**：`t_user.id` 是 `varchar(64)`（既有数据里的 user_id 本来就是不透明字符串：`default-user` / `u_01daf2b30b24` / `0` / `1`）。拿 `requireUserId()` 的字符串去比 bigint 列，PG 会报 `operator does not exist: bigint = character varying` —— **bigint 列一律用 `requireUserIdAsLong()` / `requireOwnerAsLong()`**。详见下面 §3.1.1。
>
> 🔴 **选 accessor 的真实规则（2026-12-09 维护者 纠正 —— 别只看目标列）**
> - **目标列是 bigint** → 该端点**要求数字 id**，用 `requireUserIdAsLong()` / `requireOwnerAsLong(Long)`。
>   ⚠️ 这**等于「这个端点拒绝非数字账号」**（`default-user` / `curl-user-*` / `stranger-x` / `u_01daf2b30b24` → **400/10001**）。
>   身份来源 `t_user.id` 是 **varchar**，所以用 Long accessor 必须是一个**有意识的决定**，不是照抄文档。
> - **目标列是 varchar** → 用 `requireUserId()` / `requireOwner(String)`（不挑账号形状）。
> - **不能**为了「不拒非数字账号」在 bigint 列上改用 String accessor —— 拿 String 比 bigint 列，PG 会报
>   `operator does not exist: bigint = character varying`，那是 **500**，不是放行。
> - 不确定就查库（三库通用）：
>   ```sql
>   SELECT table_schema, table_name, column_name, data_type
>     FROM information_schema.columns
>    WHERE column_name LIKE '%user_id%' OR column_name LIKE '%owner_user_id%'
>    ORDER BY 1, 2, 3;
>   ```
> - 现状与未决方案见 **§3.1.1**（终态 A = 6 个 bigint 列改 varchar；当前过渡态 B = 只发数字 id）。
> - 全仓 Long accessor 调用点清单与后果见 **§4.1 末尾的表**。

### 3.1.1 🔴 用户 ID 的形状：bigint 列 vs varchar 列（**已裁决：终态 A，当前过渡态 B**）

**事实**（2026-12-07 实测）：
- `t_user.id` 是 `varchar(64)`；组织域那批表（`t_member` / `t_organization_member` / `t_organization.owner_user_id` / `t_audit_log.actor_user_id` …）的 user 列也是 `varchar(64)`；
- **catalog 那两列已经迁成 varchar 了**（`t_ai_agent.creator_user_id`、`t_user_favorite.user_id`）—— 方向已经走了一半；
- **还剩 6 个 bigint 列**：`t_chat.user_id`、`t_ai_artifact.owner_user_id`、`t_ai_automation.owner_user_id`、`t_ai_notification.owner_user_id`（pg_chat）、`t_ai_customer_service_file_storage.user_id`、`t_ai_customer_service_md_storage.user_id`（pg_knowledge）；
- 种子 8 个账号里**只有 `0` 和 `1` 是数字**，另外 6 个（`default-user` / `curl-user-b` / `curl-user-d` / `curl-user-joiner` / `stranger-x` / `u_01daf2b30b24`）是历史遗留的非数字 id —— **不能改**（改了引用它们的历史行全对不上）。
- 目前**没有任何注册端点**，种子脚本也只保留既有 id、不生成新 id。

**已落地的缓解（当前过渡态 = 方案 B）**：
1. **新账号一律发数字 id** —— `deploy/db/50_auth_user.sql` 加了发号器 `seq_user_id`（从 100001 起，避开既有 0/1），种子脚本加 `--create-user`：
   ```bash
   python smartqa-auth/seed/seed_users.py --create-user t24-verify --display-name "联调账号"
   # → id=100002（数字），登录名就是传入的 t24-verify，初始密码同种子，must_change_password=true
   ```
   → 新账号走 `requireUserIdAsLong()` 不会 10001。**联调必须用这种数字 id 账号**（用 `default-user` / `probe` 之类会假绿或直接 10001）。
2. `AuthContext.requireOwnerAsLong(Long)` —— bigint owner 列的归属判定用它，别自己转字符串比（`"01"` vs `1` 会误判）。

> 🔴 **登录名不是「`user_<id>`」规则**（2026-12-10 qa 实测纠正，我原来说错了）—— **登录名就是 `t_user.username` 这一列**：
> `--create-user <名字>` 用**传入的名字**（`t24-verify`，**不是** `user_100002`）；
> 只有「从既有数据派生」的种子账号才是 `user_<id>` 形态（`user_0` / `user_default-user` / `user_stranger-x`），
> 既有数据里本来就带 username 的会**沿用**（`u_01daf2b30b24` → `probe`）。
> **别按 `user_<id>` 硬猜** —— 猜错会拿到 401/20092「用户名或密码不正确」，然后被误判成「密码不对 / 账号没复位」。
> 拿不准就查库：`select id, username from t_user;`

**裁决（维护者，2026-12-07）**：
| 方案 | 状态 | 做法 / 代价 |
|---|---|---|
| **A（终态）** | **方向已定，DDL 放下一轮** | 剩余 6 个 bigint 列 `ALTER … TYPE varchar(64)`，全仓统一用 `requireUserId()` / `requireOwner(String)` 字符串比。代价：2 个库 6 列 DDL + chat/knowledge 的 DO 类型与比较改字符串；**DDL 与代码必须同时落**（否则 `bigint = character varying`）；当前只剩 一个部署窗口，不塞跨库 DDL |
| **B（当前过渡态）** | **生效中** | 保持 bigint，只发数字 id。代价：6 个 legacy 非数字账号在 bigint 列功能上仍是 400/10001；「id 必须数字」这条约束要一直守着 |

> 过渡期口径：**新账号（数字 id）全功能可用；legacy 非数字账号在剩余 6 个 bigint 列的功能上是 400/10001**，等下一轮方案 A 落地后消失。
> 下一轮做 A 时：`requireUserIdAsLong()` / `requireOwnerAsLong(Long)` 建议保留但标 deprecated，全仓改完再删。

### 3.2 错误码（20090-20099 段，统一约定）

| 码 | 枚举 | HTTP | 何时 |
|---|---|---|---|
| 20090 | `AUTH_REQUIRED` | 401 | 没带 token |
| 20091 | `AUTH_TOKEN_INVALID` | 401 | 解析失败 / 签名不对 / 过期 / 已吊销 |
| 20092 | `AUTH_LOGIN_FAILED` | 401 | 用户名或密码错（两种情况同一句话，防用户名枚举） |
| 20093 | `AUTH_ACCOUNT_DISABLED` | 403 | 账号 `status != active` |
| 20094 | `AUTH_PASSWORD_MUST_CHANGE` | 403 | 初始密码没改，除改密类端点外一律拒 |
| 20095 | `AUTH_OLD_PASSWORD_WRONG` | 400 | 改密时原密码不对 |
| 20096 | `AUTH_PASSWORD_INVALID` | 400 | 新密码 < 8 位 / 与原密码相同 |
| 20097 | `AUTH_PERMISSION_DENIED` | 403 | **身份层越权**：token 有效，但资源 owner ≠ 当前用户 |
| 20098 | `AUTH_TOO_MANY_ATTEMPTS` | 429 | 登录失败次数过多，账号在锁定窗口内（防爆破） |
| 20099 | `AUTH_SERVICE_UNAVAILABLE` | 503 | 鉴权依赖（Redis）不可用，**一律拒绝**（fail-closed：吊销查不了 / 失败次数记不了） |

组织域的权限失败**继续用 20069 / 20065 / 20067**（`requireOrgRole` 直接抛 20069，不需要 catch 再换码 —— arch-api 裁决）。

---

## 4. 逐模块接线配方


### 4.1 通用四步（所有模块都一样）

```java
// ① Controller / Service 入口：把自报身份换成 AuthContext
//    旧:String operator = req.getOperatorUserId();
//        String operator = request.getHeader("X-User-Id");
String userId = AuthContext.requireUserId();          // bigint 列 → AuthContext.requireUserIdAsLong()

// ② 只操作自己的资源:先查出来,再比 owner(顺序别反,反了有 TOCTOU)
ChatDO chat = chatMapper.selectById(chatId);
AuthContext.requireOwner(chat.getUserId());           // 不是本人 → 403 / 20097

// ③ 审计
auditLog.setActorUserId(AuthContext.currentUserId()); // 没登录就是 null,别填假 ID

// ④ 跨线程(SSE / @Async / MQ)—— ThreadLocal 不会自己跟过去
AuthPrincipal principal = AuthContext.current();
AuthContext.runWith(principal, () -> doWork());
```

> 🔴 **① 里选 accessor 是有后果的决定，不是「照着列类型抄」**
> 用 `requireUserIdAsLong()` = **这个端点拒绝非数字账号（400/10001）**；用 `requireUserId()` 在 bigint 列上 = **500**（PG 不做隐式转换）。
> 规则见 §4.1 的那条纠正；当前所有 Long accessor 调用点（2026-12-09 全仓复核）：

| 模块 | 位置 | 目标列 | 非数字账号的行为 |
|---|---|---|---|
| memory 会话 | `ChatAccessGuard:41`、`ChatSessionService:257` | `t_chat.user_id`(bigint) | 400/10001 —— 预期（过渡态 B） |
| chat 产物 | `ArtifactServiceImpl:169/183/287/317` | `t_ai_artifact.owner_user_id`(bigint) | 400/10001 —— 预期 |
| chat 自动化 | `AutomationServiceImpl:169/225` | `t_ai_automation.owner_user_id`(bigint) | 400/10001；归属比对那半 403/20097 —— 预期 |
| chat 通知 | `NotificationService:106/132/146` | `t_ai_notification.owner_user_id`(bigint) | 400/10001 —— 预期 |
| knowledge 上传 | `CustomerServiceImpl:214/460/636` | `t_ai_customer_service_{file,md}_storage.user_id`(bigint) | 400/10001 —— ⚠️ **这是写路径**：非数字账号**上传直接失败**（而不是「传成功但无归属」）。宁可拒也别再造无主数据；终态 A 落地后消失 |
| catalog 智能体 | `AgentCurrentUser:32/60` | `t_ai_agent.creator_user_id` / `t_user_favorite.user_id`（**已迁 varchar**） | 用 String accessor，**不挑账号** ✓ |
| chat 核心 | `ChatCompletionController:56` | 不落 bigint 列（只派生 chatId + 透传 token） | 用 String accessor ✓ |

> ⚠️ **新账号一律数字 id**（`seq_user_id` 从 100001 起 + `seed_users.py --create-user`），所以上表里「拒非数字」只影响
> 6 个历史遗留账号；**联调必须用数字 id 账号**（如 `t24-verify` / 100002）。

### 4.2 smartqa-catalog（智能体 / 工具箱 / 模型）

- `AgentCurrentUser`（`smartqa-catalog/.../agent/support/AgentCurrentUser.java`）：`id()` / `name()` 用
  `AuthContext.requireUserId()`（**String**）/ `AuthContext.current().displayName()`；**删掉 `X-User-Id` 头读取和 `DEFAULT_USER_ID = 0` 兜底**（`0` 现在是一个真实存在的种子账号，但「取不到就当 0」必须去掉）。
- `t_ai_agent.creator_user_id` / `t_user_favorite.user_id` **已经迁成 varchar**（catalog 模块把 DDL 和代码一起改了）
  → 用 `requireUserId()` / `requireOwner(String)`，**不挑账号形状**（`default-user` 这类账号也能用）。
- 「只能改自己创建的智能体」→ `AuthContext.requireOwner(agent.getCreatorUserId())`（String）。
- 🔴 **DDL 与代码必须同批部署**：只改代码不改列（或反之）会直接 `operator does not exist: bigint = character varying` → 500。
  2026-12-09 那次 500 就是「列已迁、线上跑的还是旧包」。
- 工具箱（`t_toolbox_*`）当前没有 user 维度：**先只加登录要求**（入口 `requireUserId()`），别顺手造归属字段。

### 4.3 smartqa-memory · 组织域（`/v1/organizations/**`、`/v1/members/**`、`/v1/tenants/**`、`/v1/audit-logs/**`、`/v1/api-keys/**`、`/v1/settings/**`）

- 几十个 ReqVO 里的 `operatorUserId` **保留字段**（向后兼容），但**不再作为身份依据**；service 入口统一 `AuthContext.requireUserId()`。
- **必须提供 `OrgRoleResolver` bean**（没有它 `requireOrgRole` 一律拒绝）：

```java
@Bean
OrgRoleResolver orgRoleResolver(OrganizationMemberMapper mapper) {
    return (userId, organizationId) -> {
        OrganizationMemberDO m = mapper.selectActive(organizationId, userId); // deleted = false AND status = 'active'
        return m == null ? Optional.empty() : Optional.of(m.getRole());
    };
}
```

- 角色校验从「散在各 service 里」收进 `AuthContext.requireOrgRole(orgId, "admin")`。
  ⚠️ **行为变更要逐条报**：原本某个入口「不校验直接过」或抛别的码（500 / 10001）的，收编后码会变（→ 20069），请在交付报告里列出来（arch-api 要核前端文案）。
- 「最后一个 admin 不能降级 / 移除」继续用 `ORG_MEMBER_LAST_OWNER`(20067)，别用 `requireOrgRole` 表达。

### 4.4 smartqa-memory · 会话域（`/v1/chats/**`、`/v1/chats/**`）

- `t_chat.user_id` 是 bigint → `requireUserIdAsLong()`；列表 / 详情 / 删除 / 改名的 SQL 都要带 `user_id` 过滤。
- 历史数据里 `t_chat.user_id` 大量为 `NULL`（实测 75 行）：**NULL 的行归属谁要显式决定**（建议：归属到种子账号 `0`，并在报告里写明条数），不要让它继续「谁都看得到」。
- 跨服务（chat ↔ memory）不要互传身份头，改用 `AuthContext`。

### 4.5 smartqa-chat（核心对话 / 自动化 / 产物 / 通知）

- 自动化 / 通知 / 产物的 `owner_user_id` 是 bigint → `requireUserIdAsLong()`；产物列表要按 owner 过滤（契约里「产物归属过滤」那条）。
- **SSE**（`/v1/v1/v1/chat/completionsss`）：token 走 `Authorization` 头（前端用 `fetchEventSource`，能带请求头）。流式输出在别的线程写，`AuthContext` 不会自动跟过去 —— 需要身份的地方用 `runWith`。
- 自动化「授权记录」这类跨用户资源：先查授权再 `requireOwner` / 角色校验。

### 4.6 smartqa-knowledge / smartqa-media

- `t_ai_customer_service_file_storage.user_id` / `t_ai_customer_service_md_storage.user_id` 是 bigint（实测全 NULL）→ 用 `requireUserIdAsLong()`；上传时把 `user_id` 写进去（**不再写 NULL**），查询按 `user_id` 过滤。
- 知识库列表 / 文件夹树如果现在是全局可见，接线时至少保证「写操作要登录 + 归属校验」，读操作按产品口径决定。

---

## 5. 哪些端点必须要求登录


**规则**：除了下面三类，**全部**端点都要登录。

| 免登录 | 路径 | 为什么 |
|---|---|---|
| 登录接口 | `/v1/auth/login` | 没登录的人要能登录 |
| 服务间内部接口 | `/internal/**` | 服务间调用不带用户 token（网关已在公网侧 403 挡掉） |
| 运维端点 | `/actuator/**`、`/error` | 健康检查 / 指标 / Spring 错误转发 |

清单在公共配置 `smartqa.auth.permit-paths`（`application-common.yml`，所有服务共享）。**要加免登录路径，找 auth 模块 改公共配置**，别在自己模块里私开洞。

「初始密码还没改」时额外只放行 `/v1/auth/password`、`/v1/auth/me`、`/v1/auth/logout`（`smartqa.auth.password-change-paths`）。

---

### 5.1 模块级闸门的标准做法（knowledge / media / catalog 已落地）

三个模块各自加了一套「必须登录」的模块级闸门，做法统一：

- `support/AuthRequiredInterceptor` + `config/XxxWebMvcConfig`（`addPathPatterns("/**")`），
  **放行名单读公共配置 `smartqa.auth.permit-paths`** —— 要加免登录路径找 auth 模块 改 `application-common.yml`，**别在模块里私开洞**；
- **一个模块只放一个**（agent 端点各自再显式 `requireUserId()` / `requireOwner()`，双层不冲突）；
- ⚠️ 比路径前**先剥掉 context path**：否则部署在子路径下时 `/internal/**` 会被误拦（catalog 模块 实测并写进单测）；
- **`/internal/**` 必须始终放行** —— 服务间调用不带用户 token；
- 🔴 **CORS 预检（OPTIONS）必须放行** —— 2026-12-09 实测：闸门对预检也调 `requireUserId()`，
  抛出的 `BizException` 在预检这条链上**冒成 500**（不是 401），浏览器只看到「跨域失败」，
  chat / catalog / knowledge / media / worker **5 个 JVM 全部复现**（memory / retrieval 没有闸门 → 200，正常）。
  修法（每个闸门 `preHandle` 开头加一行）：
  ```java
  // CORS 预检不带业务身份:必须放行,让 Spring 的 PreFlightHandler 去写响应头
  if (CorsUtils.isPreFlightRequest(request)) { return true; }
  ```
  ⚠️ **别想着在 common 里统一「return false 拦掉预检」**：预检的 CORS 响应头是 `PreFlightHandler.handle()`
  在拦截器**之后**写的，拦掉就一个头都没有，浏览器照样失败。common 的 `JwtAuthFilter` 已经放行 OPTIONS（有单测），这一层不用动。
- 闸门在业务层，**不看模式**（现在也没有模式了）→ 接线即 401（见 §0.1）。

> 下一轮由 auth 模块 收口到 `com.smartqa.common.auth`（三个模块各 ~60 行重复实现），模块侧换成公共实现即可。

---

## 6. 前端要做什么


1. 登录页调 `POST /v1/auth/login`（`{username, password}`），拿到 `{token, tokenType:"Bearer", expiresAt, mustChangePassword, user}`。
2. **所有请求**加 `Authorization: Bearer <token>`（SSE 用 `fetchEventSource` 的 `headers`，**不要**把 token 放 query —— URL 会进日志 / Referer / 浏览器历史）。
3. 401（`20090` / `20091`）→ 清 token 跳登录页；403 + `20094` → 跳强制改密页；403 + `20097` / `20069` → 提示无权限。
4. `mustChangePassword=true` 时先跳改密页，改完（`POST /v1/auth/password`）**重新登录**（改密会吊销该用户全部旧 token）。
5. 登出调 `POST /v1/auth/logout`（服务端吊销 token），再清本地存储。

---

## 7. 坑


| 坑 | 说明 |
|---|---|
| **ThreadLocal 不跨线程** | SSE 异步写、`@Async`、RocketMQ 消费线程里 `AuthContext` 是空的 → 用 `runWith` 手动带；过滤器在 `finally` 里清空，线程复用不会串味 |
| **（历史）`shadow` 拦不住 `requireUserId()`** | 见 §0.1：当时模式只管过滤器那一层；模块一旦接线，无 token 请求就是 401/20090。**现在过滤器也一律强制，shadow 已删除** |
| **DDL 改了列类型，代码必须同批部署** | 2026-12-07 实测踩过：catalog 那两列先 `ALTER` 成 varchar（无损、方向对），但线上包还是旧 mapper（`CAST(0 AS bigint)`）→ `operator does not exist: character varying = bigint`，**线上 catalog 直接 500**。中间那个窗口就是故障。改真库结构前先报 lead、确认没有人在基于旧结构跑，然后**代码与 DDL 同批落地** |
| **bigint 列必须用 Long** | 见 §3.1 的提醒，PG 不做隐式 `bigint = varchar` |
| **别把角色写进 token** | 角色会变（升 / 降级 / 被移出组织），写进 token 要等过期才生效 → `requireOrgRole` 每次请求现查 |
| **登录 / 改密接口不许加 `@ApiOperationLog`** | 那个切面打印完整入参 = 明文密码进日志 |
| **Redis 不可用 → 一律 fail-closed** | 吊销查不了 / 失败次数记不了就拒绝（请求 503、登出 503、改密 503 且**密码不会改**）。🔴 以前 shadow 模式会降级放行，**现在没有 shadow 了**。Redis 是**硬依赖**，应急口径见本文 §7 |
| **登录防爆破按登录名计数** | 窗口内失败 `smartqa.auth.login.max-attempts`（默认 5）次就锁 `lock-duration`（默认 15 分钟），锁定期间**不管密码对不对**一律 429；登录成功清零。⚠️ **已知代价（当前接受现状）**：攻击者能故意把某个账号锁住 15 分钟（DoS）。下一轮的缓解选项：① 加 IP 维度（要网关传真实 IP，需额外接线）；② 调小 `smartqa.auth.login.lock-duration`（已经是配置项）。**绝不能**为了缓解它改成「密码正确就放行」—— 那等于没有防爆破 |
| **登录 / 登出 / 改密都写 `t_audit_log`** | auth 模块自己写（`AuthAuditMapper`，不依赖 memory 的 AuditLogService，避免跨模块依赖）；action = `auth.login` / `auth.logout` / `auth.password_change`，details 里**只有登录名和失败原因，绝不含密码 / token**；写审计失败只 ERROR 不阻断业务 |
| **token 只认 `Authorization` 头** | 不认 query 参数（URL 会泄露）；前端 SSE 用 `fetchEventSource` 没问题 |
| **登录失败不区分「用户不存在 / 密码错」** | 统一 20092，防用户名枚举；用户不存在时也会走一次 BCrypt 比对，防时序侧信道 |
| **`t_user.id` 是 varchar(64)** | 既有 user_id 原样保留（种子脚本不换 ID）；新用户用 `u_` + 随机十六进制 |
| **种子账号共用初始密码** | `must_change_password = true`，除改密类端点外一律 403；上线前必须逐个改密 |

---


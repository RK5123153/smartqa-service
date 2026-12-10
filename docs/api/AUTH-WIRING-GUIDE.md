# AUTH-WIRING-GUIDE —— 各模块身份接线配方

> **归属**：be-auth（T02 鉴权基础） · **日期**：2026-12-06
> **适用**：所有 `be-*` 模块 owner（身份接线任务 T17–T23）、前端（fe-api / fe-views）、网关（T11）
> **前置**：本文件描述的鉴权基础已经落地并编译通过；各模块**只需要改「身份从哪来」**，不用自己造鉴权。

---

## 0. 三句话版本

1. **身份只从 `AuthContext` 取**：`X-User-Id` 请求头、body/query 里的 `operatorUserId` **一律不再作为身份依据**（字段可以留着兼容，但不许再读它做判断）。
2. **要登录的接口用 `AuthContext.requireUserId()`**（bigint 列用 `requireUserIdAsLong()`）；「只能动自己的东西」用 `requireOwner(...)`；组织角色用 `requireOrgRole(...)`。
3. **鉴权一律强制**（🔴 2026-12-09 起**没有模式开关**了）：无有效 token 一律 401（`permit-paths` 除外）、吊销存储不可用 503（fail-closed）。
   曾经有个 `smartqa.auth.mode=shadow|enforced` 的分阶段开关，#25 复验全绿后已删除、不留长期开关 —— **回滚只能换回上一个包/镜像**。

### 0.1 🔴 重要修正（**历史**，shadow 已删除）：**接线本身就是拦截点**（2026-12-07，be-memory-org 实测发现）

（当时）`shadow` 只作用于 `JwtAuthFilter` **那一层**（没带 / 无效 token 也放行）。**现在这一层也一律强制了** —— 下面这段是当时的结论，结论本身仍然成立：
但业务代码里的 `AuthContext.requireUserId()` / `requireUserIdAsLong()` / `requireOwner()` / `requireOrgRole()`
**不看模式** —— 没有 principal 就直接抛 `AUTH_REQUIRED`(20090) / `ORG_PERMISSION_DENIED`(20069)。

**后果**：某个模块一旦完成身份接线，它的入口对**无 token 请求一律 401/20090**，与 `shadow` / `enforced` 无关。
- 所以「先接线、靠 shadow 让带 token / 不带 token 混跑观察一段时间」这个窗口**不存在**（我早先在交接里说「shadow 下接线不会打成 401」是错的，以此为准）；
- rollout 顺序按 team-lead 重排的执行：**先打包「最后一个不含接线的 commit」**，接线随 T23 一起上；
- 好处：后来切强制时**没有额外冲击** —— 接了线的入口本来就已经在拦了。

---

## 1. 现状：身份是怎么被自报的（要消灭的三种写法）

| 写法 | 出现位置（实测） | 问题 |
|---|---|---|
| `X-User-Id` 请求头 | `smartqa-catalog/.../agent/support/AgentCurrentUser.java:31`（取不到就退默认用户 `0`） | 客户端填什么就是谁；默认用户 `0` 让「对我停用」等价于「全局停用」 |
| body / query 里的 `operatorUserId` | `smartqa-memory` 组织域几十个 ReqVO + `OrganizationController:105`、`TenantController:40`、`SettingsController:64/86` | 任何人把 `operatorUserId` 填成管理员 ID 就自我提权 |
| 干脆没有身份 | 会话 / 知识库 / 产物等按 `user_id` 过滤的查询，`user_id` 大量为 `NULL`（实测 `t_chat` 75 行 NULL） | 数据没有归属，谁都看得到 |

**目标**：以上三处全部换成 `AuthContext`。

---

## 2. common 提供的 API（`com.smartqa.common.auth`）

| 类 | 作用 |
|---|---|
| `AuthProperties` | 配置 `smartqa.auth.*`（jwt.secret / jwt.ttl / permit-paths / password-change-paths / login.*；**mode 已删除**） |
| `JwtTokenProvider` | HS256 签发 + 校验（零新依赖，手写 HMAC）；密钥只从环境变量读 |
| `JwtAuthFilter` | Servlet 过滤器：解析 `Authorization: Bearer <token>` 填 `AuthContext`；**无有效 token 一律拦 401/403**（`permit-paths` 除外） |
| `AuthContext` | **请求域身份上下文**（ThreadLocal）—— 各模块唯一要碰的类 |
| `OrgRoleResolver` | 组织角色解析契约，**实现方是 smartqa-memory**（查 `t_organization_member`） |
| `TokenRevocationStore` | 登出 / 改密的 token 吊销（Redis 实现；**Redis 不可用 → 一律 fail-closed 抛 503**，不再降级） |

### 2.1 `AuthContext` 方法（接线就靠这几个）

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

> ⚠️ **bigint vs varchar**：`t_user.id` 是 `varchar(64)`（既有数据里的 user_id 本来就是不透明字符串：`default-user` / `u_01daf2b30b24` / `0` / `1`）。拿 `requireUserId()` 的字符串去比 bigint 列，PG 会报 `operator does not exist: bigint = character varying` —— **bigint 列一律用 `requireUserIdAsLong()` / `requireOwnerAsLong()`**。详见下面 §2.1.1。
>
> 🔴 **选 accessor 的真实规则（2026-12-09 team-lead 纠正 —— 别只看目标列）**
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
> - 现状与未决方案见 **§2.1.1**（终态 A = 6 个 bigint 列改 varchar；本轮过渡态 B = 只发数字 id）。
> - 全仓 Long accessor 调用点清单与后果见 **§3.1 末尾的表**。

### 2.1.1 🔴 用户 ID 的形状：bigint 列 vs varchar 列（**已裁决：终态 A，本轮过渡态 B**）

**事实**（2026-12-07 实测）：
- `t_user.id` 是 `varchar(64)`；组织域那批表（`t_member` / `t_organization_member` / `t_organization.owner_user_id` / `t_audit_log.actor_user_id` …）的 user 列也是 `varchar(64)`；
- **catalog 那两列已经迁成 varchar 了**（`t_ai_agent.creator_user_id`、`t_user_favorite.user_id`）—— 方向已经走了一半；
- **还剩 6 个 bigint 列**：`t_chat.user_id`、`t_ai_artifact.owner_user_id`、`t_ai_automation.owner_user_id`、`t_ai_notification.owner_user_id`（pg_chat）、`t_ai_customer_service_file_storage.user_id`、`t_ai_customer_service_md_storage.user_id`（pg_knowledge）；
- 种子 8 个账号里**只有 `0` 和 `1` 是数字**，另外 6 个（`default-user` / `curl-user-b` / `curl-user-d` / `curl-user-joiner` / `stranger-x` / `u_01daf2b30b24`）是历史遗留的非数字 id —— **不能改**（改了引用它们的历史行全对不上）。
- 目前**没有任何注册端点**，种子脚本也只保留既有 id、不生成新 id。

**已落地的缓解（本轮过渡态 = 方案 B）**：
1. **新账号一律发数字 id** —— `deploy/db/50_auth_user.sql` 加了发号器 `seq_user_id`（从 100001 起，避开既有 0/1），种子脚本加 `--create-user`：
   ```bash
   python smartqa-auth/seed/seed_users.py --create-user t24-verify --display-name "T24 联调账号"
   # → id=100002（数字），登录名就是传入的 t24-verify，初始密码同种子，must_change_password=true
   ```
   → 新账号走 `requireUserIdAsLong()` 不会 10001。**T24 联调必须用这种数字 id 账号**（用 `default-user` / `probe` 之类会假绿或直接 10001）。
2. `AuthContext.requireOwnerAsLong(Long)` —— bigint owner 列的归属判定用它，别自己转字符串比（`"01"` vs `1` 会误判）。

> 🔴 **登录名不是「`user_<id>`」规则**（2026-12-10 qa 实测纠正，我原来说错了）—— **登录名就是 `t_user.username` 这一列**：
> `--create-user <名字>` 用**传入的名字**（`t24-verify`，**不是** `user_100002`）；
> 只有「从既有数据派生」的种子账号才是 `user_<id>` 形态（`user_0` / `user_default-user` / `user_stranger-x`），
> 既有数据里本来就带 username 的会**沿用**（`u_01daf2b30b24` → `probe`）。
> **别按 `user_<id>` 硬猜** —— 猜错会拿到 401/20092「用户名或密码不正确」，然后被误判成「密码不对 / 账号没复位」。
> 拿不准就查库：`select id, username from t_user;`

**裁决（team-lead，2026-12-07）**：
| 方案 | 状态 | 做法 / 代价 |
|---|---|---|
| **A（终态）** | **方向已定，DDL 放下一轮** | 剩余 6 个 bigint 列 `ALTER … TYPE varchar(64)`，全仓统一用 `requireUserId()` / `requireOwner(String)` 字符串比。代价：2 个库 6 列 DDL + chat/knowledge 的 DO 类型与比较改字符串；**DDL 与代码必须同时落**（否则 `bigint = character varying`）；本轮只剩 T24 一个部署窗口，不塞跨库 DDL |
| **B（本轮过渡态）** | **生效中** | 保持 bigint，只发数字 id。代价：6 个 legacy 非数字账号在 bigint 列功能上仍是 400/10001；「id 必须数字」这条约束要一直守着 |

> 过渡期口径：**新账号（数字 id）全功能可用；legacy 非数字账号在剩余 6 个 bigint 列的功能上是 400/10001**，等下一轮方案 A 落地后消失。
> 下一轮做 A 时：`requireUserIdAsLong()` / `requireOwnerAsLong(Long)` 建议保留但标 deprecated，全仓改完再删。

### 2.2 错误码（20090-20099 段，arch-api 已批准）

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

## 3. 逐模块配方

### 3.1 通用四步（所有模块都一样）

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
> 规则见 §2.1 的那条纠正；本轮所有 Long accessor 调用点（2026-12-09 全仓复核）：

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

### 3.2 smartqa-catalog（智能体 / 工具箱 / 模型）

- `AgentCurrentUser`（`smartqa-catalog/.../agent/support/AgentCurrentUser.java`）：`id()` / `name()` 用
  `AuthContext.requireUserId()`（**String**）/ `AuthContext.current().displayName()`；**删掉 `X-User-Id` 头读取和 `DEFAULT_USER_ID = 0` 兜底**（`0` 现在是一个真实存在的种子账号，但「取不到就当 0」必须去掉）。
- `t_ai_agent.creator_user_id` / `t_user_favorite.user_id` **已经迁成 varchar**（be-catalog-agent 在 T17 里把 DDL 和代码一起改了）
  → 用 `requireUserId()` / `requireOwner(String)`，**不挑账号形状**（`default-user` 这类账号也能用）。
- 「只能改自己创建的智能体」→ `AuthContext.requireOwner(agent.getCreatorUserId())`（String）。
- 🔴 **DDL 与代码必须同批部署**：只改代码不改列（或反之）会直接 `operator does not exist: bigint = character varying` → 500。
  2026-12-09 那次 500 就是「列已迁、线上跑的还是旧包」。
- 工具箱（`t_toolbox_*`）当前没有 user 维度：**先只加登录要求**（入口 `requireUserId()`），别顺手造归属字段。

### 3.3 smartqa-memory · 组织域（`/v13/org|member|tenant|audit|apikey|settings/**`）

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

### 3.4 smartqa-memory · 会话域（`/v13/chats/**`、`/chat/**`）

- `t_chat.user_id` 是 bigint → `requireUserIdAsLong()`；列表 / 详情 / 删除 / 改名的 SQL 都要带 `user_id` 过滤。
- 历史数据里 `t_chat.user_id` 大量为 `NULL`（实测 75 行）：**NULL 的行归属谁要显式决定**（建议：归属到种子账号 `0`，并在报告里写明条数），不要让它继续「谁都看得到」。
- 跨服务（chat ↔ memory）不要互传身份头，改用 `AuthContext`。

### 3.5 smartqa-chat（核心对话 / 自动化 / 产物 / 通知）

- 自动化 / 通知 / 产物的 `owner_user_id` 是 bigint → `requireUserIdAsLong()`；产物列表要按 owner 过滤（契约里「产物归属过滤」那条）。
- **SSE**（`/chat/completion`）：token 走 `Authorization` 头（前端用 `fetchEventSource`，能带请求头）。流式输出在别的线程写，`AuthContext` 不会自动跟过去 —— 需要身份的地方用 `runWith`。
- 自动化「授权记录」这类跨用户资源：先查授权再 `requireOwner` / 角色校验。

### 3.6 smartqa-knowledge / smartqa-media

- `t_ai_customer_service_file_storage.user_id` / `t_ai_customer_service_md_storage.user_id` 是 bigint（实测全 NULL）→ 用 `requireUserIdAsLong()`；上传时把 `user_id` 写进去（**不再写 NULL**），查询按 `user_id` 过滤。
- 知识库列表 / 文件夹树如果现在是全局可见，接线时至少保证「写操作要登录 + 归属校验」，读操作按产品口径决定。

---

## 4. 哪些端点必须要求登录

**规则**：除了下面三类，**全部**端点都要登录。

| 免登录 | 路径 | 为什么 |
|---|---|---|
| 登录接口 | `/v1/auth/login` | 没登录的人要能登录 |
| 服务间内部接口 | `/internal/**` | 服务间调用不带用户 token（网关已在公网侧 403 挡掉） |
| 运维端点 | `/actuator/**`、`/error` | 健康检查 / 指标 / Spring 错误转发 |

清单在公共配置 `smartqa.auth.permit-paths`（`application-common.yml`，所有服务共享）。**要加免登录路径，找 be-auth 改公共配置**，别在自己模块里私开洞。

「初始密码还没改」时额外只放行 `/v1/auth/password`、`/v1/auth/me`、`/v1/auth/logout`（`smartqa.auth.password-change-paths`）。

---

### 4.1 模块级闸门的标准做法（knowledge / media / catalog 已落地）

三个模块各自加了一套「必须登录」的模块级闸门，做法统一：

- `support/AuthRequiredInterceptor` + `config/XxxWebMvcConfig`（`addPathPatterns("/**")`），
  **放行名单读公共配置 `smartqa.auth.permit-paths`** —— 要加免登录路径找 be-auth 改 `application-common.yml`，**别在模块里私开洞**；
- **一个模块只放一个**（agent 端点各自再显式 `requireUserId()` / `requireOwner()`，双层不冲突）；
- ⚠️ 比路径前**先剥掉 context path**：否则部署在子路径下时 `/internal/**` 会被误拦（be-catalog-toolbox 实测并写进单测）；
- **`/internal/**` 必须始终放行** —— 服务间调用不带用户 token；
- 🔴 **CORS 预检（OPTIONS）必须放行** —— 2026-12-09 T24 实测：闸门对预检也调 `requireUserId()`，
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

> 下一轮由 be-auth 收口到 `com.smartqa.common.auth`（三个模块各 ~60 行重复实现），模块侧换成公共实现即可。

---

## 5. 前端要做什么（fe-api / fe-views）

1. 登录页调 `POST /v1/auth/login`（`{username, password}`），拿到 `{token, tokenType:"Bearer", expiresAt, mustChangePassword, user}`。
2. **所有请求**加 `Authorization: Bearer <token>`（SSE 用 `fetchEventSource` 的 `headers`，**不要**把 token 放 query —— URL 会进日志 / Referer / 浏览器历史）。
3. 401（`20090` / `20091`）→ 清 token 跳登录页；403 + `20094` → 跳强制改密页；403 + `20097` / `20069` → 提示无权限。
4. `mustChangePassword=true` 时先跳改密页，改完（`POST /v1/auth/password`）**重新登录**（改密会吊销该用户全部旧 token）。
5. 登出调 `POST /v1/auth/logout`（服务端吊销 token），再清本地存储。

---

## 6. 网关要做什么（T11）

1. 加一条 route（照现有 5 条的写法，成对写 `/xxx` 和 `/api/xxx`）：

```yaml
- id: auth
  uri: lb://smartqa-auth
  predicates:
    - Path=/v1/auth/**,/api/v1/auth/**
  filters:
    - RewritePath=/api/(?<seg>.*), /${seg}
```

2. `RemoveRequestHeader` 剥掉客户端身份头：`X-User-Id` / `X-User-Name` / `X-Auth-*` / `X-Operator-Id` —— **留着它们等于允许自报身份**。
3. `Authorization` 头要**原样透传**（默认就是透传，别加 `RemoveRequestHeader=Authorization`）。

> ⚠️ 网关**不依赖 smartqa-common**，所以网关自己不做 token 校验；鉴权在各服务里做。服务端口：`smartqa-auth` = **8088**。

---

## 7. 【历史】shadow → enforced 切换（be-auth，T23/T24，**已完成**）

> 🔴 **本章是历史记录**：切换已在 T24 完成（#25 复验 7/7 绿），**shadow 分支已于 2026-12-09 删除**
> （`AuthMode` 枚举、`smartqa.auth.mode` 配置项、过滤器里「只解析不拦」的分支全部移除）。
> **现在没有这个开关**；回滚只能**换回上一个包/镜像**。下面保留原文以便追溯。

1. 所有模块接线完成（`be-*` 身份接线任务全绿）+ 前端带 token。
2. 环境变量给所有服务同一把密钥：`SMARTQA_AUTH_JWT_SECRET`（≥ 32 字符），~~`SMARTQA_AUTH_MODE=enforced`~~（**该开关已删除**）。
   - **两个来源都没有** / 短于 32 字符 → **启动直接失败**（故意这样，避免「假鉴权」）。
     密钥的两个来源:① 环境变量 `SMARTQA_AUTH_JWT_SECRET`(优先);② 源码树的 `application-local.yml`
     (经 `--spring.config.additional-location=file:<模块>/src/main/resources/` 读,profile=local 生效)。
     🔴 **不是「没导出环境变量就失败」** —— 2026-12-10 qa 实测:不注入环境变量 auth 照样起来。
3. 联调验证清单：无 token 请求 → 401/20090；坏 token → 401/20091；登出后旧 token → 401/20091；初始密码未改 → 403/20094；改密后旧 token 失效；连续失败 5 次 → 429/20098（锁定 15 分钟）；Redis 停掉 → 请求 / 登出 / 改密一律 503/20099（且改密**不生效**）；`/internal/**` 不受影响；SSE 正常；CORS 预检（OPTIONS）不被拦；`t_audit_log` 里能看到 `auth.login` / `auth.logout` / `auth.password_change` 三类记录。
4. ~~**验证通过后删掉 shadow 分支**~~ ✅ **已做**（2026-12-09，commit 见 §9）：`AuthMode` 枚举、`smartqa.auth.mode` 配置、过滤器与吊销/防爆破里的 mode 分支全部删除。

### 7.1 🔴 Redis 是**硬依赖**（team-lead 裁决：接受）

Redis 不可用 = **带 token 的请求、登录、登出、改密全部 503**（`AUTH_SERVICE_UNAVAILABLE`/20099）。
这是刻意的「安全优先于可用性」：查不到吊销记录就放行，等于登出 / 改密在 Redis 抖动期间完全失效。
> 网关本来就已经用 Redis 做限流，所以这不是**新增**的单点 —— 但要把这条写进值班手册。

**应急口径（Redis 故障时）** —— 🔴 **2026-12-09 更新：shadow 开关已删除，原来的「切回 shadow」不可用**
1. **首选：恢复 Redis**（鉴权链路依赖它；网关本来也用它做限流）。
2. 实在要「先恢复可用性」：只能**换回含 shadow 分支的上一个包/镜像**（`dfbbe8f` 及之前）并重启 ——
   ⚠️ 那是**降级到无鉴权**，等于回到本轮之前的状态，窗口要尽量短且必须留记录；
   **不要**指望改环境变量（`SMARTQA_AUTH_MODE` 已不存在）。
3. 恢复后重新部署当前包 + 重启。

### 7.2 🔴（**已满足**）切强制前的另一条硬前置：**空间 / 组织域的成员数据必须先补上**

qa 查库（只读）确认：`t_member` **活成员行 0**（全表 1 行且已软删）、`t_organization` **3 行全软删**、`t_member` 没有 `organization_id` 列 → 可挂的空间只有 `t_tenant.id=2` 一个，org 域一个活组织都没有；而 `t_tenant.owner_user_id` **不授予任何权限**（`requireTenantAdmin` → `requireTenantMember`，没成员行直接 20069）。

**后果**：切到 enforced 之后，**空间域和 org 域会对所有账号 403 —— 包括全部种子账号和 `t24-verify`**。那不是「功能受限」，是**登进去什么都做不了**。

> ✅ **用户已授权「项目未上线，数据和配置可改」**（2026-12-07），所以这条前置的阻塞已解除：
> qa 正在执行 `tools/qa/bootstrap-member-rows.sql`（幂等、带执行前快照 / 执行后核对 / 回滚语句）。
> **T23 的放行条件 = 该脚本执行完且核对通过**；在此之前不要切 enforced —— 否则等于把「全员 403」当成正式状态交付。

> ⚠️ 提醒：接线本身已经是拦截点（见 §0.1），所以「不切 enforced」并不能避免 401 —— 它只能避免「把 401 当成系统正式状态交付」。

### 7.3 T24 必探：**knowledge 的 28 条端点在 8084(api) 和 8087(worker) 上都有**

**已确认的事实**（2026-12-07，be-knowledge 在两个进程都重启完之后实测 + 我核代码）：
- `KnowledgeWorkerApplication` 的 `scanBasePackages = {"com.smartqa.knowledge", "com.smartqa.common"}`
  → **controller 会注册**（类上没有 `role` 条件，只有 MQ 的 3 个类有）、**`JwtAuthFilter` 也会生效**；
- 实测：`GET 8087/v1/knowledge-bases/list` → **200**、`GET 8084/v1/knowledge-bases/list` → **200**；
  旧路径 `/customer-service/knowledge-base/list` 在**两个端口都 404**（T10 已迁到 `/v1/**`）。
- 即 **worker 和 api 是同一个 jar，HTTP 表面不按 role 分** —— `KnowledgeWebMvcConfig` + `AuthRequiredInterceptor`
  在两个进程里都会装配 → **T23 接线上线后，8087 的端点同样是 401/20090**。

> ⚠️ **方法论（be-knowledge 踩过并更正）**：黑盒探测**必须先确认被探进程跑的是哪个 build / 启动时间**。
> 她第一次探在 qa 的重启窗口里，拿到「8084 有旧路径、8087 没有」的**瞬时混合画面**，误判成「worker 不注册 controller」。
> 一次瞬时不一致不能当结构性事实 —— 探之前先看进程启动时间与包的 commit。

**T24 口径**：
- knowledge 的 28 条**在 8084 和 8087 都要探**（只探 8084 会漏掉 worker 那一半）；
- 接上 T23 之后，**8087 也应是 401/20090**；**8087 出现 200 就是未受保护的旁路** —— 它比 8084 更值得盯，
  因为 worker 的定位是「只干活」，暴露 HTTP 表面本来就多余。

**下一轮建议**（本轮不做，避免在验证窗口动 knowledge）：给 worker 设 `spring.main.web-application-type=none`
（be-knowledge 倾向这条：更彻底，连 actuator 都不出，与「worker 只干活」的定位一致），
或给 controller 加 `@ConditionalOnProperty(prefix="app.knowledge", name="role", havingValue="api")`。
⚠️ 改之前先确认**没有运维脚本依赖 8087 的 HTTP**。

### 7.4 T24 日志判读速查（别把鉴权问题当抖动）

| 现象 | 先看什么 | 根因 |
|---|---|---|
| **归档没写 / 历史读不到，但对话正常** | `[memory-client] … <状态码>` | **401** → 各服务的 `SMARTQA_AUTH_JWT_SECRET` 不一致 / token 过期（**不是**记忆服务抖动）；其它 4xx/5xx 才是记忆服务本身的问题 |
| 上游返回 401，接口却回 200 / 空结果 | 调用方的 catch 分支 | 有人把异常降级了。**已核：common 的 `HttpRetrievalClient` 不吞**（401 直接抛到接口层）；**media 也不吞** —— 9 个 catch 全部重抛 → 5xx，不会静默变 200（`ImageModelRegistry` 根本不发 HTTP）。⇒ **本轮不存在「上游 401 却假成功」的地方**；真出现了再按调用方 catch 查 |
| 8087 上无 token 拿到 200 | §7.3 | 旁路（worker 与 api 同一 jar、同一闸门，应同为 401/20090） |
| 同一账号不同模块拿到不同码 | 按端点区分 | 非数字 id 账号：会话端点 **400/10001**、自动化那半 **403/20097** —— 方案 A 落地前是预期行为，不是回归 |

> `HttpMemoryClient` 的失败日志**只打状态码 + 异常 message**，**不含 token**（`RestClientResponseException` 的 message 不带请求体）；
> 兜底还有 `LogRedactor` 的 `authorization` 键名 + JWT 三段式值替换。

> 🔴 **看到 401 绝不要去查「是不是没带 token」**（be-memory-chat 确认的精确语义）：
> memory 侧**只在「带了 `Authorization` 但解析不出 principal」时才回 401/20091**；**完全没带 → 200（记无主）**。
> 所以 401 只有一个含义：**chat 侧转发了 token，但 memory 侧验不过** → 查各服务的 `SMARTQA_AUTH_JWT_SECRET` 是否一致、
> token 是否过期 / 已被登出或改密吊销。
>
> 归档路径的失败会被 `ChatTurnRecorder` 吞掉、只记 WARN、**对话照常** —— 这正是「状态码必须出现在日志里」的原因。

> ⚠️ **502 ≠ 调用方参数写错**（be-knowledge 的精度点）：media 调厂商时，上游 **HTTP 级 401**（如厂商 api-key 无效）
> 会落成 **502**（`TtsException.upstreamStatus` 装的是**响应体里的业务码**，HTTP 401 时它是 null）——
> 这是有意的分类（调用方请求没问题、是上游挂了 → Bad Gateway 比 Bad Request 贴切）。
> **看到 502 别去查前端参数**，先看是不是上游密钥/额度问题。

### 7.5 T24 执行顺序（qa 照做 · 我不起服务）

**前置已核（2026-12-09 实测）**
- `t_user` 9 个账号，含联调账号 **`t24-verify`（id=100002，数字 id）**；全员 `must_change_password=true`
- 唯一活跃组织「默认组织」owner = 100002；`t_organization_member` 只有一条 live 行（100002 / admin / active）
  → `requireOrgRole` 对 100002 可用；其它账号在组织端点会 403/20069（预期）
- `t_member`：9 个账号都是 tenant 2 的 active admin
- 网关 route `v1-auth` → `lb://smartqa-auth` **已存在**；实测 `GET /v1/auth/login` = **503**（路由通、服务没起）
- `smartqa-auth` **已打包**：`smartqa-auth/target/smartqa-auth-0.0.1-SNAPSHOT-exec.jar`
  （`mvn -o -pl smartqa-auth -am -DskipTests package`）

**步骤**
1. **先起 auth**（不起它，网关 `/v1/auth/**` 全 503，登录不可用）：
   ```
   set SMARTQA_AUTH_JWT_SECRET=<≥32 字符随机串>
   java -jar smartqa-auth/target/smartqa-auth-0.0.1-SNAPSHOT-exec.jar ^
        --spring.config.additional-location=file:smartqa-auth/src/main/resources/
   ```
   ✅ `deploy/start-all.sh` 与 `docker-compose.services.yml` **已含 auth**（8088；密钥两个来源:环境变量 / 源码树 `application-local.yml`,**两个都没有**或短于 32 字符才启动失败）。
2. 确认注册进 Nacos：网关 `GET /v1/auth/login` 从 **503 → 405**（GET 不支持）= 通了。
3. 7 个服务统一设 `SMARTQA_AUTH_JWT_SECRET`（**必须是同一把**），**然后重启**。
   🔴 **两个来源都没有**（环境变量 + 源码树 `application-local.yml`）/ 短于 32 字符 → **启动直接失败**（故意的，避免「假鉴权」上线）；**没有 shadow 可以退**。
4. 用 `t24-verify` / `SmartQA@2026` 登录 → `mustChangePassword=true` →
   **必须先 `POST /v1/auth/password` 改密并重新登录**，否则所有业务端点都是 **403/20094**（不是接线坏了）。
5. 跑 §7 联调清单 + §7.4 日志判读；**停一次 Redis** 验 503（§7.1）。
6. ~~全绿后告诉 be-auth 删 shadow 分支~~ ✅ **已完成**（2026-12-09，#25 复验 7/7 绿之后）。

**回滚**：🔴 **没有 shadow 开关可切了** —— 只能**换回上一个包/镜像** + 重启（见 §7.1）。

> ⚠️ **T24 实测踩到的两个运维坑（重启/复验时必看）**
> 1. **worker(8087) 必须用独立的日志文件** —— 它和 knowledge api(8084) 是同一个 jar 的两个进程，
>    如果两者的 `1> logs\xxx.log` 指向**同一个文件**，Windows 下第二个进程打不开（文件被占用）→ **worker 静默起不来**
>    （2026-12-09 两次都是这个原因，表现为 8087 `ECONNREFUSED`、日志里什么都没有）。
>    启动脚本里给 worker 单独一份 `t24-worker.log / .err`。
> 2. **预检要直连探，且别把「200 但没有 ACAO」当缺陷** —— 修完闸门后 catalog / knowledge / worker / media
>    直连 `OPTIONS` 都是 **200**（修前 500），但**只有 chat 带 `Access-Control-Allow-Origin`**。
>    🔴 **别以为「网关会补 CORS 头」**（2026-12-09 be-knowledge 核实，仓库里没有依据）：
>    `grep -rn "Cors|cors"` 在 `smartqa-gateway` 与 `smartqa-common` 的 Java 源码里**零命中**，
>    全仓 `globalcors` 也零命中；`app.cors.*`（`application-common.yml`）的**唯一读者是 chat 的 `CorsConfig`**，
>    knowledge / media / catalog / worker **本来就不发 CORS 头**。
>    当前前端走 `/api` **同源**（dev 走 vite proxy、生产走 nginx 剥前缀），**正常链路根本不产生跨域请求**；
>    生产若前面有 nginx 补头，**仓库里看不到，需要时直接问运维**。
>    经网关探到的 200 是**网关代答**的，不算数 —— 验收必须直连各服务端口。
>    （另：网关**不依赖 common**，所以它也**没有 `ApiExceptionHandler`** —— 描述跨服务行为时别把它当成有业务异常处理的服务。）
> 3. 全量包现在可以正常打：`mvn -o -DskipTests package`（会编译测试）在 `48b2838` 之后 **11 模块全 SUCCESS**
>    （integration-tests 的 `ChatMapper` 签名已补齐）。
> 4. 🔴 **别因为「直连没有 ACAO」就顺手给其它模块加 `CorsConfig`** —— CORS 是**安全控制**，
>    而当前部署**不需要**（前端 `/api` 同源）；be-knowledge 已明确不给 knowledge / media 加。
>    真要放开跨域必须是有意识的决策（放开 = 把接口暴露给任意站点），不是「看到没头就补一个」。
> 5. **单测想覆盖真实预检链：standalone MockMvc 不行** —— 它没有 `HttpRequestHandlerAdapter`，
>    预检链走不完（报 `No adapter for handler [PreFlightHttpRequestHandler]`），而**真实 DispatcherServlet 默认会注册一个**；
>    要测真实链就用 `webAppContextSetup` + `@EnableWebMvc`（be-knowledge `65b1429` 的做法）。

---

## 8. 坑（踩过的 / 故意这么设计的）

| 坑 | 说明 |
|---|---|
| **ThreadLocal 不跨线程** | SSE 异步写、`@Async`、RocketMQ 消费线程里 `AuthContext` 是空的 → 用 `runWith` 手动带；过滤器在 `finally` 里清空，线程复用不会串味 |
| **（历史）`shadow` 拦不住 `requireUserId()`** | 见 §0.1：当时模式只管过滤器那一层；模块一旦接线，无 token 请求就是 401/20090。**现在过滤器也一律强制，shadow 已删除** |
| **DDL 改了列类型，代码必须同批部署** | 2026-12-07 实测踩过：catalog 那两列先 `ALTER` 成 varchar（无损、方向对），但线上包还是旧 mapper（`CAST(0 AS bigint)`）→ `operator does not exist: character varying = bigint`，**线上 catalog 直接 500**。中间那个窗口就是故障。改真库结构前先报 lead、确认没有人在基于旧结构跑，然后**代码与 DDL 同批落地** |
| **bigint 列必须用 Long** | 见 §2.1 的提醒，PG 不做隐式 `bigint = varchar` |
| **别把角色写进 token** | 角色会变（升 / 降级 / 被移出组织），写进 token 要等过期才生效 → `requireOrgRole` 每次请求现查 |
| **登录 / 改密接口不许加 `@ApiOperationLog`** | 那个切面打印完整入参 = 明文密码进日志 |
| **Redis 不可用 → 一律 fail-closed** | 吊销查不了 / 失败次数记不了就拒绝（请求 503、登出 503、改密 503 且**密码不会改**）。🔴 以前 shadow 模式会降级放行，**现在没有 shadow 了**。Redis 是**硬依赖**，应急口径见 §7.1 |
| **登录防爆破按登录名计数** | 窗口内失败 `smartqa.auth.login.max-attempts`（默认 5）次就锁 `lock-duration`（默认 15 分钟），锁定期间**不管密码对不对**一律 429；登录成功清零。⚠️ **已知代价（本轮接受现状）**：攻击者能故意把某个账号锁住 15 分钟（DoS）。下一轮的缓解选项：① 加 IP 维度（要网关传真实 IP，需额外接线）；② 调小 `smartqa.auth.login.lock-duration`（已经是配置项）。**绝不能**为了缓解它改成「密码正确就放行」—— 那等于没有防爆破 |
| **登录 / 登出 / 改密都写 `t_audit_log`** | auth 模块自己写（`AuthAuditMapper`，不依赖 memory 的 AuditLogService，避免跨模块依赖）；action = `auth.login` / `auth.logout` / `auth.password_change`，details 里**只有登录名和失败原因，绝不含密码 / token**；写审计失败只 ERROR 不阻断业务 |
| **token 只认 `Authorization` 头** | 不认 query 参数（URL 会泄露）；前端 SSE 用 `fetchEventSource` 没问题 |
| **登录失败不区分「用户不存在 / 密码错」** | 统一 20092，防用户名枚举；用户不存在时也会走一次 BCrypt 比对，防时序侧信道 |
| **`t_user.id` 是 varchar(64)** | 既有 user_id 原样保留（种子脚本不换 ID）；新用户用 `u_` + 随机十六进制 |
| **种子账号共用初始密码** | `must_change_password = true`，除改密类端点外一律 403；上线前必须逐个改密 |

---

## 9. 本轮已落地的东西（供核对）

| 项 | 位置 |
|---|---|
| 表结构 | `deploy/db/50_auth_user.sql`（库 `pg_chat`，表 `t_user`）—— 已在真库执行 |
| 种子脚本 | `smartqa-auth/seed/seed_users.py`（幂等；`--dry-run` 可预览）—— 已执行，8 个账号 |
| 新模块 | `smartqa-auth`（`/v1/auth/login|me|logout|password`，端口 8088，根 pom 已加 module） |
| common | `com.smartqa.common.auth.*`（AuthProperties / JwtTokenProvider / JwtAuthFilter / AuthContext / OrgRoleResolver / TokenRevocationStore / RedisTokenRevocationStore / AuthContextInitializer） |
| 错误码 | `ResponseCodeEnum` 新增 20090–20099（只加不改） |
| 公共配置 | `application-common.yml` 新增 `smartqa.auth.*`（密钥只走环境变量；`login.*` 是防爆破参数） |
| 登录防爆破 | `smartqa-auth/.../service/LoginAttemptGuard.java`（Redis 失败计数 + 锁定窗口） |
| 鉴权审计 | `smartqa-auth/.../domain/mapper/AuthAuditMapper.java` + `service/AuthAuditWriter.java`（直写 `t_audit_log`） |
| 测试 | common 37 + 1 条门禁 + auth 24 个，全绿 |

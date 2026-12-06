# AUTH-WIRING-GUIDE —— 各模块身份接线配方

> **归属**：be-auth（T02 鉴权基础） · **日期**：2026-12-06
> **适用**：所有 `be-*` 模块 owner（身份接线任务 T17–T23）、前端（fe-api / fe-views）、网关（T11）
> **前置**：本文件描述的鉴权基础已经落地并编译通过；各模块**只需要改「身份从哪来」**，不用自己造鉴权。

---

## 0. 三句话版本

1. **身份只从 `AuthContext` 取**：`X-User-Id` 请求头、body/query 里的 `operatorUserId` **一律不再作为身份依据**（字段可以留着兼容，但不许再读它做判断）。
2. **要登录的接口用 `AuthContext.requireUserId()`**（bigint 列用 `requireUserIdAsLong()`）；「只能动自己的东西」用 `requireOwner(...)`；组织角色用 `requireOrgRole(...)`。
3. **模式开关在公共配置里**：`smartqa.auth.mode=shadow`（只解析不拦，迁移期）/ `enforced`（真拦）。接线期间保持 `shadow`，全部接完 + 前端带上 token 后由 be-auth 切 `enforced`（T23）。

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
| `AuthProperties` | 配置 `smartqa.auth.*`（mode / jwt.secret / jwt.ttl / permit-paths / password-change-paths） |
| `JwtTokenProvider` | HS256 签发 + 校验（零新依赖，手写 HMAC）；密钥只从环境变量读 |
| `JwtAuthFilter` | Servlet 过滤器：解析 `Authorization: Bearer <token>` 填 `AuthContext`；enforced 下拦 401/403 |
| `AuthContext` | **请求域身份上下文**（ThreadLocal）—— 各模块唯一要碰的类 |
| `OrgRoleResolver` | 组织角色解析契约，**实现方是 smartqa-memory**（查 `t_organization_member`） |
| `TokenRevocationStore` | 登出 / 改密的 token 吊销（Redis 实现，Redis 挂了降级为不吊销 + WARN） |

### 2.1 `AuthContext` 方法（接线就靠这几个）

| 方法 | 返回 | 没登录时 | 用途 |
|---|---|---|---|
| `requireUserId()` | `String` | 抛 `AUTH_REQUIRED`(20090/401) | **默认用这个**。组织域 / 审计 / 字符串 `user_id` 列 |
| `requireUserIdAsLong()` | `Long` | 抛 401；ID 不是数字抛 `PARAM_NOT_VALID`(10001/400) | `user_id` 是 **bigint** 的表（`t_chat` / `t_ai_agent` / `t_user_favorite` / `t_ai_customer_service_*` / `t_ai_artifact.owner_user_id` …） |
| `currentUserId()` | `String`（可 null） | 返回 `null` | **只给审计日志用**（`t_audit_log.actor_user_id` 允许为空；别编假 ID） |
| `requireOwner(ownerUserId)` | 当前用户 ID | 抛 401；owner 对不上抛 `AUTH_PERMISSION_DENIED`(20097/403) | 「只能改 / 删 / 看自己的东西」——**先查资源再比 owner** |
| `requireOrgRole(orgId, roles...)` | 该用户角色 | 抛 401；不是成员 / 角色不够 / 解析器没接线抛 `ORG_PERMISSION_DENIED`(20069/400) | 组织域角色校验 |
| `isAuthenticated()` / `current()` / `find()` | — | — | 需要「匿名也放行」的只读接口（尽量少用） |
| `runWith(principal, runnable)` | — | — | 跨线程带身份（`@Async` / SSE 异步写 / MQ 消费） |

> ⚠️ **bigint vs varchar**：`t_user.id` 是 `varchar(64)`（既有数据里的 user_id 本来就是不透明字符串：`default-user` / `u_01daf2b30b24` / `0` / `1`）。拿 `requireUserId()` 的字符串去比 bigint 列，PG 会报 `operator does not exist: bigint = character varying` —— **bigint 列一律用 `requireUserIdAsLong()`**。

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

### 3.2 smartqa-catalog（智能体 / 工具箱 / 模型）

- `AgentCurrentUser`（`smartqa-catalog/.../agent/support/AgentCurrentUser.java`）：`id()` / `name()` 改成
  `AuthContext.requireUserIdAsLong()` / `AuthContext.current().displayName()`；**删掉 `X-User-Id` 头读取和 `DEFAULT_USER_ID = 0` 兜底**（`0` 现在是一个真实存在的种子账号，但「取不到就当 0」必须去掉）。
- `creator_user_id` / `t_user_favorite.user_id` / `disabled_by_me` 都是 bigint → 用 `requireUserIdAsLong()`。
- 「只能改自己创建的智能体」→ `AuthContext.requireOwner(agent.getCreatorUserId())`。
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

## 7. shadow → enforced 切换（be-auth，T23）

1. 所有模块接线完成（`be-*` 身份接线任务全绿）+ 前端带 token。
2. 环境变量给所有服务同一把密钥：`SMARTQA_AUTH_JWT_SECRET`（≥ 32 字符），`SMARTQA_AUTH_MODE=enforced`。
   - enforced + 密钥没配 → **启动直接失败**（故意这样，避免「假鉴权」）。
3. 联调验证清单：无 token 请求 → 401/20090；坏 token → 401/20091；登出后旧 token → 401/20091；初始密码未改 → 403/20094；改密后旧 token 失效；`/internal/**` 不受影响；SSE 正常；CORS 预检（OPTIONS）不被拦。
4. **验证通过后删掉 shadow 分支**（`AuthMode.SHADOW` + `JwtAuthFilter` 里那条「只解析不拦」的分支），不留长期开关。

---

## 8. 坑（踩过的 / 故意这么设计的）

| 坑 | 说明 |
|---|---|
| **ThreadLocal 不跨线程** | SSE 异步写、`@Async`、RocketMQ 消费线程里 `AuthContext` 是空的 → 用 `runWith` 手动带；过滤器在 `finally` 里清空，线程复用不会串味 |
| **bigint 列必须用 Long** | 见 §2.1 的提醒，PG 不做隐式 `bigint = varchar` |
| **别把角色写进 token** | 角色会变（升 / 降级 / 被移出组织），写进 token 要等过期才生效 → `requireOrgRole` 每次请求现查 |
| **登录 / 改密接口不许加 `@ApiOperationLog`** | 那个切面打印完整入参 = 明文密码进日志 |
| **Redis 挂了 = 不吊销（fail-open）** | 登出 / 改密的吊销记录写不进去时会打 WARN 并放行；这是有意的取舍（不让 Redis 抖动把全线打成 401），但要监控这条 WARN |
| **token 只认 `Authorization` 头** | 不认 query 参数（URL 会泄露）；前端 SSE 用 `fetchEventSource` 没问题 |
| **登录失败不区分「用户不存在 / 密码错」** | 统一 20092，防用户名枚举；用户不存在时也会走一次 BCrypt 比对，防时序侧信道 |
| **`t_user.id` 是 varchar(64)** | 既有 user_id 原样保留（种子脚本不换 ID）；新用户用 `u_` + 随机十六进制 |
| **种子账号共用初始密码** | `must_change_password = true`，enforced 下除改密类端点外一律 403；上线前必须逐个改密 |

---

## 9. 本轮已落地的东西（供核对）

| 项 | 位置 |
|---|---|
| 表结构 | `db/50_auth_user.sql`（库 `pg_chat`，表 `t_user`）—— 已在真库执行 |
| 种子脚本 | `smartqa-auth/seed/seed_users.py`（幂等；`--dry-run` 可预览）—— 已执行，8 个账号 |
| 新模块 | `smartqa-auth`（`/v1/auth/login|me|logout|password`，端口 8088，根 pom 已加 module） |
| common | `com.smartqa.common.auth.*`（AuthProperties / JwtTokenProvider / JwtAuthFilter / AuthContext / OrgRoleResolver / TokenRevocationStore / RedisTokenRevocationStore / AuthContextInitializer） |
| 错误码 | `ResponseCodeEnum` 新增 20090–20097（只加不改） |
| 公共配置 | `application-common.yml` 新增 `smartqa.auth.*`（密钥只走环境变量） |
| 测试 | common 31 个 + auth 3 个，全绿 |

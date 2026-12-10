# 登录鉴权

> 登录 → JWT → 身份 → 吊销。

```mermaid
sequenceDiagram
    autonumber
    participant FE as 前端
    participant GW as 网关
    participant AU as auth :8088
    participant R as Redis
    participant PG as PostgreSQL

    FE->>GW: POST /v1/auth/login {username, password}
    GW->>AU: 转发（剥身份 header）
    AU->>R: 查这个登录名的失败次数
    AU->>PG: 查 t_user
    AU->>AU: BCrypt 校验 + 签 JWT（HS256）
    alt 密码错
        AU->>R: 失败计数 +1（超阈值锁 15 分钟）
        AU-->>FE: 401
    else 密码对
        AU->>R: 清零失败计数
        AU-->>FE: 200 {token, expiresAt, mustChangePassword}
    end

    Note over FE,AU: 之后每个请求都带 Authorization: Bearer <token>
    FE->>GW: GET /v1/members/list
    GW->>GW: 剥掉客户端自报的身份 header（X-User-Id 等）
    GW->>AU: 转发
    AU->>AU: AuthContext.requireUserId()（没 token → 401）
    AU-->>FE: 200
```

## 几条规则

| 规则 | 说明 |
|---|---|
| 身份只从 JWT 来 | `X-User-Id` 请求头、body 里的 `operatorUserId` **一律不作数**（网关会剥掉，业务层也不读） |
| 鉴权一律强制 | 没有「观察模式」；无有效 token 一律 401（permit-paths 除外） |
| 吊销存储不可用 → 503 | fail-closed：Redis 挂了就登出失败，不放行 |
| 登出 / 改密 → 旧 token 作废 | 吊销记录落在 Redis，TTL = token 剩余寿命 |
| 登录防爆破按**登录名**计数 | 失败 5 次锁 15 分钟（可以被人恶意锁号，所以窗口别设太长） |
| 初始密码没改 → 只能改密 | `mustChangePassword=true` 时只放行改密 / 查自己 / 登出 |

## 排查

| 现象 | 多半是 |
|---|---|
| 登录返回 **503**（不是 401） | `smartqa-auth` 没起 —— 网关 `lb://smartqa-auth` 找不到实例 |
| 登录返回 401 + 20090 | 密码错 / 账号不存在（注意：401 和 20090 是两回事） |
| 登录返回 401 + 20091 之类 | 账号被锁（失败次数超阈值） |
| 带 token 访问还是 401 | token 过期或已被登出/改密吊销 |

## 相关

- 逐模块接线配方（新增模块怎么接身份）：[`../api/auth.md`](../api/auth.md)
- 哪些端点要登录：同上的「哪些端点必须要求登录」一节
- 端点清单里的鉴权标记：[`../api/endpoints.md`](../api/endpoints.md)

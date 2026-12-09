-- ══════════════════════════════════════════════════════════════════════
-- 🔴 这是**数据变更**，需用户批准后由用户或 DBA 执行。
--    qa 只生成脚本，**没有执行过**。
-- ══════════════════════════════════════════════════════════════════════
--
-- 【为什么要它】
--   `t_member` 整表活成员行 = 0（全表只有 1 行，且是软删的）。
--   身份接线之后，`TenantService.requireTenantAdmin()` / `requireTenantMember()`
--   都要求「先有成员行」——`t_tenant.owner_user_id` **不授予**任何权限（我读过源码：
--   `requireTenantAdmin` → `requireTenantMember` → 没有成员行直接 20069）。
--   所以接线后**任何账号**（含全部种子账号）在空间域接口上都会 20069，
--   表现为「登进去什么都做不了」。
--
-- 【它做什么】
--   把 `t_user` 里所有未删除的账号挂到**唯一的活空间**（`t_tenant.id = 2`，
--   code=`default`，name=`默认空间`）上，role=`admin`、status=`active`。
--   幂等：已经有活成员行的账号会被 `WHERE NOT EXISTS` 跳过，重复执行不会插重复行。
--
-- 【为什么不能走接口 `/v1/members/invite`】
--   `MemberService.invite()` 的 `userId` 是 `userIdOf(email)` 从邮箱派生的，
--   而种子账号大部分 `email` 是 NULL（只有 `u_01daf2b30b24` / probe 有邮箱），
--   所以走接口挂不上去，只能直接 INSERT。
--   另外 invite 建的行 `status='invited'`，而 `requireTenantAdmin` 要求
--   `role='admin' AND status='active'` —— 所以这里直接写 `active`。
--
-- 【执行前请确认】
--   1. 目标库是 `pg_chat`（memory 服务的库）
--   2. 确认只挂到 tenant_id=2 是你要的（当前唯一的活空间）
--   3. 建议先跑下面的「执行前快照」留底
--
-- ══════════════════════════════════════════════════════════════════════

-- ── 执行前快照（只读，留底用）──────────────────────────────────────
SELECT 'BEFORE' AS phase, count(*) AS live_member_rows
FROM t_member WHERE deleted = false;

SELECT id, code, name, status, owner_user_id, deleted
FROM t_tenant ORDER BY id;

SELECT id, username, email, status, deleted
FROM t_user ORDER BY id;

-- ── 补成员行（幂等）────────────────────────────────────────────────
BEGIN;

INSERT INTO t_member (tenant_id, user_id, username, email, role, status, invited_by, joined_at)
SELECT
    2                                   AS tenant_id,   -- t_tenant.id=2 / code=default / 默认空间
    u.id                                AS user_id,
    COALESCE(u.email, u.username)       AS username,    -- 应用侧 invite 写的是 email；这里 email 为空时退回登录名
    u.email                             AS email,
    'admin'                             AS role,
    'active'                            AS status,
    'default-user'                      AS invited_by,  -- 空间 owner，仅作来源标记
    now()                               AS joined_at
FROM t_user u
WHERE u.deleted = false
  AND NOT EXISTS (
        SELECT 1
        FROM t_member m
        WHERE m.tenant_id = 2
          AND m.user_id   = u.id
          AND m.deleted  = false
      );

COMMIT;

-- ── 执行后核对（只读）──────────────────────────────────────────────
SELECT 'AFTER' AS phase, count(*) AS live_member_rows
FROM t_member WHERE deleted = false;

SELECT m.id, m.tenant_id, m.user_id, m.username, m.email, m.role, m.status, m.invited_by, m.joined_at
FROM t_member m
WHERE m.deleted = false
ORDER BY m.id;

-- ── 回滚（仅在需要时手动执行）──────────────────────────────────────
-- BEGIN;
-- DELETE FROM t_member
--  WHERE tenant_id = 2
--    AND invited_by = 'default-user'
--    AND role = 'admin'
--    AND status = 'active'
--    AND joined_at >= '<本次执行的开始时间>';
-- COMMIT;
--
-- ⚠️ 回滚条件里的 joined_at 必须填本次执行的开始时间，否则会误删历史成员行。
--    更稳的做法：执行前先 SELECT 出要插的 id 列表存下来，回滚时按 id 删。

-- ══════════════════════════════════════════════════════════════════════
-- 【这个脚本解决不了的另一件事 —— 需要单独的 DDL 决策】
--
-- `t_user.id` 是 varchar(64)，但下面这些引用列是 **bigint**：
--   pg_chat      t_chat.user_id                                    (77 行，1 行非空)
--   pg_chat      t_ai_automation.owner_user_id                      (2 行，全 NULL)
--   pg_chat      t_ai_notification.owner_user_id                    (2 行，全 NULL)
--   pg_chat      t_ai_artifact.owner_user_id                        (0 行)
--   pg_knowledge t_ai_customer_service_file_storage.user_id         (41 行，全 NULL)
--   pg_knowledge t_ai_customer_service_md_storage.user_id           (15 行，全 NULL)
--
-- 9 个账号里只有 3 个 id 是纯数字（`0` / `1` / `100002`），
-- 其余 6 个（`default-user` / `curl-user-b` / `curl-user-d` / `curl-user-joiner` /
-- `stranger-x` / `u_01daf2b30b24`）访问走 `AuthContext.requireUserIdAsLong()` 的接口
-- （如 `/v1/chats/**`）会拿 400。
--
-- 把这些列统一改成 varchar(64) 是 **schema 变更**，不在本脚本范围内，需用户单独批准。
-- ══════════════════════════════════════════════════════════════════════

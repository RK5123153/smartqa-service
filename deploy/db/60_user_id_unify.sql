-- ============================================================
-- 60_user_id_unify.sql —— 用户 ID 形状统一(bigint → varchar(64))
--
-- ⚠️⚠️⚠️ **本文件本轮不执行。** 三条硬前置,缺一条都不要跑:
--
--   1. **DDL 与代码必须同批落地。** 改完列类型后,任何一处还在用 `Long` 比较都会报
--      `operator does not exist: character varying = bigint`,相关接口直接 500。
--      要一起改的:各模块 DO 里对应字段 `Long` → `String`、mapper 里 `#{...}` 的类型、
--      以及全仓改用 `AuthContext.requireUserId()` / `requireOwner(String)`
--      (过渡期 `requireUserIdAsLong()` / `requireOwnerAsLong(Long)` 保留但标 @Deprecated)。
--      —— `c26898b` 就是「DB 改了、mapper 没改」的真实事故:表空时不报错,有行就炸。
--
--   2. **需要停服窗口。** `ALTER … TYPE` 拿 ACCESS EXCLUSIVE 锁重写整表,
--      期间该表的所有读写全部阻塞。**必须由 qa 排窗口**(arch-api 按铁律不重启服务)。
--
--   3. **跨 3 个库,不能只跑一半。** pg_catalog / pg_chat / pg_knowledge 各有份,
--      跑一半会让「同一套代码在不同库上行为不一致」。
--
-- ── 为什么要统一 ────────────────────────────────────────────
-- `t_user.id` 是 `varchar(64)`,组织域那批 user 列也都是 `varchar(64)` ——
-- **varchar 才是本仓的常态,bigint 列是离群值**。
-- 现状是:7 个历史账号里只有 `0` / `1` 是数字,另 6 个
-- (`default-user` / `curl-user-*` / `stranger-x` / `u_01daf2b30b24`)
-- 是**被历史行真实引用**的非数字 id(会话 / 组织成员 / 审计日志都指着它们),**改不了**。
-- 只要还有 bigint 列,`AuthContext.requireUserIdAsLong()` 遇到非数字 id 就抛
-- `PARAM_NOT_VALID`(10001) —— 那 6 个账号在 bigint 列的功能上**永远 400**。
-- bigint → varchar(64) **无损**,且表小。
--
-- ── ⚠️ 跑之前先核实真实列类型 ────────────────────────────────
-- 本文件只包含**能从 `db/*.sql` 里核实到**的列。已经有人把 catalog 那两个改掉了
-- (`c26898b`:t_ai_agent.creator_user_id / t_user_favorite.user_id 已迁 varchar),
-- 说明「哪些列还是 bigint」这件事**在变**。所以先跑这个查询确认,别照抄本文件:
--
--   SELECT table_schema, table_name, column_name, data_type
--     FROM information_schema.columns
--    WHERE column_name IN ('user_id','creator_user_id','owner_user_id',
--                          'shared_by_user_id','actor_user_id','target_user_id')
--      AND data_type IN ('bigint','integer')
--    ORDER BY table_schema, table_name;
--
-- ============================================================


-- ============ pg_chat · t_ai_artifact ============
-- 来源:deploy/db/20_chat_artifact.sql:33
ALTER TABLE t_ai_artifact
    ALTER COLUMN owner_user_id TYPE varchar(64);

-- ============ pg_chat · t_ai_automation ============
-- 来源:deploy/db/21_chat_automation.sql:46
ALTER TABLE t_ai_automation
    ALTER COLUMN owner_user_id TYPE varchar(64);

-- ============ pg_chat · t_ai_notification ============
-- 来源:deploy/db/21_chat_automation.sql:121
ALTER TABLE t_ai_notification
    ALTER COLUMN owner_user_id TYPE varchar(64);


-- ============================================================
-- ⚠️ 待核实 —— 下面这些表**不在 `deploy/db/` 里**(早于「一个能力一个文件」约定,
--    是老项目带过来的),所以本文件**无法从 DDL 核实它们的列类型**。
--    跑之前必须先用上面那条 information_schema 查询确认它们到底是不是 bigint;
--    是才取消注释,不是就删掉这一段。**不要凭印象改。**
--
--   pg_chat      · t_chat.user_id
--   pg_knowledge · t_ai_customer_service_file_storage.user_id
--   pg_knowledge · t_ai_customer_service_md_storage.user_id
--
-- ALTER TABLE t_chat
--     ALTER COLUMN user_id TYPE varchar(64);
--
-- ALTER TABLE t_ai_customer_service_file_storage
--     ALTER COLUMN user_id TYPE varchar(64);
--
-- ALTER TABLE t_ai_customer_service_md_storage
--     ALTER COLUMN user_id TYPE varchar(64);
-- ============================================================


-- ============================================================
-- ⚠️ 已经迁完、**不要重复执行**的列(核实自 db/*.sql + commit c26898b):
--
--   pg_catalog · t_ai_agent.creator_user_id   → 已是 varchar(64)  [deploy/db/10_catalog_agent.sql:33]
--   pg_catalog · t_user_favorite.user_id      → 已是 varchar(64)  [deploy/db/10_catalog_agent.sql:50]
--   pg_chat    · t_organization.owner_user_id → 已是 varchar(64)  [deploy/db/40_memory_org.sql:23]
--   pg_chat    · t_tenant.owner_user_id       → 已是 varchar(64)  [deploy/db/40_memory_org.sql:50]
--   pg_chat    · t_member.user_id 等组织域列  → 已是 varchar(64)  [deploy/db/40_memory_org.sql]
--
-- ⚠️ 注意 deploy/db/40_memory_org.sql 里是 `t_member` / `t_organization_member` 两张表,
--    而 db/README.md 的表里只写了 `t_member` —— 实际表名以 information_schema 为准。
-- ============================================================


-- ============================================================
-- 回滚(如果同批落地失败需要退)
-- ⚠️ varchar → bigint **会丢数据**:非数字 id(如 'default-user')无法转成 bigint,
--    PG 会直接报错 `invalid input syntax for type bigint`。所以**回滚前必须先确认
--    这些列里没有非数字值**,否则回滚不可行 —— 这也是为什么要一次做对。
--
-- ALTER TABLE t_ai_artifact     ALTER COLUMN owner_user_id TYPE bigint;
-- ALTER TABLE t_ai_automation   ALTER COLUMN owner_user_id TYPE bigint;
-- ALTER TABLE t_ai_notification ALTER COLUMN owner_user_id TYPE bigint;
-- ============================================================

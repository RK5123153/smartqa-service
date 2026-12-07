-- ============================================================
-- t_chat.user_id 回填 —— 接鉴权之后,历史会话的归属
--
-- 库:pg_chat · 表:t_chat · 归属:be-memory-chat
--
-- ⚠️ 为什么需要这个脚本
--   接鉴权之前,所有会话都是「谁都能看」的(t_chat.user_id 一律留 NULL)。
--   接上鉴权之后,会话列表 / 详情 / 删除 / 改名都按 user_id 过滤,
--   所以这批「无主」的历史会话普通用户看不到 —— 这是有意的(安全优先),
--   但运维得有办法决定它们归谁。
--
-- ⚠️ 本脚本【不会自动执行】。先看清楚下面的实测数字,再决定用哪种口径。
--
-- 实测(2026-12-07,库 pg_chat):
--   t_chat 总行数            77
--   user_id IS NULL 的行数   76   ← 这批就是「无主」的 legacy 会话
--   user_id = 1 的行数        1
--   其中 uuid 不是标准 UUID 格式的:17 行(default / probe / gw-probe / auto-xxx …)
--
-- ⚠️【不能从关联数据回填】—— 实测结论:
--   · t_chat_message 只有 chat_uuid 一列指向会话,**没有任何发送者/归属列**;
--   · t_ai_artifact 有 session_id + owner_user_id,但表里 0 行。
--   所以「从消息表的发送者字段回填」这条路走不通 —— 没有那个字段。
--   剩下两条路:① 统一归给某个种子账号;② 保持无主,只让运维账号能碰。
--
-- 口径 ①:统一归给某个账号(推荐 —— 归属明确,不用留「运维特例」)
--   把下面的 :owner_user_id 换成目标账号的 t_user.id(必须是数字,t_chat.user_id 是 bigint)。
--   ⚠️ 这一步会【改历史数据】,执行前先备份:
--       CREATE TABLE t_chat_bak_20261207 AS SELECT * FROM t_chat;
--
-- 口径 ②:保持无主,只让运维账号能碰
--   不改数据,把运维账号填进 smartqa-memory 的配置:
--       app.chat-access.legacy-admin-user-ids: [0]
--   (默认是空 = 谁都看不见 —— 安全默认)
--
-- ⚠️ 17 行非 UUID 格式的 uuid 说明:它们在 GET|DELETE /v1/chats/{uuid} 上不可达
--   (那个端点的路径变量约束成了 UUID 格式)。软删 / 彻底删 / 历史消息分页
--   (走请求体)对它们照常可用。
-- ============================================================

-- ---------- 口径 ①:统一归给某个账号 ----------
-- UPDATE t_chat
--    SET user_id = 0            -- ← 换成目标账号的 t_user.id(数字)
--  WHERE user_id IS NULL;

-- ---------- 核对 ----------
-- 归因之后应该看到 user_id IS NULL 的行数归零(或只剩有意保留的):
SELECT count(*) AS still_unowned
  FROM t_chat
 WHERE user_id IS NULL;

-- 按归属分组,看看每个账号名下有多少会话:
SELECT user_id, count(*)
  FROM t_chat
 GROUP BY user_id
 ORDER BY 2 DESC;

-- ============================================================
-- ⚠️ 另一件要 team-lead / arch-api 拍板的事:t_chat.user_id 的类型
--
-- 现状:t_chat.user_id 是 **bigint**,但 t_user.id 是 **varchar(64)**。
--   种子账号里只有 '0' 和 '1' 是数字,其余 6 个('default-user' /
--   'curl-user-b' / 'u_01daf2b30b24' …)都不是 —— 所以身份接线用
--   AuthContext.requireUserIdAsLong() 时,那 6 个账号访问 /v1/chats/**
--   会拿到 **400 PARAM_NOT_VALID**(不是 401):「当前用户 ID 不是数字」。
--
-- 两条路:
--   ① 把 t_chat.user_id 改成 varchar(64),和 t_user.id 对齐
--      —— 代码改用 AuthContext.requireUserId()(字符串比较),语义最一致;
--   ② 保持 bigint,给会话域单独发一套数字 id 的账号。
--
-- ⚠️ 本脚本【不执行】任何 ALTER —— 改的是共享库的结构,要先拍板。
-- ① 的 DDL(bigint → varchar 是无损拓宽,77 行秒级完成):
--
-- ALTER TABLE t_chat ALTER COLUMN user_id TYPE varchar(64);
-- ALTER TABLE t_chat ALTER COLUMN user_id DROP NOT NULL;   -- 已是可空,幂等
--
-- ⚠️ 改完代码侧必须同步:ChatMapper 里的 user_id 过滤从 bigint 比较
--    改成字符串比较,ChatAccessGuard.requireOwned 改成比字符串。
--    在代码侧没改之前别先改库 —— 否则 bigint 列比字符串会报
--    「operator does not exist: bigint = character varying」。
-- ============================================================


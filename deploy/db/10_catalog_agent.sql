-- ============================================================
-- 智能体能力(impl-agents)—— 库:pg_catalog
--
-- 两张表:
--   t_ai_agent        智能体主表(展示字段 + config jsonb 配置体)
--   t_user_favorite   全局收藏表(跨资源:会话/智能体/知识库…;本轮只有智能体在用)
--
-- 依据:docs/api/BACKFILL-CONTRACT.md §4.4
-- ============================================================

-- ============ t_ai_agent ============
CREATE TABLE IF NOT EXISTS t_ai_agent (
    id              bigserial     PRIMARY KEY,
    code            varchar(64)   NOT NULL,
    name            varchar(60)   NOT NULL,
    description     varchar(255),
    avatar          varchar(512),
    agent_type      varchar(32)   NOT NULL DEFAULT 'rag-qa',
    agent_mode      varchar(32)   NOT NULL DEFAULT 'quick-answer',
    model_id        varchar(128),
    rerank_model_id varchar(128),
    is_builtin      boolean       NOT NULL DEFAULT false,
    enabled         boolean       NOT NULL DEFAULT true,
    -- ⚠️ 契约 §4.4 的建表 SQL 里没有这一列,但 AgentVO.disabledByMe(A-7「对本人停用」)
    --    必须有落点 —— 没有它,「停用」就无处存,接口只能返回假值。
    --    ⚠️ 这一列是**全局**的(挂在智能体行上,不是挂在「用户×智能体」上)——
    --    所以「对本人停用」实际会影响到所有人。WeKnora 用的是独立的 per-(租户,用户) 表。
    disabled_by_me  boolean       NOT NULL DEFAULT false,
    config          jsonb,
    -- ⚠️ user_id 与 t_user.id(varchar(64))**同型**:用户 ID 是不透明字符串
    --    (种子账号有 '0' / '1',也有 'default-user' / 'u_01daf2b30b24' 这种),
    --    用 bigint 存的话这些账号永远建不了智能体。
    creator_user_id varchar(64),
    creator_name    varchar(60),
    last_used_at    timestamptz,
    sort_no         integer       NOT NULL DEFAULT 0,
    deleted         boolean       NOT NULL DEFAULT false,
    deleted_time    timestamptz,
    create_time     timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_agent_code   ON t_ai_agent (code);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_list   ON t_ai_agent (enabled, deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_creator ON t_ai_agent (creator_user_id, deleted) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_lastused ON t_ai_agent (creator_user_id, last_used_at DESC) WHERE (deleted = false);

-- ============ t_user_favorite（全局收藏, 现在只有智能体用）============
CREATE TABLE IF NOT EXISTS t_user_favorite (
    id            bigserial    PRIMARY KEY,
    user_id       varchar(64)  NOT NULL,          -- ⚠️ 与 t_user.id 同型(不透明字符串)
    resource_type varchar(32) NOT NULL,          -- 'agent' | 'kb' | 'artifact' …
    resource_id   varchar(64) NOT NULL,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_favorite ON t_user_favorite (user_id, resource_type, resource_id) WHERE (deleted = false);

-- ============ 一次性迁移:user_id 列 bigint → varchar(64) ============
-- ⚠️ 2026-12-07:用户 ID 是**不透明字符串**(t_user.id 就是 varchar(64)),
--    种子账号里就有 'default-user' / 'curl-user-b' / 'u_01daf2b30b24' 这种 —— bigint 存不下。
--    既有库要手工执行下面两行(新库由上面的 CREATE TABLE 直接建成 varchar,再执行是无副作用的)。
--    ⚠️ USING 子句保住了存量数据:bigint 里的 0 / 7 会变成 '0' / '7'。
ALTER TABLE t_ai_agent ALTER COLUMN creator_user_id TYPE varchar(64) USING creator_user_id::text;
ALTER TABLE t_user_favorite ALTER COLUMN user_id TYPE varchar(64) USING user_id::text;

-- ============ 巡检:历史无主行(creator_user_id IS NULL)============
-- ⚠️ 「无主行」(既不是任何人建的、也不是内置的)对普通用户不可见。
--    线上实测:**活着的无主行 = 0 条**(库里 4 行全是软删的探针数据,owner 都是 '0')。
SELECT id, code, name, is_builtin, creator_user_id
  FROM t_ai_agent
 WHERE deleted = false AND creator_user_id IS NULL AND is_builtin = false;

-- ⚠️ 回填(需要时手工跑,把无主行挂到某个真实账号下 —— 把 <user_id> 换成实际值):
-- UPDATE t_ai_agent SET creator_user_id = '<user_id>' WHERE deleted = false
--    AND creator_user_id IS NULL AND is_builtin = false;

-- ============ 清理:指向已软删智能体的收藏行(垃圾数据)============
-- ⚠️ 探针 / 测试会留下这种行(收藏了一个已经软删的智能体)。线上实测还剩 2 行,
--    指向 '__curl_probe_agent' / 'QA验证Agent' 这两个软删的探针智能体。
--    不清也不会让接口出错(收藏列表只按 user_id 过滤),但它是脏数据。
-- DELETE FROM t_user_favorite f
--  WHERE f.resource_type = 'agent' AND f.deleted = false
--    AND EXISTS (SELECT 1 FROM t_ai_agent a
--                 WHERE a.id::text = f.resource_id AND a.deleted = true);

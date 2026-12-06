-- ============================================================
-- 智能体能力(impl-agents)—— 库:pg_catalog
--
-- 两张表:
--   t_ai_agent        智能体主表(展示字段 + config jsonb 配置体)
--   t_user_favorite   全局收藏表(跨资源:会话/智能体/知识库…;本轮只有智能体在用)
--
-- 依据:docs/BACKFILL-CONTRACT.md §4.4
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
    --    本项目尚未接鉴权(没有登录用户),所以「对本人」等价于「对当前唯一使用者」。
    disabled_by_me  boolean       NOT NULL DEFAULT false,
    config          jsonb,
    creator_user_id bigint,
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
    user_id       bigint       NOT NULL,
    resource_type varchar(32) NOT NULL,          -- 'agent' | 'kb' | 'artifact' …
    resource_id   varchar(64) NOT NULL,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_favorite ON t_user_favorite (user_id, resource_type, resource_id) WHERE (deleted = false);

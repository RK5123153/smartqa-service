-- ============================================================
-- 自动化 / 定时任务 / 站内通知  —— smartqa-chat · pg_chat
-- 归属:impl-automation      契约:docs/api/BACKFILL-CONTRACT.md §6
--
-- ⚠️ 本文件是「库结构的唯一真相」——项目没有 Flyway/Liquibase,
--    换台机器要靠这个文件把表建出来。
--
-- ⚠️ PostgreSQL 语法(bigserial / timestamptz / boolean / jsonb),
--    不许写 AUTO_INCREMENT / ENGINE=InnoDB / 内联 COMMENT。
-- ⚠️ 软删:deleted boolean + deleted_time timestamptz,
--    Java 侧禁 @TableLogic(MyBatis-Plus 会把删除值当 String 拼进 SQL)。
-- ⚠️ 列表索引带 WHERE (deleted = false) —— 软删数据量大了以后靠部分索引保性能。
-- ============================================================

-- ============ t_ai_automation ============
-- 自动化任务(定时任务)主表。
-- ⚠️ id 是 uuid(不是 bigserial)—— WeKnora 就是 UUID 字符串,
--    前端 AutomationVO.id 也是 string,Java 侧统一用 String。
-- ⚠️ trigger / limits 是 jsonb —— Java 侧存 String,
--    读写必须 CAST(#{x} AS jsonb)(pgjdbc 不肯把 varchar 隐式转 jsonb)。
CREATE TABLE IF NOT EXISTS t_ai_automation (
    id                       uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code                     varchar(64)  NOT NULL,
    name                     varchar(120) NOT NULL,
    description              varchar(512),
    enabled                  boolean      NOT NULL DEFAULT true,
    model_id                 varchar(128),
    instruction              text,
    trigger                  jsonb,
    session_mode             varchar(16)  NOT NULL DEFAULT 'per_run',
    persistent_session_id    varchar(64),
    carry_last_result        boolean      NOT NULL DEFAULT false,
    misfire_policy           varchar(16)  NOT NULL DEFAULT 'skip',
    overlap_policy           varchar(16)  NOT NULL DEFAULT 'skip',
    access_level             varchar(16)  NOT NULL DEFAULT 'read_only',
    approval_timeout_minutes integer      NOT NULL DEFAULT 30,
    limits                   jsonb,
    notify_on_success        boolean      NOT NULL DEFAULT false,
    next_run_at              timestamptz,
    last_run_at              timestamptz,
    last_success_at          timestamptz,
    last_run_status          varchar(32)  NOT NULL DEFAULT '',
    active_run_status        varchar(32),
    consecutive_failures     integer      NOT NULL DEFAULT 0,
    paused_reason            varchar(255),
    owner_user_id            bigint,
    deleted                  boolean      NOT NULL DEFAULT false,
    deleted_time             timestamptz,
    create_time              timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time              timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_automation_code
    ON t_ai_automation (code);
CREATE INDEX IF NOT EXISTS idx_ai_automation_list
    ON t_ai_automation (enabled, deleted, id) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_ai_automation_next
    ON t_ai_automation (enabled, next_run_at) WHERE (deleted = false);

-- ============ t_ai_automation_run ============
-- 每一次执行的记录(运行历史)。
-- ⚠️ session_id / user_message_id / assistant_message_id 是
--    「每次运行开一个会话」的执行上下文(lead 拍板,照搬 WeKnora runSession):
--    自动化产出的消息能挂到 t_chat 上,和产物库对齐。
-- ⚠️ 唯一索引防「同一个槽位跑两遍」(WeKnora idx_automation_runs_slot):
--    只约束排期触发的槽位(schedule / misfire),
--    手动触发(trigger_kind='manual')不受约束 —— 手动连点两次是合法操作。
CREATE TABLE IF NOT EXISTS t_ai_automation_run (
    id                   uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    automation_id        uuid        NOT NULL,
    scheduled_at         timestamptz,
    trigger_kind         varchar(16),
    status               varchar(32) NOT NULL DEFAULT 'queued',
    session_id           varchar(64),
    user_message_id      varchar(64),
    assistant_message_id varchar(64),
    pending_prompt_id    varchar(64),
    cancel_requested     boolean     NOT NULL DEFAULT false,
    answer               text,
    error                text,
    started_at           timestamptz,
    finished_at          timestamptz,
    deleted              boolean     NOT NULL DEFAULT false,
    create_time          timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time          timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_automation_run_list
    ON t_ai_automation_run (automation_id, create_time DESC) WHERE (deleted = false);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_automation_run_slot
    ON t_ai_automation_run (automation_id, scheduled_at, trigger_kind)
    WHERE (deleted = false AND trigger_kind IN ('schedule', 'misfire'));

-- ============ t_ai_automation_grant ============
-- 授权记录(access_level='confirm' 时的人工放行凭证)。
-- ⚠️ 唯一索引带 WHERE (deleted = false) —— 撤销是软删,
--    删掉之后同名授权可以重新建。
CREATE TABLE IF NOT EXISTS t_ai_automation_grant (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    automation_id uuid        NOT NULL,
    grant_key     varchar(128) NOT NULL,
    label         varchar(255),
    risk          varchar(32),
    prompt_id     varchar(64),
    lapse         timestamptz,
    last_used_at  timestamptz,
    deleted       boolean     NOT NULL DEFAULT false,
    create_time   timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_automation_grant
    ON t_ai_automation_grant (automation_id, grant_key) WHERE (deleted = false);

-- ============ t_ai_notification ============
-- 站内通知(自动化成功 / 失败 / 待审批 / 被暂停)。
CREATE TABLE IF NOT EXISTS t_ai_notification (
    id            bigserial    PRIMARY KEY,
    kind          varchar(32)  NOT NULL,
    title         varchar(255),
    content       text,
    payload       jsonb,
    read          boolean      NOT NULL DEFAULT false,
    owner_user_id bigint,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_notification_owner
    ON t_ai_notification (owner_user_id, read, create_time DESC) WHERE (deleted = false);

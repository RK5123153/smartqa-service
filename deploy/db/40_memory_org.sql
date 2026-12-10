-- ============================================================
-- smartqa-memory —— 组织 / 空间 / 成员 / 审计日志 / API 密钥 / 用户设置
-- 库:pg_chat(与 smartqa-chat 共库) · 归属:impl-org
--
-- 模型(lead 拍板,不可再议):
--   t_organization(组织) → t_tenant(空间) → t_member(成员,单位是「用户」)
--   角色只有三档:admin / editor / viewer
--
-- ⚠️ PostgreSQL 语法(bigserial / timestamptz / boolean / jsonb),
--    不许 AUTO_INCREMENT / ENGINE=InnoDB / 内联 COMMENT。
-- ⚠️ 时间列一律 timestamptz;软删 deleted boolean + deleted_time timestamptz
--    (禁 @TableLogic —— PG boolean 会报类型错)。
-- ⚠️ 列表索引带 WHERE (deleted = false)。
-- ============================================================

-- ============ t_organization（组织）============
CREATE TABLE IF NOT EXISTS t_organization (
    id                      uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code                    varchar(64)  NOT NULL,
    name                    varchar(120) NOT NULL,
    description             varchar(512),
    avatar                  varchar(512),
    owner_user_id           varchar(64),
    owner_tenant_id         bigint,
    invite_code             varchar(32),
    invite_code_expires_at  timestamptz,
    invite_code_validity_days integer    NOT NULL DEFAULT 7,
    require_approval        boolean      NOT NULL DEFAULT false,
    searchable              boolean      NOT NULL DEFAULT true,
    member_limit            integer      NOT NULL DEFAULT 50,
    deleted                 boolean      NOT NULL DEFAULT false,
    deleted_time            timestamptz,
    create_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_organization_code ON t_organization (code);
CREATE INDEX        IF NOT EXISTS idx_organization_list ON t_organization (deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_organization_invite_code ON t_organization (invite_code) WHERE (deleted = false);

-- ============ t_tenant（空间,挂在组织下）============
CREATE TABLE IF NOT EXISTS t_tenant (
    id            bigserial    PRIMARY KEY,
    code          varchar(64)  NOT NULL,
    name          varchar(120) NOT NULL,
    description   varchar(512),
    status        varchar(16),
    business      varchar(64),
    storage_quota bigint,
    storage_used  bigint,
    owner_user_id varchar(64),
    deleted       boolean      NOT NULL DEFAULT false,
    deleted_time  timestamptz,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_tenant_code ON t_tenant (code);
CREATE INDEX        IF NOT EXISTS idx_tenant_list ON t_tenant (deleted, id) WHERE (deleted = false);

-- ============ t_member（空间下的成员,单位=用户）============
CREATE TABLE IF NOT EXISTS t_member (
    id           bigserial    PRIMARY KEY,
    tenant_id    bigint       NOT NULL,
    user_id      varchar(64)  NOT NULL,
    username     varchar(60),
    email        varchar(120),
    avatar       varchar(512),
    role         varchar(16)  NOT NULL DEFAULT 'viewer',   -- admin | editor | viewer
    status       varchar(16)  NOT NULL DEFAULT 'active',   -- active | invited | suspended
    invited_by   varchar(64),
    joined_at    timestamptz,
    deleted      boolean      NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_member_tenant_user ON t_member (tenant_id, user_id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_member_user        ON t_member (user_id, deleted) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_member_tenant      ON t_member (tenant_id, deleted) WHERE (deleted = false);

-- ============ t_organization_member（组织成员,角色挂在组织上）============
CREATE TABLE IF NOT EXISTS t_organization_member (
    id                     bigserial    PRIMARY KEY,
    organization_id        uuid         NOT NULL,
    tenant_id              bigint,
    user_id                varchar(64)  NOT NULL,
    representative_user_id varchar(64),
    username               varchar(60),
    email                  varchar(120),
    avatar                 varchar(512),
    role                   varchar(16)  NOT NULL DEFAULT 'viewer',
    status                 varchar(16)  NOT NULL DEFAULT 'active',
    joined_at              timestamptz,
    deleted                boolean      NOT NULL DEFAULT false,
    deleted_time           timestamptz,
    create_time            timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time            timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_org_member ON t_organization_member (organization_id, user_id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_org_member_user ON t_organization_member (user_id, deleted) WHERE (deleted = false);

-- ============ t_org_join_request（加入组织的申请 / 角色升级申请）============
CREATE TABLE IF NOT EXISTS t_org_join_request (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL,
    user_id         varchar(64)  NOT NULL,
    username        varchar(60),
    email           varchar(120),
    message         varchar(512),
    request_type    varchar(32),                      -- join | upgrade
    prev_role       varchar(16),
    requested_role  varchar(16),
    status          varchar(16)  NOT NULL DEFAULT 'pending',   -- pending | approved | rejected | canceled
    reviewed_at     timestamptz,
    reviewed_by     varchar(64),
    deleted         boolean      NOT NULL DEFAULT false,
    create_time     timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_org_join_request_list ON t_org_join_request (organization_id, status, create_time DESC) WHERE (deleted = false);
CREATE UNIQUE INDEX IF NOT EXISTS uk_org_join_request_pending
    ON t_org_join_request (organization_id, user_id, request_type) WHERE (deleted = false AND status = 'pending');

-- ============ t_org_agent_share（智能体共享;agent_id 是不透明字符串,不建外键）============
CREATE TABLE IF NOT EXISTS t_org_agent_share (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id    uuid         NOT NULL,
    agent_id           varchar(64)  NOT NULL,          -- 不透明字符串
    agent_name         varchar(120),
    agent_avatar       varchar(512),
    permission         varchar(16)  NOT NULL DEFAULT 'viewer',
    shared_by_user_id  varchar(64),
    shared_by_username varchar(60),
    source_tenant_id   bigint,
    scope_kb           jsonb        NOT NULL DEFAULT '[]'::jsonb,
    scope_kb_count     integer      NOT NULL DEFAULT 0,
    scope_web_search   boolean      NOT NULL DEFAULT false,
    scope_mcp          jsonb        NOT NULL DEFAULT '[]'::jsonb,
    scope_mcp_count    integer      NOT NULL DEFAULT 0,
    deleted            boolean      NOT NULL DEFAULT false,
    create_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_org_agent_share ON t_org_agent_share (organization_id, agent_id) WHERE (deleted = false);

-- ============ t_api_key（平台 API 密钥;⚠️ 只存 hash,明文只在签发那一次返回）============
CREATE TABLE IF NOT EXISTS t_api_key (
    id                 bigserial    PRIMARY KEY,
    scope_type         varchar(16)  NOT NULL DEFAULT 'tenant',  -- tenant | platform
    name               varchar(120) NOT NULL,
    key_prefix         varchar(32),
    key_hash           varchar(128) NOT NULL,       -- ⚠️ SHA-256 十六进制,不是明文
    full_access        boolean      NOT NULL DEFAULT false,
    knowledge_base_ids jsonb        NOT NULL DEFAULT '[]'::jsonb,
    capabilities       jsonb        NOT NULL DEFAULT '[]'::jsonb,
    last_used_at       timestamptz,
    expires_at         timestamptz,
    owner_user_id      varchar(64),
    deleted            boolean      NOT NULL DEFAULT false,
    create_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_api_key_hash ON t_api_key (key_hash);
CREATE INDEX        IF NOT EXISTS idx_api_key_list ON t_api_key (deleted, scope_type, id DESC) WHERE (deleted = false);

-- ============ t_audit_log（审计日志;details 用 JSONB 留扩展位）============
CREATE TABLE IF NOT EXISTS t_audit_log (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint,
    actor_user_id   varchar(64),
    actor_role      varchar(32),
    action          varchar(64)  NOT NULL,      -- 规范: <域>.<动作>
    scope_type      varchar(32),
    scope_id        varchar(64),
    target_type     varchar(32),
    target_id       varchar(64),
    target_user_id  varchar(64),
    request_path    varchar(255),
    request_method  varchar(16),
    outcome         varchar(16)  NOT NULL,      -- accepted|success|failed|partial|canceled|denied
    details         jsonb        NOT NULL DEFAULT '{}'::jsonb,
    deleted         boolean      NOT NULL DEFAULT false,
    create_time     timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_audit_log_cursor ON t_audit_log (id DESC) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_audit_log_tenant ON t_audit_log (tenant_id, id DESC) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_audit_log_action ON t_audit_log (action, id DESC) WHERE (deleted = false);
CREATE INDEX IF NOT EXISTS idx_audit_log_actor ON t_audit_log (actor_user_id, id DESC) WHERE (deleted = false);

-- ============ t_user_setting（系统设置 / 助手偏好 / 记忆配置）============
CREATE TABLE IF NOT EXISTS t_user_setting (
    id            bigserial    PRIMARY KEY,
    scope_type    varchar(16)  NOT NULL,   -- system | tenant | user
    scope_id      varchar(64)  NOT NULL DEFAULT '',
    setting_key   varchar(64)  NOT NULL,
    setting_value jsonb        NOT NULL DEFAULT '{}'::jsonb,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_setting ON t_user_setting (scope_type, scope_id, setting_key) WHERE (deleted = false);

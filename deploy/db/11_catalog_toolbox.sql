-- ============================================================================
-- deploy/db/11_catalog_toolbox.sql —— 工具箱 / MCP 服务 / 技能目录 / 引擎配置 / 凭据保管
--
-- 目标库：pg_catalog（smartqa-catalog）
-- 归属：impl-toolbox（契约见 docs/api/BACKFILL-CONTRACT.md §8.4）
--
-- ⚠️ 一个能力一个文件 —— 别往别人的 DDL 文件里追加。
-- ⚠️ PostgreSQL 语法（不是 MySQL）：bigserial / timestamptz / boolean / jsonb
--         不要写 AUTO_INCREMENT / ENGINE=InnoDB / 内联 COMMENT。
-- ⚠️ 没有任何自动建表机制 —— 本文件必须手工执行（见交付报告里的 psycopg2 脚本）。
-- ============================================================================

-- ============ t_toolbox_mcp_service ============
-- MCP 服务（连接器）主表。
-- ⚠️ **这里不存任何凭据明文**：auth_config 里只放「非秘密」的认证参数
--    （认证类型 / 密钥放哪个 header / 自定义 header / scope / 客户端 id），
--    真正的 api_key / token / client_secret 全部走 t_toolbox_credential（密文）。
CREATE TABLE IF NOT EXISTS t_toolbox_mcp_service (
    id                 bigserial    PRIMARY KEY,
    code               varchar(64)  NOT NULL,
    name               varchar(120) NOT NULL,
    description        varchar(512),
    usage_instructions text,
    enabled            boolean      NOT NULL DEFAULT true,
    transport_type     varchar(32),
    url                varchar(512),
    headers            jsonb,
    auth_config        jsonb,
    advanced_config    jsonb,
    stdio_config       jsonb,
    env_vars           jsonb,
    is_builtin         boolean      NOT NULL DEFAULT false,
    tenant_id          bigint,
    deleted            boolean      NOT NULL DEFAULT false,
    deleted_time       timestamptz,
    create_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time        timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_mcp_service_code ON t_toolbox_mcp_service (code);
CREATE INDEX        IF NOT EXISTS idx_toolbox_mcp_service_list ON t_toolbox_mcp_service (enabled, deleted, id) WHERE (deleted = false);

-- ============ t_toolbox_skill_catalog ============
-- 技能目录（注册过的技能包）。bundle_sha256 是包体摘要，用来判断「要装的是不是同一份」。
CREATE TABLE IF NOT EXISTS t_toolbox_skill_catalog (
    id            bigserial    PRIMARY KEY,
    code          varchar(64)  NOT NULL,
    name          varchar(120) NOT NULL,
    version       varchar(32),
    description   varchar(512),
    bundle_sha256 varchar(64),
    source        varchar(512),
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_skill_catalog_code ON t_toolbox_skill_catalog (code);
CREATE INDEX        IF NOT EXISTS idx_toolbox_skill_catalog_list ON t_toolbox_skill_catalog (deleted, id) WHERE (deleted = false);

-- ============ t_toolbox_skill_install ============
-- 技能安装记录（一个技能装到某个沙箱配置上 = 一行）。
CREATE TABLE IF NOT EXISTS t_toolbox_skill_install (
    id                  bigserial    PRIMARY KEY,
    catalog_id          bigint       NOT NULL,
    sandbox_config_id   varchar(64),
    sandbox_config_name varchar(120),
    sandbox_type        varchar(32),
    status              varchar(32),
    enabled             boolean      NOT NULL DEFAULT true,
    error               varchar(512),
    version             varchar(32),
    bundle_sha256       varchar(64),
    deleted             boolean      NOT NULL DEFAULT false,
    create_time         timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_skill_install ON t_toolbox_skill_install (catalog_id, sandbox_config_id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_toolbox_skill_install_list ON t_toolbox_skill_install (catalog_id, deleted, id) WHERE (deleted = false);

-- ============ t_toolbox_engine_config ============
-- 6 类引擎 / 集成分区（ollama / vectorstore / parser / storage / sandbox / websearch）统一落这张表。
--
-- ⚠️ **相对契约 §8.4 多了一列 `category`**：
--    契约里靠 `code` 区分引擎类型，但一个分区下可以有多个实体
--    （比如 vectorstore 分区下可以有好几个向量库），`code` 得唯一，划不出「这一行属于哪个分区」。
--    所以拆成两列：
--      code     —— 行的唯一键（<分区> 或 <分区>:<业务标识>），全局唯一
--      category —— 这一行属于哪个分区（ollama / vectorstore / parser / storage / sandbox / websearch）
--    分区内的业务标识（向量库的 engineType、存储的 provider、沙箱的 sandboxType…）都在 config 里。
CREATE TABLE IF NOT EXISTS t_toolbox_engine_config (
    id           bigserial    PRIMARY KEY,
    code         varchar(64)  NOT NULL,
    category     varchar(32)  NOT NULL,
    name         varchar(120) NOT NULL,
    description  varchar(512),
    config       jsonb,
    index_config jsonb,
    source       varchar(16)  NOT NULL DEFAULT 'user',   -- env | user
    status       varchar(16)  NOT NULL DEFAULT 'active',  -- active | disabled
    is_default   boolean      NOT NULL DEFAULT false,
    readonly     boolean      NOT NULL DEFAULT false,
    tenant_id    bigint,
    deleted      boolean      NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- ⚠️ 唯一索引必须**排除已软删的行**：软删的行在列表 / 详情 / 默认项里全查不到，
--    却仍然占着 code —— 不排除的话「删掉 → 用同名重建」会一直撞「已经有同名的配置了」。
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_engine_config_code
    ON t_toolbox_engine_config (code) WHERE deleted = false;
CREATE INDEX        IF NOT EXISTS idx_toolbox_engine_config_list ON t_toolbox_engine_config (category, deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_toolbox_engine_config_default ON t_toolbox_engine_config (category, is_default) WHERE (deleted = false);

-- ============ t_toolbox_credential ============
-- 凭据保管（照搬 WeKnora 的 credential_vault 规则）：
--   * **明文永不落库** —— secret_cipher 存的是 AES-GCM 密文；
--   * **明文永不回显** —— 出参只有 { configured, masked }；
--   * 凭据是**独立子资源**（不是主表的一个字段），按 (owner_type, owner_id, field_name) 唯一。
CREATE TABLE IF NOT EXISTS t_toolbox_credential (
    id            bigserial    PRIMARY KEY,
    owner_type    varchar(32)  NOT NULL,   -- mcp_service | engine | web_search | model
    owner_id      varchar(64)  NOT NULL,
    field_name    varchar(64)  NOT NULL,
    secret_cipher text,                    -- ⚠️ 密文（AES-GCM），出参只给 configured / masked
    configured    boolean      NOT NULL DEFAULT true,
    deleted       boolean      NOT NULL DEFAULT false,
    create_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_toolbox_credential ON t_toolbox_credential (owner_type, owner_id, field_name) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_toolbox_credential_owner ON t_toolbox_credential (owner_type, owner_id) WHERE (deleted = false);

-- ============ t_ai_model 扩展列 ============
-- 模型管理（I-2 / I-3 / I-4 / I-5）用的是既有表 t_ai_model。
--
-- ⚠️ **相对契约 §8.4 只加了 `base_url`，没加 `api_key`**：
--    api_key 是秘密 —— 往模型表里加一个明文密钥列 = 违反「凭据不得明文落库」的红线。
--    模型的 API Key 走 t_toolbox_credential（owner_type='model', field_name='apiKey'），
--    和 MCP 服务、联网搜索的凭据是同一套保管逻辑（密文 + 掩码）。
ALTER TABLE t_ai_model ADD COLUMN IF NOT EXISTS base_url varchar(512);

-- ============ 已部署库的迁移（幂等，可重复执行）============
--
-- ⚠️ 老库上 uk_toolbox_engine_config_code 是「不排除软删行」的版本，
--    软删的行会一直占着 code —— 「删掉 → 用同名重建」撞 20072。
--
--    这条迁移把索引换成 partial（排除 deleted = false）的版本。
--
--    ⚠️ 迁移与应用发布的顺序**没有硬依赖**：应用侧
--       （ToolboxEngineConfigService.freeCodeForCreate）已经会把占位的死行改名腾位，
--       所以老索引下也能正常建同名配置；换完索引后应用侧那条兜底分支自然就不触发了。
--
--    ⚠️ 换索引前先确认没有「未删除行之间 code 重复」的数据，否则 CREATE UNIQUE INDEX 会失败：
--       SELECT code, count(*) FROM t_toolbox_engine_config WHERE deleted = false
--       GROUP BY code HAVING count(*) > 1;
DROP INDEX IF EXISTS uk_toolbox_engine_config_code;
CREATE UNIQUE INDEX uk_toolbox_engine_config_code
    ON t_toolbox_engine_config (code) WHERE deleted = false;

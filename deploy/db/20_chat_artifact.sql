-- ============================================================
-- 产物库(Artifact Library)—— impl-artifacts
-- 库:pg_chat   模块:smartqa-chat   包:com.smartqa.chat.artifact
--
-- ⚠️ 这张表记的是「一份产物的元数据」,不是字节本身:
--    字节落在磁盘上(source_path,相对存储根目录),库里只记路径。
--    产物可能引用知识库里的文件 —— 那也只是一个**字符串路径/ID**,
--    不建外键、不跨服务校验(chat 不能 import knowledge,ArchUnit 规则 1)。
--
-- ⚠️ 列名用 artifact_idx(不是 idx):契约定死的。
--    DO 字段是 artifactIdx,VO 里的字段名仍然叫 index(前端不变)。
-- ============================================================

-- ============ t_ai_artifact ============
CREATE TABLE IF NOT EXISTS t_ai_artifact (
    id            bigserial      PRIMARY KEY,
    -- 来源三元组(都可空):产物不一定要来自某次会话(自动化任务也会产产物)
    session_id    varchar(64),
    -- 会话标题的**快照**(不 JOIN memory 的 t_chat —— chat 不能 import memory)
    session_title varchar(255),
    message_id    varchar(64),
    artifact_idx  integer,
    -- WeKnora 风格的句柄:resource://<handle>(可空)
    handle        varchar(512),
    file_name     varchar(255)  NOT NULL,
    -- 扩展名(小写、不带点):pdf / docx / png …
    file_type     varchar(32)   NOT NULL,
    file_size     bigint        NOT NULL DEFAULT 0,
    -- 字节的存储相对路径(相对 app.artifact.storage-path 指定的根目录)
    source_path   varchar(1024),
    -- 同一份源文件多次产出 → 合并成一个行,版本数记在这里(>1 时前端显示版本徽章)
    version_count integer       NOT NULL DEFAULT 1,
    owner_user_id bigint,
    -- ⚠️ 预留未启用:本期不做 TTL(WeKnora 也没有),列先留着
    expires_at    timestamptz,
    deleted       boolean       NOT NULL DEFAULT false,
    deleted_time  timestamptz,
    create_time   timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 来源三元组定位:下载/删除时按 (session_id, message_id, artifact_idx) 找
CREATE INDEX IF NOT EXISTS idx_ai_artifact_source
    ON t_ai_artifact (session_id, message_id, artifact_idx) WHERE (deleted = false);

-- 列表默认排序:create_time DESC, id DESC(同秒插入的靠 id 稳住顺序)
CREATE INDEX IF NOT EXISTS idx_ai_artifact_list
    ON t_ai_artifact (deleted, create_time DESC, id DESC);

-- 按扩展名过滤(B-1 的 fileTypes 参数)
CREATE INDEX IF NOT EXISTS idx_ai_artifact_type
    ON t_ai_artifact (file_type, deleted) WHERE (deleted = false);

-- ============================================================================
-- 知识库文件夹树 + 任务队列（impl-kbfolder）
-- 库：pg_knowledge
--
-- ⚠️ 模型说明：**路径串模型，不新建文件夹表**（照抄 WeKnora）
--    WeKnora 的知识库文件夹不是一张表，而是每个文档上的一个路径字符串
--    `folder_path`（varchar 1024，默认 ""），层级由路径隐式表达，树靠聚合查询现算。
--    → 好处：结构上不可能成环（没有父子指针）、没有跨表一致性问题。
--    → 代价：「新建空文件夹」表达不了（路径必须挂在至少一个文件上）→ 本期不做。
--
-- ⚠️ 兼容性策略（老数据不炸）：
--    两个新列都是「可空 + 有默认值」，ADD COLUMN IF NOT EXISTS 可重复执行。
--    老数据的 folder_path 为 NULL，业务层一律按「根目录」处理（COALESCE(folder_path,'')）。
--    不对老数据做 UPDATE 回填 —— 回填要扫全表，而且 NULL 与 "" 在业务层等价，没有必要。
--
-- ⚠️ 落库顺序：**DDL 必须先于代码上线**。
--    DO 里新增了 folderPath / deletedTime 字段，MyBatis-Plus 的 insert 会带上非 null 值 ——
--    虽然这两个字段平时都是 null（不进 INSERT 片段），但一旦有人显式赋值，
--    没建列的环境会直接报 "column ... does not exist"。
-- ============================================================================

-- ============ t_ai_customer_service_md_storage（知识库文件表 · 文件夹树的数据源）============
-- ⚠️ 真正的「知识库文档」在这一张表里（t_ai_customer_service_file_storage 是分片上传会话表），
--    所以文件夹路径挂在这张表上。
ALTER TABLE t_ai_customer_service_md_storage
    ADD COLUMN IF NOT EXISTS folder_path varchar(1024);

-- deleted_time 已有（契约要求「IF NOT EXISTS」，重复执行不报错）
ALTER TABLE t_ai_customer_service_md_storage
    ADD COLUMN IF NOT EXISTS deleted_time timestamptz;

-- ============ t_ai_customer_service_file_storage（分片上传会话表）============
-- 契约 §9.3 要求给这张表也加 folder_path：上传会话也归属某个文件夹，
-- 合并进知识库时把文件夹带过去（本期既有上传接口签名不许改，暂由「文件移动」接口维护）。
ALTER TABLE t_ai_customer_service_file_storage
    ADD COLUMN IF NOT EXISTS folder_path varchar(1024);

ALTER TABLE t_ai_customer_service_file_storage
    ADD COLUMN IF NOT EXISTS deleted_time timestamptz;

-- ============ 索引（部分索引：软删的行不进索引）============
CREATE INDEX IF NOT EXISTS idx_cs_file_folder
    ON t_ai_customer_service_file_storage (kb_id, folder_path) WHERE (deleted = false);

CREATE INDEX IF NOT EXISTS idx_cs_md_folder
    ON t_ai_customer_service_md_storage (kb_id, folder_path) WHERE (deleted = false);

-- ============ 任务队列快照表（可选，本期不建）============
-- 契约 §9.3 允许加一张 t_runtime_queue_snapshot 持久化队列快照。
-- 本期**不建**：队列状态全部从 md_storage / file_storage / file_chunk_info 实时聚合，
-- 没有需要快照持久化的状态（快照只会引入「快照与真实状态不一致」的新问题）。

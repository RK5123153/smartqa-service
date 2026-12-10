-- ============================================================
-- smartqa-auth —— 登录用户表(t_user)
-- 库:pg_chat(与 smartqa-memory / smartqa-chat 共库) · 归属:be-auth
--
-- ⚠️ 为什么要一张「用户表」:全仓此前没有任何登录态 —— 身份完全由客户端自报
--    (X-User-Id 请求头 / body 里的 operatorUserId),任何人都能把自己填成管理员。
--    t_user 是鉴权的**地基**:登录、BCrypt 密码、JWT 里的 sub 都指向这张表。
--
-- ⚠️ id 用 varchar(64) 而不是 bigserial(与 deploy/db/ 下其它表不同,这是刻意的):
--    现有数据里的 user_id 本来就是不透明字符串 —— t_member / t_organization_member /
--    t_organization.owner_user_id 等是 varchar(64)(实测值:'default-user'、
--    'u_01daf2b30b24'、'curl-user-b'…),而 t_chat.user_id / t_ai_agent.creator_user_id
--    是 bigint(实测值 1 / 0)。种子脚本要把这些**已经被引用的 id 原样**搬进来,
--    用自增主键就等于给所有既有数据换身份,历史行全部对不上。
--    所以:id = 既有 user_id 的字符串形态;新用户用 'u_' + 随机十六进制。
--
-- ⚠️ PostgreSQL 语法(bigserial / timestamptz / boolean),不许 AUTO_INCREMENT /
--    ENGINE=InnoDB / 内联 COMMENT。
-- ⚠️ 时间列一律 timestamptz;软删 deleted boolean + deleted_time timestamptz
--    (禁 @TableLogic —— PG boolean 会报类型错)。
-- ⚠️ 列表索引带 WHERE (deleted = false)。
-- ============================================================

-- ============ t_user（登录用户）============
CREATE TABLE IF NOT EXISTS t_user (
    id                   varchar(64)  PRIMARY KEY,
    username             varchar(64)  NOT NULL,
    password_hash        varchar(120) NOT NULL,      -- ⚠️ BCrypt 哈希(60 字符),绝不存明文
    display_name         varchar(120),
    email                varchar(120),
    avatar               varchar(512),
    status               varchar(16)  NOT NULL DEFAULT 'active',   -- active | disabled | locked
    must_change_password boolean      NOT NULL DEFAULT false,      -- 种子账号首次登录后强制改密
    last_login_at        timestamptz,
    deleted              boolean      NOT NULL DEFAULT false,
    deleted_time         timestamptz,
    create_time          timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time          timestamptz  NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- 登录名唯一(软删掉的账号不占坑:同一个 username 删了可以重建)
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_username ON t_user (username) WHERE (deleted = false);
-- 列表 / 状态过滤
CREATE INDEX        IF NOT EXISTS idx_user_list   ON t_user (deleted, id) WHERE (deleted = false);
CREATE INDEX        IF NOT EXISTS idx_user_status ON t_user (status, id) WHERE (deleted = false);

-- ============ seq_user_id（新账号的 ID 发号器）============
-- ⚠️ 为什么需要它:t_user.id 是 varchar(64),但会话 / 智能体 / 产物 / 知识库那些表的
--    user_id / owner_user_id / creator_user_id 是 **bigint**,那些模块用
--    AuthContext.requireUserIdAsLong() 取身份 —— id 不是数字就会抛 10001。
--    既有种子账号里 'default-user' / 'u_01daf2b30b24' / 'curl-user-*' 就是这种非数字 id
--    (它们是历史遗留,不能改:改了所有引用它们的历史行都对不上)。
--    所以:**新账号一律发数字 id**,从 100001 起步(避开既有的 0 / 1),发号器就是这条序列。
-- ⚠️ 别用 randomUUID 之类的非数字 id —— 那会让「新建账号 + 建智能体」在 enforced 下直接挂。
CREATE SEQUENCE IF NOT EXISTS seq_user_id START WITH 100001 INCREMENT BY 1;


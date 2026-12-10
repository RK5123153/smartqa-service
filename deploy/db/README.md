# deploy/db/ —— 数据库结构（DDL）的唯一真相

> ⚠️ **这个目录必须进版本库。**
> 库结构的唯一真相在这里 —— 换台机器，靠这些文件就能把库建出来。
> （历史：早期 `.gitignore` 忽略过整个 `docs/`，DDL 因此落在仓库根 `db/`；
> 2026-12-10 目录整理后整体迁到 `deploy/db/`。）

## 命名规则（**一个能力一个文件**，按能力划分，互不撞车）

| 文件 | 库 | 归属 | 内容 |
|---|---|---|---|
| `10_catalog_agent.sql` | pg_catalog | 智能体 | `t_ai_agent`、`t_user_favorite` |
| `11_catalog_toolbox.sql` | pg_catalog | 工具箱 | `t_toolbox_mcp_service`、`t_toolbox_skill_catalog`、`t_toolbox_skill_install`、`t_toolbox_engine_config`、`t_toolbox_credential` |
| `20_chat_artifact.sql` | pg_chat | 产物 | `t_ai_artifact` |
| `21_chat_automation.sql` | pg_chat | 自动化 | `t_ai_automation`、`t_ai_automation_run`、`t_ai_automation_grant`、`t_ai_notification` |
| `30_knowledge_folder.sql` | pg_knowledge | 知识库文件夹 | `ALTER TABLE t_ai_customer_service_file_storage ADD COLUMN folder_path`（路径串模型，不新建文件夹表） |
| `40_memory_org.sql` | pg_chat | 组织 | `t_organization`、`t_tenant`、`t_member`、`t_organization_member`、`t_org_join_request`、`t_org_agent_share`、`t_api_key`、`t_audit_log`、`t_user_setting` |
| `50_auth_user.sql` | pg_chat | auth | `t_user`（登录用户表；id 是 varchar(64)，不是 bigserial） |
| `60_user_id_unify.sql` | pg_chat | auth | 用户 ID 形状统一（bigint → varchar(64)）—— ⚠️ **本轮不执行**，见文件头的前置条件 |

## 铁律

1. **只写自己那一个文件** —— 不要往别人的文件里加表，也不要合并两个文件。
2. 文件内容 = **纯 SQL**（`;` 分隔），多张表用 `-- ============ <表名> ============` 分段。
3. **PostgreSQL 语法**（`bigserial` / `timestamptz` / `boolean` / `jsonb`）——
   **不许** `AUTO_INCREMENT` / `ENGINE=InnoDB` / `COMMENT '…'` 内联注释。
4. 时间列 `timestamptz`；软删 `deleted boolean NOT NULL DEFAULT false` + `deleted_time timestamptz`。
5. 列表索引带 `WHERE (deleted = false)`。
6. 唯一索引 `uk_<表名去t_去下划线>_<列>`，普通索引 `idx_<表名去t_去下划线>_<列1>_<列2>`。

## 怎么应用上去（项目**没有** Flyway/Liquibase，必须手工执行）

本机没有 `psql`，用 Python + psycopg2：

```bash
cd F:/SystemFiles/Desktop/claudeAIGC/smartqa-service
python - <<'PY'
import psycopg2, pathlib
db = 'pg_catalog'                                   # 改成你的库
sql = pathlib.Path('deploy/db/10_catalog_agent.sql').read_text(encoding='utf-8')
c = psycopg2.connect(host='192.168.100.101', port=5432, dbname=db,
                      user='postgres', password='postgres', connect_timeout=5)
cur = c.cursor()
cur.execute(sql)
c.commit()
print('OK:', db)
PY
```

建完必须验（把真实输出贴进交付报告）：

```bash
python -c "
import psycopg2
c=psycopg2.connect(host='192.168.100.101',port=5432,dbname='pg_catalog',user='postgres',password='postgres')
cur=c.cursor(); cur.execute(\"select table_name from information_schema.tables where table_schema='public' order by 1\")
print([r[0] for r in cur.fetchall()])"
```

> 🔴 **没建表 = 接口 500 = 任务不算完成。**

## 相关文档

- 契约（接口 / 错误码 / 包名 / 表结构）：[`docs/api/contract.md`](../../docs/api/contract.md)
- 建表 SQL 模板：[`docs/development/database.md`](../../docs/development/database.md)
- 代码风格：[`docs/development/code-style.md`](../../docs/development/code-style.md)

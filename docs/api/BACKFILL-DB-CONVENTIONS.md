# BACKFILL-DB-CONVENTIONS —— 新增后端能力的数据库约定

> **lead 实测产出**（2026-12-06，来源：真实连库查询 + 现有 DO 源码）
> 用途：6 个并行实现者新建表 / DO / Mapper 时**统一照抄这一份**。
> 契约（接口路径、错误码、归属包名）见 `docs/api/BACKFILL-CONTRACT.md`。

---

## 0. 三条最容易踩的坑（先看这个）

| # | 坑 | 正确做法 |
|---|---|---|
| 1 | **数据库是 PostgreSQL，不是 MySQL** | DDL 用 PG 语法：`bigserial` / `timestamptz` / `boolean` / `jsonb`。**不要写** `AUTO_INCREMENT`、`ENGINE=InnoDB`、`COMMENT '...'` 内联注释 |
| 2 | **时间字段 Java 侧用 `Instant`，不是 `LocalDateTime`** | 列是 `timestamptz`，pgjdbc 拒绝转 `LocalDateTime`（见 `AiCsKnowledgeBaseDO` 的类注释） |
| 3 | **仓库里没有任何 `.sql` 文件**，也没有 Flyway/Liquibase | 新 DDL 落到 `docs/sql/` 下的独立文件；**要手工执行**，没建表 → 接口直接 500 |

---

## 1. 数据库拓扑

全部在 `192.168.100.101:5432`，账号 `postgres/postgres`，驱动 URL **必须**带 `jdbc:p6spy:` 前缀。

| 库 | 归属模块 | 现有表 |
|---|---|---|
| `pg_catalog` | smartqa-catalog、smartqa-media | `t_ai_model` |
| `pg_chat` | smartqa-chat、smartqa-memory | `t_chat`、`t_chat_message` |
| `pg_knowledge` | smartqa-knowledge | `t_ai_cs_knowledge_base`、`t_ai_customer_service_file_storage`、`t_ai_customer_service_md_storage`、`t_file_chunk_info` |
| `pg_retrieval` | smartqa-retrieval | `t_kg_document`、`t_vector_store` |
| `robot` | 遗留 / 测试 | （本次不动） |

> ⚠️ **一个模块一张库**。新表落在**该模块自己的库**里，别往 `pg_knowledge` 里塞智能体的表。

---

## 2. 建表 SQL 模板（照抄这个形状）

```sql
-- 智能体
CREATE TABLE IF NOT EXISTS t_ai_agent (
    id          bigserial     PRIMARY KEY,
    code        varchar(64)   NOT NULL,
    name        varchar(60)   NOT NULL,
    description varchar(255),
    enabled     boolean       NOT NULL DEFAULT true,
    deleted     boolean       NOT NULL DEFAULT false,
    deleted_time timestamptz,
    create_time timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamptz   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_agent_code ON t_ai_agent (code);
CREATE INDEX        IF NOT EXISTS idx_ai_agent_list  ON t_ai_agent (enabled, deleted, id);
```

### 字段约定（从 `t_ai_model` / `t_ai_cs_knowledge_base` / `t_chat` 反推）

| 列 | 类型 | 约束 | 备注 |
|---|---|---|---|
| `id` | `bigserial` | PK，索引名 `<table>_pkey` | MyBatis-Plus 侧 `IdType.AUTO` |
| `code` | `varchar(64)` | NOT NULL + **唯一索引** | 机器可读稳定标识 |
| `name` | `varchar(60)` | NOT NULL | 展示名 |
| `description` | `varchar(255)` | 可空 | |
| `enabled` | `boolean` | NOT NULL DEFAULT true | 软开关 |
| `deleted` | `boolean` | NOT NULL DEFAULT false | **逻辑删除** |
| `deleted_time` | `timestamptz` | 可空 | 与 `deleted` 成对 |
| `sort_no` | `integer` | NOT NULL DEFAULT 0 | 排序（列表类表都带） |
| `create_time` | `timestamptz` | NOT NULL DEFAULT CURRENT_TIMESTAMP | |
| `update_time` | `timestamptz` | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

### 索引命名

- 唯一索引：`uk_<表名去t_去下划线>_<列>` —— 例 `uk_ai_model_code`、`uk_chat_uuid`
- 普通索引：`idx_<表名去t_去下划线>_<列1>_<列2>` —— 例 `idx_ai_model_enabled_sort`
- 部分索引（带 `WHERE`）：`idx_<...>` —— 例 `idx_chat_scene_user_update_time`（`WHERE (deleted = false)`）

### 逻辑删除的索引坑

`t_chat` 的列表索引都带 `WHERE (deleted = false)` —— **软删数据量大了以后要靠部分索引保性能**。新表的列表索引也这么建。

---

## 3. MyBatis-Plus DO 模板（照抄 `AiCsKnowledgeBaseDO`）

```java
package com.smartqa.knowledge.domain.dos;   // <模块>.domain.dos

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_agent")
public class AiAgentDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;
    private String name;
    private String description;
    private Boolean enabled;
    private Boolean deleted;

    /** 创建时间(数据库默认值 CURRENT_TIMESTAMP) */
    private Instant createTime;

    /** 更新时间(数据库默认值 CURRENT_TIMESTAMP + 触发器自动维护) */
    private Instant updateTime;
}
```

要点：
- 类名 `Ai*DO`；包 `<模块>.domain.dos`；Mapper 放 `<模块>.domain.mapper`
- `@Data @Builder @NoArgsConstructor @AllArgsConstructor` 四个注解齐全
- `@TableName("t_xxx")` + `@TableId(type = IdType.AUTO)`
- **下划线 ↔ 驼峰自动映射**（`create_time` ↔ `createTime`），不要手写 `@TableField`
- 字段类型：`varchar` → `String`、`bigint` → `Long`、`integer` → `Integer`、`boolean` → `Boolean`、`timestamptz` → **`Instant`**、`jsonb` → `String`（或自定义 TypeHandler）

---

## 4. DDL 怎么真正应用上去

仓库**没有**自动建表机制，必须手工执行。本机**没有 `psql`**，但已装好 Python 的 `psycopg2`（`psycopg2-binary 2.9.13`），用它最省事：

```bash
cd F:/SystemFiles/Desktop/claudeAIGC/smartqa-service
python - <<'PY'
import psycopg2, pathlib
db = 'pg_catalog'                                   # 改成你的库
sql = pathlib.Path('docs/sql/V1__backfill_agent.sql').read_text(encoding='utf-8')
c = psycopg2.connect(host='192.168.100.101', port=5432, dbname=db,
                      user='postgres', password='postgres', connect_timeout=5)
cur = c.cursor()
cur.execute(sql)
c.commit()
print('OK:', db)
PY
```

检查表是否建上：

```bash
python -c "
import psycopg2
c=psycopg2.connect(host='192.168.100.101',port=5432,dbname='pg_catalog',user='postgres',password='postgres')
cur=c.cursor(); cur.execute(\"select table_name from information_schema.tables where table_schema='public' order by 1\")
print([r[0] for r in cur.fetchall()])"
```

**每张新表建完都要跑一次上面这个检查，把真实输出贴进你的交付报告。**
没建表 = 接口 500 = 任务没完成。

### ✅ 这套写法已被 lead 实测跑通（2026-12-06）

用**上面这个模板**在 `pg_catalog` 建了一张探针表再删掉,实测产出:

```
id          bigint                    NO   nextval('..._id_seq'::regclass)
code        character varying         NO
name        character varying         NO
description character varying         YES
enabled     boolean                   NO   true
deleted     boolean                   NO   false
deleted_time timestamp with time zone YES
create_time timestamp with time zone NO   CURRENT_TIMESTAMP
update_time timestamp with time zone NO   CURRENT_TIMESTAMP
IDX: t_lead_ddl_probe_pkey            UNIQUE (id)
IDX: uk_lead_ddl_probe_code           UNIQUE (code)
IDX: idx_lead_ddl_probe_list          btree (enabled, deleted, id)
```

→ **列类型/默认值/索引命名与既有表(`t_ai_model`、`t_ai_cs_knowledge_base`)完全一致**,照抄模板即可。
→ 探针表已清理干净(`剩余: 0`),`pg_catalog` 无残留。


---

## 5. DDL 文件落点

> ⚠️ **lead 更正（2026-12-06）**：原写的 `docs/sql/` **作废** —— 当时 `.gitignore` 忽略整个 `docs/`,
> 整个目录不进版本库。DDL 是「库结构的唯一真相」,**必须进版本库**。
> （2026-12-10 目录整理后 `docs/` 已进版本库，DDL 由仓库根 `db/` 迁到 `deploy/db/`。）

- 目录：**`deploy/db/`**(未被 gitignore)
- 命名：**一个能力一个文件** —— 例
  ```
  deploy/db/10_catalog_agent.sql
  deploy/db/11_catalog_toolbox.sql
  deploy/db/20_chat_artifact.sql
  deploy/db/21_chat_automation.sql
  deploy/db/30_knowledge_folder.sql
  deploy/db/40_memory_org.sql
  ```
- **一个能力一个文件** = 同一模块的多个实现者也不会撞车
- 文件内容 = 纯 SQL(`;` 分隔),可直接被上面的脚本执行;多张表用
  `-- ============ <表名> ============` 分段


---

## 6. 与前端/网关的连接点（速查）

| 项 | 约定 |
|---|---|
| 响应信封 | `Response<T>`（`com.smartqa.common.utils.Response`） |
| 分页响应 | `PageResponse<T>`，分页字段在**信封顶层**（`total`/`size`/`current`/`pages`） |
| 游标分页响应 | 信封顶层 `size`/`hasMore`/`nextCursor` |
| Controller 注解 | 类上 `@Tag`，方法上 `@Operation(summary=..., description=...)` + **`@ApiOperationLog(description=...)`** |
| 请求体校验 | `@RequestBody @Valid XxxReqVO` |
| VO 位置 | `<模块>.model.vo.customer.XxxVO`（VO 用 `lombok.Data @Builder`） |
| 业务异常 | 抛 `BizException`，错误码取 `ResponseCodeEnum`（**只加不改**已有项） |
| 网关 | 路径成对写 `/xxx` 与 `/api/xxx`，带 `RewritePath=/api/(?<seg>.*), /${seg}` |

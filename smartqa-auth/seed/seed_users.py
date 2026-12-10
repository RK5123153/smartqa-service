#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
t_user 种子脚本 —— 把「库里已经被引用过的 user_id」变成能登录的用户。

为什么需要它
------------
全仓此前没有鉴权,身份是客户端自报的(X-User-Id / operatorUserId)。这些 id 已经
散落在各张表里(t_member / t_organization_member / t_chat / t_ai_agent …)。
接上鉴权后,登录拿到的是 t_user.id —— **必须和这些既有 id 一模一样**,
否则历史数据(会话、组织成员、审计日志)全部对不上号。

所以本脚本:扫出所有被引用过的 distinct user_id → 建 t_user 行(id 原样保留)
→ 初始密码统一(全部账号同一个初始密码)→ must_change_password = true
(登录后必须改密,见 JwtAuthFilter 的 AUTH_PASSWORD_MUST_CHANGE 拦截)。

用法
----
    cd F:/SystemFiles/Desktop/claudeAIGC/smartqa-service
    # 先看会插什么(不写库)
    python smartqa-auth/seed/seed_users.py --dry-run
    # 真插
    SEED_INITIAL_PASSWORD='<你自己定的初始密码>' python smartqa-auth/seed/seed_users.py

⚠️ 初始密码**别用默认值上生产** —— 默认值只为了本机联调方便,写死在脚本里。
   生产用 SEED_INITIAL_PASSWORD 环境变量传,跑完把密码交到对应人手上(登录后强制改密)。
⚠️ 幂等:已存在的 id 直接跳过(不会覆盖别人的密码)。
⚠️ 本机没有 psql,统一用 python + psycopg2(见 db/README.md)。
"""

import argparse
import os
import re
import sys

import bcrypt
import psycopg2

# Windows 控制台默认是 GBK,中文能打但 emoji(⚠️)会抛 UnicodeEncodeError —— 统一按 UTF-8 输出
for _stream in (sys.stdout, sys.stderr):
    if hasattr(_stream, "reconfigure"):
        try:
            _stream.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass

PG_HOST = os.environ.get("PG_HOST", "192.168.100.101")
PG_PORT = int(os.environ.get("PG_PORT", "5432"))
PG_USER = os.environ.get("PG_USER", "postgres")
PG_PASSWORD = os.environ.get("PG_PASSWORD", "postgres")

# t_user 落在 pg_chat(与 t_member / t_organization_member 同库,见 deploy/db/50_auth_user.sql)
AUTH_DB = "pg_chat"

# 初始密码:环境变量优先;默认值仅供本机联调
DEFAULT_INITIAL_PASSWORD = "SmartQA@2026"

# ── 去哪儿找「被引用过的 user_id」────────────────────────────────────────
# (库, 表, 列)。列是 bigint 的会 CAST 成 text 再收集 —— 因为 t_user.id 是 varchar(64),
# bigint 的 0 / 1 也要能原样搬进来。
USER_ID_SOURCES = [
    ("pg_chat", "t_member", "user_id"),
    ("pg_chat", "t_organization_member", "user_id"),
    ("pg_chat", "t_organization_member", "representative_user_id"),
    ("pg_chat", "t_organization", "owner_user_id"),
    ("pg_chat", "t_tenant", "owner_user_id"),
    ("pg_chat", "t_chat", "user_id"),
    ("pg_chat", "t_ai_artifact", "owner_user_id"),
    ("pg_chat", "t_ai_automation", "owner_user_id"),
    ("pg_chat", "t_ai_notification", "owner_user_id"),
    ("pg_chat", "t_api_key", "owner_user_id"),
    ("pg_chat", "t_audit_log", "actor_user_id"),
    ("pg_chat", "t_audit_log", "target_user_id"),
    ("pg_chat", "t_org_join_request", "user_id"),
    ("pg_chat", "t_org_agent_share", "shared_by_user_id"),
    ("pg_catalog", "t_ai_agent", "creator_user_id"),
    ("pg_catalog", "t_user_favorite", "user_id"),
    ("pg_knowledge", "t_ai_customer_service_file_storage", "user_id"),
    ("pg_knowledge", "t_ai_customer_service_md_storage", "user_id"),
]

# ── 去哪儿找「这个人叫什么」(优先当登录名 / 展示名)────────────────────────
USERNAME_SOURCES = [
    ("pg_chat", "t_member", "user_id", "username"),
    ("pg_chat", "t_organization_member", "user_id", "username"),
    ("pg_chat", "t_org_join_request", "user_id", "username"),
    ("pg_chat", "t_org_agent_share", "shared_by_user_id", "shared_by_username"),
]

# 登录名允许的字符(和 t_user.username 的唯一索引配合;也挡住把奇怪字符带进登录名)
USERNAME_SAFE = re.compile(r"[^A-Za-z0-9._-]")


def connect(db):
    return psycopg2.connect(
        host=PG_HOST, port=PG_PORT, dbname=db,
        user=PG_USER, password=PG_PASSWORD, connect_timeout=5,
    )


def collect_user_ids():
    """扫所有来源,返回 {user_id: [来源说明, ...]}。NULL / 空串不算。"""
    found = {}
    conns = {}
    try:
        for db, table, column in USER_ID_SOURCES:
            try:
                conn = conns.get(db) or connect(db)
                conns[db] = conn
                cur = conn.cursor()
                cur.execute(
                    f"SELECT DISTINCT {column}::text FROM {table} "
                    f"WHERE {column} IS NOT NULL AND btrim({column}::text) <> ''"
                )
                for (raw,) in cur.fetchall():
                    uid = raw.strip()
                    found.setdefault(uid, []).append(f"{db}.{table}.{column}")
            except Exception as exc:  # 表不在 / 列名变了:跳过并说明,别让整个种子挂掉
                print(f"  ! 跳过 {db}.{table}.{column}: {exc}", file=sys.stderr)
    finally:
        for conn in conns.values():
            conn.close()
    return found


def collect_usernames():
    """返回 {user_id: 显示名} —— 取第一个非空的名字。"""
    names = {}
    conns = {}
    try:
        for db, table, id_col, name_col in USERNAME_SOURCES:
            try:
                conn = conns.get(db) or connect(db)
                conns[db] = conn
                cur = conn.cursor()
                cur.execute(
                    f"SELECT {id_col}::text, {name_col} FROM {table} "
                    f"WHERE {id_col} IS NOT NULL AND {name_col} IS NOT NULL "
                    f"AND btrim({name_col}) <> ''"
                )
                for uid, name in cur.fetchall():
                    uid = uid.strip()
                    if uid and uid not in names:
                        names[uid] = name.strip()
            except Exception as exc:
                print(f"  ! 跳过 {db}.{table}.{name_col}: {exc}", file=sys.stderr)
    finally:
        for conn in conns.values():
            conn.close()
    return names


def sanitize_username(raw):
    """把任意字符串收拾成能当登录名的样子(长度 ≤ 64)。"""
    cleaned = USERNAME_SAFE.sub("_", (raw or "").strip())
    cleaned = cleaned.strip("._-")
    if not cleaned:
        return ""
    return cleaned[:64]


def create_one(username, display_name, initial_password, password_hash):
    """
    新建**一个**账号 —— id 由 `seq_user_id` 发号,**一定是数字**。

    ⚠️ 为什么必须是数字:会话 / 智能体 / 产物 / 知识库那些表的 user_id / owner_user_id 是
    bigint,对应模块用 `AuthContext.requireUserIdAsLong()` 取身份 —— id 不是数字就抛 10001,
    「新建账号 + 建智能体」在 enforced 下直接挂。既有种子账号里那 6 个非数字 id 是历史遗留
    (不能改:改了引用它们的历史行全对不上),所以只约束**新**账号。
    """
    username = sanitize_username(username)
    if not username:
        print("[create] 登录名不能为空(只允许字母/数字/._-)", file=sys.stderr)
        return 1

    conn = connect(AUTH_DB)
    conn.autocommit = False
    cur = conn.cursor()
    try:
        cur.execute("SELECT nextval('seq_user_id')")
        uid = str(cur.fetchone()[0])
        cur.execute(
            """
            INSERT INTO t_user
                   (id, username, password_hash, display_name, status,
                    must_change_password, create_time, update_time)
            VALUES (%s, %s, %s, %s, 'active', true, now(), now())
            """,
            (uid, username, password_hash, (display_name or username)[:120]),
        )
        conn.commit()
    except psycopg2.errors.UniqueViolation:
        conn.rollback()
        conn.close()
        print(f"[create] 登录名 {username!r} 已被占用(uk_user_username),换个名字。", file=sys.stderr)
        return 1
    except psycopg2.errors.UndefinedTable as exc:
        conn.rollback()
        conn.close()
        print(f"[create] 库结构没准备好:{exc}\n"
              f"        先把 deploy/db/50_auth_user.sql 应用上去(含 seq_user_id 发号器)。", file=sys.stderr)
        return 1
    conn.close()

    print(f"[create] 新建账号 id={uid} username={username} "
          f"(数字 id → bigint 列的模块可直接用 requireUserIdAsLong())")
    print("[create] 初始密码(登录后强制改密):")
    print(f"        {initial_password}")
    return 0


def main():
    parser = argparse.ArgumentParser(description="把库里已引用的 user_id 变成 t_user 行")
    parser.add_argument("--dry-run", action="store_true", help="只打印,不写库")
    parser.add_argument("--create-user", metavar="USERNAME",
                        help="只新建一个账号(登录名 = 传入的 USERNAME;id 由 seq_user_id 发号,一定是数字),"
                             "不做全量种子")
    parser.add_argument("--display-name", metavar="NAME", help="配合 --create-user 的展示名")
    args = parser.parse_args()

    initial_password = os.environ.get("SEED_INITIAL_PASSWORD") or DEFAULT_INITIAL_PASSWORD
    password_hash = bcrypt.hashpw(initial_password.encode("utf-8"), bcrypt.gensalt(rounds=10)).decode("utf-8")

    if args.create_user:
        return create_one(args.create_user, args.display_name, initial_password, password_hash)

    print(f"[seed] 目标库 {AUTH_DB} · host {PG_HOST}:{PG_PORT}")
    print("[seed] 扫 distinct user_id …")
    user_ids = collect_user_ids()
    if not user_ids:
        print("[seed] 一个 user_id 都没扫到 —— 库是空的?先确认连接对不对。")
        return 1

    usernames = collect_usernames()
    print(f"[seed] 扫到 {len(user_ids)} 个 distinct user_id, {len(usernames)} 个带名字")

    conn = connect(AUTH_DB)
    conn.autocommit = False
    cur = conn.cursor()

    # 已经存在的 id(幂等:不覆盖别人的密码)
    cur.execute("SELECT id FROM t_user")
    existing_ids = {row[0] for row in cur.fetchall()}
    # 已经被占用的登录名(唯一索引 uk_user_username 是部分索引,这里按软删无关的全量查一遍更保险)
    cur.execute("SELECT username FROM t_user WHERE deleted = false")
    taken_usernames = {row[0] for row in cur.fetchall()}

    created, skipped = [], []
    for uid in sorted(user_ids):
        if uid in existing_ids:
            skipped.append(uid)
            continue

        raw_name = usernames.get(uid) or ""
        # 既有数据里的「名字」有些其实是邮箱(t_member.username 实测有 probe@example.com)——
        # 邮箱进 email 列,登录名从 @ 前面那段取;不是邮箱就整个当登录名。
        email = raw_name if "@" in raw_name else None
        login_hint = raw_name.split("@", 1)[0] if email else raw_name
        display_name = raw_name or uid
        base = sanitize_username(login_hint) or sanitize_username(f"user_{uid}")
        if not base:
            base = "user"
        username = base
        suffix = 2
        while username in taken_usernames:
            username = f"{base[:60]}_{suffix}"
            suffix += 1
        taken_usernames.add(username)

        row = (uid, username, password_hash, display_name[:120], email, "active", True)
        if args.dry_run:
            print(f"  [dry-run] id={uid!r} username={username!r} display={display_name!r} "
                  f"email={email!r} 来源={','.join(user_ids[uid])}")
        else:
            cur.execute(
                """
                INSERT INTO t_user
                       (id, username, password_hash, display_name, email, status,
                        must_change_password, create_time, update_time)
                VALUES (%s, %s, %s, %s, %s, %s, %s, now(), now())
                ON CONFLICT (id) DO NOTHING
                """,
                row,
            )
        created.append((uid, username, display_name, email, ",".join(user_ids[uid])))

    if args.dry_run:
        conn.rollback()
        print(f"\n[seed] dry-run 结束:会新建 {len(created)} 个,已存在跳过 {len(skipped)} 个")
        conn.close()
        return 0

    conn.commit()

    # 建完必须验(把真实输出贴进交付报告)
    cur.execute("SELECT count(*) FROM t_user WHERE deleted = false")
    total = cur.fetchone()[0]
    conn.close()

    print(f"\n[seed] 新建 {len(created)} 个用户,已存在跳过 {len(skipped)} 个,t_user 现有 {total} 行")
    print(f"{'user_id':<24} {'username':<24} {'display_name':<24} 来源")
    for uid, username, display_name, email, src in created:
        print(f"{uid:<24} {username:<24} {display_name[:22]:<24} {src}")
    print("\n[seed] 初始密码(全部账号相同,登录后强制改密):")
    print(f"        {initial_password}")
    print("[seed] ⚠️ must_change_password = true —— 除 /v1/auth/password、/v1/auth/me、"
          "/v1/auth/logout 外,enforced 模式下其它端点一律 403 AUTH_PASSWORD_MUST_CHANGE")
    return 0


if __name__ == "__main__":
    sys.exit(main())

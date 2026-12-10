#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""重新生成 docs/api/API-UNIFICATION.md 的 §3（现状表 + 历史 old→new 映射）。

用法：python tools/docgen/_gen_unification_tables.py

为什么做成脚本：§3 是**派生数据**，不是手写内容。
  · 「现状表」的真源是源码 —— 由 tools/docgen/_scan_ctrl.py 扫出来；
  · 「历史 old→new 映射」的真源是网关别名 —— 由 application.yml 解析出来。
手抄一遍就等于多一处会过期的副本，所以这里生成、用时重跑。

⚠️ 本脚本只替换 §3（从 `## 3.` 到下一个 `## ` 之前），其余章节一个字不动。
⚠️ 依赖 docs/api/_controller-inventory.md 是最新的 —— 先跑 `python tools/docgen/_scan_ctrl.py`。
"""

import re
import sys
import pathlib
import collections

try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

try:
    import yaml
except ImportError:
    print("需要 pyyaml：pip install pyyaml")
    sys.exit(2)

ROOT = pathlib.Path(__file__).resolve().parents[2]
DOC = ROOT / 'docs/api/API-UNIFICATION.md'
INV = ROOT / 'docs/api/_controller-inventory.md'
YML = ROOT / 'smartqa-gateway/src/main/resources/application.yml'

MODULE_TO_SERVICE = {
    'smartqa-auth': 'auth', 'smartqa-catalog': 'catalog', 'smartqa-chat': 'chat',
    'smartqa-memory': 'memory', 'smartqa-knowledge': 'knowledge',
    'smartqa-media': 'media', 'smartqa-retrieval': 'retrieval',
}

# ══════════════════════════════════════════════════════════════
# 1. 现状表 —— 从 _controller-inventory.md 读
# ══════════════════════════════════════════════════════════════
rows = []
for m in re.finditer(r'^\| (\d+) \| ([^|]+)\| ([^|]+)\| `([^`]*)` \| (\d+) \| ([^|]*)\|',
                     INV.read_text(encoding='utf-8'), re.M):
    rows.append(dict(no=int(m.group(1)), module=m.group(2).strip(), cls=m.group(3).strip(),
                     base=m.group(4), n=int(m.group(5)), tag=m.group(6).strip()))

if not rows:
    print("没从 %s 解析出任何 Controller —— 先跑 python tools/docgen/_scan_ctrl.py" % INV)
    sys.exit(2)

by_module = collections.OrderedDict()
for r in rows:
    by_module.setdefault(r['module'], []).append(r)

by_base = collections.defaultdict(list)
for r in rows:
    by_base[r['base']].append(r)

total_ep = sum(r['n'] for r in rows)
internal_ep = sum(r['n'] for r in rows if r['base'].startswith('/internal/'))
external_ep = total_ep - internal_ep

# ══════════════════════════════════════════════════════════════
# 2. 历史 old→new —— 从网关别名解析
# ══════════════════════════════════════════════════════════════
cfg = yaml.safe_load(YML.read_text(encoding='utf-8'))
routes = cfg['spring']['cloud']['gateway']['server']['webflux']['routes']

aliases = []
for r in routes:
    if not r['id'].startswith('legacy'):
        continue
    paths = [x.strip() for p in r.get('predicates', []) if p.startswith('Path=')
             for x in p[len('Path='):].split(',')]
    old = [p for p in paths if not p.startswith('/api/')]
    rw = [f for f in (r.get('filters') or []) if f.startswith('RewritePath=')
          and not f.startswith('RewritePath=/api/')]
    # RewritePath=<regex>, <replacement>  →  把 ${seg} 还原成 /**
    new = ''
    if rw:
        _rx, _, repl = rw[0].partition(',')
        new = re.sub(r'\$\{seg\}', '**', repl.strip())
        new = re.sub(r'\$$', '', new)
    uri = r.get('uri', '')
    svc = uri.replace('lb://smartqa-', '') if uri.startswith('lb://smartqa-') else uri
    aliases.append(dict(id=r['id'], old=' / '.join(old), new=new, svc=svc))

blocked = [r['id'] for r in routes
           if any(f.startswith('SetStatus=403') for f in (r.get('filters') or []))]

# ══════════════════════════════════════════════════════════════
# 3. 输出 §3
# ══════════════════════════════════════════════════════════════
L = []
W = L.append

W("## 3. 全量清单（**现状表** + **历史 old→new 映射**）")
W("")
W("> ⚠️ **本节是派生数据，由 `tools/docgen/_gen_unification_tables.py` 生成，不要手改。**")
W("> 重新生成：`python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py`")
W(">")
W("> **为什么拆成两张表**：路径统一**已经落地**，源码里现在只有 `/v1/**` 和 `/internal/**`。")
W("> 「现状表」回答「现在有什么」；「历史映射」回答「旧调用方打到哪」—— 后者只在")
W("> **网关别名还没下线**的这一个周期里有意义，下线后整张表都可以删。")
W("")
W("### 3.0 口径")
W("")
W("| 项 | 数量 |")
W("|---|---|")
W("| Controller 类 | **%d** |" % len(rows))
W("| 方法级端点 | **%d**（对外 **%d** + 内部 **%d**） |" % (total_ep, external_ep, internal_ep))
W("| 网关路由 | **%d** 条（%d 条业务 + %d 条 403 拦截 + %d 条旧路径别名） |"
  % (len(routes), len(routes) - len(aliases) - len(blocked), len(blocked), len(aliases)))
W("")
W("- **端点数只数方法级映射**（`@GetMapping` / `@PostMapping` / …）。类级 `@RequestMapping`")
W("  是前缀、**不是端点** —— 早先被误记成 `ANY /<base>` 条目，导致每个 Controller 的端点数都 +1，已修。")
W("- **`/internal/**` 本轮不动**，网关继续 403（`block-internal`）。")
W("- 完整逐端点明细见 `docs/api/_controller-inventory.md`（由 `tools/docgen/_scan_ctrl.py` 生成）。")
W("")
W("### 3.1 现状表 —— 每个 Controller 现在挂在哪")
W("")
for mod, rs in by_module.items():
    W("**`%s`**（%d 个类 / %d 个端点）" % (mod, len(rs), sum(x['n'] for x in rs)))
    W("")
    W("| Controller | base | 端点数 | @Tag |")
    W("|---|---|---|---|")
    for r in rs:
        W("| `%s` | `%s` | %d | %s |" % (r['cls'], r['base'], r['n'], r['tag'] or "—"))
    W("")

W("### 3.2 现状表里必须知道的三件事")
W("")
W("#### ① 两个 base 被两个 Controller 共用（**已批准，靠方法段错开**）")
W("")
W("| base | 共用的类 | 端点数 | 为什么不冲突 |")
W("|---|---|---|---|")
for b in sorted(by_base):
    v = by_base[b]
    if len(v) < 2:
        continue
    W("| `%s` | %s | %s | 方法段完全错开，Spring 不会 ambiguous mapping；"
      "由 `ControllerPathTests` 的 `SHARED_DOMAIN_ALLOWLIST` 钉住 |"
      % (b, " + ".join("`%s`" % x['cls'] for x in v),
         " / ".join(str(x['n']) for x in v)))
W("")
W("⚠️ **新增共用 base 必须先在本文件立项**，然后加进")
W("`smartqa-chat/src/test/java/com/smartqa/chat/controller/ControllerPathTests.java`")
W("的 `SHARED_DOMAIN_ALLOWLIST` —— 否则 `noDomainSharedAcrossControllerClasses` 会红。")
W("同一个 domain 归两个类意味着「谁负责这个 domain」要靠读方法段才能看出来，很容易撞车。")
W("")
W("#### ② `/v1/chats/{uuid}` 会吃掉字面量路径")
W("")
W("`ChatSessionController`（memory）的 `GET|DELETE /v1/chats/{uuid}` 在 Spring 里会匹配")
W("`/v1/chats/completion`、`/v1/chats/new`、`/v1/chats/list` 等字面量路径。")
W("**memory 侧必须把路径变量约束成 UUID 格式**：")
W("`@GetMapping(\"/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}\")`。")
W("（注意：主聊天接口已经迁到 `/v1/chat/completions`，不在 `/v1/chats` 下，")
W("所以**跨服务抢路由**的风险已经没了；剩下的是 **memory 内部**的遮蔽。）")
W("")
W("#### ③ `/v1/settings` 根路径与子路径共存")
W("")
W("`SettingsController` 同时提供 `GET /v1/settings`（根）和 `POST /v1/settings/update`、")
W("`GET /v1/settings/assistant` 等子路径。网关别名因此要写**两条**")
W("（`legacy-v13-settings-root` 精确匹配根 + `legacy-v13-settings` 通配子路径）。")
W("")

W("### 3.3 domain → 服务 对照")
W("")
W("| domain | 服务 | 声明它的 Controller |")
W("|---|---|---|")
dom = collections.OrderedDict()
for r in sorted(rows, key=lambda x: (x['base'], x['cls'])):
    if r['base'].startswith('/internal/'):
        continue
    d = r['base'].rstrip('/').split('/')[-1]
    dom.setdefault((d, MODULE_TO_SERVICE.get(r['module'], '?')), []).append(r['cls'])
for (d, svc), clss in dom.items():
    W("| `%s` | %s | %s |" % (d, svc, "、".join("`%s`" % c for c in clss)))
W("")
W("⚠️ **`chat` 这个 domain 的两个 Controller 分属两个服务**：")
W("`ChatClientController` + `ChatCompletionController`（chat 服务）都在 `/v1/chat` 下，")
W("而 `/v1/chats`（**多个 s**）是 memory 的会话域 —— **别把这两个 domain 搞混**，")
W("它们只差一个字母。")
W("")

W("### 3.4 历史 old→new 映射（**仅在别名存续期间有效**）")
W("")
W("> **真源是网关 `application.yml` 的 `legacy-*` 路由** —— 每条 `RewritePath` 就是一次 old→new。")
W("> 前端 / 运维脚本要判断「旧路径现在打到哪」，看这张表；")
W("> 要判断「能不能删别名」，看 §4.3 的下线清单与判定条件。")
W("")
W("| # | 旧路径 | → | 新路径 | 服务 | 网关 route id |")
W("|---|---|---|---|---|---|")
for i, a in enumerate(aliases, 1):
    W("| %d | `%s` | → | `%s` | %s | `%s` |" % (i, a['old'], a['new'], a['svc'], a['id']))
W("")
W("**403 拦截（不对外）**：" + "、".join("`%s`" % b for b in blocked))
W("")
W("- `block-internal` 挡 `/internal/**`（含 `/api/internal/**`）—— 服务间接口，不该暴露到公网。")
W("- `block-admin` 挡 `/admin/**` **和** `/v1/admins/**`（含 `/api` 前缀）—— 运维接口从公网摘掉，")
W("  需要时**直连 memory 8085**；`AdminController` 的代码**保留未删**。见 §7.3。")
W("- ⚠️ 别名表里**没有** `/admin/**` —— 因为它已被 `block-admin` 挡掉，不是「忘了写」。")
W("")
W("**为什么旧前缀是逐条枚举、而不是 `/v13/**` 通配兜底**：")
W("漏掉的旧前缀会 **404（带 `requestId`，一眼看出是网关没命中）**，")
W("比「静默打到另一个服务」好排查。")
W("")

# ══════════════════════════════════════════════════════════════
# 3b. §10 —— 各模块名下 Controller（现状）
# ══════════════════════════════════════════════════════════════
# 任务号是手工维护的（任务板会变），Controller 清单从源码来 —— 两者分开，
# 避免「任务号改了忘了同步 Controller」或反之。
OWNER = {
    'smartqa-auth': ('be-auth', '#2 / #24'),
    'smartqa-catalog': ('be-catalog-agent / be-catalog-toolbox', '#4 / #5 / #17 / #18'),
    'smartqa-chat': ('be-chat-core / be-chat-auto', '#8 / #9 / #21 / #22'),
    'smartqa-memory': ('be-memory-org / be-memory-chat', '#6 / #7 / #19 / #20'),
    'smartqa-knowledge': ('be-knowledge', '#10 / #23'),
    'smartqa-media': ('be-knowledge（T10 一并负责）', '#10 / #23'),
    'smartqa-retrieval': ('（本轮不动）', '—'),
}

S10 = []
A = S10.append
A("## 10. 各模块名下的 Controller（**现状**）")
A("")
A("> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 生成**（Controller 清单来自源码，任务号手工维护）。")
A(">")
A("> 路径统一**已落地**，本节不再是「谁要做什么」的动作清单，而是**交接与复验用的归属表**：")
A("> T26 定稿时按这张表逐个核对各模块实际交付的 base 与端点数。")
A(">")
A("> ⚠️ **原「动作清单」里列的 8 个 Controller 已不存在**（路径统一过程中被合并/拆分）：")
A("> `AiCustomerServiceController` → 拆成 `KnowledgeBaseController` + `KnowledgeFileController`；")
A("> `NewChatController` / `ChatListController` / `ChatDeleteController` / `ChatMessageController` /")
A("> `ChatTurnController` / `ChatSummaryController` → 收敛进 `ChatSessionController`；")
A("> `ModelCatalogController` → 收敛进 `ToolboxModelController`。")
A("> **以本表为准**，别再照旧清单找那些类。")
A("")
A("| 模块 | 负责 | 任务 | Controller | base | 端点 |")
A("|---|---|---|---|---|---|")
for mod, rs in by_module.items():
    owner, tasks = OWNER.get(mod, ('?', '?'))
    for i, r in enumerate(rs):
        A("| %s | %s | %s | `%s` | `%s` | %d |"
          % (("`%s`" % mod) if i == 0 else "", owner if i == 0 else "",
             tasks if i == 0 else "", r['cls'], r['base'], r['n']))
A("")
A("**合计**：%d 个 Controller / %d 个端点（对外 %d + 内部 %d）。"
  % (len(rows), total_ep, external_ep, internal_ep))
A("")


# ══════════════════════════════════════════════════════════════
# 3c. §12 —— 部署事实：服务 / 端口 / domain
# ══════════════════════════════════════════════════════════════
# 端口的真源是 deploy/start-all.sh（启动参数），**不是**各模块 yml 的默认值 ——
# 两者已经不一致（media 的 yml 写 8087，但 8087 实际是 knowledge-worker）。
# 这里两个都读出来并自动标出差异，避免下一个人照 yml 排查。
START = ROOT / 'deploy/start-all.sh'
start_txt = START.read_text(encoding='utf-8') if START.exists() else ''

start_ports = {}
for m in re.finditer(r'"(smartqa-[\w-]+)\s+(\d+)\s+\d+m"', start_txt):
    start_ports[m.group(1)] = int(m.group(2))
# worker / gateway 是单独的 nohup 块，用 --server.port= 抓
for m in re.finditer(r'--server\.port=(\d+)', start_txt):
    start_ports.setdefault('__extra__', []).append(int(m.group(1)))
extra_ports = sorted(start_ports.pop('__extra__', []))
# 自检 / stop 覆盖的端口
covered = set()
for m in re.finditer(r'for p in ([\d ]+); do', start_txt):
    covered |= {int(x) for x in m.group(1).split()}

yml_ports = {}
for mod in MODULE_TO_SERVICE:
    f = ROOT / mod / 'src/main/resources/application.yml'
    if f.exists():
        mm = re.search(r'port:\s*\$\{SERVER_PORT:(\d+)\}', f.read_text(encoding='utf-8'))
        if mm:
            yml_ports[mod] = int(mm.group(1))

# domain → 服务（复用 §3.3 的推导）
dom_of = collections.defaultdict(list)
for r in rows:
    if r['base'].startswith('/internal/'):
        continue
    d = r['base'].rstrip('/').split('/')[-1]
    dom_of[MODULE_TO_SERVICE.get(r['module'], '?')].append(d)

S12 = []
B = S12.append
B("## 12. 部署事实：服务 / 端口 / domain")
B("")
B("> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 从 `deploy/start-all.sh` 生成**。")
B("> **端口的真源是启动参数，不是各模块 yml 的默认值** —— 两者已经不一致，见下表「yml 默认」列。")
B("")
B("### 12.1 端口总表")
B("")
B("| 服务 | 启动端口（start-all.sh） | yml 默认 | 一致? | 对外 domain |")
B("|---|---|---|---|---|")
ALL = [
    ('smartqa-gateway', 8080, '网关，start-all.sh 末尾单独起'),
    ('smartqa-auth', None, '已纳入 start-all.sh（8088）与 compose'),
    ('smartqa-chat', None, ''),
    ('smartqa-retrieval', None, ''),
    ('smartqa-knowledge', None, ''),
    ('smartqa-memory', None, ''),
    ('smartqa-catalog', None, ''),
    ('smartqa-media', None, ''),
]
for mod, fixed, note in ALL:
    port = fixed if fixed is not None else start_ports.get(mod)
    yml = yml_ports.get(mod)
    svc = MODULE_TO_SERVICE.get(mod, 'gateway' if mod == 'smartqa-gateway' else '?')
    # 共用 base 的两个 Controller 会推出同一个 domain —— 去重
    doms = '、'.join('`%s`' % d for d in sorted(set(dom_of.get(svc, [])))) or '（不对外）'
    if port is None:
        port_cell, same = '**未纳入**', '—'
    else:
        port_cell = '`%d`' % port
        same = ('✅' if yml == port else '❌ **不一致**') if yml else '—'
    B("| `%s` | %s | %s | %s | %s |"
      % (mod, port_cell, ("`%d`" % yml) if yml else '—', same, doms))
B("| `smartqa-knowledge-worker` | `8087` | — | — | （不对外，消费 RocketMQ） |")
B("")
B("**读表须知**")
B("")
B("- `smartqa-auth` 已纳入 `start-all.sh` 与 `docker-compose.services.yml`（本轮补的，见 §12.2 ③）。")
B("- `smartqa-media` 是**唯一 yml 默认值与实际启动端口不一致**的服务（yml `8087` / 实际 `8089`）。")
B("- 网关自己不对外暴露 domain（它是入口），knowledge-worker 也不对外。")
B("")
B("### 12.2 ⚠️ 三个必须知道的运维坑")
B("")
B("#### ① **8087 是 knowledge-worker，不是 media**")
B("")
B("`smartqa-media/src/main/resources/application.yml` 的默认值写的是 `8087`，")
B("但 `start-all.sh` 实际把 media 起在 **8089**，8087 给了 knowledge-worker")
B("（同一个 `smartqa-knowledge` jar 换主类 + `--app.knowledge.role=worker` +")
B("`--spring.application.name=smartqa-knowledge-worker`）。")
B("")
B("**照 yml 默认值去连 8087 会连到 worker 上** —— 排查时先看这张表，别看 yml。")
B("")
B("#### ② **worker 必须用独立日志文件**")
B("")
B("worker（8087）和 knowledge（8084）是**同一个 jar 的两个进程**。")
B("**共用日志文件时，Windows 下第二个进程打不开（文件被占用）→ worker 静默起不来**，")
B("表现为 `ECONNREFUSED` 且日志里什么都没有。")
B("")
B("`start-all.sh` 现在写的是 `> \"$LOG_DIR/knowledge-worker.log\"`（独立文件）—— **别把它改回共享**。")
B("")
B("#### ③ ✅ `start-all.sh` / compose 曾漏掉 auth（8088）—— **本轮已修**，见 §13.6")
B("")
B("**修之前**（T24 实测踩出来的）：`SERVICES` 数组里**没有** `smartqa-auth`，")
B("`stop_all()` 和末尾自检的端口循环也**不含 8088**。")
B("也就是说 `bash start-all.sh` **不会启动 auth**、`bash start-all.sh stop` **不会停 auth**、")
B("自检也**不会检查 auth**。而网关有 `/v1/auth/** → lb://smartqa-auth` 的路由 ——")
B("auth 没起时，登录请求会得到 503（`lb://` 找不到实例），**不是 401**，且自检「看起来全绿」。")
B("")
B("**现在**：`SERVICES` 里有 `smartqa-auth 8088 256m`，两个端口循环都含 `8088`；")
B("`docker-compose.services.yml` 也加了 `auth` service（`gateway.depends_on` 同步加了）。")
B("密钥不进脚本 —— `SMARTQA_AUTH_JWT_SECRET` 由调用方注入，compose 里用 `${SMARTQA_AUTH_JWT_SECRET:?...}`，")
B("没设就**启动失败**，不会静默用空密钥。")
B("")
B("⚠️ **验证范围要说准**：`start-all.sh` 与 `docker-compose.services.yml` **仍未实跑验证** ——")
B("qa 复验时用的是另一条路径 `tools/qa/services.ps1`（那个脚本原本也只列了 8 个服务、缺 auth，")
B("是 qa 自己补的）。**但 8088 本身已实测能起来并正常服务**（2026-12-10 qa 实测：")
B("9/9 healthy、登录 200、enforced 生效、无 token `POST /v1/members/list` → 401/20090）。")
B("也就是说：**auth 这条修对了，只是没经由 start-all.sh 这条路验证**。")
B("")
B("#### ④ 🔴 **WMI 起的进程共用控制台 → 一次 Ctrl+C 全灭**（qa 2026-12-10 实测踩到）")
B("")
B("**现象**：9 个 JVM 被**一次**控制台 Ctrl+C 全部带走（8 个 `t24.err` 末行都是 `^C`）。")
B("")
B("**成因**：用 WMI `Win32_Process.Create` + `cmd /c ... java ...` 起进程时，")
B("所有子进程**落在同一个控制台**里 —— 控制台收到 Ctrl+C 会广播给所有附属进程。")
B("")
B("**诊断特征**：`logs/*.err` **末行是 `^C`**。")
B("这能把它和另外两种死法区分开：")
B("")
B("| 死法 | `*.err` 末行 |")
B("|---|---|")
B("| **Ctrl+C 带走** | 裸 `^C`，**没有堆栈** |")
B("| 崩溃（OOM / 启动失败） | 有 Java 堆栈 / `Exception` |")
B("| 被 `Stop-Process` 杀 | **不留 `^C`**，日志直接截断 |")
B("")
B("**修法**：每服务一个独立控制台 —— `cmd /c start \"name\" cmd /c \"...\"`。")
B("⚠️ **`start` 不带 `/b` 才是新控制台**；带了 `/b` 还是落在当前控制台，等于没改。")
B("")
B("**⚠️ 同一个坑的另一种失败方式（更隐蔽）**：")
B("直接写 `cmd /c start $name $launcher` 时，**PowerShell 会把标题的引号吃掉**，")
B("`start` 于是把 `gateway` 当成**文件名**去执行，报 `The system cannot find the file gateway.`")
B("—— **9 个服务一个都没起来，但脚本照样打印了 \"launched\"，看着像成功**。")
B("qa 改成**先写一个 dispatcher `.cmd` 文件**（里面是带引号的 `start \"gateway\" \"...\"`）再执行才正常。")
B("")
B("> **这类坑的共同点**：命令行引号 / 控制台语义写错时，**失败方式都很安静** ——")
B("> 要么「一个都没起但报成功」，要么「起了一大堆但一按 Ctrl+C 全灭」。")
B("> 判断「真的起来了吗」只看 healthy 计数，**别信脚本自己的 `launched` 输出**。")
B("")
B("")
B("")

# ══════════════════════════════════════════════════════════════
# 4. 替换 §3 / §10 / §12
# ══════════════════════════════════════════════════════════════
text = DOC.read_text(encoding='utf-8')


def replace_section(text, heading_prefix, new_body):
    """把 `## <heading_prefix>` 这一节整体换掉（到下一个 `## ` 之前）。"""
    m = re.search(r'^## ' + re.escape(heading_prefix) + r'.*$', text, re.M)
    if not m:
        print("  ⚠️ 找不到 `## %s`，跳过" % heading_prefix)
        return text
    start = m.start()
    nxt = re.search(r'^## ', text[start + 1:], re.M)
    end = start + 1 + nxt.start() if nxt else len(text)
    return text[:start] + new_body + "\n\n" + text[end:]


text = replace_section(text, '3.', "\n".join(L))
text = replace_section(text, '10.', "\n".join(S10))

# ⚠️ §13 是**手写**的（#25 复验结论），§12 是生成的。
#    replace_section('12.') 从 `## 12.` 替换到**下一个 `## `** 之前 —— 也就是**停在 §13 前面**，
#    §13 天然就活着。所以这里**不要**再 append 一次（早先加了「先存后还」，
#    结果每跑一次就多一份 §13）。
#    只在 §13 被别的操作弄丢了的情况下才补回去。
tail_after_12 = ''
m13 = re.search(r'^## 13\.', text, re.M)
if m13:
    tail_after_12 = text[m13.start():]

# §12：**必须用 replace_section 而不是无脑 append** —— 否则每跑一次就多追加一份 §12。
if re.search(r'^## 12\.', text, re.M):
    text = replace_section(text, '12.', "\n".join(S12))
else:
    text = text.rstrip("\n") + "\n\n" + "\n".join(S12) + "\n"

if tail_after_12 and not re.search(r'^## 13\.', text, re.M):
    text = text.rstrip("\n") + "\n\n" + tail_after_12
    print("  §13 已补回（手写章节，生成器不碰）")
elif tail_after_12:
    print("  §13 完好（手写章节，生成器不碰）")
DOC.write_text(text, encoding='utf-8', newline='\n')

print("§3 / §10 已重写：")
print("  Controller 类 = %d" % len(rows))
print("  端点         = %d（对外 %d / 内部 %d）" % (total_ep, external_ep, internal_ep))
print("  网关路由     = %d（别名 %d / 403 拦截 %d）" % (len(routes), len(aliases), len(blocked)))
print("  共用 base    = %s" % [b for b in by_base if len(by_base[b]) > 1])
print("  §3 行数      = %d" % len(L))
print("  §10 行数     = %d" % len(S10))
print("  §12 行数     = %d" % len(S12))

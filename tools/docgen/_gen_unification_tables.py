#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""重新生成 docs/api/paths.md 的 §2（现状表 + 历史 old→new 映射）。

用法：python tools/docgen/_gen_unification_tables.py

为什么做成脚本：§3 是**派生数据**，不是手写内容。
  · 「现状表」的真源是源码 —— 由 tools/docgen/_scan_ctrl.py 扫出来；
  · 「历史 old→new 映射」的真源是网关别名 —— 由 application.yml 解析出来。
手抄一遍就等于多一处会过期的副本，所以这里生成、用时重跑。

⚠️ 本脚本只替换 §3（从 `## 3.` 到下一个 `## ` 之前），其余章节一个字不动。
⚠️ 依赖 tools/docgen/_controller-inventory.md 是最新的 —— 先跑 `python tools/docgen/_scan_ctrl.py`。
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
DOC = ROOT / 'docs/api/paths.md'
INV = ROOT / 'tools/docgen/_controller-inventory.md'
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
# ══════════════════════════════════════════════════════════════
# 3. 输出 §2 —— 旧路径 → 新路径映射
# ══════════════════════════════════════════════════════════════
# 「现在有什么端点」在 endpoints.md（那边也是生成的）；这张表回答的是
# 「**旧调用方现在打到哪**」，只在网关别名还没下线的一个周期里有意义。
L = []
W = L.append

W("## 2. 旧路径 → 新路径映射（**仅在别名存续期间有效**）")
W("")
W("> ⚠️ **本节是派生数据，由 `tools/docgen/_gen_unification_tables.py` 生成，不要手改。**")
W("> 重新生成：`python tools/docgen/_scan_ctrl.py && python tools/docgen/_gen_unification_tables.py`")
W(">")
W("> 路径统一**已经落地**，源码里现在只有 `/v1/**` 和 `/internal/**`；")
W("> 这张表回答的是「**旧调用方现在打到哪**」。别名下线之后，整张表都可以删。")
W("> 「现在有哪些端点」见 [`endpoints.md`](endpoints.md)。")
W("")
W("| 项 | 数量 |")
W("|---|---|")
W("| Controller 类 | **%d** |" % len(rows))
W("| 方法级端点 | **%d**（对外 **%d** + 内部 **%d**） |" % (total_ep, external_ep, internal_ep))
W("| 网关路由 | **%d** 条（%d 条业务 + %d 条 403 拦截 + %d 条旧路径别名） |"
  % (len(routes), len(routes) - len(aliases) - len(blocked), len(blocked), len(aliases)))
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
W("  需要时**直连 memory 8085**；`AdminController` 的代码**保留未删**。")
W("- ⚠️ 别名表里**没有** `/admin/**` —— 因为它已被 `block-admin` 挡掉，不是「忘了写」。")
W("")
W("**为什么旧前缀是逐条枚举、而不是 `/v13/**` 通配兜底**：")
W("漏掉的旧前缀会 **404（带 `requestId`，一眼看出是网关没命中）**，")
W("比「静默打到另一个服务」好排查。")
W("")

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
B("## 服务与端口（部署事实）")
B("")
B("> ⚠️ **由 `tools/docgen/_gen_unification_tables.py` 从 `deploy/start-all.sh` 生成**。")
B("> **端口的真源是启动参数**（`deploy/start-all.sh` / compose 里的 `SERVER_PORT`）；"
  "各模块 application.yml 的默认值现在与它一致 —— 两列对不上就说明有一边改了。")
B("")
B("### 端口总表")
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
B("- `smartqa-auth` 已纳入 `start-all.sh` 与 `docker-compose.services.yml`。")
B("- `smartqa-media`（8089）与 `smartqa-knowledge-worker`（8087）是**同一个 jar 的两个角色**，端口别搞混。")
B("- 网关自己不对外暴露 domain（它是入口），knowledge-worker 也不对外。")
B("")
B("### 三个容易踩的坑")
B("")
B("> 这三条都发生在**本机开发**这条路上（Windows + `start-all.sh` / `tools/qa/services.ps1`）。")
B("")
B("#### ① `smartqa-media` 和 `smartqa-knowledge-worker` 是同一个 jar 的两个角色")
B("")
B("| 角色 | 端口 | 干什么 |")
B("|---|---|---|")
B("| `smartqa-media` | 8089 | 多模态：看图 / 文生图 / 图生视频 / TTS |")
B("| `smartqa-knowledge-worker` | 8087 | 消费 RocketMQ 消息做向量化（不接 HTTP 请求） |")
B("")
B("⚠️ **两个角色的 application.yml 默认端口都必须是「自己那个」** ——")
B("media 的默认值曾经写成 8087，于是「按 yml 找端口」会连到 worker 上。")
B("现在两者与 `deploy/start-all.sh` 完全一致，看到 yml 就能对。")
B("")
B("#### ② worker 必须写独立的日志文件")
B("")
B("worker（8087）与 knowledge（8084）是**同一个 jar 的两个进程**。")
B("**共用一个日志文件时，Windows 下第二个进程打不开（文件被占用）→ worker 静默起不来**，")
B("表现为 `ECONNREFUSED` 且日志里什么都没有。")
B("")
B("`deploy/start-all.sh` 写的是 `> \"$LOG_DIR/knowledge-worker.log\"`（独立文件）—— **别把它改回共享**。")
B("")
B("#### ③ auth（8088）没起时，登录返回的是 503 不是 401")
B("")
B("网关的 `/v1/auth/** → lb://smartqa-auth` 是**服务发现**路由：")
B("auth 没注册上去 → 网关找不到实例 → **503**。")
B("这跟「token 无效」的 401 是两回事，看到 503 先去查 auth 起没起（`deploy/logs/knowledge-worker.log` 旁边的 `auth.log`）。")
B("")
B("`start-all.sh` 的启停与末尾自检都覆盖 8088；`docker-compose.services.yml` 里 gateway 也 `depends_on` auth。")
B("")
B("#### 附：三种「服务莫名其妙没了」的区分")
B("")
B("| 死法 | 日志末行 |")
B("|---|---|")
B("| **控制台 Ctrl+C 带走** | 裸 `^C`，**没有堆栈** |")
B("| 崩溃（OOM / 启动失败） | 有 Java 堆栈 / `Exception` |")
B("| 被 `Stop-Process` 杀 | **不留 `^C`**，日志直接截断 |")
B("")
B("> 「一次 Ctrl+C 把 9 个服务一起带走」的原因是**它们共用同一个控制台**。")
B("`tools/qa/services.ps1` 现在给每个服务写一个 launcher `.cmd`，再用")
B("`cmd /c start \"标题\" \"launcher\"` 起 —— `start` **不带 `/b`** 才是新控制台；")
B("带了 `/b` 还是共用当前控制台。")
B("> ⚠️ 直接写 `cmd /c start $name $launcher` 会被 PowerShell 吃掉标题的引号，")
B("`start` 于是把服务名当**文件名**去执行（报「找不到文件 gateway」）——")
B("**一个都没起来，但脚本照样打印 launched，看着像成功**。")
B("判断「真的起来了吗」只看 healthy 计数，**别信脚本自己的 launched 输出**。")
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


text = replace_section(text, '2.', "\n".join(L))
DOC.write_text(text, encoding='utf-8', newline='\n')

# 「部署事实」这一节**不在 paths.md 里** —— 它是架构/部署信息，归 architecture.md。
# 同样用 replace_section（不 append），否则每跑一次就多追加一份。
ARCH = ROOT / 'docs/architecture/services.md'
arch_text = ARCH.read_text(encoding='utf-8')
# ⚠️ 这里的标题带编号（「## 3. 服务与端口」），不能用 replace_section 的前缀匹配 ——
#    改成按标题行正则定位，替换到下一个 '## ' 之前。
_m = re.search(r'^## 服务与端口.*$', arch_text, re.M)
if _m:
    _start = _m.start()
    _nxt = re.search(r'^## ', arch_text[_start + 1:], re.M)
    _end = _start + 1 + _nxt.start() if _nxt else len(arch_text)
    arch_text = arch_text[:_start] + "\n".join(S12) + "\n\n" + arch_text[_end:]
else:
    print("  ⚠️ architecture/services.md 里找不到「服务与端口」这一节，跳过")
ARCH.write_text(arch_text, encoding='utf-8', newline='\n')

print("§2 已重写：")
print("  Controller 类 = %d" % len(rows))
print("  端点         = %d（对外 %d / 内部 %d）" % (total_ep, external_ep, internal_ep))
print("  网关路由     = %d（别名 %d / 403 拦截 %d）" % (len(routes), len(aliases), len(blocked)))
print("  共用 base    = %s" % [b for b in by_base if len(by_base[b]) > 1])
print("  §2 行数      = %d" % len(L))
print("  架构文档「服务与端口」行数 = %d" % len(S12))

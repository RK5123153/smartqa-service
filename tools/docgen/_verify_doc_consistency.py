#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""校验 docs/api/API-UNIFICATION.md 的**派生数据是否真的等于真源**（不碰服务、不重启）。

用法：python tools/docgen/_verify_doc_consistency.py

为什么需要它：§3 现在是 `tools/docgen/_gen_unification_tables.py` 生成的派生数据。
「生成器写对了」和「文档现在是对的」是两件事 —— 生成器可能有 bug、文档可能被手改过、
源码可能在生成之后又变了。所以这里用**独立的解析路径**再核一遍：

  1. §3.1 现状表 == 源码（自己扫，不走 _javaparse / 不读 _controller-inventory.md）
     —— 逐个 Controller 比 base 和端点数
  2. §3.4 别名表 == 网关 application.yml（自己解析 YAML，不复用生成器逻辑）
  3. §4.3 别名清单里的目标前缀，都能在 §3.1 的 base 里找到
  4. §10 动作清单里每个 Controller 的目标 base 与 §3.1 一致
  5. 全文没有已废弃的 domain 名（`chat-clients` 等）残留

⚠️ 本脚本**故意不复用** `_gen_unification_tables.py` / `_scan_ctrl.py` 的解析结果 ——
   两套扫法共用同一个有 bug 的解析器会算出同一个错数，「对得上」是假绿。
   只共用 `_javaparse` 的 `strip_comments` / `class_name`（注释剥离是纯工具函数）。
"""

import re
import sys
import pathlib

try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    sys.stderr.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

try:
    import yaml
except ImportError:
    print("需要 pyyaml：pip install pyyaml")
    sys.exit(2)

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import _javaparse as jp

ROOT = pathlib.Path(__file__).resolve().parents[2]
DOC = ROOT / 'docs/api/API-UNIFICATION.md'
YML = ROOT / 'smartqa-gateway/src/main/resources/application.yml'

errors, warnings = [], []


def err(m):
    errors.append(m)


def warn(m):
    warnings.append(m)


def section(text, start_marker, end_marker):
    """取两个标记之间的文本；任一缺失返回空串。"""
    a = text.find(start_marker)
    if a < 0:
        return ''
    b = text.find(end_marker, a + len(start_marker))
    return text[a:b] if b > 0 else text[a:]


text = DOC.read_text(encoding='utf-8')

# ══════════════════════════════════════════════════════════════
# 1. §3.1 现状表  vs  源码（独立扫描）
# ══════════════════════════════════════════════════════════════
s31 = section(text, '### 3.1', '### 3.2')
doc31 = {}
for m in re.finditer(r'^\|\s*`(\w+Controller)`\s*\|\s*`([^`]*)`\s*\|\s*(\d+)\s*\|', s31, re.M):
    doc31[m.group(1)] = (m.group(2), int(m.group(3)))

# 独立扫源码：自己数方法级映射，不读 _controller-inventory.md
MODS = ['smartqa-auth', 'smartqa-catalog', 'smartqa-chat', 'smartqa-memory',
        'smartqa-knowledge', 'smartqa-media', 'smartqa-retrieval']
src31 = {}
for mod in MODS:
    b = ROOT / mod / 'src/main/java/com/smartqa'
    if not b.exists():
        continue
    for f in b.rglob('*Controller.java'):
        raw = f.read_text(encoding='utf-8')
        if '@RestController' not in raw and '@Controller' not in raw:
            continue
        if '@RestControllerAdvice' in raw or '@ControllerAdvice' in raw:
            continue
        src = jp.strip_comments(raw)
        cls = jp.class_name(src, f.stem)
        base = jp.class_base(src, cls) or ''
        # 方法级映射：@GetMapping/@PostMapping/… 或带 method= 的 @RequestMapping
        n = 0
        for am in re.finditer(r'@(Get|Post|Put|Delete|Patch|Request)Mapping\b', src):
            # 只数方法上的：出现在 class 声明之前的是类级注解，跳过
            if am.start() < src.find('public class ' + cls):
                continue
            if am.group(1) == 'Request':
                # 方法级 @RequestMapping 必须带 method= 才算端点
                tail = src[am.start():am.start() + 400]
                if 'method' not in tail.split(')')[0]:
                    continue
            n += 1
        src31[cls] = (base, n)

for cls in sorted(set(src31) - set(doc31)):
    err("§3.1 现状表漏了 `%s`（源码里有，base=%s，端点 %d）" % (cls, src31[cls][0], src31[cls][1]))
for cls in sorted(set(doc31) - set(src31)):
    err("§3.1 现状表里有源码中不存在的 `%s`" % cls)
for cls in sorted(set(src31) & set(doc31)):
    if src31[cls] != doc31[cls]:
        err("§3.1 与源码不符：`%s` 文档写 base=%s/端点 %d，源码是 base=%s/端点 %d"
            % (cls, doc31[cls][0], doc31[cls][1], src31[cls][0], src31[cls][1]))

# ══════════════════════════════════════════════════════════════
# 2. §3.4 别名表  vs  网关 yml（独立解析）
# ══════════════════════════════════════════════════════════════
cfg = yaml.safe_load(YML.read_text(encoding='utf-8'))
routes = cfg['spring']['cloud']['gateway']['server']['webflux']['routes']
yml_alias = {}
for r in routes:
    if not r['id'].startswith('legacy'):
        continue
    paths = [x.strip() for p in r.get('predicates', []) if p.startswith('Path=')
             for x in p[len('Path='):].split(',')]
    old = sorted(p for p in paths if not p.startswith('/api/'))
    yml_alias[r['id']] = old

s34 = section(text, '### 3.4', '## 4.')
doc34 = {}
for m in re.finditer(r'^\|\s*\d+\s*\|\s*`([^`]+)`\s*\|\s*→\s*\|\s*`([^`]*)`\s*\|[^|]*\|\s*`([\w-]+)`\s*\|',
                     s34, re.M):
    doc34[m.group(3)] = sorted(x.strip() for x in m.group(1).split(' / '))

for rid in sorted(set(yml_alias) - set(doc34)):
    err("§3.4 别名表漏了网关 route `%s`（%s）" % (rid, ' / '.join(yml_alias[rid])))
for rid in sorted(set(doc34) - set(yml_alias)):
    err("§3.4 别名表里有网关里不存在的 route `%s`" % rid)
for rid in sorted(set(yml_alias) & set(doc34)):
    if yml_alias[rid] != doc34[rid]:
        err("§3.4 与网关不符：`%s` 文档写 %s，网关是 %s" % (rid, doc34[rid], yml_alias[rid]))

# ══════════════════════════════════════════════════════════════
# 3. §4.3 下线清单必须覆盖**每一条** legacy route
# ══════════════════════════════════════════════════════════════
# ⚠️ 早先这里是「§4.3 别名表的目标能在 §3.1 找到」—— 那时 §4.3 有一张
#    「| 旧前缀 | 别名目标 | 备注 |」表。现在 §4.3 改成了判定条件 + 按组下线清单，
#    **已经没有「别名目标」列**（权威的 old→new 在 §3.4，且已与网关 yml 逐条核过）。
#    继续按老规则解析会把「下线清单」的**旧前缀**当成「目标」，误报一片。
#    换成真正有用的断言：**网关里每条 legacy route 都必须在 §4.3 里被提到**，
#    否则下轮照 §4.3 删会漏删。
s43 = section(text, '### 4.3', '## 5.')
missing_in_43 = [rid for rid in sorted(yml_alias) if rid not in s43]
if missing_in_43:
    err("§4.3 下线清单漏了 %d 条网关 legacy route：%s"
        % (len(missing_in_43), ', '.join(missing_in_43)))

# 反向：§4.3 里提到的 route id 必须在网关里存在（防手写错 id）
mentioned = set(re.findall(r'`(legacy-[\w-]+)`', s43))
ghost = sorted(mentioned - set(yml_alias))
if ghost:
    err("§4.3 提到了网关里不存在的 route：%s" % ', '.join(ghost))

# ══════════════════════════════════════════════════════════════
# 4. §10 动作清单与 §3.1 一致
# ══════════════════════════════════════════════════════════════
s10 = section(text, '## 10.', '## 11.')
doc10 = {}
for line in s10.splitlines():
    if not line.startswith('|'):
        continue
    cells = [c.strip() for c in line.strip().strip('|').split('|')]
    # §10 现在是 6 列：| 模块 | 负责 | 任务 | Controller | base | 端点 |
    # —— Controller 在第 4 列、base 在第 5 列。
    # ⚠️ 早先按「最后一列是动作描述」解析，新表最后一列是端点数，
    #    于是解析出 0 个 Controller、断言全绿 —— **假绿**。这里按表头定位列。
    if len(cells) < 6:
        continue
    ctrl_cell, base_cell = cells[3], cells[4]
    cm = re.fullmatch(r'`(\w+Controller)`', ctrl_cell)
    bm = re.fullmatch(r'`([^`]*)`', base_cell)
    if not cm or not bm:
        continue
    doc10[cm.group(1)] = bm.group(1)

if not doc10:
    err("§10 一行 Controller 都没解析出来 —— 表格格式变了，"
        "本项断言已退化成空转（假绿）。先修解析再谈通过。")


def compatible(declared, base):
    dp = declared.strip()
    if dp.endswith('*'):
        stem = dp[:-1].rstrip('/')
        return base == stem or base.startswith(stem + '/')
    return base == dp or base.startswith(dp + '/')


for ctrl in sorted(set(doc10) - set(doc31)):
    err("§10 提到了 §3.1 里没有的 Controller：`%s`" % ctrl)
for ctrl, declared in sorted(doc10.items()):
    base = doc31.get(ctrl, (None, None))[0]
    if base is None:
        continue
    # ⚠️ doc10[ctrl] 是**单个 base 字符串**，不是列表 ——
    #    写成 `any(compatible(p, base) for p in paths)` 会遍历字符串的每个字符，
    #    于是 identical 的路径也判成不一致（上面 41 条误报就是这么来的）。
    if not compatible(declared, base):
        err("§10 与 §3.1 不一致：`%s` §3.1 是 `%s`，§10 说 → `%s`" % (ctrl, base, declared))

# ══════════════════════════════════════════════════════════════
# 5. 已废弃的 domain 名不许残留
# ══════════════════════════════════════════════════════════════
RETIRED = ['chat-clients']
for name in RETIRED:
    bad = [ln for ln in text.splitlines()
           if name in ln and '早先' not in ln and '原为' not in ln and '曾' not in ln]
    if bad:
        err("已废弃的 domain 名 `%s` 仍在文档里出现 %d 处" % (name, len(bad)))
        for ln in bad[:3]:
            err("    → %s" % ln.strip()[:120])

# ══════════════════════════════════════════════════════════════
# 报告
# ══════════════════════════════════════════════════════════════
print("=" * 68)
print("API-UNIFICATION.md 派生数据校验")
print("=" * 68)
print("  §3.1 现状表 Controller = %d" % len(doc31))
print("  源码 Controller（独立扫）= %d" % len(src31))
print("  §3.4 别名表 route      = %d" % len(doc34))
print("  网关 legacy route（独立解析）= %d" % len(yml_alias))
print("  §10 提到的 Controller  = %d" % len(doc10))
print()
if warnings:
    print("⚠️ 警告 %d 条：" % len(warnings))
    for w in warnings:
        print("   -", w)
    print()
if errors:
    print("❌ 错误 %d 条：" % len(errors))
    for e in errors:
        print("   -", e)
    print()
    sys.exit(1)
print("✅ 全部通过：§3.1 == 源码（base + 端点数逐个对）、§3.4 == 网关别名、")
print("           §4.3 覆盖网关全部 legacy route、§10 与 §3.1 一致、无废弃 domain 残留。")

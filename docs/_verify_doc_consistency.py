#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""校验 docs/API-UNIFICATION.md **自身**的前后一致性（不碰源码、不重启任何服务）。

用法：python docs/_verify_doc_consistency.py

为什么需要它：这份文档有 700+ 行，同一个 Controller 的目标路径会在三处出现——
§3 映射表、§4.3 别名表、§10 动作清单。裁决改了一处、另两处忘了改，就会出现
「§10 说 `/v1/chats`、§3 说 `/v1/chat`」这种内部矛盾，而模块 owner 是照着 §3 干活的。
本轮已经因此返工过三次（`chat-clients` 残留 ×3、`ChatCompletionController` 目标不一致 ×1），
所以与其每次人工扫，不如让脚本逐行断言。

检查项：
  1. §3 映射表覆盖的 Controller == 源码里的 Controller（数量 + 名字逐个对）
  2. §3 各小节标题写的「（N 个）」== 该节实际行数
  3. §10 动作清单里**每个** §3 的 Controller 都出现，且目标 base 与 §3 一致
  4. §4.3 别名表里出现的**新路径前缀**，都能在 §3 的新 base 里找到对应
  5. 全文没有已废弃的 domain 名（`chat-clients` 等）残留
"""

import re
import sys
import pathlib

try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    sys.stderr.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import _javaparse as jp
ROOT = pathlib.Path(__file__).resolve().parents[1]
DOC = ROOT / 'docs/API-UNIFICATION.md'

errors = []
warnings = []


def err(m):
    errors.append(m)


def warn(m):
    warnings.append(m)


text = DOC.read_text(encoding='utf-8')

# ══════════════════════════════════════════════════════════════
# 1. 解析 §3 映射表
# ══════════════════════════════════════════════════════════════
# 行形如： | 12 | `ChatController` | `/ai` | **`/v1/chat-models`** | 原样（…） |
#         | 1  | `InternalCatalogController` | `/internal/catalog` | **不变** | — |
#         | 37 | `AiCustomerServiceController` | `/customer-service` | **拆成两个**（见下） | 见下 |
sec3 = {}
sec3_rows = []
for m in re.finditer(
        r'^\|\s*(\d+[a-z]?)\s*\|\s*`(\w+Controller)`\s*\|\s*([^|]*)\|\s*([^|]*)\|\s*([^|]*)\|',
        text, re.M):
    num, ctrl, old_col, new_col, note = (m.group(1), m.group(2),
                                         m.group(3).strip(), m.group(4).strip(), m.group(5).strip())
    old_p = re.search(r'`(/[^`]*)`', old_col)
    old = old_p.group(1) if old_p else None
    if '不变' in new_col:
        new = old
        kind = 'unchanged'
    elif '拆成' in new_col or '拆 base' in new_col:
        new = None
        kind = 'split'
    else:
        np_ = re.search(r'`(/[^`]*)`', new_col)
        new = np_.group(1) if np_ else None
        kind = 'mapped'
    sec3[ctrl] = dict(num=num, old=old, new=new, kind=kind, note=note)
    sec3_rows.append(ctrl)

# ══════════════════════════════════════════════════════════════
# 2. §3 小节标题的「（N 个）」== 实际行数
# ══════════════════════════════════════════════════════════════
# 形如： ### 3.1 smartqa-catalog（11 个）
section_counts = {}
cur_section = None
cur_rows = 0
for line in text.splitlines():
    hm = re.match(r'^###\s+3\.\d+\s+(\S+?)\s*（(\d+)\s*个[^）]*）', line)
    if hm:
        if cur_section is not None:
            section_counts[cur_section] = cur_rows
        cur_section, cur_rows = hm.group(1), 0
        declared = int(hm.group(2))
        section_counts.setdefault('_declared', {})[hm.group(1)] = declared
        continue
    if line.startswith('## ') and not line.startswith('###'):
        if cur_section is not None:
            section_counts[cur_section] = cur_rows
            cur_section = None
        continue
    if cur_section is not None and re.match(r'^\|\s*\d+[a-z]?\s*\|\s*`\w+Controller`', line):
        cur_rows += 1
if cur_section is not None:
    section_counts[cur_section] = cur_rows

declared = section_counts.pop('_declared', {})
for name, decl in declared.items():
    actual = section_counts.get(name)
    if actual is None:
        warn("§3 小节 %s 没解析到行" % name)
    elif actual != decl:
        err("§3 小节标题与实际行数不符：%s 标题写「%d 个」，实际 %d 行" % (name, decl, actual))

# ══════════════════════════════════════════════════════════════
# 3. §3 覆盖的 Controller == 源码里的 Controller
# ══════════════════════════════════════════════════════════════
def strip_comments(s):
    # ⚠️ 委托给共享解析器。朴素正则会把字符串字面量里的 `/*` 当注释开头，
    #    于是 `public class Text2ImgController` 被吃掉，class_name() 退化成
    #    文件里第一个 public 声明 —— 拿到的是嵌套的 `public record Text2ImgRequest`。
    return jp.strip_comments(s)


MODS = ['smartqa-auth', 'smartqa-catalog', 'smartqa-chat', 'smartqa-memory',
        'smartqa-knowledge', 'smartqa-media', 'smartqa-retrieval']
src_ctrls = set()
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
        src_ctrls.add(jp.class_name(strip_comments(raw), f.stem))

only_in_src = src_ctrls - set(sec3)
only_in_doc = set(sec3) - src_ctrls
if only_in_src:
    err("§3 映射表漏了这些 Controller（源码里有）：%s" % sorted(only_in_src))
if only_in_doc:
    err("§3 映射表里有源码中不存在的 Controller：%s" % sorted(only_in_doc))

# ══════════════════════════════════════════════════════════════
# 4. §10 动作清单与 §3 一致
# ══════════════════════════════════════════════════════════════
sec10_start = text.find('## 10.')
sec11_start = text.find('## 11.')
sec10_text = text[sec10_start:sec11_start] if sec10_start > 0 and sec11_start > 0 else ''

sec10 = {}          # controller -> 声明的 base 列表
for line in sec10_text.splitlines():
    if not line.startswith('|'):
        continue
    cells = [c.strip() for c in line.strip().strip('|').split('|')]
    if len(cells) < 3:
        continue
    body = cells[-1]
    # 逐段解析：`A` / `B` → `/x` / `/y`
    for seg in body.split('；'):
        ctrls = re.findall(r'`(\w+Controller)`', seg)
        arrow = re.search(r'→(.+)$', seg)
        paths = re.findall(r'`([^`]+)`', arrow.group(1)) if arrow else []
        if not paths:
            # 「✅ `AuthController` 已是 `/v1/auth`（无需改路径）」这种写法没有箭头
            paths = re.findall(r'已是\s*`([^`]+)`', seg)
        if not ctrls or not paths:
            continue
        for c in ctrls:
            sec10.setdefault(c, []).extend(paths)


def compatible(declared_path, s3_base):
    """§10 声明的路径能不能对上 §3 的新 base（允许 /v1/chats* 这种通配）。"""
    if s3_base is None:
        return True                       # 拆 base 的另行处理
    dp = declared_path.strip()
    if dp.endswith('*'):
        stem = dp[:-1].rstrip('/')
        return s3_base == stem or s3_base.startswith(stem + '/')
    return s3_base == dp or s3_base.startswith(dp + '/')


for ctrl, info in sorted(sec3.items()):
    if ctrl not in sec10:
        # 拆 base / 不变 / auth 这几个允许不在 §10 里逐个列
        if info['kind'] in ('split', 'unchanged'):
            continue
        err("§10 动作清单漏了 `%s`（§3 第 %d 行，映射到 %s）" % (ctrl, info['num'], info['new']))
        continue
    if info['kind'] == 'split':
        continue
    if not any(compatible(p, info['new']) for p in sec10[ctrl]):
        err("§10 与 §3 不一致：`%s` §3 说 → `%s`，§10 说 → %s"
            % (ctrl, info['new'], sec10[ctrl]))

# §10 里出现了 §3 没有的 Controller
for ctrl in sorted(set(sec10) - set(sec3)):
    err("§10 提到了 §3 映射表里没有的 Controller：`%s`" % ctrl)

# ══════════════════════════════════════════════════════════════
# 5. §4.3 别名表的目标必须能在 §3 新 base 里找到
# ══════════════════════════════════════════════════════════════
sec43_start = text.find('### 4.3')
sec5_start = text.find('## 5.')
sec43_text = text[sec43_start:sec5_start] if sec43_start > 0 and sec5_start > 0 else ''

new_bases = {v['new'] for v in sec3.values() if v['new']}
# 拆 base 的两个 domain 手工登记（它们不在 §3 的「新 base」列里）
new_bases |= {'/v1/knowledge-bases', '/v1/files', '/v1/folders', '/v1/queues',
              '/v1/chat/completions', '/v1/prompts', '/v1/speeches'}

for line in sec43_text.splitlines():
    if not line.startswith('|'):
        continue
    cells = [c.strip() for c in line.strip().strip('|').split('|')]
    if len(cells) < 2:
        continue
    # 主表是「| 旧前缀 | 别名目标 | 备注 |」；/customer-service 那张子表是
    # 「| # | 旧路径 | 目标 | 服务 | 顺序 |」—— 目标在第 3 列。两张表列位不同，
    # 早先按主表读，把子表的「旧路径」当成了「目标」，于是误报 7 条。
    if len(cells) >= 5 and cells[0].isdigit():
        old_cell, target_cell = cells[1], cells[2]
    else:
        old_cell, target_cell = cells[0], cells[1]
    if '已 403' in target_cell or '~~' in old_cell:
        continue                          # /admin 已裁决 403，无别名
    tm = re.findall(r'`(/[^`]*)`', target_cell)
    if not tm:
        continue
    for t in tm:
        stem = t.rstrip('*').rstrip('/')
        if stem in ('', '/'):
            continue
        if not any(b == stem or b.startswith(stem + '/') or stem.startswith(b + '/')
                   for b in new_bases):
            err("§4.3 别名表的目标 `%s` 在 §3 的新 base 里找不到对应（原路径 %s）"
                % (t, old_cell))

# ══════════════════════════════════════════════════════════════
# 6. 已废弃的 domain 名不许残留
# ══════════════════════════════════════════════════════════════
RETIRED = ['chat-clients']
for name in RETIRED:
    hits = [ln for ln in text.splitlines() if name in ln]
    # 允许出现在「早先映射成 X」的说明里
    bad = [ln for ln in hits if '早先' not in ln and '原为' not in ln and '曾' not in ln]
    if bad:
        err("已废弃的 domain 名 `%s` 仍在文档里出现 %d 处（已废弃，应为 /v1/chat）"
            % (name, len(bad)))
        for ln in bad[:3]:
            err("    → %s" % ln.strip()[:120])

# ══════════════════════════════════════════════════════════════
# 报告
# ══════════════════════════════════════════════════════════════
print("=" * 68)
print("API-UNIFICATION.md 自身一致性校验")
print("=" * 68)
print("  §3 映射表 Controller 数 = %d" % len(sec3))
print("  源码 Controller 数      = %d" % len(src_ctrls))
print("  §10 提到的 Controller   = %d" % len(sec10))
print("  §3 各小节实际行数       = %s"
      % {k: v for k, v in sorted(section_counts.items())})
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
print("✅ 全部通过：§3 覆盖全部源码 Controller、§3 小节计数与实际行数一致、")
print("           §10 与 §3 逐个 Controller 目标一致、§4.3 别名目标都能在 §3 找到、")
print("           无已废弃 domain 名残留。")

#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""离线校验网关路由表 —— 不重启服务,纯静态模拟「谓词匹配 + 过滤器改写」。

用法：python tools/docgen/_verify_gateway_routes.py

为什么需要它：网关改动**不许重启验证**(铁律),而路由顺序错了不会报错、
只会静默打到另一个服务。所以用脚本把「源码里每一个端点的旧路径 / 新路径」
都过一遍路由表,断言 ① 最终路径对 ② 目标服务对 ③ 顺序敏感的那几条真的先命中。

覆盖的检查：
  1. YAML 能解析、结构对(default-filters / routes)
  2. default-filters 里的身份 header 剥离齐全(14 个)
  3. 每条 route 都有 /api 前缀剥离(G2)
  4. block-internal 排第一且 /internal/** 命中它(G3)
  5. 每个端点的**新路径**(带 /api 与不带)命中正确服务、路径不被改坏
  6. 每个端点的**旧路径**(带 /api 与不带)经别名改写后 == 新路径,且服务正确
  7. /internal/** 一律 403,不被任何业务 route 抢走
"""

import re
import sys
import pathlib
import collections

# Windows 控制台默认 GBK,打印中文/emoji 会 UnicodeEncodeError —— 强制 UTF-8
try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    sys.stderr.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import _javaparse as jp
ROOT = pathlib.Path(__file__).resolve().parents[2]
YML = ROOT / 'smartqa-gateway/src/main/resources/application.yml'

try:
    import yaml
except ImportError:
    print("需要 pyyaml：pip install pyyaml")
    sys.exit(2)

# ── 期望被剥离的身份 header(docs/api/API-UNIFICATION.md §5.3)──
EXPECT_STRIP = {
    'X-User-Id', 'X-User-Name', 'X-Auth-User-Id', 'X-Auth-User', 'X-Auth-Name',
    'X-Auth-Role', 'X-Auth-Org-Id', 'X-Auth-Tenant-Id', 'X-Operator-Id',
    'X-Operator-User-Id', 'X-Identity-User-Id', 'X-Org-Id', 'X-Tenant-Id', 'X-Role',
}
# ⚠️ 这些绝不能剥
MUST_KEEP = {'X-Request-Id', 'X-Api-Key', 'X-Client-Secret', 'X-Custom'}

MODULE_TO_SERVICE = {
    'smartqa-auth': 'smartqa-auth', 'smartqa-catalog': 'smartqa-catalog',
    'smartqa-chat': 'smartqa-chat', 'smartqa-memory': 'smartqa-memory',
    'smartqa-knowledge': 'smartqa-knowledge', 'smartqa-media': 'smartqa-media',
    'smartqa-retrieval': 'smartqa-retrieval',
}

# ══════════════════════════════════════════════════════════════
# 1. 解析 YAML
# ══════════════════════════════════════════════════════════════
cfg = yaml.safe_load(YML.read_text(encoding='utf-8'))
gw = cfg['spring']['cloud']['gateway']['server']['webflux']
routes = gw['routes']
default_filters = gw.get('default-filters', [])

errors = []
warnings = []


def err(msg):
    errors.append(msg)


# ══════════════════════════════════════════════════════════════
# 2. PathPattern 匹配(Spring 语义近似)
# ══════════════════════════════════════════════════════════════
def pattern_to_regex(p):
    """把 Spring 的 Path 模式转成正则。** 匹配零或多段；{var} 匹配一段。"""
    out, i = [], 0
    while i < len(p):
        if p.startswith('**', i):
            out.append('.*')
            i += 2
        elif p[i] == '{':
            j = p.index('}', i)
            inner = p[i + 1:j]
            if ':' in inner:                      # {uuid:[0-9a-f-]{36}} 之类
                out.append('(?:' + inner.split(':', 1)[1] + ')')
            else:
                out.append('[^/]+')
            i = j + 1
        else:
            out.append(re.escape(p[i]))
            i += 1
    return re.compile('^' + ''.join(out) + '$')


def matches(pattern, path):
    # /foo/** 在 Spring 里也匹配 /foo 本身
    if pattern.endswith('/**'):
        bare = pattern[:-3]
        if path == bare or path == bare + '/':
            return True
    return bool(pattern_to_regex(pattern).match(path))


# ══════════════════════════════════════════════════════════════
# 3. 过滤器模拟
# ══════════════════════════════════════════════════════════════
def java_named_group(rx):
    """Java 的 (?<seg>...) → Python 的 (?P<seg>...)"""
    return re.sub(r'\(\?<([A-Za-z_]\w*)>', r'(?P<\1>', rx)


def apply_filters(path, filters):
    for f in filters or []:
        name, _, arg = f.partition('=')
        name = name.strip()
        if name == 'RewritePath':
            rx, _, repl = arg.partition(',')
            rx, repl = java_named_group(rx.strip()), repl.strip()
            # Java replaceAll 的 replacement 里 ${seg} 正好是 Python 的 \g<seg>
            repl = re.sub(r'\$\{(\w+)\}', r'\\g<\1>', repl)
            path = re.sub(rx, repl, path)
        elif name in ('SetStatus', 'RemoveRequestHeader'):
            pass
        else:
            warnings.append("未模拟的过滤器：%s" % name)
    return path


def route_for(path):
    """返回 (route_id, uri, 改写后的路径)；没命中返回 None"""
    for r in routes:
        preds = r.get('predicates', [])
        paths = []
        for p in preds:
            if p.startswith('Path='):
                paths.extend(x.strip() for x in p[len('Path='):].split(','))
        if any(matches(pat, path) for pat in paths):
            newpath = apply_filters(path, r.get('filters'))
            return r['id'], r.get('uri'), newpath
    return None


# ══════════════════════════════════════════════════════════════
# 4. 结构检查
# ══════════════════════════════════════════════════════════════
stripped = {f.split('=', 1)[1].strip() for f in default_filters
            if f.startswith('RemoveRequestHeader=')}
missing_strip = EXPECT_STRIP - stripped
if missing_strip:
    err("default-filters 漏剥身份 header：%s" % sorted(missing_strip))
wrong_strip = stripped & MUST_KEEP
if wrong_strip:
    err("default-filters 误剥了不能剥的 header：%s" % sorted(wrong_strip))
extra_strip = stripped - EXPECT_STRIP
if extra_strip:
    warnings.append("default-filters 多剥了未登记的 header：%s" % sorted(extra_strip))

if routes[0]['id'] != 'block-internal':
    err("G3 违反：block-internal 必须排第一条，实际第一条是 %s" % routes[0]['id'])
if 'SetStatus=403' not in (routes[0].get('filters') or []):
    err("G3 违反：block-internal 没有 SetStatus=403")

# G4：运维接口必须 403，且必须排在所有业务 route 前面
block_idx = [i for i, r in enumerate(routes) if r['id'] == 'block-admin']
if not block_idx:
    err("G4 违反：没有 block-admin route —— /admin/** 与 /v1/admins/** 仍暴露在公网")
else:
    if block_idx[0] > 1:
        err("G4 违反：block-admin 必须紧跟 block-internal，实际排在第 %d 位" % (block_idx[0] + 1))
    if 'SetStatus=403' not in (routes[block_idx[0]].get('filters') or []):
        err("G4 违反：block-admin 没有 SetStatus=403")
    # 任何业务 route 都不许再匹配 /admin 或 /v1/admins
    for r in routes:
        if r['id'] in ('block-internal', 'block-admin'):
            continue
        for p in r.get('predicates', []):
            if not p.startswith('Path='):
                continue
            for pat in (x.strip() for x in p[len('Path='):].split(',')):
                if pat.startswith('/admin') or pat.startswith('/v1/admins') \
                        or pat.startswith('/api/admin') or pat.startswith('/api/v1/admins'):
                    err("G4 违反：route %s 仍然公开匹配 %s" % (r['id'], pat))

for r in routes:
    if r['id'] in ('block-internal', 'block-admin'):
        continue
    fl = r.get('filters') or []
    if not any(f.startswith('RewritePath=/api/') for f in fl):
        err("G2 违反：route %s 没有 /api 前缀剥离" % r['id'])
    # Path 谓词必须成对写 /xxx 与 /api/xxx
    for p in r.get('predicates', []):
        if not p.startswith('Path='):
            continue
        for pat in (x.strip() for x in p[len('Path='):].split(',')):
            if pat.startswith('/api/') or pat == '/api':
                continue
            if ('/api' + pat) not in [x.strip() for x in p[len('Path='):].split(',')]:
                err("G2 违反：route %s 的 %s 没有成对写 /api%s" % (r['id'], pat, pat))

# ══════════════════════════════════════════════════════════════
# 5. 扫源码端点 + 期望映射
# ══════════════════════════════════════════════════════════════
sys.path.insert(0, str(ROOT / 'tools' / 'docgen'))
import importlib.util
spec = importlib.util.spec_from_file_location('gen', ROOT / 'tools/docgen/_gen_api_doc.py')

# 直接复用 _gen_api_doc.py 里的 map_path,保证「文档里的新路径」和「这里校验的」是同一套逻辑。
# 只执行到「§3 扫 Controller」之前 —— §0 常量 / §1 工具 / §2 扫 VO 都不写文件,安全;
# 从 §3 起才会重写 BACKFILL-API.md,必须截断。
src_text = (ROOT / 'tools/docgen/_gen_api_doc.py').read_text(encoding='utf-8')
MARK = '# 3. 扫 Controller'
if MARK not in src_text:
    print("找不到 _gen_api_doc.py 的分节标记 %r,无法复用 map_path" % MARK)
    sys.exit(2)
head = src_text.split(MARK)[0]
# 去掉最后一行残留的分节横线注释,避免语法错误
head = head.rsplit('# ═', 1)[0]
ns = {'__file__': str(ROOT / 'tools/docgen/_gen_api_doc.py')}
exec(compile(head, 'gen_head', 'exec'), ns)
map_path = ns['map_path']


def strip_comments(s):
    # ⚠️ 委托给 tools/docgen/_javaparse.py。原先这里写的是朴素正则
    #    `re.sub(r'/\*.*?\*/', '', s, flags=re.S)` —— 它把**字符串字面量里的 `/*`**
    #    也当注释开头：`@Tag(description = "/v1/auth/** —— …")` 会把 `public class`
    #    和第一个方法一起吃掉。后果是 class_decl_pos() 返回 -1 → after=-1 →
    #    **类级 @RequestMapping 也被当成端点**，凭空多算 19 个「端点」。
    return jp.strip_comments(s)


endpoints = []
for mod, svc in MODULE_TO_SERVICE.items():
    base = ROOT / mod / 'src/main/java/com/smartqa'
    if not base.exists():
        continue
    for f in sorted(base.rglob('*Controller.java')):
        # ⚠️ 这两条守卫 _scan_ctrl.py 有、本脚本原先没有 —— 少了会多算 19 个「端点」：
        #    测试目录里的 Controller、以及 @RestControllerAdvice（ApiExceptionHandler）
        if '/src/test/' in f.as_posix():
            continue
        raw = f.read_text(encoding='utf-8')
        if '@RestController' not in raw and '@Controller' not in raw:
            continue
        if '@RestControllerAdvice' in raw or '@ControllerAdvice' in raw:
            continue
        src = strip_comments(raw)
        cm = re.search(r'@RequestMapping\s*\(\s*(?:value\s*=\s*)?(?:\{)?\s*["\']([^"\']*)["\']', src)
        b = cm.group(1) if cm else ''
        cls = re.search(r'public\s+class\s+(\w+)', src)
        cls_name = cls.group(1) if cls else f.stem
        # ⚠️ 用共享解析器：它能处理裸 @GetMapping（无括号无路径）、@PostMapping(produces=…)
        # （无路径）、以及 `"/{uuid:" + UUID_REGEX + "}"` 这种常量拼接的路径。
        for verb, sub, _args, _e in jp.mapping_annotations(src, after=jp.class_decl_pos(src, f.stem)):
            old = re.sub(r'/+', '/', (b.rstrip('/') + '/' + sub.lstrip('/')) if sub else b)
            new = map_path(b, sub, cls_name)
            endpoints.append((svc, old, new, cls_name))

# ══════════════════════════════════════════════════════════════
# 6. 逐端点校验
# ══════════════════════════════════════════════════════════════
checked = collections.Counter()

# ── 新路径不得互相撞车(同一 verb + 同一新路径 = Spring 启动期 ambiguous mapping)──
# ⚠️ 这一条最容易漏：R6「删掉与 domain 同词的段」如果删错，会把两个不同端点
#    压成同一个新路径,而逐端点独立校验发现不了。
seen_new = collections.defaultdict(list)
for svc, old, new, cls in endpoints:
    if old.startswith('/internal/'):
        continue
    seen_new[new].append((cls, old))
for newp, owners in seen_new.items():
    # 同一新路径被多个 (类, 旧路径) 命中 —— 只有「同一个类的不同方法映射到同一路径」才算真撞车,
    # 这里按 (类, 旧路径) 去重后仍 >1 就报
    distinct = sorted(set(owners))
    if len(distinct) > 1:
        err("新路径撞车：%s 同时被 %s 映射到" % (newp, distinct))
    checked['collision'] += 1


def expected_block(path):
    """这个路径**应该**被网关 403 掉吗？返回应命中的 route id 或 None。"""
    if path.startswith('/internal/') or path.startswith('/api/internal/'):
        return 'block-internal'          # G3
    if path.startswith('/admin/') or path.startswith('/api/admin/') \
            or path.startswith('/v1/admins/') or path.startswith('/api/v1/admins/'):
        return 'block-admin'             # G4(team-lead 2026-12-06 裁决)
    return None


# ── 旧路径从哪来？源码已经迁到 /v1/** 了，working tree 里没有旧路径。
#    T01 定稿时的 BACKFILL-API.md 里有完整的「旧路径 / 新路径」两列，从 git 取。
#    取不到就退化成「只验新路径 + 29 条顺序断言」，并在报告里明说覆盖降级。
import subprocess

OLD_NEW = []          # [(old, new)]
baseline_doc = None
try:
    baseline_doc = subprocess.run(
        ['git', 'show', 'efe2e8b:docs/BACKFILL-API.md'],
        cwd=str(ROOT), capture_output=True, text=True, encoding='utf-8', errors='replace',
    ).stdout or None
except Exception:
    baseline_doc = None

if baseline_doc:
    for line in baseline_doc.splitlines():
        mm = re.match(
            r'\|\s*\d+\s*\|\s*`(GET|POST|PUT|DELETE|PATCH)`\s*\|\s*`([^`]+)`\s*\|\s*`([^`]+)`',
            line)
        if mm:
            OLD_NEW.append((mm.group(2), mm.group(3)))

def _norm_path(p):
    """把 `{uuid:[0-9a-fA-F]{8}-…}` 归一成 `{uuid}`。

    ChatSessionController 按 §7.2 的硬要求给路径变量加了 UUID 正则约束，
    而 T01 基线文档里记的是未加约束的 `{uuid}`。两者**不是不一致** ——
    别名 `/v13/chats/{uuid}` 里的 `{uuid}` 是网关的路径变量，真实请求带的是具体 UUID，
    改写后正好命中带约束的那个模式。所以比较前必须归一化。

    ⚠️ 约束里本身带花括号（`[0-9a-fA-F]{8}`），所以不能用 `\{(\w+):[^}]*\}`
    —— 会在第一个 `}` 处截断。必须配平括号。
    """
    out, i, n = [], 0, len(p)
    while i < n:
        if p[i] == '{':
            m = re.match(r'\{(\w+):', p[i:])
            if m:
                depth, j = 1, i + 1
                while j < n and depth:
                    if p[j] == '{':
                        depth += 1
                    elif p[j] == '}':
                        depth -= 1
                    j += 1
                out.append('{' + m.group(1) + '}')
                i = j
                continue
        out.append(p[i])
        i += 1
    return ''.join(out)

cur_new_paths = {_norm_path(new) for _svc, _old, new, _cls in endpoints if new}

if not OLD_NEW:
    warn("取不到 T01 基线 BACKFILL-API.md —— 旧路径别名**未做全量校验**，"
         "只剩下面 29 条硬编码顺序断言在覆盖")
else:
    for old, new in OLD_NEW:
        if old == new:
            continue
        for prefix in ('', '/api'):
            p_ = prefix + old
            hit = route_for(p_)
            blk = expected_block(p_)
            if hit is None:
                err("旧路径无别名，会 404：%s（应到 %s）" % (p_, new))
                continue
            rid, uri, out = hit
            if blk:
                if rid != blk:
                    err("%s 被 route %s 抢走（应为 %s）" % (p_, rid, blk))
            else:
                if out != new:
                    err("旧路径 %s 改写成 %s，应为 %s（route %s）" % (p_, out, new, rid))
                if _norm_path(new) not in cur_new_paths:
                    err("旧路径 %s 的别名目标 %s 在当前源码里**不存在**（route %s）"
                        % (p_, new, rid))
            checked['legacy'] += 1

for svc, old, new, cls in endpoints:
    if new is None:
        err("map_path 返回 None（未登记的路径）：%s（%s）" % (old, cls))
        continue
    for prefix in ('', '/api'):
        # ── 新路径：必须命中正确服务且路径不被改坏 ──
        p = prefix + new
        hit = route_for(p)
        blk = expected_block(p)
        if hit is None:
            err("新路径未命中任何 route：%s（%s）" % (p, cls))
        else:
            rid, uri, out = hit
            if blk:
                if rid != blk:
                    err("%s 被 route %s 抢走（应为 %s）" % (p, rid, blk))
            else:
                if uri != 'lb://' + svc:
                    err("新路径 %s 路由到 %s，应为 lb://%s（route %s）" % (p, uri, svc, rid))
                if out != new:
                    err("新路径 %s 被改写成 %s（应保持 %s，route %s）" % (p, out, new, rid))
        checked['new'] += 1

        # ── 旧路径：别名改写后必须 == 新路径，且服务正确 ──
        if old == new:
            continue
        p = prefix + old
        hit = route_for(p)
        blk = expected_block(p)
        if hit is None:
            err("旧路径无别名，会 404：%s（%s）" % (p, cls))
        else:
            rid, uri, out = hit
            if blk:
                if rid != blk:
                    err("%s 被 route %s 抢走（应为 %s）" % (p, rid, blk))
            else:
                if out != new:
                    err("旧路径 %s 改写成 %s，应为 %s（route %s）" % (p, out, new, rid))
                if uri != 'lb://' + svc:
                    err("旧路径 %s 路由到 %s，应为 lb://%s（route %s）" % (p, uri, svc, rid))
        checked['legacy'] += 1

# ══════════════════════════════════════════════════════════════
# 7. 顺序敏感项显式断言
# ══════════════════════════════════════════════════════════════
ORDER_CASES = [
    # ⚠️ `/v1/chats/completion` 这条**已经不存在了**(team-lead 2026-12-06 裁决:
    #    ChatCompletionController 改挂 /v1/chat/completions,/v1/chats/** 整段留给 memory,
    #    「网关必须把更具体的排在前面」这条硬约束就此消失)。
    ('/v1/chat/completions', 'v1-chat', 'lb://smartqa-chat'),
    ('/api/v1/chat/completions', 'v1-chat', 'lb://smartqa-chat'),
    ('/chat/completion', 'legacy-chat-completion', 'lb://smartqa-chat'),
    ('/api/chat/completion', 'legacy-chat-completion', 'lb://smartqa-chat'),
    ('/v2/ai/speech', 'legacy-v2ai-speech', 'lb://smartqa-media'),
    ('/api/v2/ai/speech', 'legacy-v2ai-speech', 'lb://smartqa-media'),
    ('/v2/ai/generate', 'legacy-v2ai', 'lb://smartqa-chat'),
    ('/customer-service/chat', 'legacy-cs-chat', 'lb://smartqa-chat'),
    ('/customer-service/md/search', 'legacy-cs-chat', 'lb://smartqa-chat'),
    ('/customer-service/md/upload', 'legacy-cs-md-upload', 'lb://smartqa-knowledge'),
    ('/customer-service/runtime/queue/list', 'legacy-cs-runtime-queue', 'lb://smartqa-knowledge'),
    ('/customer-service/runtime/task/list', 'legacy-cs-runtime-task', 'lb://smartqa-knowledge'),
    ('/v10/ai/image/x.png', 'legacy-v10ai-image', 'lb://smartqa-media'),
    ('/v10/ai/text2img', 'legacy-v10ai', 'lb://smartqa-media'),
    ('/v11/ai/audio/x.mp3', 'legacy-v11ai-audio', 'lb://smartqa-media'),
    ('/v11/ai/text2audio', 'legacy-v11ai', 'lb://smartqa-media'),
    ('/v3/ai/prompt', 'legacy-v3ai-prompt', 'lb://smartqa-catalog'),
    ('/v3/ai/roles', 'legacy-v3ai', 'lb://smartqa-catalog'),
    ('/v13/models', 'legacy-v13-models-root', 'lb://smartqa-catalog'),
    ('/v13/models/create', 'legacy-v13-models', 'lb://smartqa-catalog'),
    ('/v13/settings', 'legacy-v13-settings-root', 'lb://smartqa-memory'),
    ('/v13/settings/update', 'legacy-v13-settings', 'lb://smartqa-memory'),
    ('/v13/chats/abc', 'legacy-v13-chats', 'lb://smartqa-memory'),
    ('/internal/retrieval/search', 'block-internal', 'no://op'),
    ('/api/internal/memory/turn', 'block-internal', 'no://op'),
    # G4:运维接口新旧路径都要 403
    ('/admin/chats', 'block-admin', 'no://op'),
    ('/api/admin/chats', 'block-admin', 'no://op'),
    ('/v1/admins/chats', 'block-admin', 'no://op'),
    ('/api/v1/admins/chats', 'block-admin', 'no://op'),
]
for path, want_id, want_uri in ORDER_CASES:
    hit = route_for(path)
    if hit is None:
        err("顺序断言失败：%s 没命中任何 route（期望 %s）" % (path, want_id))
    elif hit[0] != want_id or hit[1] != want_uri:
        err("顺序断言失败：%s 命中 %s/%s，期望 %s/%s" % (path, hit[0], hit[1], want_id, want_uri))
    checked['order'] += 1

# ══════════════════════════════════════════════════════════════
# 8. 报告
# ══════════════════════════════════════════════════════════════
print("=" * 68)
print("网关路由表离线校验")
print("=" * 68)
print("  路由条数            = %d" % len(routes))
print("  default-filters     = %d（其中 RemoveRequestHeader %d 个）"
      % (len(default_filters), len(stripped)))
print("  源码端点            = %d" % len(endpoints))
print("  新路径校验次数      = %d" % checked['new'])
print("  旧路径别名校验次数  = %d" % checked['legacy'])
print("  顺序断言次数        = %d" % checked['order'])
print()
if warnings:
    print("⚠️ 警告 %d 条：" % len(warnings))
    for w in sorted(set(warnings)):
        print("   -", w)
    print()
if errors:
    print("❌ 错误 %d 条：" % len(errors))
    for e in errors:
        print("   -", e)
    print()
    sys.exit(1)
print("✅ 全部通过：新路径可达、旧路径别名改写正确、顺序敏感项命中正确、")
print("           /internal/** 一律 403、身份 header 剥离齐全、/api 前缀剥离齐全。")

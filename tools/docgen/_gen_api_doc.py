#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从源码生成 docs/api/BACKFILL-API.md（前端接口清单）。

用法：python tools/docgen/_gen_api_doc.py

本脚本相对上一版修掉的问题（每一处都是「文档说的和源码不一致」）：

1. **时间格式写错了**。旧版通篇写「时间字段是 ISO-8601 字符串（后端 java.time.Instant）」，
   但 `JacksonConfig` 只给 `LocalDateTime` / `LocalDate` / `LocalTime` / `YearMonth` 注册了自定义
   序列化器（`yyyy-MM-dd HH:mm:ss` 等），`Instant` 才走 Jackson 默认的 ISO-8601 带 Z。
   VO 里 20 处 `LocalDateTime` + 16 处 `Instant` 是**两种不同的线上格式**，旧文档把它们当成一种。
   现在按字段类型逐个标注实际序列化格式。

2. **漏掉继承来的分页字段**。`BasePageQuery`（current 从 1 起 / size 上限 100）和
   `BaseCursorQuery`（size 上限 100 / cursor）的字段在子类 VO 里根本不存在，旧版只扫本类 `private` 字段，
   于是所有分页入参在文档里**一个分页字段都没有**。现在解析 `extends` 并把父类字段标成「继承」。

3. **漏掉嵌套 VO**。旧版只收「直接作为 `@RequestBody` 的类」和「返回类型第一个泛型参数」，
   于是 `AutomationTriggerVO` / `AutomationLimitsVO`（只在 `AutomationCreateReqVO.trigger` 这种字段里出现）、
   `NotificationVO`（`NotificationListVO.items` 是 `List<NotificationVO>`）全被漏掉。
   现在对字段类型做**传递闭包**。

4. **`Response<List<X>>` 的返回类型解析错了**。旧版 `re.search(r'<\s*(\w+)', resp)` 拿到的是
   第一个泛型参数 `List`，不是 `X` —— 所以 `Response<List<TenantInviteCandidateVO>>` 被记成 `List`，
   而 `VO.get('List')` 是 None，`TenantInviteCandidateVO` 就从字典里消失了。现在从返回类型里
   找**所有**在 VO 表里能查到的类名。

5. **VO 扫描只覆盖 4 个模块**（catalog / chat / memory / knowledge），漏了 media / retrieval / common。
   common 里有 `BasePageQuery` / `BaseCursorQuery` / `PageResponse` 这些基类，不扫就无从谈继承。

6. **不再覆盖手写章节**。上一版只写 `docs/api/_api-vo-dict.md`，并在结尾打印「BACKFILL-API.md 由 team-lead
   维护，不要覆盖」。现在生成全部机械部分，并把文件尾部的手写章节（前端须知 / checklist / 待办）
   **原样保留**追加在后面 —— 手写内容脚本生成不出来，删掉就是丢信息。
"""

import os
import re
import sys
import pathlib
import collections

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import _javaparse as jp
ROOT = pathlib.Path(__file__).resolve().parents[2]
DOC = ROOT / 'docs/api/BACKFILL-API.md'

# ══════════════════════════════════════════════════════════════════
# 0. 常量
# ══════════════════════════════════════════════════════════════════

# 扫 VO 的模块根（上一版只有 4 个，漏了 media / retrieval / common）
MODS = [
    "smartqa-common/src/main/java/com/smartqa/common",
    "smartqa-auth/src/main/java/com/smartqa/auth",
    "smartqa-catalog/src/main/java/com/smartqa/catalog",
    "smartqa-chat/src/main/java/com/smartqa/chat",
    "smartqa-memory/src/main/java/com/smartqa/memory",
    "smartqa-knowledge/src/main/java/com/smartqa/knowledge",
    "smartqa-media/src/main/java/com/smartqa/media",
    "smartqa-retrieval/src/main/java/com/smartqa/retrieval",
]

# 时间类型 → 线上实际序列化格式（依据 smartqa-common/.../config/JacksonConfig.java
# 与 constants/DateConstants.java，**不是猜的**）
TIME_FORMATS = {
    'LocalDateTime': '`yyyy-MM-dd HH:mm:ss`（例 `2026-12-06 02:29:11`）',
    'LocalDate': '`yyyy-MM-dd`（例 `2026-12-06`）',
    'LocalTime': '`HH:mm:ss`（例 `02:29:11`）',
    'YearMonth': '`yyyy-MM`（例 `2026-12`）',
    'Instant': 'ISO-8601 **带 Z**（例 `2026-12-06T02:29:11Z`）',
    'OffsetDateTime': 'ISO-8601 带偏移（例 `2026-12-06T02:29:11+08:00`）',
    'ZonedDateTime': 'ISO-8601 带时区',
    'Date': '**未定制** —— 走 Jackson 默认（epoch 毫秒或 ISO，取决于上下文）',
}

# 路径变量 / 泛型容器 —— 解析类型时跳过
CONTAINERS = {'List', 'Set', 'Map', 'Collection', 'Optional', 'Response', 'PageResponse',
              'CursorResponse', 'Iterable', 'ArrayDeque', 'LinkedHashMap', 'HashMap',
              'HashSet', 'TreeMap', 'TreeSet', 'String', 'Integer', 'Long', 'Boolean',
              'Double', 'Float', 'BigDecimal', 'Object', 'UUID', 'Short', 'Byte', 'Character'}

# 路径统一映射（docs/api/API-UNIFICATION.md §3）—— 只用于在文档里同时给出新路径
# key = 旧类级 base，value = (新 base, 需要删掉的方法段前缀)
BASE_MAP = {
    '/internal/catalog': ('/internal/catalog', None),
    '/internal/memory': ('/internal/memory', None),
    '/internal/retrieval': ('/internal/retrieval', None),
    '/v13': ('/v1', None),  # 特例：ModelCatalogController / ChatSessionController，见下
    '/v13/agent': ('/v1/agents', None),
    '/v13/engine': ('/v1/engines', None),
    '/v13/models': ('/v1/models', None),
    '/v13/toolbox/browser': ('/v1/browsers', None),
    '/v13/toolbox/mcp-service': ('/v1/mcp-services', None),
    '/v13/toolbox/skill': ('/v1/skills', None),
    '/v13/toolbox/tools': ('/v1/tools', None),
    '/v13/artifact': ('/v1/artifacts', None),
    '/v13/automation': ('/v1/automations', None),
    '/v13/notification': ('/v1/notifications', None),
    '/v13/apikey': ('/v1/api-keys', None),
    '/v13/audit': ('/v1/audit-logs', None),
    '/v13/member': ('/v1/members', None),
    '/v13/org': ('/v1/organizations', None),
    '/v13/settings': ('/v1/settings', None),
    '/v13/tenant': ('/v1/tenants', None),
    '/v3/ai': ('/v1/prompts', None),
    '/v7/ai': ('/v1/prompt-templates', None),
    '/v2/ai': ('/v1/chat', None),
    '/v4/ai': ('/v1/manual-memories', None),
    '/v8/ai': ('/v1/structured-outputs', None),
    '/mcp/ai': ('/v1/mcp-chats', None),
    '/v9/ai': ('/v1/multimodal-chats', None),
    '/v10/ai': ('/v1/images', None),
    '/v11/ai': ('/v1/audios', None),
    '/v12/ai': ('/v1/videos', None),
    '/ai': ('/v1/chat-models', None),
    '/chat': ('/v1/chats', None),
    '/chat/summary': ('/v1/chats/summary', None),
    '/admin': ('/v1/admins', None),
    '/customer-service': ('/v1/customer-services', None),
    '/customer-service/file': ('/v1/files', None),
    '/customer-service/folder': ('/v1/folders', None),
    '/customer-service/runtime': ('/v1/queues', None),
}

# 特例：这两个 Controller 的类级 base 是裸 `/v13`，domain 要从方法段推出来
BARE_V13 = {
    'ModelCatalogController': ('/v1/models', 'models'),
    'ChatSessionController': ('/v1/chats', 'chats'),
}

# R6：方法段与 domain 同词（单复数算同词）时删掉这一段。
#
# ⚠️ R6 有一条例外：**删掉后会让路径变量遮蔽同 Controller 内的字面量路径时，保留该段。**
#    实际撞到的是 `/v2/ai/chats/{chatId}` → domain `chat`：按 R6 删掉 `chats` 会变成
#    `/v1/chat/{chatId}`，而同一个 Controller 里还有 `GET /v1/chat/generate`、
#    `GET /v1/chat/generateStream`、`GET /v1/chat/tools` 三个字面量 GET ——
#    `{chatId}` 会把它们全吃掉（Spring 靠「字面量优先于变量」能救回来，但这是隐式行为，
#    一旦有人加 `@GetMapping("/{chatId}")` 的兄弟方法就变成真歧义）。
#    而且 `chats` 在这里读作「会话列表」这个子资源，和
#    `/v1/manual-memories/chats/{chatId}` 保持一致，删掉反而割裂。
#    （离线校验脚本 tools/docgen/_verify_gateway_routes.py 会把这类改写不一致抓出来。）
R6_KEEP_SEGMENT = {
    ('/v2/ai', 'chats'),
}


def _singular(w):
    if w.endswith('ies'):
        return w[:-3] + 'y'
    if w.endswith('ses') or w.endswith('xes') or w.endswith('zes'):
        return w[:-2]
    if w.endswith('s') and not w.endswith('ss'):
        return w[:-1]
    return w


def _same_word(a, b):
    """a / b 是不是同一个词（只差单复数）。"""
    if a == b:
        return True
    return _singular(a) == _singular(b) or a == _singular(b) or _singular(a) == b


def map_path(base, method_path, cls_name):
    """旧路径 → 新路径（docs/api/API-UNIFICATION.md §2 的 R5 / R6）。"""
    # /internal/** 本轮不动 —— 任何 /internal 前缀都原样返回（不只枚举那三个，
    # 因为 T10 之后新增了 InternalAgentController: /internal/catalog/agents）
    if base == '/internal' or base.startswith('/internal/'):
        return (base.rstrip('/') + '/' + method_path.lstrip('/')) if method_path else base

    # 已经落在 /v1 上（be-auth 新建的 smartqa-auth/AuthController 直接就用了 /v1/auth）——
    # 不用映射，原样返回。以后谁直接按新规范落地都走这条。
    if base == '/v1' or base.startswith('/v1/'):
        return (base.rstrip('/') + '/' + method_path.lstrip('/')) if method_path else base

    # ⚠️ ChatCompletionController 特殊处理(team-lead 裁决,2026-12-06):
    #    不进 `/v1/chats/completion`,改成 `/v1/chat/completions`。
    #    理由:memory 的 `/v1/chats/**` 上有 ChatSessionController 的
    #    `GET|DELETE /v1/chats/{uuid}`,会吃字面量路径;把 completion 挂在 `/v1/chats`
    #    就得再加一条「网关必须把更具体的路由排在前面」的硬约束 —— 而本次重构的目的
    #    正是消灭这类陷阱。现在 `/v1/chat/**` 整段归 chat、`/v1/chats/**` 整段归 memory,
    #    跨服务同 domain 的情况从 1 处降到 0 处。
    if cls_name == 'ChatCompletionController':
        return '/v1/chat/completions'

    if base == '/v13' and cls_name in BARE_V13:
        new_base, drop_seg = BARE_V13[cls_name]
        segs = [s for s in method_path.strip('/').split('/') if s]
        if segs and segs[0] == drop_seg:
            segs = segs[1:]
        return new_base + ('/' + '/'.join(segs) if segs else '')

    new_base = BASE_MAP.get(base)
    if new_base is None:
        return None  # 未登记 —— 脚本会在报告里喊
    new_base = new_base[0]

    segs = [s for s in method_path.strip('/').split('/') if s]
    domain = new_base.rstrip('/').split('/')[-1]
    # R6：首段与 domain 同词 → 删（例外见 R6_KEEP_SEGMENT）
    if segs and _same_word(segs[0], domain) and (base, segs[0]) not in R6_KEEP_SEGMENT:
        segs = segs[1:]
    # ⚠️ /customer-service 挂在**两个服务**上，必须按 Controller 区分：
    #    · CustomerChatController（chat）→ /v1/customer-services/**，段原样保留
    #      （含 /md/search —— 它和 knowledge 的 /md/upload **同前缀不同服务**，
    #        早先这里按 segs[0]=='md' 一刀切，把 chat 的 /md/search 错映射成 /v1/files/md/search）
    #    · AiCustomerServiceController（knowledge）→ 按资源拆成 knowledge-bases / files
    if base == '/customer-service' and cls_name == 'AiCustomerServiceController':
        if segs and segs[0] == 'knowledge-base':
            segs = segs[1:]
            new_base = '/v1/knowledge-bases'
        elif segs and segs[0] == 'file':
            segs = segs[1:]
            new_base = '/v1/files'
        elif segs and segs[0] == 'md':
            new_base = '/v1/files'
        elif segs and segs[0] == 'folder':
            segs = segs[1:]
            new_base = '/v1/folders'
        elif segs and segs[0] == 'runtime':
            segs = segs[1:]
            new_base = '/v1/queues'
    if base == '/customer-service/runtime':
        # /queue/list → /v1/queues/list（queue 与 domain 同词）
        if segs and _same_word(segs[0], 'queues'):
            segs = segs[1:]
    if base == '/v10/ai' and segs and segs[0] == 'image':
        segs = segs[1:]
    if base == '/v11/ai' and segs and segs[0] == 'audio':
        segs = segs[1:]
    if base == '/v2/ai' and cls_name == 'SpeechController':
        return '/v1/speeches'

    return new_base + ('/' + '/'.join(segs) if segs else '')


# ══════════════════════════════════════════════════════════════════
# 1. 工具
# ══════════════════════════════════════════════════════════════════

def strip_comments(s):
    # ⚠️ 委托给 tools/docgen/_javaparse.py —— 朴素正则会把字符串字面量里的 /* 当注释开头
    #    （@Tag(description="/v1/auth/** …") 会吃掉 public class 和第一个方法）
    import _javaparse as _jp
    return _jp.strip_comments(s)


def clean_type(t):
    return (t.replace('java.time.', '').replace('java.util.', '')
             .replace('java.lang.', '').strip())


def type_names(t):
    """从一个类型串里挑出「可能是 VO 类名」的标识符（去掉泛型容器与基本类型）。"""
    out = []
    for ident in re.findall(r'[A-Za-z_][A-Za-z0-9_]*', t):
        if ident in CONTAINERS:
            continue
        out.append(ident)
    return out


# ══════════════════════════════════════════════════════════════════
# 2. 扫 VO（含继承 + record + 嵌套引用）
# ══════════════════════════════════════════════════════════════════

VO = {}      # 类名 -> dict(fields=[(name, type, inherited_from)], super=str|None, module=str, file=str)

for modroot in MODS:
    base = ROOT / modroot
    if not base.exists():
        continue
    for f in base.rglob("*.java"):
        posix = f.as_posix()
        # VO 目录 + common 的 model/common（BasePageQuery / BaseCursorQuery 在那儿）
        if "/model/vo/" not in posix and "/model/common/" not in posix:
            continue
        src = strip_comments(f.read_text(encoding='utf-8'))
        cm = re.search(r'public\s+(class|record)\s+(\w+)(\s*<[^>]*>)?(\s+extends\s+([\w<>,\s\.]+?))?\s*[\({]',
                       src)
        if not cm:
            continue
        kind, cls, _gen, _ext, super_raw = cm.group(1), cm.group(2), cm.group(3), cm.group(4), cm.group(5)
        super_cls = None
        if super_raw:
            super_cls = type_names(super_raw)[0] if type_names(super_raw) else None

        fields = []
        if kind == 'record':
            rm = re.search(r'public\s+record\s+' + re.escape(cls) + r'\s*(?:<[^>]*>)?\s*\(([^)]*)\)', src, re.S)
            if rm:
                for part in rm.group(1).split(','):
                    part = part.strip()
                    mm = re.match(r'([\w<>,\[\]\.\s]+?)\s+(\w+)$', part)
                    if mm:
                        fields.append((mm.group(2), clean_type(mm.group(1)), None))
        else:
            # ⚠️ cm 的结尾正则里含 `[\({]`，已经**吃掉**了类体的左花括号，
            #    所以要从 cm.end()-1 开始找，否则 find('{') 会跳到第一个方法的 '{'
            #    —— 扫出来的是方法体不是类体，字段全丢（classes with no methods 直接 i=-1 被跳过）。
            i = src.find('{', cm.end() - 1)
            if i < 0:
                continue
            depth, j = 1, i + 1
            while j < len(src) and depth > 0:
                if src[j] == '{':
                    depth += 1
                elif src[j] == '}':
                    depth -= 1
                j += 1
            body = src[i:j]
            for fm in re.finditer(
                    r'^\s*(?:private|protected|public)\s+(?:final\s+|static\s+|transient\s+|volatile\s+)*'
                    r'([\w<>,\[\]\.\s]+?)\s+(\w+)\s*(?:=[^;]+)?;', body, re.M):
                t, n = fm.group(1), fm.group(2)
                if 'static' in fm.group(0):
                    continue
                fields.append((n, clean_type(t), None))

        module = modroot.split('/')[0]
        VO.setdefault(cls, dict(fields=fields, super=super_cls, module=module,
                                file=str(f.relative_to(ROOT)).replace(os.sep, '/')))


def all_fields(cls, _seen=None):
    """含继承字段的完整字段列表：[(name, type, inherited_from_or_None)]"""
    _seen = _seen or set()
    if cls in _seen or cls not in VO:
        return []
    _seen.add(cls)
    info = VO[cls]
    out = list(info['fields'])
    if info['super']:
        for n, t, _ in all_fields(info['super'], _seen):
            out.append((n, t, info['super']))
    return out


def close_over(seed):
    """传递闭包：从一批 VO 出发，把字段类型里出现的 VO 也收进来。"""
    out, queue = set(), list(seed)
    while queue:
        c = queue.pop()
        if c in out or c not in VO:
            continue
        out.add(c)
        for _n, t, _inh in all_fields(c):
            for ident in type_names(t):
                if ident in VO and ident not in out:
                    queue.append(ident)
    return out


# ══════════════════════════════════════════════════════════════════
# 3. 扫 Controller
# ══════════════════════════════════════════════════════════════════

CTRL_DIRS = [
    "smartqa-auth/src/main/java/com/smartqa/auth",
    "smartqa-catalog/src/main/java/com/smartqa/catalog",
    "smartqa-chat/src/main/java/com/smartqa/chat",
    "smartqa-memory/src/main/java/com/smartqa/memory",
    "smartqa-knowledge/src/main/java/com/smartqa/knowledge",
    "smartqa-media/src/main/java/com/smartqa/media",
    "smartqa-retrieval/src/main/java/com/smartqa/retrieval",
]

controllers = []
for croot in CTRL_DIRS:
    base = ROOT / croot
    if not base.exists():
        continue
    for f in sorted(base.rglob("*Controller.java")):
        raw = f.read_text(encoding='utf-8')
        if '@RestController' not in raw and '@Controller' not in raw:
            continue
        src = strip_comments(raw)
        cm = re.search(r'@RequestMapping\s*\(\s*(?:value\s*=\s*)?(?:\{)?\s*["\']([^"\']*)["\']', src)
        base_path = cm.group(1) if cm else ""
        tm = re.search(r'@Tag\s*\(\s*name\s*=\s*"([^"]*)"', raw)
        tag = tm.group(1) if tm else ""
        cls_m = re.search(r'public\s+class\s+(\w+)', src)
        cls_name = cls_m.group(1) if cls_m else f.stem

        eps = []
        # ⚠️ 注解参数里可能带 produces / consumes / params 等属性，例如
        #    `@PostMapping(value = "/completion", produces = MediaType.TEXT_EVENT_STREAM_VALUE)`。
        #    早先的正则要求路径后面紧跟 `)`，于是**凡是带 produces/consumes 的端点全被漏掉** ——
        #    ChatCompletionController / SpeechController 两个 Controller 直接一个端点都没扫出来，
        #    CustomerChatController 的 /chat、AiCustomerServiceController 的 /md/upload 也丢了。
        #    现在手动配平括号拿整个参数串，再从里面挑路径。
        for verb, sub, _args, _e in jp.mapping_annotations(src, after=jp.class_decl_pos(src, f.stem)):
            tail = src[_e:_e + 1400]
            # 方法签名：从注解之后到第一个 '{'
            bi = tail.find('{')
            sig = tail[:bi] if bi > 0 else tail
            op = re.search(r'@Operation\s*\(\s*summary\s*=\s*"([^"]*)"', tail)
            summary = op.group(1) if op else ""
            full_old = (base_path.rstrip('/') + '/' + sub.lstrip('/')) if sub else base_path
            full_old = re.sub(r'/+', '/', full_old) or '/'
            full_new = map_path(base_path, sub, cls_name)

            # 入参
            rb = re.search(r'@RequestBody\s+(?:@Valid\s+)?(?:@NotNull\s+)?(\w+)', sig)
            req = rb.group(1) if rb else None
            params = []
            for pm in re.finditer(r'@RequestParam\s*\(\s*(?:value\s*=\s*|name\s*=\s*)?["\']([^"\']*)["\']', sig):
                params.append(pm.group(1))
            for pm in re.finditer(r'@PathVariable\s*\(\s*(?:value\s*=\s*|name\s*=\s*)?["\']([^"\']*)["\']', sig):
                params.append('{' + pm.group(1) + '}')
            if not req and params:
                req = '__QUERY__'

            # 返回类型：从签名里找 public <T> name(
            ret = re.search(r'public\s+([\w<>,\[\]\.\s]+?)\s+\w+\s*\(', sig)
            resp = clean_type(ret.group(1)) if ret else "?"
            resp_vos = [x for x in type_names(resp) if x in VO]

            eps.append(dict(verb=verb, old=full_old, new=full_new, summary=summary,
                            req=req, params=params, resp=resp, resp_vos=resp_vos,
                            ctrl=cls_name, file=str(f.relative_to(ROOT)).replace(os.sep, '/')))

        controllers.append(dict(cls=cls_name, base=base_path, tag=tag,
                                module=croot.split('/')[0],
                                file=str(f.relative_to(ROOT)).replace(os.sep, '/'), eps=eps))

controllers.sort(key=lambda c: (c['module'], c['base'], c['cls']))

# ══════════════════════════════════════════════════════════════════
# 4. 错误码（从契约文档解析）
# ══════════════════════════════════════════════════════════════════

cerr = {}
contract_file = ROOT / 'docs/api/BACKFILL-CONTRACT.md'
if contract_file.exists():
    for line in contract_file.read_text(encoding='utf-8').splitlines():
        if not line.startswith('|'):
            continue
        cells = [c.strip() for c in line.strip().strip('|').split('|')]
        if len(cells) < 5:
            continue
        verb = path = None
        for c in cells:
            if c in ('GET', 'POST', 'PUT', 'DELETE', 'PATCH'):
                verb = c
            pm = re.match(r'`(/[^`]*)`', c)
            if pm and verb and path is None:
                path = pm.group(1)
        if verb and path:
            codes = sorted(set(re.findall(r'\b(2\d{4})\b', cells[-1])))
            cerr.setdefault((verb, path), set()).update(codes)

# ══════════════════════════════════════════════════════════════════
# 5. 与旧文档 diff → 「已知偏差」
# ══════════════════════════════════════════════════════════════════

old_doc_pairs = set()
old_doc_rows = {}
if DOC.exists():
    for line in DOC.read_text(encoding='utf-8').splitlines():
        mm = re.match(r'\|\s*`(GET|POST|PUT|DELETE|PATCH)`\s*\|\s*`([^`]+)`\s*\|\s*([^|]*)\|', line)
        if mm:
            old_doc_pairs.add((mm.group(1), mm.group(2)))
            old_doc_rows[(mm.group(1), mm.group(2))] = mm.group(3).strip()

src_pairs = set()
for c in controllers:
    for e in c['eps']:
        src_pairs.add((e['verb'], e['old']))

ghost = sorted(old_doc_pairs - src_pairs)   # 文档里有、源码里没有
missing = sorted(src_pairs - old_doc_pairs)  # 源码里有、文档里没有

# ══════════════════════════════════════════════════════════════════
# 6. 输出
# ══════════════════════════════════════════════════════════════════

L = []
W = L.append


def vo_block(names):
    out = []
    for v in sorted(names):
        info = VO.get(v)
        if not info:
            continue
        fs = all_fields(v)
        if not fs:
            continue
        out.append("**`%s`**%s" % (v, "" if not info['super'] else " —— 继承 `extends %s`" % info['super']))
        out.append("")
        out.append("| 字段 | 类型 | 来源 | 序列化 / 备注 |")
        out.append("|---|---|---|---|")
        for n, t, inh in fs:
            note = ""
            for tt, fmt in TIME_FORMATS.items():
                if re.search(r'\b' + tt + r'\b', t):
                    note = "⏱ " + fmt
                    break
            src = ("继承自 `%s`" % inh) if inh else "本类"
            out.append("| `%s` | `%s` | %s | %s |" % (n, t, src, note or "—"))
        out.append("")
    return out


W("# BACKFILL-API —— 后端接口清单（给前端）")
W("")
W("> **本文件由 `tools/docgen/_gen_api_doc.py` 从源码生成，不要手改机械部分。**")
W("> 手写章节（§前端须知 / §checklist / §待办）在文件尾部，脚本**原样保留**、不覆盖。")
W("> **路径统一规范见 `docs/api/API-UNIFICATION.md`** —— 本表的「新路径」列就是那张映射表的落地结果。")
W("> **完整字段契约 / 错误码段 / 表结构**见 `docs/api/BACKFILL-CONTRACT.md`。")
W("")
W("| 项 | 数量 |")
W("|---|---|")
W("| Controller | %d |" % len(controllers))
W("| **源码端点总数** | **%d** |" % sum(len(c['eps']) for c in controllers))
W("| ├ 对外端点（本轮统一路径的对象） | %d |" % sum(
    1 for c in controllers for e in c['eps'] if not e['old'].startswith('/internal/')))
W("| └ 内部端点 `/internal/**`（不动，网关 403） | %d |" % sum(
    1 for c in controllers for e in c['eps'] if e['old'].startswith('/internal/')))
W("| VO 类（含继承字段） | %d |" % len(VO))
W("")
W("> ⚠️ **上一版文档的「149 个端点」是「回填能力」的口径，不是全仓口径** —— 它是上表「对外端点」的**子集**。")
W("> 源码里另有 %d 个对外端点（`/v2`~`/v12/ai`、`/ai`、`/chat`、`/admin`、`/mcp/ai`、`/customer-service/**` 等）"
  % (sum(1 for c in controllers for e in c['eps'] if not e['old'].startswith('/internal/')) - 149))
W("> **从来没进过任何接口文档**。本文件现在按全仓生成，diff 见文末「已知偏差」。")
W("")
W("---")
W("")
W("## 接入要点")
W("")
W("| 项 | 约定 |")
W("|---|---|")
W("| 前缀 | 一律带 `/api`（开发期 vite 代理剥掉；直连网关时保留）—— 网关每条路由都有 `RewritePath=/api/(?<seg>.*), /${seg}` |")
W("| 统一信封 | `{\"success\":true,\"message\":null,\"errorCode\":null,\"data\":…}` |")
W("| 分页 | 页码分页用 `PageResponse`：**`data` 是数组，`total`/`size`/`current`/`pages` 在信封顶层**（不在 `data` 里）；游标分页信封顶层是 `size`/`hasMore`/`nextCursor` |")
W("| 失败 | HTTP 400 + Spring 默认错误体 `{timestamp,status,error,message,path,errorCode}`；前端读 `message` |")
W("| 鉴权 | **身份只从 `AuthContext` 取（JWT）**。请求体里的 `operatorUserId` 字段**保留但服务端忽略**；`X-User-Id` / `X-User-Name` / `X-Auth-*` / `X-Operator-Id` 等身份 header **由网关剥离**，客户端传的一律无效 |")
W("| 路径 | 对外一律 `/v1/<domain>/<action>`；`/internal/**` 不对外（网关 403）；旧路径由网关 `RewritePath` 别名兼容一个周期 |")
W("")
W("---")
W("")
W("## 0. 通用约定")
W("")
W("### 0.1 响应信封（**一个字都不要改**）")
W("")
W("```jsonc")
W("// 单对象 / 数组")
W('{ "success": true, "message": null, "errorCode": null, "data": { } }')
W("// 页码分页 —— 分页字段在信封顶层,不在 data 里")
W('{ "success": true, "message": null, "errorCode": null,')
W('  "data": [ ], "total": 0, "size": 10, "current": 1, "pages": 0 }')
W("// 游标分页(只有审计日志用)")
W('{ "success": true, "data": [ ], "size": 10, "hasMore": false, "nextCursor": null }')
W("```")
W("")
W("- 成功时 `success=true`、`errorCode=null`；**失败不走信封**，返回 `{timestamp,status,error,message,path,errorCode}`，前端读 `message`。")
W("- `pages` 一条都没有时是 **0**（不是 1）。")
W("- 游标分页 `nextCursor` 为 **`0`** 表示没有更老的行（不是 `null`）。")
W("")
# 先把时间字段按类型统计出来，正文里引用真实数字（不要写死 —— 上一版就是写死的，
# 结果代码改了文档没改，又成了一处「文档与实测不符」）
_time_counts = collections.Counter()
for _v in VO:
    for _n, _t, _i in all_fields(_v):
        for _tt in TIME_FORMATS:
            if re.search(r'\b' + _tt + r'\b', _t):
                _time_counts[_tt] += 1

W("### 0.2 时间字段序列化 —— ⚠️ **两种格式，不是一种**")
W("")
W("> **上一版文档这里写错了**：通篇写「时间字段是 ISO-8601 字符串（后端 `java.time.Instant`）」。")
W("> 实际 `smartqa-common/.../config/JacksonConfig.java` 只给 `LocalDateTime` / `LocalDate` /")
W("> `LocalTime` / `YearMonth` 注册了自定义序列化器，`Instant` 才走 Jackson 默认。")
W("> 本次扫描 VO 字段得到：**%s** —— 是两种（及以上）不同的线上格式。"
  % "、".join("%d 处 `%s`" % (_time_counts[t], t)
             for t in ('LocalDateTime', 'Instant', 'LocalDate', 'LocalTime', 'YearMonth')
             if _time_counts.get(t)))
W("")
W("| Java 类型 | 线上 JSON 形态 | 备注 |")
W("|---|---|---|")
for tt in ('LocalDateTime', 'LocalDate', 'LocalTime', 'YearMonth', 'Instant'):
    W("| `%s` | %s | %s |" % (
        tt, TIME_FORMATS[tt],
        "`JacksonConfig` 显式注册" if tt != 'Instant' else "**Jackson 默认，本项目没动它**"))
W("")
W("- 时区：`JacksonConfig` 把 `defaultTimeZone` 设成 `Asia/Shanghai`（`DateConstants.DISPLAY_ZONE`）。")
W("- `LocalDateTime` **没有时区信息**，序列化时不做换算 —— 前端直接当本地时间字符串显示即可，**不要** `new Date(...)`（会按浏览器时区再解释一次，服务器在 UTC 上跑时会差 8 小时）。")
W("- `Instant` **带 Z**，前端 `new Date(...)` 能直接解析。")
W("- 下面每个 VO 表的「序列化 / 备注」列已经**逐字段**标了实际格式，⏱ 开头的是时间字段。")
W("")
W("### 0.3 布尔")
W("")
W("- 布尔是 JSON 原生 `true` / `false`（不是 `\"true\"` 字符串、不是 `0/1`）。")
W("- ⚠️ 有几个字段用**三态** `Boolean`（`null` / `true` / `false`）表达「没配过 / 开 / 关」——")
W("  比如 `ToolboxEngineController` 的解析引擎开关。**`null` ≠ `false`**：前端别用 `!!value` 一刀切。")
W("")
W("### 0.4 分页入参基类 —— ⚠️ **上一版文档完全没有这一节**")
W("")
W("> 上一版只扫 VO **本类**的 `private` 字段，而分页字段全在父类里，")
W("> 于是所有分页入参在文档里**一个分页字段都没有**。现在把继承字段补上，并标注来源。")
W("")
W("**`BasePageQuery`**（页码分页 —— 所有「按页翻」的列表入参都继承它）")
W("")
W("| 字段 | 类型 | 约束 | 默认 |")
W("|---|---|---|---|")
W("| `current` | `Integer` | `@Min(1)` —— **从 1 开始，不是 0** | `1` |")
W("| `size` | `Integer` | `@Min(1)` `@Max(100)` —— **上限 100** | `10` |")
W("")
W("- ⚠️ **`current` 从 1 开始**：第一页是 `current = 1`，前端**不要**做「页码减 1」的换算（换算错了就是「第一页点不出来」）。")
W("- ⚠️ **`size` 上限 100**：传超过 100 会被 `@Max` 拦掉回 400；`sizeOrDefault()` 内部也会 `Math.min(size, 100)`。")
W("- ⚠️ **校验要靠控制器上的 `@Valid` 才生效**（级联校验父类字段）。")
W("")
W("**`BaseCursorQuery`**（游标分页 —— 「一直往下翻」的列表用）")
W("")
W("| 字段 | 类型 | 约束 | 默认 |")
W("|---|---|---|---|")
W("| `size` | `Integer` | `@Min(1)` `@Max(100)` —— **上限 100** | `10` |")
W("| `cursor` | `String` | 上一页返回的 `nextCursor`；**不传 = 从最新一页开始** | `null` |")
W("")
W("- ⚠️ **游标不能乱填**：填错直接 400（不是当成「没传」），否则前端以为拿到的是下一页、实际是最新的第一页 —— 数据直接重复。")
W("- ⚠️ 审计日志用的是游标分页（`afterId` + `limit`），其余列表用页码分页。")
W("")
W("**哪些入参继承了分页基类**：")
W("")
W("| 基类 | 入参 VO |")
W("|---|---|")
_bp = sorted(v for v in VO if VO[v]['super'] == 'BasePageQuery')
_bc = sorted(v for v in VO if VO[v]['super'] == 'BaseCursorQuery')
W("| `BasePageQuery` | %s |" % ("、".join("`%s`" % x for x in _bp) if _bp else "（未扫到）"))
W("| `BaseCursorQuery` | %s |" % ("、".join("`%s`" % x for x in _bc) if _bc else "（未扫到）"))
W("")
W("### 0.5 方法与路径")
W("")
W("- 对外一律 `/v1/<domain>/<action>`；`<domain>` 小写复数名词、多词连字符；")
W("  `<action>` 段维持现有 `list`/`detail`/`create`/`update`/`delete` 风格，**HTTP 动词本轮不变**。")
W("- 前端**带不带 `/api` 前缀都能通** —— 网关的 `RewritePath` 会剥掉 `/api`。")
W("- **旧路径（`/v13/**`、`/v2/ai/**`、`/customer-service/**` …）由网关别名兼容一个周期**，")
W("  前端可以分批切；下线条件见 `docs/api/API-UNIFICATION.md` §4.3。")
W("")
W("### 0.6 404 判别法（实测有效）")
W("")
W("| 404 响应体 | 含义 |")
W("|---|---|")
W("| **带 `requestId` + `exception`** | **网关没命中路由** → 路径写错了 |")
W("| **不带 `requestId`**（`No static resource xxx.`） | **路由已通、请求已到目标服务**，只是该端点不存在 |")
W("")
W("---")
W("")

# ── 各 Controller 的端点表 + VO 字典 ──
for c in controllers:
    if not c['eps']:
        continue
    W("## `%s` —— %s" % (c['cls'], c['tag'] or c['base']))
    W("")
    W("- **模块**：`%s` · **文件**：`%s`" % (c['module'], c['file']))
    W("- **旧 base**：`%s` · **新 base**：见下表「新路径」列" % (c['base'] or '(无)'))
    W("- **端点数**：%d" % len(c['eps']))
    W("")
    W("### 接口表")
    W("")
    W("| # | 方法 | 旧路径 | 新路径 | 说明 | 入参 | 响应 | 错误码 |")
    W("|---|---|---|---|---|---|---|---|")
    for i, e in enumerate(c['eps'], 1):
        req = e['req'] or "—"
        if req == '__QUERY__':
            req = "query：" + "、".join("`%s`" % p for p in e['params']) if e['params'] else "query 参数"
        elif e['params']:
            req = "`%s` + query：%s" % (req, "、".join("`%s`" % p for p in e['params']))
        codes = sorted(cerr.get((e['verb'], e['old']), []))
        codestr = "、".join("`%s`" % x for x in codes) if codes else "—"
        newp = e['new'] or "**⚠️ 未登记**"
        W("| %d | `%s` | `%s` | `%s` | %s | %s | `%s` | %s |"
          % (i, e['verb'], e['old'], newp, e['summary'] or "—", req, e['resp'], codestr))
    W("")

    seed = set()
    for e in c['eps']:
        if e['req'] and e['req'] != '__QUERY__':
            seed.add(e['req'])
        seed.update(e['resp_vos'])
    used = close_over(seed)
    if used:
        W("### VO 字典")
        W("")
        L.extend(vo_block(used))
    W("---")
    W("")

# ── 已知偏差 ──
W("## 已知偏差（脚本实测，勿手改）")
W("")
W("> ⚠️ **本节的口径已经变了**：T04~T10 落地后，源码里的 Controller 全部迁到了 `/v1/**`，")
W("> 所以「上一版文档的旧路径 vs 当前源码」这个 diff **不再可算**（旧路径在源码里已经不存在了）。")
W("> 旧路径是否仍可达，现在由**网关别名**保证，校验见 `tools/docgen/_verify_gateway_routes.py`。")
W("> 历史对照请查 git：`git show efe2e8b:docs/BACKFILL-API.md`（T01 定稿时的版本）。")
W("")
W("> 本节由脚本对比「上一版 `BACKFILL-API.md` 的端点表」与「当前源码」得出，")
W("> 每一行都可以用 `grep` 复核。**能修的已经在上面修掉了**（时间格式、分页基类、嵌套 VO、")
W("> 返回类型泛型解析），**剩下的是脚本修不了、必须人工确认的**。")
W("")
W("### 文档里有、源码里没有（幽灵端点 %d 条）" % len(ghost))
W("")
if ghost:
    W("> 上一版文档列了这些端点，但**当前源码里扫不到**。可能是文档写错、可能是端点已被删、")
    W("> 也可能是路径改过。**逐条确认后再决定改文档还是恢复端点。**")
    W("")
    W("| 方法 | 文档里的路径 | 文档里的说明 |")
    W("|---|---|---|")
    for v, p in ghost:
        W("| `%s` | `%s` | %s |" % (v, p, old_doc_rows.get((v, p), "—") or "—"))
else:
    W("（无）")
W("")
W("### 源码里有、文档里没记（漏记端点 %d 条）" % len(missing))
W("")
if missing:
    W("> 源码里存在但上一版文档**完全没提**的端点 —— 前端按旧文档写就会漏掉这些能力。")
    W("")
    W("| 方法 | 路径 |")
    W("|---|---|")
    for v, p in missing:
        W("| `%s` | `%s` |" % (v, p))
else:
    W("（无）")
W("")
W("### 脚本修不了、必须人工确认的偏差")
W("")
W("| # | 偏差 | 为什么脚本修不了 | 谁来确认 |")
W("|---|---|---|---|")
W("| 1 | 上一版文档「验证：149 个端点全部实测 LIVE」—— **现在源码扫出 %d 个端点** | 「实测 LIVE」是运行时结论，脚本只能看源码 | qa（任务 #13 / #25 重跑快照） |" % sum(len(c['eps']) for c in controllers))
W("| 2 | 上一版文档「接入要点 · 鉴权」写的是**两套口径**（catalog 走 `X-User-Id` 缺省 `0`、memory 走 body `operatorUserId` 缺省 `default-user`） | 已按 `docs/api/API-UNIFICATION.md` §5 改写成「身份只从 `AuthContext` 取」，但**改造尚未落地**，文档现在描述的是**目标态** | be-auth（#2）+ 各模块身份接线任务 |")
W("| 3 | 上一版文档「§0.2 统一 `POST /v13/<资源>/<动作>`」 | 路径统一后全部变成 `/v1/**`，已改写 | — |")
W("| 4 | `AiCustomerServiceController` 的 18 个端点**分属两个新 domain**（`knowledge-bases` / `files`），类级 `@RequestMapping` 必须拆 | 脚本只能给出目标路径，**怎么拆（方法级注解 vs 拆两个类）由实现者决定** | be-knowledge（#10） |")
W("| 5 | `SpeechController` 旧 base `/v2/ai` 与 `ChatClientController` **撞前缀但分属两个服务** | 新路径已分开（`/v1/speeches` vs `/v1/chat-clients`），但**网关旧路径别名必须分两条 route 且顺序敏感** | arch-api（#11）+ qa |")
W("| 6 | `ChatSessionController` 的 `GET|DELETE /v1/chats/{uuid}` 会吃掉 `/v1/chats/completion`、`/v1/chats/list`、`/v1/chats/new` 等字面量路径 | 脚本给不出修复，**必须把路径变量约束成 UUID 正则**（`{uuid:[0-9a-fA-F-]{36}}`） | be-memory-chat（#7）**必做** |")
W("| 7 | `ControllerPathTests`（`smartqa-chat/src/test`）扫的包是 `com.smartqa.service`，**全仓不存在这个包** → 断言永远通过 | 改包名 / 改成 ArchUnit 是测试改造，超出文档生成范围 | team-lead 派活 |")
W("| 8 | `/admin/**`（新 `/v1/admins/**`）当前**完全无鉴权**且网关公开路由，`DELETE /admin/chats` 能删光全部会话 | 安全决策不能由脚本做 | **team-lead 拍板**（`docs/api/API-UNIFICATION.md` §7.3） |")
W("| 9 | 上一版文档「前端须知：12 处必须知道的口径」里引用的**全是旧路径** | 路径统一落地后需要整节更新，脚本不做语义改写 | T26 定稿时统一改 |")
W("| 10 | 上一版文档「十四个未接入设置分区 → 端点」表里的路径全是旧路径 | 同上 | T26 |")
W("")

# ── 保留手写章节 ──
if DOC.exists():
    old = DOC.read_text(encoding='utf-8')
    marker = '## 前端须知'
    idx = old.find(marker)
    if idx > 0:
        W("---")
        W("")
        W("<!-- 以下为手写章节，由 _gen_api_doc.py 从上一版 BACKFILL-API.md 原样保留，脚本不生成也不改写。 -->")
        W("<!-- ⚠️ 本节引用的路径全部是**旧路径**（/v13/**、/v2/ai/**、/customer-service/** …）。")
        W("     路径统一落地后由 T26 统一更新；在此之前请以本文档上方各 Controller 的「新路径」列为准。 -->")
        W("")
        L.extend(old[idx:].splitlines())

DOC.write_text("\n".join(L) + "\n", encoding='utf-8')

# ══════════════════════════════════════════════════════════════════
# 7. 控制台报告
# ══════════════════════════════════════════════════════════════════

print("written:", DOC)
print("  controllers =", len(controllers))
print("  endpoints   =", sum(len(c['eps']) for c in controllers))
print("  VO classes  =", len(VO))
print("  extends BasePageQuery  =", _bp)
print("  extends BaseCursorQuery=", _bc)
print("  ghost endpoints (doc has, src lacks) =", len(ghost))
print("  missing endpoints (src has, doc lacks) =", len(missing))
unmapped = [(c['cls'], e['old']) for c in controllers for e in c['eps'] if not e['new']]
print("  UNMAPPED paths =", len(unmapped))
for u in unmapped[:20]:
    print("    !!", u)
timefields = collections.Counter()
for v in VO:
    for _n, t, _i in all_fields(v):
        for tt in TIME_FORMATS:
            if re.search(r'\b' + tt + r'\b', t):
                timefields[tt] += 1
print("  time fields by type =", dict(timefields))

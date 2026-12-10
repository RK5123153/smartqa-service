#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""扫出全部 Controller 的类级 @RequestMapping 与方法级映射，生成 tools/docgen/_controller-inventory.md（脚本中间产物，不是读者的文档）。

用法：python tools/docgen/_scan_ctrl.py

⚠️ 本脚本依赖 tools/docgen/_javaparse.py —— 注释剥离和注解解析的坑都收在那个模块里，
   这里不再自己写正则（历史上两个 bug 都出在「自己写正则」上）：
     1. 朴素 `re.sub(r'/\\*.*?\\*/', ...)` 会把**字符串字面量里的 `/*`** 当注释开头
        （`@Tag(description = "/v1/auth/** —— …")` 直接吃掉 `public class` 和第一个方法）；
     2. 把**类级** `@RequestMapping` 也当成端点记进清单（`ANY /customer-service`），
        导致每个 Controller 的端点数都 +1。
"""

import os
import re
import sys
import pathlib

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import _javaparse as jp

try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

ROOT = pathlib.Path(__file__).resolve().parents[2]
SKIP_DIRS = {'.git', 'target', 'node_modules', '.idea', 'docs'}

out = []
for dirpath, dirnames, filenames in os.walk(ROOT):
    dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
    for fn in filenames:
        if not fn.endswith('Controller.java'):
            continue
        p = pathlib.Path(dirpath) / fn
        rel = p.relative_to(ROOT).as_posix()
        if '/src/test/' in rel:
            continue
        raw = p.read_text(encoding='utf-8', errors='replace')
        if '@RestController' not in raw and '@Controller' not in raw:
            continue
        if '@RestControllerAdvice' in raw or '@ControllerAdvice' in raw:
            continue

        src = jp.strip_comments(raw)
        cls = jp.class_name(src, fn[:-5])
        base = jp.class_base(src, fn[:-5])
        tag_m = re.search(r'@Tag\s*\(\s*name\s*=\s*"([^"]*)"', raw)
        tag = tag_m.group(1) if tag_m else ''

        # ⚠️ after=类声明位置 —— 类级 @RequestMapping 不是端点，不能记进清单
        methods = []
        seen = set()
        for verb, path, _args, _e in jp.mapping_annotations(src, after=jp.class_decl_pos(src, fn[:-5])):
            key = (verb, path)
            if key in seen:
                continue
            seen.add(key)
            methods.append(key)

        out.append(dict(file=rel, module=rel.split('/')[0], cls=cls,
                        base=base, tag=tag, methods=methods))

out.sort(key=lambda x: (x['module'], x['base'] or '', x['cls']))

lines = []
lines.append('# Controller 全量清单（扫描生成）')
lines.append('')
lines.append('> 由 `tools/docgen/_scan_ctrl.py` 扫描源码生成，勿手改。')
lines.append('> 共 **%d** 个 Controller · **%d** 个方法级端点（**不含**类级 `@RequestMapping`）。'
             % (len(out), sum(len(c['methods']) for c in out)))
lines.append('>')
lines.append('> ⚠️ **端点数口径**：只数方法级映射（`@GetMapping` / `@PostMapping` / …）。')
lines.append('> 类级 `@RequestMapping` 是前缀、**不是端点**，早先被误记成 `ANY /<base>` 条目，')
lines.append('> 导致每个 Controller 的端点数都 +1 —— 已修。')
lines.append('>')
lines.append('> ⚠️ 注释剥离与注解解析见 `tools/docgen/_javaparse.py`（字符串字面量里的 `/*` 不算注释；')
lines.append('> 注解参数带 `produces` / `consumes` 也能正确解析）。')
lines.append('')
lines.append('| # | 模块 | 类 | 类级 @RequestMapping | 端点数 | @Tag |')
lines.append('|---|---|---|---|---|---|')
for i, c in enumerate(out, 1):
    lines.append('| %d | %s | %s | `%s` | %d | %s |' % (
        i, c['module'], c['cls'], c['base'] or '(无)', len(c['methods']), c['tag'] or ''))
lines.append('')
lines.append('## 明细')
lines.append('')
for i, c in enumerate(out, 1):
    lines.append('### %d. %s — `%s`' % (i, c['cls'], c['base'] or '(无)'))
    lines.append('')
    lines.append('- 文件：`%s`' % c['file'])
    if c['tag']:
        lines.append('- @Tag：%s' % c['tag'])
    lines.append('- 端点数：**%d**' % len(c['methods']))
    for verb, path in c['methods']:
        lines.append('  - `%s %s`' % (verb, path))
    lines.append('')

dest = ROOT / 'tools' / 'docgen' / '_controller-inventory.md'
dest.write_text('\n'.join(lines) + '\n', encoding='utf-8')
print('TOTAL CONTROLLERS: %d' % len(out))
print('TOTAL ENDPOINTS  : %d' % sum(len(c['methods']) for c in out))
print('WROTE: %s' % dest)

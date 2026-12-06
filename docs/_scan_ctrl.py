#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""扫出全部 Controller 的类级 @RequestMapping 与方法级映射，用于生成 API-UNIFICATION 映射表。

一次性脚手架：生成 docs/_controller-inventory.md 后即可删除（或保留作为映射表的来源）。
用法：python docs/_scan_ctrl.py
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SEP = os.sep

SKIP_DIRS = {'.git', 'target', 'node_modules', '.idea'}

out = []
for dirpath, dirnames, filenames in os.walk(ROOT):
    dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
    for fn in filenames:
        if not fn.endswith('.java'):
            continue
        p = os.path.join(dirpath, fn)
        rel = os.path.relpath(p, ROOT).replace(SEP, '/')
        if '/src/test/' in rel:
            continue
        src = open(p, encoding='utf-8', errors='replace').read()
        if '@RestController' not in src and '@Controller' not in src:
            continue
        if '@RestControllerAdvice' in src or '@ControllerAdvice' in src:
            continue
        if fn == 'OpenApiConfig.java':
            continue

        # ⚠️ 必须先剥注释再扫注解：javadoc 里也会写 @RequestMapping("/v13/settings") 这类例子
        #    （SettingsController 的类注释就写了），不剥的话会被当成真端点记进清单。
        src = re.sub(r'/\*.*?\*/', '', src, flags=re.S)
        src = re.sub(r'//[^\n]*', '', src)

        m = re.search(r'@RequestMapping\s*\(\s*(?:value\s*=\s*)?(?:\{)?\s*"([^"]*)"', src)
        base = m.group(1) if m else None
        tm = re.search(r'@Tag\s*\(\s*name\s*=\s*"([^"]*)"', src)
        tag = tm.group(1) if tm else None

        methods = []
        for mm in re.finditer(
                r'@(Get|Post|Put|Delete|Patch|Request)Mapping\s*\(\s*(?:value\s*=\s*)?(?:\{)?\s*"([^"]*)"'
                r'\s*(?:,\s*method\s*=\s*(?:RequestMethod\.)?(\w+))?', src):
            verb, path, meth = mm.group(1), mm.group(2), mm.group(3)
            if verb == 'Request':
                verb = meth or 'ANY'
            methods.append((verb.upper(), path))

        module = rel.split('/')[0]
        out.append(dict(file=rel, module=module, cls=fn[:-5], base=base, tag=tag, methods=methods))

out.sort(key=lambda x: (x['module'], x['base'] or '', x['cls']))

lines = []
lines.append('# Controller 全量清单（扫描生成）')
lines.append('')
lines.append('> 由 `docs/_scan_ctrl.py` 扫描源码生成，勿手改。')
lines.append('> 共 %d 个 Controller。' % len(out))
lines.append('')
lines.append('| # | 模块 | 类 | 类级 @RequestMapping | 方法数 | @Tag |')
lines.append('|---|---|---|---|---|---|')
for i, c in enumerate(out, 1):
    lines.append('| %d | %s | %s | `%s` | %d | %s |' % (
        i, c['module'], c['cls'], c['base'] if c['base'] is not None else '(无)', len(c['methods']),
        c['tag'] or ''))
lines.append('')
lines.append('## 明细')
lines.append('')
for i, c in enumerate(out, 1):
    lines.append('### %d. %s — `%s`' % (i, c['cls'], c['base'] if c['base'] is not None else '(无)'))
    lines.append('')
    lines.append('- 文件：`%s`' % c['file'])
    if c['tag']:
        lines.append('- @Tag：%s' % c['tag'])
    seen = []
    for verb, path in c['methods']:
        if (verb, path) in seen:
            continue
        seen.append((verb, path))
    for verb, path in seen:
        lines.append('  - `%s %s`' % (verb, path))
    lines.append('')

dest = os.path.join(ROOT, 'docs', '_controller-inventory.md')
open(dest, 'w', encoding='utf-8', newline='\n').write('\n'.join(lines))
print('TOTAL CONTROLLERS: %d' % len(out))
print('WROTE: %s' % dest)

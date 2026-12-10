#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Java 源码扫描的公共工具 —— 三个脚本(_scan_ctrl / _gen_api_doc / _verify_gateway_routes)共用。

⚠️ **为什么要有这个模块**：`strip_comments` 之前用朴素正则
`re.sub(r'/\\*.*?\\*/', '', s, flags=re.S)`，它把**字符串字面量里的 `/*` 也当注释开头**。
本仓库里 `@RequestMapping("/v1/auth/**")`、`@Tag(description = "/v1/auth/** —— …")`
这类路径通配写法遍地都是，于是：

    @Tag(name = "鉴权", description = "/v1/auth/** —— 登录 / 当前用户 / 登出 / 改密")
    public class AuthController {          ← 被当成注释吃掉
        @PostMapping("/login")             ← 也被吃掉

`AuthController` 的类声明和 `login` 方法整个消失。三个脚本各自复制了一份这个正则，
所以**它们互相「对得上」是假的一致**（同一个 bug 算出同一个错数）。
现在统一改成逐字符状态机：字符串 / 字符字面量里的 `/*` `//` 不算注释。
"""

import re


def strip_comments(s):
    """剥掉 Java 的 // 与 /* */ 注释，**不动字符串 / 字符字面量里的内容**。

    逐字符走，状态机：
      - 普通态：`//` → 跳到行尾；`/*` → 跳到 `*/`；`"` → 进字符串；`'` → 进字符字面量
      - 字符串 / 字符态：处理 `\\` 转义，遇到未转义的结束引号才退出
    """
    out = []
    i, n = 0, len(s)
    while i < n:
        c = s[i]
        if c == '"' or c == "'":
            quote = c
            j = i + 1
            while j < n:
                if s[j] == '\\':
                    j += 2
                    continue
                if s[j] == quote:
                    break
                # 字符串不跨行（Java 语法）—— 遇到换行说明不是字面量，兜底退出
                if s[j] == '\n':
                    break
                j += 1
            out.append(s[i:j + 1])
            i = j + 1
            continue
        if c == '/' and i + 1 < n:
            nxt = s[i + 1]
            if nxt == '/':
                j = s.find('\n', i)
                i = n if j < 0 else j          # 保留换行
                continue
            if nxt == '*':
                j = s.find('*/', i + 2)
                i = n if j < 0 else j + 2
                continue
        out.append(c)
        i += 1
    return ''.join(out)


def _class_decls(src):
    """文件里所有 `public class/record X` 的 (名字, 位置)。"""
    return [(m.group(1), m.start()) for m in re.finditer(
        r'\bpublic\s+(?:final\s+|abstract\s+)?(?:class|record)\s+(\w+)', src)]


def class_decl_pos(src, expected=None):
    """**本文件主类**的声明位置；找不到返回 -1。

    用来把**类级** `@RequestMapping` 和**方法级**映射区分开 ——
    类级那条不是端点，早先被当成 `ANY /customer-service` 记进了清单，
    导致 inventory 里每个 Controller 的端点数都 +1。

    ⚠️ `expected`（一般传文件名去掉 `.java`）必须优先匹配：
    有些 Controller 文件里在主类之前还声明了 DTO（如 `public record Text2ImgRequest`），
    取「第一个 public class」会拿到 DTO —— 类名和类级注解位置全错，
    `map_path` 里按类名做的特殊分支（ChatCompletionController /
    AiCustomerServiceController / ModelCatalogController / ChatSessionController）
    会全部失效。
    """
    decls = _class_decls(src)
    if not decls:
        return -1
    if expected:
        for name, pos in decls:
            if name == expected:
                return pos
    return decls[0][1]


def class_name(src, fallback):
    """本文件主类的名字；取不到就用文件名（fallback）。

    ⚠️ 优先返回**与文件名一致**的那个类（见 `class_decl_pos` 的说明）。
    """
    decls = _class_decls(src)
    if not decls:
        return fallback
    for name, _pos in decls:
        if name == fallback:
            return name
    return decls[0][0]


def _string_constants(src):
    """`static final String NAME = "..."` / `private static final String NAME = "..."` 表。"""
    consts = {}
    for m in re.finditer(r'\bString\s+([A-Z_][A-Z0-9_]*)\s*=\s*"([^"]*)"', src):
        consts[m.group(1)] = m.group(2)
    return consts


def _merge_adjacent_literals(text):
    """把 `"a" + "b"` 合并成 `"ab"`（常量已替换成字面量之后调用）。"""
    prev = None
    while prev != text:
        prev = text
        text = re.sub(r'"([^"]*)"\s*\+\s*"([^"]*)"', r'"\1\2"', text)
    return text


def mapping_annotations(src, after=0):
    """列出 `after` 位置之后的全部方法级映射注解。

    返回 [(verb, path, args, end_offset)]。`path` 取不到时是 `''`（**不是 None**），
    表示「方法级映射没有路径段」—— 端点就是类级 base 本身。

    ⚠️ 这里踩过的坑（每一个都真的漏过端点，全部已修）：

    1. **裸注解**：`@GetMapping`（没有括号、没有路径）。正则要求 `@...Mapping\\s*\\(`，
       于是 `PromptController` 的 `GET /v1/prompts`、`ToolboxModelController` 的
       `GET /v1/models` **两个根路径端点整个消失**。
    2. **有括号但没路径**：`@PostMapping(produces = "audio/mpeg")`。
       早先「取第一个引号串」的兜底会把它读成路径 `audio/mpeg` —— 实际是 `POST /v1/speeches`。
       现在只有**以 `/` 开头**的引号串才算路径。
    3. **路径用常量拼接**：`@GetMapping("/{uuid:" + UUID_REGEX + "}")`。
       只取第一个引号串会得到残缺的 `/{uuid:`。现在先把类里的 String 常量替换进去、
       再合并相邻字面量。
    4. **注解参数带 produces / consumes**：必须手动配平括号拿整个参数串，
       不能假设「路径后面紧跟 `)`」—— 否则 ChatCompletionController / SpeechController
       两个**整个 Controller** 都会漏掉。
    """
    consts = _string_constants(src)
    out = []
    # 注意结尾是 \b 而不是 \s*\( —— 裸注解没有括号
    for m in re.finditer(r'@(Get|Post|Put|Delete|Patch|Request)Mapping\b', src):
        if m.start() < after:
            continue
        verb_raw = m.group(1).upper()
        # 注解名后面紧跟 `(` 才是带参数的
        rest = src[m.end():]
        lead = rest.lstrip()
        if not lead.startswith('('):
            # 裸注解：无路径、无参数
            out.append((verb_raw, '', '', m.end()))
            continue
        k = src.index('(', m.end())
        depth, e = 1, k + 1
        while e < len(src) and depth > 0:
            if src[e] == '(':
                depth += 1
            elif src[e] == ')':
                depth -= 1
            e += 1
        args = src[k + 1:e - 1]
        # 常量替换 + 相邻字面量合并，让 `"/{uuid:" + UUID_REGEX + "}"` 变成一个完整串
        resolved = args
        for name, val in consts.items():
            resolved = re.sub(r'\b' + re.escape(name) + r'\b', '"%s"' % val, resolved)
        resolved = _merge_adjacent_literals(resolved)

        quoted = re.findall(r'"([^"]*)"', resolved)
        # 只有以 / 开头的引号串才算路径；否则是「没写路径」（端点 = 类级 base）
        path = next((q for q in quoted if q.startswith('/')), '')

        verb = verb_raw
        if verb == 'REQUEST':
            mm = re.search(r'method\s*=\s*(?:RequestMethod\.)?(\w+)', args)
            verb = mm.group(1).upper() if mm else 'ANY'
        out.append((verb, path, args, e))
    return out


def class_base(src, expected=None):
    """类级 `@RequestMapping` 的路径；没有返回 ''。

    取的是**主类声明之前**最后一个 `@RequestMapping`（主类自己的那个）。
    """
    pos = class_decl_pos(src, expected)
    matches = list(re.finditer(
        r'@RequestMapping\s*\(\s*(?:value\s*=\s*)?(?:\{)?\s*"([^"]*)"', src))
    if not matches:
        return ''
    before = [m for m in matches if pos < 0 or m.start() < pos]
    if not before:
        return ''
    return before[-1].group(1)

#!/usr/bin/env node
/*
 * snapshot.mjs —— 端点快照（路径重构的回归基准）
 * ──────────────────────────────────────────────────────────────────────────
 * 对网关(默认 http://127.0.0.1:8080)上的**全部** Controller 端点发请求，记录：
 *   status / content-type / 信封形状 / 关键字段类型 / 关键枚举值(success, errorCode)
 * 每个端点额外再打一次 /api 前缀变体，用来验证网关的 RewritePath 兼容层。
 *
 * ⚠️ 数据安全：探测策略按端点逐个判定，绝不触发写库 / 迁移 / LLM 计费调用。
 *   - 只读端点          → 真发，拿到真实信封与字段类型
 *   - 写端点(有必填校验) → 发 {}，必然被 @NotNull/@NotBlank 挡住(400/10001)
 *   - 写端点(无必填校验) → 发**非法 JSON**，Jackson 在进 handler 前就 400
 *   - SSE 端点          → Accept 不匹配，handler mapping 阶段就 406，不进 handler
 *   - 有数值入参的 LLM 端点 → 传非法数值，参数绑定阶段 400
 *   - 无法在进 handler 前拦截的写端点 → 显式 skipped（见 DENY）
 *
 * 用法:
 *   node snapshot.mjs --out snapshot-pre-restart.json --label "迁移前(旧行为)"
 *   node snapshot.mjs --out snapshot-baseline.json   --label "重启后基线"
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

// ── 参数 ────────────────────────────────────────────────────────────────
const argv = process.argv.slice(2);
const argOf = (name, dflt) => {
  const i = argv.indexOf(`--${name}`);
  return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
};
const BASE = argOf('base', 'http://127.0.0.1:8080').replace(/\/+$/, '');
const OUT = argOf('out', path.join(__dirname, 'snapshot.json'));
const LABEL = argOf('label', 'snapshot');
const CONCURRENCY = Number(argOf('concurrency', '6'));
const WITH_API_PREFIX = argOf('api-prefix', '1') !== '0';
// --endpoints 覆盖端点清单；--extra 追加一份（通常是 build-legacy-endpoints.mjs 产出的旧路径清单）
const ENDPOINTS_FILE = argOf('endpoints', path.join(__dirname, 'endpoints.json'));
const EXTRA_FILE = argOf('extra', '');
// --keep-probe-sessions：保留 live-llm 探测落下的会话（默认探完即清，见下方清理段）
const KEEP_PROBE_SESSIONS = argv.includes('--keep-probe-sessions');

// ── 输入 ────────────────────────────────────────────────────────────────
// PowerShell 5.1 的 Out-File -Encoding utf8 会带 BOM，JSON.parse 不认，必须剥掉
const readJson = (f) => JSON.parse(fs.readFileSync(f, 'utf8').replace(/^﻿/, ''));
const endpoints = readJson(ENDPOINTS_FILE);
if (EXTRA_FILE) {
  const extra = readJson(EXTRA_FILE);
  const seen = new Set(endpoints.map((e) => `${e.method} ${e.path}`));
  for (const e of extra) {
    const k = `${e.method} ${e.path}`;
    if (!seen.has(k)) { endpoints.push(e); seen.add(k); }
  }
}
const safety = readJson(path.join(__dirname, 'write-safety.json'));
const safetyByKey = new Map(safety.map((s) => [`${s.method} ${s.path}`, s]));

// ── 路径变量替换（固定常量 → 快照可复现） ────────────────────────────────
const PATH_VARS = {
  uuid: '00000000-0000-4000-8000-000000000000',
  chatId: 'qa-probe-nonexistent',
  id: '999999999',
  taskId: 'qa-probe-nonexistent',
  mdStorageId: '999999999',
  name: 'qa-probe-nonexistent.bin',
};
const resolvePath = (p) => {
  // ⚠️ Spring 路径变量可以带正则约束：{uuid:[0-9a-fA-F]{8}-...}
  //    而且注解里常写成常量拼接 —— `@GetMapping("/{uuid:" + UUID_REGEX + "}")`，
  //    源码扫描只能拿到字面量部分 `/{uuid:`。两种形态都要归一成 `{name}`，
  //    否则会把 `{uuid:` 原样发出去，拿到一个假的 404 "No static resource"。
  //    这类约束变量总是出现在路径末尾，所以直接吃掉到串尾。
  const normalized = p.replace(/\{(\w+):.*$/, '{$1}');
  return normalized.replace(/\{(\w+)\}/g, (_m, k) => PATH_VARS[k] ?? `qa-probe-${k}`);
};

// ── 特殊处理清单 ────────────────────────────────────────────────────────
// ⚠️ 一律按 `Controller.handler` 键，**不按路径**。
//    路径统一（T04~T10）会把 /v13/** /v2/ai/** 等改成 /v1/**，按路径键的话这些
//    特殊端点会全部退化成默认探测 —— SSE 端点会挂住、真发 LLM 调用的会开始计费。
//    handler 名在路径重构里是不变的，所以按它键才稳。
//    （be-chat-core 的 T09 已经把 /ai/generate → /v1/chat-models/generate 等 7 个搬走了。）

// produces = MediaType.TEXT_EVENT_STREAM_VALUE 的 handler
const SSE_HANDLERS = new Set([
  'ChatController.generateStream',
  'ChatClientController.generateStream',
  'McpChatClientController.generateStream',
  'PromptController.generateStream',
  'ManualMemoryController.generateStream',
  'PromptTemplateController.generateStream',
  'MultimodalController.generateStream',        // GET 版；POST 版 uploadAndGenerateStream 走 multipart 探测
  'Text2VideoController.text2videoStream',
  'ChatCompletionController.completion',
  'CustomerChatController.chat',
]);

// 无 body 参数 → 没有任何办法在进入 handler 之前把它挡住 → 必须跳过
const DENY_HANDLERS = new Map([
  ['AdminController.migrateFromFiles', '无 body 参数，无法在进入 handler 前拦截；会真的执行 ChatMemoryMigration'],
  ['NotificationController.markAllRead', '无 body 参数，无法在进入 handler 前拦截；会把全部通知标记为已读'],
  ['AdminController.clearAll', '无 body 参数，无法在进入 handler 前拦截；会清空全部会话'],
]);

// 所有入参都有 defaultValue 的 LLM GET handler：没有安全的「进 handler 前」拦截手段。
// 用独立 chatId / 极短 prompt 真发一次 —— 这是唯一能拿到真实基线的办法，且记忆写入被隔离。
const LIVE_LLM_HANDLERS = new Map([
  ['ChatController.generate', 'message=ping'],
  ['ChatClientController.generate', 'chatId=qa-probe-baseline&message=ping'],
  ['McpChatClientController.generate', 'chatId=qa-probe-baseline&message=ping'],
  ['StructuredOutputController.actorFilms', 'name=qa'],
  ['StructuredOutputController.languageInfo', 'lang=qa'],
  ['StructuredOutputController.cityList', 'country=qa'],
  ['StructuredOutputController.bookInfo', 'name=qa'],
]);

// 有数值入参的 LLM GET handler：传非法数值 → 参数绑定阶段 400，不进 handler
const BAD_PARAM_HANDLERS = new Map([
  ['PromptController.generate', 'temperature=abc'],
  ['PromptController.prompt', 'temperature=abc'],
  ['MultimodalController.generate', 'temperature=abc'],
]);

// 启发式（按路径动词）误判成「写」的只读 handler —— 逐个核实过语义，这里纠正
const READ_ONLY_HANDLERS = new Set([
  'ToolboxEngineController.ollamaDownloadTaskList', // 只是列下载任务，不触发下载
]);

const MALFORMED = '{"qa_probe":';

function buildProbe(ep) {
  const key = `${ep.method} ${ep.path}`;
  const hk = `${ep.controller}.${ep.handler}`;
  const s = safetyByKey.get(key) || {};
  const resolved = resolvePath(ep.path);
  const base = { method: ep.method, key, resolvedPath: resolved };

  // ── 旧路径条目：原样重放基线当时的探测方式 ──────────────────────────
  // 路径统一后 write-safety.json 里没有旧路径了，安全结论不能重新推，直接沿用基线记录。
  if (ep.probeOverride) {
    const kind = ep.probeOverride;
    if (kind === 'skipped') return { ...base, kind, reason: ep.skipReason || '基线里就是跳过的' };
    if (kind === 'accept-406') return { ...base, kind, headers: { Accept: 'application/json' } };
    if (kind === 'accept-406+malformed') return { ...base, kind, headers: { Accept: 'application/json' }, body: MALFORMED };
    if (kind === 'malformed-body') return { ...base, kind, path: resolved, body: MALFORMED };
    if (kind === 'json-body-on-multipart') return { ...base, kind, path: resolved, body: '{}' };
    if (kind === 'empty-body') return { ...base, kind, path: resolved, body: '{}' };
    if (kind === 'bad-param') return { ...base, kind, path: `${resolved}?${BAD_PARAM_HANDLERS.get(hk) ?? ''}` };
    if (kind === 'live-llm') return { ...base, kind, path: `${resolved}?${LIVE_LLM_HANDLERS.get(hk) ?? ''}`, timeout: 45000 };
    return { ...base, kind: 'no-body', path: resolved };
  }

  if (DENY_HANDLERS.has(hk)) return { ...base, kind: 'skipped', reason: DENY_HANDLERS.get(hk) };

  if (SSE_HANDLERS.has(hk)) {
    // Accept 与 produces 不匹配 → ProducesRequestCondition 在 handler mapping 阶段就 406
    if (ep.method === 'GET') return { ...base, kind: 'accept-406', headers: { Accept: 'application/json' } };
    // POST SSE 再加一层保险：非法 JSON body，即使 406 没生效也会在进 handler 前 400
    return { ...base, kind: 'accept-406+malformed', headers: { Accept: 'application/json' }, body: MALFORMED };
  }
  if (LIVE_LLM_HANDLERS.has(hk)) {
    return { ...base, kind: 'live-llm', path: `${resolved}?${LIVE_LLM_HANDLERS.get(hk)}`, timeout: 45000 };
  }
  if (BAD_PARAM_HANDLERS.has(hk)) {
    return { ...base, kind: 'bad-param', path: `${resolved}?${BAD_PARAM_HANDLERS.get(hk)}` };
  }

  if (ep.method === 'GET' || ep.method === 'DELETE') return { ...base, kind: 'no-body', path: resolved };

  // POST / PUT / PATCH
  const isWrite = !!s.isWrite && !READ_ONLY_HANDLERS.has(hk);
  const safe = !!s.safeWithEmptyBody;
  if (isWrite && !safe) {
    if (s.hasRequestBody) return { ...base, kind: 'malformed-body', path: resolved, body: MALFORMED };
    if ((s.paramTypes || '').includes('MultipartFile')) {
      return { ...base, kind: 'json-body-on-multipart', path: resolved, body: '{}' };
    }
    return { ...base, kind: 'skipped', reason: '写操作且无 body 参数，无法在进入 handler 前拦截' };
  }
  return { ...base, kind: 'empty-body', path: resolved, body: '{}' };
}

// ── 响应分析 ────────────────────────────────────────────────────────────
function typeOf(v) {
  if (v === null) return 'null';
  if (Array.isArray(v)) return 'array';
  return typeof v;
}

function shapeOf(v, depth = 0) {
  if (v === null || v === undefined) return 'null';
  if (Array.isArray(v)) {
    if (v.length === 0) return 'array[]';
    return `array[${shapeOf(v[0], depth + 1)}]`;
  }
  if (typeof v !== 'object') return typeof v;
  if (depth >= 2) return 'object';
  const keys = Object.keys(v).sort();
  if (keys.length === 0) return 'object{}';
  return `object{${keys.map((k) => `${k}:${shapeOf(v[k], depth + 1)}`).join(',')}}`;
}

function analyze(status, contentType, text) {
  const out = {
    status,
    contentType: (contentType || '').split(';')[0].trim() || null,
    bytes: Buffer.byteLength(text || ''),
    envelope: null,
    envelopeKeys: null,
    success: null,
    errorCode: null,
    message: null,
    dataType: null,
    dataShape: null,
    snippet: null,
  };
  if (!text) { out.envelope = 'empty'; return out; }

  let j;
  try { j = JSON.parse(text); } catch {
    out.envelope = 'non-json';
    out.snippet = text.slice(0, 160).replace(/\s+/g, ' ');
    return out;
  }
  if (j === null || typeof j !== 'object' || Array.isArray(j)) {
    out.envelope = 'raw-json';
    out.dataType = typeOf(j);
    out.dataShape = shapeOf(j);
    return out;
  }

  out.envelopeKeys = Object.keys(j).sort().map((k) => `${k}:${typeOf(j[k])}`).join(',');
  const isApp = 'success' in j || ('data' in j && 'errorCode' in j);
  const isSpring = 'timestamp' in j && 'status' in j && 'error' in j && 'path' in j;
  out.envelope = isApp ? 'app' : isSpring ? 'spring-error' : 'raw-object';
  if ('success' in j) out.success = j.success === null ? null : String(j.success);
  if ('errorCode' in j) out.errorCode = j.errorCode === null ? null : String(j.errorCode);
  if ('message' in j) out.message = typeof j.message === 'string' ? j.message.slice(0, 120) : typeOf(j.message);
  if ('data' in j) { out.dataType = typeOf(j.data); out.dataShape = shapeOf(j.data); }
  return out;
}

async function fire(probe, prefix) {
  const url = `${BASE}${prefix}${probe.path ?? probe.resolvedPath}`;
  const headers = { ...(probe.headers || {}) };
  let body;
  if (probe.body !== undefined) { headers['Content-Type'] = 'application/json'; body = probe.body; }

  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), probe.timeout || 20000);
  const t0 = performance.now();
  try {
    const res = await fetch(url, { method: probe.method, headers, body, signal: ac.signal, redirect: 'manual' });
    const text = Buffer.from(await res.arrayBuffer()).toString('utf8');
    const a = analyze(res.status, res.headers.get('content-type'), text);
    a.elapsedMs = Math.round(performance.now() - t0);
    return a;
  } catch (e) {
    return {
      status: null, contentType: null, bytes: 0,
      envelope: 'transport-error', envelopeKeys: null, success: null, errorCode: null,
      message: null, dataType: null, dataShape: null, snippet: null,
      elapsedMs: Math.round(performance.now() - t0),
      error: String(e && e.name === 'AbortError' ? `timeout after ${probe.timeout || 20000}ms` : e && e.message || e),
    };
  } finally {
    clearTimeout(timer);
  }
}

// ── 主流程 ──────────────────────────────────────────────────────────────
const probes = endpoints.map((ep) => ({ ep, probe: buildProbe(ep) }));

// --dry-run：只算探测计划、不发任何请求。用来核对「改了探测键之后，
// 每个端点的探测方式和基线是否一致」——不一致会在 T11b diff 里变成假回归。
const DRY_RUN = argOf('dry-run', '');
if (DRY_RUN) {
  const plan = probes.map(({ ep, probe }) => ({
    method: ep.method, path: ep.path, controller: ep.controller, handler: ep.handler,
    probe: probe.kind, reason: probe.reason ?? null,
  }));
  fs.writeFileSync(DRY_RUN, JSON.stringify(plan, null, 2));
  console.log(`dry-run: ${plan.length} probes planned -> ${DRY_RUN}`);
  process.exit(0);
}

const results = new Array(probes.length);
let done = 0;

async function worker() {
  for (;;) {
    const i = done++;
    if (i >= probes.length) return;
    const { ep, probe } = probes[i];
    const rec = {
      method: ep.method,
      path: ep.path,
      resolvedPath: probe.resolvedPath,
      module: ep.module,
      controller: ep.controller,
      handler: ep.handler,
      probe: probe.kind,
    };
    if (probe.kind === 'skipped') {
      rec.skipped = true;
      rec.skipReason = probe.reason;
    } else {
      rec.result = await fire(probe, '');
      if (WITH_API_PREFIX) {
        const api = await fire(probe, '/api');
        rec.apiPrefix = { status: api.status, envelope: api.envelope, envelopeKeys: api.envelopeKeys };
      }
    }
    results[i] = rec;
  }
}

await Promise.all(Array.from({ length: CONCURRENCY }, worker));

// ── 探测残留清理（探完即清）──────────────────────────────────────────────
// live-llm 探测会真打一次 LLM 并落一条会话；T19 之后这行带归属 → 会出现在探测账号的侧边栏里。
// POST /v1/chats/delete 是「彻底删除」（会话行 + 消息外键级联 + Cassandra 记忆窗口）。
// 它的 DeleteChatReqVO.uuid 只 @NotBlank、不校验 UUID 格式，所以非 UUID 的探测 chatId 也删得掉；
// ⚠️ 反过来 DELETE /v1/chats/{uuid} 走 UUID_REGEX 路径约束，探测 chatId 不是 UUID，用它删不掉。
const PROBE_CHAT_IDS = [...new Set(
  [...LIVE_LLM_HANDLERS.values()]
    .map((q) => (/(?:^|&)chatId=([^&]*)/.exec(q) || [])[1])
    .filter(Boolean),
)];

const probeCleanup = [];
if (KEEP_PROBE_SESSIONS) {
  probeCleanup.push({ skipped: '--keep-probe-sessions' });
} else if (!PROBE_CHAT_IDS.length) {
  probeCleanup.push({ skipped: '本次没有带 chatId 的 live-llm 探测' });
} else {
  for (const chatId of PROBE_CHAT_IDS) {
    const a = await fire(
      { method: 'POST', path: '/v1/chats/delete', body: JSON.stringify({ uuid: chatId }), timeout: 30000 },
      '',
    );
    probeCleanup.push({
      chatId, status: a.status, envelope: a.envelope, errorCode: a.errorCode,
      message: a.message, error: a.error ?? null,
    });
  }
}

const probed = results.filter((r) => !r.skipped);
const snapshot = {
  meta: {
    label: LABEL,
    base: BASE,
    generatedAt: new Date().toISOString(),
    node: process.version,
    total: results.length,
    probed: probed.length,
    skipped: results.length - probed.length,
    transportErrors: probed.filter((r) => r.result.envelope === 'transport-error').length,
    withApiPrefix: WITH_API_PREFIX,
    probeCleanup,
  },
  endpoints: results,
};

fs.writeFileSync(OUT, JSON.stringify(snapshot, null, 2));
console.log(JSON.stringify(snapshot.meta, null, 2));
console.log(`wrote -> ${OUT}`);

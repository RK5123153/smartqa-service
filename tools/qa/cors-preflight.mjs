#!/usr/bin/env node
// 直连各服务端口的 CORS 预检探测。
//
// 为什么必须直连：经网关探到的 200/204 是**网关代答**的预检，服务自己的闸门压根没参与，
// 修没修都看不出来。直连端口才会走服务真实的过滤器链。
//
// 为什么必须是「真预检」：模块级 AuthRequiredInterceptor 的修法是在 preHandle 开头
// `if (CorsUtils.isPreFlightRequest(request)) return true;` —— Spring 的 CorsUtils 要求
// **同时**有 Origin 和 Access-Control-Request-Method 两个头才算预检。缺一个就照常走闸门。
// 所以本脚本每个目标探两次：
//   1) 真预检（三个头齐全）→ 期望 200/204 且带 CORS 响应头（修前是 500）
//   2) 裸 OPTIONS（不带 Origin）→ 期望**仍然被闸门拦**，证明放行是「按预检条件」而不是无脑放行
//
// ⚠️ 探测窗口：必须在服务重启完成、确认跑的是目标 build 之后再跑。
//    重启窗口里的混合画面（部分端口新包、部分旧包）会被误读成结构性结论。
//
// 用法：
//   node cors-preflight.mjs                 # 全部目标
//   node cors-preflight.mjs --json out.json # 附带落 JSON
//   node cors-preflight.mjs --only catalog,media

import fs from 'node:fs';

const argv = process.argv.slice(2);
const argOf = (name, dflt) => {
  const i = argv.indexOf(`--${name}`);
  return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
};
const ONLY = argOf('only', '').split(',').map((s) => s.trim()).filter(Boolean);
const OUT = argOf('json', '');

const ORIGIN = argOf('origin', 'http://localhost:5173');
const ACRH = argOf('acrh', 'authorization,content-type');

// gate: 该服务是否有模块级 AuthRequiredInterceptor（有 = 本轮修了预检放行）
// expectAcao: 该服务是否**配了** CORS。仓库里核过（be-knowledge）：只有 chat 有 CorsConfig
//   （读 app.cors）；catalog / knowledge / worker / media 都没有 CORS 配置，网关和 common 里也没有
//   任何 CORS 代码，yml 里也没有 globalcors。所以「直连 200 但没有 Access-Control-Allow-Origin」
//   在这些服务上是**预期**，不是漏配 —— 判据只要求 200/204，不要求带 ACAO。
//   前端正常链路走 /api → vite 代理 / nginx，同源，本来就不产生跨域。
const TARGETS = [
  { name: 'catalog',           port: 8086, path: '/v1/agents/list',          methods: ['POST'], gate: true,  expectAcao: false },
  { name: 'chat',              port: 8082, path: '/v1/chat/completions',     methods: ['POST'], gate: true,  expectAcao: true },
  { name: 'knowledge-api',     port: 8084, path: '/v1/knowledge-bases/list', methods: ['GET', 'POST'], gate: true, expectAcao: false },
  { name: 'knowledge-worker',  port: 8087, path: '/v1/knowledge-bases/list', methods: ['GET', 'POST'], gate: true, expectAcao: false },
  { name: 'media',             port: 8089, path: '/v1/images/text2img',      methods: ['POST'], gate: true,  expectAcao: false },
  // 对照组：没有模块级闸门，本来就该是 200/204 —— 用来证明「200」不是网关/框架的普遍行为
  { name: 'memory-control',    port: 8085, path: '/v1/organizations/list',   methods: ['POST'], gate: false, expectAcao: false },
];

const CORS_HEADERS = [
  'access-control-allow-origin',
  'access-control-allow-methods',
  'access-control-allow-headers',
  'access-control-allow-credentials',
  'access-control-max-age',
];

async function probe(url, headers) {
  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), 15000);
  try {
    const res = await fetch(url, { method: 'OPTIONS', headers, redirect: 'manual', signal: ac.signal });
    const body = Buffer.from(await res.arrayBuffer()).toString('utf8');
    const cors = {};
    for (const h of CORS_HEADERS) {
      const v = res.headers.get(h);
      if (v !== null) cors[h.replace(/^access-control-/, '')] = v;
    }
    return { status: res.status, cors, hasCorsHeaders: Object.keys(cors).length > 0, bodySnippet: body.slice(0, 200) };
  } catch (e) {
    return {
      status: null, cors: {}, hasCorsHeaders: false, bodySnippet: null,
      error: String(e && e.name === 'AbortError' ? 'timeout after 15000ms' : (e && e.message) || e),
    };
  } finally {
    clearTimeout(timer);
  }
}

const rows = [];
for (const t of TARGETS) {
  if (ONLY.length && !ONLY.includes(t.name)) continue;
  const url = `http://127.0.0.1:${t.port}${t.path}`;
  for (const m of t.methods) {
    const real = await probe(url, {
      Origin: ORIGIN,
      'Access-Control-Request-Method': m,
      'Access-Control-Request-Headers': ACRH,
    });
    // 真预检：200/204 就算修好；只有配了 CORS 的服务（chat）才额外要求带响应头。
    // 对照组（无闸门）只作参考、不作判据 —— 它同样没有 CORS 配置，预检本来就未必 200。
    const realOk = !t.gate
      ? null
      : (real.status === 200 || real.status === 204) && (!t.expectAcao || real.hasCorsHeaders);
    rows.push({
      target: t.name, port: t.port, path: t.path, gate: t.gate, expectAcao: t.expectAcao,
      kind: 'real-preflight', acrm: m,
      status: real.status, hasCorsHeaders: real.hasCorsHeaders, cors: real.cors,
      ok: realOk, error: real.error ?? null, bodySnippet: real.bodySnippet,
    });
  }
  // 裸 OPTIONS：闸门应该照常拦（不是 200/204），对照组没有闸门则不适用
  const bare = await probe(url, {});
  const bareBlocked = !(bare.status === 200 || bare.status === 204);
  rows.push({
    target: t.name, port: t.port, path: t.path, gate: t.gate,
    kind: 'bare-options', acrm: null,
    status: bare.status, hasCorsHeaders: bare.hasCorsHeaders, cors: bare.cors,
    ok: t.gate ? bareBlocked : null,
    note: t.gate ? '期望仍被闸门拦（非 200/204）' : '无闸门，本项不作判据',
    error: bare.error ?? null, bodySnippet: bare.bodySnippet,
  });
}

// ── 输出 ────────────────────────────────────────────────────────────────
const pad = (s, n) => String(s).padEnd(n);
console.log(pad('target', 18) + pad('kind', 16) + pad('acrm', 6) + pad('status', 8) + pad('corsHdr', 9) + 'verdict');
console.log('-'.repeat(78));
for (const r of rows) {
  const verdict = r.ok === null ? 'n/a' : r.ok ? 'OK' : 'FAIL';
  console.log(
    pad(r.target, 18) + pad(r.kind, 16) + pad(r.acrm ?? '-', 6) +
    pad(r.status ?? 'ERR', 8) + pad(r.hasCorsHeaders ? 'yes' : 'no', 9) + verdict +
    (r.error ? `  (${r.error})` : ''),
  );
}

const real = rows.filter((r) => r.kind === 'real-preflight');
const bare = rows.filter((r) => r.kind === 'bare-options' && r.gate);
const failed = rows.filter((r) => r.ok === false);
console.log('');
console.log(`real-preflight: ${real.filter((r) => r.ok).length}/${real.length} OK`);
console.log(`bare-options(gate): ${bare.filter((r) => r.ok).length}/${bare.length} 仍被拦`);
if (failed.length) {
  console.log('');
  console.log('FAIL 明细：');
  for (const r of failed) {
    console.log(`  ${r.target} ${r.kind}${r.acrm ? ' acrm=' + r.acrm : ''} -> status=${r.status} cors=${JSON.stringify(r.cors)}`);
    if (r.bodySnippet) console.log(`     body: ${r.bodySnippet}`);
  }
}

if (OUT) {
  fs.writeFileSync(OUT, JSON.stringify({ origin: ORIGIN, acrh: ACRH, generatedAt: new Date().toISOString(), rows }, null, 2));
  console.log(`\nwrote -> ${OUT}`);
}
process.exit(failed.length ? 1 : 0);

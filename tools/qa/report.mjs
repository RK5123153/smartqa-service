#!/usr/bin/env node
/*
 * report.mjs —— 快照摘要 / 两份快照 diff
 * ──────────────────────────────────────────────────────────────────────────
 *   node report.mjs --summary snapshot-pre-restart.json
 *   node report.mjs --diff snapshot-pre-restart.json snapshot-baseline.json
 *
 * diff 判定口径（T11b / T24 用）：
 *   - 状态码变化
 *   - 信封形状变化（app / spring-error / raw-object / non-json ...）
 *   - 信封键集合与类型变化
 *   - data 的字段类型指纹变化
 *   - success / errorCode 枚举值变化
 *   - /api 前缀变体的状态变化
 * 不比较：字节数、耗时、具体业务数据值（那些天然会变）。
 */
import fs from 'node:fs';

const argv = process.argv.slice(2);
const readJson = (f) => JSON.parse(fs.readFileSync(f, 'utf8').replace(/^﻿/, ''));
const has = (n) => argv.includes(`--${n}`);
const argOf = (n, d) => { const i = argv.indexOf(`--${n}`); return i >= 0 && argv[i + 1] ? argv[i + 1] : d; };

const FIELDS = ['status', 'envelope', 'envelopeKeys', 'success', 'errorCode', 'dataType', 'dataShape'];

function summarize(snap) {
  const eps = snap.endpoints;
  const probed = eps.filter((e) => !e.skipped);
  const tally = (fn) => {
    const m = new Map();
    for (const e of probed) { const k = String(fn(e)); m.set(k, (m.get(k) || 0) + 1); }
    return [...m.entries()].sort((a, b) => b[1] - a[1]);
  };
  const apiMismatch = probed.filter((e) => e.apiPrefix && e.apiPrefix.status !== e.result.status);

  console.log(`\n=== ${snap.meta.label} ===`);
  console.log(`generatedAt=${snap.meta.generatedAt}  base=${snap.meta.base}`);
  console.log(`total=${snap.meta.total} probed=${snap.meta.probed} skipped=${snap.meta.skipped} transportErrors=${snap.meta.transportErrors}`);
  console.log('\n-- status --');
  for (const [k, v] of tally((e) => e.result.status)) console.log(`  ${String(k).padEnd(6)} ${v}`);
  console.log('\n-- envelope --');
  for (const [k, v] of tally((e) => e.result.envelope)) console.log(`  ${k.padEnd(18)} ${v}`);
  console.log('\n-- probe kind --');
  for (const [k, v] of tally((e) => e.probe)) console.log(`  ${k.padEnd(24)} ${v}`);
  console.log('\n-- skipped --');
  for (const e of eps.filter((x) => x.skipped)) console.log(`  ${e.method} ${e.path}\n      ${e.skipReason}`);
  console.log(`\n-- /api 前缀与无前缀状态不一致 (${apiMismatch.length}) --`);
  for (const e of apiMismatch) {
    console.log(`  ${e.method} ${e.path}  noPrefix=${e.result.status}  /api=${e.apiPrefix.status}`);
  }
  console.log('\n-- 5xx (需人工看) --');
  for (const e of probed.filter((x) => x.result.status >= 500)) {
    console.log(`  ${e.method} ${e.path} -> ${e.result.status}  probe=${e.probe}  ${e.result.message || e.result.error || ''}`);
  }
}

function diff(a, b) {
  const key = (e) => `${e.method} ${e.path}`;
  const ma = new Map(a.endpoints.map((e) => [key(e), e]));
  const mb = new Map(b.endpoints.map((e) => [key(e), e]));
  const rows = [];
  let same = 0;

  const onlyA = [...ma.keys()].filter((k) => !mb.has(k));
  const onlyB = [...mb.keys()].filter((k) => !ma.has(k));

  for (const [k, ea] of ma) {
    const eb = mb.get(k);
    if (!eb) continue;
    if (ea.skipped && eb.skipped) { same++; continue; }
    if (ea.skipped !== eb.skipped) {
      rows.push({ k, kind: 'skip-changed', detail: `A.skipped=${!!ea.skipped} B.skipped=${!!eb.skipped}` });
      continue;
    }
    const changes = [];
    for (const f of FIELDS) {
      const va = ea.result[f], vb = eb.result[f];
      if (JSON.stringify(va) !== JSON.stringify(vb)) changes.push(`${f}: ${JSON.stringify(va)} -> ${JSON.stringify(vb)}`);
    }
    if (ea.apiPrefix || eb.apiPrefix) {
      const sa = ea.apiPrefix?.status ?? null, sb = eb.apiPrefix?.status ?? null;
      if (sa !== sb) changes.push(`apiPrefix.status: ${sa} -> ${sb}`);
    }
    // live-llm 探针真发 LLM 调用，天然不稳定（超时 / 限流 / 500 都出现过），
    // 单独归类，避免把噪声当成路径重构引入的回归。
    const flaky = ea.probe === 'live-llm' || eb.probe === 'live-llm';
    if (changes.length) rows.push({ k, kind: flaky ? 'flaky' : 'changed', detail: changes.join('\n        ') });
    else same++;
  }

  console.log(`\n=== DIFF ===`);
  console.log(`A = ${a.meta.label}  (${a.meta.generatedAt})`);
  console.log(`B = ${b.meta.label}  (${b.meta.generatedAt})`);
  const nChanged = rows.filter((r) => r.kind === 'changed').length;
  const nFlaky = rows.filter((r) => r.kind === 'flaky').length;
  console.log(`\nunchanged=${same}  changed=${nChanged}  flaky(live-llm)=${nFlaky}  onlyInA=${onlyA.length}  onlyInB=${onlyB.length}`);

  if (onlyA.length) { console.log('\n-- 只在 A（端点消失）--'); for (const k of onlyA) console.log(`  ${k}`); }
  if (onlyB.length) { console.log('\n-- 只在 B（新增端点）--'); for (const k of onlyB) console.log(`  ${k}`); }

  const changed = rows.filter((r) => r.kind === 'changed');
  if (changed.length) {
    console.log(`\n-- 真实变化明细 (${changed.length}) --`);
    for (const r of changed) console.log(`  ${r.k}\n        ${r.detail}`);
  }
  const flakyRows = rows.filter((r) => r.kind === 'flaky');
  if (flakyRows.length) {
    console.log(`\n-- live-llm 探针波动（已知不稳定，不算回归）(${flakyRows.length}) --`);
    for (const r of flakyRows) console.log(`  ${r.k}`);
  }
  const skipChanged = rows.filter((r) => r.kind === 'skip-changed');
  if (skipChanged.length) {
    console.log(`\n-- 跳过状态变化 (${skipChanged.length}) --`);
    for (const r of skipChanged) console.log(`  ${r.k}  ${r.detail}`);
  }
  return { same, changed: nChanged, flaky: nFlaky, onlyA: onlyA.length, onlyB: onlyB.length };
}

if (has('summary')) {
  summarize(readJson(argOf('summary')));
} else if (has('diff')) {
  const i = argv.indexOf('--diff');
  diff(readJson(argv[i + 1]), readJson(argv[i + 2]));
} else {
  console.log('usage: --summary <snap.json> | --diff <A.json> <B.json>');
}

#!/usr/bin/env node
/* show.mjs —— 按路径片段打印快照里的若干条目（排查用） */
import fs from 'node:fs';
const [snapFile, ...needles] = process.argv.slice(2);
const snap = JSON.parse(fs.readFileSync(snapFile, 'utf8').replace(/^﻿/, ''));
for (const n of needles) {
  for (const e of snap.endpoints.filter((x) => `${x.method} ${x.path}`.includes(n))) {
    console.log(`\n${e.method} ${e.path}  [${e.probe}]`);
    if (e.skipped) { console.log(`  SKIPPED: ${e.skipReason}`); continue; }
    console.log(`  status=${e.result.status} ct=${e.result.contentType} envelope=${e.result.envelope}`);
    console.log(`  keys=${e.result.envelopeKeys}`);
    console.log(`  success=${e.result.success} errorCode=${e.result.errorCode} message=${e.result.message}`);
    console.log(`  dataType=${e.result.dataType}`);
    console.log(`  dataShape=${e.result.dataShape}`);
    if (e.result.snippet) console.log(`  snippet=${e.result.snippet}`);
    if (e.apiPrefix) console.log(`  /api -> ${e.apiPrefix.status} ${e.apiPrefix.envelope}`);
  }
}

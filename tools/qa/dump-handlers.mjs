#!/usr/bin/env node
/* dump-handlers.mjs —— 打印若干路径的 Controller.handler（给 probe 映射改键用） */
import fs from 'node:fs';
const file = process.argv[2];
const want = process.argv.slice(3);
const raw = fs.readFileSync(file, 'utf8');
const data = JSON.parse(raw.charCodeAt(0) === 0xfeff ? raw.slice(1) : raw);
for (const e of data) {
  if (want.length === 0 || want.includes(e.path)) {
    console.log(`${e.method} ${e.path}  ->  ${e.controller}.${e.handler}`);
  }
}

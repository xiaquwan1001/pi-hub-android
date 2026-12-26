#!/usr/bin/env node
/**
 * 跨端行为夹具生成器（A8）：真源 `docs/archive/cross-platform/fixtures/intents/*.json`
 * → 安卓 JVM 单测 classpath 资源 `app/src/test/resources/intents-fixtures.json`。
 *
 * 为什么要有：`ParityFixtureTest.kt` 只能从 classpath 读资源（不在单测里跨仓读盘），
 * 真源却住在套件根 `docs/archive/`。本脚本是唯一分发通道：`--check` 逐字节比对，
 * 真源改了没重生成、或有人手改安卓侧「副本」都会红。
 *
 * 口径：
 *   - 真源每个文件是一个 JSON 数组，条目字段 `{id, input, expected}`，可选 `sides`（默认 `["web","android"]`）；
 *     `sides` 只含单端 = 该端独有纯函数的夹具（仅该端 runner 执行，另一端显式 skip）。
 *   - 输出按文件名排序、文件内保持原顺序，字段顺序固定，2 空格缩进 + 末尾换行 ⇒ 重复生成逐字节相同。
 *   - `id` 全局唯一；缺 `id`/`input`/`expected` 或 `sides` 非 `web|android` 子集一律 FAIL。
 *
 * 用法：node scripts/gen-intent-fixtures.mjs --write|--check [--root <suite 根>]
 * 退出码：0=写出/一致 · 1=漂移/坏夹具 · 2=用法错误
 */
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const HERE = path.dirname(fileURLToPath(import.meta.url));
const DEFAULT_ROOT = path.resolve(HERE, "../..");
const SOURCE_REL = "docs/archive/cross-platform/fixtures/intents";
const OUTPUT_REL = "pi-hub-android/app/src/test/resources/intents-fixtures.json";
const SIDES = new Set(["web", "android"]);

export const SOURCE_DIR_REL = SOURCE_REL;
export const OUTPUT_FILE_REL = OUTPUT_REL;

/** 真源目录（套件根下）。 */
export function sourceDir(root = DEFAULT_ROOT) {
  return path.join(root, SOURCE_REL);
}

/** 安卓资源落点（套件根下）。 */
export function outputFile(root = DEFAULT_ROOT) {
  return path.join(root, OUTPUT_REL);
}

/** 读真源 → `{ entries, errors }`；entries 已归一化（含 domain/sides），顺序确定。 */
export function readIntentFixtures(root = DEFAULT_ROOT) {
  const dir = sourceDir(root);
  const errors = [];
  if (!fs.existsSync(dir)) {
    return { entries: [], errors: [`缺夹具真源目录 ${dir}`] };
  }
  const files = fs.readdirSync(dir).filter((f) => f.endsWith(".json")).sort();
  if (!files.length) return { entries: [], errors: [`夹具真源目录为空 ${dir}`] };
  const entries = [];
  const seen = new Set();
  for (const file of files) {
    const domain = file.slice(0, -".json".length);
    let rows;
    try {
      rows = JSON.parse(fs.readFileSync(path.join(dir, file), "utf8"));
    } catch (err) {
      errors.push(`${file}: 不是合法 JSON（${err.message}）`);
      continue;
    }
    if (!Array.isArray(rows)) {
      errors.push(`${file}: 顶层必须是数组`);
      continue;
    }
    for (const [i, row] of rows.entries()) {
      const where = `${file}[${i}]`;
      if (!row || typeof row !== "object" || Array.isArray(row)) {
        errors.push(`${where}: 条目必须是对象`);
        continue;
      }
      if (typeof row.id !== "string" || !row.id) {
        errors.push(`${where}: 缺 id`);
        continue;
      }
      if (!("input" in row)) errors.push(`${where} (${row.id}): 缺 input`);
      if (!("expected" in row)) errors.push(`${where} (${row.id}): 缺 expected`);
      if (seen.has(row.id)) errors.push(`${where}: id 重复 ${row.id}`);
      seen.add(row.id);
      let sides = ["web", "android"];
      if (row.sides !== undefined) {
        if (!Array.isArray(row.sides) || !row.sides.length || row.sides.some((s) => !SIDES.has(s))) {
          errors.push(`${where} (${row.id}): sides 必须是 web|android 的非空数组`);
        } else {
          sides = [...new Set(row.sides)].sort((a, b) => SIDES_ORDER.indexOf(a) - SIDES_ORDER.indexOf(b));
        }
      }
      entries.push({ id: row.id, domain, sides, input: row.input, expected: row.expected });
    }
  }
  return { entries, errors };
}

const SIDES_ORDER = ["web", "android"];

/** 由真源确定性生成安卓资源文本（字节稳定）。 */
export function buildIntentFixturesText(root = DEFAULT_ROOT) {
  const { entries, errors } = readIntentFixtures(root);
  if (errors.length) {
    const err = new Error(`夹具真源非法：\n  - ${errors.join("\n  - ")}`);
    err.fixtureErrors = errors;
    throw err;
  }
  const normalized = {
    source: SOURCE_REL,
    fixtures: entries.map((e) => ({
      id: e.id,
      domain: e.domain,
      sides: e.sides,
      input: e.input,
      expected: e.expected,
    })),
  };
  return `${JSON.stringify(normalized, null, 2)}\n`;
}

function main() {
  const argv = process.argv.slice(2);
  const opt = (name, dflt) => {
    const i = argv.indexOf(name);
    return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
  };
  const mode = argv.includes("--write") ? "write" : argv.includes("--check") ? "check" : null;
  if (!mode) {
    console.error("用法：node scripts/gen-intent-fixtures.mjs --write|--check [--root <suite 根>]");
    process.exit(2);
  }
  const root = path.resolve(opt("--root", DEFAULT_ROOT));
  let text;
  try {
    text = buildIntentFixturesText(root);
  } catch (err) {
    console.error(`[gen-intent-fixtures] FAIL ${err.message}`);
    process.exit(1);
  }
  const out = outputFile(root);
  if (mode === "write") {
    fs.mkdirSync(path.dirname(out), { recursive: true });
    fs.writeFileSync(out, text);
    const n = JSON.parse(text).fixtures.length;
    console.log(`[gen-intent-fixtures] WROTE ${out}（fixtures=${n}）`);
    process.exit(0);
  }
  if (!fs.existsSync(out)) {
    console.error(`[gen-intent-fixtures] FAIL 缺安卓资源 ${out}（跑 --write 生成）`);
    process.exit(1);
  }
  const actual = fs.readFileSync(out, "utf8");
  if (actual !== text) {
    const n = JSON.parse(text).fixtures.length;
    console.error(`[gen-intent-fixtures] FAIL 安卓资源与真源不一致（${out}；真源 fixtures=${n}，跑 --write 同步，别手改产物）`);
    process.exit(1);
  }
  const n = JSON.parse(text).fixtures.length;
  console.log(`[gen-intent-fixtures] OK 安卓资源与真源逐字节一致（fixtures=${n}）`);
  process.exit(0);
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) main();

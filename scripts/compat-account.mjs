#!/usr/bin/env node
/**
 * A4 批次4 分账生成器（只读）：逐 endpoint ID 列旧 `app/Api.kt` 调用 → C `legacy-compat/Api.kt` 调用、
 * 参数键、对应 WebView（packages/web）实际入口；另列事件/错误分支的旧→C 映射与 Web 出现位置。
 *
 * 用法：node scripts/compat-account.mjs [--root <suite 根>] [--out <md 路径>]
 *   默认把 Markdown 打到 stdout；`--out` 写入文件（用于生成 docs/A4-LEGACY-COMPAT-ACCOUNT.md）。
 * 退出码：0 生成成功 / 1 输入缺失 / 2 用法错。
 */
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const REPO = path.resolve(path.dirname(SELF), "..");
const argv = process.argv.slice(2);
const opt = (name, dflt) => {
  const i = argv.indexOf(name);
  return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
};
const root = path.resolve(opt("--root", path.resolve(REPO, "..")));
const outFile = opt("--out", null);
const contractFile = path.join(root, "pi-hub-server/packages/protocol/endpoints.json");
const oldDir = path.join(root, "pi-hub-android/app/src/main/java/dev/pi/hub");
const cDir = path.join(root, "pi-hub-android/legacy-compat/src/main/java/dev/pi/hub");
const webDir = path.join(root, "pi-hub-server/packages/web");
if (!fs.existsSync(contractFile)) {
  console.error(`缺契约 ${contractFile}`);
  process.exit(1);
}
const contract = JSON.parse(fs.readFileSync(contractFile, "utf8"));
const endpoints = contract.endpoints ?? [];

const read = (dir, file) => fs.readFileSync(path.join(dir, file), "utf8");
const lineOf = (text, index) => text.slice(0, index).split("\n").length;
const escapeRe = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

/** 向上找最近的函数名（Kotlin `fun x(` / private suspend 等）。 */
function kotlinFnAt(text, index) {
  const before = text.slice(0, index).split("\n");
  for (let i = before.length - 1; i >= 0; i--) {
    const m = before[i].match(/(?:^|\s)fun\s+([A-Za-z0-9_]+)\s*\(/);
    if (m) return m[1];
  }
  return "?";
}
function jsFnAt(text, index) {
  const before = text.slice(0, index).split("\n");
  for (let i = before.length - 1; i >= 0; i--) {
    const m = before[i].match(/(?:export\s+)?(?:async\s+)?function\s+([A-Za-z0-9_$]+)\s*\(/);
    if (m) return m[1];
    const a = before[i].match(/(?:export\s+)?const\s+([A-Za-z0-9_$]+)\s*=\s*(?:async\s*)?\(/);
    if (a) return a[1];
  }
  return "?";
}

/** 端点模板（`:id` → 任意段）构造源码字面量正则。 */
function endpointPathRegex(ep) {
  const parts = ep.path.split("/");
  const body = parts.map((seg) => (seg.startsWith(":") ? "[^\"'`\\s/]+" : escapeRe(seg))).join("/");
  return new RegExp(body + "(?![/A-Za-z0-9_%-])", "g");
}

function occurrences(text, ep) {
  const found = [];
  const push = (index, kind, lineText) => {
    if (index < 0) return;
    const line = lineOf(text, index);
    found.push({ line, kind, fn: kotlinFnAt(text, index), text: lineText.trim() });
  };
  const idRe = new RegExp(`ProtocolPaths\\.path\\(\\s*"${escapeRe(ep.id)}"`, "g");
  for (const m of text.matchAll(idRe)) {
    const lineStart = text.lastIndexOf("\n", m.index) + 1;
    const lineEnd = text.indexOf("\n", m.index);
    push(m.index, "id", text.slice(lineStart, lineEnd < 0 ? text.length : lineEnd));
  }
  if (!found.length) {
    const pathRe = endpointPathRegex(ep);
    for (const m of text.matchAll(pathRe)) {
      const lineStart = text.lastIndexOf("\n", m.index) + 1;
      const lineEnd = text.indexOf("\n", m.index);
      const lineText = text.slice(lineStart, lineEnd < 0 ? text.length : lineEnd);
      push(m.index, "path", lineText);
    }
  }
  const seen = new Set();
  return found.filter((x) => {
    const k = `${x.line}|${x.fn}|${x.kind}`;
    if (seen.has(k)) return false;
    seen.add(k);
    return true;
  });
}

function webOccurrences(files, ep) {
  const out = [];
  const idRe = new RegExp(`\\bendpointPath\\(\\s*["'\`]${escapeRe(ep.id)}["'\`]`, "g");
  const pathRe = endpointPathRegex(ep);
  for (const { file, text } of files) {
    const seenLines = new Set();
    const take = (m) => {
      const line = lineOf(text, m.index);
      if (seenLines.has(line)) return;
      seenLines.add(line);
      out.push({ file, line, fn: jsFnAt(text, m.index), kind: "call" });
    };
    for (const m of text.matchAll(idRe)) take(m);
    for (const m of text.matchAll(pathRe)) take(m);
  }
  return out;
}

/** 从一个函数体内抽请求参数键（`.put("k"` / 查询参数 / `add("k="`）。 */
function sourceParamKeys(text, loc) {
  if (!loc) return [];
  const lines = text.split("\n");
  const startLine = Math.max(0, loc.line - 1);
  const fn = loc.fn;
  let start = startLine;
  while (start > 0 && !new RegExp(`(?:^|\\s)fun\\s+${escapeRe(fn)}\\s*\\(`).test(lines[start])) start--;
  let end = startLine + 1;
  while (end < lines.length && !/^\s{0,4}(?:private\s+|internal\s+|suspend\s+|override\s+|@\w+)*fun\s+[A-Za-z0-9_]+\s*\(/.test(lines[end])) end++;
  const body = lines.slice(start, Math.min(end, lines.length)).join("\n");
  const keys = new Set();
  for (const m of body.matchAll(/\.(?:put|opt\w*|get)\w*\(\s*"([A-Za-z_][A-Za-z0-9_]*)"/g)) keys.add(m[1]);
  for (const m of body.matchAll(/\badd\(\s*"([A-Za-z_][A-Za-z0-9_]*)=/g)) keys.add(m[1]);
  for (const m of body.matchAll(/\boptString\(\s*"([A-Za-z_][A-Za-z0-9_]*)"/g)) keys.add(m[1]);
  return [...keys];
}

function contractRequestFields(ep) {
  const out = [];
  const walk = (fields) => {
    for (const f of fields ?? []) {
      if (f?.name) out.push(f.name);
      if (Array.isArray(f?.fields)) walk(f.fields);
      if (Array.isArray(f?.items?.fields)) walk(f.items.fields);
    }
  };
  walk(ep.request?.fields);
  return [...new Set(out)];
}

const oldApi = read(oldDir, "Api.kt");
const cApi = read(cDir, "Api.kt");
const apiIdentical = oldApi === cApi;
const webFiles = fs.existsSync(webDir)
  ? fs.readdirSync(webDir)
      .filter((f) => f.endsWith(".js") && f !== "sw.js" && f !== "protocol.generated.js")
      .sort()
      .map((f) => ({ file: f, text: fs.readFileSync(path.join(webDir, f), "utf8") }))
  : [];

const rows = [];
for (const ep of endpoints) {
  const oldLocs = occurrences(oldApi, ep);
  const cLocs = occurrences(cApi, ep);
  const webLocs = webOccurrences(webFiles, ep);
  const srcKeys = cLocs.length ? sourceParamKeys(cApi, cLocs[0]) : [];
  const contractKeys = contractRequestFields(ep);
  const keys = [...new Set([...srcKeys, ...contractKeys])];
  rows.push({ ep, oldLocs, cLocs, webLocs, keys });
}

const fmtLocs = (locs) =>
  locs.length ? locs.map((x) => `Api.kt:${x.line} \`${x.fn}\`${x.kind === "path" ? " (literal)" : ""}`).join("; ") : "—";
const fmtWeb = (locs) =>
  locs.length ? locs.map((x) => `${x.file}:${x.line} \`${x.fn}\``).join("; ") : "—";

function parseConsts() {
  const text = read(cDir, "ProtocolConst.kt");
  const out = { EVENT: new Map(), ERROR: new Map() };
  for (const m of text.matchAll(/const val ((?:EVENT|ERROR)_[A-Z0-9_]+)\s*=\s*"([a-z_]+)"/g)) {
    const kind = m[1].startsWith("EVENT_") ? "EVENT" : "ERROR";
    out[kind].set(m[2], m[1]);
  }
  return out;
}
const consts = parseConsts();
const oldVm = read(oldDir, "ViewModel.kt");
const cVm = read(cDir, "ViewModel.kt");
function vmBranches(text, constName) {
  const out = [];
  const re = new RegExp(`ProtocolConst\\.${escapeRe(constName)}\\b`, "g");
  for (const m of text.matchAll(re)) {
    out.push({ line: lineOf(text, m.index), fn: kotlinFnAt(text, m.index) });
  }
  return out;
}
function webEventRefs(files, token) {
  const out = [];
  const re = new RegExp(`["'\`]${escapeRe(token)}["'\`]`, "g");
  for (const { file, text } of files) {
    const n = (text.match(re) ?? []).length;
    if (n) out.push({ file, count: n });
  }
  return out;
}
const eventRows = [];
for (const ev of contract.events ?? []) {
  const constName = consts.EVENT.get(ev.type);
  const oldB = constName ? vmBranches(oldVm, constName) : [];
  const cB = constName ? vmBranches(cVm, constName) : [];
  eventRows.push({
    type: ev.type,
    scope: ev.scope ?? "",
    clients: (ev.clients ?? []).join(","),
    constName: constName ?? "—",
    oldB,
    cB,
    web: webEventRefs(webFiles, ev.type),
  });
}
const errorRows = [];
for (const er of contract.errors ?? []) {
  const constName = consts.ERROR.get(er.code);
  const oldB = constName ? vmBranches(oldVm, constName) : [];
  const cB = constName ? vmBranches(cVm, constName) : [];
  errorRows.push({
    code: er.code,
    http: er.http ?? "",
    constName: constName ?? "—",
    oldB,
    cB,
    web: webEventRefs(webFiles, er.code),
  });
}

const fmtBranch = (arr) => (arr.length ? arr.map((b) => `ViewModel.kt:${b.line} \`${b.fn}\``).join("; ") : "—");
const fmtWebRefs = (arr) => (arr.length ? arr.map((x) => `${x.file}×${x.count}`).join(", ") : "—");

const lines = [];
lines.push("# A4 批次4 分账对照（旧 app → C legacy-compat → WebView）");
lines.push("");
lines.push("> 由 `pi-hub-android/scripts/compat-account.mjs` 只读生成；真源：`pi-hub-server/packages/protocol/endpoints.json`。");
lines.push(
  `> 旧 \`app/Api.kt\` 与 C \`legacy-compat/Api.kt\` 逐字节一致：**${apiIdentical ? "是" : "否"}**` +
    "（旧文件：`app/src/main/java/dev/pi/hub/Api.kt`，C 文件：`legacy-compat/src/main/java/dev/pi/hub/Api.kt`）。",
);
lines.push("");
lines.push(
  `- 契约端点 ${rows.length} 条；Web 消费 ${rows.filter((r) => r.webLocs.length).length} 条；` +
    `C/旧 Api 消费 ${rows.filter((r) => r.cLocs.length).length} 条；` +
    `仅 Web ${rows.filter((r) => r.webLocs.length && !r.cLocs.length).length} 条；` +
    `仅旧/C ${rows.filter((r) => !r.webLocs.length && r.cLocs.length).length} 条。`,
);
lines.push("- 参数键 = 源码附近 `.put/opt/add` 键 ∪ 契约 `request.fields` 名；事件/错误分支 = `ViewModel.kt` 中 `ProtocolConst.*` 分支出现位置（旧/C 同源同字节）。");
lines.push("");
lines.push("## 逐端点 ID");
lines.push("");
lines.push("| ID | 方法/路径 | clients | 旧 app 调用 | C 调用 | 参数键 | WebView 实际入口（web） |");
lines.push("|---|---|---|---|---|---|---|");
for (const r of rows) {
  const e = r.ep;
  lines.push(
    `| \`${e.id}\` | ${e.method} \`${e.path}\` | ${(e.clients ?? []).join(",") || "—"} | ${fmtLocs(r.oldLocs)} | ${fmtLocs(r.cLocs)} | ${r.keys.join(", ") || "—"} | ${fmtWeb(r.webLocs)} |`,
  );
}
lines.push("");
lines.push("## 事件分支（ViewModel 旧 → C）");
lines.push("");
lines.push("| 事件 | scope | clients | 常量 | 旧 app ViewModel | C ViewModel | Web 引用 |");
lines.push("|---|---|---|---|---|---|---|");
for (const r of eventRows) {
  lines.push(
    `| \`${r.type}\` | ${r.scope} | ${r.clients || "—"} | \`${r.constName}\` | ${fmtBranch(r.oldB)} | ${fmtBranch(r.cB)} | ${fmtWebRefs(r.web)} |`,
  );
}
lines.push("");
lines.push("## 错误码分支（ViewModel 旧 → C）");
lines.push("");
lines.push("| 错误码 | HTTP | 常量 | 旧 app ViewModel | C ViewModel | Web 引用 |");
lines.push("|---|---|---|---|---|---|");
for (const r of errorRows) {
  lines.push(
    `| \`${r.code}\` | ${r.http} | \`${r.constName}\` | ${fmtBranch(r.oldB)} | ${fmtBranch(r.cB)} | ${fmtWebRefs(r.web)} |`,
  );
}
const out = `${lines.join("\n")}\n`;
if (outFile) {
  fs.mkdirSync(path.dirname(path.resolve(outFile)), { recursive: true });
  fs.writeFileSync(path.resolve(outFile), out);
  console.log(`[compat-account] wrote ${path.resolve(outFile)} (${rows.length} endpoints, ${eventRows.length} events, ${errorRows.length} errors)`);
} else {
  process.stdout.write(out);
}

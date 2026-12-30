#!/usr/bin/env node
/**
 * A4 批次4 平行 API 扫描入口（C=legacy-compat）。
 *
 * 为什么独立：`docs/archive/cross-platform/api-parity.mjs` 由 XAPI lane 独占（本批不改它及其自测）。
 * 本脚本给 C 提供等价的只读 API 扫描：真源为仓内 `pi-hub-server/packages/protocol/endpoints.json`
 * （不回退旧协议仓/node_modules），抽取 Web（`packages/web/*.js`）与 C（`legacy-compat/.../*.kt`）的
 * 路径字面量与 `endpointPath(id)` / `ProtocolPaths.path(id)` 消费，按端点 path 归一化（参数段 `*`）对照。
 *
 * 判据：
 *   - C / Web 调用契约未声明的路径 ⇒ FAIL；
 *   - 引用契约未声明的 endpoint id ⇒ FAIL；
 *   - 契约有而两端都不消费 ⇒ WARN（管理面/CLI 正常）；
 *   - 缺内嵌契约 ⇒ FAIL（1），不回退旧仓；
 *   - 缺 C 源码目录/Api.kt ⇒ 77（缺客户端不是 PASS）。
 *
 * 用法：node scripts/api-scan-compat.mjs [--root <suite 根>] [--json] [--selftest]
 * 退出码：0 无 FAIL / 1 有 FAIL / 77 缺 C 客户端 / 2 用法错。
 */
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const REPO = path.resolve(path.dirname(SELF), "..");
const argv = process.argv.slice(2);
const flag = (name) => argv.includes(name);
const opt = (name, dflt) => {
  const i = argv.indexOf(name);
  return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
};

const norm = (raw) => {
  let p = String(raw).trim();
  p = p.split("?")[0].split("#")[0];
  p = p.replace(/\[[^\]]*\]/g, "");
  p = p.replace(/:\w+/g, "*").replace(/\$\{[^}]*\}/g, "*").replace(/\$[A-Za-z][A-Za-z0-9]*/g, "*");
  p = p.replace(/\/{2,}/g, "/").replace(/\/+$/, "");
  return p || "/";
};

function extractConsumerPaths(text) {
  const flat = text.replace(/\$\{[^}]*\}/g, "*");
  const out = new Set();
  for (const m of flat.matchAll(/\/v1\/[A-Za-z0-9_/$.:%()\-*]*/g)) {
    let p = m[0].split("?")[0].split("#")[0];
    p = p.replace(/\$[A-Za-z][A-Za-z0-9]*/g, "*");
    p = p.replace(/:\w+/g, "*");
    p = p.replace(/(?:\.[A-Za-z_][A-Za-z0-9_]*)+$/g, "");
    p = p.replace(/[.,)`"'\]]+$/g, "");
    if (!p.startsWith("/v1/")) continue;
    p = p.replace(/\/{2,}/g, "/").replace(/\/+$/, "");
    if (p === "/v1" || p === "/v1/") continue;
    out.add(p);
  }
  return [...out];
}

function extractEndpointIds(text, idMap, label) {
  const paths = new Set();
  const unknown = [];
  const take = (id) => {
    if (idMap.has(id)) paths.add(idMap.get(id));
    else unknown.push(`${label}:${id}`);
  };
  for (const m of text.matchAll(/\bendpointPath\(\s*["'`]([A-Za-z0-9][A-Za-z0-9_-]*)["'`]/g)) take(m[1]);
  for (const m of text.matchAll(/\bProtocolPaths\.path\(\s*"([A-Za-z0-9][A-Za-z0-9_-]*)"/g)) take(m[1]);
  return { paths: [...paths], unknown };
}

const segs = (p) => p.split("/").filter(Boolean);
function matches(a, b) {
  const A = segs(a);
  const B = segs(b);
  const n = Math.min(A.length, B.length);
  for (let i = 0; i < n; i++) {
    if (A[i] !== "*" && B[i] !== "*" && A[i] !== B[i]) return false;
  }
  const rest = A.length > B.length ? A.slice(n) : B.slice(n);
  return rest.every((x) => x === "*");
}

function analyze({ root }) {
  const contractFile = path.join(root, "pi-hub-server/packages/protocol/endpoints.json");
  const fails = [];
  const warns = [];
  if (!fs.existsSync(contractFile)) {
    return { code: 1, fails: [`缺内嵌契约 ${contractFile}（不得回退旧协议仓/node_modules）`], warns, info: null };
  }
  let contract;
  try {
    contract = JSON.parse(fs.readFileSync(contractFile, "utf8"));
  } catch (err) {
    return { code: 1, fails: [`内嵌契约不是合法 JSON：${err.message}`], warns, info: null };
  }
  const endpoints = contract.endpoints ?? [];
  /** Api.kt 用 `/v1/admin` 作拼接前缀（不是独立端点，与 check-protocol 同口径）。 */
  const CLIENT_PREFIXES = new Set(["/v1/admin"]);
  const declared = endpoints.map((e) => norm(e.path));
  const idMap = new Map(endpoints.map((e) => [e.id, norm(e.path)]));

  const cDir = path.join(root, "pi-hub-android/legacy-compat/src/main/java/dev/pi/hub");
  const cApi = path.join(cDir, "Api.kt");
  if (!fs.existsSync(cDir) || !fs.existsSync(cApi)) {
    return { code: 77, fails: [], warns, info: null, skip: `缺 C 客户端源码（${cApi}）：缺客户端不是 PASS` };
  }
  const cText = fs
    .readdirSync(cDir)
    .filter((f) => f.endsWith(".kt"))
    .map((f) => fs.readFileSync(path.join(cDir, f), "utf8"))
    .join("\n");
  const cLitPaths = extractConsumerPaths(cText);
  const cIds = extractEndpointIds(cText, idMap, "C");
  const cPaths = [...new Set([...cLitPaths, ...cIds.paths])];

  const webDir = path.join(root, "pi-hub-server/packages/web");
  let webPaths = null;
  const webTexts = [];
  if (fs.existsSync(webDir)) {
    for (const f of fs.readdirSync(webDir)) {
      if (!f.endsWith(".js") || f === "sw.js" || f === "protocol.generated.js") continue;
      webTexts.push(fs.readFileSync(path.join(webDir, f), "utf8"));
    }
    const webJoin = webTexts.join("\n");
    const webLit = extractConsumerPaths(webJoin);
    const webIds = extractEndpointIds(webJoin, idMap, "web");
    for (const u of webIds.unknown) fails.push(`web 引用了契约未声明的 endpoint id：${u.split(":")[1]}`);
    webPaths = [...new Set([...webLit, ...webIds.paths])];
  }

  for (const u of cIds.unknown) fails.push(`android 引用了契约未声明的 endpoint id：${u.split(":")[1]}`);
  const checkSide = (label, paths) => {
    if (!paths) return;
    for (const p of paths) {
      if (CLIENT_PREFIXES.has(p)) continue;
      if (!declared.some((d) => matches(d, p))) fails.push(`${label} 调用了契约未声明的路径：${p}`);
    }
  };
  checkSide("web", webPaths);
  checkSide("android", cPaths);

  const consumed = new Set();
  for (const d of declared) {
    const who = [];
    if (webPaths?.some((p) => matches(d, p))) who.push("web");
    if (cPaths.some((p) => matches(d, p))) who.push("android");
    if (!who.length) warns.push(`契约声明但无客户端消费：${d}（人工管理面/CLI 可忽略）`);
    else consumed.add(d);
  }
  const webOnly = declared.filter((d) => !cPaths.some((p) => matches(d, p)) && webPaths?.some((p) => matches(d, p)));
  const androidOnly = declared.filter((d) => webPaths && !webPaths.some((p) => matches(d, p)) && cPaths.some((p) => matches(d, p)));
  return {
    code: fails.length ? 1 : 0,
    fails,
    warns,
    info: {
      contract: contractFile,
      declared: declared.length,
      web: webPaths ? webPaths.length : null,
      android: cPaths.length,
      both: declared.filter((d) => webPaths?.some((p) => matches(d, p)) && cPaths.some((p) => matches(d, p))).length,
      webOnly,
      androidOnly,
    },
  };
}

function selftest() {
  const tmp = fs.mkdtempSync(path.join(fs.realpathSync(process.env.TMPDIR ?? "/tmp"), "api-scan-compat-"));
  let bad = 0;
  const ok = (name, cond) => {
    console.log(`${cond ? "SELFTEST OK" : "SELFTEST FAIL"} ${name}`);
    if (!cond) bad++;
  };
  const put = (root, rel, content) => {
    const f = path.join(root, rel);
    fs.mkdirSync(path.dirname(f), { recursive: true });
    fs.writeFileSync(f, content);
  };
  const run = (root) => {
    const out = spawnSync(process.execPath, [SELF, "--root", root, "--json"], { encoding: "utf8" });
    let json = null;
    try {
      json = JSON.parse(out.stdout);
    } catch {
      json = null;
    }
    return { status: out.status, json, stderr: out.stderr ?? "", stdout: out.stdout ?? "" };
  };
  try {
    const base = path.join(tmp, "base");
    put(base, "pi-hub-server/packages/protocol/endpoints.json", JSON.stringify({
      endpoints: [
        { id: "health", method: "GET", path: "/v1/health" },
        { id: "session-detail", method: "GET", path: "/v1/sessions/:id" },
      ],
    }));
    put(base, "pi-hub-server/packages/web/app.js", 'export const p = endpointPath("health");\n');
    put(base, "pi-hub-android/legacy-compat/src/main/java/dev/pi/hub/Api.kt", 'val p = ProtocolPaths.path("health")\nval q = ProtocolPaths.path("session-detail", "id" to id)\n');
    const good = run(base);
    ok("基线（无旧 app/ 目录，C 独立）rc=0", good.status === 0);
    ok("基线两端消费计数", good.json?.info?.declared === 2 && good.json?.info?.android === 2);

    const badId = path.join(tmp, "bad-id");
    fs.cpSync(base, badId, { recursive: true });
    put(badId, "pi-hub-android/legacy-compat/src/main/java/dev/pi/hub/Api.kt", 'val p = ProtocolPaths.path("no-such-endpoint")\n');
    const badIdRun = run(badId);
    ok("C 未知 endpoint id ⇒ 1", badIdRun.status === 1 && badIdRun.json?.fails?.some((f) => f.includes("no-such-endpoint")));

    const badPath = path.join(tmp, "bad-path");
    fs.cpSync(base, badPath, { recursive: true });
    put(badPath, "pi-hub-android/legacy-compat/src/main/java/dev/pi/hub/Api.kt", 'fun f() = req("/v1/health/now")\n');
    const badPathRun = run(badPath);
    ok("C 拼错路径 ⇒ 1", badPathRun.status === 1 && badPathRun.json?.fails?.some((f) => f.includes("/v1/health/now")));

    const noC = path.join(tmp, "no-c");
    fs.cpSync(base, noC, { recursive: true });
    fs.rmSync(path.join(noC, "pi-hub-android/legacy-compat"), { recursive: true, force: true });
    ok("缺 C 客户端源码 ⇒ 77", run(noC).status === 77);

    const noContract = path.join(tmp, "no-contract");
    fs.cpSync(base, noContract, { recursive: true });
    fs.rmSync(path.join(noContract, "pi-hub-server/packages/protocol/endpoints.json"));
    ok("缺内嵌契约 ⇒ 1（不回退旧仓）", run(noContract).status === 1);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  console.log(`SELFTEST ${bad === 0 ? "OK" : "FAIL"}`);
  return bad === 0 ? 0 : 1;
}

if (flag("--selftest")) process.exit(selftest());
const badKnown = argv.filter((a) => !["--root", "--json", "--selftest"].includes(a) && !(opt("--root", null) && a === opt("--root", null)));
if (badKnown.length) {
  console.error(`用法：node scripts/api-scan-compat.mjs [--root <suite 根>] [--json] [--selftest]`);
  process.exit(2);
}
const root = path.resolve(opt("--root", path.resolve(REPO, "..")));
const result = analyze({ root });
if (flag("--json")) {
  console.log(JSON.stringify({ ok: result.code === 0, info: result.info, fails: result.fails, warns: result.warns, skip: result.skip ?? null }, null, 2));
} else {
  if (result.skip) console.error(`[api-scan-compat] SKIP ${result.skip}`);
  for (const w of result.warns) console.log(`[api-scan-compat] WARN ${w}`);
  for (const f of result.fails) console.log(`[api-scan-compat] FAIL ${f}`);
  if (result.info) {
    console.log(`[api-scan-compat] 契约 ${result.info.contract} 声明 ${result.info.declared} 条；web ${result.info.web}；C ${result.info.android}；两端 ${result.info.both}`);
    console.log(`[api-scan-compat] 仅 web 接：${result.info.webOnly.join(", ") || "无"}`);
    console.log(`[api-scan-compat] 仅 C 接：${result.info.androidOnly.join(", ") || "无"}`);
  }
  console.log(`[api-scan-compat] ${result.code === 0 ? "PASS" : result.code === 77 ? "SKIP" : "FAIL"}（FAIL=${result.fails.length} WARN=${result.warns.length}）`);
}
process.exit(result.code);

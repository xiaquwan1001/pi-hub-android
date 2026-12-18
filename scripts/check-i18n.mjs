#!/usr/bin/env node
/**
 * pi-hub-android i18n 静态门（i18n-r1 §6.5 / dispatch-r15 PLAN §0.1）。
 *
 * 用法：
 *   node scripts/check-i18n.mjs --android            # 判据（退出码 0 = 全过）
 *   node scripts/check-i18n.mjs --android --selftest # 判据 + 阴性控制（坏样本必红 / 好样本必绿）
 *   node scripts/check-i18n.mjs --print              # 只打印当前每文件 CJK 字面量计数（基线取证）
 *
 * 判据（--android）：
 *   1) StringsZhCn.kt / StringsEn.kt 两表键集合双向相等（缺键必红）；
 *   2) 每键两表值非空；
 *   3) 每键两表 `{name}` 占位符集合一致（防英文表漏 `{n}`）；
 *   4) `error.<code>` 键的 code 后缀 ⊆ ProtocolGenerated.kt 的 ERROR_CODES
 *      （`error.client.*` 是客户端自有错误，不在此列）；
 *   5) 硬编码 CJK 棘轮：app/src/main/java/dev/pi/hub/*.kt（除三个 Strings*.kt 表文件与区外
 *      文件名）每文件含 CJK 的字符串字面量条数不得高于 HARDCODE_BASELINE（只许降不许升；
 *      基线之外的新文件出现 CJK ⇒ 红）。
 *
 * 阴性控制（--selftest）：删 EN 键 / 破占位符 / 注入硬编码中文 / 未知 error code 四类坏样本必红，
 * 真实文件（好样本）必绿。
 */
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const REPO = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const MAIN_DIR = join(REPO, "app/src/main/java/dev/pi/hub");

/** 文案表自身（StringsZhCn.kt 是全部中文的存放处）与协议生成物不参与 CJK 硬编码棘轮。 */
const HARDCODE_EXCLUDE = new Set(["Strings.kt", "StringsZhCn.kt", "StringsEn.kt"]);

/**
 * 已翻首批面域之后的每文件 CJK 字面量基线（i18n-r1 A-I18N 落盘；开工前快照见
 * `.pi/plans/dispatch-r15/LANE-A-I18N.md` 的 BASELINE 段）。只许降不许升。
 */
const HARDCODE_BASELINE = {
  "AddressPick.kt": 7,
  "AdminPoll.kt": 15,
  "Api.kt": 16,
  "AttachmentPixels.kt": 3,
  "Attachments.kt": 7,
  "Changelog.kt": 0,
  "ChatScrollBar.kt": 3,
  "ComposerPanel.kt": 0,
  "Drafts.kt": 0,
  "DrawerRows.kt": 0,
  "Entries.kt": 9,
  "ExpandAnchor.kt": 0,
  "FileBrowser.kt": 24,
  "FileDownload.kt": 4,
  "FileLinks.kt": 0,
  "FollowGate.kt": 0,
  "ForkAnchor.kt": 0,
  "HistoryPaging.kt": 1,
  "HostScope.kt": 0,
  "HostSwitch.kt": 0,
  "Hosts.kt": 5,
  "ImageViewer.kt": 4,
  "JumpControls.kt": 0,
  "Lineage.kt": 4,
  "LiveFrame.kt": 6,
  "LiveFramePlan.kt": 0,
  "MainActivity.kt": 0,
  "Markdown.kt": 0,
  "NativeSlash.kt": 5,
  "NotifyTag.kt": 0,
  "PagingPrepend.kt": 0,
  "Peek.kt": 3,
  "Pins.kt": 0,
  "PrefsKeys.kt": 0,
  "ProcessExpand.kt": 0,
  "ProcessFold.kt": 2,
  "ProtocolConst.kt": 0,
  "ProtocolGenerated.kt": 0,
  "ProtocolPaths.kt": 4,
  "QueueOps.kt": 5,
  "ReadAnchor.kt": 0,
  "RunCollapse.kt": 0,
  "SecretStore.kt": 0,
  "SessionCache.kt": 0,
  "SessionFiles.kt": 0,
  "SessionOrder.kt": 0,
  "SessionPageMerge.kt": 0,
  "Settings.kt": 229,
  "Share.kt": 2,
  "Stats.kt": 0,
  "StreamEnd.kt": 2,
  "SubagentPanel.kt": 0,
  "SubagentRuns.kt": 0,
  "SubagentUi.kt": 0,
  "Theme.kt": 0,
  "TlsPin.kt": 0,
  "TlsTrust.kt": 2,
  "Tts.kt": 2,
  "TurnActions.kt": 4,
  "Tutorial.kt": 85,
  "Type.kt": 0,
  "Ui.kt": 298,
  "Update.kt": 9,
  "ViewModel.kt": 165,
  "WorkspaceInactive.kt": 0,
  "WorkspacePaths.kt": 0,
  "WorkspaceSort.kt": 4,
  "WorkspaceTier.kt": 1,
};

/** 表文件：一行一条 `"key" to "value",`（键不含转义引号；值允许多字节字符但无未转义 `"`）。 */
function parseTable(src) {
  const out = new Map();
  for (const line of src.split(/\r?\n/)) {
    const m = /^\s*"([^"]+)"\s+to\s+"((?:[^"\\]|\\.)*)"\s*,?\s*$/.exec(line);
    if (m) out.set(m[1], m[2]);
  }
  return out;
}

/** 两表键集合 / 值非空 / 占位符一致 / error.<code> ⊆ ERROR_CODES。返回失败描述数组（空 = 过）。 */
function checkTables(zh, en, errorCodes) {
  const fails = [];
  for (const key of zh.keys()) {
    if (!en.has(key)) fails.push(`EN 缺键: ${key}`);
  }
  for (const key of en.keys()) {
    if (!zh.has(key)) fails.push(`ZH_CN 缺键: ${key}`);
  }
  const ph = (s) => new Set([...String(s).matchAll(/\{([A-Za-z0-9_]+)\}/g)].map((m) => m[1]));
  for (const [locale, table] of [["zh-CN", zh], ["en", en]]) {
    for (const [key, value] of table) {
      if (!String(value).trim()) fails.push(`${locale} 空值: ${key}`);
    }
  }
  for (const key of zh.keys()) {
    if (!en.has(key)) continue;
    const a = [...ph(zh.get(key))].sort().join(",");
    const b = [...ph(en.get(key))].sort().join(",");
    if (a !== b) fails.push(`占位符不一致: ${key} (zh=[${a}] en=[${b}])`);
  }
  for (const key of zh.keys()) {
    if (!key.startsWith("error.") || key.startsWith("error.client.")) continue;
    const code = key.slice("error.".length);
    if (!errorCodes.has(code)) fails.push(`error 键不在 ERROR_CODES: ${key}`);
  }
  return fails;
}

/** 提取 Kotlin 源里含 CJK 的字符串字面量条数（跳过注释与块注释；不数注释里的示例）。 */
function countCjkLiterals(src) {
  const CJK = /[\u4e00-\u9fff]/;
  let count = 0;
  let inBlock = false;
  for (const rawLine of src.split(/\r?\n/)) {
    let line = rawLine;
    let i = 0;
    let lineOut = "";
    let inStr = false;
    let str = "";
    // 逐字符：块注释/行注释里的不动，字符串字面量内容收集出来数 CJK
    while (i < line.length) {
      const ch = line[i];
      const next = line[i + 1];
      if (inBlock) {
        if (ch === "*" && next === "/") {
          inBlock = false;
          i += 2;
        } else i += 1;
        continue;
      }
      if (inStr) {
        if (ch === "\\") {
          str += next ?? "";
          i += 2;
          continue;
        }
        if (ch === '"') {
          if (CJK.test(str)) count += 1;
          inStr = false;
          str = "";
          i += 1;
          continue;
        }
        str += ch;
        i += 1;
        continue;
      }
      if (ch === "/" && next === "/") break; // 行注释到行尾
      if (ch === "/" && next === "*") {
        inBlock = true;
        i += 2;
        continue;
      }
      if (ch === '"') {
        inStr = true;
        i += 1;
        continue;
      }
      i += 1;
    }
  }
  return count;
}

function scanHardcodes(override) {
  const counts = {};
  const dir = override?.dir ?? process.env.I18N_SCAN_DIR ?? MAIN_DIR;
  if (!existsSync(dir)) return counts;
  for (const name of readdirSync(dir)) {
    if (!name.endsWith(".kt")) continue;
    if (!override?.keepTables && HARDCODE_EXCLUDE.has(name)) continue;
    const src = readFileSync(join(dir, name), "utf8");
    const n = countCjkLiterals(src);
    if (n > 0) counts[name] = n;
  }
  return counts;
}

/** 硬编码棘轮：每文件当前 ≤ 基线；基线外文件出现 CJK ⇒ 红。 */
function checkHardcodes(counts, baseline) {
  const fails = [];
  for (const name of Object.keys(counts)) {
    const cur = counts[name];
    if (!(name in baseline)) {
      fails.push(`未登记文件出现 CJK 字面量: ${name} (${cur})`);
      continue;
    }
    if (cur > baseline[name]) {
      fails.push(`硬编码 CJK 超基线: ${name} cur=${cur} baseline=${baseline[name]}`);
    }
  }
  return fails;
}

function parseErrorCodes(src) {
  const codes = new Set();
  const m = /val ERROR_CODES: Set<String> = setOf\(([\s\S]*?)\)/.exec(src);
  if (!m) return codes;
  for (const q of m[1].matchAll(/"([a-z0-9_]+)"/g)) codes.add(q[1]);
  return codes;
}

function readTables() {
  const zh = parseTable(readFileSync(join(MAIN_DIR, "StringsZhCn.kt"), "utf8"));
  const en = parseTable(readFileSync(join(MAIN_DIR, "StringsEn.kt"), "utf8"));
  const codes = parseErrorCodes(readFileSync(join(MAIN_DIR, "ProtocolGenerated.kt"), "utf8"));
  return { zh, en, codes };
}

function runAndroid() {
  const { zh, en, codes } = readTables();
  const counts = scanHardcodes();
  const fails = [...checkTables(zh, en, codes), ...checkHardcodes(counts, HARDCODE_BASELINE)];
  const errorKeys = [...zh.keys()].filter((k) => k.startsWith("error.") && !k.startsWith("error.client.")).length;
  const total = Object.values(counts).reduce((a, b) => a + b, 0);
  console.log(`i18n android: zh-CN keys=${zh.size} en keys=${en.size} error.<code> keys=${errorKeys} ERROR_CODES=${codes.size}`);
  console.log(`i18n android: hardcoded CJK literals=${total} across ${Object.keys(counts).length} files (baseline ratchet)`);
  if (fails.length) {
    for (const f of fails) console.error(`FAIL: ${f}`);
    console.error(`i18n android: ${fails.length} failure(s)`);
    process.exit(1);
  }
  console.log("i18n android: PASS (keys equal, values non-empty, placeholders equal, error keys ⊆ ERROR_CODES, hardcodes ≤ baseline)");
}

function runSelftest() {
  const { zh, en, codes } = readTables();
  const counts = scanHardcodes();
  const failures = [];
  const expectFail = (name, fails) => {
    if (fails.length === 0) failures.push(`阴性控制「${name}」没变红（门假绿）`);
    else console.log(`  selftest ${name}: RED as expected (${fails.length} failure(s))`);
  };
  const expectPass = (name, fails) => {
    if (fails.length !== 0) failures.push(`好样本「${name}」应为绿但红了: ${fails[0]}`);
    else console.log(`  selftest ${name}: GREEN as expected`);
  };

  // 好样本 = 真实文件
  expectPass("real tables", checkTables(zh, en, codes));
  expectPass("real hardcodes <= baseline", checkHardcodes(counts, HARDCODE_BASELINE));

  // a) 删 EN 一个键 → 必红
  {
    const bad = new Map(en);
    bad.delete([...zh.keys()][0]);
    expectFail("delete one EN key", checkTables(zh, bad, codes));
  }
  // b) 破占位符（英文表某键去掉 {n}）→ 必红
  {
    const bad = new Map(en);
    const key = [...zh.keys()].find((k) => /\{[A-Za-z0-9_]+\}/.test(zh.get(k)));
    bad.set(key, String(en.get(key)).replace(/\{[A-Za-z0-9_]+\}/, ""));
    expectFail(`break placeholder ${key}`, checkTables(zh, bad, codes));
  }
  // c) 往已翻文件注入一行硬编码中文 → 必红（计数 +1 超基线）
  {
    const badCounts = { ...counts };
    const file = "Ui.kt";
    badCounts[file] = (badCounts[file] ?? HARDCODE_BASELINE[file] ?? 0) + 1;
    expectFail("inject hardcoded CJK", checkHardcodes(badCounts, HARDCODE_BASELINE));
    // 附：真扫一段带硬编码的源码，确认扫描器数得到
    const injected = countCjkLiterals('val x = "新硬编码"\n');
    if (injected !== 1) failures.push(`扫描器未数到注入的 CJK 字面量（实测 ${injected}）`);
  }
  // d) 未知 error code 键 → 必红
  {
    const badZh = new Map(zh);
    const badEn = new Map(en);
    badZh.set("error.not_a_real_code", "x");
    badEn.set("error.not_a_real_code", "x");
    expectFail("unknown error code key", checkTables(badZh, badEn, codes));
  }

  if (failures.length) {
    for (const f of failures) console.error(`FAIL: ${f}`);
    console.error(`i18n android selftest: ${failures.length} failure(s)`);
    process.exit(1);
  }
  console.log("i18n android selftest: PASS (4 bad samples red, good samples green)");
}

function main() {
  const args = new Set(process.argv.slice(2));
  if (args.has("--print")) {
    const counts = scanHardcodes();
    console.log(JSON.stringify(counts, null, 2));
    return;
  }
  if (args.has("--selftest")) {
    runSelftest();
    return;
  }
  runAndroid();
}

main();

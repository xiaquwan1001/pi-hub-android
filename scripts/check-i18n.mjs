#!/usr/bin/env node
/**
 * pi-hub-android i18n 静态门（i18n-r1 §6.5 / dispatch-r15 PLAN §0.1）。
 *
 * 用法：
 *   node scripts/check-i18n.mjs --android               # 判据（退出码 0 = 全过）
 *   node scripts/check-i18n.mjs --android --strict-zero # 判据 + 硬编码必须为 0（基线自身也必须归零）
 *   node scripts/check-i18n.mjs --android --selftest    # 判据 + 阴性控制（坏样本必红 / 好样本必绿）
 *   node scripts/check-i18n.mjs --print                 # 只打印当前每文件 CJK 字面量计数（基线取证）
 *
 * 判据（--android）：
 *   1) StringsZhCn.kt / StringsEn.kt 两表键集合双向相等（缺键必红）；
 *   2) 每键两表值非空；
 *   3) 每键两表 `{name}` 占位符集合一致（防英文表漏 `{n}`）；
 *   4) `error.<code>` 键的 code 后缀 ⊆ ProtocolGenerated.kt 的 ERROR_CODES
 *      （`error.client.*` 是客户端自有错误，不在此列）；
 *   5) 硬编码 CJK 棘轮：app/src/main/java/dev/pi/hub/*.kt（除三个 Strings*.kt 表文件与区外
 *      文件名）每文件含 CJK 的字符串字面量条数不得高于 HARDCODE_BASELINE（只许降不许升；
 *      基线之外的新文件出现 CJK ⇒ 红）；
 *   6) 跨端对齐别名键白名单（P2-4，dispatch-r16）：[CROSS_CLIENT_ALIAS_KEYS] 里的无主键
 *      必须仍在两表（白名单不能变成证书腐化；新增无主键必先进白名单并写理由）。
 *
 * 7) `--strict-zero`（G3 I18NA1）：硬编码 CJK 必须为 0，且 [HARDCODE_BASELINE] 自身也必须全 0
 *    （基线非 0 或任一文件 > 0 都红；「把新中文记进基线」不再能假绿）。
 *
 * 阴性控制（--selftest）：删 EN 键 / 破占位符 / 注入硬编码中文 / 未知 error code / 白名单别名键缺表 /
 * strict-zero 注入 / strict-zero 基线回潮七类坏样本必红，真实文件（好样本）必绿。
 */
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const REPO = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const COMPAT = process.argv.slice(2).includes("--legacy-compat");
const MAIN_DIR = join(REPO, COMPAT ? "legacy-compat/src/main/java/dev/pi/hub" : "app/src/main/java/dev/pi/hub");
/** C 的生成物在 V（单一生成物，不复制）；旧 app 仍读同目录。 */
const GENERATED_FILE = COMPAT
  ? join(REPO, "protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt")
  : join(MAIN_DIR, "ProtocolGenerated.kt");

/** 文案表自身（StringsZhCn.kt 是全部中文的存放处）与协议生成物不参与 CJK 硬编码棘轮。 */
const HARDCODE_EXCLUDE = new Set(["Strings.kt", "StringsZhCn.kt", "StringsEn.kt"]);

/**
 * 每文件 CJK 字面量基线（i18n-r1 A-I18N 首次落盘 → suite-decouple-ui-i18n-r1 G3 全量清零）：
 * **全表 0**。`--strict-zero` 会同时校验基线本身必须全 0（只许降不许升，已归零不许回潮）。
 */
const HARDCODE_BASELINE = {
  "AddressPick.kt": 0,
  "AdminPoll.kt": 0,
  "Api.kt": 0,
  "AttachmentPixels.kt": 0,
  "Attachments.kt": 0,
  "Changelog.kt": 0,
  "ChatScrollBar.kt": 0,
  "ComposerPanel.kt": 0,
  "Drafts.kt": 0,
  "DrawerRows.kt": 0,
  "Entries.kt": 0,
  "ExpandAnchor.kt": 0,
  "FileBrowser.kt": 0,
  "FileDownload.kt": 0,
  "FileLinks.kt": 0,
  "FollowGate.kt": 0,
  "ForkAnchor.kt": 0,
  "HistoryPaging.kt": 0,
  "HostScope.kt": 0,
  "HostSwitch.kt": 0,
  "Hosts.kt": 0,
  "ImageViewer.kt": 0,
  "JumpControls.kt": 0,
  "Lineage.kt": 0,
  "LiveFrame.kt": 0,
  "LiveFramePlan.kt": 0,
  "MainActivity.kt": 0,
  "Markdown.kt": 0,
  "NativeSlash.kt": 0,
  "NotifyTag.kt": 0,
  "PagingPrepend.kt": 0,
  "Peek.kt": 0,
  "Pins.kt": 0,
  "PrefsKeys.kt": 0,
  "ProcessExpand.kt": 0,
  "ProcessFold.kt": 0,
  "ProtocolConst.kt": 0,
  "ProtocolGenerated.kt": 0,
  "ProtocolPaths.kt": 0,
  "QueueOps.kt": 0,
  "ReadAnchor.kt": 0,
  "RunCollapse.kt": 0,
  "SecretStore.kt": 0,
  "SessionCache.kt": 0,
  "SessionFiles.kt": 0,
  "SessionOrder.kt": 0,
  "SessionPageMerge.kt": 0,
  "Settings.kt": 0,
  "Share.kt": 0,
  "Stats.kt": 0,
  "StreamEnd.kt": 0,
  "SubagentPanel.kt": 0,
  "SubagentRuns.kt": 0,
  "SubagentUi.kt": 0,
  "Theme.kt": 0,
  "TlsPin.kt": 0,
  "TlsTrust.kt": 0,
  "Tts.kt": 0,
  "TurnActions.kt": 0,
  "Tutorial.kt": 0,
  "Type.kt": 0,
  "Ui.kt": 0,
  "Update.kt": 0,
  "ViewModel.kt": 0,
  "WorkspaceInactive.kt": 0,
  "WorkspacePaths.kt": 0,
  "WorkspaceSort.kt": 0,
  "WorkspaceTier.kt": 0,
};

/**
 * 死键白名单（P2-4 收口，dispatch-r16）：这 5 个 `subagent.steer.*` 键在两表都在，但安卓侧没有
 * 直接调用点——它们是「跨端对齐别名键」：web 键表有同名同值键（`i18n.zh-CN.js` / `i18n.en.js`），
 * 且安卓侧 steer 错误场景实际走 `error.<code>`（`error.server_no_steer` / `error.not_alive` /
 * `error.invalid_text` / `error.unknown_run`，见 SubagentRuns），保留它们只为两端键集合可对账。
 * 新增无主键必须先进这里并写明理由（理由 = 为什么不用就直接删）；本门只判白名单键仍在两表。
 */
const CROSS_CLIENT_ALIAS_KEYS = [
  "subagent.steer.send",
  "subagent.steer.disabled",
  "subagent.steer.notAlive",
  "subagent.steer.invalidText",
  "subagent.steer.unknownRun",
];

/** 白名单自检：登记的别名键必须真的在两表（删表键或白名单腐化 ⇒ 红）。 */
function checkAliasWhitelist(zh, en, keys) {
  const fails = [];
  for (const key of keys) {
    if (!zh.has(key)) fails.push(`白名单别名键不在 zh-CN 表: ${key}`);
    if (!en.has(key)) fails.push(`白名单别名键不在 EN 表: ${key}`);
  }
  return fails;
}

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

/**
 * 严格清零门（G3 `I18NA1`）：硬编码计数必须为 0，且基线表自身也必须全 0
 * （防止「把新中文记进基线」这种假绿；基线非 0 ⇒ 红）。
 */
function checkStrictZero(counts, baseline) {
  const fails = [];
  for (const [name, base] of Object.entries(baseline)) {
    if (base !== 0) fails.push(`基线未归零: ${name} baseline=${base}`);
  }
  for (const [name, cur] of Object.entries(counts)) {
    if (cur !== 0) fails.push(`硬编码 CJK 未清零: ${name} cur=${cur}`);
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
  const codes = parseErrorCodes(readFileSync(GENERATED_FILE, "utf8"));
  return { zh, en, codes };
}

function runAndroid(strictZero = false) {
  const { zh, en, codes } = readTables();
  const counts = scanHardcodes();
  const fails = [
    ...checkTables(zh, en, codes),
    ...checkHardcodes(counts, HARDCODE_BASELINE),
    ...checkAliasWhitelist(zh, en, CROSS_CLIENT_ALIAS_KEYS),
    ...(strictZero ? checkStrictZero(counts, HARDCODE_BASELINE) : []),
  ];
  const errorKeys = [...zh.keys()].filter((k) => k.startsWith("error.") && !k.startsWith("error.client.")).length;
  const total = Object.values(counts).reduce((a, b) => a + b, 0);
  console.log(`i18n android: zh-CN keys=${zh.size} en keys=${en.size} error.<code> keys=${errorKeys} ERROR_CODES=${codes.size}`);
  console.log(`i18n android: hardcoded CJK literals=${total} across ${Object.keys(counts).length} files (baseline ratchet${strictZero ? " + strict-zero" : ""})`);
  console.log(`i18n android: cross-client alias whitelist=${CROSS_CLIENT_ALIAS_KEYS.length} (subagent.steer.*)`);
  if (fails.length) {
    for (const f of fails) console.error(`FAIL: ${f}`);
    console.error(`i18n android: ${fails.length} failure(s)`);
    process.exit(1);
  }
  console.log(
    "i18n android: PASS (keys equal, values non-empty, placeholders equal, error keys ⊆ ERROR_CODES, hardcodes ≤ baseline" +
      (strictZero ? ", strict-zero = 0" : "") + ", alias whitelist present)",
  );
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
  expectPass("real alias whitelist present", checkAliasWhitelist(zh, en, CROSS_CLIENT_ALIAS_KEYS));
  expectPass("real strict-zero", checkStrictZero(counts, HARDCODE_BASELINE));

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
    // 严格清零门：注入一条未清零计数 ⇒ 红（基线虽是 0 也不算过）
    expectFail("inject hardcoded CJK (strict-zero)", checkStrictZero({ "Ui.kt": 1 }, HARDCODE_BASELINE));
    // 基线自身回潮（把新中文记进基线）⇒ strict-zero 必红
    expectFail("baseline regressed nonzero (strict-zero)", checkStrictZero({}, { ...HARDCODE_BASELINE, "Ui.kt": 1 }));
    // 空样本不算 PASS：全 0 计数 + 全 0 基线才算过（已由 real strict-zero 好样本覆盖）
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

  // e) 白名单里的跨端对齐别名键被删（表里缺）⇒ 白名单自检必红
  {
    const badZh = new Map(zh);
    badZh.delete(CROSS_CLIENT_ALIAS_KEYS[0]);
    expectFail(`alias whitelist key missing ${CROSS_CLIENT_ALIAS_KEYS[0]}`, checkAliasWhitelist(badZh, en, CROSS_CLIENT_ALIAS_KEYS));
  }

  if (failures.length) {
    for (const f of failures) console.error(`FAIL: ${f}`);
    console.error(`i18n android selftest: ${failures.length} failure(s)`);
    process.exit(1);
  }
  console.log("i18n android selftest: PASS (7 bad samples red, good samples green)");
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
  runAndroid(args.has("--strict-zero"));
}

main();

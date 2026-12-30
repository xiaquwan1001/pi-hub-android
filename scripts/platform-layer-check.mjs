#!/usr/bin/env node
/**
 * Android 逻辑层平台无关性棘轮（A5 / platform-intent-r1，PLAN-IMPL P0-1）。
 *
 * 为什么存在：`ViewModel.kt`（7489 行）与 `Ui.kt`（7201 行）把状态逻辑与 Compose/Android 混居在一起，
 * 无法 JVM 单测；缺了门，「纯逻辑」会继续被写进必须依赖平台的文件。本脚本把两条棘轮装进客户端仓：
 *
 *   P1 导入棘轮：扫 `app/src/main/java/dev/pi/hub/*.kt`，命中 `^import (android\.|androidx\.|okhttp3\.)`
 *      的文件必须在 `scripts/platform-whitelist.txt` 登记（每条带理由）。白名单外的命中 ⇒ FAIL（打印
 *      file:line）；白名单只减不增（新增平台文件要先写理由再进 PR）。白名单里已无平台导入的条目只 NOTE，
 *      不误红。命中按行首 `import` 判定，注释里的 `import android.…` 不算。
 *
 *   P2 占比棘轮：(纯行 − 生成物/键表) / 总行 ≥ 基线（**6843/35732 = 19.15% → 19.2%**，2026-12-18 实测）。
 *      「纯行」= 不含平台导入的文件的总行数；剔除 `ProtocolGenerated.kt` 1122 + `StringsZhCn.kt` 1075
 *      + `StringsEn.kt` 1075 = 3272 行生成物/键表（否则占比被灌水成 28.3%）。只升不降；下降 ⇒ FAIL 并
 *      打印相对基线快照的增量文件（`+delta File.kt (baseline→now)`）。
 *
 * 退出码（冻结）：0 = P1/P2 都过；1 = 任一条 FAIL（含白名单缺失/格式坏）；77 = 缺 android 源码
 * （诚实 SKIP，规则 30：没跑不是绿）；2 = 用法错。
 *
 * `--selftest`：在 `mktemp -d` 的合成仓上跑阴控，至少 3 组坏样本必红
 *   （纯文件注入 android 导入 / 往平台文件加行致比值跌破 / 白名单外新文件命中）+ 好样本必绿
 *   （基线过；白名单多留一条无平台导入的条目不误红）+ 缺源码 ⇒ 77 + 白名单条目缺理由 ⇒ 1。
 * 自测不依赖本机真实仓规模（基线常量为全局口径，合成样本按同口径构造比值）。
 *
 * 零依赖：只用 `node:fs` / `node:path` / `node:url`。
 */
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const REPO = path.resolve(path.dirname(SELF), "..");

const SRC_DIR = "app/src/main/java/dev/pi/hub";
const WHITELIST_FILE = "scripts/platform-whitelist.txt";
/** A4 批次4 并行入口：C 的非 UI 子集；各自保留独立白名单与比值基线，旧 reader 默认不变。 */
const COMPAT_SRC_DIR = "legacy-compat/src/main/java/dev/pi/hub";
const COMPAT_WHITELIST_FILE = "legacy-compat/platform-whitelist.txt";
/** 平台导入：只认源码行首的 `import`，注释里的同名文本不命中。 */
const PLATFORM_IMPORT_RE = /^\s*import\s+(?:android\.|androidx\.|okhttp3\.)/;
/** 生成物 / 键表：计入总行（分母）但不计入纯逻辑分子。 */
const GENERATED_FILES = ["ProtocolGenerated.kt", "StringsZhCn.kt", "StringsEn.kt"];
/** P2 基线：6843 / 35732 = 19.1509% → 写 19.2%；分子分母双锚，比较用整数交叉相乘（不用浮点）。 */
const BASELINE_PURE_LINES = 6843;
const BASELINE_TOTAL_LINES = 35732;
const BASELINE_LABEL = `${(((BASELINE_PURE_LINES / BASELINE_TOTAL_LINES) * 100).toFixed(1))}%（${BASELINE_PURE_LINES}/${BASELINE_TOTAL_LINES}）`;
/** C 子集实测（2026-12-30，A4 批次4）：10609/28794 = 36.8445% → 36.8%；只升不降。 */
const COMPAT_BASELINE_PURE_LINES = 10609;
const COMPAT_BASELINE_TOTAL_LINES = 28794;
const COMPAT_BASELINE_LABEL = `${(((COMPAT_BASELINE_PURE_LINES / COMPAT_BASELINE_TOTAL_LINES) * 100).toFixed(1))}%（${COMPAT_BASELINE_PURE_LINES}/${COMPAT_BASELINE_TOTAL_LINES}）`;
/**
 * 基线快照（2026-12-18 实测，`file:lines`，行数口径 = 换行符计数 + 末行无换行时 +1 即 `wc -l`）。
 * 只用于比值跌破时打印「哪些文件涨了」；数值不参与判据（判据只看比值与双锚常量）。
 */
const BASELINE_FILE_LINES = `AddressPick.kt:258\nAdminPoll.kt:97\nApi.kt:3513\nAttachmentPixels.kt:71\nAttachments.kt:413\nChangelog.kt:108\nChatScrollBar.kt:873\nComposerPanel.kt:75\nDrafts.kt:75\nDrawerRows.kt:338\nEntries.kt:161\nExpandAnchor.kt:143\nFileBrowser.kt:341\nFileDownload.kt:132\nFileLinks.kt:82\nFollowGate.kt:99\nForkAnchor.kt:56\nHistoryPaging.kt:190\nHostScope.kt:36\nHostSwitch.kt:53\nHosts.kt:361\nImageViewer.kt:235\nJumpControls.kt:36\nLineage.kt:265\nLiveFrame.kt:529\nLiveFramePlan.kt:255\nLocaleFormat.kt:128\nMainActivity.kt:44\nMarkdown.kt:487\nNativeSlash.kt:64\nNotifyTag.kt:38\nPagingPrepend.kt:225\nPeek.kt:80\nPins.kt:147\nPrefsKeys.kt:42\nProcessExpand.kt:63\nProcessFold.kt:75\nProcessViewport.kt:37\nProtocolConst.kt:69\nProtocolGenerated.kt:1122\nProtocolPaths.kt:46\nQueueOps.kt:241\nReadAnchor.kt:175\nRunCollapse.kt:62\nSecretStore.kt:110\nSelectableText.kt:223\nSessionCache.kt:307\nSessionFiles.kt:70\nSessionOrder.kt:269\nSessionPageMerge.kt:18\nSettings.kt:2433\nShare.kt:42\nStats.kt:92\nStreamEnd.kt:131\nStrings.kt:91\nStringsEn.kt:1075\nStringsZhCn.kt:1075\nSubagentPanel.kt:268\nSubagentRuns.kt:466\nSubagentUi.kt:1036\nTheme.kt:87\nTlsPin.kt:89\nTlsTrust.kt:99\nTts.kt:168\nTurnActions.kt:73\nTutorial.kt:455\nType.kt:28\nUi.kt:7201\nUpdate.kt:109\nViewModel.kt:7489\nWorkspaceInactive.kt:53\nWorkspacePaths.kt:44\nWorkspaceSort.kt:110\nWorkspaceTier.kt:81`
  .trim()
  .split("\n")
  .map((line) => {
    const idx = line.lastIndexOf(":");
    return [line.slice(0, idx), Number(line.slice(idx + 1))];
  });
/** 快照查表（selftest 可用 baselineFileLines 注入自己的合成快照）。 */
const BASELINE_FILE_LINES_MAP = new Map(BASELINE_FILE_LINES);

const countLines = (text) => {
  if (!text) return 0;
  let n = 0;
  for (let i = 0; i < text.length; i++) if (text.charCodeAt(i) === 10) n++;
  return text.endsWith("\n") ? n : n + 1;
};

/**
 * 解析白名单：`<文件名> | <理由>`；`#` 注释与空行跳过。
 * @returns {{entries: Map<string, string>, malformed: {line:number, text:string}[]}}
 */
function parseWhitelist(text) {
  const entries = new Map();
  const malformed = [];
  const lines = text.split("\n");
  for (let i = 0; i < lines.length; i++) {
    const raw = lines[i].trim();
    if (!raw || raw.startsWith("#")) continue;
    const parts = raw.split("|");
    const file = (parts[0] ?? "").trim();
    const reason = parts.slice(1).join("|").trim();
    if (!file || parts.length < 2 || !reason) {
      malformed.push({ line: i + 1, text: raw });
      continue;
    }
    entries.set(file, reason);
  }
  return { entries, malformed };
}

/** 极简 Kotlin 注释剥除（只剥行/块注释，字符串内的 `//` 不算；换行保留，行号不变）。 */
function stripKotlinComments(src) {
  let out = "";
  let i = 0;
  let blockDepth = 0;
  let inLine = false;
  let inString = false;
  let rawString = false;
  while (i < src.length) {
    const ch = src[i];
    const next = src[i + 1];
    if (inLine) {
      if (ch === "\n") {
        inLine = false;
        out += ch;
      } else out += " ";
      i++;
      continue;
    }
    if (blockDepth > 0) {
      if (ch === "/" && next === "*") {
        blockDepth++;
        out += "  ";
        i += 2;
        continue;
      }
      if (ch === "*" && next === "/") {
        blockDepth--;
        out += "  ";
        i += 2;
        continue;
      }
      out += ch === "\n" ? "\n" : " ";
      i++;
      continue;
    }
    if (inString) {
      if (rawString) {
        if (ch === '"' && next === '"' && src[i + 2] === '"') {
          inString = false;
          rawString = false;
          out += '"""';
          i += 3;
          continue;
        }
        out += ch;
        i++;
        continue;
      }
      if (ch === "\\") {
        out += ch + (next ?? "");
        i += 2;
        continue;
      }
      if (ch === '"') {
        inString = false;
        out += ch;
        i++;
        continue;
      }
      out += ch;
      i++;
      continue;
    }
    if (ch === '"' && next === '"' && src[i + 2] === '"') {
      inString = true;
      rawString = true;
      out += '"""';
      i += 3;
      continue;
    }
    if (ch === '"') {
      inString = true;
      out += ch;
      i++;
      continue;
    }
    if (ch === "/" && next === "/") {
      inLine = true;
      out += "  ";
      i += 2;
      continue;
    }
    if (ch === "/" && next === "*") {
      blockDepth = 1;
      out += "  ";
      i += 2;
      continue;
    }
    out += ch;
    i++;
  }
  return out;
}

/**
 * 跑一次 P1 + P2（不 `process.exit`：`--selftest` 要在同进程里断言退出码）。
 * @returns {{code:number, fails:string[], skipped:boolean, pure:number, total:number, ratio:string|null}}
 */
export function runCheck({
  repo,
  log = console.log,
  baselineFileLines = BASELINE_FILE_LINES_MAP,
  legacyCompat = false,
  baseline = null,
}) {
  const srcRel = legacyCompat ? COMPAT_SRC_DIR : SRC_DIR;
  const whitelistRel = legacyCompat ? COMPAT_WHITELIST_FILE : WHITELIST_FILE;
  const baselinePure = baseline ? baseline.pure : legacyCompat ? COMPAT_BASELINE_PURE_LINES : BASELINE_PURE_LINES;
  const baselineTotal = baseline ? baseline.total : legacyCompat ? COMPAT_BASELINE_TOTAL_LINES : BASELINE_TOTAL_LINES;
  const baselineLabel = baseline
    ? `${(((baselinePure / baselineTotal) * 100).toFixed(1))}%（${baselinePure}/${baselineTotal}）`
    : legacyCompat
      ? COMPAT_BASELINE_LABEL
      : BASELINE_LABEL;
  const fails = [];
  const say = (line) => log(line);
  const fail = (line) => {
    fails.push(line);
    say(`[platform-layer] FAIL ${line}`);
  };

  const srcDir = path.join(repo, srcRel);
  if (!fs.existsSync(srcDir) || !fs.statSync(srcDir).isDirectory()) {
    say(`[platform-layer] SKIP 缺 android 源码目录 ${srcRel}（诚实 SKIP，不是 PASS）`);
    return { code: 77, fails, skipped: true, pure: 0, total: 0, ratio: null };
  }
  const ktFiles = fs
    .readdirSync(srcDir)
    .filter((f) => f.endsWith(".kt"))
    .sort();
  if (ktFiles.length === 0) {
    say(`[platform-layer] SKIP ${srcRel} 下没有 .kt 文件（诚实 SKIP，不是 PASS）`);
    return { code: 77, fails, skipped: true, pure: 0, total: 0, ratio: null };
  }

  // ---------- 白名单 ----------
  const whitelistPath = path.join(repo, whitelistRel);
  let whitelist = new Map();
  if (!fs.existsSync(whitelistPath)) {
    fail(`缺 ${whitelistRel}（P1 需要登记表；每条必须带理由：\`<文件名> | <理由>\`）`);
  } else {
    const parsed = parseWhitelist(fs.readFileSync(whitelistPath, "utf8"));
    whitelist = parsed.entries;
    for (const m of parsed.malformed) {
      fail(`${whitelistRel}:${m.line} 条目格式坏（需 \`<文件名> | <理由>\`）：${m.text}`);
    }
  }

  // ---------- 扫描 ----------
  const scans = ktFiles.map((file) => {
    const text = fs.readFileSync(path.join(srcDir, file), "utf8");
    const code = stripKotlinComments(text);
    const imports = [];
    const lines = code.split("\n");
    for (let i = 0; i < lines.length; i++) {
      if (PLATFORM_IMPORT_RE.test(lines[i])) imports.push({ line: i + 1, text: lines[i].trim() });
    }
    return { file, lines: countLines(text), imports };
  });
  const platformFiles = scans.filter((s) => s.imports.length > 0);
  const total = scans.reduce((acc, s) => acc + s.lines, 0);
  const pure = scans.filter((s) => s.imports.length === 0).reduce((acc, s) => acc + s.lines, 0);

  // ---------- P1 导入棘轮 ----------
  let p1Hits = 0;
  for (const s of platformFiles) {
    if (whitelist.has(s.file)) continue;
    for (const imp of s.imports) {
      p1Hits++;
      fail(`P1 ${s.file}:${imp.line} 平台导入不在白名单（${whitelistRel}）：${imp.text}`);
    }
  }
  const whitelistFiles = new Set(whitelist.keys());
  const platformNames = new Set(platformFiles.map((s) => s.file));
  const stale = [...whitelistFiles].filter((f) => !platformNames.has(f));
  for (const f of stale) {
    say(`[platform-layer] NOTE 白名单条目当前无平台导入（可删，不判红）：${f}`);
  }
  say(
    `[platform-layer] P1 平台导入文件 ${platformFiles.length} / 白名单 ${whitelist.size} 条 / 越界命中 ${p1Hits}`,
  );

  // ---------- P2 占比棘轮 ----------
  const lineByFile = new Map(scans.map((s) => [s.file, s.lines]));
  let excluded = 0;
  for (const f of GENERATED_FILES) excluded += lineByFile.get(f) ?? 0;
  const pureAdj = pure - excluded;
  const ratioPct = total > 0 ? (pureAdj / total) * 100 : 0;
  say(
    `[platform-layer] P2 纯逻辑占比 ${ratioPct.toFixed(1)}%（${pureAdj}/${total}；总行 ${total}，纯行 ${pure}，` +
      `剔生成物/键表 ${excluded}）vs 基线 ${baselineLabel}`,
  );
  if (pureAdj * baselineTotal < baselinePure * total) {
    fail(
      `P2 纯逻辑占比跌破基线：${ratioPct.toFixed(1)}% < ${baselineLabel}` +
        `（纯行−生成物=${pureAdj}，总行=${total}；新增状态逻辑必须写进纯 Kotlin 文件而不是平台文件）`,
    );
    const snapshot = baselineFileLines;
    const deltas = [];
    for (const s of scans) {
      const base = snapshot.get(s.file) ?? 0;
      if (s.lines > base) deltas.push({ file: s.file, base, now: s.lines, delta: s.lines - base, platform: s.imports.length > 0 });
    }
    for (const [file, base] of snapshot) {
      if (!lineByFile.has(file)) deltas.push({ file, base, now: 0, delta: -base, platform: false });
    }
    deltas.sort((a, b) => Math.abs(b.delta) - Math.abs(a.delta));
    const grown = deltas.filter((d) => d.delta > 0);
    if (grown.length === 0) {
      say("[platform-layer] P2 增量文件：无（相对基线快照没有文件变长；跌破来自文件集差异或快照外新增）");
    } else {
      say("[platform-layer] P2 增量文件（相对基线快照 2026-12-18）：");
      for (const d of grown) {
        say(
          `[platform-layer]   +${d.delta} ${d.file}（${d.base}→${d.now}${d.platform ? "，平台文件计入分母" : "，纯文件"}）`,
        );
      }
      const deleted = deltas.filter((d) => d.delta < 0);
      if (deleted.length) {
        say(
          `[platform-layer] P2 减量文件 ${deleted.length} 个，合计 ${deleted.reduce((a, d) => a + d.delta, 0)} 行（净增 ${deltas.reduce(
            (a, d) => a + d.delta,
            0,
          )} 行）`,
        );
      }
    }
    say(`[platform-layer] P2 基线快照总行 ${baselineTotal} → 当前 ${total}（净 ${total - baselineTotal}）`);
  }

  if (fails.length) {
    say(`[platform-layer] FAIL（FAIL=${fails.length}）`);
    return { code: 1, fails, skipped: false, pure: pureAdj, total, ratio: ratioPct.toFixed(1) };
  }
  say(
    `[platform-layer] PASS（P1 越界 0；P2 ${ratioPct.toFixed(1)}% ≥ ${baselineLabel}；平台文件 ${platformFiles.length}）`,
  );
  return { code: 0, fails, skipped: false, pure: pureAdj, total, ratio: ratioPct.toFixed(1) };
}

// ---------- 自测：坏样本必须红，好样本必须绿 ----------
function selftest() {
  const tmp = fs.mkdtempSync(path.join(fs.realpathSync(process.env.TMPDIR ?? "/tmp"), "platform-layer-android-"));
  const repo = path.join(tmp, "pi-hub-android");
  const srcDir = path.join(repo, SRC_DIR);
  const whitelistFile = path.join(repo, WHITELIST_FILE);
  const pad = (lines) => `${Array.from({ length: lines }, (_, i) => `    val v${i} = ${i}`).join("\n")}\n`;

  // 合成样本：平台文件 100 行 + 纯文件 40 行 + 生成物 20 行 ⇒ (60−20)/160 = 25.0% ≥ 19.2%（基线绿）。
  const viewModelKt = `package dev.pi.hub\n\nimport androidx.lifecycle.AndroidViewModel\n${pad(97)}`;
  const runCollapseKt = `package dev.pi.hub\n\nfun collapseRunVisibility(open: Boolean) = open\n${pad(37)}`;
  const generatedKt = `package dev.pi.hub\n${pad(19)}`;

  const whitelistBaseline = [
    "# 合成白名单（selftest）",
    "ViewModel.kt | 合成平台文件：AndroidViewModel（测试用平台壳）",
    "",
  ].join("\n");

  const writeFiles = (opts = {}) => {
    fs.mkdirSync(srcDir, { recursive: true });
    fs.mkdirSync(path.dirname(whitelistFile), { recursive: true });
    fs.writeFileSync(path.join(srcDir, "ViewModel.kt"), opts.viewModelKt ?? viewModelKt);
    fs.writeFileSync(path.join(srcDir, "RunCollapse.kt"), opts.runCollapseKt ?? runCollapseKt);
    fs.writeFileSync(path.join(srcDir, "ProtocolGenerated.kt"), generatedKt);
    fs.writeFileSync(whitelistFile, opts.whitelist ?? whitelistBaseline);
  };

  // 合成快照：与合成样本同口径，便于断言「增量文件」打印（真仓快照见 BASELINE_FILE_LINES）。
  const syntheticBaseline = new Map([
    ["ViewModel.kt", 100],
    ["RunCollapse.kt", 40],
    ["ProtocolGenerated.kt", 20],
  ]);
  const run = (targetRepo = repo) => {
    const lines = [];
    const result = runCheck({ repo: targetRepo, log: (line) => lines.push(line), baselineFileLines: syntheticBaseline });
    return { ...result, out: lines.join("\n") };
  };

  let bad = 0;
  const expect = (name, result, want) => {
    const ok = result.code === want;
    console.log(`${ok ? "SELFTEST OK" : "SELFTEST FAIL"} ${name}（期望 rc=${want}，实际 rc=${result.code}）`);
    if (!ok) {
      bad++;
      for (const line of result.out.split("\n")) console.log(`  ${line}`);
    }
    return result;
  };
  const expectIncludes = (name, result, needle) => {
    if (result.out.includes(needle)) return;
    console.log(`SELFTEST FAIL ${name}（期望输出含 ${JSON.stringify(needle)}）`);
    bad++;
    for (const line of result.out.split("\n")) console.log(`  ${line}`);
  };
  const reset = () => {
    for (const f of fs.readdirSync(srcDir)) if (f.endsWith(".kt")) fs.rmSync(path.join(srcDir, f));
    fs.rmSync(whitelistFile, { force: true });
    writeFiles();
  };

  try {
    // 好样本 ①：基线（25.0% ≥ 基线；白名单命中且有平台导入）
    writeFiles();
    const baseline = expect("好样本：基线合成仓（P1 0 越界 + P2 ≥ 基线）", run(), 0);
    expectIncludes("好样本：基线输出含占比", baseline, "P2 纯逻辑占比 25.0%");
    expectIncludes("好样本：基线输出含 PASS", baseline, "[platform-layer] PASS");

    // 好样本 ②：白名单多留一条无平台导入的条目 ⇒ 不误红（只 NOTE）
    writeFiles({
      whitelist: `${whitelistBaseline}Lineage.kt | 测试：白名单多留但该文件没有平台导入（不应误红）\n`,
    });
    const extraWhitelist = expect("好样本：白名单多留无平台导入条目（不误红）", run(), 0);
    expectIncludes("好样本：无平台导入白名单条目只 NOTE", extraWhitelist, "NOTE 白名单条目当前无平台导入");
    reset();

    // 坏样本 ①：纯文件顶加 `import android.util.Log` ⇒ P1 红（不在白名单）
    fs.writeFileSync(
      path.join(srcDir, "RunCollapse.kt"),
      `import android.util.Log\n${runCollapseKt}`,
    );
    const pureInjected = expect("坏样本：纯文件注入 android 导入", run(), 1);
    expectIncludes("纯文件注入打印 file:line", pureInjected, "RunCollapse.kt:1");
    reset();

    // 坏样本 ②：往平台文件加 60 行 → 纯逻辑占比 25.0% → 18.2% 跌破 19.2% ⇒ P2 红
    fs.writeFileSync(path.join(srcDir, "ViewModel.kt"), `${viewModelKt}${pad(60)}`);
    const ratioDrop = expect("坏样本：平台文件加行致比值跌破基线", run(), 1);
    expectIncludes("比值跌破输出含增量文件", ratioDrop, "P2 增量文件");
    expectIncludes("比值跌破指向 ViewModel.kt", ratioDrop, "ViewModel.kt");
    reset();

    // 坏样本 ③：白名单外新文件命中平台导入 ⇒ P1 红
    fs.writeFileSync(
      path.join(srcDir, "BrandNewUi.kt"),
      `import androidx.compose.runtime.Composable\n${pad(10)}`,
    );
    const unlisted = expect("坏样本：白名单外新文件命中平台导入", run(), 1);
    expectIncludes("白名单外命中打印 file:line", unlisted, "BrandNewUi.kt:1");
    reset();

    // 坏样本 ④：白名单条目缺理由 ⇒ 1（表必须逐条带理由）
    writeFiles({ whitelist: "ViewModel.kt\n" });
    const noReason = expect("坏样本：白名单条目缺理由", run(), 1);
    expectIncludes("缺理由报格式坏", noReason, "条目格式坏");
    reset();

    // A4 批次4：--legacy-compat 合成 C 目录（独立白名单 + 独立基线），好样本绿/越界红
    const compatRepo = path.join(tmp, "compat-android");
    const compatSrc = path.join(compatRepo, COMPAT_SRC_DIR);
    const compatWhitelist = path.join(compatRepo, COMPAT_WHITELIST_FILE);
    fs.mkdirSync(compatSrc, { recursive: true });
    fs.mkdirSync(path.dirname(compatWhitelist), { recursive: true });
    const compatVm = `package dev.pi.hub\n\nimport androidx.lifecycle.AndroidViewModel\n${pad(97)}`;
    const compatPure = `package dev.pi.hub\n\nfun collapseRunVisibility(open: Boolean) = open\n${pad(37)}`;
    const writeCompat = () => {
      fs.writeFileSync(path.join(compatSrc, "ViewModel.kt"), compatVm);
      fs.writeFileSync(path.join(compatSrc, "RunCollapse.kt"), compatPure);
      fs.writeFileSync(compatWhitelist, "# C 合成白名单\nViewModel.kt | 合成 C 平台文件\n");
    };
    const runCompat = () => {
      const lines = [];
      const result = runCheck({
        repo: compatRepo,
        legacyCompat: true,
        baseline: { pure: 40, total: 140 },
        log: (line) => lines.push(line),
      });
      return { ...result, out: lines.join("\n") };
    };
    writeCompat();
    const compatGood = expect("好样本：--legacy-compat 合成 C 仓", runCompat(), 0);
    expectIncludes("C 样本输出含 C 占比", compatGood, "P2 纯逻辑占比 28.6%");
    fs.writeFileSync(path.join(compatSrc, "RunCollapse.kt"), `import android.util.Log\n${compatPure}`);
    const compatBad = expect("坏样本：--legacy-compat C 纯文件注入 android 导入", runCompat(), 1);
    expectIncludes("C 越界打印 file:line", compatBad, "RunCollapse.kt:1");
    writeCompat();

    // 缺 android 源码 ⇒ 77（诚实 SKIP，不是 PASS）
    const emptyRepo = path.join(tmp, "empty-android");
    fs.mkdirSync(emptyRepo, { recursive: true });
    expect("缺 android 源码目录", run(emptyRepo), 77);

    console.log(`SELFTEST ${bad === 0 ? "OK" : "FAIL"}（${bad} 组不符合预期）`);
    return bad === 0 ? 0 : 1;
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
}

// ---------- 入口 ----------
function parseArgs(argv) {
  const opts = { selftest: false, help: false, legacyCompat: false };
  for (const arg of argv) {
    if (arg === "--selftest") opts.selftest = true;
    else if (arg === "--legacy-compat") opts.legacyCompat = true;
    else if (arg === "-h" || arg === "--help") opts.help = true;
    else return { error: `未知参数：${arg}` };
  }
  return opts;
}

const parsed = parseArgs(process.argv.slice(2));
if (parsed.error) {
  console.error(`[platform-layer] ${parsed.error}`);
  console.error("用法：node scripts/platform-layer-check.mjs [--legacy-compat] [--selftest]");
  process.exit(2);
}
if (parsed.help) {
  console.log("用法：node scripts/platform-layer-check.mjs [--legacy-compat] [--selftest]");
  console.log("退出码：0 P1/P2 全过 / 1 有 FAIL / 77 缺 android 源码（诚实 SKIP）/ 2 用法错");
  process.exit(0);
}
if (parsed.selftest) process.exit(selftest());

process.exit(runCheck({ repo: REPO, legacyCompat: parsed.legacyCompat }).code);

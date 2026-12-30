#!/usr/bin/env node
/**
 * A4 批次4 双跑核对器（开发期只读；不参与 C 独立编译/测试）：
 * 逐文件核对旧 `app/src/main/java/dev/pi/hub` 与 C `legacy-compat/src/main/java/dev/pi/hub`：
 *   - 旧有而 C 无的文件：必须在 [EXCLUDED] 清单里；
 *   - C 有而旧无的文件：FAIL（C 不新增旧没有的源码）；
 *   - 逐字节相同的文件：列出计数；
 *   - 裁剪文件（减 UI）：C 保留的每个非空行必须逐行在旧文件出现（无新写/桩/生成表），
 *     并输出“旧 文件:声明 → C 文件:行”映射。
 * 退出码：0 全部对齐 / 1 有漂移。
 *
 * 用法：node legacy-compat/verify-mirror.mjs [--root <安卓仓根>] [--map]
 */
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const REPO = path.resolve(path.dirname(SELF), "..");
const argv = process.argv.slice(2);
const arg = (name, dflt) => {
  const i = argv.indexOf(name);
  return i >= 0 && argv[i + 1] ? argv[i + 1] : dflt;
};
const repo = path.resolve(arg("--root", REPO));
const oldDir = path.join(repo, "app/src/main/java/dev/pi/hub");
const cDir = path.join(repo, "legacy-compat/src/main/java/dev/pi/hub");

/** 刻意不迁入 C 的旧文件（UI/Compose 或仅被 UI 层消费、不在 ViewModel/Api/ProtocolPaths/ProtocolConst 调用链）。 */
export const EXCLUDED = new Set([
  "CodeBlockCopy.kt", "ComposerPanel.kt", "DialogScroll.kt", "DrawerSearch.kt", "DrawerTopBar.kt",
  "ExpandAnchor.kt", "FileBrowser.kt", "FirstRun.kt", "FollowGate.kt", "HostDirBrowser.kt", "ImageViewer.kt",
  "Insets.kt", "JumpControls.kt", "LiveSlot.kt", "MainActivity.kt", "Markdown.kt", "MenuPlacement.kt",
  "MessageMenu.kt", "PiConfigPanel.kt", "ProcessViewport.kt", "ProtocolGenerated.kt", "RunCollapse.kt",
  "SelectableText.kt", "ServerStatus.kt", "SessionActions.kt", "SettingsRegistry.kt", "ShareCard.kt",
  "ShareCardRender.kt", "Stats.kt", "SubagentPanel.kt", "SubagentUi.kt", "Theme.kt", "TouchTargets.kt",
  "TurnActions.kt", "Tutorial.kt", "Type.kt", "WorkspaceHeader.kt", "WorkspaceMenu.kt",
]);

if (!fs.existsSync(oldDir) || !fs.existsSync(cDir)) {
  console.error(`[verify-mirror] 缺目录：${oldDir} 或 ${cDir}`);
  process.exit(1);
}
const oldFiles = fs.readdirSync(oldDir).filter((f) => f.endsWith(".kt")).sort();
const cFiles = fs.readdirSync(cDir).filter((f) => f.endsWith(".kt")).sort();
const fails = [];
const identical = [];
const reduced = [];
const newInC = cFiles.filter((f) => !oldFiles.includes(f));
for (const f of newInC) fails.push(`C 出现旧工程没有的文件：${f}`);
const missingInC = oldFiles.filter((f) => !cFiles.includes(f));
for (const f of missingInC) if (!EXCLUDED.has(f)) fails.push(`旧文件既未迁入 C 也不在排除清单：${f}`);
for (const f of [...EXCLUDED].filter((f) => !missingInC.includes(f))) {
  fails.push(`排除清单条目实际上已在 C（清单过期）：${f}`);
}
if (fs.existsSync(path.join(cDir, "ProtocolGenerated.kt"))) {
  fails.push("C 不得复制第二份 ProtocolGenerated.kt（生成表只在 protocol-verifier）");
}

const declRe = /^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:internal\s+|private\s+|public\s+|suspend\s+|override\s+|inline\s+|const\s+|data\s+|sealed\s+|enum\s+|open\s+|abstract\s+)*(fun|class|interface|object|val|var)\s+(?:<[^>]+>\s*)?(?:[A-Za-z0-9_]+\.)?([A-Za-z0-9_]+)/;
const mapping = [];
for (const f of cFiles) {
  if (!oldFiles.includes(f)) continue;
  const oldText = fs.readFileSync(path.join(oldDir, f), "utf8");
  const cText = fs.readFileSync(path.join(cDir, f), "utf8");
  if (oldText === cText) {
    identical.push(f);
    continue;
  }
  reduced.push(f);
  const oldLines = oldText.split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
  const oldSet = new Set(oldLines);
  cText.split(/\r?\n/).forEach((line, i) => {
    const t = line.trim();
    if (t && !oldSet.has(t)) fails.push(`${f}:${i + 1} C 行在旧源码中不存在（疑似新写/桩）：${t.slice(0, 100)}`);
  });
  const oldRaw = oldText.split(/\r?\n/);
  cText.split(/\r?\n/).forEach((line, i) => {
    if (/^\s/.test(line)) return; // 只映射顶层声明/函数（对象内部成员由 object 本身代表）
    const m = line.match(declRe);
    if (!m) return;
    const kind = m[1];
    const name = m[2];
    const needle = line.trim();
    let oldLine = -1;
    for (let j = 0; j < oldRaw.length; j++) {
      if (oldRaw[j].trim() === needle) {
        oldLine = j + 1;
        break;
      }
    }
    mapping.push({ oldFile: f, oldLine, kind, name, cFile: f, cLine: i + 1 });
  });
}

if (argv.includes("--map")) {
  for (const m of mapping) {
    console.log(`${m.oldFile}:${m.oldLine} ${m.kind} ${m.name} -> ${m.cFile}:${m.cLine}`);
  }
}
console.log(
  `[verify-mirror] 旧 ${oldFiles.length} / C ${cFiles.length}；逐字节相同 ${identical.length}；裁剪 ${reduced.length}（${reduced.join(", ")}）；排除 ${missingInC.length}`,
);
if (fails.length) {
  for (const f of fails) console.error(`[verify-mirror] FAIL ${f}`);
  process.exit(1);
}
// 防静默丢：裁剪文件至少各保留 1 个声明
for (const f of reduced) {
  if (!mapping.some((m) => m.cFile === f)) {
    console.error(`[verify-mirror] FAIL 裁剪文件 ${f} 没有可映射声明`);
    process.exit(1);
  }
}
console.log("[verify-mirror] PASS（逐文件/逐行对齐；映射可用 --map 查看）");

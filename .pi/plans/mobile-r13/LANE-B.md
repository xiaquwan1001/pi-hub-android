# mobile-r13 · Lane B：思考行与工具行同一视觉规格

用户真机反馈 #1（截图 `/tmp/pi-hub-ui-r3/r13-baseline.png`）：过程组里工具行有专属图标 + 缩进 + 右侧度量 +
折叠箭头，思考行是 0 缩进裸文本「思考 1237 字」，看不出父子层级。

## 改动（只动 `app/src/main/java/dev/pi/hub/Ui.kt` + gate 追加断言）

| 位置 | 改动 |
|---|---|
| `Ui.kt:220-221` | 新增 `CHILD_METRIC_ALPHA = 0.72f`（子行度量比标签淡一档；不写魔法 alpha 字面量，符合 `docs/UI-CONVENTIONS.md §1`） |
| `Ui.kt:2475-2482` | `ProcessReasoning` 的 KDoc 更新为「与工具行同一视觉规格」，不再写「缩进比工具卡浅一层」 |
| `Ui.kt:2501-2531` | 标签行从 `Row` 换成 `Column`：加与 `ToolRow` 同款的 `.drawBehind` 1px 顶端淡线（`c.outline.copy(alpha = 0.5f)`）+ `.padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 5.dp)`；行内新增 `Icons.Outlined.Psychology` 13dp 图标 + 7dp 间距；标签 `思考` 11sp → **12sp + FontWeight.Medium**（= 工具行名称规格）；度量 `${text.length} 字` 保持 11sp，颜色 `c.outline` → `c.secondary.copy(alpha = CHILD_METRIC_ALPHA)`；折叠箭头 tint `c.outline` → `c.secondary`（= 工具行箭头） |
| `Ui.kt:2550` | 思考正文 `padding(top = 2.dp)` → `padding(start = 20.dp, end = 4.dp, top = 2.dp)`（= `ToolRow` 展开内容 `Column(Modifier.padding(start = 20.dp))`） |
| `Ui.kt:2554-2557` | 「全文」`TextButton` 的 `contentPadding` 从 `0.dp` 改为 `start = 20.dp`，与正文同左边界 |
| `.pi/plans/mobile-r13/gate.sh` `lane_b()` | **只追加** B6/B7/B8（既有 B0–B5 一字未改） |

未改：`ProcessItem`（组头卡 + 9dp 组体 + 竖线）、`ToolRow`、`ViewModel` 的 `processLabel/processRunningLabel`、
`REASONING_COLLAPSE_CHARS / REASONING_COLLAPSED_LINES`。lane A 的 launcher 段、lane C 的去重分支/气泡/缓存/API 都没碰。

## 折叠语义逐字保留（gate B4 / check-ui 25b 都查）

`override`（手点优先）、`autoShownOnce`（流式中自动展开且结束后不自动收起）、长思考默认折
`REASONING_COLLAPSED_LINES` 行 + 「全文」按钮、点正文 `onCollapse`（收起整组）——变量与回调完全没动，
只是把外层 `Row` 换成 `Column`（为了分隔线 + 内边距），`toggle` 仍是 `override = !expanded`。

## 为什么这样对齐

1. 层级链现在是 **组头（有底色圆角卡，13sp Medium，图标 15dp）> 子行（8dp 缩进，13dp 图标，12sp Medium）>
   展开正文（20dp 缩进，13sp/12sp 正文）**，两类子行共用同一条竖线容器和同款 1px 顶线，扫读时能一眼看出
   「思考」和工具调用是同级兄弟、都不是组头。
2. 度量（`N 字`）与工具行右侧的「完成 · 850ms」同一档 11sp，但用 `secondary @ 0.72` 而不是原来的
   `c.outline`——`outline`（浅色 #E4E6EB / 深色 #262D3B）当文字色几乎看不见，字数等于没显示；
   现在既「比标签淡」又读得清。
3. 分隔线用的是 `ToolRow` 现成那行 `drawRect(color = c.outline.copy(alpha = 0.5f))`，纯样式对齐，
   同时让 `mobile-r3/check-ui.sh` 第 31 条「思考行…`color = c.outline`（度量降权）」的既有断言继续成立
   —— 那条 r3 断言要求 `ProcessReasoning` 正文里出现 `fontSize = 11.sp, color = c.secondary` 与
   `color = c.outline` 两个字符串：前者由新度量行提供，后者由同款分隔线提供。**没有改 r3 门的任何断言。**

## 验证（本机，2026-12-07）

| 检查 | 命令 | 结果 |
|---|---|---|
| lane B 门 | `bash .pi/plans/mobile-r13/gate.sh --lane B` | **exit 0**，PASS B1–B8，FAIL=0 SKIP=0（改前 B1/B2 FAIL，exit 1） |
| r3 UI 门 | `bash .pi/plans/mobile-r3/check-ui.sh` | **exit 0**，PASS 1–33，fails=0 skips=0 |
| 单测 | `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL**，`tests=257 failures=0 skipped=0`（26 个 XML 结果文件，全部既有用例，本 lane 未新增单测——纯排版改动没有可单测的逻辑） |
| 构建 | `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**，APK `18,844,221` 字节（19:04:28 产出，晚于 Ui.kt 19:04:18 的最后一次编辑） |
| 资源槽 | `~/host-budget/build-slot take/drop pi-hub-android:r13-B --jobs 6` | 已 take 并 **drop**（`DROP 190422-1751137-pi-hub-android_r13-B`） |

未跑真机（按 lane 约定，adb 归 L0 独占）；未 `git add` / 未 commit。

## 真机验收建议（给 L0）

`/tmp/pi-hub-ui-r3/r13-B-reasoning.png`：同一屏里应能看到「思考」行与工具行的图标左边缘、标签基线、
右侧箭头在同一条竖线上；「思考 1237 字」不再是 0 缩进的裸文本；展开后正文比「思考」标签再右移 12dp。

## 风险

- 思考行是组体第一个子行时会多一条 1px 顶线（紧贴组头卡下沿），密集时会显得多一道线；若 L0 觉得碍眼，
  把 `.drawBehind` 那 4 行删掉即可，但**需要同时把度量色改回 `c.outline`**，否则 `check-ui.sh` 31 会红。
- 图标沿用了组头同一个 `Icons.Outlined.Psychology`（组头 15dp / 子行 13dp），一屏里同图标出现两次是回归点；
  若用户觉得重复，换 `Icons.Outlined.Lightbulb` 之类只改一行（gate B1 认任何非箭头图标）。

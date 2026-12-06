# REPORT — A2（android lane）· 第九批跨端一致性（r9-consistency）

日期：2026-12-06 ｜ 依据：`.pi/plans/consistency-audit/AUDIT.md` + `.pi/plans/r9-consistency/PLAN.md`
设备：`MDX5T20730009849`（华为 ELS-AN00，无锁屏密码，adb 独占）
被测包：`dev.pi.hub` **0.5.0 / versionCode 6**（`dumpsys package` 实测，release 签名）
截图目录：`/tmp/pi-hub-ui-r9/`（14 张）

## 0. 数字结论

- 本批 A2 8 项全落地 + L0 追加的推理强度文案表：**9 项**。
- `check-ui.sh`：旧 1–16 段不动，新增 17–21 **5 条** → `fails=0 skips=0`；5 条各用坏样本证红后还原（`sha256sum` 前后一致，见 §4）。
- 单测：`FormatTimeTest` **5 个 @Test**（`formatTimeRel` 4 条 + `formatDurationLabel` 1 条），`testDebugUnitTest` 绿。
- 构建：`assembleDebug` + `testDebugUnitTest` + `scripts/release-android.sh` 均 BUILD SUCCESSFUL；最终装机 release APK sha256 `c5c5fc41…`（推理文案修正后重打；debug 产物随后重建，用于 gate 的 APK 新鲜度检查）。
- 套件根 gate：`bash .pi/plans/mobile-r3/gate.sh --lane all` → **fails=0 skips=0 RESULT: PASS**。

## 1. 逐项落点

| # | 项 | 落点（file:line） | 真机证据 |
|---|---|---|---|
| P0-1 | 会话长按菜单 = 5 项（重命名 / 复制为新分支 / 导出会话（HTML）/ 压缩上下文 / 多选） | `Ui.kt:1232-1241`（`SessionTarget.actions`）+ `RenameSessionDialog`（`Ui.kt:3497`）+ `ViewModel.kt:1212 renameSession` / `1232 compactSession` / `1245 forkSession` / `1163 exportSession` + `Api.kt:717 compact` | `r9-04-session-menu.png`（5 项逐行可见） |
| P1-2 | 工具卡「完成 · 耗时」/「失败」红 / 参数段 | `Api.kt:103 toolArgs`、`105 isError`、history `toolCalls[].args` 与 `toolResult.durationMs/isError` 并回（`Api.kt:536-585`）；SSE `ViewModel.kt:1440-1460`（`tool_end` 存 isError/durationMs）+ `tool_start` 存 toolArgs；`Ui.kt:2341-2380`（折叠态右侧状态色 + 展开「参数 / 输出」两段） | `r9-13-tools-expanded.png`（完成 · 22ms / 1.0s / 1m48s）、`r9-19-tool-args-label.png`（参数）、`r9-21-tool-output-label.png`（输出）、`r9-24-tool-fail.png`（**失败 · 85ms**，红） |
| P1-3 | 深色 token 对齐网页 | `Theme.kt:46-60`：bg `#0f1115` / surface `#151922` / surfaceVariant `#1b2130` / outline `#262d3b` / primary `#5aa9ff` / secondary `#97a0b3` / onBackground `#e6e9ef` / userBubble `#1c2a44` / danger / success 不变 | `r9-08-chat-topbar.png`、`r9-13-tools-expanded.png`（网页同色系冷灰蓝三层底） |
| P1-6 | 顶栏副行 `cwd · model · status` + 连接状态点 | `Ui.kt:1321-1384`（`ChatTopBar(st,...)`，`pathDisplayLabel` + `serverStatusColor`，状态点 7dp，流式中追加 10dp spinner） | `r9-08-chat-topbar.png` / `r9-13-*`（`~/pi-plugins · ustc-dsf · 空闲` + 绿点） |
| P1-8 | 会话行相对时间 | `Ui.kt:2531 formatTimeRel`（纯函数，与 `web/app.js formatTime` 同口径）+ `Ui.kt:3628-3645`（预览行右对齐 11sp） | `r9-02-drawer-reltime.png`（刚刚 / 45 分钟前 / 1 小时前 / 5 分钟前） |
| P1-12 | 思考块「N 字」 | `Ui.kt:2270-2295`（`思考过程` 右对齐 `N 字`，11sp） | `r9-09-thinking-count.png`（思考过程 2441 字 / 624 字） |
| P2-12-2 | Popup 随列表滚动销毁 | `Ui.kt:2906-2910`（`LaunchedEffect(listState.isScrollInProgress)` → `onListScroll`；调用点 `Ui.kt:1067` `sheetTarget = null`） | `r9-04`（菜单开）→ `r9-06-scroll-menu-gone.png`（滚动后 `uiautomator dump` 中「重命名」计数 0） |
| P1-13 | 文案统一（安卓侧） | `Ui.kt:2274 思考过程`、`3451 速率`、`3452 缓存命中`、`3466 平均速率`；L0 追加：`Ui.kt:3805-3813 reasoningLabel` = 关/极简/低/中/高/极高/最大 | `r9-23-reasoning-levels.png`（7 项下拉逐项可见） |

## 2. 最终文案表（两端逐项对齐；安卓侧本批落地）

| 概念 | 安卓（本仓） | 网页（W2 同步口径） | 状态 |
|---|---|---|---|
| 思考块标题 | `思考过程`（流式无正文时 `思考中…`） | `思考过程` / `思考中…` | 一致 |
| 缓存字段 | `缓存命中` | `缓存命中`（原 `缓存`） | 一致 |
| 速率字段 | `速率`（本地估算 `平均速率`） | `速率` | 一致 |
| 推理强度（7 项，逐项同表） | `关 / 极简 / 低 / 中 / 高 / 极高 / 最大` | `关 / 极简 / 低 / 中 / 高 / 极高 / 最大` | 一致（本批安卓改 `off→关`、`minimal→极简` 两处） |
| 工具卡状态 | `完成 · 45ms` / `失败 · 85ms`（无耗时只给 `完成`/`失败`） | 同 | 一致 |
| 工具卡分段 | `参数` / `输出` | `参数` / `输出` | 一致 |

## 3. 命令与输出

```
bash .pi/plans/mobile-r3/check-ui.sh                 # 旧 1–16 段不动 + 新 17–21
  ... PASS 17/18/19/20/21 ; fails=0 skips=0
build-slot run pi-hub-android:ui-r9 --jobs 6 -- ./gradlew :app:assembleDebug :app:testDebugUnitTest
  BUILD SUCCESSFUL（release: bash scripts/release-android.sh → BUILD SUCCESSFUL + 签名校验通过）
adb -s MDX5T20730009849 install -r app-release.apk  → Success
adb -s MDX5T20730009849 shell dumpsys package dev.pi.hub | grep versionName → 0.5.0 (versionCode=6)
bash .pi/plans/mobile-r3/gate.sh --lane all         # 套件根
  [gate] fails=0 skips=0 ; [gate] RESULT: PASS
```

`build-slot drop`：两次 `run` 结束后槽位已由 `run` 自身释放，`drop` 报「找不到槽位」（按任务说明忽略）。

## 4. 坏样本证明（每条断言先红后还原）

| 断言 | 坏样本（就地改一处） | 结果 | 还原 sha256 |
|---|---|---|---|
| 17 | `SheetAction("重命名")` → `("重命名X")` | `FAIL 17 … 缺: "重命名"` | Ui.kt `ebbc57b9…` 前后一致 |
| 18 | `val isError: Boolean = false` → `true` | `FAIL 18 … 缺: Api.isError` | Api.kt `454ce24e…` 一致 |
| 19 | `fun compactSession(` → `fun compactSessionX(` | `FAIL 19 … 缺: fun compactSession(` | ViewModel.kt `323536f6…` 一致 |
| 20 | `background = Color(0xFF0F1115)` → `0xFF0F1116` | `FAIL 20 … 缺: bg#0f1115` | Theme.kt `85028a2f…` 一致 |
| 21 | `internal fun formatTimeRel(` → `…RelX(` | `FAIL 21 相对时间纯函数/单测缺失` | Ui.kt `ebbc57b9…` 一致 |

脚本：`/tmp/r9-badsample.sh`（cp 备份 → python 替换一处 → 跑 check-ui → 还原 → `sha256sum` 比对）。

## 5. 截图清单（`/tmp/pi-hub-ui-r9/`，14 张）

| 文件 | 证明 |
|---|---|
| `r9-02-drawer-reltime.png` | P1-8 会话行相对时间（刚刚 / 45 分钟前 / 1 小时前 / 5 分钟前） |
| `r9-04-session-menu.png` | P0-1 长按菜单 5 项 |
| `r9-06-scroll-menu-gone.png` | P2-12-2 滚动后菜单消失（dump 中「重命名」=0） |
| `r9-08-chat-topbar.png` | P1-6 副行 + 状态点；P1-3 深色底 |
| `r9-09-thinking-count.png` | P1-12「思考过程 2441 字」 |
| `r9-11-tools-expanded.png` / `r9-13-tools-expanded.png` | P1-2「完成 · 22ms / 1.0s / 1m48s」 |
| `r9-15-tool-args-output.png` | 展开工具卡（输出段） |
| `r9-17-tool-args.png` / `r9-19-tool-args-label.png` | 展开工具卡的「参数」段 |
| `r9-21-tool-output-label.png` | 展开工具卡的「输出」段 |
| `r9-23-reasoning-levels.png` | 推理强度 7 项：关/极简/低/中/高/极高/最大 |
| `r9-24-tool-fail.png` | P1-2 失败态「失败 · 85ms」红字 |
| `r9-25-fail-args.png` | 失败工具卡展开后的输出（`Command exited with code 1` 红字） |

对应 `uiautomator dump` 原件：`r9-03-menu.xml`（5 个菜单项）、`r9-05-scrolled.xml`（菜单消失）、`r9-10/12/14/16/18/20.xml`（工具卡与参数/输出段）、`levels.xml`（7 档强度）、`scan.xml`（**`失败 · 85ms`**）。

## 6. 未解项 / 备注

- 无阻塞项。两点口径说明：
  1. P2-12-2 的「滚动销毁」在当前 `Popup(focusable=true)` 下与「点外部关闭」叠加：滚动/list 移出都会关；本批只保证结果，不去区分是哪条路径触发的，避免改掉既有失焦语义。
  2. 「失败」样本取自历史会话 `01a2495e…` 的 `toolResult.isError=true`（耗 85ms）；本批**未新起回合**（避免真实网关开销），实时 `tool_end` 的 isError/durationMs 透传由 `ViewModel.kt:1440-1460` 静态断言 + 同字段历史路径真机证明。
- 深色 token 只覆盖暗色主题（网页写死 `color-scheme: dark`，浅色端两端都未采集，与 AUDIT §C 同口径）。
- 设备时间/相对时间按组合时刻计算，不做分钟级自动刷新（与网页一致，网页也只在渲染时计算）。

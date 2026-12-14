# L-A 报告：安卓 `I-1 ↑ 最早` 落点 + `I-5 收起本轮`（client-intent-r1）

仓：`/home/xuqianhui/pi-hub-suite/pi-hub-android`（git master，开工时 `git status --short` = 干净，
`da68d92 feat(prefs): 工作区三键按主机分域 …`；收工时工作区里另有 **L-P lane** 的
`.github/workflows/ci.yml` / `protocol.lock.json` / `scripts/gate.sh` / `docs/PROTOCOL-SYNC.md` /
`scripts/protocol-check.mjs` —— 不是本 lane 写的，本 lane 一字未碰）。

## 1. 改了什么（文件域：4 个，全部在任务书白名单内）

| 文件 | 改动 | file:line（收工时） |
|---|---|---|
| `app/src/main/java/dev/pi/hub/Ui.kt` | ① `MainScreen` 里旧的左下浮动 `↑ 最早` pill **整体删除**（`Alignment.BottomStart` + `st.historyTruncated`） | 原 `1173-1208`（现无） |
| 同上 | ② `MessageList`：新增 `I-5` 的三件状态（本轮 key / 本轮过程组 / 本轮 index 区间）+ `showCollapseRun` | `2473-2501`（`currentTurnKey` 2475、`runRange` 2483、`showCollapseRun` 2492） |
| 同上 | ③ `MessageList` 根从 `Box` 变 `Column`：顶部是 `// intent:I-1` 的**占位整条**（`TopCenter` + `fillMaxWidth().padding(12.dp)`、不浮动不压内容），其下才是原来的 `Box(Modifier.weight(1f))`（LazyColumn + ChatScrollBar 原样，仅随嵌套 +4 缩进） | `2503-2540` |
| 同上 | ④ `MessageList` 内新增 `// intent:I-5` 的 **bottom × start 浮动 pill「收起本轮」**（`contentDescription = "收起本轮过程"`，12sp），点击 = 原子三步 | `2682-2716` |
| `app/src/main/java/dev/pi/hub/RunCollapse.kt`（新） | 纯函数 `collapseRunVisibility`（20 行）/ `collapseRunLanding`（35 行），无 Android 依赖，KDoc 照 `ProcessExpand.kt` 风格 | 20 / 35 |
| `app/src/test/java/dev/pi/hub/RunCollapseTest.kt`（新） | landing 6 例 + visibility 2 例 = **8 条** | — |
| `.pi/plans/mobile-r3/check-ui.sh` | **只在 `rm -f "$UI_ALL"` 之前追加** `#89`/`#90` 两段（+117 行），既有断言一字未改，最大编号 88 → 90 | 追加段 |

### `I-1` 语义核对（只改落点，未改判据）

- 可见性判据原样：`if (st.messages.isNotEmpty() && st.historyTruncated)`。
- 置灰/文案原样：`enabled = !st.loadingOldest && !st.loadingMoreHistory && overGate == null`、
  `st.oldestOverGateNote`、`"↑ 最早（会话过长）"` / `"↑ 最早"`、`contentDescription = overGate ?: "一键回到最早"`。
- 落点：消息区**之上**的占位整条（`Alignment.TopCenter`），`fillMaxWidth().padding(12.dp)`，**无** `.align(...)`。
  因此 R1（上意图锚顶）+ R3（view 级不压内容）成立；与 `I-5` 的 `bottom × start` 不同槽 ⇒ R2 不冲突。

### `I-5` 动作（严格按 INTENT.md §3.2，代码在 `Ui.kt:2697-2710`）

```kotlin
expandJob.value?.cancel()                              // ① 取消在途逐组补偿
val turnKey = currentTurnKey ?: return@TextButton
collapsedTurns[turnKey] = true                         // ② 本轮记折叠（与 toggleGroup 同一张表）
runGroups.forEach { expandedGroups[it.key] = false }   //    本轮**所有**过程组写折叠（不新造状态）
val range = runRange ?: return@TextButton              // ③ 回锚：只用 index 口径
val target = collapseRunLanding(range.first, range.second,
        listState.firstVisibleItemIndex, listState.layoutInfo.visibleItemsInfo.size) ?: return@TextButton
scope.launch { runCatching { listState.scrollToItem(target, 0) } }   // 一次性，不 animate
```

`reverseLayout` 口径已复核代码（`reversed = display.asReversed()`，`Ui.kt:2005`；`reverseLayout = true`，`Ui.kt:2573`）：
`runRange.first`（该轮最小 index）= 本轮**底部/最新**端，`runRange.second`（最大 index）= **顶部/最旧**端，
与 INTENT.md §3.3 的入参定义一致。可见性不看 streaming（`collapseRunVisibility` 只吃一个 Boolean，
入参由 `resolveGroupExpanded` 逐组算出）。

未动：`FollowGate` / `requestSnapBottom` / `buildDisplayItems` / `ProcessExpand` / `toggleGroup` 的 growth 补偿通道
（`git diff` 里这些区域只有随嵌套的缩进位移，无逻辑改动）。

## 2. 门读数（本 lane 亲跑）

| 门 | 命令 | 读数 |
|---|---|---|
| check-ui | `cd pi-hub-android && bash .pi/plans/mobile-r3/check-ui.sh` | `PASS 行 = 102`、`fails=0 skips=0`、rc=0、最大编号 **#90** |
| fast gate | `bash scripts/gate.sh --fast` | `FAIL=0 SKIP=0`、`[android-gate] PASS（mode=fast FAIL=0 SKIP=0）`、rc=0（含 L-P 的 `protocol-check` 4/4 PASS） |
| 单测 | `export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk && slots run pi-hub-android:ci-r1-la --jobs 6 -- ./gradlew :app:testDebugUnitTest --console=plain` | `tests=788 failures=0 errors=0 skipped=0`（结果 XML 汇总）；`RunCollapseTest` = 8 条 |

> 基线口径说明：任务书/PLAN 写基线 **776**，本 lane 实测 **788 − 8(新) = 780**。差 4 条在**开工前的工作树**上
> 就存在（本 lane 只加了 8 条；`git status` 开工时干净 ⇒ 不是本 lane 引入）。留作父会话核对口径。

## 3. 阴性控制（3 条，逐条实测红 + 字节级复原）

复原证据：注入前 `sha256sum` 存档，复原后 `sha256sum -c` = `OK`；`git diff --stat` 的
`app/src/main/java/dev/pi/hub/Ui.kt | 392 ++++----` 行数与注入前**完全一致**。

| # | 注入 | 实测红（原文） | 复原 |
|---|---|---|---|
| a | `I-1` 块改回浮动底部：`Box(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))`（删掉 `fillMaxWidth` + `contentAlignment = Alignment.TopCenter`） | `FAIL #89 I-1 落点缺: I-1 块里还有底部锚点 Alignment.BottomStart（上意图贴底 = 违反 R1） I-1 块还在用 .align(...) 当浮动 pill（view 级压内容 = 违反 R3） I-1 块不是 TopCenter 的顶部整条 I-1 块不是占位整条（缺 fillMaxWidth + 12dp 内边距）` ⇒ `fails=1` | `Ui.kt: OK`，`check-ui` 回 `fails=0 skips=0` |
| b | 把「整轮一次写折叠」换成逐组循环：`runGroups.forEach { toggleGroup(it.turnKey, it.key, expandedGroups[it.key] == true) }`（**保留** `collapsedTurns[turnKey] = true`，只删 `expandedGroups[it.key] = false`） | `FAIL #90 I-5 收起本轮缺: 动作第②步没把本轮**所有**过程组写折叠 pill 用逐组 toggleGroup 循环代替整轮一次收起（整轮重排下逐组补偿无意义）` ⇒ `fails=1` | `Ui.kt: OK`，`fails=0 skips=0` |
| c | `collapseRunLanding` 恒返回底部端：函数首行插 `if (turnFirstIndex >= 0) return turnFirstIndex` | `RunCollapseTest > 视口偏本轮顶部时回到顶部端 FAILED`、`本轮整体在视口上方时取最近的一端 FAILED`、`没有可回锚的轮时返回 null FAILED` ⇒ `BUILD FAILED` | `RunCollapse.kt: OK`，全量单测回 `tests=788 failures=0 errors=0` |

## 4. 单测矩阵（`RunCollapseTest`，8 条）

landing（6）：
1. 视口偏本轮底部 → 底部端（`(10,40,12,5) → 10`）；
2. 视口偏本轮顶部 → 顶部端（`(10,40,35,5) → 40`）；
3. 两侧等距 → 底部端（`(10,20,13,5) → 10`）；
4. 整轮被视口包含 → 底部端（`(10,12,5,20) → 10`）；
5. 无轮 → `null`（`(-1,5,…)`、`(8,3,…)`）；
6. 本轮整体在视口上方 → 取离视口最近的一端（`(10,13,20,5) → 13`）。
visibility（2）：有展开态组 → `true`；无 → `false`。

## 5. check-ui 新增两条判据（谓词）

- **#89**：`awk` 抽 `MessageList` 函数体（`private fun MessageList(` → 首个 `^}`），再抽 `// intent:I-1` → 首个
  `LazyColumn(` 之间的窗口（= 顶部整条，天然证明「在消息列表之外」）。窗口内断言：无
  `Alignment.BottomStart/BottomEnd/BottomCenter`、无 `.align(`、有 `contentAlignment = Alignment.TopCenter`、
  有 `Modifier.fillMaxWidth().padding(12.dp)`、可见性判据/置灰语义/`oldestOverGateNote`/`↑ 最早` 原样；
  另加全文件「`"↑ 最早` 文案字面量只出现 1 处」⇒ 旧左下浮 pill 删净。
- **#90**：抽 `// intent:I-5` → `Text("收起本轮"` 之间的 pill 块。断言 `.align(Alignment.BottomStart)`、
  无 `Alignment.TopStart/TopCenter/TopEnd`、`if (showCollapseRun)`、三步各自的字面量
  （`expandJob.value?.cancel()` / `collapsedTurns[turnKey] = true` / `expandedGroups[it.key] = false` /
  `collapseRunLanding(` / `scrollToItem(target, 0)`）、**无** `animateScrollToItem`、**无** `toggleGroup(`、
  三步**行号顺序**（取消 < 折叠 < 回锚）；再断言 `MessageList` 体内有 `collapseRunVisibility(`、
  `buildTurns(st.messages).lastOrNull()?.first`、`hits.first() to hits.last()`；`RunCollapse.kt` 两条纯函数
  + index 入参 + 无像素词（`density/.dp/heightPx/offsetPx`）+ `RunCollapseTest` 7 条用例名在册。

## 6. 遗留风险 / 需父会话裁决的点

1. **单测基线读数不一致**：PLAN/任务书写 776，实测「我的 8 条之前」= 780（见 §2 注）。本 lane 未改任何既有测试，
   建议父会话以 `tests=788 failures=0` 为准并更新台账。
2. **加载圈与 I-1 条的空间关系**：`MainScreen` 里 `st.loadingHistory` 的 16dp 顶中圈（`Ui.kt:1167-1172`）
   仍叠在整个内容区顶部；`I-1` 条现在在 `MessageList` 顶部占位，两者**可短暂共存**（都在「historyTruncated +
   loadingHistory」时），圈会压在条的上方中央。任务书禁止改其他 Ui 行为，故未动；如需彻底分离，留下一轮裁决。
3. **`I-5` 的 `currentTurnKey` 对空会话**为 `null` ⇒ pill 不显示（`runGroups` 空）。
4. 真机取证未做（PLAN §6 允许本批只做 `check-ui` + 单测；设备动作留给父会话统一）。

verdict: PASS（`I-1` 落点 + `I-5` 收起本轮 + 纯函数/8 条单测 + check-ui #89/#90 全绿；三条阴性控制逐条实测红且字节级复原）

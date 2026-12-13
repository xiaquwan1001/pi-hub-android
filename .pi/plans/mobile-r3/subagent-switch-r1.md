# subagent-switch-r1（dispatch-r4 lane A3）：子代理视图内 a→b 就地切换 + steer 缝

> 日期：2026-12-13（dispatch-r4，见 `.pi/plans/dispatch-r4/PLAN.md` §0 约束 + §2 共同规格 + §3 steer 缝 + §4 判据）
> 用户原话：「对于一个会话的子代理，现在已经有只读面板了，但是没有子代理间的切换功能：从 subagent a 到 b，
> 必须先返回父，然后进入 b。考虑利用侧边栏会话列表那样的布局，让子代理能列表能选择和切换。并为后续
> subagent 的 steer 接口接线。」

## 1. 布局形状（一句话 + 关键尺寸）

**页头 52dp（← 返回父会话 / 标题「子代理 · label」+ meta / 右侧 steer 缝）→ 只读提示行 11sp → 可切换列表（页头下面
一行 `LazyRow`，行 168dp×44dp、横滑、行 = label 13sp + `状态 · agent · N 步` 10sp、选中行 `surfaceVariant` 底 + 3dp
主色竖条、在跑 12dp 转圈、`childSessionId` 缺失置灰且在副标题后补「· 子会话未落盘」）→ 正文 `Box(weight(1f))` 只读会话
正文**全在同一个 `Column` 纵流里，列表不进覆盖层**，所以标题/AI 工作状态一个字都遮不到（A2 的老问题）。**

空清单（`agents[]` 为空 / 旧服务端没这个字段）时列表位置只画一行空态文案「没有可切换的子代理（旧服务端没有
agents[]，或这个会话还没派出子代理）。」，正文照旧走原有的一句话/加载态。

## 2. 切换语义（实测读数）

一次 a→b 点击的**唯一**执行路径（`ViewModel#switchSubagentSession` → `showSubagentChild`）：

```
stopSubagentPoll()            // subagentPollJob?.cancel(); subagentPollJob = null
subagentViewToken = plan.token // 世代号只增（nextSubagentToken）
subagentPollJob = viewModelScope.launch { pollSubagentChild(childId, parent, token) }   // 全仓唯一 launch 点
```

读数（两条口径，互相对照）：

| 口径 | 读数 |
|---|---|
| 静态（真实 VM 代码） | `stopSubagentPoll()` 在切换路径上**恰好 1 处**（`showSubagentChild` 体内，switch 直接委托它）；`viewModelScope.launch { pollSubagentChild(` 全文件**唯一 1 个**启动点 ⇒ 不存在第二条轮询 |
| JVM 仿真（`SubagentRunsTest`「切换仿真」用例，真实 `subagentChildSwitchPlan`/`nextSubagentToken` 当决策源） | 旧定时器被清 **1** 条、切换后同时在跑的循环 **1** 条（无双轮询）、`child-b` 的 history 请求 **1 次**、a 的循环（token 1）晚到回包 **0 次**被接受、再点当前行（b）后 cancel 计数与请求计数**均不增** |
| 世代号 | 打开 a：token=1；点 b：`subagentChildSwitchPlan(previousToken=1)` ⇒ token=**2**；`pollSubagentChild` 每轮先 `if (token != subagentViewToken) return`，另一行迟到的回包永远不落地；`closeSubagentSession` 也 +1 |
| 不动父会话 | switch 函数体内无 `currentId =`（check-ui 的逐函数体 awk 断言）；没有 `close/openSubagentSession`；`state.subagentView` 之外零改动 ⇒ 父会话 `messages`/刻度/草稿/SSE 一概不碰 |
| 正文滚顶 | `LaunchedEffect(view.token) { listState.scrollToItem(0) }`（token 变 = 换了行，滚动位置不继承） |
| 退出 | `← 返回父会话`（`contentDescription = "返回父会话"`，BackHandler 同）+ `closeSubagentSession()` 里 `stopSubagentPoll()` + 世代号 +1 ⇒ 所有轮询清零 |

## 3. steer 缝（只做缝，不实现服务端）

- `SubagentRuns.kt#subagentSteerPlan(capabilities, runId, text)` → `SubagentSteerPlan(ok, method, path, body, reason)`：
  先拦坏入参（`bad_run_id` / `empty_text`），再判能力位 `SUBAGENT_STEER_CAPABILITY = "subagent-steer"`（`caps` 归一成
  trim+小写后比较），缺位 ⇒ `ok=false, reason="server_no_steer"`；含位 ⇒ `POST /v1/subagents/<runId>/steer`，
  body `{"text":"..."}`（自带最小 JSON 转义，纯函数不碰 org.json 真桩）。
- UI：`SubagentUi.kt#SubagentSteerStub` = 页头右侧 `TextButton(enabled = false)`，两行 12sp「steer」+ 9sp
  「服务端未接线」；`onClick = {}`，**SubagentUi.kt 内没有 `ensureApi(` / `historyPage(` / `.post(` / `runCatching` /
  `viewModelScope`**，`Api.kt` 也没有 `/steer` ⇒ 一个假请求都不发。
- **建议契约**（转给服务端 lane）：`POST /v1/subagents/:runId/steer {text}` → `202 {accepted:true, runId}`；
  `409 not_alive` / `404 unknown_run` / `409 server_no_steer`；能力位在 `/v1/subagents` 响应的 `caps` 里声明
  `"subagent-steer"`；只增端点，`protocolVersion` 不升。

## 4. 纯函数与单测

`SubagentRuns.kt` 新增（全部纯函数 / 基础类型入参）：`SubagentRowPick` 三态 + `subagentRowPick` /
`subagentSelectedRunId` / `subagentRowBlockedReason` / `SubagentChildSwitchPlan` + `subagentChildSwitchPlan` /
`nextSubagentToken` / `SUBAGENT_STEER_CAPABILITY` / `SUBAGENT_STEER_PATH_PREFIX` / `SUBAGENT_NO_STEER_REASON` /
`SUBAGENT_STEER_DISABLED_TEXT` / `SubagentSteerPlan` + `subagentSteerPlan`；
`SubagentChildView` 加 `runId`、`token` 两个字段（默认值 ⇒ 旧构造不破）。

`SubagentRunsTest.kt`：**24 条**（原 11 + 新 13），新增覆盖：
列表三态（选中/可切/置灰 + 给原因 + 清单换人谁也不高亮）、`a→b` 给新世代号、点当前行返回 null、
**空清单（含旧服务端无 agents）**、**childSessionId 缺失（含空白）**不可切、**坏入参**（null/空白/不在清单）不抛、
世代号只增（负值/`Long.MAX_VALUE` 溢出回 1）、`server_no_steer`（能力位缺失）、能力位为空/多余坏值、
能力位含位给 POST 计划、坏入参先于能力位拦、正文转义、**切换仿真**（旧定时清 + 请求 1 次 + 旧回包被挡）、
以及原有的 `readOnly` 缺省等 11 条。

## 5. 三门读数

1. `export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk && slots run pi-hub-android:subagent-switch --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug`
   → `BUILD SUCCESSFUL in 3s`；全仓单测 `716 tests / 0 failures / 0 errors`，其中
   `TEST-dev.pi.hub.SubagentRunsTest.xml`：`tests=24 failures=0 errors=0`；`assembleDebug` 出包成功。
2. `bash .pi/plans/mobile-r3/check-ui.sh` → `fails=0 skips=0`，
   含 `PASS #74 子代理视图内就地切换（列表与正文同屏 + 点另一行不回父 + 切换先清旧轮询/换世代号/正文滚顶 + steer 只留禁用缝不发请求，纯函数 24 条单测）`（新编号续最大号 73 → 74，头注释计数 81 → 82 条）。
3. `bash scripts/gate.sh --fast` → `FAIL=0 SKIP=0` / `[android-gate] PASS（mode=fast FAIL=0 SKIP=0）` / `PASS mobile-r13 静态门`。

## 6. 阴性控制（实测，注入 → 红 → 还原）

备份 `/tmp/a3-mut/{VM,UI,API}.bak`，每组注入后跑 `check-ui.sh` 取 `FAIL #74` 行，再 `cp` 还原（最终工作区无残留注入：

| # | 注入（改回坏写法） | 实测红读数 |
|---|---|---|
| a | `switchSubagentSession` 体改成 `closeSubagentSession(); openSubagentSession(run)`（= 先回父再进） | `FAIL #74 ...缺: 切换竟是「先关再开」（必须回父再进，用户要的就是这步） 切换又调了 openSubagentSession ... 切换没走 showSubagentChild`，`fails=1` |
| b | 只留 `openSubagentSession(run)`（不停旧轮询 ⇒ 双轮询） | `FAIL #74 ...缺: 切换又调了 openSubagentSession ... 切换没走 showSubagentChild`，`fails=1` |
| c | `Api.kt` 末尾追加 `// mutation: /v1/subagents/:runId/steer` | `FAIL #74 ...缺: Api.kt 新造了 steer 端点调用（服务端未接线）`，`fails=1` |
| d | 在 `SubagentSwitchStrip(` 前插一行 `Box(Modifier.fillMaxWidth().weight(1f)) {}`（把列表挤到正文之后/叠层） | `FAIL #74 ...缺: 可切换列表没在正文之前（叠层会遮标题/AI 状态）`，`fails=1` |
| e | steer 入口 `enabled = false` → `true` | `FAIL #74 ...缺: steer 入口没禁用（应「可见但禁用」）`，`fails=1` |

还原后：`PASS #74 ...`、`fails=0 skips=0`（a–e 各自单独注入、单独还原）。

## 7. 改动文件

- `app/src/main/java/dev/pi/hub/SubagentRuns.kt`（+131：切换/选中态/世代号/steer 纯函数；`SubagentChildView` +runId/+token）
- `app/src/main/java/dev/pi/hub/SubagentUi.kt`（+154/−10：`SubagentChildScreen` 改成列表+正文同屏、`SubagentSwitchStrip`/`SubagentSwitchRow`/`SubagentSteerStub`、返回父会话图标、正文 `scrollToItem(0)`）
- `app/src/main/java/dev/pi/hub/ViewModel.kt`（+38/−3：`subagentViewToken`、`switchSubagentSession`、`showSubagentChild`、`pollSubagentChild(childId,parent,token)` 世代校验、close 清轮询+换世代）
- `app/src/main/java/dev/pi/hub/Ui.kt`（挂载点 1 处：`SubagentChildScreen(view, runs, onSwitch, onClose)`）
- `app/src/test/java/dev/pi/hub/SubagentRunsTest.kt`（+163：13 条新用例，合计 24）
- `.pi/plans/mobile-r3/check-ui.sh`（+#74 + 头注释计数 82 条/最大 74）

**未改**：`Api.kt`（不需要新端点调用）、`app/build.gradle.kts`、`CHANGELOG.md`、`pi-hub/**`；未 commit/push/tag；未碰设备。

## 8. 已知债务 / 待办（真机取证未做）

- **待真机取证**（本 lane 明确不碰设备）：
  1. 「＋ → 子代理 → 点第 1 行」进入只读页：截图页头 + 横滑列表 + 正文同屏（确认标题/AI 工作状态不被遮）；
     建议落 `/tmp/pi-hub-ui-r3/r3-NN-subagent-switch-*.png`；
  2. **点第 2 行不经过父会话**（列表高亮跟着走、正文换人、滚动回顶）；
  3. 列表横滑到第 3+ 行（`alive` 行的转圈、`childSessionId` 缺失行置灰 + 「子会话未落盘」）；
  4. 页头 steer 入口可见但禁用（点下去无反应、无网络请求）；
  5. 退出后 `dumpsys`/日志无残留 history 请求（2 s 轮询应停）。
- 列表数据来自 `state.subagentRuns`（进入视图时 `refreshSubagentRuns()` 补拉一次）：拉取失败/旧服务端无 `agents[]`
  时列表退化成空态，正文照旧可读 —— 与 web 侧同口径，但「清单失败不清空已有行」这层容错本轮没做
  （现状是 `getOrDefault(emptyList())`，与 `openSubagentList` 同源）。
- 行宽固定 168dp（一行能看到约 2 行半）；标签很长的子代理靠省略号截断，点开后的页头标题也不再全量显示
  （既有限制，未在本轮改）。
- steer 的 UI 仍是禁用态：服务端补上 `subagent-steer` 能力位后，只需把 `SubagentSteerStub` 换成
  `subagentSteerPlan(...)` 驱动的真实按钮（其余纯函数与契约已就位）。

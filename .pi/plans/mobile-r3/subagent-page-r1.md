# subagent-page-r1（dispatch-r2 lane A1）：安卓子代理可见性（徽标 + 列表 + 只读会话页）

> 日期：2026-12-13（dispatch-r2，见 `.pi/plans/dispatch-r2/PLAN.md` §0 约束 + §2 L1-A1）
> 契约来源：hub v0.36.0（`agents[]` 只增 `childSessionId`/`stepCount`；子会话 detail `readOnly:true`；
> 写路径 409 `read_only_session`），客户端口径对齐 `pi-hub/web/model.js`（`subagentRow`/`subagentRunHeader`）
> 与 `pi-hub/web/subagent.js`（只发 GET history、2 s 轮询、不开 SSE、不切 `state.sessionId`）。

## 1. 落地内容

| 目标（PLAN §2 L1-A1） | 实现 |
|---|---|
| ① 徽标「子代理 N 个（在跑 k）」，缺字段按 0 降级 | `SubagentRuns.kt#subagentBadgeText`（k = `alive` 计数，与服务端 `active` 同源）→ `UiState.subagentBadge`；显示在**详情**（`ChatTopBar`，可点开列表）与**会话行**（`SessionRow`，只给当前会话） |
| ② 列表面板 + 只读会话页 | `SubagentUi.kt#SubagentListOverlay`（label + `状态 · agent · N 步`，`childSessionId` 为空的行不可点）+ `#SubagentChildScreen`；VM `openSubagentSession` 只发 `GET /v1/sessions/<child>/history?limit=100`，`alive` 才每 2 s 轮询（`pollSubagentChild`），**不** `startSse`、**不**改 `currentId`、**不**写主聊天 `messages`/`marks` |
| ③ 只读页无写操作 + 提示 | 结构上没有 `InputBar`/发送/停止/排队（负断言见 #73）；页头常驻 `SUBAGENT_READ_ONLY_NOTE = "只读：子代理会话"`，`readOnly` 缺省（旧 hub）走同一句 |
| ④ 纯函数 + 单测 ≥8 | `SubagentRuns.kt`（`subagentRowOf`/`subagentRuns`/`subagentBadgeText`/`subagentStateText`/`subagentStepText`/`subagentMetaText`/`subagentRowOpenable`/`subagentReadOnlyNote`/`subagentChildAttached`/`subagentPollIntervalMs`/`subagentHistorySignature`）+ `SubagentRunsTest.kt` **11 条** |
| ⑤ 新判据 | `mobile-r3/check-ui.sh` **#73**（新编号续最大号 72 → 73），含阴性控制断言 |

降级口径（全部在纯函数里，UI 不做判空）：
- `stepCount` 缺失 / 负数 / 非数字 ⇒ 0；
- `childSessionId` 缺失 / 空白 ⇒ `null`（行不可点，不是「点了再报错」）；
- `state` 缺失/坏值 ⇒ `"unknown"`（文案「状态未知」）；
- `label` 空 ⇒ `agent` ⇒ `runId` 前 8 位 ⇒ 「子代理」；
- `readOnly` 缺省（`null`）⇒ 仍按只读（子会话一律只读）；
- 旧服务端没有 `agents[]` / 拉取失败 ⇒ 空表 ⇒ 徽标隐藏，不弹错误。

## 2. 读数

### 2.1 构建 + 单测（`slots run pi-hub-android:subagent-page --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug`）

```
BUILD SUCCESSFUL in 20s
46 actionable tasks: 20 executed, 26 up-to-date
```

`app/build/test-results/testDebugUnitTest/TEST-dev.pi.hub.SubagentRunsTest.xml`：`tests=11 failures=0 errors=0`

用例：徽标总数/在跑数、空清单不画徽标、`stepCount` 负值与缺失降级、`childSessionId` 缺失/空白不可点开、
坏入参整体降级、label→agent→短 runId 兜底、`readOnly` 缺省与显式 false、轮询开关（attached/alive 四态）、
父会话换了收层、历史指纹（同页不变 / 增页变）、页头 meta 省略空字段。

### 2.2 `bash .pi/plans/mobile-r3/check-ui.sh`

```
PASS #73 子代理可见性（徽标/列表/只读页：只发 GET history + 2 s 轮询 + 不开 SSE + 无写入口，纯函数 11 条单测）
fails=0 skips=0
```

### 2.3 `bash scripts/gate.sh --fast`

```
PASS C14 回显合并单测 ≥8 条（11）
FAIL=0 SKIP=0
[android-gate] PASS（mode=fast FAIL=0 SKIP=0）
```

## 3. 阴性控制（实测读数）

#73 的谓词逐条都在「改回坏写法必红」的位置；两次注入实测：

1. **只读页改成开 SSE**：在 `pollSubagentChild` 体内注入 `startSse(childId)`
   → `FAIL #73 子代理可见性缺: 只读页开了 SSE（阴性控制：子会话只能 2 s 轮询 history）`，`fails=1`；
   还原后 `fails=0`。
2. **只读页塞写入口**：在 `SubagentChildScreen` 体内注入 `InputBar(onSend = {})`
   → `FAIL #73 子代理可见性缺: 只读页里竟有写入口「InputBar(」 只读页里竟有写入口「onSend」`，`fails=1`；
   还原后 `fails=0`。

（注入均以 `/tmp` 备份 + `cp` 还原，工作区最终 `git diff --numstat` 对 `Ui.kt`/`ViewModel.kt` 是纯新增、
0 删除；无残留注入行。）

## 4. 改动文件

- `app/src/main/java/dev/pi/hub/SubagentRuns.kt`（新，纯函数 + 数据类）
- `app/src/main/java/dev/pi/hub/SubagentUi.kt`（新，列表面板 + 只读会话页）
- `app/src/main/java/dev/pi/hub/Api.kt`（+`subagents(id, limit)`，真打 `/v1/subagents?session=…&agents=1&limit=…`）
- `app/src/main/java/dev/pi/hub/ViewModel.kt`（UiState 4 个字段 + `refreshSubagentRuns`/`openSubagentList`/`closeSubagentList`/`openSubagentSession`/`closeSubagentSession`/`pollSubagentChild`；切会话/新会话/切主机清空）
- `app/src/main/java/dev/pi/hub/Ui.kt`（`ChatTopBar` 徽标 + `SessionRow` 徽标；MainScreen 挂两个覆盖层）
- `app/src/test/java/dev/pi/hub/SubagentRunsTest.kt`（新，11 条）
- `.pi/plans/mobile-r3/check-ui.sh`（#73 + 头注释计数）

未动：`app/build.gradle.kts`（版本归父会话）、`CHANGELOG.md`、`pi-hub/**`；未 commit/push。

## 5. 已知债务 / 待真机

- **待真机取证**（设备闸：P40 被别的 lane 持租约且 `adb devices` 为空，本 lane 未 take 租约、未连设备）：
  1. 会话详情徽标（`子代理 N 个（在跑 k）`）+ 抽屉当前会话行徽标；
  2. 列表面板（label/状态/步数，不可点行置灰）；
  3. 只读页三态：加载中 / 有正文 / 「还没有落盘的对话」+ 「只读：子代理会话」提示，截图
     `/tmp/pi-hub-ui-r3/r3-NN-subagent-*.png`。
- 抽屉里的徽标只给**当前会话**：清单是按会话拉的，没有为抽屉每一行再打一次 `/v1/subagents`
  （会话数上百时那是 N 次读盘）。要全量徽标需要服务端在 `/v1/sessions` 里带计数，属下一轮契约。
- 只读页正文是简版渲染（角色标签 + MarkdownText/纯文本），不复用主聊天 `MessageList`
  （它有 followGate/刻度/工具卡交互，复用会把主聊天状态带进来）；合并工具卡与进度条刻度按 PLAN 明确不做。
- 只读页不拉子会话 detail（`readOnly` 字段）——按需求「GET history 一次」，`readOnly` 缺省走同一句提示；
  若以后要在页头区分「服务端明确只读」与「旧 hub 缺字段」，再加那次 detail 请求。

# subagent-panel-entry-r1：子代理入口从会话顶栏搬进「＋」面板（插件区）

> 日期：2026-12-13（用户 17:58 真机截图：「安卓客户端顶部的子代理会遮挡对话的标题以及 ai 的工作状态。
> 考虑到这是一个插件功能…下一个版本应该把它移动到底部的加号的展开功能里面，放到正确的插件相关的位置」）
> 上一轮出处：`subagent-page-r1.md`（dispatch-r2 lane A1，徽标 + 列表 + 只读页的实现本身不动）。
> 本轮只搬入口，不复用/重写列表 UI。

## 1. 落地内容

| 目标 | 实现 |
|---|---|
| ① 面板新增「子代理」项，放插件区 | `ComposerPanel.kt#composerPanelItems()` = 图片 / 文件 / 用量 / 排队 / 推理强度 / 模型 / **子代理** / 插件（「子代理」紧邻「插件」，且「插件」仍是最后一项） |
| ② 面板「子代理」行 = 现有徽标尾巴 + 点开现有列表 | `Ui.kt#ComposerPanel` 新增 `"子代理" -> ComposerPanelRow(icon = AccountTree, trailing = composerSubagentTrailing(subagentBadge), onClick = onOpenSubagents)`；`InputBar` 收到回调后先 `panelExpanded = false` 再 `onOpenSubagents()`；调用点仍是 `vm.openSubagentList()`（→ 既有 `SubagentListOverlay`，零新 UI） |
| ③ 详情顶栏 `ChatTopBar` 徽标移除 | 删掉 `subagentBadge` / `onOpenSubagents` 两个参数与那段 `Text(...)` 胶囊（签名 `Ui.kt:1488-1501` 去掉两参；原胶囊所在处 `Ui.kt:1592` 现在只有 3 行「这里为什么没有徽标」的约束注释）；顶栏恢复「菜单 / 标题+状态 / 自动朗读 / 新对话」（`check-ui.sh` #73 的 `TOPBAR_BODY73` 断言抽体后无 `subagentBadge` / `子代理` / `onOpenSubagents`） |
| ④ 会话行 `SessionRow` 徽标保留 | 抽屉行仍是 `subagentBadge = if (s.id == st.currentId) st.subagentBadge else ""`（不遮挡内容，且是唯一发现性提示），未改 |
| ⑤ 0 个子代理不画尾巴、不报错 | `ComposerPanel.kt#composerSubagentTrailing(badge)`：空串 / `"子代理 "` ⇒ `null`（不出「子代理 0 个」），行本身仍可点（打开列表的空态文案）；旧服务端无 `agents[]` ⇒ `subagentBadgeText(emptyList()) == ""` ⇒ 同上 |
| ⑥ 判据改口径 + 阴性控制 | `check-ui.sh` #73 改成「详情顶栏体内无子代理 / 面板有「子代理」行且在插件区 / 点它开既有列表 / 会话行徽标保留」+ #50 八项顺序；`ComposerPanelTest` 顺序 + 尾注断言 |

尾注纯函数只做「去掉行标签重复的那截」：面板行标签已是「子代理」，右侧只留 `N 个（在跑 k）`
（文案源头仍是 `subagentBadgeText`，不另算一套计数）。

## 2. 读数

### 2.1 构建 + 单测

`slots run pi-hub-android:subagent-panel --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug`

```
BUILD SUCCESSFUL
app/build/test-results/testDebugUnitTest：tests=703 skipped=0 failures=0 errors=0
ComposerPanelTest：tests=6（原 4 条 + 新增「子代理在插件区」「子代理行尾注」2 条；「面板七项」改成「面板八项」）
```

### 2.2 `bash .pi/plans/mobile-r3/check-ui.sh`

```
PASS #50 ＋ 面板八项（图片/文件/用量/排队/推理强度/模型/子代理/插件）存在且被 UI 顺序消费（＋用量入口复用 UsageDialog）
PASS #73 子代理可见性（详情顶栏无徽标 + ＋ 面板插件区「子代理」行开既有列表 + 会话行徽标保留 + 只读页只发 GET history / 2 s 轮询 / 不开 SSE / 无写入口，纯函数 11 条单测）
fails=0 skips=0
```

### 2.3 `bash scripts/gate.sh --fast`

```
FAIL=0 SKIP=0
[android-gate] PASS（mode=fast FAIL=0 SKIP=0）
```

## 3. 阴性控制（实测读数，均为注入 → 跑 → `cp` 还原）

1. **把文字胶囊塞回详情顶栏**（`Text("子代理 N 个")` + 点击）：
   `FAIL #73 …缺: 详情顶栏体内出现「子代理」文字/胶囊 详情顶栏仍接子代理入口`，`fails=1`。
2. **把徽标参数塞回 `ChatTopBar`**（`subagentBadge: String = ""` + `if (subagentBadge.isNotBlank()) Text(...)`）：
   `FAIL #73 …缺: 详情顶栏又挂了子代理徽标（遮挡标题/AI 工作状态） 详情顶栏仍接子代理入口`，`fails=1`。
3. **删掉面板项**（`"子代理" -> ComposerPanelRow(...)` 整块 + 纯函数清单里的 `"子代理"`）：
   `FAIL #50 ＋ 面板缺: 八项/顺序不符…`、`FAIL #73 …缺: ＋ 面板没有「子代理」行 面板「子代理」行尾巴没走纯函数（0 个会画出「子代理 0 个」） 面板「子代理」行没接打开动作`，`fails=2`；
   `ComposerPanelTest`：`面板八项且顺序固定 FAILED` + `子代理在插件区… FAILED`（`6 tests completed, 2 failed`）。
   还原后 `fails=0` / 单测全绿。

（#73 的详情顶栏断言只读**代码行**：注入/保留的注释里会解释「这里为什么没有徽标」，
所以 awk 抽体后先 `grep -v` 掉 `//` 注释行，避免注释把断言喂红。）

## 4. 改动文件

- `app/src/main/java/dev/pi/hub/ComposerPanel.kt`（八项顺序 + `composerSubagentTrailing`）
- `app/src/main/java/dev/pi/hub/Ui.kt`（`ChatTopBar` 去徽标；`InputBar`/`ComposerPanel` 传 `subagentBadge` + `onOpenSubagents` 并渲染「子代理」行；`AccountTree` import）
- `app/src/test/java/dev/pi/hub/ComposerPanelTest.kt`（八项顺序 + 插件区相邻 + 尾注三态，6 条）
- `.pi/plans/mobile-r3/check-ui.sh`（#50 八项、#73 新口径 + 阴性控制注释、头注释计数说明）

未动：`app/build.gradle.kts`（版本归父会话）、`CHANGELOG.md`、`ViewModel.kt`（`openSubagentList()` 已是现成入口）、
`SubagentUi.kt`（列表覆盖层原样复用）、`SubagentRuns.kt`；未 commit/push；未连设备。

## 5. 待办（真机取证，本 lane 未 take 设备租约）

按 AGENTS.md 的真机流程补三张截图到 `/tmp/pi-hub-ui-r3/`，并写进 `DEVICE-VERIFY.md`：

1. `r3-NN-topbar-no-badge.png`：会话详情顶栏只有 菜单 / 标题+「思考中…」/ 自动朗读 / 新对话，
   标题与状态不再被子代理胶囊挤到换行或截断（用户原始遮挡场景）；
2. `r3-NN-plus-panel-subagent.png`：`＋` 面板最后两项是「子代理 3 个（在跑 2）」「插件」；
3. `r3-NN-subagent-panel-list.png`：点「子代理」→ 既有列表面板（面板已收起），返回键回聊天；
   另需一张 0 子代理会话的面板（「子代理」行无尾巴、点开是空态文案）。

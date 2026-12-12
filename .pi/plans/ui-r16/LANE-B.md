# ui-r16 lane B —— 会话组内排序 / 工作区组间排序（R4）

用户原话（PLAN §0 R4）：「客户端上面每个工作区的会话内排序：有时候会话只是被用户打开看了一下，它的优先级立刻
被提到最前面，甚至会超过正在有 agent 工作的会话，这个不对。应该按照时间活跃程度来排序。只有工作区的排列顺序
是按照用户点击交互来决定，这样方便适应用户的工作流。」

## 新口径（两句）

- **组内**：只按活跃时间 —— 提交时刻的 `rankMs` + 90 s 迟滞，平手按「上一版顺序」；唯一例外是 **streaming 会话
  豁免迟滞上浮**。删掉「当前会话在其工作区内置顶」（打开会话只写 `activeCwd`，不参与组内顺序）。
- **组间**：只按**用户交互顺序** `activeCwd` → `recentCwds` → 其余按上一版相对顺序（新组按 key 字典序接尾部）
  → 未分类固定最后；固定工作区仍由 `pinnedFirst` 按 pins 顺序提到最前。组序**不再**看 rank / 迟滞。

## 改动形状

- `SessionOrder.kt`
  - `commitSessionOrder(prev, sessions, pendingRanks, streamingIds, nowMs, moveUpMs)`：`currentId` 形参**删除**
    （不留死参数），组内改调 `pinAndBubble(ids, rankOf, streamingIds, moveUpMs)`。
  - `pinAndBubble`：去掉 `currentId` 分支；streaming 段 `ids.filter { it in streamingIds }` 按 rank 降序置顶，
    其余仍走 ≤2 轮有界冒泡（`rankOf(b) >= rankOf(a) + moveUpMs`）。
  - 新增纯函数 `workspaceInteractionOrder(activeCwd, recentCwds, home)`：`canonicalWorkspacePath` 归一、空目录跳过、
    重复只留第一次出现。
  - `orderWorkspaceGroups(prevGroupOrder, interactionOrder, groups)`：签名去掉 `groupRanks` / `nowMs` / `moveUpMs`，
    体内 = 交互顺序 → prev 相对顺序 → 新组字典序 → 未分类最后。
  - `groupRank(...)` 保留不动（仍给 `WorkspaceGroup.rankMs` 分档用）。
- `ViewModel.kt` `commitSessionOrder()`：提交点不再传 `currentId`（组内不再有任何「当前会话」判据）。
- `Ui.kt`：`buildWorkspaceGroups(..., sessionOrder, activeCwd, recentCwds)` 体内算 `workspaceInteractionOrder` 并
  传给 `orderWorkspaceGroups(prevGroupOrder, interactionOrder, groupRanks.keys)`；`DrawerContent` 的 `remember`
  key 加 `st.activeCwd, st.recentCwds`（否则点了工作区组序不刷新）。
- `check-ui.sh`：#66 新增（逐函数体 awk，不拿全文件 grep 当判据），条数 76→**77**，最大编号 65→**66**。

不动：`pinnedFirst` / `pinnedWorkspaces`（置顶语义原样）、`SessionBadge` / `statusBadge` / `newestIdsByWorkspace`
（lane A）、`inputActionOrder` / 输入栏（lane D）、`attachmentsByKey`（lane E）、`Settings.kt` / `ComposerPanel.kt`
/ `Attachments.kt` / `ProcessExpand.kt`。

## 单测（`SessionOrderTest` + `SessionOrderCommitTest`）

改写 2 条、新增 6 条：

| 用例 | 判据 |
|---|---|
| `openingSessionDoesNotMoveItToFront` | 打开 rank 最低的会话 ⇒ 组内顺序不动；在跑的 `a` 仍在最前（R4 原始场景） |
| `streamingSessionFloatsWithoutHysteresis` | c streaming ⇒ 上浮；b+c streaming ⇒ 按 rank 降序 `b, c` 在前 |
| `leadBelowThresholdKeepsOrder` / `leadOverThresholdMovesUp` / `alternatingActivityFiveCommitsKeepsOrder` | 90 s 迟滞仍在（未改） |
| `workspaceGroupsFollowInteractionOrder` | `activeCwd=/c` + `recentCwds=[/b]` ⇒ `/c, /b, /a, /d` |
| `groupsMissingFromInteractionKeepPrevOrder` | 交互缺项 ⇒ prev 相对顺序；prev 也没有的新组按 key 字典序接尾 |
| `unclassifiedStaysLastRegardlessOfInteraction` | 未分类出现在交互顺序最前也固定最后 |
| `interactionOrderCanonicalizesAndDedupes` | `~/w` ≡ `/home/me/w`、空目录跳过、`/w2/` 与 `/w2` 去重 |
| `newGroupQueuesAfterKnownGroups`（CommitTest） | 新工作区不因时间戳插队；点了它（activeCwd）才排到前面 |

`slots run pi-hub-android:ui16-b --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain`
→ BUILD SUCCESSFUL；`testDebugUnitTest` **604 条 0 失败**（`SessionOrderTest` 15 条 / `SessionOrderCommitTest` 4 条）。

## 阴性对照（每条锚点改坏 ⇒ 必红，改回 ⇒ 绿）

每条注入后跑 `check-ui.sh`，只留 #66 一行 + `fails=`；恢复后 sha256 与改前一致、`fails=0 skips=0`。

| 注入的坏值 | 结果 |
|---|---|
| `pinAndBubble` 体内恢复 `currentId` 置顶 | FAIL #66（pinAndBubble 体内仍有 currentId 置顶） |
| `commitSessionOrder` 恢复 `currentId` 形参 | FAIL #66（commitSessionOrder 仍吃/用 currentId） |
| `pinAndBubble` 迟滞判定改成 `rankOf(b) > rankOf(a)`（丢 90 s） | FAIL #66（丢了 90 s 迟滞） |
| `orderWorkspaceGroups` 体内重新引入 `moveUpMs` 判组序 | FAIL #66（体内仍用 rank/迟滞决定组顺序） |
| `orderWorkspaceGroups` 签名参数改名 `activeOrder`（不再吃 interaction 顺序） | FAIL #66（签名没吃交互顺序） |
| 组序不回落 prev（`interactionOrder.forEach`） | FAIL #66（交互缺项时没回落 prev 相对顺序） |
| `buildWorkspaceGroups` 传 `workspaceInteractionOrder("", emptyList(), home)` | FAIL #66（没把 activeCwd/recentCwds 变成交互顺序） |
| 抽屉 `remember` key 去掉 `st.activeCwd, st.recentCwds` | FAIL #66（remember key 没带 activeCwd / recentCwds） |
| ViewModel 提交点加回 `currentId = st.currentId,` | FAIL #66（提交点仍传 currentId） |
| `SessionOrderTest` 改名 `openingSessionDoesNotMoveItToFront` | FAIL #66（单测缺该用例） |

注：`remember` key 那条第一次做过宽断言（整段 `DrawerContent` 体 grep `st.activeCwd, st.recentCwds`）会被同一
函数内的 `buildWorkspaceGroups(...)` 实参蒙过 ⇒ 已收窄成只 grep `val groups = remember(` 到 `) {` 的 **keys 段**
（阴性对照实测红）。`prevGroupOrder` 那条同理：`so_body` 会带上形参列表，改判 `(interactionOrder + prevGroupOrder)`。

## 待真机（lane G）

1. 点开「很久没动的旧会话」⇒ 该工作区里它**不**跳到最前；同时正在跑的工作区里 streaming 会话仍在最前。
2. 工作区顺序：点开 B 工作区的会话 ⇒ B 那组整体排到最前（pins 区不动）；点回 A ⇒ A 回到最前。
3. 新工作区（服务端新目录 / 新会话进来的目录）只接在尾部，不因 `updatedAt` 插队。

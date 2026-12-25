# L-FA 报告：安卓分叉锚点（fork-anchor-r1）

> worker lane `L-FA` 在网关断流（`litellm.APIConnectionError`）时只留下 `ForkAnchor.kt` 就中断了；
> 按规则 21「同工单空转/断流后由父会话自己做」，其余部分由**父会话接管完成**（本文件即接管记录）。

## 1. 缺陷（改前）

`app/src/main/java/dev/pi/hub/ViewModel.kt:5270-5292#forkFromMessage`：

```kotlin
val messages = _state.value.messages          // ← 已载入窗口，可能是分页的中段/尾段
for (i in messages.indices) { if (messages[i].role != "user") continue; if (i > index) { nextUserIndex = userCount; break }; userCount += 1 }
runCatching { ensureApi().fork(id, null, nextUserIndex, clone) }   // ← 只发 userIndex，且从不发 entryId
```

`userIndex` 的语义是「**会话内**全局第几条 user 消息」（`pi-hub/src/server.mjs#forkSession` 用它去
`get_fork_messages().messages[userIndex]` 取 entryId），而这里数的是**已载入窗口**里的下标：
`st.historyTruncated == true` 时两者不等 —— 窗口靠前的提问会被数成 0/1/2，服务端据此取到会话第一条提问。
这与用户 2026-12-14 15:52 报的「从第一次对话开头直接分叉」是同一个根因（web 侧同款缺陷另由 lane `L-F` 修）。

## 2. 修法（本次落地）

1. **新增纯函数** `app/src/main/java/dev/pi/hub/ForkAnchor.kt`：
   `forkAnchorPlan(hasEntryId, entryId, historyTruncated, userIndex, clone) : ForkAnchor`，
   五种去向 `ByEntryId / ByUserIndex / Clone / RefuseHistoryTruncated / RefuseNoAnchor`；
   优先级：`clone` > 非空 `entryId` > （仅在 `!historyTruncated` 时）`userIndex` > 拒绝。
2. **接线** `ViewModel.kt#forkFromMessage`：取「目标消息**往后**最近一条 user 消息」（与原来同一个语义，
   即保留本条回答、从下一条提问处分叉），把它的 `entryId`（`ChatMessage.entryId` 字段已存在，`Api.kt:147`）
   交给纯函数决策；`ByEntryId` ⇒ 只发 `entryId`，`ByUserIndex` ⇒ 只发 `userIndex`，
   两个拒绝分支都**不发请求**并给出可读文案。
3. **新增提示常量**（`ViewModel.kt` 末尾，紧邻 `EDIT_RESEND_*`）：
   - `FORK_ANCHOR_TRUNCATED_HINT` =「历史未完整加载，无法定位分叉点：先加载更早的历史（或从这条消息编辑发送）」
   - `FORK_ANCHOR_MISSING_HINT` =「这一轮后面没有可作分叉锚点的提问」
4. **单测** `app/src/test/java/dev/pi/hub/ForkAnchorTest.kt`（6 例）：entryId 优先（即使截断）、
   截断必须拒绝、完整历史才允许 userIndex、无锚点拒绝、空串 entryId 落到下一档、clone 不需要锚点。
5. 「编辑并发送」路径（`ViewModel.kt:5357` 一带，走 `entryId`）**未改**——它本来就正确。

## 3. 门读数（父会话亲跑）

| 门 | 读数 |
|---|---|
| `./gradlew :app:testDebugUnitTest`（`slots run pi-hub-android:fork-anchor --jobs 6`） | **tests=794 failures=0 errors=0 skipped=0**（基线 788 + `ForkAnchorTest` 6） |
| `bash scripts/gate.sh --fast` | `FAIL=0 SKIP=0`（含 `protocol-check` 4/4） |
| 阴性控制 | 删掉 `if (historyTruncated) return ForkAnchor.RefuseHistoryTruncated` ⇒ `ForkAnchorTest > historyTruncated 时仍返回 ByUserIndex 必须红… FAILED`，`BUILD FAILED`；复原后 `sha256sum` 与原文件一致（`deebf4c3…`） |

## 4. 遗留

- 安卓侧**没有**「历史未完整加载」时的替代路径（例如按 `marks`/`entryId` 直接分叉那条较早的提问）：
  当前选择是**诚实拒绝**（不发错锚点）。web 侧同批会走「优先 entryId」，同一场景在 web 上通常能直接成功。
- `L-F`（hub）会把服务端的静默兜底改成 `400 fork_anchor_unresolved`；安卓这边在服务端更新前
  仍能正常工作（`entryId` 路径行为不变；`ByUserIndex` 只在完整历史下发出，不会触发新的 400）。

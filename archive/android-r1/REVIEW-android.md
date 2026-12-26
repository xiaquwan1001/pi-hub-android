# REVIEW-android（只读复核，2026-12-08）

Verdict: **OK（可合并，附 1 条 P1 执行项）**。三个静态门禁全 0：session-order-r1 check.sh fails=0 skips=1；chat-scroll-r1 check.sh fails=0 skips=1；mobile-r3 check-ui.sh fails=0 skips=0。

## 命令与数字
- `session-order-r1/check.sh` = 0（PASS 1–6b，SKIP 7 真机）；`chat-scroll-r1/check.sh` = 0（PASS 1–6b，SKIP 8 真机）；`mobile-r3/check-ui.sh` = 0（36 PASS）。
- 已有单测结果 XML：SessionOrderTest 12/12 绿、SessionOrderCommitTest 4/4 绿（testDebugUnitTest 目录仅此 2 份）。
- 未跟踪新文件齐：ChatScrollBar.kt、SessionOrder.kt + 测试 5 份（ChatScrollBarTest 11、FollowLatchTest 8、StatusTextTest 4、SessionOrder* 16、FollowBottomTest 7 @Test）。

## 逐条审查（排序）
- PASS 抽屉打开期间 C2/C3 不改 ids：ViewModel.kt:1788-1801 `noteSessionActivity` 在 `drawerOpen` 时只写 `pendingOrderRanks` 即 return，不 commit；`setDrawerOpen`（:1762-1766）关闭只置位不提交，pending 留到下次 C1/C4（:1756 `if (resumed && !drawerOpen)`），无「关闭即额外提交」。
- PASS C1/C4/C5 调用点与顺序：Ui.kt:903-910 打开抽屉先 `setDrawerOpen(true)` → `refreshSessions(force)` → `commitSessionOrder()`（提交吃掉 pending，符合 §1.2「打开即接受新顺序」）；C4 ViewModel.kt:1756；C5 :1185 走 `insertNewSessions`（只插/删）。
- PASS 同组内抖动：SessionOrder.kt `pinAndBubble`（:214-244）当前会话置顶、streaming 按 rankOf 降序+id 定序后紧随，其余有界冒泡 ≤2 轮且需 90s 阈值；ranks 冻结 + pendingRanks 取 max 单调，同组不会因时间戳漂移换位。
- PASS insertNewSessions 保留旧 rank：SessionOrder.kt:118-121 `if (id in keptSet) state.ranks[id] ?: entry.rankMs` —— 20s 轮询（ViewModel.kt:1185 每次都调）不刷新已存在会话的 rank。
- PASS 搜索态不写回：Ui.kt:4360-4377 搜索 comparator 只在本次分组用 relevance，不触 `sessionOrder`；时间分档用冻结 rank：Ui.kt:4402 `groupRank(sessionOrder.ranks,…)`，tierSections :3660 用 `it.rankMs`。

## 逐条审查（滚动）
- PASS 闩锁覆盖全部自动贴底：`grep scrollToItem(0` Ui.kt 共 5 处（1968/1991/2017/2074 + 3679 属抽屉列表另一 listState）；1968 explicit、1991 history、2017 resumeSnap、2074 followSignal 全部过 `shouldAutoSnap(following,…)`；旧 `firstVisibleItemIndex > 1` 启发式已删。「永久不跟随」不成立：shouldKeepFollowing（ReadAnchor.kt:105-115）滚动中到达精确底部即 `following=true`，用户向下一滑就能重新闩上。
- PASS(附注) segmentAt/visibleWindow：未测高行用已测中位数估（ChatScrollBar.kt `estimatedRowHeights`），高度偏差会把吸附/窗口块整体偏移，但方向性映射正确、不会恒落最新段（contentPx 与 offset 同基准累计）。真机 S2 仍需验证长会话（图多、高度方差大）段首命中精度。
- PASS 手势仅在 18dp 内接管：`SCROLL_BAR_TOUCH_WIDTH_DP=18` 叠层宽 18dp（Ui.kt:2205-2210），`pointerInput` 挂在该 Canvas 上，down 未消费、仅 dragging 后 consume —— 条外起手不影响列表滚动。

## 逐条审查（客户端兜底）
- PASS topBarStatusText（Ui.kt:3182-3184）：`streaming=false` 时空状态保持 null，不会把非流式空态误显成「思考中…」；仅 `streaming==true && statusText 空` 才兜底。StatusTextTest 4 例覆盖。

## Findings
- P1 chat-scroll 侧单测**未实际执行**：test-results 只有 SessionOrder 两个 XML；chat-scroll-r1/check.sh 只做静态断言（无 gradle 调用）。FollowLatchTest/ChatScrollBarTest/StatusTextTest 是否全绿无证据。合入前需跑 `./gradlew :app:testDebugUnitTest`（可并入 assembleDebug 前的常规构建）确认 0 失败。
- P2 C5 在抽屉打开期间也走 insert（ViewModel.kt:1185 无 drawerOpen 分支）——PLAN §1.2 明文允许「C5 新增只插不挪」，非缺陷；但新会话插入会动正在看的列表，真机 V1 可顺带确认观感。

## 遗留风险
- 估算高度导致的进度条段首偏差（S2）与抽屉顺序真机表现均归 V1（两个 check.sh 的 SKIP 项未验）。
- 本复核为只读，未构建、未 adb、未 stash。

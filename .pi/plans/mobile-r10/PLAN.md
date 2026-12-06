# mobile-r10 · 会话加载/缓存/表格/折叠/流式稳定

- 时间：2026-12-06
- 服务端契约：`pi-hub v0.7.0`（`GET /v1/sessions/:id/history?limit&before` → `hasMore/total/nextBefore`）
- 客户端：`pi-hub-android v0.7.0`（versionCode 8）
- 服务端计划/门禁：`pi-hub/.pi/plans/hub-gaps/gate.sh --lane webui`（含新 `test/history-pages.mjs`）
- 客户端门禁：`bash .pi/plans/mobile-r3/check-ui.sh`（新增 22~27）+ `:app:testDebugUnitTest`
- 真机证据：`DEVICE-VERIFY.md`；截图 `/tmp/pi-hub-ui-r10/r10-*.png`

## 需求 → 落点

| # | 用户诉求 | 落点 | 判据 |
|---|---|---|---|
| 1 | 会话加载经常等待；应先出最新内容，往上翻再拉更早 | 服务端 `sliceHistoryPage` + 客户端 `ViewModel.loadEarlier` / `planOlderKeys` / `mergeNewestPage` | check-ui 23/23b；`test/history-pages.mjs`（逐页倒走不重不漏）；真机 60→92 条 |
| 2 | 用过的会话缓存到本地；设置里开关 + 清理（如 7 天未用） | `SessionCache`（`filesDir/history-cache`）+ 设置页「本地缓存会话」段 + `Prefs.cacheSessions/cacheRetentionDays` | check-ui 24/24b/24c；真机断网重开仍显示内容 |
| 3 | 宽 markdown 表格横向滚动而不是换行（换行会把中文挤成竖排） | `Markdown.TableBlock`：列宽 = 实测宽度夹在 56..220dp，整表 `horizontalScroll`；`tableCells` 归一 | check-ui 22/22b/22c；真机横滑位移 613px、负责人/状态列露出 |
| 4 | 思考折叠只在顶栏，中间正文点不了，必须翻回顶部 | `ProcessItem` 三处入口（标题行/思考正文/底部「收起过程」）+ `ReasoningBlock` 正文可点 | check-ui 25/25b；真机点正文即收起 |
| 5 | 生成时「段落结束 + 文档重排」导致位置突然跳变 | 光标内联（不再单独占一行）+ 运行中展开过的过程组/思考正文不随流式结束自动折叠 | check-ui 26/26b；真机流式截图 |

## 设计决定（含理由）

1. **分页边界对齐 user 消息**（`sliceHistoryPage` 只会把 `start` 往更旧退）：
   客户端按页独立解析历史，页若从 `toolResult` 中间开始，那半轮的工具输出会变成孤立卡片、
   上一页的 `toolCalls` 又只有输入没有输出。代价是一页可能略多于 `limit`（单个超长轮整轮返回），有意为之。
2. **更早一页只插前面、key 落在已有 key 之下**（`planOlderKeys`，负数区间）：
   已有条目 key 不变 ⇒ LazyColumn 不重建，展开状态与滚动位置都不跳。整份替换（打开会话/全量重拉）才重排 1..n。
3. **缓存存「服务端原始消息」而不是 ChatMessage**：ChatMessage 已展开工具调用、并把 toolResult 并回卡片，
   还原不出一页的边界；原始形状才能既写缓存又做重叠合并。
4. **打开会话：缓存先上屏 → 再合并最新一页**（`mergeNewestPage` 按第一条 `entryId` 找重叠）：
   缓存比新页长时保留更早部分；找不到重叠（压缩/分叉）就诚实丢弃过期前缀。
5. **淘汰按缓存文件 mtime**（最后一次打开）而不是会话 `updatedAt`：用户在意「多久没在这台手机上打开过」。
   关掉开关时立刻清空（正文属于隐私面，不留一半）。
6. **流式光标内联**：原来 `▍` 是独立一行 + 10dp 间距，流式结束整行消失 ⇒ 下面全部上移一行。
7. **自动折叠改为「只有用户能折」**：运行中展开过的过程组（`autoExpandedOnce`）、自动显示过的思考正文
   （`autoShownOnce`）在流式结束后保持展开，避免阅读中的内容整块消失。
   已知限制：展开状态仍在 `remember`（随条目滚出视口丢失），回到该条时按「历史默认折叠」显示 —— 与旧版一致，
   本轮不做状态上提（会牵动 ProcessItem/ReasoningBlock 与分享/分叉的 key 语义）。

## 未做 / 下一步

- 流式期间**表格分隔行还没到**时表格会先按段落渲染、之后变表格（结构变化不可避免）；如需彻底平滑，
  得在流式中对「疑似表头」做占位渲染，收益/风险都在 UX 侧，留到下一批看真机反馈。
- 缓存未做总容量上限（只有单会话 4000 条上限 + 天数淘汰）；如果真实用量偏大，再加 LRU 总量闸。

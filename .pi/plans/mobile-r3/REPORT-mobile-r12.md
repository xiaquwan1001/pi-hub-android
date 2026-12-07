# REPORT — mobile-r12（对标 DeepSeek：回答末尾快捷操作行 / 阅读焦点锚定）

日期：2026-12-06 23:0x–23:4x ｜ 仓库：`pi-hub-android`（服务端未改）｜ 验收：`bash .pi/plans/mobile-r3/check-ui.sh` = 0、
单测 163 通过、真机 P40 Pro（`MDX5T20730009849`）

## 1 做了什么（数字可回查）

| 需求 | 实现 | 判据 |
|---|---|---|
| 每轮回答末尾自动附快捷键（复制/转发/朗读/用量/分叉/回滚编辑） | 纯函数 `turnTails`（`TurnActions.kt`）+ `ReplyQuickActions`（`Ui.kt`，6 个 `QuickKey`）；挂点唯一 = `tail != null`（不是每条、不是底栏） | `check-ui.sh` #29；`TurnActionsTest` 7 条 |
| 本轮用量「符号 + 数字」 | `turnUsageChips`：`⚡99%` 缓存命中 · `◫10.0k` 本轮 prompt 长度 · `⇢74 tok/s` 平均生成速度；缺数据整行不显示 | 同上；真机 `⚡100% · ◫229.0k · ⇢44 tok/s` |
| 回滚编辑对话 | `RollbackEditDialog` 预填该轮 user 原文 → `vm.editAndResend(entryId)` 分叉重发 | 真机 `r12-08-rollback-dialog.png` |
| 右上角全局自动朗读开关 | `ChatTopBar(autoRead, onToggleAutoRead)`：新建对话左边喇叭两态 | `check-ui.sh` #29；真机 `r12-12-autoread-on.png` |
| 切会话/回前台有新内容 → 回到底部 | `LaunchedEffect(st.currentId)` + `shouldSnapOnResume`（ON_PAUSE 记条数） | `ReadAnchorTest` 8 条；真机 §8 F4-1 |
| 没贴底时新内容不推动阅读焦点 | `ReadAnchor` 锚定循环（`snapshotFlow` + `anchorAction` 纯函数 + `scrollToItem(idx, 原偏移)`，两次放不回去就认当前落点） | 真机 §8 F3：流式 20s、8 次 dump 可见项 bounds 逐字相同，期间 `ctx 1.7%→1.8%` |

## 2 关键取舍

- **只挂「轮内最后一条已落定的回答」**：正文还会长的正在流式的那条不挂（按键没有稳定落点）。
- **用量按「本轮」而非会话累计**：`input+cacheRead+cacheWrite` 是本轮喂进去的上下文，与 `cacheHitRate` 同分母；
  会话级累计仍在「用量统计」弹窗里（服务端 `/stats` 优先）。
- **锚定只在「没贴底」时生效**：贴底仍走原 `shouldFollowBottom` + 80ms 节流跟随，不会两套逻辑打架；
  用户自己在滚（`isScrollInProgress`）时只记录落点、不纠偏。
- **回滚编辑用弹框而不是复用气泡内联编辑器**：回答末尾离那条 user 气泡可能好几屏，内联编辑器会开在看不见的地方。

## 3 未做 / 诚实跳过

- `分叉会话` 键没真点（会在用户会话列表里建分支）；与长按菜单同一回调 `vm.forkFromMessage`。
- F4-2「离开会话再回来」没跑出干净真机样本（测试机同时被 pi-auto 在别的 workspace 新建会话，抽屉行位一直在变）：
  代码路径与已验的 F4-1 同一条，复现步骤写在 `DEVICE-VERIFY.md` §8 末尾。
- master gate `--lane all` 的 `B1 server smoke` 仍红：`sessions ids unique — ghosts=["01a24614-…"]`，
  是用户真实会话库里一条**首行不是 session 头**的 jsonl（12-05 21:49 写的，与本轮改动无关）；
  `PI_CODING_AGENT_SESSION_DIR=/tmp/smoke-sessions node test/smoke.mjs` = `SMOKE: OK`（证明是数据不是代码）。

## 4 过程区 UI 层级审计（用户第三问，已派子代理）

产物：`.pi/plans/mobile-r3/PROCESS-UI-AUDIT.md`（researcher 子代理只读审计，含现状层级树、7 条混乱点、
主选/备选两个方案、5–8 条可机检条款、不建议改的 5 处）。主结论：
- 用户看到的两个折叠头是**兄弟不是父子**：组头 `ProcessItem`（浅底 + 12dp 圆角）与紧随其后的
  `ReasoningBlock`（同款图标 + 同字号，**无底色**）——层级看不出来。
- 三种「展开」语义（组展开=元素出现 / 工具卡展开=卡片内 / 思考展开=正文出现）共用一个箭头样式。
- 主选：把思考收进组内（组头保留底+圆角，组体加左侧竖线 + 缩进，思考行降为组内文本块带字数，
  工具卡加分隔线 + 更深缩进），手势唯一化，`autoExpandedOnce` 与三处收起入口保留。
- 用户裁定**主选**并已实现（见 §5）。

## 5 过程区层级改版（主选，已实现）

| 改动 | 落点 | 判据 |
|---|---|---|
| 思考进组、组外不再有第二个折叠头 | `buildDisplayItems`：`assistant` 且 `reasoning` 非空 ⇒ 折进当前组（末位）+ 正文单独成条；组 key 改**负数命名空间**（`-首条消息 key`）避免与正文消息 key 撞车，新增 `ProcessGroup.turnKey` | `ProcessGroupTest`（itemKeysAreUnique / finalAnswerThinkingSitsInsideTheGroupBeforeTheText）；`check-ui.sh` #31 |
| 组体：无底色 + 2dp 左侧竖线 + 9dp 缩进 | `ProcessItem`（`drawBehind` 画竖线） | #31（`drawBehind`/缩进） |
| 思考行降级为组内子行 | `ProcessReasoning`：标签 11sp + 字数 11sp `outline`（更淡）+ 正文 13sp；>600 字默认折 3 行 + 「全文」 | #25b/#31；`REASONING_COLLAPSE_CHARS` 常量 |
| 工具卡更深一层 + 分隔线 | `ToolRow`：`padding(start = 8.dp)` + 顶部 0.5 级淡线 | #31 |
| 手势唯一化 | 组头=整组；思考标签行=只这段；思考正文=收起整组；底部「收起过程」=收起整组（三处入口全保留） | #25/#25b |
| 运行中标题也带前缀 | `processRunningLabel` = `过程 · 运行 bash…` / `过程 · 思考中…`（结束时不再首字符跳变） | `ProcessGroupTest` |
| 删掉 `ReasoningBlock` | 思考只画在组里；`check-ui.sh` #25b 从旧的 ReasoningBlock 改判到 `ProcessReasoning`（能力不变：标签可折叠 + 正文可收起 + 不自动折叠） | #25b、#26b |

单测 166 通过 / 0 失败；`check-ui.sh` 0 fail；真机取证 `DEVICE-VERIFY.md` §9。

**没做的一条**（审计里提过）：底部「收起过程」后自动滚回组头 —— 会跟本轮新加的阅读焦点锚定（F3）抢滚动，
先不做；现在收起后阅读位置保持不变，用户自己滑一下。

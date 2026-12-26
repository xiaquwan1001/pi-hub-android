# 过程区 UI 层级审计（只读）

审计对象：`app/src/main/java/dev/pi/hub/Ui.kt`（工作区版本，HEAD 940075c + 未提交改动）、
`ViewModel.kt`、`Theme.kt`。行号均为本次实际读到的行号。

## 1. 现状层级树

```
DisplayItem.Process                     // ViewModel.kt:2993 / :3003-3009（toolCount/reasoningCount/active 预先算好）
└─ ProcessItem  Column                   无底色 · 无内边距              Ui.kt:2939
   ├─ 组头 Surface                       底色 surfaceVariant×0.6(#F4F5F7 / #1B2130) · 圆角 12dp
   │                                     内边距 12dp / 8dp · 可点(切换组)  Ui.kt:2940-2974
   │  ├─ 图标 13dp(运行中 CircularProgress) / 15dp(Psychology)
   │  ├─ 标题 13sp Medium secondary · `processLabel` / `processRunningLabel`
   │  │                                  Ui.kt:2960-2965；字串来源 ViewModel.kt:3055-3066
   │  └─ 展开指示 16dp ExpandMore/Less      Ui.kt:2967-2972
   └─ AnimatedVisibility(expanded)          Ui.kt:2975
      └─ Column  padding start=4dp, top=6dp, spacedBy 6dp   Ui.kt:2976-2978
         ├─ ProcessReasoning（组内思考行）  无底色 · clip 8dp（无背景） · padding h=4dp
         │                                  整段可点=收起整组            Ui.kt:3029-3034
         │   ├─ "思考" 11sp secondary                                   Ui.kt:3036
         │   └─ 正文 13sp / lineHeight 20sp                             Ui.kt:3038
         ├─ ToolRow（工具卡）                无底色 · clip 8dp · padding h=4dp v=6dp · 可点=切卡  Ui.kt:3320-3325
         │   ├─ 标题行：图标 13dp + `bash · 执行中…` 12sp Medium
         │   ├─ 右侧：`已运行 3s` 11sp（未完成）/ `完成 · 3s` 11sp danger|secondary（已完成）
         │   │                                   Ui.kt:3336-3348
         │   ├─ 展开指示 14dp                     Ui.kt:3349-3352
         │   ├─ 展开正文 Column start=20dp，`参数`/`输出` 10sp + 内容 12sp/17sp  Ui.kt:3354-3378
         │   └─ 折叠摘要 1 行 11sp start=20dp     Ui.kt:3379-3389
         ├─ ToolResultRow（工具输出）        无底色 · clip 10dp · h=4dp v=2dp · 可点  Ui.kt:3397-3402
         │   └─ `工具输出 ▾/▸` 12sp，展开后正文 12sp/17sp、take(4000)、maxLines 60  Ui.kt:3404-3419
         └─ 底部「收起过程」行                 clip 8dp · v=6dp h=4dp · 可点=收起  Ui.kt:2996-3012
```

并列（**不在组内**）：`DisplayItem.Single(assistant)` → MessageItem 的 assistant 分支

```
└─ ReasoningBlock（"◎ 思考过程  N 字  ⌃"）  无底色 · clip 8dp · padding v=4dp · 标题行可点=在块内开合
   ├─ 图标 15dp Psychology + 标题 13sp（`思考过程`/`思考中…`）   Ui.kt:3267-3274
   ├─ `"${msg.reasoning.length} 字"` 11sp                        Ui.kt:3277-3279
   └─ 正文 13sp/20sp，整块也可点=同 toggle                       Ui.kt:3288-3304
```

挂载点唯一：`ReasoningBlock(view)` 只在 `Ui.kt:2804` 被调用（`if (view.reasoning.isNotBlank())`）。
`buildDisplayItems` 把「正文为空的尾条 assistant」与「正文非空的 assistant」都判成 `Single`
（`ViewModel.kt:3037-3048`，`"assistant" -> msg.text.isBlank() && msg.key != lastKey`），
所以**用户看到的两个折叠块是「过程组」与「紧随其后的那条 assistant 的 ReasoningBlock」**，
视觉上是父子、结构上是兄弟。列表项间距 16dp（`Ui.kt:2604`）。

## 2. 混乱点清单（按严重度）

1. **两个「◎」折叠头视觉同级，却是父/兄弟关系。**
   用户看到：组头 `◎ 过程 · 思考 + 15 个工具 ⌄` 下面紧跟 `◎ 思考过程 301 字 ⌃`，像嵌套两层同款块。
   成因：组头是 `Surface(surfaceVariant×0.6, RoundedCornerShape(12.dp), clickable)`（`Ui.kt:2940-2943`），
   组体只是一个 `padding(start=4.dp, top=6.dp)` 的 Column，**没有底色、没有左边框、没有缩进层差**
   （`Ui.kt:2976-2978`），紧邻的 `ReasoningBlock` 标题行同为 Psychology 15dp 图标 + 13sp 同色文字
   （`Ui.kt:3267-3274` vs `Ui.kt:2952-2962`）。
   影响：分不清哪个是外层容器、哪个是可折叠内容；点错一个（收起整组 vs 只收思考）结果差很多。

2. **两种展开语义、一套视觉。**
   组展开 = 组内**元素出现/消失**（`AnimatedVisibility(expanded)`，`Ui.kt:2975`）；
   工具卡展开 = **卡片内正文展开**（`if (msg.expanded)`，`Ui.kt:3354`），卡片头始终在；
   思考块展开 = 正文出现（`AnimatedVisibility(showContent)`，`Ui.kt:3288`）。
   三者的折叠态都是「一行文字 + 右侧箭头」，箭头图标同为 ExpandLess/More（`Ui.kt:2967`、`3349`、`3281`），
   用户无法从控件形状判断「这一下会不会让后面一大段消失」。

3. **`N 字` 与「耗时/状态」并列而无区隔。** 组内思考行没有字数（`Ui.kt:3036` 只有"思考"），
   字数在组外的 `Ui.kt:3277-3279`；而同一条水平线上，工具行右侧是 `完成 · 3s`（`Ui.kt:3343-3347`）、
   中间是 `bash · 执行中…`（`Ui.kt:3330-3335`）。两类「度量」同为 11sp、同为 secondary，
   位置一个在左（字数在标题右）一个在右（状态在行尾），没有分组或分隔线，
   读起来像同一列的两种字段。

4. **折叠态分不清「还在思考」和「工具在跑」。**
   运行中组头显示 `运行 bash…` 或 `思考中…`（`ViewModel.kt:3063-3066`），依据是
   `messages.lastOrNull { it.role == "tool" && !it.toolDone }`；但思考流也在跑时（尾条 assistant 在组外流式传 reasoning），
   组头会退化成 `思考中…`，而组外的 `ReasoningBlock` 同时显示 `思考中…`（`Ui.kt:3271`）——
   两处同时说「思考中」，且工具卡自身又写着 `· 执行中…`（`Ui.kt:3331`）。三处状态文案互相稀释。

5. **运行中 ↔ 结束 的标题切换会造成宽度/高度抖动。**
   运行中是 `运行 bash…`（含工具名，长度不定）或 `思考中…`，结束瞬间变成
   `过程 · 思考 + 15 个工具`（`ViewModel.kt:3055-3060`，最长形态），字号/内边距不变
   （`Ui.kt:2946`、`2962`），图标从 13dp CircularProgress 换成 15dp Psychology、`Spacer(8.dp)` 保留
   （`Ui.kt:2949-2959`），文字基线偏移 1dp 级、行宽突变，`Spacer(weight(1f))` 把箭头挤到新位置。
   影响：正在读的那一行会在结束时重排一次（与 `autoExpandedOnce` 想避免的跳变是同类问题，但没被覆盖）。

6. **组内思考行没有任何「量」的线索，只能整段读。** `ProcessReasoning` 直接铺全文
   （`Ui.kt:3038`，无 maxLines、无字数、无默认折叠），一个 15 工具的长过程里，
   思考正文会把工具卡整体推到屏幕外；组外却给了字数（`Ui.kt:3277-3279`）。同一个「思考」两种规格。

7. **两套「思考」文案不统一。** 组内叫「思考」（`Ui.kt:3036`），组外叫「思考过程」/「思考中…」
   （`Ui.kt:3271`），组头摘要叫「过程 · 思考 + N 个工具」（`ViewModel.kt:3057`）。
   同一个概念三种措辞，且都与 `docs/UI-CONVENTIONS.md` §5「按钮、状态、标题不加…」之外的命名无对应约定。

## 3. 提案

### 主选：把「思考」收进组内层级，组外不再出现第二个折叠头

- **结构**：`ReasoningBlock` 不再作为独立折叠块出现在过程组之后。去掉 `Ui.kt:2804` 处的独立调用，
  改由 `ProcessItem` 统一渲染「组 → 思考行 → 工具卡」。做法（改动最小）：
  在 `buildDisplayItems` 之前不动分组（见 §5），只把尾条 assistant 的 reasoning 也交给组内渲染——
  即 `ProcessReasoning` 接受 `live` 参数（已有，`Ui.kt:3023`）并承载原来 `ReasoningBlock` 的字数。
- **视觉层差**（三层必须三样）：
  - 组头：保持 Surface `surfaceVariant×SURFACE_TINT_ALPHA` + 12dp 圆角 + `padding(h=12, v=8)` + 13sp Medium。
  - 组体：**加左侧 2dp 竖线**（`Modifier.drawBehind { drawRect(c.outline, size = Size(2.dp.toPx(), size.height)) }`
    或 `border(0.dp)` 替换为 `Row { Box(Modifier.width(2.dp).fillMaxHeight().background(c.outline)); Column { ... } }`），
    缩进从 `start=4.dp`（`Ui.kt:2977`）提到 `start=10.dp`，且**保留无底色**（与组头形成「有底 vs 无底 + 竖线」对比）。
  - 组内思考行：**去掉圆角/去除可点整段**，改成「`思考` 11sp 标签 + 正文 13sp/20sp」的纯文本块，
    左侧再加 10dp 缩进（累计 20dp），右上角给 `N 字` 11sp（把 `Ui.kt:3277-3279` 的口径搬进来）。
  - 工具卡：缩进 20dp、**加一条 1dp 顶部分隔线**（`Divider(color = c.outline, thickness = 0.5.dp)`）与上方思考块隔开；
    标题行两侧对齐（左：图标+名称+`· 执行中…`；右：`完成 · 3s`），字号不变。
  - 展开正文：保持 `start=20.dp`（现 `Ui.kt:3356`），但相对新的卡片缩进要变成 `start=40.dp`（或 32dp），否则和正文同级。
- **状态语义**（每条一个唯一手势）：
  - 组默认：运行中展开、结束后折叠（沿用 `Ui.kt:2935`），但**保留 `autoExpandedOnce`**（见 §5），
    即「运行中自动展开过就保持展开，直到用户点」。
  - 思考正文：**默认展开，超过 600 字折叠成 3 行 + `全文` 按钮**（阈值常量 `REASONING_COLLAPSE_CHARS = 600`）。
    理由：短思考不需要二次点击；长思考不该吃掉工具卡的位置。
  - 工具卡：默认折叠（现状，`Ui.kt:3354`），保留折叠态一行摘要（`Ui.kt:3379-3389`）。
  - 手势唯一化：点组头 = 只看组头/看全部（切换整组）；点思考正文 = 只展开/收起该段思考；
    点工具卡标题行 = 只展开该卡正文；点底部「收起过程」= 收起整组并**滚回组头**
    （现在只 `override = false`，`Ui.kt:2936`，滚动位置不动）。
  - 运行中 vs 结束：运行中组头左侧固定 13dp CircularProgress；结束后固定 15dp Psychology，
    **标题字符串宽度对齐**：运行中也用固定前缀 `过程 · `，即 `过程 · 运行 bash…`，
    避免 `运行 bash…` ↔ `过程 · 思考 + 15 个工具` 的首字符跳变。
  - 保留能力：思考全文可看（阈值折叠 + `全文`）、工具输出可展开（`ToolResultRow` 不动）、一键收起（三处入口保留）。

### 备选：保留两个折叠块，但用「容器描边」把它们焊成父子

- 组头改成 `border(1.dp, c.outline, RoundedCornerShape(12.dp))` + **无底色**；
  组体改成 `Surface(surfaceVariant×0.4, RoundedCornerShape(0.dp))` 的整块浅底（把层级反过来：容器无底、内容有底），
  内部所有行统一 16dp 缩进、行间 0.5dp 分隔线；
  `ReasoningBlock` 作为组体第一个子行出现（字号降到 12sp、图标 13dp），与工具行同级。
- 状态语义同主选，但「点思考行」= 只切换思考正文，「点组头」= 整组；视觉上靠描边+缩进区分，不靠圆角。
- 代价：浅底块越高越像一整块"代码块"，与消息正文（无底）对比度偏强；深色下 `#1B2130` 大面积铺开会显脏。

## 4. 可机检条款（给 `check-ui.sh`，沿用 `$UI` + pass/fail + `awk` 落临时文件的口径）

1. 组内不再出现第二个「Surface + RoundedCornerShape」折叠头：
   `awk '/private fun ProcessItem\(/,/^\/\*\* 过程组里的一段思考正文/' "$UI" | grep -c 'Surface('` 必须等于 1。
2. 思考行字号 < 组头字号：解析 `ProcessReasoning` 段内 `Text("思考"` 的 `fontSize = N.sp` 与 `ProcessItem` 组头标题的
   `fontSize = N.sp`，要求 `reasoning_sp < header_sp`（当前 11 < 13 已满足，改为回归保护）。
3. 工具卡缩进 > 思考行缩进：`ToolRow` 内出现 `padding(start = 40.dp)`（或 >= 32.dp）且
   `ProcessReasoning` 段内出现 `padding(start = 20.dp)`，且前者数值大于后者。
4. 组体有竖线/分隔线：`ProcessItem` 段内必须命中 `drawRect` 或 `Divider(`/`HorizontalDivider(` 之一。
5. 组外无第二折叠头：`grep -c 'ReasoningBlock(' "$UI"` 必须为 0（主选），或必须为 1 且该调用位于
   `ProcessItem` 段内（备选）；同时 `awk '/private fun MessageItem\(/,/^@Composable/' "$UI" | grep -c 'ReasoningBlock'` 必须为 0。
6. 运行中/结束标题同前缀：`processRunningLabel` 返回值必须 `startsWith("过程 · ")`
   （纯函数断言，建议加在 `ProcessGroupTest`：`assertTrue(processRunningLabel(g).startsWith("过程 · "))`）。
7. 思考折叠阈值是命名常量且被使用：`grep -q 'REASONING_COLLAPSE_CHARS' "$UI"` 且该常量在
   `ProcessReasoning`（或新 `ReasoningBody`）段内被引用一次以上。
8. 三处收起入口仍在：`awk '/private fun ProcessItem\(/,/^\/\*\* 过程组里的一段思考正文/' "$UI"` 落临时文件后
   必须同时命中 `override = !expanded`、`收起过程`、`onCollapse`（现在 `check-ui.sh` #25 已覆盖 `onCollapse`/`收起过程`/底部行，此条与新结构对齐后扩一条 `override = !expanded`）。

## 5. 不建议改的部分

1. **三处收起入口**（组头 `Ui.kt:2943`、思考整段 `Ui.kt:3033`、底部 `Ui.kt:3000`）：
   这是 `check-ui.sh` #25 的验收面（"不用翻回标题行"），删任何一处都是能力回退；
   要改的是它们的**语义唯一化**（§3），不是数量。
2. **`autoExpandedOnce` 的防跳变语义**（`Ui.kt:2931-2935`）：运行中自动展开过就不再在结束时自动折叠，
   是修「阅读位置被顶飞」的既有结论，`check-ui.sh` #26b 直接 grep 这个标识符（`grep -qF 'autoExpandedOnce' "$UI"`）。
   改成「结束即折叠」会重新引入跳变，尤其与新增的 `ReadAnchor` 锚定逻辑会打架。
3. **`buildDisplayItems` 的分组规则**（`ViewModel.kt:3018-3052`）：尾条 assistant 独立成条是有意的——
   它代表"正在写的回答"，正文一出现就要顶在过程组外面。改分组会动到 `ProcessGroupTest` 与分叉/分享/选择的 key 映射，
   收益远小于改渲染层。§3 主选在渲染层解决，不碰这个纯函数。
4. **`ToolResultRow` 的 `take(4000)` / `maxLines = 60`**（`Ui.kt:3412-3417`）：是长输出不卡帧的既有折衷。
5. **工具卡折叠态一行摘要**（`Ui.kt:3379-3389`）：`tool_progress` 实时输出靠它可见，删了运行中就只剩工具名。

## 待确认（矛盾/缺证）

- 用户描述的第二个块「**浅底**圆角」：代码里 `ProcessReasoning`（`Ui.kt:3029-3034`）与 `ReasoningBlock`
  标题行（`Ui.kt:3259-3264`）都只有 `clip(RoundedCornerShape)`、**没有 `.background(...)`**；
  真正有 `surfaceVariant×0.6` 浅底的只有组头（`Ui.kt:2941`）。因此"两个同款浅底"在源码层面不完全成立，
  可能是截图观感（8dp clip + 16dp 项间距）或用户装的旧构建。不影响主结论（两个折叠头并存、层级不可辨）。
- 设备上的实际版本未核对（未跑 adb，本次只读源码）。

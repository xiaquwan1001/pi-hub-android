# CONSISTENCY — mobile-r6 同类检查台账（窄屏/大字号溢出 + 入口语义）

扫描范围：`pi-hub-android/app/src/main/java/dev/pi/hub/`（重点 `Ui.kt` 全 4k 行），
方法：`grep` 出所有「路径/符号输入/长按/⋮/菜单」出现点，逐条在真机 1.0 与 1.3（`settings put system font_scale 1.3`）字号下看一遍。
状态：**改** = 本轮已改；**登记** = 明确不改并写理由（下轮可做）。

## A. 窄屏 / 大字号下会截断、溢出、挤成一条

| # | file:line | 现状 | 处置 |
|---|---|---|---|
| A1 | `Ui.kt:1359` `CwdChip` chip 本体 | 原样显示绝对路径 + `widthIn(max=220.dp)` 单行 → 满宽都是 `/home/xuqianhui/…` 前缀，末尾被 `Ellipsis` 吃掉 | **改**：`pathDisplayLabel(cwd, home)`（`~` + 末两段 + `…`） |
| A2 | `Ui.kt:1404-1420` CwdChip 下拉项（两行候选） | 每条单行 `Text(path)`，窄屏只剩根前缀 | **改**：两行候选（末段加粗 + 缩写的父目录） |
| A3 | `Ui.kt:1447` 手动输入框（PathField） | 裸 `OutlinedTextField`，无联想；`/`、`_`、`-` 全靠软键盘 | **改**：`PathField`（联想 + 粘贴 + `~` 解析） |
| A4 | `Ui.kt:3203` 工作区头副标题 | 原样路径单行，10sp，窄屏只看到 `/home/xuqianhui/...` | **改**：`pathDisplayLabel` |
| A5 | `Ui.kt:3530` 工作区二级页标题下路径 | 同上，11sp 原样 `workspace.path` | **改**：`pathDisplayLabel` |
| A6 | `Ui.kt:1651` 插件面板「目录 X」 | 原样 `host.agentDir`，10sp 单行 | **改**：`"目录 " + pathDisplayLabel(...)` |
| A7 | `Ui.kt:2977-2990` 抽屉底栏「服务器设置 + baseUrl」 | `widthIn(max=140.dp)` 固定宽 + 左侧标签：1.3 字号实测**两段文字重叠**（长截图 r6-36 修复前） | **改**：右侧改 `weight(1f)` + `TextAlign.End` + 尾部省略（修后 r6-36 不再重叠） |
| A8 | `Ui.kt:1179` 动作浮层标题（会话标题 / 工作区名） | 新增组件；标题与副标题都 1 行省略，卡片 `widthIn(max=340.dp)` | **已按窄屏设计**：1.3 字号实测不溢出（r6-35） |
| A9 | `Ui.kt:366` `ConnectScreen`「默认工作目录」 | 裸 `Field`（单行、无联想、不认 `~`），是**第三处**路径输入 | **登记**：该屏在未配置/连接前渲染，不持 `UiState`/`vm`；接线属引导流程改动，且用户此刻通常还没有可用连接。下轮把 `PathField` 抽成可注入 `listing/home` 的无状态组件后再接 |
| A10 | `Ui.kt:2362` 工具行 detail（命令/cwd 摘要） | 11sp 单行省略；内容是**命令文本**不是路径字段 | **登记**：省略即可，改缩写会误导命令 |
| A11 | `Ui.kt:3335` `StatRow` 值列 | `weight(1f)` + 右对齐，无 `maxLines`：特大字号下长数字会换行而不是截断 | **登记**：换行不丢信息，可接受（1.3 字号实测未把行撑破） |
| A12 | `Ui.kt:1390` chip 最大宽 220dp | 1.3 字号 + `~` 缩写后仍放得下末两段（r6-33） | 不改，留作回归口径 |

## B. 入口语义不一致（长按 / 点击 / ⋮ 触发不同范式）

| # | file:line | 现状 | 处置 |
|---|---|---|---|
| B1 | `Ui.kt:1179`（会话长按 → 浮层） | 原来：会话长按 `vm.startSessionSelection(id)` **直接进全屏选择模式** | **改**：长按弹 `ActionSheet`；`多选（分享 / 删除）` 是其中一项，点它才进选择模式（r6-27 → r6-28） |
| B2 | `Ui.kt:3177` 工作区长按 | 原来：**没有长按**，只有右侧 ⋮ 的 `DropdownMenu` | **改**：`combinedClickable(onLongClick = onMenu)`，与 ⋮ 同一个浮层（r6-30） |
| B3 | `Ui.kt:3229` 工作区 ⋮ | 原来：`DropdownMenu`（另一套圆角/宽度/动画） | **改**：与长按共用 `ActionSheet`（r6-31，uiautomator 文本逐项一致） |
| B4 | 会话行右侧 ⋮ | **不存在**；会话只有「点=打开」「长按=浮层」两个入口 | **登记**：PLAN §2 提到「会话行右侧 ⋮」，但行内已有标题/预览/绿点，再加 ⋮ 会挤压窄屏；本轮选择「长按为唯一入口」，与工作区「长按 = ⋮」语义对齐。若下轮要加，直接复用 `ActionSheetTarget.SessionTarget` |
| B5 | `Ui.kt:1908` / `Ui.kt:1961` 消息气泡长按 | 仍是锚定气泡位置的 `DropdownMenu`（复制/重发/fork 等） | **登记**：消息菜单锚定在气泡旁（位置信息有价值），与会话/工作区这种「列表项动作」不同层；本轮只统一后两者，避免把气泡菜单变成全屏模态 |
| B6 | `Ui.kt:3051` `DrawerOverflowMenu`（抽屉标题行 ⋮，单项导出） | `DropdownMenu` 单项 | **登记**：单项抽屉级操作，`ActionSheet` 的「标题+列表」壳反而更重；#2 的诉求是「不要单占一行」，已满足（r6-11 vs r6-21） |
| B7 | `Ui.kt:3077` / `Ui.kt:3092` 选择模式工具条与底部操作条 | 选择模式仍用顶部 `SelectionToolbar` + 底部 `SelectionActionBar` | **登记**：这是**模式内**操作条（不是列表项入口），与 `ActionSheet` 不冲突；进入模式必须显式点「多选」（B1） |
| B8 | 附件/推理/模型 chip 的 `DropdownMenu` | 三处下拉均为「选一个值」而非「对某对象执行动作」 | **登记**：语义是选择器，不并入 `ActionSheet` |

## C. 本轮新引入的一致性口径（供后续加功能复用）

1. 路径展示**只准**走 `shortenPath` / `pathDisplayLabel` / `pathLeaf` / `pathParent`（`Ui.kt:3634-3690`）；`check-ui.sh` 断言 7/7b 会数调用点。
2. 路径输入**只准**用 `PathField`（`Ui.kt:3909`）：主机 `list=1` 是主路径，失败按 404/403/401/超时分别给文案并退化本地候选；`~` 一律在提交前由 `resolveHomePath` 展开。
3. 列表项动作浮层**只准**用 `ActionSheet`（`Ui.kt:3976`）；`check-ui.sh` 断言 10 要求全文件唯一定义。

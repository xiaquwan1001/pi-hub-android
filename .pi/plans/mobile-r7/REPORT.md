# REPORT — mobile-r7 / A1 安卓客户端（真·上下文菜单 · 速率字段消费 · 回归）

日期：2026-12-06 ｜ lane：A1（单 writer，独占真机 `MDX5T20730009849`）
设备包：release 签名 `versionName=0.4.0` / `versionCode=5`，`app-release.apk` sha256 `bd4860a951349504f0723add5d08a41293c045cc0302885cea2b1f59f3a8897a`
（覆盖安装 `install -r`：`firstInstallTime=2026-12-05 19:50:49` 未变，配对令牌保留）。
服务端：本机 hub（`127.0.0.1:6768`，真机经 `adb reverse tcp:6768`）；`/stats` 已带 `tokensPerSecond`/`cacheHitRate`。

## 1. 需求 → 交付（file:line 为最终源码位置）

| # | 交付 | 关键位置 | 证据 |
|---|---|---|---|
| A1-a 真·上下文菜单 | 唯一的菜单实现从 `Dialog`（全屏遮罩 + 居中卡片）换成锚定触点的 `Popup`：`PopupProperties(focusable = true)` + 自定义 `PopupPositionProvider`（左上角钉触点、下方放不下上翻、左右 clamp 进窗口，**不看 anchorBounds**，坐标就是窗口绝对坐标） | `ActionSheet` `Ui.kt:4077`、`TouchMenuPositionProvider` `Ui.kt:4057`、`PressPointTracker` `Ui.kt:4025`、`Modifier.trackPressPoint` `Ui.kt:4036` | 四张截图从触点长出（r7-04/06/07/09）；点外部即消失（r7-05/10） |
| A1-a 触点来源 | `combinedClickable` 的 `onLongClick` 不带坐标 ⇒ `trackPressPoint` 在 `PointerEventPass.Initial` 记下 down 点（只观测不消费，点击/涟漪/长按判定仍归 `combinedClickable`），坐标 = `positionInWindow()` + 本地 offset | `Ui.kt:4036-4054` | uiautomator：触点 y=1063 → 菜单标题 top=1103（12dp 内边距 = 40px），见 DEVICE-VERIFY §2 |
| A1-a 四处同一 Popup | 会话长按 `Ui.kt:3469`→`Ui.kt:1224`；工作区长按 `Ui.kt:3207`→`Ui.kt:1235`；工作区 ⋮ `Ui.kt:3266`（锚组件右下角 `press.tail()`）；消息气泡长按 `Ui.kt:1993`（用户）/`Ui.kt:2055`（助手） | `ActionSheetTarget` 带 `anchor`（`Ui.kt:4003`） | `check-ui.sh` 13/14/15 三条，`ActionSheet(` 5 处（1 定义 + 4 调用） |
| A1-b 菜单项与 B1 | 会话菜单不新增行内 ⋮（B1 写进 `CONSISTENCY.md`）；`多选（分享 / 删除）` 仍在菜单里（`Ui.kt:1228`，真机点它 → `已选 1`）；消息菜单能力集合不变：复制全文/朗读/用量统计/分叉会话/选择此轮/分享此轮（`messageMenuActions` `Ui.kt:2193`） | 同上 | r7-11/12（菜单→多选→已选 1）、r7-09（六项齐全） |
| A1-c 速率字段 | `RemoteStats` 增可空 `tokensPerSecond` / `cacheHitRate`（`Api.kt:139`、解析 `Api.kt:677`）；统计面板 `server.tokensPerSecond?.let` / `server.cacheHitRate?.let`（`Ui.kt:3345`）——缺失/null 就不显示 | `Api.kt`、`Ui.kt:3345` | r7-20：面板显示 `生成速率 74.3 tok/s`、`缓存命中率 99.4%`（服务端同值） |
| A1-d 回归 | `PathField` 联想 + 两行候选 + 粘贴入口、`多选` 入口、教程屏入口全在 | `PathField` `Ui.kt:3953`、`messageMenuActions`、`TutorialScreen` | r7-16（`路径（~ 代表 home）`+`候选（点一下补全）`+两行 `公共 / ~`）、r7-12、r7-15（教程 21 个文本节点） |

## 2. 静态断言（追加进 `.pi/plans/mobile-r3/check-ui.sh`，旧 1–12 段未改）

新增 13/14/15/16 四条：

- **13** `ActionSheet` 函数体必须是 `Popup(` + `properties = PopupProperties(focusable = true)` + `popupPositionProvider`，且**不得**出现 `Dialog(`/`AlertDialog(`/`ModalBottomSheet`/`fillMaxSize(`；`class TouchMenuPositionProvider(` 唯一。
- **14** 四处触点齐全：`trackPressPoint(`≥5、`ActionSheet(`≥5、`onSessionMenu: (SessionItem, IntOffset)`=2、`onWorkspaceMenu: (Workspace, Int, IntOffset)`≥1、`messageMenuActions(`≥3、`onOpenMenu(press.tail())`≥1、`onLongClick = { onLongClick(press.lastPress) }`≥1。
- **15** 无「长按直进全屏/模态」：不含 `onLongClick = { vm.startSessionSelection`、不含 `onLongClick = { onSessionMenu(`（丢了触点）、不含 `ModalBottomSheet`；消息长按开菜单 2 处。
- **16** A1-c：`Api.kt` 两个可空字段 + `optDouble` 解析；`Ui.kt` 两处 `?.let`。

坏样本（各跑一次判红，`sha256sum` 前后一致 `d0989f24…`，日志 `/tmp/pi-hub-ui-r7/r7-check-ui-negative.log`）：

```
FAIL 13 菜单不是锚定触点的 Popup（缺: Popup( focusable=true popupPositionProvider 出现:Dialog/全屏遮罩 位置钳制器=1）
FAIL 14 上下文菜单调用点不全（trackPressPoint=4<5 …）
FAIL 10d+14+15 会话长按直进全屏选择模式
```

恢复后 `bash .pi/plans/mobile-r3/check-ui.sh` → `fails=0 skips=0`（exit 0）。

## 3. 单测

新增 `app/src/test/java/dev/pi/hub/ContextMenuPositionTest.kt`（4 条：命中即从触点长、下方越界上翻、右下贴边 clamp、菜单比窗口大时贴 0/0）。
`./gradlew :app:testDebugUnitTest` 全绿：`ContextMenuPositionTest 4`、`PathDisplayTest 15`、`ProcessGroupTest 12`、`UpdateTest 13`，共 **44**，failures=0 errors=0。

## 4. 实测数字

- 菜单落位：会话长按触点 `(400,1432)` → 菜单标题 top `1472`（差 40px = 12dp 内边距）；工作区长按触点 `(400,1063)` → 标题 top `1103`；消息长按触点 `(600,1200)` → 首项 top `1213`。即 **菜单左上角 = 触点**。
- 点外部：`uiautomator` 里 `多选（分享 / 删除）` / `复制全文` 节点数 `0`（r7-05/10），抽屉仍开着（Popup 吃掉外部点击，不误关抽屉）。
- 窄屏 `wm size 900x2000`：菜单 bounds `[2,1530][900,1690]`，未越界；1.3 字号：菜单 1 行省略不重叠（r7-17）。测完 `wm size reset` + `font_scale` 回 `1.0`（已核实）。
- `/stats` 真值：`01a248fb…` → `tokensPerSecond 93.6 / cacheHitRate 0.9932`；面板实测 `74.3 tok/s / 99.4%`（对应当前打开会话）。

## 5. 验收命令原样结果

```
$ bash .pi/plans/mobile-r3/check-ui.sh
… PASS 13 / 14 / 15 / 16
fails=0 skips=0                      # exit 0

$ cd ~/pi-hub-suite && bash .pi/plans/mobile-r3/gate.sh --lane all
[gate] PASS BOUNDS hub / [gate] PASS BOUNDS android
[gate] fails=0 skips=0
[gate] RESULT: PASS                  # exit 0
```

## 6. 偏差与未做（记账）

1. **函数名仍是 `ActionSheet`**：`check-ui.sh` 旧段 10 按名字数「定义 1 处、调用 ≥3 处」。改名会让旧段变红（「旧段不动」），所以保留名字、实现换成 `Popup`，并在 doc 注释里写明「已不是 sheet」。同理旧段 10c 要求 `WorkspaceHeader` 里出现 `onLongClick = onMenu`：改成局部 `val onMenu: () -> Unit = { onOpenMenu(press.lastPress) }`（`Ui.kt:3207`），字面保留、语义是「长按 → 同一菜单」。
2. **⋮ 没有触点**：锚点用组件右下角 `press.tail()`（`Ui.kt:3266`），菜单仍从 ⋮ 附近长出（r7-07）。
3. **A1-c 只做统计面板**（`UsageDialog` 的服务端分支），没做「会话脚注」：安卓没有网页那种常驻脚注行，常显会挤占窄屏（与用户「减少固定占用」同向）。字段缺失时整行不渲染。
4. 上一轮登记项未动：`ConnectScreen` 的「默认工作目录」仍是裸 `Field`（路径输入第三处，未接 `PathField`）。
5. 没有 `git add` / `git commit`（按派单，由父会话决定）。

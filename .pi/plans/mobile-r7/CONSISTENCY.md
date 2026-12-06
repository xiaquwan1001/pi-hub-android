# CONSISTENCY — mobile-r7 同类检查台账（菜单范式 / 入口语义 / 触点锚定）

扫描范围：`pi-hub-android/app/src/main/java/dev/pi/hub/{Ui.kt,Api.kt}`。
方法：`grep` 出全部「长按 / ⋮ / 菜单 / Popup / Dialog」出现点，逐条在真机跑一遍；`check-ui.sh` 13–16 段固化口径。

## A. 用户决策（B1）：会话行**不加**右侧 ⋮

| 编号 | 决策 | 落地 |
|---|---|---|
| B1 | 用户原话「刻意不添加右侧 ⋮」 | **不改**：会话行保持「点=打开 / 长按=菜单」，`SessionRow`（`Ui.kt:3444`）里没有任何 `MoreVert`/`IconButton`；`多选（分享 / 删除）` 仍只在长按菜单里（`Ui.kt:1228`）。工作区头有 ⋮ 是因为它同时是「新对话/折叠/查看全部」的入口（`Ui.kt:3266`），与会话行不同层。`check-ui.sh` 14 段只数「会话长按带触点」，不引入行内控件。 |

## B. 菜单范式（B2 / A1-a）：只准锚定触点的 Popup，禁止模态

| # | 位置 | 处置 |
|---|---|---|
| B1 | `ActionSheet`（`Ui.kt:4077`） | **改**：`Dialog` + 全屏遮罩 → `Popup(popupPositionProvider = TouchMenuPositionProvider, properties = PopupProperties(focusable = true))`；点外部/返回键/失焦即销毁 |
| B2 | `TouchMenuPositionProvider`（`Ui.kt:4057`） | **新增**：左上角钉触点、下方放不下上翻、左右 clamp 进窗口；坐标是窗口绝对坐标，故不看 `anchorBounds` |
| B3 | `PressPointTracker` + `Modifier.trackPressPoint`（`Ui.kt:4025/4036`） | **新增**：`combinedClickable.onLongClick` 不带坐标 ⇒ 在 `PointerEventPass.Initial` 记下 down 点（只观测不消费），点击/涟漪/长按判定仍归 `combinedClickable` |
| B4 | `MessageActionMenu`（旧 `DropdownMenu`） | **删**：消息长按也走同一个 `ActionSheet`（`Ui.kt:1993/2055`），项由 `messageMenuActions`（`Ui.kt:2193`）算，能力集合不变 |
| B5 | 其余 `DropdownMenu`（附件/推理/模型 chip、抽屉标题行 ⋮） | **登记不改**：语义是「选一个值」或单项抽屉操作，不是「对某对象执行动作」；`DropdownMenu` 本身也是锚定触点的弹出层，不违反 B2 |
| B6 | 选择模式工具条 / 底部操作条 / `AlertDialog`（删除确认等） | **登记不改**：模式内操作条与二次确认框，不是「列表项入口菜单」 |

## C. 本轮口径（供后续加功能复用）

1. 任何「长按某项 → 动作」**只准** 调 `ActionSheet(anchor = …)`：触点来自 `Modifier.trackPressPoint(press)` + `press.lastPress`；无触点的图标入口用 `press.tail()`。
2. `check-ui.sh` 13 段守「实现是 Popup 且无 Dialog/全屏遮罩」，15 段守「不得有长按直进全屏/模态」。
3. 服务端 `/stats` 字段只增不改：客户端一律按可空字段消费（`RemoteStats.tokensPerSecond/cacheHitRate`），缺失即不渲染，不报错。

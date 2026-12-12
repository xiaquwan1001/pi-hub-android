# ui-r16 lane D —— 输入栏「默认一行」+ ＋ 浮标（R5）

用户口径（PLAN §0 R5 / REQUESTS）：左侧模式切换单独占太多空间 ⇒ 收紧左空隙；加号的展开功能提为上方浮标，
底部输入栏默认**一行**：左=发送模式切换、右=发送（执行中其上加停止），其余控制由加号浮标提出。

## 改动形状

- `Ui.kt` / `InputBar`：输入 `Surface` 外包 `Box(fillMaxWidth())`。
  - `Surface` 内 `Row(padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Bottom)`：
    左 = 模式键 `heightIn(min = 40.dp).width(32.dp)`（原 40dp）、中 = 文本域、右 = `InputActionColumn`。
  - `InputActionColumn` 只剩 停止（仅执行中）/ 发送（`inputActionOrder()` = `[stop?, send]`）；`INPUT_ACTION_PLUS` 常量删除。
  - ＋ 浮标：`Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = (-14).dp).size(32.dp).shadow(2.dp, CircleShape)
    .clip(CircleShape).background(...).border(1.dp, c.outline, CircleShape).clickable { panelExpanded = !panelExpanded }
    .semantics { contentDescription = "扩展面板" })`；开的是同一个 `panelExpanded`，面板仍在上方展开。
- 保持不变：附件缩略行、`ModeHintBubble`、命令建议、`canSend`（`value.trim().isNotBlank()`）、`ComposerPanel` 五项。
- `check-ui.sh`：#40/#41/#42 按新形状改写（意图不变：低频功能进面板、顺序有纯函数单测），新增 #64，条数 75→76；
  另有两处连带锚点改写（同一形状变更导致，意图不变）：#3「InputBar 接面板开合」改判 `{ panelExpanded = !panelExpanded }`，
  #50「＋ 不是面板开合开关」同上。

## 阴性对照（每条锚点改坏 ⇒ 必红，改回 ⇒ 绿）

| 注入的坏值 | 结果 |
|---|---|
| 常驻列塞回 `INPUT_ACTION_PLUS` 格 | FAIL #40 + #64 |
| 发送格改回 `else ->`（`INPUT_ACTION_SEND` 消失） | FAIL #40 |
| `inputActionOrder` 塞回 `add(INPUT_ACTION_PLUS)` | FAIL #41 + #64 |
| 浮标丢 `contentDescription = "扩展面板"` | FAIL #41 |
| `InputActionOrderTest` 删「＋ 不在常驻列」断言 | FAIL #42 |
| 浮标 `offset(x = (-6).dp, y = (-14).dp)` → `(0, 0)` | FAIL #64 |
| 浮标 `.size(32.dp)` → `.size(40.dp)`（>36dp） | FAIL #64 |
| Row `padding(start = 8.dp` → `start = 12.dp`（改前） | FAIL #64 |
| 浮标 `.align(Alignment.TopEnd)` → `TopStart` | FAIL #64 |
| 浮标丢 `.border(1.dp, c.outline, CircleShape)` | FAIL #64 |
| 模式键丢 `contentDescription = sendModeDesc(steer)` | FAIL #41 + #64 |
| 模式键 `.width(32.dp)` → `.width(40.dp)` | FAIL #64 |

改回后 `bash .pi/plans/mobile-r3/check-ui.sh` = `fails=0 skips=0`（76 条）。

## 构建 / 单测

`slots run pi-hub-android:ui16-d --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain`
→ BUILD SUCCESSFUL；`testDebugUnitTest` 601 条 0 失败（`InputActionOrderTest` 5 条）。

## 待真机（lane G）

浮标上移 14dp 后，面板展开时两者右上角有约 6dp 视觉重叠（面板底色与浮标同为 surfaceVariant，浮标带边框/阴影）；
真机若觉得挤，把 `y` 收到 `(-10).dp` 即可（#64 只钉 `TopEnd` + `offset(` + 直径 ≤ 36dp）。

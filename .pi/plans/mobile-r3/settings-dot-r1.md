# settings-dot-r1：抽屉顶栏化简（连接状态点搬出来 + ⋮ 直连服务器设置）

> 用户口径（2026-12-13 15:53，截图 `Screenshot_20261213_155345.jpg`）：
> 「化简安卓端的设置标识，直接把那个红点/绿点标识连接状态放到外面，竖向的三个点直接进入服务器设置，省的一次展开」。

## 旧形状（v0.28.0）

标题行右侧只有一颗 ⋮；点开是两项菜单：①「服务器设置」（leading = 三色状态点，副标题 = 主机地址）
②「服务器状态」（info 图标）⇒ 看状态要先展开一次，进设置也要先展开一次。

## 新形状（v0.28.1）

| 元素 | 位置 | 行为 |
|---|---|---|
| 三色状态点（10dp 圆点，40dp 热区） | 「Pi」右侧、⋮ 左侧，**常驻** | 点击弹原「服务器状态」详情（颜色含义 / token / 最近错误）；`contentDescription = "服务器状态"` |
| ⋮ | 标题行最右 | 单击直接 `onSettings()` 进设置页；`contentDescription = "服务器设置"`；不再有 `DropdownMenu` |
| 主机地址 | 设置页里本来就有 | 菜单副标题那句去掉，不再重复 |

颜色口径未变：绿 = `serverOk && !checking`；黄 = 检查中或未连上但无错；红 = 未连上且有错（`serverStatusColor()`）。

## 判据（机检）

`bash .pi/plans/mobile-r3/check-ui.sh`

- **#9 改写**（旧谓词作废，新谓词 9 条锚点）：标题行必须 `background(statusColor)` + `clickable { showServerStatus = true }` +
  `contentDescription = "服务器状态"` + `DrawerOverflowMenu(onSettings = onSettings)`；`DrawerOverflowMenu` 体内**不得**出现
  `DropdownMenu(`/`DropdownMenuItem`/`Text("服务器设置")`/`Text("服务器状态")`，且必须有 `onClick = onSettings`；
  能力不丢：`导出会话（HTML）` 仍在。
- **#72 保留**：抽屉底部不得再有整行「服务器设置」（文案或 contentDescription），底部高度归会话列表。
- **阴性控制（实测）**：把 `Ui.kt` 换回 v0.28.0（`git show HEAD:…`），#9 立刻红：
  「缺 标题行没有常驻连接状态点 / 状态点没接详情 / 缺无障碍文案 / 标题行没挂直连设置的 ⋮ / ⋮ 仍是下拉菜单 / ⋮ 仍有菜单项 / ⋮ 仍画两行菜单文字 / ⋮ 的 onClick 没直连 onSettings」共 9 条；换回新文件即 PASS。

## 读数

| 项 | 结果 |
|---|---|
| `check-ui.sh` | `fails=0 skips=0`（#72 条 → #9/#72 全 PASS） |
| 套件 master gate `bash .pi/plans/mobile-r3/gate.sh --lane all` | `fails=0 skips=0 RESULT: PASS`（同批把 `pi-hub/docs/PROTOCOL-COMPAT.md` 矩阵行改成 0.28.1） |
| `scripts/gate.sh --fast` | `FAIL=0 SKIP=0` |
| `:app:testDebugUnitTest` + `:app:assembleDebug`（slots） | BUILD SUCCESSFUL |
| 版本 | 0.28.1 / versionCode 55 |

## 未做（需真机）

真机截图取证（顶栏状态点三态 + ⋮ 一次点击到设置页）留待设备租约：设备侧脚本沿用
`/tmp/pi-hub-ui-peek/verify_peek.py` 口径，落 `/tmp/pi-hub-ui-r3/r3-*-settings-dot.png`。

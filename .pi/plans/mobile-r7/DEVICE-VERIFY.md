# DEVICE-VERIFY — mobile-r7 / A1 真机取证（华为 ELS-AN00 `MDX5T20730009849`）

装包：`bash scripts/release-android.sh` → `adb -s MDX5T20730009849 install -r app-release.apk`（**未 uninstall**）
包信息：`versionName=0.4.0` `versionCode=5`，sha256 `bd4860a951349504f0723add5d08a41293c045cc0302885cea2b1f59f3a8897a`，
`firstInstallTime=2026-12-05 19:50:49`（未变 ⇒ 配对令牌与偏好保留），`lastUpdateTime=2026-12-06 11:19:34`。
服务端：本机 hub 监听 `127.0.0.1:6768`，真机经 `adb -s MDX5T20730009849 reverse tcp:6768 tcp:6768`（未建 reverse 时首页显示「未连接服务器」，r7-01）。
截图目录：`/tmp/pi-hub-ui-r7/`（21 张，命名 `r7-NN-*.png`）。

## 1. 四处上下文菜单（能看出从触点附近长出）

| 场景 | 截图 | 触点（px） | 菜单实测 bounds | 结论 |
|---|---|---|---|---|
| 会话长按 | `r7-04-session-longpress.png` | `(400,1432)` | 标题 `[259,1472][1147,1552]`；`多选（分享 / 删除）` `[206,1662][1200,1822]` | 菜单 **bounds.top=1472**，= 触点 + 12dp 内边距 ⇒ 从触点向下长出 |
| 工作区长按 | `r7-06-workspace-longpress.png` | `(400,1063)` | 标题 `[259,1103][667,1183]`（`~/lobcorp-remake-rs` `[259,1190]`）；`查看全部会话（2）` `[206,1293][1200,1453]` | **bounds.top=1103** = 触点 + 40px（12dp） |
| 工作区 ⋮ | `r7-07-workspace-dots.png` | 图标中心 `(970,1063)` | `查看全部会话（2）` `[206,1398][1200,1558]`（锚 `press.tail()` = 该行右下角） | 菜单从 ⋮ 所在行的右下角展开，右/下越界自动 clamp |
| 消息气泡长按 | `r7-09-message-longpress.png` | `(600,1200)` | `复制全文` `[206,1213][1200,1373]`、`朗读`、`用量统计`、`分叉会话`、`选择此轮`、`分享此轮` | **bounds.top=1213** = 触点 + 13px（4dp 卡片内边距）；六项与 r6 能力集合一致 |

## 2. 销毁路径（点外部 / 失焦）

- `r7-05-outside-tap-dismiss.png`：会话菜单 → 点 `(600,2300)` → `uiautomator` 里 `多选` 节点数 `0`，抽屉仍开着（Popup `focusable` 吃掉外部点击，不误关抽屉）。
- `r7-10-message-outside-dismiss.png`：消息菜单 → 点 `(300,2400)` → `复制全文` 节点数 `0`。
- 返回键：会话菜单开着时 `input keyevent KEYCODE_BACK` → `多选` 节点数 `0`、抽屉仍开着（`服务器设置` 节点在）⇒ 只销毁菜单、不退抽屉/退 App（`PopupProperties(focusable = true)` 的默认 `dismissOnBackPress`）。

## 3. A1-b 菜单项 / 多选入口（不回归）

- `r7-11-session-menu-multiselect.png`：会话菜单里 `多选（分享 / 删除）` `[206,1662][1200,1822]`。
- `r7-12-multiselect-mode.png`：点它 → 顶部「已选 1 / 全选 / 取消」，底部「生成分享内容 / 删除选中 / 取消」，行首出现单选圈 ⇒ 长按不再直进全屏选择，必须显式点「多选」。
- 会话行内无 ⋮（B1）：抽屉截图 `r7-03-drawer.png` 里会话行只有标题+预览+绿点。

## 4. A1-c 速率字段（真服务端 + 真实渲染）

- 服务端：`curl /v1/sessions/01a248fb-e300-7090-9fbe-2af0e3fa6d35/stats` → `tokensPerSecond 93.6`、`cacheHitRate 0.9932`。
- 真机：`r7-20-usage-dialog.png`（消息长按 → 用量统计）里 `生成速率 74.3 tok/s` `[468,1757]`、`缓存命中率 99.4%` `[468,1847]`（对应当前打开会话，与服务端同源字段）。
- 缺字段时整行不渲染（`server.tokensPerSecond?.let`），老 hub 不报错。

## 5. 窄屏 / 1.3 字号

- 窄屏：`adb shell wm size 900x2000`（307dp 宽）→ `r7-18-narrow-drawer.png`（抽屉占满、工作区名省略号、无重叠）+ `r7-19-narrow-menu.png`（长按菜单 `多选` bounds `[2,1530][900,1690]`，贴在触点下方且不越界）。
- 1.3 字号：`settings put system font_scale 1.3` → `r7-17-font13-menu.png`（菜单标题 1 行省略、`多选（分享 / 删除）` 完整）。
- 已复位：`wm size reset` → `Physical size: 1200x2640`；`settings get system font_scale` → `1.0`。

## 6. A1-d 回归（三条路径走通）

- 路径联想：`r7-16-pathfield.png` — 新建工作区对话框 `路径（~ 代表 home）` + `候选（点一下补全）` + 两行候选（末段 `公共`/`模板` + 父目录 `~`）+ 每行 `补全` 按钮。
- 多选入口：见 §3。
- 教程屏：`r7-15-tutorial.png` — 设置页 `使用教程` `[80,2414][781,2486]` → 教程页 21 个文本节点（`三步走`/`不同网络下怎么接、怎么配对`/`当前服务器地址` 等）。

## 7. 复现入口

```bash
A="-s MDX5T20730009849"
adb $A shell input keyevent KEYCODE_WAKEUP && adb $A shell input swipe 600 2100 600 500 150
adb $A reverse tcp:6768 tcp:6768                       # 本机 hub 只监听 127.0.0.1
adb $A install -r app/build/outputs/apk/release/app-release.apk
adb $A shell am start -n dev.pi.hub/.MainActivity
adb $A shell input swipe 400 1432 400 1432 700         # 长按会话 → 菜单
adb $A shell input tap 600 2300                        # 点外部 → 销毁
adb $A shell uiautomator dump /sdcard/x.xml && adb $A shell cat /sdcard/x.xml | grep 多选
```

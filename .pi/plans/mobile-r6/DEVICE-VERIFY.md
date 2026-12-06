# DEVICE-VERIFY — mobile-r6 真机验收（华为 ELS-AN00 / MDX5T20730009849）

日期：2026-12-06 ｜ 操作者：A1（独占设备 lane，全部 adb 带 `-s MDX5T20730009849`）
屏幕 1200×2640 @530dpi；无锁屏密码，交互前统一 `KEYCODE_WAKEUP` + 上滑解锁。
截图目录：`/tmp/pi-hub-ui-r6/`（下表全部文件都在该目录，命名 `r6-NN-*.png`）。

## 0. 包状态（安装前后，`dumpsys package dev.pi.hub`）

| 时刻 | 包 | versionName | lastUpdateTime | 签名 |
|---|---|---|---|---|
| 开工前 | 上一轮 release 包 | 0.4.0 | 2026-12-05 23:41:50 | release（`flags` 无 DEBUGGABLE、`run-as` 报 not debuggable） |
| 10:12 | GitHub `v0.4.0` release 资产（旧包对照） | 0.4.0（versionCode 5） | 2026-12-06 10:12:25 | 同 release（cert SHA-256 `a40fefb9…bcdee2`） |
| 最终 | 本 lane 构建 `app-release.apk`（sha256 `17df86a7…13b7dd`） | 0.4.0 | 2026-12-06 10:34:46 | 同 release（`firstInstallTime` 仍 2026-12-05 19:50:49 ⇒ 数据未丢） |

安装命令（**debug 包装不上**：`adb install -r app-debug.apk` 实测 `INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match`；
改用同签名 release 包覆盖，keystore 口令由 `scripts/release-android.sh` 从 keyring 现取，不落盘）：

```bash
bash scripts/release-android.sh --console=plain          # → app/build/outputs/apk/release/app-release.apk
adb -s MDX5T20730009849 install -r app/build/outputs/apk/release/app-release.apk   # Success
adb -s MDX5T20730009849 install -r -d /tmp/pi-hub-ui-r6/pi-hub-android-v0.4.0-release.apk  # 旧包对照（可回退）
```

## 1. #2 抽屉「导出并分享会话」整行 —— 结论：装新包即消失（不是本轮删代码）

| 截图 | 包 | 现象 |
|---|---|---|
| `r6-11-oldpkg-v040-drawer.png` | GitHub `v0.4.0` release 资产 | 抽屉底部、`服务器设置` 上方**有**整行「分享图标 + 导出并分享当前会话」；标题行**没有** ⋮ |
| `r6-21-newpkg-drawer.png` | 本轮包（HEAD `a78053f` 起） | 该整行**不存在**；标题行右侧有 ⋮（点开是「导出并分享当前会话」一项） |

源码侧证据：该行在 `a78053f` 被删并搬进 `DrawerOverflowMenu`；旧版本位置 `git show d216f6e:app/src/main/java/dev/pi/hub/Ui.kt | sed -n 2855p`
→ `DrawerAction("导出并分享当前会话", Icons.Outlined.Share) { onExport() }`。
⇒ 用户看到的 0.4.0 是**发布资产**（2026-12-05T14:35:35Z 发布，早于 23:43 的修复提交）；HEAD 已无此行。
本轮只加静态断言 9（`DrawerAction("导出…")` 不得出现、文案只能落在 `DrawerOverflowMenu` 内）防回归。

## 2. #1 路径（真联想 = 主路径；服务端 `list=1` 已上线）

| 截图 | 场景 | 观察 |
|---|---|---|
| `r6-20-newpkg-main.png` | 空会话首页 | 工作目录 chip 显示 `~/pi-hub-suite`（1a；原来 `/home/xuqianhui/pi-hub-suite`） |
| `r6-21-newpkg-drawer.png` | 抽屉 | 工作区副标题 `~/gopeed`、`~/…/pi-tmp/pi-hub-smoke`（1b 中间省略 + 末两段） |
| `r6-23-cwd-dropdown.png` | 点 chip 下拉 | 每条**两行**：`pi-hub-suite`（加粗）+ `~`；`lobcorp-remake-rs` + `~` |
| `r6-24-path-dialog-home.png` | 「手动输入路径…」弹窗（打开即列 home） | 候选区 `%h / 公共 / 模板 / 视频 …` 每条带 `目录` 标签 + `补全`，副行 `~` |
| `r6-25-path-typed-filter.png` | 输入 `pi-h` | 主机目录 `pi-hub-suite`（`目录`）排最前；其后 `已用` 候选（`pi-hub-smoke` 副行 `~/.cache/pi-tmp`、`pi-hub-probe2` 副行 `/tmp`） |
| `r6-26-path-completed.png` | 点第一条候选 | 输入框被补成 `~/pi-hub-suite/`（`~` 缩写、补尾 `/`），并续列下一级 `pi-hub`、`pi-hub-android` |
| `r6-29-add-workspace-dialog.png` | 新建工作区弹窗 | 同一个 `PathField`：打开即列 home（`%h / 公共 / …`，标签 `目录`） |
| `r6-32-path-404-degrade.png` | 输入 `/home/xuqianhui/no-such-r6/sub` | 候选区文案 `（目录不存在，已退化为本地候选）`，不空白、不报错闪退 |

服务端契约实测（host 侧，同一台机）：

```bash
curl -s -H "authorization: Bearer $(cat ~/.config/pi-hub/token)" \
  "http://127.0.0.1:6768/v1/workspace?path=/home/xuqianhui&list=1" | head -c 200
# {"path":"/home/xuqianhui","exists":true,"isDir":true,"home":"/home/xuqianhui",
#  "entries":[{"name":".agents","isDir":true},…]}   → entries=197
```

客户端处理：`~` 在**客户端**展开（`resolveHomePath`），提交给服务端的是绝对路径；主机不可用时退化为「最近使用 + 会话 cwd + 工作区」前缀过滤，
老服务端（响应无 `entries`）显示「（未开启主机目录联想）」。

## 3. #3 长按 / ⋮ 统一悬浮小窗

| 截图 | 触发 | 观察 |
|---|---|---|
| `r6-27-session-longpress-sheet.png` | 抽屉里**长按会话行**（`input motionevent DOWN/UP` 间隔 1.2 s） | 居中悬浮小窗：标题=会话标题、副标题=`~`（cwd）、项 `多选（分享 / 删除）`、底部 `取消`；**没有**直接进全屏选择模式 |
| `r6-28-multiselect-mode.png` | 上一步点「多选（分享 / 删除）」 | 才进入选择模式：顶部 `已选 1 / 全选 / 取消` |
| `r6-30-workspace-longpress-sheet.png` | **长按工作区头**（`pi-plugins`） | 同一个组件：标题 `pi-plugins`、副标题 `~/pi-plugins`、项 `查看全部会话（5）/ 导出并分享此工作区 / 复制工作区路径 / 隐藏此工作区`、`取消` |
| `r6-31-workspace-dots-sheet.png` | 点同一工作区右侧 **⋮** | 与上一张同构（uiautomator 文本逐项一致：`查看全部会话（5）/ 导出并分享此工作区 / 复制工作区路径 / 隐藏此工作区 / 取消`） |

## 4. 特大字号（`settings put system font_scale 1.3`，测完已 reset 到 1.0）

| 截图 | 场景 | 观察 |
|---|---|---|
| `r6-33-font130-main.png` | 首页 | chip 仍显示 `~/pi-hub-suite`，不挤成两行 |
| `r6-34-font130-path-dialog.png` | 路径联想弹窗 | 候选两行不重叠，`目录`/`补全` 标签完整 |
| `r6-35-font130-session-sheet.png` | 会话长按浮层 | 标题 + 副标题 + 项 + 取消都完整，无裁切 |
| `r6-36-font130-drawer.png` | 抽屉 | 工作区名 `lobcorp-remake…` 尾部省略、副标题 `~/lobcorp-remake-rs` 完整；**底栏 `服务器设置` 与 baseUrl 不再重叠**（修复前实测会叠字，见 `CONSISTENCY.md` A7） |

检查前后都确认了字号：`adb shell settings get system font_scale` → `1.0`（收工状态）。

## 5. 交互坐标证据（uiautomator bounds，便于复跑）

长按会话（抽屉）：

```text
# adb shell uiautomator dump → 会话行 bounds="[86,1191][967,1271]"
# adb shell input motionevent DOWN 500 1230 ; sleep 1.2 ; input motionevent UP 500 1230
# → 浮层文本：只回复两个字：收到 / ~ / 多选（分享 / 删除） / 取消
```

工作区长按（`pi-plugins` 头 `bounds="[86,1279][967,1439]"`）→ 浮层项 `bounds.top`：
`查看全部会话（5）=1142`、`导出并分享此工作区=1308`、`复制工作区路径=1474`、`隐藏此工作区=1640`、`取消=1809`（左 153，右 583/250）。

## 6. 已知限制

1. 会话行右侧没有 ⋮（PLAN §2 的措辞），本轮长按为唯一入口；见 `CONSISTENCY.md` B4。
2. `ConnectScreen` 的「默认工作目录」仍是裸输入框（无联想/不认 `~`）；见 `CONSISTENCY.md` A9。
3. 真机 `font_scale` 只能全局设置，验证完已 reset；App 内部字号档位（follow/small/normal/large/xlarge）未逐个跑，只跑了 follow + 系统 1.3。
4. 截图里出现的会话标题/消息内容是既有测试数据，未做脱敏（截图只在 `/tmp` 与本仓 `.pi/plans/mobile-r6/`，不进 repo 跟踪文件）。

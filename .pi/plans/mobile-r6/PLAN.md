# PLAN: 安卓客户端第六轮（路径选择体验 / 抽屉冗余入口 / 长按交互一致） — 2026-12-06

> L0（父会话）产物：契约。派单的 lane 只实现，不改契约。
> 范围：`pi-hub-android/`（Kotlin/Compose）。服务端 `/v1/workspace` 扩展**排队**（见 §5），本 lane 只按契约做客户端 + 降级路径。
> 验收：`bash .pi/plans/mobile-r3/check-ui.sh` = 0，`bash .pi/plans/mobile-r3/gate.sh --lane all` = 0，真机证据落 `pi-hub-android/.pi/plans/mobile-r6/DEVICE-VERIFY.md`。

## 0. 背景（用户原话 → 三件事）

用户在真机（华为 ELS-AN00 / `MDX5T20730009849`，已装 v0.4.0）上重测后提：

1. **路径选择难用**：候选列表每条都从根目录 `/` 开头、长了就截断，安卓窄屏根本看不出区别；
   建议用 `~` 代替 home 前缀，且手动输入路径时要有**联想候选**（label 提示 + 点一下直接补完）。
   同时要求：**始终考虑安卓屏宽有限 + 输入带符号内容（`/`、`_`、`-`）效率低**，做一遍同类检查。
2. **抽屉里「导出并分享会话」单占一行**，0.4.0 版还在，要去掉。
3. **长按手感不一致**：长按会话进的是全屏选择模式，长按工作区弹的是悬浮小窗。要求两者都改成**悬浮小窗列举可执行操作**，并做一遍同类一致性检查。

## 1. L0 已核事实（开工前复核，不同就按实测改并在 REPORT 写偏差）

- **#2 源码可能已修、只是装的是旧包**：HEAD `a78053f`（"导出并分享当前会话收进标题行 ⋮，不再单占一行"）已在 `Ui.kt:2955` 附近把导出放进 `DrawerOverflowMenu`；
  真机 `dumpsys package dev.pi.hub` 是 `versionName=0.4.0`、`lastUpdateTime=2026-12-05 23:41:50`，早于该 commit ⇒ **先确认抽屉里那行在 v0.4.0 的哪个位置，再决定「删代码」还是「装新包即消失」**，两种结论都要在 `DEVICE-VERIFY.md` 里有截图。
- **#1 现状**：`CwdChip`（`Ui.kt:1294`）只列 `recentCwds`，每条 `Text(path, maxLines=1, overflow=Ellipsis)`，满宽都是 `/home/xuqianhui/...` 前缀；
  「手动输入路径…」只弹一个裸 `AlertDialog` + `OutlinedTextField`（`Ui.kt:1355` 附近），零联想；`AddWorkspaceDialog`（`Ui.kt:3295`）同样只有裸输入框。
  现有路径工具只有 `GET /v1/workspace?path=`（只返回 `exists/isDir`，`src/server.mjs:1573`），**没有目录列举** ⇒ 真联想候选需要服务端扩展（§5 排队）。
- **#3 现状**：会话长按 → `vm.startSessionSelection(s.id)`（全屏选择模式）；工作区长按 → `menuOpen = true` 的 `DropdownMenu`（悬浮小窗）。两套范式。

## 2. 需求 → 可验收项

| # | 要求 | 可验收项 | 口径 |
|---|---|---|---|
| 1a | `~` 代替 home 前缀 | 所有路径展示处（CwdChip 候选、chip 本体、对话框回显、工作区标题、会话行副标题）统一走一个 `shortenPath(path, home)` 纯函数：`/home/x/a/b` → `~/a/b` | 单测（`app/src/test/**` 或 `scripts/` 下可跑的自测）+ 截图；home 未知时退化为原样，不吞掉路径 |
| 1b | 窄屏长路径看得懂 | 候选行改成**两行**：主行「末段名」（加粗）+ 次行「缩短后的父目录」；中间省略（`~/…/foo/bar`）而不是只剩根前缀；点整行补完 | 截图（窄屏 + 特大字号）；断言函数对 ≥3 段路径产生 `…` 且保留末两段 |
| 1c | 手输联想 + 点击补完 | 路径输入框下方出现候选列表（目录优先、可按前缀过滤、显示 `~` 缩写 + 末段 label），点击直接补全到该目录（补 `/`）并保持可继续编辑；加载中/无候选/服务端不支持三种态都有文案 | 截图 + 静态断言（存在联想列表 composable 与补全函数）；候选来源见 §5 |
| 1d | 输符号成本 | 候选默认来自「最近使用 + 会话 cwd + 工作区」的前缀过滤，不必从头敲；输入框给「粘贴」图标；`~` 在提交前解析成 home（客户端或服务端，二选一定死并写进 REPORT） | 截图 + 单测：`~/foo` → `$HOME/foo` |
| 2 | 去掉抽屉里的「导出并分享会话」整行 | 该行不存在；导出只能从标题行 ⋮ 触发 | `grep` 静态断言（会话列表区不再出现该文案）+ 真机截图 |
| 3 | 长按统一为悬浮小窗 | 会话、工作区、会话行右侧 ⋮ 三处长按/点开都弹**同一个**动作浮层组件（同样的项顺序、同样的动画/圆角/最大宽度）；`多选` 作为浮层里的一项（不再长按直接进全屏选择） | 截图（两种目标各一张，浮层肉眼同构）+ 静态断言（只有一个动作浮层 composable，两组调用点都用它） |
| 4 | 同类检查 | `CONSISTENCY.md`：扫全仓 (i) 窄屏/大字号下会截断、溢出、挤成一条的路径或符号输入；(ii) 入口语义不一致（长按/点击/⋮ 分别触发不同范式） | 每项 `file:line` + 现状 + 处置（改/登记） |

## 3. lane 表

| lane | 角色 | 边界（唯一可写） | gate | 资源 |
|---|---|---|---|---|
| A1 | worker（安卓客户端负责人） | `app/src/main/java/dev/pi/hub/Ui.kt` `ViewModel.kt` `Api.kt`（只增客户端读模型，不改既有字段语义） `app/src/test/**`（新增） `.pi/plans/mobile-r3/check-ui.sh`（追加断言） `.pi/plans/mobile-r6/**` `README.md` | `check-ui.sh`=0、`gate.sh --lane all`=0 | **独占真机 `MDX5T20730009849`**；构建走 `build-slot run pi-hub-android:<任务> --jobs 6`，结束 `drop` |

单 writer，不需要 worktree。**禁**改 `pi-hub/`（服务端那条路由 §5 另派）。

## 4. 设备与构建入口（省一轮摸索）

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
cd ~/pi-hub-suite/pi-hub-android
build-slot run pi-hub-android:mobile-r6 --jobs 6 -- ./gradlew :app:assembleDebug
build-slot drop pi-hub-android:mobile-r6
adb -s MDX5T20730009849 install -r app/build/outputs/apk/debug/app-debug.apk    # 包名 dev.pi.hub
adb -s MDX5T20730009849 shell input keyevent KEYCODE_WAKEUP     # 无锁屏密码，可直接唤醒
adb -s MDX5T20730009849 shell input swipe 600 2100 600 500 150
adb -s MDX5T20730009849 shell am start -n dev.pi.hub/.MainActivity
# 截图/取证落 /tmp/pi-hub-ui-r6/，命名 r6-NN-*.png
```

所有 adb 必须带 `-s MDX5T20730009849`；同项目只此一个 lane 用设备。特大字号验证：`adb shell settings put system font_scale 1.3`（测完 `reset` 回 1.0）。所有外部命令套 `timeout -k`。

## 5. 服务端契约（**本 lane 不实现**，客户端按它写 + 降级）

```http
GET /v1/workspace?path=<dir>&list=1
200 { "path": "<abs>", "exists": true, "isDir": true, "home": "/home/xuqianhui",
      "entries": [ {"name":"pi-hub-suite","isDir":true}, {"name":".bashrc","isDir":false} ] }
404 { "error": { "code": "file_not_found", ... } }
```
- 只列**一级**（不递归），`entries` 上限 500，`name` 不带路径；`home` 让客户端做 `~` 缩写。
- 客户端必须：字段缺失/404/超时 ⇒ 退化为「最近使用 + 会话 cwd + 工作区 + 本地前缀过滤」，并在候选区显示「（未开启主机目录联想）」而不是空白或报错。
- 该路由排在网页 lane（正在改 `pi-hub/src/server.mjs`）之后实现，**本 lane 不碰 `pi-hub/`**。

## 6. 验收（L1 回报贴原样输出）

```bash
cd ~/pi-hub-suite/pi-hub-android
bash .pi/plans/mobile-r3/check-ui.sh          # 期望 0
bash .pi/plans/mobile-r3/gate.sh --lane all   # 期望 0（77=SKIP 需写理由）
```

产物：`.pi/plans/mobile-r6/REPORT.md`（改了什么 `file:line`、每项证据、实测数字、未做记账）、`.pi/plans/mobile-r6/CONSISTENCY.md`（同类检查台账）、
`.pi/plans/mobile-r6/DEVICE-VERIFY.md`（真机步骤与截图清单）、`/tmp/pi-hub-ui-r6/*.png`。

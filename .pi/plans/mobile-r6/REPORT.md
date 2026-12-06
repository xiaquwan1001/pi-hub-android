# REPORT — mobile-r6 / A1 安卓客户端（路径选择体验 / 抽屉冗余入口 / 长按一致）

日期：2026-12-06 ｜ lane：A1（单 writer，独占真机 `MDX5T20730009849`）
设备包：release 签名（`versionName=0.4.0`、`versionCode=5`、`lastUpdateTime=2026-12-06 10:34:46`、cert `a40fefb9…bcdee2`），
`app-release.apk` sha256 `17df86a70451aecf1e59af19b38f2674456a050ce23958bca1cce0796613b7dd`。
服务端：hub 已由 L0 更新并重启（`/v1/workspace?list=1` 已上线），真机验证走的是**新代码 + 真联想主路径**。

## 1. 需求 → 交付（file:line 为最终源码位置）

| # | 交付 | 关键位置 | 证据 |
|---|---|---|---|
| 1a `~` 缩写 | `shortenPath(path, home)`；chip / 候选 / 工作区副标题 / 二级页标题 / 插件目录全部走它 | `Ui.kt:3634`（函数）、`Ui.kt:1359`（CwdChip）、`Ui.kt:3203` `Ui.kt:3530`（工作区/二级页）、`Ui.kt:1651`（插件目录） | 单测 4 条；真机 `~/pi-hub-suite`（r6-20）、`~/…/pi-tmp/pi-hub-smoke`（r6-21） |
| 1b 末两段 + 中间省略 | `pathDisplayLabel`：`/home/x/a/foo/bar` → `~/…/foo/bar`；候选行两行（末段加粗 + 缩写的父目录） | `Ui.kt:3662`、`PathCandidateRow` `Ui.kt:3781` | 单测 3 条；r6-24/r6-25（`%h / ~`、`公共 / ~`）、r6-21（`~/…/pi-tmp/pi-hub-smoke`） |
| 1c 手输联想 + 点选补完 | `PathField`/`PathSuggestionList`（主机 `list=1` 主路径 + 本地前缀过滤兜底 + 粘贴入口）；`listPathDir` 250 ms 防抖、请求代次去旧 | `Ui.kt:3909`/`Ui.kt:3835`、`Ui.kt:3698`（`pathInputDir` 拆「目录 + 段前缀」）、`ViewModel.kt:1659`（`listPathDir`）、`ViewModel.kt:2080`（debounce）、`Api.kt:436`（`listWorkspace`） | r6-24（打开即列 home）、r6-25（输 `pi-h` → 目录行在前）、r6-26（点一下补成 `~/pi-hub-suite/` 并续列下一级）、r6-29（新建工作区同一个输入框） |
| 1c 三态文案 | 加载「正在读取主机目录…」/ 老服务端「（未开启主机目录联想）」/ 404「（目录不存在，已退化为本地候选）」/ 空「没有匹配的目录，可直接输入绝对路径」 | `Ui.kt:3886-3902`（note 分支）、`ViewModel.kt:1696-1712`（404/403/401/超时映射） | r6-32（404 退化，真机实测 note 文案） |
| 1d 输符号成本 | 候选默认来自「最近使用 + 会话 cwd + 工作区」（含各级父目录）；输入框右侧粘贴图标；**`~` 在客户端展开**（`resolveHomePath`，提交前 resolve） | `Ui.kt:3683`（resolve）、`Ui.kt:3733`（本地过滤）、`Ui.kt:3769`（`pathSources`）、`Ui.kt:3918`（粘贴） | 单测 `resolveHomePath` 2 条 + 本地联想 4 条；r6-25 里 `已用` 候选带来源标签 |
| 2 抽屉去掉整行导出 | 源码在 `a78053f` 已删（旧行见 `git show d216f6e:.../Ui.kt:2855`）；本 lane 只补静态断言防回归 | `DrawerOverflowMenu` `Ui.kt:3051`；check-ui 断言 9 | 旧包 r6-11（整行在）vs 新包 r6-21（整行没了、⋮ 在标题行） |
| 3 长按统一悬浮小窗 | 唯一实现 `ActionSheet`（18dp 圆角 / ≤340dp / 同一 Dialog 动画 / 固定「动作 → 取消」顺序）；会话长按、工作区长按、工作区 ⋮ 三处都调它；`多选` 成为浮层里的一项，长按不再直接进全屏选择 | `ActionSheet` `Ui.kt:3976`、`SheetAction` `Ui.kt:3965`、目标 `ActionSheetTarget` `Ui.kt:3959`、调用点 `Ui.kt:1179`（会话/工作区两组）；工作区长按 `Ui.kt:3177`、⋮ `Ui.kt:3229` | r6-27（会话浮层）、r6-30（工作区长按浮层）、r6-31（工作面 ⋮ 同一浮层，uiautomator 文本一致）、r6-28（点「多选」才进选择模式，显示「已选 1」） |
| 4 同类检查 | `CONSISTENCY.md`：7 条已改 / 6 条登记 | 同上 + 该文件逐条 file:line | 1.3 字号实拍 r6-33/34/35/36 |

## 2. 静态断言（追加进 `.pi/plans/mobile-r3/check-ui.sh`，原 1-6 段未改）

新增段 7/7b/8/9/10/10b/10c/10d/10e/11，共 11 条，覆盖：路径纯函数存在与调用点数、共享联想组件 + 三态文案 + 粘贴入口、抽屉无 `DrawerAction("导出…")` 且文案只在 `DrawerOverflowMenu` 内、`ActionSheet` 全文件唯一且 ≥3 处调用、工作区头无 `DropdownMenu`、工作区长按接 `onMenu`、`onLongClick = { vm.startSessionSelection` 不存在、`多选` 在浮层里、`PathDisplayTest.kt` 存在且 ≥8 个 `@Test`。

- 绿：`bash .pi/plans/mobile-r3/check-ui.sh` → `fails=0 skips=0`（exit 0）。
- 坏样本（证明会红）：把抽屉整行导出加回、`ActionSheet` 改名、工作区长按换成空 `clickable{}` →
  `FAIL 9 抽屉仍有独立导出入口（DrawerAction导出=1 文案3 处…）`、`FAIL 10 动作浮层不唯一或未被复用（定义=0 调用=2<3）`、
  `FAIL 10c 工作区长按未接动作浮层`，`fails=3`（exit 1）。日志：`/tmp/pi-hub-ui-r6/r6-check-ui-negative.log`；恢复后 sha256 与改前一致再次 exit 0。

## 3. 单测

`app/src/test/java/dev/pi/hub/PathDisplayTest.kt`：15 条（shortenPath 2 / pathDisplayLabel 2 / leaf-parent 1 / resolveHomePath 2 / guessHome 1 / 本地联想 3 / pathInputDir 2 / completeDirPath 1 / pathSources 1）。
`./gradlew :app:testDebugUnitTest` 全绿：`PathDisplayTest 15`、`ProcessGroupTest 12`、`UpdateTest 13`，`failures=0 errors=0`。

## 4. 实测数字

- 真机：`/v1/workspace?path=/home/xuqianhui&list=1` 返回 `entries=197`（客户端列表首屏过滤到 60 条上限、目录优先、`.` 开头目录仅当用户输入 `.` 时才列）。
- 「输入 `pi-h`」→ 目录候选 `pi-hub-suite` 排在 `已用` 之前；点一下补成 `~/pi-hub-suite/`（省 15 个字符），下一级出 `pi-hub`、`pi-hub-android`。
- 联想请求防抖 250 ms：未加防抖时连打 24 个字符会排队 24 个请求（实测候选区转圈 >8 s）；加防抖后一次（r6-25 抓拍时已按最终值返回）。
- 1.3 字号：抽屉底栏 `服务器设置` 与 baseUrl 原本重叠（r6-36 修复前肉眼可见），改 `weight(1f)` + 尾部省略后不再重叠。

## 5. 验收命令原样结果

```text
$ bash .pi/plans/mobile-r3/check-ui.sh
PASS 7 / 7b / 8 / 9 / 10 / 10b / 10c / 10d / 10e / 11 …
fails=0 skips=0                      # exit 0

$ cd ~/pi-hub-suite && bash .pi/plans/mobile-r3/gate.sh --lane client
[gate] PASS B2 底栏无 FlowRow / horizontalScroll / 插件三段标题 / lazy key / APK 比 Ui.kt 新
[gate] fails=0 skips=0
[gate] RESULT: PASS                   # exit 0

$ bash .pi/plans/mobile-r3/gate.sh --lane all --fast
[gate] FAIL BOUNDS hub 越界: web/app.js web/index.html web/style.css web/sw.js .pi/plans/web-audit/
[gate] FAIL BOUNDS android 越界: .pi/plans/mobile-r6/
[gate] fails=2 skips=2
[gate] RESULT: FAIL                   # exit 1
```

## 6. 偏差与未做（记账）

1. **gate 路径偏差**：PLAN §6 写 `cd pi-hub-android && bash .pi/plans/mobile-r3/gate.sh`，实际 gate.sh 在 **suite 根** `.pi/plans/mobile-r3/gate.sh`（android 仓没有该文件）。
2. **`gate --lane all` 不可能为 0**（与我的改动无关，两条 BOUNDS）：
   - hub 越界项（`web/*`、`.pi/plans/web-audit/`）属于并行 web lane 的未提交改动；
   - android 越界项 `.pi/plans/mobile-r6/` 是本轮**必交付产物目录**，而 gate.sh 的 android 允许列表仍停在 `(ui-r2|mobile-r3)`。
   两处都在 gate 的 allowlist，不在我的 lane 边界（我只可写 `check-ui.sh` 与 `mobile-r6/`），未越权修改 gate.sh。**本 lane 可判定的口径是 `--lane client` = 0**。
3. **装包方式偏差（已获 L0 批准，选项 B）**：真机现装包是 release 签名，`adb install -r app-debug.apk` 实测
   `INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match`。改用 `bash scripts/release-android.sh`（keystore 口令从 keyring 现取、不落盘）产出同签名 release 包 `install -r` 覆盖，**prefs/配对令牌全保留**（`firstInstallTime` 仍为 2026-12-05 19:50:49）。
4. **#2 的结论是「装新包即消失」，不是本轮删代码**：GitHub `v0.4.0` release 资产（`versionCode=5`，`install -r -d` 装回）抽屉里有整行 `导出并分享当前会话`（r6-11）；该行在 `a78053f` 已删除并改成标题行 ⋮。本 lane 只加断言 9。
5. **未做**：
   - `ConnectScreen` 的「默认工作目录」仍是裸 `Field`（无联想、不认 `~`）。原因：该屏在未配置/连接前渲染，不持有 `UiState`/`vm`，接线属引导流程改动，登记到 `CONSISTENCY.md` §B5。
   - 会话行右侧**没有** ⋮（PLAN §2 提到「会话行右侧 ⋮」，现状只有长按入口）。未新增控件（会增加行内控件密度，属产品取舍），登记为「长按为唯一入口」。
   - 消息气泡长按仍是 `DropdownMenu`（`Ui.kt:1813/1866`），本轮只统一「会话 / 工作区 / 工作区 ⋮」，消息菜单保留锚定气泡位置，登记为不改。
6. 没有 git commit（按派单：由父会话决定）。

## 7. 复现入口

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
cd ~/pi-hub-suite/pi-hub-android
bash scripts/release-android.sh --console=plain                       # 同签名 release 包（keyring 取口令）
build-slot run pi-hub-android:mobile-r6 --jobs 6 -- ./gradlew :app:assembleDebug   # gate B2 要 debug 产物比 Ui.kt 新
adb -s MDX5T20730009849 install -r app/build/outputs/apk/release/app-release.apk
bash .pi/plans/mobile-r3/check-ui.sh
cd ~/pi-hub-suite && bash .pi/plans/mobile-r3/gate.sh --lane client
```

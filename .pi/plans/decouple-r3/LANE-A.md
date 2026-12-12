# LANE-A（decouple-r3，G9）：首连页去掉全局「默认工作目录」

日期：2026-12-12 · 仓库：`pi-hub-android`（基线 `a0a9b70`） · 边界：`Ui.kt` / `ViewModel.kt` / `app/src/test` / `check-ui.sh`

## 1 结论

首连页（`Ui.kt` `ConnectScreen`）不再有全局「默认工作目录」输入框；目录只存在于每台主机档案
（`Settings.kt` `HostSettingsPage` 的 `prefs.setHostCwd`，本 lane 未动它）。门读数：**exit=0 FAIL=0 SKIP=0**。

## 2 门读数（亲自跑）

| 命令 | 读数 |
|---|---|
| `bash .pi/plans/decouple-r3/gate.sh --lane a` | **exit 0**，`PASS（lane=a FAIL=0 SKIP=0）`；8 条 PASS（6 条静态 + check-ui.sh + android gate --all） |
| └ 静态 | `ConnectScreen 函数体无「默认工作目录」` / `onConnect 不再收第三个参数` / `主机详情仍有「默认工作目录」` / `saveConfig 无 cwd 形参` / `saveConfig 两参定义在` / `空目录提示指向主机详情` 全 PASS |
| └ `bash .pi/plans/mobile-r3/check-ui.sh` | **exit 0**，`fails=0 skips=0`，#1–#61 全 PASS（新增 #61） |
| └ `slots run pi-hub-android:decouple-r3-a --jobs 6 -- bash scripts/gate.sh --all` | **exit 0**，`[android-gate] PASS（mode=all FAIL=0 SKIP=0）`，`gradle testDebugUnitTest+assembleDebug` PASS |
| 单测条数 | `app/build/test-results/testDebugUnitTest/*.xml`（56 个 class）：**tests=566 failures=0 errors=0 skipped=0** |
| 构建产物 | `app/build/outputs/apk/debug/app-debug.apk`（18,149,591 B，本轮重建） |

`slots` 未返回 rc=3，未做重试。

## 3 改了什么

### 3.1 `app/src/main/java/dev/pi/hub/Ui.kt`（只动首连页）

- `ConnectScreen` 形参：删 `initialCwd: String`、`home: String?`（只服务于 cwd 校验）；`onConnect: (String, String) -> Unit`。
- 删 `var cwd by rememberSaveable { … }`、`Field("默认工作目录", cwd, …)`、按钮 `enabled` 里的
  `cwd.isBlank() || resolveHomePath(cwd, home).trim().startsWith("/")`。
- 原输入框位置改为一句说明（与同屏其它 `Text(12.sp, c.secondary, lineHeight 17.sp)` 同口径）：
  「工作目录在「设置 → 连接与配对 → 主机详情」里按主机配，也可以连上后直接从抽屉选一个工作区。」
- `AppRoot` 接线：`ConnectScreen(…)` 去 `initialCwd = st.cwd,` / `home = st.home,`；
  `onConnect = { u, t -> vm.saveConfig(u, t) }`。
- `UiCopy.cwd` 常量保留（主机详情页 `PiFieldRow(placeholder = UiCopy.cwd)` 仍用），只是首连页不再引用。

### 3.2 `app/src/main/java/dev/pi/hub/ViewModel.kt`

- `saveConfig(baseUrl: String, token: String)`（两参）：删 `~` 展开 / 绝对路径校验 / `normalizedCwd` 计算。
- 首建主机 `HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, cwd = "")`；两分支都不再写 `prefs.cwd`。
- 空目录提示改为「还没有工作目录：先在「设置 → 连接与配对 → 主机详情」里给这台主机填一个，或从抽屉选一个工作区」。
- `setHostCwdFor`（主机详情写入口）、`prefs.cwd` 的 legacy 镜像语义、`completePairing` 的建档路径**未改**。

### 3.3 `app/src/main/java/dev/pi/hub/Api.kt`

无改动：`var cwd`（激活主机镜像 getter/setter）与 legacy 迁移读取保持原样，`prefs.cwd` 写点现在只剩
`setHostCwd`（激活主机镜像）与 `var cwd` 的 setter，首连路径已无写入。

### 3.4 `.pi/plans/mobile-r3/check-ui.sh`

- `#32` 工作区语义的两条路径断言按实装改写（意图不变：`~` 展开 + 绝对路径校验仍在，只是位置从首连页挪到主机详情）：
  `resolveHomePath(cwd, _state.value.home).trim()`（现命中 `setHostCwdFor`）、
  `cwdText.isBlank() || resolveHomePath(cwdText, home).trim().startsWith("/")`（命中 `HostSettingsPage` 的 `cwdOk`）。
- 新增 `#61`（文件头计数同步：72 条 → 73 条，最大编号 60 → 61），逐函数体 awk，杜绝全文件满足出来的假绿：
  1. `ConnectScreen` 函数体（`^fun ConnectScreen\(` 到顶层 `^}`，142 行）内
     `默认工作目录` / `UiCopy.cwd` / `var cwd by rememberSaveable` / `Field\([^)]*cwd` / `resolveHomePath(` **必须都不出现**；
     且**必须**出现 `主机详情`、`onConnect: (String, String) -> Unit`，**不得**出现 `onConnect: (String, String, String)`。
  2. 调用点 `vm.saveConfig(u, t)` 在、`vm.saveConfig(u, t, c)` 不在。
  3. `ViewModel`：`fun saveConfig(baseUrl: String, token: String) {` 在、三参定义不在；`saveConfig` 体内
     `HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, cwd = "")` 在，去注释后 `prefs.cwd =` 不在；
     空目录提示串精确匹配。
  4. `Settings.kt` `HostSettingsPage` 函数体（413 行）仍有 `label = "默认工作目录"`。
- 阴性对照（本轮真跑，注入后均 rc=1 且只报对应项，跑完已恢复原文件）：
  ① 首连页加回 `Field("默认工作目录", …, placeholder = UiCopy.cwd)` → `FAIL … 首连页还有「默认工作目录」输入框 / 首连页还在用 cwd 占位符 / 首连页还有 cwd 输入 Field`；
  ② `saveConfig` 改回三参 → `FAIL … saveConfig 不是两参定义 saveConfig 还有三参定义`；
  ③ `Settings.kt` 的 `label = "默认工作目录"` 改名 → `FAIL … 主机详情没有「默认工作目录」（路径该归主机）`；
  ④ `saveConfig` 体内加 `prefs.cwd = ""` → `FAIL … saveConfig 还在写全局 prefs.cwd`。

### 3.5 `app/src/test/java/dev/pi/hub/**`

**无改动**：`grep -rn 'saveConfig|ConnectScreen|initialCwd' app/src/test` 零命中 —— 现有单测不覆盖
`saveConfig`/首连页（纯函数 + Prefs 层测试为主），`WorkspacePathsTest`/`HostsTest`/`HostSettingsTest` 等
与 cwd 语义相关的用例全部语义未变且仍绿（566 条 0 失败）。故本 lane 没有新增单测；#61 的机检落在 `check-ui.sh`。

## 4 判据对照（PLAN §1 G9 / §2.4）

| 判据 | 状态 |
|---|---|
| `ConnectScreen` 函数体无「默认工作目录」、无 cwd 输入 | ✅（gate 静态 + #61） |
| `onConnect` 只收 `(url, token)` | ✅（gate 静态 + #61，形参与调用点各查一次） |
| `prefs.cwd` 写点只剩「激活主机镜像」 | ✅（首连路径已无写入；`grep 'prefs\.cwd = '` 在 main 源码零命中，写入只在 `Api.kt` 的 `var cwd` setter 与 `setHostCwd` 镜像） |
| 空目录提示指向「设置 → 连接与配对 → 主机详情」或抽屉工作区 | ✅（`ViewModel` 错误文案） |
| 首建主机 `cwd = ""` | ✅ |
| 主机详情页不改 | ✅（`Settings.kt` 零 diff） |

## 5 风险 / 备注

- 首连建首台主机后 `state.cwd` 为空是**预期**：用户第一次发消息前若既没选工作区也没在主机详情填目录，
  会拿到「还没有工作目录：先在「设置 → 连接与配对 → 主机详情」里给这台主机填一个，或从抽屉选一个工作区」，
  不再有「首连页顺手填个全局目录」这条捷径（用户明确要求）。
- legacy `prefs.cwd` 键保留为激活主机 cwd 的镜像（`Api.kt` getter/setter 未动），回退旧 APK / 旧数据迁移不受影响。
- 本 lane 不发布、不真机取证（REL lane 负责）；未 `git add/commit/push`；未改 `gate.sh` / `PLAN.md`。

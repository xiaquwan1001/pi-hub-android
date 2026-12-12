# LANE-C（测试 + 验收门：单测 / check-ui 同步 / 令牌读取单入口）

PR：host-settings-r1 wave2 lane C。契约：套件根 `.pi/plans/host-settings-r1/PLAN.md` §2/§4 + 本 lane 任务书；前置 = lane A（`Api.kt` / `ViewModel.kt`）与 lane B（`Settings.kt`）已落盘。
基线 `d526186` + A/B 未提交改动。**未 `git add` / 未 commit / 未碰设备（adb 一条没跑）**。

## 1 改动文件

| 文件 | 变化 |
|---|---|
| `app/src/test/java/dev/pi/hub/HostSettingsTest.kt` | 新增，7 个 `@Test` / 21 处真断言 |
| `.pi/plans/mobile-r3/check-ui.sh` | `#39` 谓词按新形状改写、`#55` 顺序断言改三层、新增 `#59`、文件头计数同步（70→71 / 58→59） |
| `app/src/main/java/dev/pi/hub/ViewModel.kt` | **+1 行**：`fun hostTokenOf(hostId: String): String = prefs.hostTokenOf(hostId)`（1467，紧挨 `setHostCwdFor`，在 `setHostTokenFor` 之后） |
| `app/src/main/java/dev/pi/hub/Settings.kt` | 详情页令牌初值改走 `vm.hostTokenOf(hostId)`（删掉 `val appContext` + `remember { Prefs(appContext) }`）；`pairedAtLabel` 可见性 `private`→`internal`（**越界许可**，见 §6） |

`Api.kt` 未动。`PrefsKeyTest` / `HostsTest` 无需扩（本轮的纯函数都在 `Settings.kt` / `ViewModel.kt`）。

## 2 `#39`：地址表搬进主机详情后的谓词（只改必须改的，意图一条未丢）

旧谓词指向的是「合并页 + `st.probingAddresses`」旧形状，lane B 实跑就红在这一条。逐条：

| 原谓词 | 新谓词 | 为什么 |
|---|---|---|
| `st.probingAddresses -> "测速中…"` | `detail.probing -> "测速中…"` | 行内测速中态现在来自 `HostDetailState.probing`（按主机） |
| `text = if (st.probingAddresses) "测速中…" else "一键测速"` | `text = if (detail.probing) "测速中…" else "一键测速"` | 同上，按钮文案同源 |
| `text = "保存连接",` | （删）+ `text = "使用最快地址",` + `vm.addDetailAddress(newAddress)` | 「保存连接」主按钮已按 PLAN §2.3 拆成详情页的 保存名称 / 保存令牌 / 保存目录；地址段的四个动作变成 **添加 / 一键测速 / 使用最快地址（仅当前主机）/ 自动换线选最快** |
| —（新增） | `probeDetailAddresses` 函数体内有 `prefs.hostAddressesOf(id)` | 「测全部地址取全表」这条意图在详情页也要有判据（旧判据只看 `probeAllAddresses` 的 `_state.value.hostAddresses`，那条**原样保留**） |

未动的（仍在原位、仍通过）：`val urls = _state.value.hostAddresses`、`async {`、`urls.map { raw ->`、
`title = "自动换线选最快"`、`Icons.Outlined.Info`、`推荐是怎么算出来的？`、`推荐从不静默换线`、
`append("已测 $total 个地址：${reachable.size} 个可达")`、不可达计数那行、`HintText("已连接"` 的反向断言。

## 3 `#55`：四段顺序 → 新三层（意图「层级不能接反」不变）

旧的 `AddressSection(vm, st, addressPrefill)` / `DevicePairingCard(` / `text = "保存连接"` 三处已随
「地址表与配对搬进主机详情」消失，四段顺序不再成立。改为**逐函数体 awk** 判三层：

1. 设置首页：`SettingsHomePage` 体内消费 `SETTINGS_CATEGORIES`，分类表恰四项、无「服务器运维」；
2. 主机列表：`ConnectionSettingsPage` 体内既有 `HostSettingsPage(vm, st, hostId…`（第三层）也有
   `HostsSection(vm, st)`（第二层）；`HostsSection` 体内有 `openHostSettings(`（卡片可点进详情）；
3. 主机详情六段顺序（`HostSettingsPage` 体内行号递增）：`SectionLabel("主机")` → `SectionLabel("服务器地址")` →
   `SectionLabel("配对")` → `SectionLabel("连接凭据")` → `SectionLabel("服务器运维")` → `title = { Text("删除主机") }`。

`#55` 其余真行为断言一条未删：`selectHost` 体内六项真行为（断开 SSE / 清会话 / 清 activeCwd / 重拉）、
`addresses.<id>` 地址表、`hostEpoch` 与 `refreshSessions`/`fetchAllSessions`/`refreshModels`/`openSession` 的
**逐函数体**世代校验、`completePairing` 的建档顺序与配对世代、`saveConfig` 的地址表迁移、`HostsTest`
`@Test≥19` + 真断言 ≥2×@Test。

## 4 `#59`（新增；gate C1 要求 `^# ---------- #59`）

新增 1 条断言，7 组（每条都逐函数体 awk，不用全文件 grep）：

| 组 | 判据 |
|---|---|
| a | `SETTINGS_CATEGORIES` 恰四项且无「服务器运维」；`SETTINGS_SECTION_ADMIN` / `AdminSettingsPage` 在 `app/src/{main,test}/java/dev/pi/hub` **0 命中** |
| b | 三层路由：`openHostSettings` 体内有 `settingsHostId = host.id`；`closeHostSettings` / `closeSettingsSection` / `closeSettings` 三个体各自有 `settingsHostId = null` |
| c | 运维按主机：`loadAdminStatusFor/restartHubFor/updateHubFor/setResumeAfterRestartFor` 存在、无参 `loadAdminStatus()/restartHub()/updateHub()/setResumeAfterRestart()` 定义 0 命中；`loadAdminStatusFor` 体内有 `adminForHost` |
| d | 配对按主机：`claimPairingFor` 体内 `configFor(`；`unpairFor(hostId)` 存在；`HostDetailState` 体内**无** `token`/`deviceToken` 字段 |
| e | 非激活主机不借 api：`restartHubFor/updateHubFor/setResumeAfterRestartFor/loadAdminStatusFor` 四个体内都有 `apiFor(hostId)` 且都**没有** `ensureApi()`；`claimPairingFor` 体内无 `ensureApi()`；`probeDetailAddresses` 体内用 `prefs.configFor(id)` 取令牌；`apiFor` 的分支是 `if (… activeHostId) ensureApi() else HubApi(prefs.configFor(hostId))` |
| f | 列表徽标：`HostsSection` 体内读 `hostPairedAt` 且有「已配对/未配对」文案；`HostSettingsPage` 体内有 `pairedAt` 且配对态表达式是 `if (detail.pairedAt > 0) "已配对 …" else "未配对"`（**0 ⇒ 未配对** 的判据在这条，不在 `pairedAtLabel` 里） |
| g | 令牌读取单入口（本 lane 收口）：VM 有 `fun hostTokenOf(hostId: String): String = prefs.hostTokenOf(hostId)`；详情页用 `vm.hostTokenOf(hostId)`；`Settings.kt` 里不再出现 `Prefs(appContext)` |

文件头计数段已同步：`= 70 条断言，最大编号 58` → `= 71 条断言，最大编号 59`，并写清 `#59` 来源（同轮改写 `#39`/`#55`）。
实跑 `check-ui.sh` 输出 PASS/FAIL/SKIP 行数 = **71**。

## 5 单测 `HostSettingsTest.kt`（7 个 `@Test` / 21 处 `assert*` 调用）

- `pairedAtLabel`（4 条）：`yyyy-MM-dd HH:mm` 形状与长度、月日时分零填充、反解回同一分钟（用
  `LocalDateTime.parse` + `systemDefault` 反向构造毫秒，不是复制实现）、秒/毫秒截断不带偏分钟；
  以及「`pairedAtLabel` **不返回**『未配对』文案，0 只是 epoch 的正常格式化 —— 未配对由
  调用点的 `pairedAt > 0` 分流」这一责任切分（另一半由 `check-ui #59` f 组锁）。
- `SETTINGS_CATEGORIES`（3 条）：恰四项且 id 顺序 = connection/display/data/about、标题首尾正确；
  id 与标题都唯一；无独立「服务器运维」分类、首项副标题仍是
  `主机 / 地址 / 配对 / 令牌 / 重启与更新`（gate B1 的反锚义）、id/标题/副标题非空。

真断言密度 21 ≥ 2×7，口径与 `HostsTest` 一致（`assertX(` 计数）。纯 JVM：不碰 Android 上下文，
只读 `Settings.kt` 的顶层常量与纯函数。

## 6 越界许可（规则 30 之外的第 3 处源码改动）

任务书要求单测覆盖 `pairedAtLabel()`，但它原本是 **file-private**（`private fun`），`app/src/test` 无法引用；
不改可见性只能写「复制一份格式逻辑」的假测试或用反射。已向 supervisor 请示并获批：
`private fun pairedAtLabel` → `internal fun pairedAtLabel`，**函数体一字未动**，只改可见性
（与 lane B 在同文件给 `listenLabel` / `suggestionStatusText` / `AboutEntryRow` / `TutorialEntryRow` /
`FontScaleSection` 留的同口径一致）。除此之外 `Api.kt` / `ViewModel.kt` / `Settings.kt` 无语义改动。

## 7 阴性对照（规则 30：注入坏值必红，改回即绿，md5 校验已还原）

脚本口径：`cp` 备份 → 单点替换（先断言 marker 唯一）→ `bash check-ui.sh` → 还原 → md5 与备份一致。
`rc=1` 即「门真的抓到了」。

| 条目 | 注入的坏值 | 读数 |
|---|---|---|
| #39 行内测速中 | `detail.probing -> "测速中…"` → `st.probingAddresses -> …` | RED `FAIL #39 …行内无测速中态` |
| #39 一键测速 | `detail.probing` → `st.probingAddresses`（按钮文案那行） | RED `失败…测速按钮文案不是「一键测速」` |
| #39 使用最快地址 | `text = "使用最快地址",` → `"最快地址"` | RED `…地址段没有「使用最快地址」动作` |
| #39 添加动作 | `vm.addDetailAddress(newAddress)` → `vm.addDetailAddressX(…)` | RED `…地址段没有「添加」动作` |
| #39 详情页全表 | `prefs.hostAddressesOf(id)` → `prefs.hostAddresses(id)` | RED `…详情页测速未取该主机全表` |
| #55 详情段顺序 | ②③④⑤ 中把 `SectionLabel("配对")` 改名 | RED `主机详情六段顺序不是 主机(35)→地址(81)→配对()→…` |
| #55 卡片进详情 | `onClick = { vm.openHostSettings(host.id) }` → `onClick = { }` | RED `…主机卡片点不进详情（没调 openHostSettings）` |
| #55 四分类 | 分类表加第 5 项 | RED `…设置首页不是四分类（实际 5）` |
| #59a 运维常量回潮 | 加回 `SETTINGS_SECTION_ADMIN` | RED `…SETTINGS_SECTION_ADMIN 全仓仍有引用` |
| #59b closeHostSettings | 去掉 `settingsHostId = null` | RED `…closeHostSettings 体内没有「settingsHostId = null」` |
| #59b closeSettingsSection | 去掉 `settingsHostId = null` | RED `…closeSettingsSection 体内没有…` |
| #59b closeSettings | `settingsSection = null, settingsHostId = null, …` → 去掉 `settingsHostId = null` | RED `…closeSettings 体内没有「settingsHostId = null」` |
| #59c 无参回潮 | 加回 `fun restartHub() = Unit` | RED `…无参 restartHub() 定义仍在（双路径）` |
| #59d 配对不用 configFor | `HubApi(prefs.configFor(hostId)…)` → `HubApi(prefs.config()…)` | RED `…claimPairingFor 没用 configFor(` |
| #59d 令牌进 UiState | `HostDetailState` 加 `val deviceToken: String = ""` | RED `…HostDetailState 带了令牌字段` |
| #59e 运维退 ensureApi | `updateHubFor` 的 `apiFor(hostId)` → `ensureApi()` | RED `…updateHubFor 体内没用 apiFor(hostId) …体内直接用了 ensureApi()` |
| #59f 列表徽标 | `st.hostPairedAt[host.id] ?: 0L` → `0L` | RED `…主机列表没读 hostPairedAt 徽标` |
| #59g UI 又自建 Prefs | `vm.hostTokenOf(hostId)` → `Prefs(LocalContext…).hostTokenOf(…)` | RED `…详情页没走 vm.hostTokenOf(hostId)` |
| #59g VM 访问器删 | 删 `fun hostTokenOf(…)` 那一行 | RED `…VM 缺 hostTokenOf(hostId) 只读访问器` |

18+1 条全部 RED 且 md5 还原成功（脚本逐条打印 `md5-restored`）。

顺带记录一个**门自身的边界**（不修，只记）：`#59b` 想单点砸 `closeSettings` 时，先命中
`closeSettingsSection` 的同一行文本（两函数里 `settingsHostId = null` 字面相同）—— 上表已如实分开两条，
按函数体抽的是不同的体，所以两条各砸一次都红。

## 8 gate lane c 实跑读数（最终态）

```
$ export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
$ bash .pi/plans/host-settings-r1/gate.sh --lane c
PASS C1 check-ui 有 #59
PASS C2 testDebugUnitTest 全绿（tests=557 failures=0）
PASS C3 check-ui.sh = 0
PASS C4 仓根单入口 android scripts/gate.sh --fast = 0
PASS C5 pi-hub scripts/gate.sh --fast = 0（服务端未被改动）
[host-settings-r1] FAIL=0 SKIP=0 lane=c        # rc=0
```

## 9 已知边界 / 交接给 D、复核

- `UiState.pairingState` 仍是单值（lane A §9 已记）：详情页 6 位码表单的「正在配对… / 失败原因」是全局态，
  配对**结果**按主机（`hostDetail.pairedAt` + `hostPairedAt[hostId]`）。本 lane 不为它造断言，避免把
  临时态锁成契约。
- `HostSettingsPage` 进页时运维状态拉两次（`openHostSettings` + `LaunchedEffect(hostId)`，lane B §6.4 已报）：
  功能正确、只多一次请求，本 lane 不判（PLAN 未定）。
- `#59` 只判「非激活主机不直接 `ensureApi()`」，不判「一个请求都没发」（要运行时断言，属 device/真机 lane）。
- `pairedAtLabel` 从 `private` 改 `internal` 是本轮唯一越界（已获批，§6）；复核若嫌不必要，
  删 `HostSettingsTest` 里那 4 条即可回退，不影响 gate C2 的条数下限（余 553）。

# LANE-A（数据层：Prefs / UiState / ViewModel）

PR：host-settings-r1 wave1 lane A。契约：`.pi/plans/host-settings-r1/PLAN.md` §2.1 / §2.2（函数名一字不差）。
基线 `d526186`。本 lane 只改 `Api.kt`、`ViewModel.kt`（`AdminPoll.kt` 无需改动），不碰 `Settings.kt` / `Ui.kt` / 测试 / `.pi/plans`（本文件除外）。

## 1 改动文件

| 文件 | 行数变化 |
|---|---|
| `app/src/main/java/dev/pi/hub/Api.kt` | +127 |
| `app/src/main/java/dev/pi/hub/ViewModel.kt` | +456 −? |
| `AdminPoll.kt` | 无改动 |

## 2 `Api.kt`：新增 / 改写的 Prefs 函数（逐个签名）

新增（§2.1 全量）：

```kotlin
fun configFor(hostId: String): HubConfig                                   // Api.kt:2304
fun hostAddressesOf(hostId: String): List<String>                          // Api.kt:2273
fun setHostAddressesOf(hostId: String, list: List<String>)                 // Api.kt:2281
fun hostTokenOf(hostId: String): String                                    // Api.kt:2009  (= hostToken(id))
fun hostDeviceTokenOf(hostId: String): String                              // Api.kt:2012  (= hostDeviceToken(id))
fun hostDeviceIdOf(hostId: String): String                                 // Api.kt:2081  (`deviceId.<id>`，单主机 legacy 回落)
fun hostDeviceNameOf(hostId: String): String                               // Api.kt:2084  (`deviceName.<id>`，空 ⇒ Build.MODEL)
fun hostPairedAtOf(hostId: String): Long                                   // Api.kt:2088  (`pairedAt.<id>`)
fun setHostCwd(hostId: String, cwd: String)                                // Api.kt:2159
fun setHostToken(hostId: String, token: String)                            // Api.kt:2018  (`token.<id>` → SecretStore)
fun saveHostPairing(hostId: String, deviceId: String, deviceToken: String, // Api.kt:2027
                    deviceName: String, pairedAt: Long)
fun clearHostPairing(hostId: String)                                       // Api.kt:2038  （三键 + deviceToken，主令牌保留）

private fun hostScopedString(hostId: String, base: String): String         // Api.kt:2067
private fun hostScopedLong(hostId: String, base: String): Long             // Api.kt:2074
```

改写：

```kotlin
fun config(): HubConfig   // Api.kt:2329 —— 现在只有一行转发：configFor(activeHostProfile()?.id.orEmpty())
```

`configFor` 的语义（§2.1）：
- 名单里找到该 id ⇒ 该主机的 baseUrl / `token.<id>`（设备令牌优先）/ `deviceToken.<id>` / `deviceId.<id>` / 档案 cwd；
- 找不到 id（主机被删 / 空串）⇒ **退化为激活主机口径**（`activeHostProfile()`）；
- 一台主机都没有 ⇒ legacy 无主机分支（`baseUrl` / `token` / `cwd` / `deviceId` / SecretStore 默认键），与旧的 `config()` 逐字段等价。

身份键 legacy 回落**没有放松**：`hostScopedString/Long` 与既有 `identityString/Long` 同口径，都经
`PrefsKeys.shouldReadLegacy(hostId, 该键为空, 主机台数)` ⇒ 只有「有主机 + 本机键为空 + 总共一台」才读 legacy。
主令牌键名仍走 `PrefsKeys.scoped("token", id)`（`token.<id>`）+ SecretStore。

## 3 `ViewModel.kt`：UiState 新增字段 / HostDetailState

`UiState`（`ViewModel.kt:224` 起，`settingsSection` 之后）：

```kotlin
val settingsHostId: String? = null                 // 非空 = 设置第三层（某台主机的详情）
val hostDetail: HostDetailState? = null            // 详情页快照（**不含令牌**）
val hostPairedAt: Map<String, Long> = emptyMap()   // 主机列表徽标：hostId → pairedAt（缺/0 = 未配对）
val adminForHost: String? = null                   // adminStatus/adminProgress 属于哪台主机
```

`data class HostDetailState`（`ViewModel.kt:361`）：字段与 §2.2 一致 —— `hostId` / `label` / `baseUrl` / `cwd` /
`addresses` / `probes` / `probing` / `pairedAt` / `deviceId` / `deviceName` / `isActive`。
**没有 `token` / `deviceToken` 字段**（PLAN §5）：详情页用 `prefs.hostTokenOf(id)` 按需读一次，令牌不进 UiState。

## 4 `ViewModel.kt`：路由与详情动作（逐个签名 + 行号）

```kotlin
fun openSettingsSection(id: String)                 // 1278（改：换分类同时清第三层；connection 时 refreshHostsMeta）
fun closeSettingsSection()                          // 1287（改：补清 settingsHostId / hostDetail）
fun closeSettings()                                 // 1690（改：同上）
fun openHostSettings(hostId: String)                // 1295
fun closeHostSettings()                             // 1310
fun refreshHostsMeta()                              // 1315

private fun detailFor(host: HostProfile): HostDetailState   // 1321
private fun refreshOpenHostDetail()                         // 1339
private fun apiFor(hostId: String): HubApi                   // 1346
private fun updateHostProfile(host: HostProfile)             // 1350

fun addDetailAddress(raw: String)                            // 1356
fun selectDetailAddress(raw: String)                         // 1369
fun editDetailAddress(old: String, next: String)             // 1387
fun removeDetailAddress(raw: String)                         // 1413
fun probeDetailAddresses()                                   // 1437
fun setHostTokenFor(hostId: String, token: String)           // 1453
fun setHostCwdFor(hostId: String, cwd: String)               // 1465
fun claimPairingFor(hostId: String, code: String)            // 1480
private fun completePairingFor(hostId, deviceId, deviceToken, deviceName, baseUrl, epoch)  // 1526
fun unpairFor(hostId: String)                                // 1570
```

运维四个动作**改名**（无参定义已删除，不留兼容壳）：

```kotlin
fun loadAdminStatusFor(hostId: String)                       // 1752
fun restartHubFor(hostId: String)                            // 1786
fun updateHubFor(hostId: String)                             // 1829
fun setResumeAfterRestartFor(hostId: String, enabled: Boolean) // 1871
```

保留未动：`claimPairing(baseUrl, code)`（首连页）、`unpairLocal()`（首连/聊天页）、`selectHost` / `addHost` /
`renameHost` / `deleteHost` / `addHostAddressEntry` / `selectHostAddress` / `updateHostAddress` / `removeHostAddress`。

## 5 哪些地方用 `configFor` / `HubApi(configFor(id))` 而不是 `ensureApi`

`ensureApi()` 只认 `prefs.config()`（激活主机）；因此**非激活主机的任何请求都不许走它**：

| 位置 | 用法 | 行 |
|---|---|---|
| `apiFor(hostId)` | `hostId == activeHostId ⇒ ensureApi()`；否则 `HubApi(prefs.configFor(hostId))`（**不**写回全局 `api`） | 1346 |
| `restartHubFor` / `updateHubFor` / `setResumeAfterRestartFor` | `val target = apiFor(hostId)`，所有请求与轮询都用 `target` | 1802 / 1841 / 1875 |
| `claimPairingFor` | `HubApi(prefs.configFor(hostId).copy(baseUrl = url)).claimPair(...)`（地址 = 该主机地址表首项） | 1506 |
| `probeDetailAddresses` | 令牌取 `prefs.configFor(id).token`（非激活主机不借激活主机凭据） | 1442 |

地址表一律 `hostAddressesOf(hostId)` / `setHostAddressesOf(hostId, …)`（`addresses.<id>`）：
`addDetailAddress` / `selectDetailAddress` / `editDetailAddress` / `removeDetailAddress` / `probeDetailAddresses` /
`completePairingFor`。**只有** `hostId == _state.value.activeHostId` 时才走 `applyEffectiveAddress` /
`selectHostAddress`（重建 api + 重订阅 SSE）；非激活主机只改档案（`updateHostProfile`）。

## 6 串台防线（逐行）

| 断言 | 位置 | 写状态前的比对 |
|---|---|---|
| A5 `loadAdminStatusFor` | 1771 | `if (_state.value.adminForHost != hostId) return@launch`（写 status/error 之前） |
| `restartHubFor` | 1803 / 1810 / 1822 | 请求失败分支 / 每轮轮询前 / 收尾 `loadAdminStatusFor` 前都比对 `adminForHost` |
| `updateHubFor` | 1845 / 1852 / 1861 | 同上 |
| `setResumeAfterRestartFor` | 1878 | 回调写 `adminStatus`/`adminError` 前比对 |
| `claimPairingFor` | 1534（`completePairingFor`） | `if (epoch != hostEpoch \|\| prefs.hosts.none { it.id == hostId }) → 丢弃 + warnBanner`，与既有 `completePairing` 的世代口径一致 |
| `probeDetailAddresses` | 1447 | `if (_state.value.settingsHostId != id) return@launch`（结果只写回同一台详情） |

`adminForHost` 在动作起点就写（`loadAdminStatusFor` / `restartHubFor` / `updateHubFor` 的第一次 update），
所以「A 的状态挂到 B 的运维卡上」在状态层就被拦掉；切主机时 `adminStatus` 仅在 `adminForHost == hostId`
时保留（同台刷新不闪、跨台立刻清空）。

## 7 gate lane a 实跑读数

```
$ JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk bash .pi/plans/host-settings-r1/gate.sh --lane a
PASS A1 Prefs.configFor 存在且 config() 委托给它
PASS A2a openHostSettings 设置 settingsHostId
PASS A2b closeHostSettings 清 settingsHostId
PASS A3 closeSettingsSection/closeSettings 都清 settingsHostId
PASS A4 运维四个动作只有 *For(hostId) 一种形状
PASS A5 loadAdminStatusFor 在函数体内按 adminForHost 拦串台
PASS A6a claimPairingFor 用该主机 configFor 发请求
PASS A6b unpairFor(hostId) 存在
PASS A7 UiState 字段齐、HostDetailState 不含令牌
PASS A8 :app:compileDebugKotlin 通过
[host-settings-r1] FAIL=0 SKIP=0 lane=a     # rc=0
```

不带 `JAVA_HOME/ANDROID_HOME` 跑同一条命令是 `FAIL=0 SKIP=1`（A8 SKIP，rc=77 —— SKIP 不是绿）。

过程记录：第一次单跑 `./gradlew :app:compileDebugKotlin` 时 `Settings.kt` 还是并行 lane B 的半成品，报的是
`loadAdminStatus` / `restartHub` / `updateHub` / `setResumeAfterRestart` / `HostSettingsPage` 未解析；
**Api.kt / ViewModel.kt 两次都没有一条错误**。B 的 `Settings.kt` 落定后重跑：`rc=0`、零 `e:` 行，
上表的 A8 就是这一次的读数。

## 8 阴性对照（逐条：故意改坏 → 门变红 → 改回，md5 校验已还原）

脚本思路：`cp` 备份 → 单点替换 → `bash gate.sh --lane a` → 还原 → `md5sum` 与备份一致。
（A1/A2a/A2b/A3/A4/A5/A6a/A6b/A7 各一次；A8 用上面那次真实编译的失败样本代替。）

| 断言 | 注入的坏值 | 门读数 |
|---|---|---|
| A1 | `config()` 里的 `configFor(...)` → `configForBROKEN(...)` | `FAIL A1 config() 函数体没走 configFor（= 两份实现会漂）` |
| A2a | 删 `openHostSettings` 里的 `settingsHostId = host.id,` | `FAIL A2a openHostSettings 缺失或函数体内无 settingsHostId` |
| A2b | `closeHostSettings` 去掉 `settingsHostId = null` | `FAIL A2b closeHostSettings 缺失或没清 settingsHostId` |
| A3 | `closeSettingsSection` 去掉 `settingsHostId = null` | `FAIL A3 closeSettingsSection 没清 settingsHostId` |
| A4 | 加回 `fun restartHub() = Unit` | `FAIL A4 无参 restartHub() 定义仍在（双路径）` |
| A5 | `loadAdminStatusFor` 整段换成不含 `adminForHost` 的旧形状 | `FAIL A5 loadAdminStatusFor 函数体没有 adminForHost 归属比对（A 的状态会盖到 B）` |
| A6a | `prefs.configFor(hostId)` → `prefs.config()` | `FAIL A6a claimPairingFor 缺失或没用 configFor(（会配到激活主机）` |
| A6b | `fun unpairFor(` → `fun unpairForXX(` | `FAIL A6b 缺 unpairFor(hostId)` |
| A7 | `HostDetailState` 加 `val deviceToken: String = ""` | `FAIL A7 HostDetailState 里带了令牌字段（令牌不走 UiState）` |
| A7（字段） | 删 `UiState.hostPairedAt` 一行 | `FAIL A7 UiState 缺 val hostPairedAt: Map<String, Long>` |

注：A5 的第一次阴性对照（只删 `if (adminForHost != hostId)` 那一行）**没变红** —— 该断言只查函数体内是否出现
`adminForHost` 标识符，而函数体里还有 `adminForHost = hostId` 的写入。所以真正的阴性对照必须把该函数体内
**所有** `adminForHost` 一并去掉（上表那一行）。门本身这个弱点是既有的（PLAN §4 只要求体内有归属比对），
本条记在这里以免后面的人把「门绿」误读成「比对一定在」。

## 9 已知边界 / 交接给 B、C

- `UiState.pairingState` 在整份 UiState 里仍是**单值**（契约没加 per-host 字段）：`claimPairingFor` 只把它当
  「当前这次配对动作」的瞬时状态用，配对**结果**落在 `hostPairedAt[hostId]` + `hostDetail.pairedAt`；
  解除非激活主机不会改 `pairingState`（那只属于激活主机的连接状态）。
- 详情页「取消 / 返回」入口：`closeHostSettings()`；`closeSettingsSection()` / `closeSettings()` 已一并清第三层，
  `deleteHost` 删掉正在看的那台时也会退回列表（`settingsHostId = null` / `hostDetail = null`）。
- 改名进详情页后，B 调 `vm.renameHost(id, label)` 即可；本 lane 在 `renameHost` 末尾补了
  `refreshOpenHostDetail()`，详情头部不用自己重算。
- C 的单测若要断言「非激活主机用 `configFor`」：可查 `apiFor` / `claimPairingFor` 的调用形状，或用假 Prefs 断言
  `addresses.<id>` 不被写到激活主机。

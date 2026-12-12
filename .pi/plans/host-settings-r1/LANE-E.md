# LANE-E（回改 worker）：REVIEW host-settings-r1 的 P1 ×3 + 选定 P2 ×5 收口

> 输入：`/home/xuqianhui/pi-hub-suite/.pi/plans/host-settings-r1/REVIEW.md` §2（P0=0 / P1=3 / P2=8）。
> 范围：只改 `ViewModel.kt / Settings.kt / Api.kt / PrefsKeyTest.kt / check-ui.sh`，外加本文件。
> 未改 `gate.sh`（L0 已自行收紧 A5/B5）、未改 LANE-A/B/C.md、未 git add/commit、未碰设备。

## 1 P1（3/3 关闭）

### P1-1 `setHostTokenFor` 不重订阅 SSE ⇒ 已关闭

- 位置：`app/src/main/java/dev/pi/hub/ViewModel.kt:1469-1478`（激活分支见 1475）。
- 改法：激活主机改令牌不再 `api = null; connect(silent = true)`，改走生效地址唯一入口
  `applyEffectiveAddress(prefs.baseUrl, silent = true)`（`ViewModel.kt:644-659`，末尾自带
  `_state.value.currentId?.let { startSse(it) }`）。`_state.update { token/configured }` 保留在调用前。
- 效果：401/403 停订 SSE 后把令牌改对，`connect` 之外还会按当前会话 `since=lastSeq` 重订阅，
  发消息能再收到 `applyEvent`（不再是「正在写」卡死）。
- `setHostCwdFor`（REVIEW 标「可选」）**未动**：cwd 不影响 SSE 订阅，保持最小改动面。

### P1-2 `check-ui.sh` #59「串台防线」裸符号 grep ⇒ 已关闭

- 旧（`check-ui.sh:1470`）：`grep -q 'adminForHost' <<< "$body"` —— 同函数体内的写语句
  `adminForHost = hostId` 就能满足。
- 新（`check-ui.sh:1469-1473`）：`grep -qF 'if (_state.value.adminForHost != hostId) return@launch' <<< "$body"`，
  只认早退比对那一行（且仍逐函数体 awk `hsr1_body loadAdminStatusFor`）。
- gate.sh A5 已由 L0 用同一精确串收紧（本 lane 只读不改，阴性对照见 §3）。

### P1-3 `check-ui.sh` #59「配对徽标」可被注释满足 ⇒ 已关闭

- 旧（`check-ui.sh:1493`）：`grep -qE '已配对|未配对' <<< "$body"` —— `HostsSection` 里注释
  「…（缺 / 0 = 未配对）」即可满足。
- 新（`check-ui.sh:1495-1500`）：先 `grep -vE '^[[:space:]]*//'` 去掉整行注释得到 `hosts_code`，再要求
  `grep -qE 'pairedAt > 0.*"已配对'` **且** `grep -qF '"未配对"'`。真正的
  `if (pairedAt > 0) Badge("已配对", …) else Badge("未配对", …)` 删掉必红。
- 说明：`HostsSection` 的徽标实现本身未改（`Settings.kt:694`），只换判据。

### P1 附带：#59 新增改令牌恢复路径判据（为 P1-1 提供判别力）

`check-ui.sh:1510-1518` 新增 h)：
- `setHostTokenFor` 体内必须含 `applyEffectiveAddress(prefs.baseUrl, silent = true)`；
- 体内不得再有 `connect(silent = true)`。
该条没机会被「别处」满足（逐函数体 `hsr1_body setHostTokenFor`），阴性对照见 §3 注入 3。

## 2 P2（选定 5 条，5/5 关闭）

| # | 位置 | 改法 |
|---|------|------|
| P2-4 非激活主机显示激活主机「监听」 | `Settings.kt:1068` / `1511-1522` | `AdminStatusCard(status, listen = if (detail.isActive) st.reachListen else null)`；卡片签名去掉 `st: UiState` 改收 `listen: ListenState?`；兜底文案从「连接与地址 → 智能推荐」改成「只有当前使用的主机才读监听（点上面的「使用」切过来后，在本页「智能推荐连接地址」里查看）」 |
| P2-5 `adminProgress`/`adminLoading` 切主机残留 | `ViewModel.kt:1779-1786`、`ViewModel.kt:919-929`、`Settings.kt:1057` | `loadAdminStatusFor` 状态更新补 `adminProgress = if (it.adminForHost == hostId) it.adminProgress else null`；`deleteHost` 在删完 prefs 后统一清 `hostPairedAt - id`，且当 `adminForHost == id` 时清 `adminForHost/adminProgress`；详情页 `if (st.adminLoading && st.adminForHost == hostId)` |
| P2-6 明文令牌进 `rememberSaveable` | `Settings.kt:775-777` | 改 `remember(hostId) { mutableStateOf(initialToken) }`。**取舍**：旋转屏丢失未保存的令牌输入，初值仍可从 `vm.hostTokenOf(hostId)`（SecretStore）重读；收益是明文不进 Bundle/系统写盘。PLAN §5 未要求 saveable，故可接受 |
| P2-7 `pairingState` 显示串台 | `ViewModel.kt:318`（UiState 新字段 `pairingForHost`）、`ViewModel.kt:1122`（`claimPairing` 写 `targetHostId.ifBlank { null }`）、`ViewModel.kt:1516`（`claimPairingFor` 写 `hostId`）、`Settings.kt:996/1007` | 详情页两处 `PairCodeForm(state = st.pairingState.takeIf { st.pairingForHost == hostId } ?: PairingState.Idle, …)`；首连页不传 hostId 的两处未动（无目标主机，语义就是全局） |
| P2-8 键名唯一实现 | `Api.kt:2027-2044`（`saveHostPairing`/`clearHostPairing`）、`PrefsKeyTest.kt:34-45` | 四把键统一 `PrefsKeys.scoped(base, hostId)`；新增单测「四个身份键与 token deviceToken 同形」：`deviceId/deviceName/pairedAt/deviceToken/token` 五者 scoped 后只差前缀、后缀一致。**`clearHostIdentity` 未动**：`check-ui #56` 的既有判据要求 Api.kt 里保留 `"deviceId.${id}"` 字面键形（「主机维度键名模板三处都在」），改成 `PrefsKeys.scoped` 会让 #56 变红，属别的 lane 判据，不能动 |

未做的 3 条 P2（按任务书「其余不动」）：
- `HostSettingsTest.kt` 风险区零单测（作用域靠静态门 + 真机取证；仓里无 Robolectric）；
- 其他 REVIEW P2 条目里未点名的（P2 表 8 条中除上述 5 条外的：HostSettingsTest 覆盖不足、
  以及 P2-5 表内提到的 `clearAdminProgress()` 无调用点——**本 lane 未删该函数**，只保证新路径不再残留；
  如果复核要求删除无调用点的 `clearAdminProgress()`，请单独派单，我未自作主张删公共接口）。
- `clearHostSecrets` 里仍有 `"token.$id"` / `"deviceToken.$id"` / `ADDRESSES_KEY_PREFIX + id` 的硬编码拼法；
  `clearHostIdentity` 仍用 `"deviceId.${id}"` 字面键形（被 #56 既有判据钉住，见 P2-8 行）。两者都与
  `PrefsKeys.scoped` 等价但属第二条拼写 —— 不在 P2-8 点名的两函数内，留作残余风险。

## 3 阴性对照（/tmp 副本注入，未改真实仓文件）

搭台：`/tmp/jdE`（check-ui 用）+ `/tmp/jd2`（gate 的 suite 布局：`.pi/plans/host-settings-r1/gate.sh` +
`pi-hub-android/`）。命令：`bash /tmp/jdE/.pi/plans/mobile-r3/check-ui.sh`、
`bash /tmp/jd2/.pi/plans/host-settings-r1/gate.sh --lane a`。

| 组 | 注入的坏值 | 期望 | 实测读数 |
|---|---|---|---|
| 基线 | — | 绿 | `PASS #59 …` / `fails=0 skips=0`；`PASS A5` / `FAIL=0 SKIP=1`（A8 缺 gradlew） |
| 1 | 删 `loadAdminStatusFor` 的早退比对 `if (_state.value.adminForHost != hostId) return@launch`（**保留**同函数体 `adminForHost = hostId` 赋值） | #59 红 | `FAIL #59 设置按主机缺: loadAdminStatusFor 缺早退比对 if (_state.value.adminForHost != hostId) return@launch（A 的状态会盖到 B）` / `fails=1` |
| 2 | 同上注入，跑 gate A5 | A5 红 | `FAIL A5 loadAdminStatusFor 缺早退比对 （A 的状态会盖到 B）` / `FAIL=1 SKIP=1` |
| 3 | 删 `HostsSection` 真徽标行 `if (pairedAt > 0) Badge("已配对", c.primary) else Badge("未配对", c.secondary)` | #59 红 | `FAIL #59 设置按主机缺: 主机列表没有「pairedAt > 0 ⇒ 已配对」的代码行 主机列表没有「未配对」的代码行` / `fails=1` |
| 4 | `setHostTokenFor` 激活分支改回 `api = null; connect(silent = true)` | #59 红 | `FAIL #59 设置按主机缺: setHostTokenFor 激活分支没走 applyEffectiveAddress（改对令牌后 SSE 不会重订阅） setHostTokenFor 仍直接调 connect(silent = true)（绕过生效地址唯一入口）` / `fails=1` |
| 还原 | 副本恢复 | 绿 | `PASS #59 …` / `fails=0 skips=0`；`PASS A5` / `FAIL=0 SKIP=1` |

（共 4 组注入 + 基线 + 还原；注入 1/2 是同一坏值在两个门上的读数。）

## 4 完成判据读数（真实仓）

```
$ export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
$ bash .pi/plans/host-settings-r1/gate.sh --lane all
PASS A1..A8 / B1..B7 / C1..C5 / D1/D2/D3 全 PASS
[host-settings-r1] FAIL=0 SKIP=0 lane=all
rc=0
```

- `:app:compileDebugKotlin` rc=0（gate A8/B7 内跑；另单独跑一次 rc=0）。
- `:app:testDebugUnitTest` rc=0；`files=55 tests=558 failures=0 errors=0 skipped=0`
  （+1 = 新增 `PrefsKeyTest.四个身份键与 token deviceToken 同形`）。
- `check-ui.sh`：71 PASS / fails=0 / skips=0 / rc=0，最大编号 #59。

## 5 残余风险 / 待复核

1. `clearAdminProgress()` 仍无调用点（REVIEW P2-5 提到的旁证），本 lane 只修数据流不删接口；要删请单独授权。
2. `clearHostSecrets` 的键名仍是硬编码拼法（不在 P2-8 点名范围），与 `PrefsKeys.scoped` 等价但属第二条拼写。
3. P2-6 取舍（旋转屏丢未保存输入）如上；如产品要求保输入，得另想「不落 Bundle 的明文暂存」方案。
4. `AdminStatusCard` 兜底文案只在本页语境成立；若以后把运维卡复用到别处需重设这句。

# tls-pinning-r2：自签 HTTPS 的「先有指纹才能连」引导 + 配对失败文案按目标地址（2026-12-12）

计划背景：`/home/xuqianhui/pi-hub-suite/.pi/plans/tls-pinning-r1/PLAN.md` §2（fingering 语义已定）。
真机实测（L0，2026-12-12，v0.25.1 + 临时 TLS hub :6794）：加 `https://127.0.0.1:6794` 主机 → 详情页输 6 位码配对
⇒ `CertPathValidatorException: Trust anchor …`。根因：该主机还没存指纹 ⇒ claim 请求不挂 `CertificatePinner`，
走系统信任链，自签证书必被拒；而 App 里**没有任何入口**能手填指纹 ⇒ 自签 HTTPS 死锁。

写入范围：`app/src/main/java/dev/pi/hub/Settings.kt`、`app/src/main/java/dev/pi/hub/ViewModel.kt`、
`app/src/test/java/dev/pi/hub/HostSettingsTest.kt`（+2 条）、`.pi/plans/mobile-r3/check-ui.sh`（+ #68 + 本报告）。
**未动** `pi-hub/`、lane A–E/R4/echo 已定语义（`statusBadge` / `newestIdsByWorkspace` / `inputActionOrder` /
`attachmentsByKey` / `planUserEcho` / `SessionOrder` 排序），未 commit。

## 1. 改了什么

| # | 位置 | 改动 |
|---|---|---|
| 1 | `ViewModel.kt` `HostDetailState` + `detailFor` | 末尾加 `tlsFingerprint: String = ""`；`detailFor` 填 `prefs.tlsFingerprint(host.id)` ⇒ 详情页能显示这台已存的指纹（跟着 `refreshOpenHostDetail` 刷新）。 |
| 2 | `ViewModel.kt` 新 `setHostTlsFingerprint(hostId, raw)` | 空串 = 清除（回到「不 pin」）；`TlsPin.toPin` 解析不出来就 **`return`（不写盘）**；写盘后 `refreshOpenHostDetail()`；激活主机再走 `applyEffectiveAddress(prefs.baseUrl, silent = true)`（生效地址唯一入口：重建 api + 重连 + 重订阅 SSE）⇒ pin 下一次请求就生效。 |
| 3 | `Settings.kt` `HostSettingsPage` | 新增「证书指纹」段（②b，位于「服务器地址」之后、「配对」之前）：`PiFieldRow`（label「证书指纹（自签 HTTPS 用）」、placeholder「AB:CD:…（电脑上 pi-hub token --pair 会打印）」、mono、maxLines=3）+ 本地格式判据 `TlsPin.toPin` 非法 ⇒ 红字「指纹格式不对（SHA-256，64 个十六进制字节，用冒号分隔）」且按钮禁用 + 「保存指纹」调 `vm.setHostTlsFingerprint(hostId, …)` + 只读现状行 `tlsFingerprintLabel(detail.tlsFingerprint)`。 |
| 4 | `Settings.kt` 新纯函数 `tlsFingerprintLabel(saved)` | 空 ⇒「未设置（https 自签主机必须填）」；非空 ⇒「已保存：<原值>（已生效）」。单测锁这两个文案（与 `pairedAtLabel` 同一条路子）。 |
| 5 | `ViewModel.kt` `pairingErrorMessage(err, url)` | 签名吃**本次配对的目标地址**；`SocketTimeoutException` / `IOException` 两个「连不上 …」分支改用 `normalizeBaseUrl(url)`，不再用激活主机的 `prefs.baseUrl`。`HubTlsPinException` 分支原样（message 自带核对办法）。两条配对路径 `claimPairing` / `claimPairingFor` 都改传自己的 `url`。 |
| 6 | `check-ui.sh` | 新增 **#68**（逐函数体 awk）；头注释 78 → **79 条**、最大编号 67 → **68**。 |

生效链路一句话：详情页填指纹 → `setHostTlsFingerprint` 落 `tlsFingerprint.<hostId>` → `Prefs.configFor(id)` 带进
`HubConfig.tlsFingerprint` → `HubApi` 装配 `CertificatePinner` ⇒ **claim 请求本身**就带 pin，自签主机握手得过。

## 2. 规则 30 阴性对照（注入 → 必须红 → 恢复 → 必须绿）

基线 md5：`Settings.kt` `b5fd217c2bae60d4429001e434b103ed`、`ViewModel.kt` `04cc38c8a76fa352a18ec82e08b083db`
（每个 case 后从备份 `cp` 恢复并重跑 check-ui 确认回到 `fails=0`）。

| case | 注入 | check-ui 读数 | 恢复后 |
|---|---|---|---|
| ① | `HostSettingsPage` 的 `label = "证书指纹（自签 HTTPS 用）"` 改成 `label = "指纹"` | rc=1，`fails=1`：`#68 … 主机详情没「证书指纹（自签 HTTPS 用）」字段（自签主机仍无手填入口）` | rc=0，`fails=0` |
| ② | `setHostTlsFingerprint` 的 `if (text.isNotEmpty() && TlsPin.toPin(text) == null) return` 改成 `if (text.isEmpty()) return` | rc=1，`fails=1`：`#68 … setHostTlsFingerprint 体内没有 TlsPin.toPin（非法指纹会落盘） setHostTlsFingerprint 判非法时没早退（不合法不写盘）` | rc=0，`fails=0` |
| ③ | `claimPairingFor` 的 `pairingErrorMessage(err, url)` 改成 `pairingErrorMessage(err, "x")` | rc=1，`fails=1`：`#68 … claimPairingFor 没把本次目标地址交给 pairingErrorMessage(err, url)` | rc=0，`fails=0` |

三次注入都只红 #68、无附带红条（其余 79 条始终 PASS）。

## 3. #68 谓词口径（逐函数体 awk，不许全文件 grep）

- `HostSettingsPage` 体（`^private fun HostSettingsPage(` → 列 0 `}`）：`证书指纹（自签 HTTPS 用）`、`vm.setHostTlsFingerprint(hostId, `、
  `TlsPin.toPin(`、`tlsFingerprintLabel(` 四个子串都在场。
- `vm_body setHostTlsFingerprint`：`TlsPin.toPin(` 的**行号必须早于** `prefs.setTlsFingerprint(`（顺序敏感：先判后写）、
  有 `== null) return`（非法早退）、有 `if (hostId == _state.value.activeHostId)` + `applyEffectiveAddress(`（激活主机立刻重建 api）。
- `HostDetailState` 有 `val tlsFingerprint: String = ""`；`vm_body detailFor` 有 `tlsFingerprint = prefs.tlsFingerprint(host.id)`。
- `vm_body pairingErrorMessage`：签名有 `url: String`、体内**没有** `prefs.baseUrl`、有 `normalizeBaseUrl(url)`；
  `claimPairing` / `claimPairingFor` 两个体内都有 `pairingErrorMessage(err, url)`。
- 纯函数 `tlsFingerprintLabel(` 在册 + `HostSettingsTest` 的两条 `@Test` 名字在场。

## 4. 验证读数

- `slots run pi-hub-android:tls-pin-r2 --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain`：BUILD SUCCESSFUL。
- `testDebugUnitTest`：**619 tests / 0 failures / 0 errors / 0 skipped**（`HostSettingsTest` 7 → 9 条）。
- `bash .pi/plans/mobile-r3/check-ui.sh`：`fails=0 skips=0`，80 行 PASS（#68 在册；头注释「79 条」沿用脚本既有计法，
  它未把 #39 计入——改前实际也是 79 行 PASS / 声明 78 条）。
- `bash /home/xuqianhui/pi-hub-suite/.pi/plans/ui-r16/gate.sh --lane all`：`PASS（lane=all FAIL=0 SKIP=0）`
  （lane a–e + check-ui + gradle `tests=619 failures=0` + assembleDebug）。

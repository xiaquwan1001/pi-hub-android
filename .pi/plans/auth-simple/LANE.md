# LANE A1 — pi-hub-android 客户端（auth-simple C1.5 + C1.6）

worker: A1 ｜ 仓：`pi-hub-suite/pi-hub-android` ｜ 契约：`pi-hub-suite/.pi/plans/auth-simple/PLAN.md` §1.5/§1.6（未改契约）

## 1. 改动清单

| 文件 | 动作 | 内容 |
|---|---|---|
| `app/src/main/java/dev/pi/hub/Api.kt` | 改 | 新增 `claimPair(code,name,platform,token)` → `POST /v1/pair/claim`（返回 `PairClaimResult(deviceId,deviceName)`）、`newDeviceToken()`（`SecureRandom` 32 B → base64url 无填充 43 字符）；删除 `pairRequest`/`pairStatus`、`PairRequestInfo`/`PairStatus`、`DeviceSignatureInterceptor`、`newNonce`/`sha256Hex`/`EMPTY_BODY_SHA256`/`SIGNATURE_RANDOM` 与 `okio.Buffer`/`MessageDigest`/`Interceptor`/`Response` 导入；`OkHttpClient` 只剩超时配置（无拦截器），请求只带 `Authorization: Bearer <token>`；`Prefs.deviceToken` 读写改走 `SecretStore`（同 prefs 文件、键名 `deviceToken` 不变） |
| `app/src/main/java/dev/pi/hub/SecretStore.kt` | **新建**（110 行） | AndroidKeyStore AES-256-GCM，别名 `pi-hub-secret-key`（`setKeySize(256)`、`setUserAuthenticationRequired(false)`），密文 `enc:v1:` + base64(iv‖ct) 存 prefs 键 `deviceToken`；解密失败 ⇒ 清键返回空、不崩溃；旧明文键读到时自动改写成密文（升级不丢配对）；无新依赖 |
| `app/src/main/java/dev/pi/hub/DeviceKey.kt` | **删除**（99 行） | ECDSA 私钥/P-256 公钥导出全部移除，引用清零 |
| `app/src/main/java/dev/pi/hub/ViewModel.kt` | 改 | `PairingState` 改为 `Idle / Pairing / Paired / Error`（去 `Waiting(code,expiresAt)`）；`startPairing()/pollPairing()/pairingDeadline()/cancelPairing()` 与 `PAIRING_POLL_MS`/`PAIRING_TTL_MS` 删除；新增 `claimPairing(baseUrl, code)`：数字过滤取 6 位 → 落 baseUrl → 一次 claim → `completePairing`（存密文令牌、`Paired`、`connect(silent)`）；错误码映射 `invalid_code/code_used/code_expired/code_locked/rate_limited/invalid_name|platform` + 主机不可达文案；`deviceAuthHint` 去掉已不存在的 `stale_timestamp`/`replay` 分支 |
| `app/src/main/java/dev/pi/hub/Ui.kt` | 改 | 配对卡片改为「说明文案（在电脑上打开 pi-hub 显示的配对码）+ `KeyboardType.Number` 6 位输入框 + 配对按钮（6 位才可点、busy 转圈）+ 状态/错误 + 解除配对」；删除「SSH 里 `pi-hub pair --approve`」旧文案、码倒计时/取消轮询；`ConnectScreen` 参数 `onStartPairing`/`onCancelPairing` → `onClaimPairing: (String,String)->Unit`；令牌说明改为「只带 Bearer，不再签名」 |
| `README.md` | 改 | 「设备配对」整节重写为 6 位码流程（`pi-hub serve` / `pi-hub pair-code` 拿码 → 手机输码 → claim）、令牌哈希存储 + Keystore AES-GCM 存储说明、移除签名/SSH 批准/时钟偏差条目；凭据小节里「Keystore 签名私钥」改为「AES-GCM 加密后存 prefs」 |

未改：`pi-hub/`（另一 lane）、`PLAN.md`、`gate.sh`、gradle 依赖、`.pi/plans/mobile-r3/**`。
未做：adb 真机端到端（设备独占给 V1）。

## 2. 构建（build-slot 可用，jobs 6）

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
build-slot run pi-hub-android:auth-simple --jobs 6 -- timeout -k 60 3600 ./gradlew :app:assembleDebug --console=plain
```

```
BUILD SUCCESSFUL in 22s
39 actionable tasks: 4 executed, 35 up-to-date
WALL 22.86 s      # /usr/bin/time
```

产物：`app/build/outputs/apk/debug/app-debug.apk`，17,869,703 B，
sha256 `3bc262ea41d800ea6200057752a474d1f43d4344479e28be2b697e4548251cdc`。

原有测试（`app/src/test/java/dev/pi/hub/UpdateTest.kt`）：

```bash
timeout -k 30 900 ./gradlew :app:testDebugUnitTest --console=plain
# BUILD SUCCESSFUL in 1s / WALL 1.56 s
```

## 3. gate 输出

```bash
cd /home/xuqianhui/pi-hub-suite && bash .pi/plans/auth-simple/gate.sh --lane client
```

```
== lane client ==
[gate] PASS file pi-hub-android/app/src/main/java/dev/pi/hub/SecretStore.kt
[gate] PASS DeviceKey.kt 已移除
[gate] PASS 客户端 claim 调用
[gate] PASS HubApi 无签名拦截器
[gate] PASS SecretStore 用 Keystore
[gate] PASS SecretStore AES-GCM
[gate] PASS 客户端生成随机 token
[gate] PASS UI 有配对码输入
[gate] PASS prefs 无明文 token 直写
[gate] PASS file pi-hub-android/.pi/plans/auth-simple/LANE.md
[gate] fails=0 skips=0
# exit=0（本文件写好前跑的那次只差这一个自指项：missing LANE.md）
```

顺手复跑既有 UI 门（未改口径，防回归）：

```bash
bash .pi/plans/mobile-r3/check-ui.sh   # fails=0 skips=0 exit=0（PASS 1..6）
```

## 4. 死引用 grep（应无输出）

```bash
cd pi-hub-android && grep -rn "DeviceKey\|x-pi-sig\|x-pi-nonce\|DeviceSignatureInterceptor\|x-pi-device\|x-pi-ts" \
  --include='*.kt' --include='*.kts' --include='*.md' --include='*.xml' . | grep -v '^./build/'
# （无输出，grep exit=1）
```

## 5. 偏差 / 判断

1. `PairingState.Waiting` 换成 `Pairing`（无参数、无倒计时）：claim 是同步单次请求，保留带 code/expiresAt 的 Waiting 只会留死字段。
2. `claimPairing` 额外把待连接的 `baseUrl` 先写进 prefs——否则首次连接页（地址只存在 Compose 局部变量里）配对请求会打到旧地址。
3. `SecretStore.read` 对**无前缀的旧明文键**做一次就地加密迁移后返回明文：不让已配对的用户因为升级而丢失令牌。`decrypt` 失败仍按契约清键返回空。
4. `deviceAuthHint` 保留 `bad_signature` → 「电脑端开了 PI_HUB_REQUIRE_SIGNATURE=1…」提示（服务端强制签名开关仍可能让本机 401）；`stale_timestamp`/`replay` 分支删除（新链路不会再产生这两个错误码）。
5. 令牌生成放在 `Api.kt` 的顶层 `newDeviceToken()`（gate 要求 `Api.kt` 出现 `SecureRandom`），`SecretStore` 只负责加解密。
6. 未做 adb/真机操作（设备独占给 V1）；未提交 git（按约束）。

# auth-simple 真机验收（V1 / reviewer，2026-12-05）

- 被验收提交：pi-hub `2ec6936`、pi-hub-android `011b289`（工作区未做任何改动）。
- 设备：**华为 ELS-AN00 / MDX5T20730009849**（独占；全部 adb 命令带 `-s`）。
- 证据目录：`/tmp/pi-hub-ui-r4/`（截图 / uiautomator XML / 三份 hub 日志 / curl 响应）。
- 端口偏差（必须在读下面任何数字前知道）：**约定 6799 被他人测试 hub 占用**（`ss -ltnp` → `pid=1818354 User=… PI_HUB_PORT=6799 PI_HUB_NO_AUTH=1`，17:58 启动，非 systemd 服务），本次隔离 hub 用 **6797**，`adb reverse tcp:6797 tcp:6797`。签名开关 hub 用 6798、扩展关闭 hub 用 6796。

## 1 门禁复跑

| 命令 | rc | 摘要 |
|---|---|---|
| `bash .pi/plans/auth-simple/gate.sh --all` | **0** | `gate-all.log` 末行 `[gate] fails=0 skips=0`；5 个 lane 全 PASS |
| `bash .pi/plans/auth-simple/gate.sh --selftest` | **0** | `gate-selftest.log`：`[selftest] PASS 5 个 lane 在残缺树上全部变红` |
| `bash pi-hub/.pi/plans/hub-gaps/gate.sh --all` | **0** | `gate-hub-gaps.log`：`[gate] fails=0 skips=0` / `[gate] RESULT: PASS` |

构建/安装：

| 命令 | 结果 |
|---|---|
| `build-slot run pi-hub-android:v1 --jobs 6 -- timeout -k 60 3600 ./gradlew :app:assembleDebug --console=plain` | `build.log`：`BUILD SUCCESSFUL in 1s` / `39 actionable tasks: 39 up-to-date`（A1 已编过，本次全是增量命中） |
| `adb -s … install -r app-debug.apk` | 首次 **FAIL**：`INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package dev.pi.hub signatures do not match previously installed version`（设备上装的是 release 签名包）。`uninstall dev.pi.hub` 后 `install -r` = `Success`，`dumpsys package` → `versionName=0.2.0 flags=[DEBUGGABLE …] lastUpdateTime=2026-12-05 19:20:34` |
| APK 指纹 | `sha256sum` = `3bc262ea41d800ea6200057752a474d1f43d4344479e28be2b697e4548251cdc` |

## 2 端到端

隔离 hub：`PI_HUB_CONFIG_DIR=/tmp/auth-simple/hubcfg2 PI_HUB_PORT=6797 PI_HUB_HOST=127.0.0.1 node bin/pi-hub.mjs serve`，日志 `hub.log`（首启）/`hub2.log`（带 access log 重启）/`hub3.log`（第二次重启）。

| # | 动作 | 证据 | 结论 |
|---|---|---|---|
| 2.1 | serve 启动 banner | `hub.log`：`pi-hub listening on http://127.0.0.1:6797` + `配对码 128267（5 分钟内有效，一次性）` + `浏览器/App 打开 http://127.0.0.1:6797`；`hub3.log` 重启后 `配对码 414438` | PASS |
| 2.2 | 码可重复生成、同进程内旧码仍有效 | `POST /v1/pair/code` → `C1=318681 C2=120458`；两条分别 claim → 均 `200`；同时刻两个码并存有效 | PASS |
| 2.3 | 未鉴权 `POST /v1/pair/code` | `no-auth POST /v1/pair/code => 401` | PASS（loopback+主令牌口径） |
| 2.4 | App 填地址 + 6 位码 + 点「配对」 | `r4-03-url.xml`（地址节点 `http://127.0.0.1:6797`）、`r4-04-code-input.xml`（码 `128267`）、`r4-06-paired.xml`（配对后跳转会话页）、服务端 `hub.log`: `pair claim ffdb7f40-… ELS-AN00`、`devices.json` 出现 `source:"code"` 条目 | PASS |
| 2.5 | 配对后发消息「Reply OK」→ 真出回复 | `r4-16-typed3.xml`（输入框）、`r4-18-reply-ok.png`（用户气泡 `Reply OK`、回复 `OK`）、`hub2.log`：`spawn pi --mode rpc -e …/better-custom-provider/index.ts --session-id c8971924-… cwd= /home/xuqianhui/pi-hub-suite`、`access POST /v1/sessions 201`、`…/prompt 200` | PASS |
| 2.6 | C3：默认 `mode=all` 加载主机扩展仍能跑 | 同一 spawn 行 **无 `--no-extensions`**；`grep -icE "extension\|session_locked\|conflict" hub2.log` = **0**；后续一条消息里 pi 直接调起主机扩展工具（`auto_switch`/`bash`，`r4-23-restart-reply.png`），证明扩展真的加载了；无会话锁冲突 | PASS |
| 2.7 | 已用码再输一次 | 先 `解除本机配对`（`r4-30-unpair.xml` → `未配对`），再输 curl 已用过的 `526244`：UI 文案 `这个码已经用过了，在电脑上重新生成一个`（`r4-34-code-used-409.xml`），服务端 `hub3.log`: `access POST /v1/pair/claim 409`，重放响应 `{"error":{"message":"pairing code was already used","code":"code_used"}}`（`claim-replay.json`） | PASS |
| 2.8 | 码失败的一次观察（非约定路径） | 输 `994460` 时 UI 提示 `配对码不对（6 位数字…）`，服务端 `401`：该码是**上一个 hub 进程**发/用的，码表在内存不落盘，重启即全失效（PLAN C1.1「不落盘」的必然结果）；同进程内重放才回 409（见 2.7） | PASS（附口径说明，见 §4.1） |
| 2.9 | token 持久化（App 侧） | `am force-stop dev.pi.hub` → 重开 → 直接进会话页 `r4-20-reopened.xml`；再发消息 `after%restart` 成功：`hub2.log` `spawn pi … --session-id 9c9eda1b …`、`access POST /v1/sessions 201`、回复出工具卡片 `r4-23-restart-reply.png`；prefs 只有密文：`deviceToken = enc:v1:ctL0IoRDQEh7MjcY…`（`run-as dev.pi.hub cat shared_prefs/pi-hub.xml`） | PASS |
| 2.10 | token 持久化（hub 重启侧） | 杀 hub（pid=2781813）→ 同 config 目录重启 → App 直接 `POST /v1/sessions 201`（`hub3.log`，无重新配对）→ 回复 `OK`（`r4-26-hub-restart-reply.png`、`r4-26-hub-restart-reply.xml`） | PASS |
| 2.11 | 最终态可见「已配对」 | `r4-36-settings-final.xml`：`服务器设置 / 服务器地址 http://127.0.0.1:6797 / 设备配对 / 已配对 / ELS-AN00 · bcab1ed4 / 配对于 2026-12-05 19:32（设备令牌已加密存本机）` | PASS |

关于截图：**设置/配对页是 `FLAG_SECURE`**（源码注释即写明「这一屏含 token / 服务器地址」）。在该页 `adb shell screencap -p /data/local/tmp/s.png` 返回 **rc=1 + 0 字节文件**（同一命令在会话页/桌面正常，`r4-07-chat.png` 121 283 B、`r4-18-reply-ok.png` 176 491 B）。因此 2.4 / 2.7 / 2.11 的界面证据改用 `uiautomator dump` XML（`r4-*.xml`），不伪造截图。

## 3 服务端证据

`devices.json`（`/tmp/auth-simple/hubcfg2/devices.json`，`stat -c %a` = **600**，当前 6 条记录）：

```
id        name        source  keys
ffdb7f40  ELS-AN00    code    createdAt id lastSeenAt name platform revoked source tokenSha256
92ee89d9  V1-curl     code    同上（无 publicKeyPem）
34b4ad08  V1-curl2    code    同上
bcab1ed4  ELS-AN00    code    同上
054a8135  V1-curl3    code    同上
620dc4c4  V1-curl3    code    同上
```
- 每条只有 `tokenSha256`（无明文 token、**无 `publicKeyPem`**），`source:"code"`，文件 0600。
- 明文 token 只在手机 Keystore 加密的 prefs 里；服务端不存。

curl：

| 请求 | 结果 | 文件 |
|---|---|---|
| `POST /v1/pair/claim {code, name, platform, token(43 位 base64url)}` | `200 {"ok":true,"deviceId":"92ee89d9-…","deviceName":"V1-curl"}`（不回显 token） | `claim.json` |
| 仅 `Authorization: Bearer <设备 token>`，**无 x-pi-sig/x-pi-ts/x-pi-nonce** → `GET /v1/sessions`（默认 hub 6797） | `http=200`，返回 `{"sessions":[{"id":"01a245ee-…"…` | `sessions-bearer.json` |
| 同请求打到 `PI_HUB_REQUIRE_SIGNATURE=1` 的 6798（同 config 目录） | `http=401 {"error":{"message":"x-pi-device does not match the device token","code":"bad_signature"}}` | `sig-bearer-only.json` |
| 同一 6798 上主令牌 `GET /v1/sessions` | `http=200`（主令牌永远可用） | 命令输出 |
| 默认 hub `GET /v1/extensions` | `{"extensions":[{"path":"…/better-custom-provider/index.ts","ok":true}],"extras":["--mode","rpc"],"source":"default","mode":"all"}` | `extensions-default.json` |
| `PI_HUB_EXTENSIONS=off` 的 6796 `GET /v1/extensions` | `{"extensions":[],"extras":["--mode","rpc","--no-extensions"],"source":"env","mode":"none"}` | `hub-extoff.log` 对应输出 |

## 4 遗留 / 自伤

1. **配对码表不跨进程**：hub 重启后旧码全部失效，重放同一码回 `401 invalid_code` 而不是 `409 code_used`（`claim-used128267.json`）。这符合 PLAN C1.1「码不落盘」，但「旧码仍有效」只在同一进程内成立（§2.2）；重启后用户手里的码立刻作废，需要看新 banner。
2. **App 发送需要工作目录**：`prefs` 里没有 `cwd` 时点发送，消息被直接丢弃（`ViewModel.send()` 早退），服务端零请求（`hub2.log` 无 access 行），屏幕上错误条一闪即逝 —— 证据 `r4-12-send-no-cwd.png`（输入框已空、无消息、无错误提示）。选一个工作区后一切正常。这是既有客户端行为，不属本批 C1，但**用户从零配对后第一句话会“没反应”**，建议后续给一个常驻提示。
3. **App 现在指向临时 hub**：`baseUrl = http://127.0.0.1:6797`，`adb reverse` 已 `--remove-all`，临时 hub 已杀 ⇒ 手机 App 现在连不上。要恢复：设置里改回用户自己的地址（例如 `http://127.0.0.1:6768` 走 Tailscale 的地址），或重新配对。
4. **设备上的旧安装被卸载**：为装 debug 包执行了 `uninstall dev.pi.hub`（release 签名不匹配），原有 App 数据（旧 token/工作区记录）随之清掉；随后重新配了对（设备 `bcab1ed4`）。
5. **devices.json 现在有 6 条测试设备**（`ffdb7f40`、`92ee89d9`、`34b4ad08`、`bcab1ed4`、`054a8135`、`620dc4c4`）。目录 `/tmp/auth-simple/hubcfg2/` 保留但 hub 已停；想彻底作废：`PI_HUB_CONFIG_DIR=/tmp/auth-simple/hubcfg2 pi-hub devices --revoke <id>` 或整目录删掉。
6. **向用户真实 sessions 目录写了 3 个会话**：`c8971924`、`9c9eda1b`、`c8dd0688`（cwd = `/home/xuqianhui/pi-hub-suite`）。其中一条消息字面是 `after%restart`（`adb input text` 的 `%s` 只转空格，`%r` 原样），pi 把它当指令跑起了 `auto_switch` + `bash` 工具，在宿主上真执行过命令 —— 这是 C3「扩展对手机可用」的副作用实证，也提醒：**手机端一句话可以让宿主跑 shell**。
7. **未覆盖的判据**：C1.2 的 `429 rate_limited` / `429 too_many_codes` / `429 code_locked` 三条只由服务端单测覆盖（`test/pair-simple.mjs`，gate lane pair 里 PASS），本次不做真机/curl 压测；C2 的交互式询问（`interactive: true`）需要 TTY，本次 hub 用 env 直给 host/port，未真跑问答；C2 的 `pi-hub listen` 子命令未在真机链路里用到。
8. **自伤一次**：`pkill -f "PI_HUB_PORT=6797"` 匹配到我自己的 `bash -c` 命令行，shell 被 SIGTERM（exit 143），hub 未受影响 —— 后续改为按 PID kill。
9. **未动用户系统服务**：开工 `systemctl --user is-active pi-hub` = `active`，收工再查仍 `active`（pid 1193927 全程未受信号）。临时 hub 收工后 `ss -ltn` 只剩 6799（他人进程），`pgrep -af "mode rpc"` 无残留 pi 子进程。

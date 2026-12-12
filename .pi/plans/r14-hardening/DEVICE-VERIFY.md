# r14-hardening · lane D 真机取证（DEVICE-VERIFY）

> 设备：华为 ELS-AN00 / serial `MDX5T20730009849`（全程 `adb -s MDX5T20730009849`，dev-lease holder `pi-hub-suite:r14-d`）
> 时间：2026-12-12 10:54–11:08（设备本地时区 +08:00；下文 logcat 时间是设备时间，服务端/脚本日志是 UTC，两者差 8h）
> 本 lane **只做取证，不改任何源码/版本号/check-ui**；证据目录 `/tmp/pi-hub-r14/`、截图 `/tmp/pi-hub-ui-r3/r14-*.png`。
> 生产 hub 全程未动：`systemctl --user show pi-hub.service -p MainPID` = **1561211**，取证开始与结束都是这个 pid。

## 0. 结论总表

| 项 | 结论 | 一句话证据 |
|---|---|---|
| D-3 换 signed release APK + 重配 + 绿点 | **PASS** | `dumpsys` versionName=0.22.1/code 43、signer `508f7e9`、无 `DEBUGGABLE`；抽屉底部绿点 + 「已载入 50 / 共 1433 个会话」 |
| D-1 gap 帧（客户端收 gap → 游标归零 → 全量重拉） | **PASS**（口径见 §2.2 差异登记） | logcat `gap 已滑出回放窗口 since=6607 oldest=6808 latest=8807`；随后服务端收到 `subscribe since= 8807`；gap 后 6 条消息各 1 次 |
| D-2 弱网/断连退避 + 恢复 | **PASS**（用黑洞代理口径，见 §3.1） | 失败时刻间隔 2.05 / 4.06 / 8.06 / 10.05 s，第 5 次（10 s 后）成功；重连 `since=4405` 续传，无重复渲染 |

## 1. D-3：换 signed release 包 + 重配 + 绿点

| # | 步骤 | 命令 | 读数 |
|---|---|---|---|
| 1.1 | 取包 | `gh release download v0.22.1 -R xiaquwan1001/pi-hub-android -p 'pi-hub-android-v0.22.1-release.apk'`（**aria2c 在本机对该 asset 卡死 0 速度，已弃用**） | 大小 **11 804 961 B**，`sha256=d90e72876e787a6d84f97a9041036acca0a414973aea2f824335c608002a4054`（与 L0 给的清单一致） |
| 1.2 | 装前基线（debug） | `adb … shell dumpsys package dev.pi.hub`、`adb … pull $(pm path)` + `apksigner verify --print-certs` | versionName=**0.21.0** / versionCode=**41** / `pkgFlags=[DEBUGGABLE …]` / signatures=`5300d002`；base.apk 证书 `CN=Android Debug`，SHA-256 `b5aa186e…136d0f` |
| 1.3 | 签名比对（装前） | `apksigner verify --print-certs pi-hub-android-v0.22.1-release.apk` | `CN=Xu Qianhui, OU=Dev, O=Personal`，SHA-256 **`a40fefb9f10ceae91e786ecb9ccfe2f0699731a3f5b4ea7834f71cca5cbcdee2`** ⇒ **与 debug 证书不同**（签名不兼容，必须卸载重装） |
| 1.4 | 卸载 + 装 release | `adb … uninstall dev.pi.hub` → `adb … install -r pi-hub-android-v0.22.1-release.apk` | 都是 `Success` |
| 1.5 | 装后读数 | `adb … shell dumpsys package dev.pi.hub` | versionName=**0.22.1** / versionCode=**43** / signatures=`508f7e9`（与装前 `5300d002` 不同）/ `pkgFlags=[HAS_CODE ALLOW_CLEAR_USER_DATA]` ⇒ **无 DEBUGGABLE** |
| 1.6 | 启动 | `adb … shell am start -n dev.pi.hub/.MainActivity` | 首连页 + 「已更新到 v0.22.1」更新弹窗（`ui/r14-01-firstrun.xml`），含 H-1/H-2/H-4/H-5 条目 |
| 1.7 | 生产 hub 出配对码 | `node bin/pi-hub.mjs token --pair`（**只读管理动作，不重启服务**） | `配对码 998515（300s 内有效，一次性）` |
| 1.8 | App 内重配 | `input tap` 地址框 → 清空 → `input text "http://192.168.42.97:6768"`；`input tap` 码框 → `input text "998515"` → `input tap` 「配对」 | 配对卡变 **已配对**（`ui/r14-02-pairstate.xml`）；hub 侧 `token --devices` 新增 active 设备 |
| 1.9 | 连接绿点 | 打开抽屉（`input tap 92 195`），`screencap` | 底部 **绿点 + `192.168.42.97:6768`**，会话列表「已载入 50 / 共 1433 个会话」→ `/tmp/pi-hub-ui-r3/r14-02-paired-green.png` |

读数落盘：`/tmp/pi-hub-r14/readings.txt`（装前/装后 dumpsys + apksigner 证书原文）。

**注**：「连接与配对」页是 `FLAG_SECURE`（`Settings.kt` `SecureWindow`），该页 `screencap` 返回 **0 字节**（实测 `r14-01-firstrun.png` 0 B，与 `mobile-r10`/`crossalign-r1` 记录一致），因此该页证据用 `uiautomator dump` XML；有像素截图的都是非安全页（会话页/抽屉）。

## 2. D-1：gap 帧主动制造

### 2.1 夹具与步骤

| 件 | 路径 / pid | 说明 |
|---|---|---|
| 临时 hub | `/tmp/pi-hub-r14/gap-hub.mjs`，pid **1610895**（已 kill） | `createHubServer()` + 临时 `PI_HUB_CONFIG_DIR`/`PI_CODING_AGENT_SESSION_DIR`，监听 **0.0.0.0:6797**；注册一个内存假会话（ring/seq/replayWindow 与 `LiveSession` 同口径，同 `pi-hub/test/stream-gap.mjs`），会话历史来自临时 sessions 目录里自造的真 pi JSONL（3 轮提问/回答） |
| 可控代理 | `/tmp/pi-hub-r14/proxy.mjs`，pid **1635269**（已 kill） | 手机 → `192.168.42.97:6796` → `127.0.0.1:6797`；marker 文件 `gap/proxy-6796.closed` 存在即断（关监听 + destroy 连接），删即恢复 |
| App 侧主机 | 设置「连接与配对」新增主机 `r14gap` = `192.168.42.97:6796`，用临时 hub 的 `POST /v1/pair/code` 6 位码配对 | 与生产主机并存，取证完切回生产主机 |

| # | 步骤 | 命令 | 读数 |
|---|---|---|---|
| 2.1 | 起临时实例 + 代理 | `node gap-hub.mjs` / `node proxy.mjs 6796 6797 …` | `hub listening {"port":6797}`；`ss -tlnp` 见 6797(hub)、6796(proxy)；生产 6768 未出现在本 lane 的任何命令里 |
| 2.2 | App 首次订阅（游标 0） | 打开会话 `r14 gapdemo` | 服务端日志 `subscribe since= 0 ringLen= 5 seq= 5` → `subscribers= 1`（`/tmp/pi-hub-r14/hub-temp.log`） |
| 2.3 | 让游标落后于窗口 | `echo run_gap > gap/ctl`：写 marker 断代理 → sleep 500 ms → **emit 2200 帧（ringMax=2000）** → sleep 4 s → 删 marker 恢复 | `overflow done {"oldestSeq":6808,"latestSeq":8807}`（**oldest-1 = 6807 > 客户端游标 6607**） |
| 2.4 | 客户端重连 | 自动（退避 2 s/4 s 两次失败后成功） | 断连日志 `since=6607: Failed to connect`，随后 **`gap 已滑出回放窗口 since=6607 oldest=6808 latest=8807`**（`/tmp/pi-hub-r14/logcat-gap.txt`） |
| 2.5 | 游标归零并按最新 seq 重订 | 服务端日志 | `subscribe since= 8807 ringLen= 2000 seq= 8807` ⇒ 用的正是 gap 帧里的 `latestSeq`，**没有回放 ring** |
| 2.6 | 全量重拉、无重复 | `uiautomator dump` 计数 + 截图 | 6 条消息（3 轮 × 提问/回答）各出现 **1 次**，`distinct=6 total=6`；`/tmp/pi-hub-ui-r3/r14-03-gap-before.png`（gap 前）与 `r14-03-gap-after.png`（gap 后）内容一致 |

### 2.2 口径差异登记（诚实登记）

- 覆盖的是 `gapFrom()` 的 **ring 滚掉分支**（`since < oldestSeq - 1`，本次 6607 < 6807），**不是** `since > latestSeq`（游标超前）分支。排空 2000 帧成本很低（假会话是内存对象，不需要真 pi），所以直接按生产真实成因（环形缓冲滚掉）制造，没有走超近路。
- 未覆盖：**真实 pi 会话**（`LiveSession` + 真 pi 进程）上的 gap。本夹具的会话对象是内存假会话，只有历史落在真 JSONL 文件上（`GET /v1/sessions/:id/history` 走的是真路由 + 真 `readHistory`）。gap 判定本身在 `sse()` 里、与会话实现无关，服务端代码路径 100% 真实。
- 客户端侧完全真实：重连、`onGap` 处理、`lastSeq = latestSeq`、`reloadAllHistory()` 都是 release APK 里那套代码。
- 第一轮尝试客户端游标仍为 0（新开会话 `lastSeq=0`、首轮回放尚未推进），因此无 gap（`since=0` 按规定永不 gap），第二轮才命中——两轮日志都在 `hub-temp.log` 里，未删改。

## 3. D-2：弱网 / 断连退避

### 3.1 为什么用「黑洞代理」而不是 `svc data disable`

设备**没有 wlan0**，与主机的通路是 **USB RNDIS**（设备 `rndis0` = `192.168.42.129`，主机 `192.168.42.97`，`ip route` 读数为证）。`svc data disable` 只动移动数据，切不断这条 USB 链路，做了也断言不到断流。因此按 PLAN §1.4 给的第二条路径，用上游代理**直接关监听 + 断连接**（对客户端表现为 `Failed to connect to /192.168.42.97:6796` / 连接被重置），断流语义与「Wi-Fi 掉线」在客户端看来一致（`IOException` → `fails++` → 退避）。

### 3.2 读数

| # | 步骤 | 命令 | 读数 |
|---|---|---|---|
| 3.1 | 清 logcat，制造断流 | `adb … logcat -c`；`touch gap/proxy-6796.closed` | 断流起点 **11:03:58.708** `events 断开 code=null since=4405: null` |
| 3.2 | 期间服务端继续产事件 | `echo "emit 2" > gap/ctl` | `emitted 2 {"oldestSeq":2408,"latestSeq":4407}`（4406/4407 待补发） |
| 3.3 | 连续失败 | 保持断流 26 s | `11:04:00.761` / `11:04:04.822` / `11:04:12.878` / `11:04:22.932` ⇒ 间隔 **2.05 / 4.06 / 8.06 / 10.05 s**（= 契约 2→4→8→封顶 10） |
| 3.4 | 恢复链路 | `rm gap/proxy-6796.closed`（11:04:26） | 下一次尝试（距上次失败 **10.08 s**）成功：服务端 `subscribe since= 4405 ringLen= 2000 seq= 4407`（11:04:33.016）⇒ 退避计数在 `onLive` 归零并续传 4406/4407 |
| 3.5 | 无重复渲染 | `uiautomator dump` + 截图 | `distinct=6 total=6`（3 轮消息各 1 次）→ `/tmp/pi-hub-ui-r3/r14-04-weaknet-after.png` |
| 3.6 | 链路/主机恢复 | 切回生产主机 `192.168.42.97:6768`，`screencap` | 抽屉底部绿点 + `192.168.42.97:6768` + 「已载入 50 / 共 1433」→ `/tmp/pi-hub-ui-r3/r14-05-production-restored.png`；生产服务 `MainPID=1561211` 未变 |

原始件：`/tmp/pi-hub-r14/logcat-weaknet.txt`、`/tmp/pi-hub-r14/proxy-6796.log`、`/tmp/pi-hub-r14/hub-temp.log`。

## 4. 未覆盖 / 已知差异（不伪造）

| 项 | 状态 | 说明与下一步 |
|---|---|---|
| 真实 pi 会话上的 gap 帧 | **未覆盖** | 需要 live 会话（会 spawn pi 并往生产/临时 sessions 写东西）；本次用内存假会话 + 真 JSONL 历史替代。下一步：在临时 HOME 里 spawn 一个真 pi 会话再滚 ring。 |
| `since > latestSeq`（游标超前）分支 | **未覆盖** | 该分支只在「本进程 seq 比客户端游标小」时成立（同 epoch 下生产上难自然出现）；本次覆盖的 ring 滚掉分支是同一 `gapFrom()` 的另一半，服务端行为一致（发 gap + 从 latestSeq 订阅）。 |
| `svc data disable/enable` 真开关 | **不适用** | 设备走 USB RNDIS 无 wlan0，开关不断链路（§3.1）。断流用等价的黑洞代理口径。 |
| 65 s 心跳判死（`FRAME_SILENCE_MS`） | **未覆盖** | 本次断流是「立即失败」路径（连接被拒/重置），不是「链路半开静默」。下一步：代理改成 accept 后吐字节但不回 HTTP 响应，等 75 s 看客户端主动 cancel + 按 `since` 重连。 |
| 设置页像素截图 | **不可得（预期）** | 「连接与配对」页 `FLAG_SECURE`，`screencap` = 0 字节；该页证据为 `uiautomator dump` XML（`/tmp/pi-hub-r14/ui/*.xml`）。 |
| 包版本口径 | **按 L0 指示改** | 任务书原定 `v0.22.0`；L0 中途指示改用已下好的 **v0.22.1**（= 当前 master HEAD，versionCode 43），且 `v0.22.0` 的本地副本已被截断损坏（且 aria2c 拉该 asset 卡死）。二进制清单与 sha256 已在 §1.1 记录。 |
| 设备上遗留的临时主机 `r14gap` | **保留（有意）** | App 里留下第二台主机条目（`192.168.42.97:6796`，指向已关闭的临时实例）；当前生效主机已切回生产。若要求清零：设置 →「连接与配对」→ 该行「删除」。 |

## 5. 进程 / 端口清单（本 lane 自起，全部已关）

| 进程/端口 | 用途 | 状态 |
|---|---|---|
| `node /tmp/pi-hub-r14/gap-hub.mjs` pid **1610895**，监听 **0.0.0.0:6797** | 临时 hub（假会话 + 真历史文件） | 已 `kill 1610895`；`ss -tln` 确认 6797 已释放 |
| `node /tmp/pi-hub-r14/proxy.mjs 6796 6797` pid **1635269**，监听 **0.0.0.0:6796** | 断流/黑洞代理 | 已 `kill 1635269`；6796 已释放 |
| `sleep 14400` pid 560901 | dev-lease 绑定用的 keepalive | 取证收尾时结束（租约随之失效） |

**没有**对 `systemctl --user` 做任何 start/stop/restart/enable；**没有**读写生产 `6768` 的会话数据（只调了 `token --pair` 出码、`token --devices` 列表这两个只读/发码管理动作）。

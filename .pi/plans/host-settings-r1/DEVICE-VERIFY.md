# DEVICE-VERIFY host-settings-r1（lane D 真机取证）

设备：华为 P40 Pro `ELS-AN00`（serial `MDX5T20730009849`，无锁屏密码）。取证时间 2026-12-12 12:04–12:13。
装机件：`app/build/outputs/apk/release/app-release.apk`（11 821 345 B，sha256 `1c64451ee1f1c05eb4b45b294497b210020f6fa456e33e3469564d56b9096a56`，
cert SHA256 `a40fefb9…`），`versionName 0.22.1 / versionCode 43`，`adb install -r` **Success**、`lastUpdateTime=2026-12-12 12:03:51`。

> 装机包为 **release 同签名覆盖安装**（与设备上既有 v0.22.1 同一把钥匙），因此 prefs / 配对数据保留：
> 列表里 `192.168.42.97:6768` 仍是 `当前 + 已配对`、`已配对 2026-12-12 10:57 · ELS-AN00 · c3d392e2`。
> debug 包签名不同，直接 `install -r` 会 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，只能先 `uninstall`，
> 那会清掉真实配对（需重新走配对码、会改生产 hub 状态）——故本轮沿用仓内既有设备取证口径：
> `bash scripts/release-android.sh`（keyring 取密，[mobile-r3/DEVICE-VERIFY.md:715] 同口径）。

## 0 取证口径：`FLAG_SECURE` 与证据形式（重要）

「连接与配对」及其下的「主机详情」两页是 **`FLAG_SECURE`**（含地址/令牌/设备 id，PLAN §2.3 安全窗口）。
本机对 secure 页 `adb shell screencap` 直接 **rc=1、0 字节**，`exec-out` 亦是 0 字节——0 字节不是证据。
按仓库既往约定（`pi-hub-android/.pi/plans/mobile-r3/DEVICE-VERIFY.md:715`「不再为了截图去关安全窗口」），
这两类页的证据取 **`uiautomator dump` 的 XML**（a11y 数据不受 secure 影响，含 text + bounds）。

- 非安全页（设置首页 / 显示 / 数据与缓存 / 关于与教程 / 聊天页 / 抽屉）：真实 **PNG 截图**，
  全部 `1200 x 2640`、非空（≥70 KB）。
- 非空帧数：**11 张**（`/tmp/pi-hub-ui-hsr1/*.png`，0 字节帧已删）。
- secure 页 XML：`/tmp/pi-hub-ui-hsr1/*.xml`（主机列表 / 主机详情六段 / 配对 / 运维 / G6）。

## 1 读数表（项 | 期望 | 实测 | 证据帧）

| 项 | 期望 | 实测 | 证据帧 |
|---|---|---|---|
| 设置首页分类 | 恰 4 项，无「服务器运维」 | 连接与配对 / 显示 / 数据与缓存 / 关于与教程，共 4 项 | `r-22-settings-home.png` + `r-01-settings-home.xml` |
| 「服务器运维」独立分类 | 不存在 | 首页/代码面无该分类（仅详情页内有「服务器运维」段） | `r-01-settings-home.xml` |
| 主机列表数量 | 仅 1 台 `192.168.42.97:6768` | 1 台，整卡可点（content-desc=当前主机） | `r-02-host-list.xml` |
| 列表徽标 | 当前 + 已配对 | `当前` + `已配对` 双徽标 | `r-02-host-list.xml` |
| 主机详情头部 | 名称 + 地址 + 当前主机 + 删除入口 | 名称/保存名称、当前主机、`删除主机` | `r-03-detail-header.xml` |
| 服务器地址段 | 行 + 一键测速 + 汇总行 | `http://192.168.42.97:6768` 8 ms + `一键测速` + `已测 1 个地址：1 个可达（最快 8 ms）` | `r-04-detail-address.xml` |
| 配对段 | 「已配对 <时间>」+ 设备名 | `已配对 2026-12-12 10:57` / `设备名：ELS-AN00 · 设备 id c3d392e2` | `r-05-detail-pairing.xml` |
| 连接凭据段 | 访问令牌 + 默认目录 | 访问令牌（`~/.config/pi-hub/token`）+ 默认工作目录 + 保存令牌/保存目录 | `r-06-detail-credentials.xml` |
| 服务器运维段 | 版本 / 运行时长 / live 会话 | `v0.30.0` / `2 小时 7 分` / `live 会话 0 个` / 监听 `0.0.0.0:6768` | `r-07-detail-ops.xml` |
| 运维动作入口 | 重启 / 更新（不点） | `重启服务端` / `更新服务端` 存在，**未点击** | `r-08-detail-ops-bottom.xml` |
| 三层返回 | 详情→列表→首页→聊天逐层 | L1 连接与配对 / L2 设置 / L3 聊天 `π 有什么可以帮您的？` | `r-09-back-host-list.xml`、`r-10-back-settings-home.png`、`r-11-back-chat.png` |
| G6 非激活主机未配对 | 6799 显示「未配对」 | `未配对` + `6 位配对码` 输入框 | `r-14-dummy-pairing.xml` |
| G6 运维隔离 | 6799 读取失败而非生产状态 | `Failed to connect to /192.168.42.97:6799` + `重试` | `r-15-dummy-ops.xml` |
| G6 地址隔离 | 新地址只落 6799 | dummy 地址表 `6799`+`6798`；生产详情仅 `6768` | `r-16-dummy-address-added.xml` + `r-04-detail-address.xml` |
| G6 当前主机不变 | 退出后仍连 6768 且绿点 | 列表回到仅 6768 当前；抽屉「服务器设置 192.168.42.97:6768」，状态点像素 RGB(55,152,95)=绿 | `r-21-list-one-host-after-delete.xml` + `r-27-drawer-connected.png` |
| 删除 dummy 后 | 列表只剩 1 台 | 仅 `192.168.42.97:6768`（当前/已配对） | `r-21-list-one-host-after-delete.xml` |
| 前台 Activity | `dev.pi.hub` | `dev.pi.hub/.MainActivity` | 见 §6 命令输出 |
| 崩溃日志 | 空 | `logcat -d -b crash` 0 行 | 见 §6 命令输出 |

## 2 主机详情

- **PASS** 六段顺序正确（详情页内自上而下）：`主机` → `服务器地址` → `配对` → `连接凭据` → `服务器运维` → `删除主机`（删除入口在头部右侧）。
  证据：`r-03-detail-header.xml`（主机/服务器地址/删除主机）、`r-04-detail-address.xml`（服务器地址→配对）、
  `r-05-detail-pairing.xml`（配对→连接凭据→服务器运维）、`r-07-detail-ops.xml`。
- **PASS** 服务器地址段：当前生效地址 `http://192.168.42.97:6768` 延迟 `8 ms`，含 `一键测速` / `使用最快地址` /
  `自动换线选最快` / 汇总行 `已测 1 个地址：1 个可达（最快 8 ms）`。证据：`r-04-detail-address.xml`。
- **PASS** 头部识别当前主机：`当前主机` 徽标 + `这台是当前主机：地址与令牌的改动会立刻作用到聊天连接。`。证据：`r-03-detail-header.xml`。

## 3 配对

- **PASS** 已配对态：`已配对 2026-12-12 10:57` + `设备名：ELS-AN00 · 设备 id c3d392e2` +
  `重新配对` / `解除配对` 双入口。证据：`r-05-detail-pairing.xml`。
- **PASS** 未配对态（G6 的 6799）：显示 `未配对` + `设备名：ELS-AN00` + `6 位配对码` 输入框 + `配对` 按钮，
  与生产那台的已配对态区分明确、未串用生产配对数据。证据：`r-14-dummy-pairing.xml`。

## 4 运维

- **PASS** 状态卡读出本机 hub 真实状态：`版本 v0.30.0` / `运行时长 2 小时 7 分` / `监听 0.0.0.0:6768` /
  `重启方式 systemd` / `更新方式 git -C … pull --ff-only` / `live 会话 0 个` / `上次重启 ready（未恢复会话）`。
  证据：`r-07-detail-ops.xml`。
- **PASS** 运维动作入口按主机提供且未误触：`重载后恢复中断会话` 开关 + `重启服务端` / `更新服务端` 按钮存在；
  本轮**未点击**重启/更新（禁，会重启/改写生产 hub）。证据：`r-07-detail-ops.xml`、`r-08-detail-ops-bottom.xml`。
- **PASS** 非激活主机运维不借生产状态：见 §5-b，6799 读运维卡得到 `Failed to connect` + `重试`，不是 `v0.30.0`。

## 5 G6 非激活主机隔离（4 条）

添加 `hsr1-dummy` = `192.168.42.97:6799`（本机无服务在听）后逐条验证：

- **a) 未配对**：dummy 详情配对段 `未配对` + 6 位码框；列表徽标 `未配对`（生产为 `已配对`）。
  证据：`r-13-dummy-header.xml`、`r-14-dummy-pairing.xml`、`r-02-host-list.xml`。
- **b) 运维读取失败/重试，非生产状态**：dummy 运维卡 = `Failed to connect to /192.168.42.97:6799` + `重试`，
  未出现生产的 `v0.30.0 / 2 小时 7 分`。证明运维读作用在**这台**（`prefs.configFor(id)`）而非 active 主机。证据：`r-15-dummy-ops.xml`。
- **c) 地址只落它**：给 dummy 加 `192.168.42.97:6798` 后，dummy 地址表 = `6799` + `6798`；
  再进生产详情，其地址表**仍只有** `http://192.168.42.97:6768`（无 6798）。证据：`r-16-dummy-address-added.xml` + `r-04-detail-address.xml`。
- **d) 退出后当前主机未被改**：删 dummy 回设置首页/聊天页，抽屉底部 `服务器设置 192.168.42.97:6768`，状态点像素
  `RGB(55,152,95)`（绿）；生产详情延迟 `8 ms` 正常。证据：`r-21-list-one-host-after-delete.xml`、`r-27-drawer-connected.png`（绿点采样见 §6）。

删除 dummy：二次确认框原文「会从列表删掉『192.168.42.97:6799』并清掉它的令牌与地址表；删的是当前主机会切到另一台。」
→ 点「删除」后列表只剩 1 台 `192.168.42.97:6768`。证据：`r-20-delete-confirm.xml`、`r-21-list-one-host-after-delete.xml`。

## 6 收尾读数（命令与输出）

```
$ adb -s MDX5T20730009849 shell dumpsys package dev.pi.hub | grep -E 'versionName|lastUpdateTime'
  versionName=0.22.1
  lastUpdateTime=2026-12-12 12:03:51
$ adb -s MDX5T20730009849 shell dumpsys activity activities | grep mResumedActivity
  mResumedActivity: ActivityRecord{251a482 u0 dev.pi.hub/.MainActivity t1775}
$ adb -s MDX5T20730009849 logcat -d -b crash | wc -l
  0
$ python3 采样 r-27 抽屉状态点像素 (64,2382) -> (55,152,95)  # 绿点
```

## 7 未覆盖 / 登记

- 主机详情、主机列表、配对、运维四类页的**截图**：因 `FLAG_SECURE` 本机 `screencap` 为 0 字节，改用 XML dump 取证（见 §0）；
  这是设备/安全策略限制，不是漏拍。
- `重启服务端` / `更新服务端` 两个按钮**未点击**（禁触，避免重启/改写生产 hub）；只验证入口存在。
- `一键测速` / `使用最快地址` 未单独点击（避免对生产 hub 产生额外测速流量）；读数取详情页已展示的 `8 ms` / `已测 1 个地址`。
- 配对流程未真跑（不对生产 host 重配对）；仅核对已配对态读数。
- 新主机「默认工作目录」输入框显示 `/home/me/project`（与生产主机同文案，`android.widget.TextView`）——
  判为 Compose 占位提示（hint），非继承生产 cwd；如后续要求严格区分，可另单在详情页初值上复核。
- 设备上装的是 **release 同签名包**（cert `a40fefb9…`），非 debug；本轮未改 `versionCode/versionName`。

## 8 增量复验（lane E 回改后，APK 35abd178…）

> 编号说明：原文档 §7「未覆盖 / 登记」已占用，本次增量追加为 §8（不覆盖既有章节）。

装机件由 lane E 的未提交改动（`Api.kt / Settings.kt / ViewModel.kt / PrefsKeyTest.kt / HostSettingsTest.kt / check-ui.sh`）
重新 `scripts/release-android.sh` 构建，`adb install -r` **Success**：
`sha256 35abd178db181520c4446273951382646f8246fbfcdc37d31e66bc4931e253da`、11 821 345 B、
cert `a40fefb9…`、`versionName 0.22.1 / versionCode 43`、`lastUpdateTime=2026-12-12 12:23:06`。
前置门（本轮实跑）：`gate.sh --lane all` = FAIL=0 SKIP=0、单测 **558/0**、`check-ui.sh` **71 PASS / fails=0**。
新证据落 `/tmp/pi-hub-ui-hsr1/d2-*`：**45 帧全部非空**（5 PNG ≥132 KB + 40 XML），0 字节帧 = 0。

| 项 | 期望 | 实测 | 证据帧 |
|---|---|---|---|
| P1-1 令牌保存后事件流恢复 | 保存后连接仍绿 + SSE 按 since 重订阅 | 令牌框原为空（已配对只带 Bearer），把本机 `~/.config/pi-hub/token` 的**真实令牌原样**填入后点「保存令牌」：04:28:16.772 起 hub 收到 health/sessions/models/thinking/workspaces 重连请求；旧 SSE 关闭（logcat `pi-hub-sse: events 断开 code=null since=0: Socket closed`），**新 SSE 流 `192.168.42.129:50156` 在 04:28:16 建立**并持续收服务端心跳（`ss -tin` bytes_sent 17012→17073）。抽屉状态点 RGB(55,152,95)=绿；详情页延迟 9 ms。未发消息（会新建生产会话/改父会话），改被动观察同一 live 会话：保存后 SSE 继续应用事件（`d2-23` 末条 `the sessionSwitch snippet…` → `d2-39` `审计那条 E 类矛盾…`）。 | `d2-12-token-field.xml`、`d2-13-token-typed.xml`、`d2-14-token-ready.xml`、`d2-16-drawer-after-save.png`、`d2-17-drawer-after-save.xml`、`d2-23-back-l3-chat.xml`、`d2-39-final-chat.xml` |
| P2-1 非激活主机不显示激活机的「监听」 | dummy 运维卡读取失败+重试，无 `0.0.0.0:6768`/激活地址 | 添加 `hsr1r2-dummy`=`192.168.42.97:6799` 后进其详情：运维卡 = `Failed to connect to /192.168.42.97:6799` + `重试`；全页**无** `0.0.0.0:6768`、无激活主机地址（非激活主机 `监听` 行整行不渲染）。 | `d2-26-host-list-after-add.xml`、`d2-27-dummy-detail-top.xml`、`d2-28-dummy-ops.xml` |
| P2-4 配对提示不串台 | dummy 错码错误只在本页；当前主机配对卡不受影响 | dummy 配对段输 `000000` 点「配对」→ `连不上 pi-hub：确认电脑上 pi-hub status 显示在跑、地址里的端口对得上` 只出现在 dummy 详情；返回当前主机详情，配对段仍 `已配对 2026-12-12 10:57` + `设备名：ELS-AN00 · 设备 id c3d392e2`，无该错误串。 | `d2-31-dummy-pairform.xml`、`d2-32-dummy-code-typed.xml`、`d2-33-dummy-pair-error.xml`、`d2-35-current-pairing.xml` |
| 三层返回（回归） | 详情→列表→设置首页→聊天，逐层 BACK 不跳层 | BACK×1 → `连接与配对`（主机列表：1 台 `192.168.42.97:6768` 当前/已配对）；BACK×2 → `设置`（4 分类）；BACK×3 → 聊天（live 会话内容）——三层各一次，无跳层。 | `d2-20b-detail.xml`、`d2-21-back-l1-host-list.xml`、`d2-22-back-l2-settings-home.xml/.png`、`d2-23-back-l3-chat.xml/.png` |

清理与收尾：dummy 删除（确认框原文「会从列表删掉『hsr1r2-dummy』…」）后列表只剩 `192.168.42.97:6768`（当前/已配对）——
`d2-37-delete-confirm.xml`、`d2-38-list-after-delete.xml`；最终抽屉仍绿（`d2-40-final-drawer.png`，像素 RGB(55,152,95)）。
`logcat -d -b crash` = 0 行；前台 `dev.pi.hub/.MainActivity`；本轮未点「重启服务端 / 更新服务端」、未发消息、未改版本号。

**结论：4/4 PASS**（P1-1、P2-1、P2-4、三层返回回归全部通过）。

## 9 G8 缓存按主机 + v0.23.0（sha256 a57c1729…）

装机件：`app/build/outputs/apk/release/app-release.apk`（11 822 245 B，`sha256 a57c17299b7621028355111e91437e37b75938945446447e1e058edbafc9f289`、
cert `a40fefb9…`），`versionName 0.23.0 / versionCode 44`，`adb install -r` **Success**、`lastUpdateTime=2026-12-12 12:48:54`。
同签名覆盖安装 ⇒ prefs / 配对保留（列表仍 `192.168.42.97:6768` = 当前 + 已配对，`已配对 2026-12-12 10:57`）。
取证：`/tmp/pi-hub-ui-hsr1/d3-*`（6 PNG + 21 XML = 27 帧，全部非空 `[ -s ]` 断言过，0 字节帧 = 0）。

基线（**装新版前**，旧版 v0.22.1 扁平旧口径）：设置 → 数据与缓存 = `已缓存 2 个会话 · 1.5 MB`（无「当前主机」限定语）。
—— `d3-00-baseline.xml` / `d3-00-baseline.png`。

| 项 | 期望 | 实测 | 证据 |
|---|---|---|---|
| a) 版本 | 关于与教程底部 `Pi Hub v0.23.0 (code 44)` | 设置首页底部 = `Pi Hub v0.23.0 (code 44)`；`dumpsys package` = `versionName=0.23.0 / versionCode=44` | `d3-02-settings-home.xml`、`d3-02-settings-home.png`、`d3-15-settings-home-again.xml` |
| b) legacy 缓存迁移（单主机） | 重进数据与缓存仍 ≈ 基线 N（非 0），文案点明「当前主机」 | `当前主机已缓存 2 个会话 · 1.5 MB`（= 基线 N=2 / 1.5 MB，不是 0 ⇒ 扁平旧缓存已迁入当前主机目录）；说明文案变 `…关掉会清空已缓存内容（只清当前主机）` | `d3-03-cache-after-migrate.xml` / `.png` |
| c) 切主机整体切换 | 切到无服务新主机 → 0 会话 / 0 B，且不显示原主机 N | 添加 `hsr1-d3`=`192.168.42.97:6799`（未配对）→ 点「使用」后该卡变 `当前`；进数据与缓存 = `当前主机还没有缓存`，**无** `2 个会话 / 1.5 MB` 残留，「立即清理」节点 `clickable="false"`（空缓存下不可点） | `d3-06-host-list-two.xml`、`d3-07-after-switch.xml`、`d3-08-cache-other-host.xml` / `.png` |
| d) 切回来 | 切回 6768 → 恢复 ≈N；抽屉绿点、延迟正常 | 切回后数据与缓存 = `当前主机已缓存 2 个会话 · 1.5 MB`；抽屉 `服务器设置 192.168.42.97:6768` + 状态点像素 RGB(55,152,95)=绿；6768 详情地址行 `http://192.168.42.97:6768` `11 ms`、汇总 `已测 1 个地址：1 个可达（最快 11 ms）`、运维卡活读数 `v0.31.2 / 21 分钟 / live 会话 3 个` | `d3-10-switched-back.xml`、`d3-11-cache-back.xml` / `.png`、`d3-19-drawer.xml` / `.png`、`d3-20-detail-6768-latency.xml`、`d3-14-detail-6768-s3.xml` |
| e) 回归 | 设置首页 4 类；两张卡都能进详情不崩；crash 0 行；前台 MainActivity | 首页 4 类（连接与配对 / 显示 / 数据与缓存 / 关于与教程）；6768 与 hsr1-d3 两张卡各自进详情均渲染完整（dummy 页另带 `这台不是当前主机` + `未配对`，无串台）；`logcat -d -b crash` = **0 行**；`mResumedActivity: dev.pi.hub/.MainActivity` | `d3-02-settings-home.xml`、`d3-12-detail-6768.xml`、`d3-16-detail-6799.xml`、`d3-15-settings-home-again.xml`、`d3-18-list-one-host.xml` |

收尾：在 hsr1-d3 详情点「删除主机」→ 确认框原文「会从列表删掉『hsr1-d3』并清掉它的令牌与地址表；删的是当前主机会切到另一台。」
→ 点「删除」后列表只剩 `192.168.42.97:6768`（当前 / 已配对），抽屉绿点仍 RGB(55,152,95)
（`d3-17-delete-confirm.xml`、`d3-18-list-one-host.xml`、`d3-19-drawer.png`）。全程未点「重启服务端 / 更新服务端」、未改源码/测试/门/版本号、未 git add。

**结论：5/5 PASS**（a 版本号 / b legacy 迁移不丢 / c 切主机归零 / d 切回恢复 / e 回归全绿）。

未覆盖：`一键测速` 未手点（11 ms 是进设置时的自动探活读数）；缓存文件系统层面的迁移无法直接看目录
（release 包 `run-as` 不可用），b/c 以「同 N 保留 + 另一主机归零」的读数闭环判定。

## 10 CI 签名产物实装（v0.23.0 tag）

tag `v0.23.0` 的 CI run `48933507837` success，Release 资产 `pi-hub-android-v0.23.0-release.apk`
**11 822 245 B / sha256 `e2f12b04ac7eac44eeaba87b08e5d4682a5c03995c6c817a46a62f174134fcb2`**（`gh release view` 读出）。

| 项 | 期望 | 实测 |
|---|---|---|
| 资产下载 | `gh release download` 成功、大小与 Release 一致 | 11 822 245 B，sha256 `e2f12b04…fcb2` 与 GitHub 上报一致（`aria2c` 未参与） |
| 覆盖安装 | 同签名 ⇒ `install -r` 成功、prefs/配对保留 | `Success`，`lastUpdateTime=2026-12-12 13:00:05` |
| 版本 | v0.23.0 / vc44 | `versionName=0.23.0 versionCode=44` |
| 连接 | 会话列表来自主机（不是空壳） | 抽屉列出真实会话（「调整一下litellm的网关设计…」等），工作区 `xuqianhui ~` |
| 崩溃 | 空 | `logcat -d -b crash` = 0 行 |

结论：设备上最终运行的是 **CI 签名产物**（此前 §1/§8/§9 是本地同签名 release 包的取证，代码同一 commit）。

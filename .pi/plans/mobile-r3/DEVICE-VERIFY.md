# 真机验收 · B3（第三轮）

- 时间：2026-12-05 12:40–13:40
- 设备：`<serial>`（ELS-AN00，`wm size` 1200×2640，density 530dpi），`adb -s <serial>`
- 客户端：HEAD `85c3e1a`，APK `app/build/outputs/apk/debug/app-debug.apk`
  - `md5sum` = `ccd10eccdaba592412df1ae742addba3`，17 570 826 B（12:38:08）
  - `dumpsys package dev.pi.hub | grep lastUpdateTime` = `2026-12-05 12:40:59`（`install -r` Success）
- 服务端：本机 `127.0.0.1:6768`，`/v1/sessions` 可用；`/v1/plugins` 可用（`host.settingsPackages=6`、`host.extensions=9`、`host.npmPackages=10`、`host.localPackages=0`）
- 截图与 dump：`/tmp/pi-hub-ui-r3/r3-*`（本轮 30 张 PNG，含下面引用的 10 张；另有同名 xml dump）
- 参考 App：`com.deepseek.chat` 只读，未登录、未发消息

---

## 1 需求 4a：底栏 chip 单行（可横滑）

### 1.1 四个 chip 同一 `bounds.top`

命令（会话页，默认字号，宽 1200）：

```bash
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-01-chips-single-row.xml
```

解析结果（`r3-01-chips-single-row.xml`）：

| chip | bounds | bounds.top |
|---|---|---|
| `ctx 0.9%` | `[143,2293][304,2373]` | **2293** |
| `推理 低` | `[460,2293][596,2373]` | **2293** |
| `ustc-dsf` | `[802,2293][965,2373]` | **2293** |
| `插件` | `[1121,2293][1160,2373]` | **2293** |

四者 `bounds.top` 全等于 **2293** ⇒ 单行、无换行。截图 `r3-01-chips-single-row.png` 显示第 4 个 chip 在右边缘被裁切（`插件` 只剩「插」的可见宽度），说明容器宽于屏幕且不换行。

### 1.2 横向滚动后最后一项露出

命令（在 chip 行内从右向左滑 250px ≥ 200px 要求）：

```bash
adb -s <serial> shell input swipe 1050 2333 700 2333 300
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-02-chips-scrolled.xml
```

结果（`r3-02-chips-scrolled.xml`）：

| chip | 滚动前 bounds | 滚动后 bounds | 位移 |
|---|---|---|---|
| `ctx 0.9%` | `[143,2293][304,2373]` | `[66,2293][227,2373]` | 左移 77px |
| `推理 低` | `[460,2293][596,2373]` | `[383,2293][519,2373]` | 左移 77px |
| `ustc-dsf` | `[802,2293][965,2373]` | `[725,2293][888,2373]` | 左移 77px |
| `插件` | `[1121,2293][1160,2373]`（裁切） | `[1044,2293][1127,2373]`（完整） | 左移 77px，不再裁切 |

四者 `bounds.top` 仍全为 **2293**。截图 `r3-02-chips-scrolled.png`。

### 1.3 窄屏剪裁反证（不换行）

```bash
adb -s <serial> shell wm size 600x2640
# wm size 只改显示宽度，不 force-stop；背景 Activity 收到 config change
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-narrow-session.xml
```

- `r3-narrow-session.xml`：`推理 低` `[143,2213][279,2293]`、`ustc-dsf` `[485,2213][560,2293]`，`插件` **不在可见树**；`HorizontalScrollView` 节点 `[40,2173][560,2359]`。
- 再 `input swipe 500 2253 250 2253 300`，`ustc-dsf` 从 `[485,2213][560,2293]` 变为 `[208,2213][371,2293]`，`插件` 出现在 `[527,2213][560,2293]` ⇒ 横向滚动工作、内容不换行。
- 截图 `r3-narrow-session.png`、`r3-02-chips-scrolled.png`；已恢复 `wm size reset`（1200×2640）并复核 4 个 chip top=2293。

### 1.4 断言

- PASS：4 个 chip 同 top 2293；滑动 250px 后最后一项完整、其他项同步左移；旧实现 `FlowRow` 的 2 行换行不再出现。
- 说明：`ctx` chip 由 `contextUsage != null` 决定（`Ui.kt:1920`），本机 `/v1/sessions/*/stats` 的 `contextUsage` 在 6 个会话中全为 `null`（服务端未返回），故部分会话只有 3 个 chip；本轮有 `ctx 0.9%`/`ctx 1.9%` 的会话用于四 chip 断言。

---

## 2 需求 5：插件面板三段

命令（点底栏「插件」chip）：

```bash
adb -s <serial> shell input tap 1140 2333
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-03a-plugins-host.xml
adb -s <serial> exec-out screencap -p > /tmp/pi-hub-ui-r3/r3-03a-plugins-host.png
# 面板内上滑两次 → 中段；再上滑两次 → 底部
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-03b-plugins-hubcenter.xml
```

三段标题与条目（`r3-03a` / `r3-03c` / `r3-03b` 三个 dump 合并计数）：

| 段 | dump 中计数 | 关键条目 |
|---|---|---|
| `主机已安装（只读）` | 1 | `@agentoom/pi-extension-manager`、`@inobit/pi-undo`、`better-custom-provider`、`session-lock`、`firefox-browser-prompt` |
| `本机 hub 已加载` | 1 | `index.ts` / `已加载`；`/home/xuqianhui/.pi/agent/npm/node_modules/better-custom-provider/index.ts`；`启动参数：--mode, rpc, --no-extensions` |
| `客户端接入点` | 1 | `斜杠命令` `/v1/commands`、`扩展 UI 对话框` `/v1/sessions/:id/ui/:uiId`、`hub 扩展加载` `PI_HUB_EXTENSIONS`；三项均 `只读` |

- 主机段至少 1 个 npm 包 + 1 个本地扩展名：`better-custom-provider`、`session-lock`（`r3-03c-plugins-locals.xml` 命中 `session-lock`）。
- `grep -c '没有加载任何插件' r3-03a-plugins-host.xml r3-03b-plugins-hubcenter.xml` = `0 / 0`（旧版误导文案不再出现）。
- 截图 `r3-03-plugins-3sections.png` 是同一面板上/中/下三次 `screencap` 的纵向拼接（`r3-03a` + `r3-03c` + `r3-03b`），因为 1200×2640 一屏放不下三段；三段原始截图都在 `/tmp/pi-hub-ui-r3/`。

结果：PASS。

---

## 3 需求 4b：消息单击 / 长按

### 3.1 单击 300ms 不进多选

```bash
adb -s <serial> shell input swipe 120 617 120 617 300
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-04-tap-no-select.xml
```

- dump 中 `已选` = 0 条；`复制全文/朗读/用量统计/分叉会话/选择此轮/分享此轮` = 0 条。
- 截图 `r3-04-tap-no-select.png`；会话仍停留原页面（`mCurrentFocus=dev.pi.hub/.MainActivity`）。

### 3.2 长按 500ms 出菜单

```bash
adb -s <serial> shell input swipe 120 617 120 617 500
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-05-longpress-menu.xml
```

- 菜单 6 项全部出现：`复制全文`、`朗读`、`用量统计`、`分叉会话`、`选择此轮`、`分享此轮`（≥4 项要求）。
- 截图 `r3-05-longpress-menu.png`。

### 3.3 会话行单击=打开、长按=多选

```bash
adb -s <serial> shell input tap 95 240            # 开抽屉
adb -s <serial> shell input swipe 500 1097 500 1097 500   # 会话行长按
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/r3-06-drawer-longpress.xml
```

- 长按后出现多选工具条：`已选 1`、`全选`、`取消`，且 `查看全部 143 个会话 ›` 仍在。截图 `r3-06-drawer-longpress.png`。
- 单击同一条会话行（`input swipe 500 1097 500 1097 300`）→ 会话页打开，标题 `只回复两个字：收到`，dump `click-open.xml`、截图 `click-open.png`。
- 结果：PASS。

---

## 4 P0-1：设置页返回键

```bash
adb -s <serial> shell pidof dev.pi.hub            # 15778
# 抽屉 → 服务器设置
adb -s <serial> shell input keyevent KEYCODE_BACK
adb -s <serial> shell dumpsys window | grep mCurrentFocus
adb -s <serial> shell pidof dev.pi.hub
```

- 返回前：`mCurrentFocus=dev.pi.hub/dev.pi.hub.MainActivity`，pid `15778`
- 返回后：`mCurrentFocus=Window{b7a34be u0 dev.pi.hub/dev.pi.hub.MainActivity}`，pid `15778`
- 返回后 dump 出现消息页元素（`ctx 0.9%` 等），未退到 `com.deepseek.chat`。
- 截图 `r3-05b-settings-back.png`，dump `r3-05b-settings-back.xml`。结果：PASS。

---

## 5 历史懒加载 60 条（复测 PASS，含一个真 bug）

### 5.1 首测 FAIL 的根因（L0 复测，2026-12-05 14:05）

- 首测（B3，13:10）看不到按钮；服务端 `curl history?limit=60` = 60 条，与 UI 不符。
- L0 打开 `01a24117`（改名为 `LAZYTEST-61` 便于定位）+ 临时埋点：请求确实是
  `GET /v1/sessions/01a24117-.../history?limit=60`，但客户端 `rows=33`。
- 真因：**判定用错了单位**。服务端返回 60 条**原始消息**，客户端把带 `toolCalls` 的 assistant
  展开成多行、toolResult 又并回卡片，展开后只有 33 行 → `33 >= 60` 为假 → 按钮不出现。
  （会话为 live 时 `get_messages` 形状不同，更容易触发这个错配。）

### 5.2 修复

- `Api.kt`：`historyPage()` 返回 `HistoryPage(messages, serverCount)`，`serverCount = arr.length()`；
  `history()` 仍返回 `messages`（其余调用点不变）。
- `ViewModel.kt`：`historyTruncated = page.serverCount >= HISTORY_PAGE`（不再用展开后的行数）。

### 5.3 复测（同一台机）

```bash
adb -s <serial> shell input tap 500 1420        # 打开 LAZYTEST-61
adb -s <serial> shell uiautomator dump /sdcard/s.xml
grep -c '加载更早的消息' /tmp/s2.xml            # 顶部 → 1
# bounds: [448,438][753,505]
adb -s <serial> shell input tap 600 470         # 点「加载更早的消息」
adb -s <serial> shell uiautomator dump /sdcard/s.xml
grep -c '加载更早' /tmp/s.xml                   # → 0（已全量替换）
adb -s <serial> shell logcat -b crash -d | grep -c 'FATAL EXCEPTION'   # → 0
```

截图 `/tmp/pi-hub-ui-r3/r3-08-history-loadmore.png`。
结论：**PASS**（首测 FAIL 是客户端判定单位 bug，不是页面/服务端问题）。

---

## 6 性能 spot-check

口径：`adb -s <serial> shell "top -d 1 -n N -o PID,%CPU,ARGS -b"`，取 `dev.pi.hub` 行。

### 6.1 空闲 30s

```bash
adb -s <serial> shell top -d 1 -n 30 -o PID,%CPU,ARGS -b > /tmp/pi-hub-ui-r3/r3-idle-top.txt
```

- 30 个样本：`0.0` ×27，`2.0` ×1，`4.0` ×2 ⇒ **中位 0.0%**（上一轮报告 0.0%，一致）。

### 6.2 流式期间

```bash
# 新对话 → 输入「Explain sSE in 3 sentences.」→ 点发送（1080,1622）
adb -s <serial> shell top -d 1 -n 30 -o PID,%CPU,ARGS -b > /tmp/pi-hub-ui-r3/r3-stream-top.txt
```

- 30s 窗口：`107, 88, 77, 75, 83, 81, 72, 13, 12, 12, 15, 13, 6, 10, 7, 96, 28, 5, 4, 5, ...`
  ⇒ 流式活跃段前 7 个样本中位 **81%**（71–107），8s 后回落到 4–6%。
- 第二次「List 3 SSE events.」（20s 窗口）：`71.4, 32, 22, 4, 4, 5, ...`，中位 5%，前 3 样本 71.4/32/22。
- 与上一轮报告「流式 63–134%、中位 ~78（旧）/ 71–145%、中位 ~82」对比：**峰值段中位 81% ≈ 82%，没有明显下降；但本轮短回答只持续约 7–8s，30s 窗口整体中位降到 8.5%。** 不能据此宣称流式 CPU 大幅下降。
- 截图 `r3-08-streaming.png`、`r3-09-stream-done.png`、`r3-10-streaming2.png`。

### 6.3 gfxinfo

```bash
adb -s <serial> shell dumpsys gfxinfo dev.pi.hub > /tmp/pi-hub-ui-r3/r3-gfxinfo.txt
```

- `Total frames rendered: 8071`；`Janky frames: 1240 (15.36%)`（legacy 17.04%）
- `50th 9ms / 90th 18ms / 99th 61ms`；`Number Missed Vsync: 73`
- 上一轮报告：jank 8.8–12.5%，90th 27–30ms。**本轮 15.36% 略高于上轮，但这是累计 8071 帧（含此前多会话滚动与整轮操作）的总账，不是同一段操作对比；不能直接判回归。**
- `adb -s <serial> logcat -b crash -d | grep -c FATAL` = **0**（本轮无 crash 日志，`r3-crash.log` 0 行）。

---

## 7 未通过 / 未测

| 项 | 状态 | 说明 |
|---|---|---|
| 历史 >60 条时首屏「加载更早的消息」 | **FAIL（真机未出现）** | 见 §5.2；API 返回 60，代码有 item，但顶端无按钮 |
| `ctx` chip 与「模型」chip 图标区分 | 未测 | 只做 4a bounds；两者图标仍需 A2 P1 复核 |
| 超大字号（App 内「特大」`fontScale=xlarge`）下的 4a | 未测 | 只在系统 `font_scale=2.0` 下抓过 `r3-xlarge-empty.png`（3 chip 仍单行，未含 ctx），未做 4 chip 组合；`wm size` 窄屏反证已覆盖换行 |
| 消息长按用户气泡（右侧） | 未测 | 只验了左侧助手气泡；`MessageItem` 用户分支也有 `combinedClickable`（`Ui.kt:1459`），未改 |
| 真机流式 45s 长回答 | 未测 | 本轮短回答 7s 结束；流式 CPU 峰值段只覆盖 7–8 个样本 |
| 参考 App 手势差分 | 不重测 | A3 `GESTURE-REF.md` 已完成；本轮不登录、不发消息 |
| 设置页 `FLAG_SECURE` 截屏 | 未测 | 设置页含 token，截图 `r3-05b-settings-back.png` 是返回**之后**的消息页；设置页本身未截屏 |

---

## 8 复现命令汇总

```bash
APK=/home/xuqianhui/pi-hub-suite/pi-hub-android/app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r "$APK"
adb -s <serial> shell dumpsys package dev.pi.hub | grep -E 'lastUpdateTime|versionName'
adb -s <serial> shell am start -n dev.pi.hub/.MainActivity
adb -s <serial> shell input keyevent KEYCODE_WAKEUP
adb -s <serial> shell uiautomator dump /sdcard/d.xml
adb -s <serial> pull /sdcard/d.xml /tmp/pi-hub-ui-r3/
adb -s <serial> exec-out screencap -p > /tmp/pi-hub-ui-r3/r3-xx.png
```

---

## 9 抽屉操作收进 ⋮（2026-12-05 23:4x，需求变更）

需求：抽屉底部原来单占一行的「导出并分享当前会话」不要单独成行，收进三个点展开菜单。

改动（`app/src/main/java/dev/pi/hub/Ui.kt`）：

- 新增 `DrawerOverflowMenu`（`Ui.kt:2963`）：抽层标题行右侧 `⋮`（`contentDescription="更多"`），菜单项「导出并分享当前会话」带 `Share` 图标；多选会话态不显示该 `⋮`。
- 删掉 `DrawerAction("导出并分享当前会话", …)`（旧 `Ui.kt:2855`）与随之多出的一条 `HorizontalDivider`；抽屉底只剩「服务器设置」行。

真机证据（`MDX5T20730009849`，release APK `app-release.apk` sha256 `ceb0892f…3a79`，`install -r` Success）：

| 步骤 | 命令 | 结果 |
|---|---|---|
| 抽屉头部出现 ⋮、底部无导出行 | `adb -s MDX5T20730009849 shell input tap 87 255` | `r3-91-drawer.png`（Pi + ⋮ @ `[927,246]-[954,282]`；底部只有「服务器设置」） |
| 点 ⋮ 弹出菜单 | `input tap 940 264` | `r3-92-drawer-overflow.png`（菜单项「导出并分享当前会话」+ 分享图标） |
| 点菜单项动作仍接通 | `input tap 759 413` | `r3-94-export-result.png` + `r3-95-warn-banner.png`：弹出橙色 `⚠ 还没有可导出的会话`（当前无会话，属预期分支），证明 `onExport` 触发链路未断 |

静态门：`bash /home/xuqianhui/pi-hub-suite/.pi/plans/mobile-r3/gate.sh --lane all` = PASS（含「APK 比 Ui.kt 新」），`bash .pi/plans/mobile-r3/check-ui.sh` = 0。

---

## 10 教程屏「从易到难」（2026-12-06 20:39，r13 onboarding）

需求：教程屏与新增的服务端 `docs/FIRST-RUN.md`、网页教程 `/tutorial.html` 用**同一难度顺序**，
并给每张卡加难度标签、补 Tailscale Funnel（区分 Serve 只在 tailnet 内 / Funnel 挂公网）。

改动（`app/src/main/java/dev/pi/hub/Tutorial.kt`）：`TutorialScenario` 新增 `level` 字段；顺序改为
同一 WiFi（简单）→ 手机热点（简单）→ Tailscale（中等）→ USB adb reverse（中等）→ 公网反代/Funnel（较难）；
标题通栏改成「从易到难：不同网络下怎么接、怎么配对」；公网卡补 `tailscale funnel --bg http://127.0.0.1:6768`
与「Serve vs Funnel」安全边界。

真机证据（`MDX5T20730009849`，debug APK sha256 前 12 位 `638684deeaed`，`install -r` Success）：

| 步骤 | 命令 | 结果 |
|---|---|---|
| 进设置 → 使用教程 | 抽屉 `tap 66 190` → `tap 330 2482` → 滚到底 `tap 400 2450` | `r3-33-tutorial.png`：标题「从易到难：不同网络下怎么接、怎么配对」；首卡「简单 · 同一 WiFi」默认展开 |
| 五张卡顺序与标签 | 连续上滑后读 uiautomator | `r3-34-tutorial-list.png` + dump：`简单 · 同一 WiFi` → `中等 · Tailscale / 组网` → `中等 · USB 数据线（adb reverse）` → `较难 · 公网反代 / Tailscale Funnel（HTTPS）`（热点卡在 WiFi 与 Tailscale 之间） |
| 公网卡展开有 funnel 命令 | `tap 500 770` | `r3-36-proxy-expanded.png` + dump 命中 `tailscale serve --bg …# 只给 tailnet 内` 与 `tailscale funnel --bg …# 给公网（会同时开 serve）` |

静态门：`bash .pi/plans/mobile-r3/check-ui.sh` = 0（含「12 教程屏五场景齐全」）；`compileDebugKotlin` BUILD SUCCESSFUL。

---

## 11 设置页「从服务器获取可用地址」（2026-12-06 20:5x，onboarding-r13）

需求：新手在「手机该填哪个 IP」上最容易卡住（docker0 / 热点网段 / 多网卡）。服务端 0.10.0 新增
`GET /v1/reach`（按真实网卡实测、跳过虚拟网桥、单独识别 Tailscale 段），客户端在设置页一键拉取候选并「添加」。

改动：`Api.kt`（`ReachInfo`/`ReachCandidate` + `HubApi.reach()`）、`AddressPick.kt`
（`suggestReachAddresses` / `reachModeLabel` 纯函数）、`ViewModel.kt`
（`loadReachSuggestions` / `adoptReachSuggestion` / `dismissReachSuggestions` + 三个 state 字段）、
`Ui.kt`（`ReachSuggestionSection`，接线在 `ConnectScreen` 调用点）、`AddressPickTest.kt`（+5 条）。

真机证据（`ELS-AN00` / `MDX5T20730009849`，debug APK sha256 前 12 位 `f923fb626299`，`install -r` Success）。
**注意：设置页有 `FLAG_SECURE`，`screencap` 只会拿到黑图（属预期），所以证据是 uiautomator dump 的文本**。

| 步骤 | 命令 | 结果 |
|---|---|---|
| 前置：hub 走 USB 反向转发可达 | `adb -s … reverse tcp:6768 tcp:6768` | `adb reverse --list` → `UsbFfs tcp:6768 tcp:6768`；设置页地址行显示 `5 ms` |
| 入口存在 | 抽屉 → 服务器设置 | dump：`text="从服务器获取可用地址" [120,1064][555,1131]` |
| 点它（当前 hub 只监听回环） | `tap 337 1097` | dump 增量：`收起` + `手机要连：从易到难 = USB 数据线 / 同一 WiFi（pi-hub listen --host 0.0.0.0）/ Tailscale` —— 服务端 `nextStep` 原文，**这句话只可能来自 `/v1/reach`**，证明请求打通 |
| 只监听回环时不列无用地址 | 同上 | 只出现 `nextStep` 一行，没有 `没有新的可用地址（已有的都覆盖了）`（后者已按 `nextStep` 非空跳过） |
| 静态门 | `bash .pi/plans/mobile-r3/check-ui.sh` | `PASS 28 /v1/reach 建议地址接线齐全（纯函数 + 单测 17 条 + 设置页入口）`，fails=0 |

未覆盖（诚实说明）：**「有多条可用地址 → 逐条点添加」这一支只有单元测试**
（`suggestReachAddresses` 5 条：过滤 unusable/loopback、与已有地址去重、保序、空表、未知 mode 标签）；
真机当前 hub 是回环监听（systemd `PI_HUB_HOST=127.0.0.1`），构造该分支要改用户 systemd 配置或临时改 App 地址，未做。

配套服务端修复（同批，真机发现）：`pi-hub status` 以前打 listen.json 里的地址，被 systemd 的
`PI_HUB_HOST=127.0.0.1` 覆盖时就报 `0.0.0.0:6768`（**没人监听那个地址**）。现在 `/v1/health` 多一个
`listen: {host, port}`（`server.address()` 真值），`status` 以它为准 —— 实测同一条命令从
`http://0.0.0.0:6768（手机填 …）` 变成 `http://127.0.0.1:6768（只在回环：手机要连见 pi-hub tutorial）`。

## §5 vivo V2454A（Android 17）配对与地址设置修复（v0.10.1，2026-12-06 22:1x）

前置：`adb -s 10AF5J0FHQ0039G`，release 同签名覆盖安装（配对数据保留），hub 为 Funnel 模式
（`PI_HUB_HOST=127.0.0.1` + `tailscale funnel --bg http://127.0.0.1:6768`）。

| 用例 | 操作 | dump / 证据 |
|---|---|---|
| 地址行内可编辑 | 点行尾「编辑地址」`tap 1056 811` | 该行变成输入框 + `保存`/`取消`（`text="http://100.126.217.90:6768" bounds=[115,699][738,977]`，`保存` `[815,776][989,900]`） |
| 编辑保存 + 前缀补全 | 改成 `10.9.9.9:6768` → `保存` | 列表出现 `text="http://10.9.9.9:6768"`（自动补 `http://`，原地替换、没有多一行）；改回后恢复 `http://100.126.217.90:6768` |
| 只输 IP 时的提示 | 添加框输入 `10.0.0.5:6768` | 新增一行 `text="将使用 http://10.0.0.5:6768"` |
| 重复地址提示 | 输入 `https://xuqianhui.tail7a2807.ts.net/` | `text="这条已经在列表里，重复的不会再加一条"` |
| 配对失败文案（单处、中文） | 生效地址切到不可达的 `http://100.126.217.90`，输 `123456` → `配对` | 只有一处红字：`text="连不上 http://100.126.217.90：请求超时（确认电脑上 `pi-hub serve` 在跑、地址端口对）"`；不再有 OkHttp 原文 `failed to connect to /… after 12000ms`，也没有第二条重复红字 |
| 测速不再误判公网地址 | 设置页进入后自动测速 | 修复前 `https://xuqianhui.tail7a2807.ts.net` 恒为 `超时`；修复后读得到 `2881 ms` / `11175 ms`（同一地址 5G 下 TLS 握手实测 1.7–10.6 s，故按 scheme 给 8 s/20 s 档） |
| 配对成功 + 重启保持 | 输新码配对 → 主页 → force-stop 重启 | `已配对 · V2454A · 763fcbfc`，hub `devices.json lastSeenAt` 更新；重启后仍已配对且连上会话列表 |

截图：`/tmp/pi-hub-ui-r3/v2454a-settings-fixed.png`（地址行 + 编辑入口 + 已配对）、
`/tmp/pi-hub-ui-r3/v2454a-pair-main.png`（配对后已连接）。

根因（上一轮定位，供后续排查）：手机填的是 tailnet IP `100.126.217.90:6768`，而 hub 只监听
`127.0.0.1`（Funnel 模式），该地址无人监听 → 手机侧一律「超时」，hub 日志里连一条 `pair claim` 都没有。
Funnel 入口（`https://xuqianhui.tail7a2807.ts.net`）从手机可达，改地址后配对即成功。

## §6 华为 P40 Pro（ELS-AN00 / MDX5T20730009849，Android 12）v0.11.1 复验

> 自 2026-12-06 起真机回归统一用这台 P40 Pro（vivo V2454A 退出测试；它的地址表里还留着两条
> 永远超时的 tailnet 占位地址，等再次接线时再删）。

前置：`adb -s MDX5T20730009849`，release 同签名安装（旧包 v0.9.0 是另一把钥匙签名 ⇒ 先 `uninstall`
再装，数据清空后重新配对）。hub 是 Funnel 模式（只听回环 + `tailscale funnel`），手机走公网 HTTPS。

| 用例 | 操作 | dump / 证据 |
|---|---|---|
| 首次连接页的端口框 | 全新安装首次进入 | `服务器地址 http://127.0.0.1:6768` + `端口 6768` + `端口（地址里没写就用它）` |
| 用公网地址配对 | 地址填 `https://xuqianhui.tail7a2807.ts.net`，输码配对 | `已配对 · ELS-AN00 · 3fa76b60`；hub `pair claim 3fa76b60…`、`lastSeenAt=2026-12-06T14:38:30Z` 持续刷新 |
| 公网地址能被测通 | 设置页自动测速 | `https://xuqianhui.tail7a2807.ts.net` → `3923 ms` / `4291 ms`（v0.10.1 前恒为「超时」） |
| 端口不影响 https | 端口框 6768 → 9000 | 地址行仍是 `https://xuqianhui.tail7a2807.ts.net`（没有被改成 `:9000`），仍已连接 |
| 新地址套默认端口 | 端口 9000，添加框输 `10.1.2.3` | 预览 `将使用 http://10.1.2.3:9000`（v0.11.1 修的就是这条：v0.11.0 预览少了端口） |
| 服务端发现 Funnel（新特性） | 设置页点「从服务器获取可用地址」 | `手机要连：填 https://xuqianhui.tail7a2807.ts.net（公网 HTTPS 已就绪，不用改监听地址）` —— 这句只能来自 `/v1/reach` 的 `publicEntry` |

诚实说明：启动后第一次 `/v1/sessions` 走公网要 4–10 s，主页在这几秒里仍显示「未连接服务器」，
之后自动变正常；截图为 `/tmp/pi-hub-ui-r3/v2454a-*` 之外的 `p40-*`（本轮未落盘截图，证据是上面的 dump）。

## §7 回答末尾快捷操作行 + 顶栏自动朗读（mobile-r12 F1/F2，2026-12-06 23:0x，P40 Pro）

前置：同签名装上 `app-release.apk`（v0.11.1 + 本轮改动，`assembleRelease` 走 keyring），
`adb -s MDX5T20730009849`。测试时临时在设置页加了一条 `http://127.0.0.1:6768`（`adb reverse tcp:6768`）
并选为生效地址——**验完已删除并把生效地址切回 `https://xuqianhui.tail7a2807.ts.net`**（dump 只剩这一条）。

| 用例 | 操作 | 证据 |
|---|---|---|
| 每轮回答末尾自动挂键 | 打开任一会话（`vivo手机adb已经连接…`） | `uiautomator` 六个 `content-desc` 齐全：`复制/转发/朗读/用量统计/分叉会话/回滚编辑`（`r12-05-session.png`） |
| 本轮用量标识（符号+数字） | 同上，正文下方一行 | `⚡100% · ◫229.0k · ⇢44 tok/s`（悬停在同一条回答末尾，`r12-09-speaking.png`） |
| 复制 | 点 `复制` | Toast `已复制`（`r12-10-copy-toast.png`） |
| 转发 | 点 `转发` | 弹「待分享内容」（本轮的 markdown 摘录）+ 复制/取消/分享（`r12-11-forward.png`） |
| 单次朗读 | 点 `朗读` | 图标变蓝色停止方块 + 行下出现「朗读中 · 长按可停止」（`r12-09-speaking.png`），再点停止 |
| 用量统计 | 点 `用量统计` | 弹「用量统计」：`轮数 / LLM 调用 7 / 245`、`缓存命中 99.6%`、`速率 68.0 tok/s`（`r12-07-usage-dialog.png`） |
| 回滚编辑对话 | 点 `回滚编辑` | 弹「回滚并编辑这一轮」，输入框预填该轮 user 原文 `后续用p40pro测试`（`r12-08-rollback-dialog.png`） |
| 顶栏自动朗读开关 | 点新建会话左边的喇叭 | `content-desc` 由 `自动朗读：关` → `自动朗读：开`，图标染主题色（`r12-12-autoread-on.png`）；再点回关，重装重启后仍为「关」 |
| 不是底栏常驻 | 滚到历史轮次 | 只有**本轮**回答末尾有这行；历史轮次仍走长按菜单（能力集合不变） |

诚实说明：`分叉会话` 键只验了「存在且与长按菜单同一回调」（`vm.forkFromMessage`），没有真点（会在用户会话列表里
新建分支）；要验可照 §8 的办法点一次再删。

## §8 阅读焦点锚定 + 切会话拍底（mobile-r12 F3/F4，2026-12-06 23:2x，P40 Pro）

| 用例 | 操作 | 证据（dump，`uiautomator` 文本+bounds） |
|---|---|---|
| 切会话即最底部（F4-1） | 抽屉里打开任意有内容的会话 | 首屏就是**最后一条回答**：用量行 `⚡100% · ◫17.9k · ⇢20 tok/s` 出现在视口底部（y=1980），不是上一轮留下的位置 |
| 新内容不推动阅读焦点（F3） | 手机发一句会连续调 bash 的话 → 回答流式期间上滑到历史 → 每 2.5s 采一次 dump，连采 8 次（约 20s） | 8 次 dump 里可见文本的 **bounds 逐字相同**（锚点消息 `run ls then pwd then top 5 lines of READ` 恒在 `[172,200][869,280]`… 视口内各条一致），期间内容确实在长：`ctx 1.7%` → `ctx 1.8%`、工具状态 `完成` |
| 用户自己滚时跟随用户（F3 反面） | 手动上滑 | 位置跟着手势走（不被锚点拽回），贴底后恢复「新 token 拽到底」的老行为 |

未测（诚实跳过）：「离开会话再回来是否回到最底部（F4-2）」本轮没跑出干净样本——测试机同时被 pi-auto
在别的 workspace 新建/改名会话，抽屉行位一直在变，两次点到了错行（`搜素`/空会话）。代码路径与 F4-1 同一条
（`LaunchedEffect(st.currentId) → listState.scrollToItem(0)`），纯函数单测 `ReadAnchorTest` 覆盖判据。
复现方法：打开长会话 → 上滑两屏 → `+` 开新对话 → 抽屉里点回原会话 → 首屏应是最后一条回答。

## §9 过程区层级改版（mobile-r12 F5 主选，2026-12-07 10:0x，P40 Pro）

设计依据：`.pi/plans/mobile-r3/PROCESS-UI-AUDIT.md`（researcher 子代理只读审计）。

| 用例 | 操作 | 证据 |
|---|---|---|
| 组外不再有第二个折叠头 | 打开有思考+工具的历史会话 | 「过程 · 思考 + 1 个工具」下面直接是正文，**没有** `◎ 思考过程 N 字` 第二张折叠卡（`r12-23-group-expanded.png` 下半屏） |
| 组体有父子层差 | 点组头展开 | 组头仍是浅底+12dp 圆角；组体**无底色 + 左侧 2dp 竖线**贯穿，缩进 9dp（`r12-23-group-expanded.png`） |
| 思考行降级为组内子行 | 同上 | `思考  86 字 ⌃`：标签 11sp secondary、字数 11sp **outline（更淡）**、正文 13sp/20sp；不是卡片、没有圆角底（`r12-25-long-reasoning.png`） |
| 工具卡是更深一层 | 同上 | 工具行比思考行再缩进 8dp，卡与卡之间一条 0.5 级淡分隔线，右侧 `完成 · 6ms`（同上两张截图） |
| 手势：组头=整组 | 点组头 | 展开/收起整组；`⌃/⌄` 箭头随之翻转 |
| 手势：思考行标签=只这段 / 正文=收起整组 / 底部「收起过程」 | 同上 | 三个入口都在（`uiautomator`：`思考`、`收起过程` 同级可见） |
| 带思考的最终回答：思考进组、正文在外 | 打开 `run ls then pwd…` 会话 | 组内末位是 `思考`（86 字），组外紧接正文「已收工（auto_switch off）…」；正文下方照常是快捷操作行 |

未测（诚实跳过）：>600 字长思考的「默认折 3 行 + 全文」真机样本 —— 手边会话里只有 301/673 字的旧消息
属于别的 workspace、当次抽屉行位不稳没点进去；判据是 `REASONING_COLLAPSE_CHARS = 600` 常量
+ 单测 `reasoningCollapseThresholdIsNamedConstant`，代码路径单一（`ProcessReasoning` 的 `maxLines`）。

## §10 设置页恢复入口 / 默认 cwd `~` 展开 / 抽屉截断提示（2026-12-07 12:2x，P40 Pro）

构建：`build-slot run pi-hub-android:release --jobs 6 -- bash scripts/release-android.sh`（release 签名与设备上
已装 v0.12.0 同一证书 `a40fefb9…`，`adb install -r` 覆盖安装、数据保留）。设置页有 FLAG_SECURE，
`screencap` 输出 0 字节，证据一律用 `uiautomator dump` 文本+bounds。

| 用例 | 操作 | 证据（dump 文本） |
|---|---|---|
| 已隐藏工作区有恢复入口 | 工作区 ⋮ → 隐藏此工作区 → 抽屉底部「服务器设置」进设置页 → 下滚 | dump 出现 `已隐藏的工作区` / `侧边栏隐藏的工作区不会自动回来；要恢复就在这里逐条取消。` / `/home/xuqianhui/gopeed` / `取消隐藏`（`r3-45-hidden-unhide.xml`） |
| 取消隐藏生效 | 点该行 `取消隐藏` | 同一位置再 dump：`已隐藏的工作区`、`取消隐藏`、`gopeed` 全部消失（`r3-46-settings-uiautomator.xml`） |
| 默认 cwd 填 `~` 会被展开 | 设置页「默认工作目录」填 `~` → 保存并连接 → 重进设置页 | 字段值由 `~` 变为 `/home/xuqianhui`（主机 home 实测值；`r3-46-settings-uiautomator.xml` 同批 dump） |
| 抽屉列表截断提示 | 打开抽屉，某工作区会话数超过本组显示上限 | dump 出现 `查看全部 10 个会话 ›`（`r3-47-drawer-truncation.xml`） |

证据文件：`/tmp/pi-hub-ui-r3/r3-4x-*.xml`（设置页受 FLAG_SECURE 保护，无截图）。

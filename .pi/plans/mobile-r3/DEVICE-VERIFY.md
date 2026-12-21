> **设备口径（2026-12-09 起）**：安卓模拟器已全部退役（AVD/system-images/emulator 包已删，`~/bin/avd` 只打退役提示 exit 3）。本文中 `emulator-5554/5556`、`a34/a35/median-ui/pihub-a35` 均为**历史记录**，不可再复现；现行唯一测试设备 = 真机 P40 Pro `MDX5T20730009849`（Android 12 / SDK 31），跨项目先用 `dev-lease`。高版本安卓用例登记在 `android-test-ledger`。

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

真机证据（`<serial>`，release APK `app-release.apk` sha256 `ceb0892f…3a79`，`install -r` Success）：

| 步骤 | 命令 | 结果 |
|---|---|---|
| 抽屉头部出现 ⋮、底部无导出行 | `adb -s <serial> shell input tap 87 255` | `r3-91-drawer.png`（Pi + ⋮ @ `[927,246]-[954,282]`；底部只有「服务器设置」） |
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

真机证据（`<serial>`，debug APK sha256 前 12 位 `638684deeaed`，`install -r` Success）：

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

真机证据（`ELS-AN00` / `<serial>`，debug APK sha256 前 12 位 `f923fb626299`，`install -r` Success）。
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

## §6 华为 P40 Pro（ELS-AN00 / <serial>，Android 12）v0.11.1 复验

> 自 2026-12-06 起真机回归统一用这台 P40 Pro（vivo V2454A 退出测试；它的地址表里还留着两条
> 永远超时的 tailnet 占位地址，等再次接线时再删）。

前置：`adb -s <serial>`，release 同签名安装（旧包 v0.9.0 是另一把钥匙签名 ⇒ 先 `uninstall`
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
`adb -s <serial>`。测试时临时在设置页加了一条 `http://127.0.0.1:6768`（`adb reverse tcp:6768`）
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

## update-settings-r1 真机复验（2026-12-07 14:4x–15:1x，P40 Pro / ELS-AN00）

构建：release APK（与设备上旧版同一证书 ⇒ `adb install -r` 覆盖安装，prefs/配对保留），`versionName 0.14.0` /
`versionCode 17`，sha256 前 12 位 `a35721be5980`（`app/build/outputs/apk/release/app-release.apk`）。
安装读数：`adb -s <serial> shell dumpsys package dev.pi.hub | grep versionName` → `versionName=0.14.0`、
`versionCode=17`。本机 adb server 走 5038（`ADB_SERVER_SOCKET=tcp:127.0.0.1:5038`）。

开发 hub（**不碰 6768 的 systemd 实例**）：`env -u INVOCATION_ID -u SYSTEMD_EXEC_PID PI_HUB_CONFIG_DIR=/tmp/pihub-r1-dev2
PI_HUB_PORT=6799 PI_HUB_HOST=0.0.0.0 PI_HUB_NO_SYSTEMD=1 node bin/pi-hub.mjs serve`；先断言
`GET /v1/admin/status.mode == "reexec"`（`modeReason":"no_systemd_env"`）才做重启，`kill` 只针对记录的 pid
（reexec 后新进程 pid 单独核对 config dir = `/tmp/pihub-r1-dev2` 再 kill）。手机连 `http://192.168.42.97:6799`
（USB 网络共享网段 `rndis0`）。测试完成后 App 已切回用户常用地址 `xuqianhui.tail7a2807.ts.net`、`自动选最快` 恢复开、
`adb reverse tcp:6799` 已移除、开发 hub 已 kill（6768 `/v1/health` 仍 401=存活）。

### 安全窗口矩阵（FLAG_SECURE 口径：只保护含凭据的两页）

| 页 | FLAG_SECURE | 证据（`dumpsys window windows` 的 `fl=` 行 / 截图字节数） |
|---|---|---|
| 设置首页（六类） | 否 | `fl=LAYOUT_IN_SCREEN LAYOUT_INSET_DECOR …`；screencap **181340 B** → `r13-02-settings-home.png` |
| 连接与地址（服务器地址/IP） | **是** | `fl=LAYOUT_IN_SCREEN SECURE LAYOUT_INSET_DECOR …`；screencap **0 B** → 文本证据 `r13-13-address-tips-security-page.xml` / `r13-14-reach-suggestions.xml` |
| 设备与配对（令牌/设备 id） | **是** | `fl=… SECURE …`；screencap **0 B** → 文本证据 `r13-17-pairing-security-page.xml` |
| 显示 / 数据与缓存 / 服务器运维 / 关于与教程 | 否 | 各自截图见下表；运维页 `fl=` 无 `SECURE` |
| 离开设置回聊天页（无残留） | 否 | 回聊天后 `fl=LAYOUT_IN_SCREEN LAYOUT_INSET_DECOR …`（**无 SECURE**）；screencap **133607 B** → `r13-15-chat-restored.png` |

命令（每页都跑一次，读数如上表）：

```bash
adb -s <serial> shell "dumpsys window windows | grep -A6 'dev.pi.hub/dev.pi.hub.MainActivity}' | grep -o 'fl=.*'"
adb -s <serial> exec-out screencap -p | wc -c
```

### 用例 → 证据

| 用例 | 操作 | 证据 |
|---|---|---|
| 更新后一次性提示 | 覆盖安装 0.14.0 后首次启动 | 弹「已更新到 v0.14.0」+ 本机 CHANGELOG 前 3 条 + 「知道了」：`r13-01-update-notice.png`（`lastSeenVersion` 已落盘 ⇒ 再启动不再弹） |
| 设置首页六类 | 抽屉底部「服务器设置」 | 连接与地址 / 设备与配对 / 显示 / 数据与缓存 / 服务器运维 / 关于与教程 + `Pi Hub v0.14.0 (code 17)`：`r13-02-settings-home.png`；分组表在 `Settings.kt:95` |
| 主题三档真正生效 | 显示 → 浅色 / 深色 / 跟随系统 | 浅色：`r13-03-display-light.png`（白底黑字 + 「固定为浅色，不随系统变化」）；深色：`r13-04-display-dark.png`；`AppRoot` 用 `PiTheme(dark = ...)` 读 `Prefs.themeMode`（`Ui.kt:244`） |
| 本版更新内容（离线） | 关于与教程 → 展开「本版更新内容（v0.14.0）」 | 标题「每次更新都能看到改了什么」+ 12 条 bullet（assets/CHANGELOG.md 解析，`Changelog.kt:41`）：`r13-05-about-release-notes.png` |
| 数据与缓存页 | 数据与缓存 | 缓存开关 / 三档清理 / 「已缓存 5 个会话 · 1.4 MB」/ 立即清理：`r13-06-data-cache.png` |
| 服务器运维卡 | 服务器运维 | 版本 v0.13.0 / 运行时长 / 监听 0.0.0.0:6799（所有网卡）/ 重启方式 reexec / live 会话数 / 上次重启 / 中断会话提示 + 「重载后恢复中断会话」开关（默认关）：`r13-07-admin-card.png` |
| 重启二次确认（列出 live 会话） | 点「重启服务端」 | 「会打断这些会话：· 476d5145」「当前不恢复中断会话（只在运维页提示）」：`r13-08-restart-confirm.png` + `r13-08-restart-confirm.xml` |
| 重启进度 / 就绪 | 点「确认重启」后 1 s / 6 s | 「重启中…（第 1 次检查）」`r13-09-restart-progress.png`；「已重启完成（新进程已监听）」+ 运行时长回到 5 秒 `r13-10-restart-ready.png`（轮询判停见 `AdminPoll.kt:29`） |
| 重启实效（startedAt / restartId） | 重启前后各取 `/v1/health` | `health-before.json` → `health-after.json`：`startedAt` `2026-12-07T06:43:51.556Z` → `2026-12-07T06:53:50.406Z`；`restartId` `null` → `dfc15ef1-ee2e-43ae-86ec-60e0ae6fe1ea`（与 `CONFIG_DIR/restart.json` 的 `id` 逐字相同，`state:"ready"`、`resume:false`、`resumed:0`、`skipped:0`） |
| resume=off 不自动 spawn | 同上 | `interrupted.json` 记下 1 条快照（`sessionId` / `sessionFile`），`/v1/admin/status.interrupted[0].resumed=false`；重启后日志里 `spawn pi ` 计数 **0**（`awk '/admin restart/,0' serve.log | grep -c 'spawn pi '` = 0），会话内容仍在磁盘 |
| 检查更新结果行（关于页） | 关于 → 立即检查 | 「最近检查 12-07 15:03」+「已是最新（v0.14.0）」：`r13-11-about-update-result.png` |
| 设置首页就能看到更新结果 | 从关于返回设置首页 | 「关于与教程」行右侧出现「已是最新」（有新版时是「发现新版本 vX」，纯函数 `Update.kt:95`）：`r13-12-settings-home-update-hint.png` |
| 智能推荐连接地址 + 自动填充 | 连接与地址 → 「智能推荐连接地址」 | 服务端监听 0.0.0.0:6799（所有网卡）；候选项逐条给「手机实测可达 · 4 ms / 手机实测不可达 / adb … reverse …」+「复制」「填入」「加入」「加入并切换」；建 `adb reverse tcp:6799` 后 USB 候选 `http://127.0.0.1:6799` 变成「推荐」且**自动填进**「添加地址」输入框（dump 里 EditText text=`http://127.0.0.1:6799`），生效地址仍是 192.168.42.97（当前）——**不静默切换**：`r13-14-reach-suggestions.xml`（安全页，文字证据） |
| 手选地址 = 用户接管 | 点地址表里另一行 | 出现「已关闭自动选最快：手动选的地址会被保留（想恢复就打开这个开关）」；`selectHostAddress` 里落 `autoAddress=false`（`ViewModel.kt:473`，第 481 行） |
| 返回键两级 | 二级页按返回 → 再按返回 | 第一次回设置首页（`Settings.kt:116` 里两个 `BackHandler` 按 `section` 互斥），第二次回聊天页 |
| 设置非安全页可截图（无残留） | 进出设置后回聊天 | `r13-15-chat-restored.png`（133607 B）+ `r13-16-chat-no-secure-flag.png` |

未测/未做（诚实记录）：
- `PI_HUB_ALLOW_SELF_UPDATE=1` 的「更新服务端」成功路径（开发 hub 故意保持默认关闭）：按钮置灰 + 「自更新未开启：…（在电脑上执行 npm i -g pi-hub-server@latest 再重启）」已验（`r13-07-admin-card.png` 底部）。
- 「重载后恢复中断会话」开关**打开**后的 idle 重建（resume=true 的 `/v1/admin/restart` 路径）：本批只验了默认关（保守语义）；开关本身的 `/v1/admin/settings` 往返未在真机点（只读展示 + 置灰按钮已截图为证）。
- systemd 模式重启（会动用户 6768 实例）按纪律不做；reexec 路径已验。

## file-download-r1 真机复验

设备 `<serial>`（ELS-AN00，API 31），独占；adb 走 `ADB_SERVER_SOCKET=tcp:localhost:5038`（默认 5037 上 `adb devices` 失明、`:5038` 才看得到设备，未 kill 任何 adb server）。
构建：`versionName 0.14.1 (code 18)`，APK `sha256 ccf7f2f1406542b8…`（`app-debug.apk` 17817959 B），`lastUpdateTime=2026-12-07 15:54:35`；本次 `:app:assembleDebug` 报 up-to-date（源码未变），即装机件等于工作树。
开发 hub（独立 config，未碰 6768）：`PI_HUB_CONFIG_DIR=/tmp/pihub-r2-dev PI_HUB_PORT=6799 PI_HUB_HOST=0.0.0.0 PI_HUB_NO_SYSTEMD=1 node bin/pi-hub.mjs serve`（pid 470834；`/v1/health` = `{"ok":true,"version":"0.13.0"}`）。
链路：手机 `rndis0 192.168.42.129` → 主机 `enx027644563e50 192.168.42.97:6799`（`ls -l /sdcard/Download/pi-hub/` 的读数来自同一条链路）。**192.168.7.9 从手机不可达**（`ping -c 2 192.168.7.9` 100% loss），故 App 地址填 `http://192.168.42.97:6799`。
鉴权：App「访问令牌（高级 / 回退）」填 `/tmp/pihub-r2-dev/token`；同时把 `~/.config/pi-hub/devices.json` 复制到 `/tmp/pihub-r2-dev/devices.json`，让手机既有设备令牌（`3fa76b60`）在开发 hub 上也验得过——**没有解除用户与 6768 的配对**。

### 用例 → 证据（截图在 `/tmp/pi-hub-ui-r14/`）

| 用例 | 操作 | 证据 |
|---|---|---|
| 聊天里出现文件 chip | 新会话（cwd `/tmp/pi-hub-r14`）让 pi 跑 `ls -l /tmp/pi-hub-r14/notes.md`，toolResult 文本含绝对路径 | 助手正文下的 `notes.md ⤓` chip（`content-desc="下载 notes.md"`）：`r14-01-chat-chip.png`；chip 由 `findFileRefs` 抽（`FileLinks.kt:46`，渲染在 `Ui.kt:2436`） |
| 点 chip → 下载面板 | 点 chip | 「notes.md / `…/pi-hub-r14/notes.md` / 点「保存到下载」把文件存到本机」+ 保存到下载 / 用其他应用打开 / 复制路径 / 关闭：`r14-02-download-sheet.png` |
| 保存成功 + 落盘 | 点「保存到下载」 | 面板文案变「已保存到下载：notes.md」：`r14-03-download-saved.png`；`ls -l /sdcard/Download/pi-hub/` → `-rw-rw---- 88 2026-12-07 16:57 notes.md`（源 `wc -c` = 88 B，MediaStore 走 `FileDownload.kt:97` `saveDownloadToMediaStore`，API 29+ 无存储权限） |
| 文件浏览 Sheet | 抽屉 ⋮ → 文件 | 「会话文件 / 会话目录 / 上传目录」+ 面包屑 `/tmp/pi-hub-r14` + `notes.md 88 B`：`r14-04-file-browser.png`（入口 `Ui.kt:3725`，列表走 `Api.listFiles` / `/v1/files/list`） |
| 进子目录 | 点 `docs` → `sub` | 面包屑 `/tmp/pi-hub-r14/docs` → `/tmp/pi-hub-r14/docs/sub`，「上级」可退，`inner.md 33 B`：`r14-05-browser-subdir.png` |
| 上传目录根 | 切「上传目录」 | 面包屑 `~/…/pi-hub/uploads`，列出 `exports/`（目录在前）+ `神经网络应用-大纲.md 20.9 KB` + 6.1 MB PDF + 两个 note.txt：`r14-06-uploads-root.png`（`root=uploads` 分支，服务端 `/v1/files/list`） |
| 浏览里也能下（子目录文件） | 点 `inner.md` | 面板文案同上 → 保存后「已保存到下载：inner.md」：`r14-07-browser-sheet.png`、`r14-08-browser-saved.png`；`ls -l /sdcard/Download/pi-hub/` → `inner.md 33 B`（源 33 B），两条合计 `total 16` |

命令（可原样重跑）：

```bash
export ADB_SERVER_SOCKET=tcp:localhost:5038
adb -s <serial> shell 'ls -l /sdcard/Download/pi-hub/'
adb -s <serial> shell 'ping -c 2 -W 2 192.168.7.9'
adb -s <serial> shell "screencap -p /sdcard/x.png" && adb -s <serial> pull /sdcard/x.png /tmp/pi-hub-ui-r14/x.png
curl -s -H "authorization: Bearer $(cat /tmp/pihub-r2-dev/token)" 'http://127.0.0.1:6799/v1/files/list?root=uploads'
```

未测 / 诚实记录（不编）：
- **chip 不是从历史会话里点出来的**：历史会话（`文档/智能计算`、`pi-hub-suite`）一往上滚就被「新内容回到底部」重新贴底，正文里的 chip 截不到；改成新开会话（cwd `/tmp/pi-hub-r14`，宿主自建 fixture 文件 `notes.md`/`docs/sub/inner.md`）让 pi 真跑一条 `ls -l`，用**真实 toolResult** 触发 chip。该会话落在 `/tmp/pi-hub-r14`，不属于用户仓库。
- API 26–28 的 SAF 分支（`downloadDestination` 返回 `SAF`）本机 SDK 31 走不到，未真机验；单测 `FileDownloadTest` 钉了 28/29 分界。
- 上传目录里 6.1 MB 的 PDF 只验了「列出来」，没下载（大文件/断点在服务端 lane 的 Range 用例）。
- 面板「用其他应用打开」「复制路径」两项点了无异常但未逐项截图（同一面板，`r14-02` 里三项都在）。
- 侧记（不在本 lane 修）：首连页在「已配对」但令牌框为空时，「连接」按钮点不动（`Ui.kt:462` 的 enabled 条件）；把令牌填进去即可连，未改。

## workspace-search-r1 真机复验（2026-12-07 17:2x–18:0x，ELS-AN00）

设备 `<serial>`（ELS-AN00 / API 31），独占；adb 走 `ADB_SERVER_SOCKET=tcp:localhost:5038`
（默认 5037 上 `adb devices` 失明），未 kill 任何 adb server、未 `pkill`。
装机件：release APK（与设备上旧版同证书 ⇒ `adb install -r` 覆盖，prefs 保留），
`versionName 0.14.2` / `versionCode 19`，`app-release.apk` 11623993 B、sha256 前 12 位 `eafdcea16486`；
读数：`adb -s <serial> shell dumpsys package dev.pi.hub | grep versionName` → `versionName=0.14.2`、`versionCode=19`。
构建：`bash scripts/release-android.sh`（密码走 keyring，`cert SHA256 a40fefb9f10c…`）。

开发 hub（**不碰 6768**）：`PI_HUB_CONFIG_DIR=/tmp/pihub-r3-dev PI_HUB_PORT=6799 PI_HUB_HOST=0.0.0.0
PI_HUB_NO_SYSTEMD=1 timeout -k 30 14400 node bin/pi-hub.mjs serve`（node pid 974747），测完已 kill；
6768 仍 `401`（存活）。链路：手机 `rndis0 192.168.42.129` → 主机 `192.168.42.97:6799`
（`ping -c 2 192.168.42.97` 0% 丢包；`192.168.7.9` 从手机不可达，与 r13/r14 一致）。
服务端汇总读数（`curl -s -H "authorization: Bearer $(cat /tmp/pihub-r3-dev/token)"
http://127.0.0.1:6799/v1/workspaces`）：**`total=53`、`truncated=false`**，按「距 17:23 的天数」分档
= `最近 30 / 7 天 17 / 30 天 6 / 时间未知 0`（与抽屉里两个折叠头的读数逐字相同）。

### 用例 → 证据（截图在 `/tmp/pi-hub-ui-r15/`）

| 用例 | 操作 | 证据 |
|---|---|---|
| 最近工作区常显 | 抽屉滚到顶 | 顶部「工作区」下按最后使用倒序：`lobcorp-remake-rs` / `算法导论` / `pi-plugins`（组内最新会话 刚刚 / 29 分钟前 / 1 分钟前）；底部 `已载入 50 / 共 902 个会话`、状态行绿点 `192.168.42.97:6799`：`r15-01-drawer-recent.png` |
| 7 天 / 30 天折叠头（默认收起） | 抽屉滚到底 | 两行折叠头 `17 个工作区 · 7 天未使用` / `6 个工作区 · 30 天未使用`，均带 `>` 箭头且**下方没有工作区行**；分档函数 `WorkspaceTier.kt:25`，折叠头 `Ui.kt:4035`：`r15-02-dormant-7d-collapsed.png` |
| 7 天档展开 | 点 `17 个工作区 · 7 天未使用` | 箭头变 `∨`，展开出 `hesc`(`/tmp/hesc`)、`hpkg`、`pi-loop-core`、`handoff-test2`、`handoff-test3`、`Bettbox`（都是 9.98–24.3 天未用，全部**没有会话行** ⇒ 只可能来自服务端汇总）：`r15-03-dormant-7d-expanded.png` |
| 30 天档展开 | 点 `6 个工作区 · 30 天未使用` 后上滚 | 展开出 `PiliPlus` / `mprime` / `lobcorp-lcdevkit` / `netease-cloud-music-api` / `melodia` / `netease-cloud-music-gtk`（服务端 30.3 天档的 6 行逐条对上）：`r15-04-dormant-30d.png` |
| 搜索命中工作区（只在工作区名里出现的词） | 抽屉「搜索」→ 输入 `melodia` | 占位符是 `搜索会话 / 工作区…`（`Ui.kt:232`）；静态标签变 `搜索结果`，下面单独一组「工作区」→ 行 `melodia / ~/melodia / 1 个会话 · 最后使用 11/7 09:51`（会话数/最后使用来自 `/v1/workspaces`）；点该行进二级页（`onExpandWorkspace`，`Ui.kt:3967`）：`r15-05-search-workspaces.png` |
| 新建工作区候选含服务端活跃 cwd | 抽屉「新建工作区」→ 输入 `pitest` | 候选行 `pitest`「已用」+ 父目录 `/tmp` + 「补全」；`/tmp/pitest` 只有 1 个 18.2 天前的会话，**不在客户端首屏 50 条里**，抽屉里也只在 7 天档出现 ⇒ 来自 `pathSources` 最前面的 `st.serverWorkspaces`（`Ui.kt:4710`）：`r15-06-new-workspace-candidates.png` |

命令（可原样重跑）：

```bash
export ADB_SERVER_SOCKET=tcp:localhost:5038
adb -s <serial> shell input keyevent KEYCODE_WAKEUP
adb -s <serial> shell input swipe 600 2100 600 500 150      # 无锁屏，上滑即解锁
adb -s <serial> shell am start -n dev.pi.hub/.MainActivity
adb -s <serial> exec-out screencap -p > /tmp/pi-hub-ui-r15/r15-NN-*.png
adb -s <serial> shell uiautomator dump /sdcard/u.xml && adb -s <serial> pull /sdcard/u.xml .
```

收尾状态：`r15-07-restored-address.png`——抽屉底部状态行 **绿点 + `xuqianhui.tail7a2807.ts.net`**，
会话列表是用户 hub 的真实数据（`pi-hub-suite` 组里「刚刚」的会话），即链路已通、配对已恢复。

未测/未做（诚实记录）：
- 对齐开发 hub 期间把设备配到过开发实例（`b3f67865`），收尾已 `解除本机配对`，随后用 6768 的
  `POST /v1/pair/code`（主令牌，仅在主机 loopback）+ 6 位码重新配对到**用户自己的 hub**
  （`~/.config/pi-hub/devices.json` 新增 `66e6f3f1… ELS-AN00`，`revoked=false`）。
  **遗留一处**：`访问令牌（高级 / 回退）` 框在收尾时没能回填（该密码框在 adb 注入下字符队列极慢且不稳定：
  同一串 32 字符分别落到 0/33/40/76 个掩码位），所以 prefs 里的 `token` 仍是开发 hub 的令牌——
  因为设备令牌优先、且已配对，日常使用不受影响；一旦以后「解除配对」，需要把 `~/.config/pi-hub/token`
  粘回该框再「保存令牌与目录」。地址表里也多了一条 `http://127.0.0.1:6768`（配对时 `adb reverse` 用的入口）。
- 手机 → `100.126.217.90`（Tailscale 直连 IP）100% 丢包，但 `https://xuqianhui.tail7a2807.ts.net` 从手机可用
  （`r15-07` 绿点即证）；收尾截图前的十几分钟该域名从手机不通（`未连接服务器`），属链路抖动，不在本 lane 修。
- 未验：搜索时「会话结果 + 工作区组同时出现」的组合图（只截了「只有工作区命中」的 `melodia`）；`DORMANT` 折叠状态的跨进程恢复（`rememberSaveable`，配置变更时保存、退出即丢，按 PLAN §1.4 不落 prefs）只做了代码与单测覆盖，没做旋屏/进程重建实测。
- 老服务端（无 `/v1/workspaces`，404 → 空表）的真机退化没单独截：单测与 `Api.kt:854` 分支覆盖，UI 侧 `serverWorkspaces` 空表时行为与 0.14.1 相同。

## mobile-r13 lane A：附件多选（真机 ELS-AN00 / MDX5T20730009849）

- APK：release 同签名 `app/build/outputs/apk/release/app-release.apk`（v0.14.2，cert SHA256 `a40fefb9…`，
  `install -r` Success，`lastUpdateTime=2026-12-07 18:54:33`）。**注意**：设备上装的是 release 签名包，
  `install -r app-debug.apk` 会 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` ⇒ 真机取证必须走 `scripts/release-android.sh`。
- 前置：测试图两张推到 `/sdcard/Pictures/r13/{a,b}.png` 并触发 media scan。
- 证据链（`/tmp/pi-hub-ui-r3/r13-A-*.png`）：
  1. `r13-A-01-home.png` 首屏；`r13-A-02-picker.png`：点附件→图片，落到 `com.android.documentsui`
     （本机无 GMS photo picker，`PickMultipleVisualMedia` 契约按 fallback 走 `ACTION_OPEN_DOCUMENT typ=image/*`，
     `dumpsys activity` 实测 `Intent { act=android.intent.action.OPEN_DOCUMENT typ=image/* ... }`）。
  2. `r13-A-06-r13.png` 进入 `/sdcard/Pictures/r13`（两张图）。
  3. `r13-A-07-selection.png` 长按进入选择模式：`已选择 1 项` + 顶部「选择」——单选契约不会有这个模式。
  4. `r13-A-08-two-selected.png` 点第二张 → `已选择 2 项`（两张同时打勾）。
  5. `r13-A-09-two-attached.png` 确认回 App：输入区并排出现 `a.png` / `b.png` 两张缩略图，各带 ×。
- 结论：多选在真机（含无 GMS 的 fallback 路径）成立；配额（图片 ≤4、总 ≤5）由 `AttachmentLimitTest` 7 条单测守。
- 收尾：附件已 ×× 清除；`/sdcard/Pictures/r13/` 两张测试图保留给 lane C 复用。

## mobile-r13 lane B：思考行与工具行排版对齐（真机 ELS-AN00 / MDX5T20730009849）

- APK：release 同签名，`sha256 5ad55df4b911…`（cert `a40fefb9…`），`install -r` Success。
- 现场：打开 `~/pi-plugins` 会话「我们现在的自动化有关的插件被拆分成了什么」→ 展开
  `过程 · 思考 + 12 个工具`（历史渲染走的就是同一个 `ProcessReasoning`，不需要新跑一轮）。
- 证据 `/tmp/pi-hub-ui-r3/r13-B-13-final.png`：
  - 思考行：`Psychology` 图标（与工具行 `Build` 图标**同一 x**）+ `思考` 12sp Medium + 右侧 `132 字`（比标签淡一档）+ 折叠箭头；
  - 思考正文与工具输出（`Successfully replaced 2 block(s)…` / `Successfully wrote to…`）**同一文字起点 x**；
  - 折叠箭头在折/展两态都在，底部「收起过程」入口仍在。
- 过程中发现并修掉的一处真机错位（单测/静态门当时没抓住）：第一版正文给 20dp，
  而工具行是「外层行 8dp + 展开内容 20dp = 28dp」⇒ 思考正文比工具输出左移 8dp。
  已改 28dp，并把 gate B6 改成**算绝对起点**（`body_r == row_t + body_t`）而不是「两边都有 20dp」，
  负控（stash 旧代码）实测 B6 会红（`8dp ≠ 28dp`）。
- 副产物（不是本轮改动引起，与 r13 无关，先记录）：本轮真机过程中出现过
  `拉取最新内容失败，先显示本地缓存：timeout` 与发送后卡在「正在连接…」，同一时段 hub 侧仍收到 prompt ⇒
  手机走 tailnet 到 hub 的链路不稳（USB 路径可用 `adb reverse tcp:6768 tcp:6768`）。

## mobile-r13 lane C：已发附件可看 + 双渲染修复（真机 ELS-AN00 / MDX5T20730009849）

- APK：release 同签名 `sha256 79150e01be18…`（cert `a40fefb9…`），`install -r` Success。
- 链路：本次真机走 `http://127.0.0.1:6768`（`adb reverse tcp:6768 tcp:6768`）。同一时段地址表里
  `https://xuqianhui.tail7a2807.ts.net` 探测 **14985 ms（超时）**、`127.0.0.1:6768` **9 ms** ⇒
  App 按健康/测速选路，未手工改用户地址表（地址页只是测速表 + 添加地址）。
- 证据链（`/tmp/pi-hub-ui-r3/r13-C-*.png`）：
  1. `r13-C-18-pre-send.png`：输入区两张图（h.png / g.png）挂上，多选入口（lane A 的契约）复用无障碍。
  2. `r13-C-19-bubble.png`：发送后**只有一条**用户气泡，气泡内两张图缩略图 + 正文；下接 `过程 · 思考`（lane B 版式）与回复 `ok`
     ⇒ #4 双渲染消失（修复前同一条会出现「一条带 `[附件]` 路径链接 + 一条只有 📎 文件名」两条）。
  3. `r13-C-20-fullscreen.png` / `r13-C-22-fullscreen2.png`：点缩略图 → 全屏查看原图（黑底、右上 `×` 关闭，`×` 关得掉）。
  4. `r13-C-23-doc-bubble.png`：文档附件渲染成 chip `r13-doc.txt`（文件图标 + 下载箭头），同样只有一条气泡；
     这一轮的回复还证实服务端真的读到了内容（`已收到文档附件（2 行内容：r13 lane C doc test / line2）`）。
  5. `r13-C-24-doc-sheet.png`：点 chip → 现有文件面板，路径 `~/.pi/uploads/mxd77mz9-bdd0b2-r13-doc.txt`，
     `保存到下载 / 用其他应用打开 / 复制路径` 三项都在 ⇒ #3 的文档侧闭环。
  6. `r13-C-25-reopen.png`：`am force-stop` + 重开 App，从抽屉重进该会话 ⇒ 两张缩略图与 `r13-doc.txt` chip **都还在**
     （附件索引随 `SessionCache` 落盘，按正文键贴回历史）。
- 测试物料（留在设备上，无副作用）：`/sdcard/Pictures/r13/{a,b}.png`、`/sdcard/Download/r13-doc.txt`。
- 已知降级（LANE-C.md 风险节同口径）：相册来源的 `takePersistableUriPermission` 常拿不到，
  进程重启后**缩略图**可能退化成文件名 chip（不崩）；文档恒有 hub 路径，不受影响。

## v0.15.1 真机复验：字号档位 / 抽屉底栏 / 运维卡（2026-12-08，ELS-AN00 MDX5T20730009849）

用户三条反馈 → 三条改动（APK = 本仓 HEAD debug `versionCode 22 / 0.15.1`，`install -r` Success）：

### 1 字号调节「无法使用」（显示 → 字号）

- 改前（用户截图 + 本机 v0.15.0 同版）：`FontScaleSection` 的档位 chips 包在 `if (fontScale != "follow")` 里，
  而默认 `fontScale=follow` ⇒ 整页只有一个 switch，**没有任何可点的字号档位**。
- 改后：5 档 chips 常驻；点档位即 `setFontScale(mode)`（落到手动档、自动关掉「跟随系统」），跟随态有说明行。
- 真机 `uiautomator dump`（`/tmp/pi-hub-ui-r4/r4-03.xml`，`r4-03-display-font.png`）：
  `小 [123,897][168,964]` / `标准 [306,897]` / `大 [532,897]` / `特大 [715,897]` / `特大+ [938,897]` 同一 `bounds.top`；
  `跟随系统` switch 在 chips 下方，文案 `当前跟着手机系统的字号缩放；选上面任一档位即改为 App 内固定字号。`
- 缩放真的生效：同一页点「特大+」后 `字号` 文本高 **70px → 119px**，说明行高 `100 → 246`（`31.xml` vs `32.xml`）。

### 2 抽屉底部「服务器设置」行悬空 / 列表高度不够

- 根因：v0.15.0 在抽屉 Column 上写死 `padding(bottom = 48.dp)`（为绕开 EMUI 的无障碍边界），
  导航条 inset 正常报数的机器上 = 底栏悬空 48dp + 列表白少 48dp。
- 改后：`Modifier.bottomNavInset()` —— `navigationBarsPadding()`（一次）+ **仅当 `navigationBars` inset 报 0** 时补 48dp。
  本机实测所有 inset 均为 0（`nav/system/systemGestures/mandatorySystemGestures/tappable/caption` 全 0，
  即「窗口铺到屏幕底、inset 不报数」的手势导航机型），走 48dp 兜底。
- 真机 dump（`r4-01.xml`）：footer 可点行 `[0,2309][1034,2481]`（高 172px≈52dp，落在无障碍窗口 2486 内），
  v0.15.0 同一元素是 `[0,0][0,0]`（被裁 / 点不到）；`已载入 50 / 共 1188 个会话` 行从 `2327` 上移到 `2163`（=48dp）。
  点该行 → 进「设置」页（`r4-02-settings-from-footer.png`）。截图 `r4-01-drawer.png`。

### 3 无法控制服务端更新（运维卡显示「自更新未开启」）

- 根因：本机 hub 的 unit 没有 `PI_HUB_ALLOW_SELF_UPDATE=1` ⇒ `GET /v1/admin/status.canUpdate=false`；
  且这台机器是 **git 检出 + systemd 直跑**，默认的 `npm i -g pi-hub-server@latest` 装了也不会被 unit 用到。
- 服务端：`PI_HUB_UPDATE_CMD` 覆盖自更新命令（v0.16.2），本机 drop-in
  `~/.config/systemd/user/pi-hub.service.d/20-self-update.conf`：
  `PI_HUB_ALLOW_SELF_UPDATE=1` + `PI_HUB_UPDATE_CMD=git -C /home/xuqianhui/pi-hub-suite/pi-hub pull --ff-only`。
- 隔离实例验证（同 token、独立 `CONFIG_DIR`，端口 6798，不影响线上 hub）：
  `GET /v1/admin/status` → `canUpdate=true`、`updateMethod="git -C … pull --ff-only"`；
  `POST /v1/admin/update` → `202 {updateId}`，`update.log` = `已经是最新的。`，`update.json.state=ok`。
- App 侧（`r4-04-admin-update-enabled.png` / `40.xml`，App 临时指向该隔离实例，验完已把 `baseUrl` 还原）：
  运维卡出现 `更新方式 | git -C … pull --ff-only`，`更新服务端` 按钮可点，无「自更新未开启」提示。
- 线上 hub（PID 2747558）仍是旧进程（没有那两个 env）：**重启一次 hub 后** 手机端才会显示 `canUpdate=true`。

## v0.15.2 真机复验：地址编辑不再被右边界截断（2026-12-08，ELS-AN00 MDX5T20730009849）

用户反馈：「编辑服务器地址时，网址在右边界无法滚动」。本段在华为上的 dump 用的是**改完代码后的 debug 构建**
（当时 `versionCode 22 / 0.15.1`，版本号尚未 bump —— 布局代码与 0.15.2 完全一致）；0.15.2 的
**签名 release APK 另外在 Android 15 模拟器上复验了一遍**（见下一节）。

根因（两件事叠在一起）：

1. 编辑行复用 `PiFieldRow(trailing = 保存/取消)`：两个按钮吃掉右侧 ~120dp，单行输入框只剩一半宽；
2. 单行 Compose `TextField` 的横向滚动只跟着光标走（手指横拖是选区，不是滚动），
   所以地址的 `host:port` 尾巴既看不到也「滚不动」——`uiautomator` 里该节点 `scrollable="false"`。

改法：编辑/添加地址一律「整行宽 + 最多折 3 行 + 按钮另起一行右对齐」；`PiTextField`/`PiFieldRow` 加 `maxLines`。

真机 dump 证据（`/tmp/pi-hub-ui-r4/6{0..5}.xml`）：

| 状态 | 节点 bounds | 结论 |
|---|---|---|
| 改前（编辑 `http://192.168.42.97:6768`，v0.15.1） | 编辑框文本 `[66,700][723,886]`，`保存 [802,760]` `取消 [994,760]` 同行 | 输入框只有 657px 宽（整行 1068px） |
| 改后（同一地址） | 文本 `[66,700][1134,886]`，`取消 [775,945]` `保存 [994,945]` 另起一行 | 整行宽、地址完整可见 |
| 改后（50 字符：`http://192.168.42.97:6768:6768/abcdef…xyz`） | 文本 `[66,700][1134,940]`（3 行，240px） | 折行后整串可见，不需要横向滚动 |
| 改后（添加框，61 字符 `https://xuqianhui.tail7a2807.ts.net:8443/pi-hub-long-tail-check`） | 文本 `[66,927][1134,1167]`（3 行），`添加 [994,1226]` 另起一行 | 同样的口径 |

注：`连接与地址` 页是 FLAG_SECURE（含地址/令牌），本机 `screencap` 直接 rc=1、0 字节 ⇒ 这一屏只能拿
`uiautomator dump` 当证据（a11y 数据不受 secure 影响），不再为了截图去关安全窗口。

## Android 15 复验（签名 release APK v0.15.2 / versionCode 23，2026-12-08）

为什么加这一屏：华为 ELS-AN00 的窗口**所有 inset 都报 0**（`nav/system/systemGestures/mandatorySystemGestures/
tappable/caption` 全 0），`bottomNavInset()` 只会走「48dp 兜底」那一支；而用户反馈的「底栏悬空」发生在
**inset 正常报数**的机器上（手机是 1080×2400 / 3.0x），那一支必须单独验。

设备：新建专用 AVD `pihub-a35`（Android 15 / sdk 35 / 1080×2400 / 420dpi / 手势导航，`-no-window` 无头），
`adb -s emulator-5556`；链路 = `adb -s emulator-5556 reverse tcp:6768 tcp:6768` + App 里地址 `http://127.0.0.1:6768`
（首连页直接连上，之后 `GET /v1/sessions` 200 正常轮询）。
装的是 GitHub Release 的签名包：`pi-hub-android-v0.15.2-release.apk`（aria2c 下，11 659 069 B）。

| 检查 | 实测（`uiautomator dump` / 截图） | 结论 |
|---|---|---|
| 抽屉 footer 贴底 | 内容区 `[0,128][1080,2337]`（导航条 inset 63px=24dp），footer 可点行 `[0,2169][819,2337]` | **底边正好压在 inset 上沿，没有多出来的 48dp**（`e15b-20-drawer.png`） |
| 字号档位常驻 | 显示页：`小/标准/大/特大/特大+` 5 个 chip 全在，`跟随系统` 开关在下方，提示文案「App 内固定字号…」 | 点「特大+」后整页字号变化（`e15b-30-display.png`） |
| 地址编辑整行宽+折行 | 编辑框文本 `[53,411][1027,575]`（整行 974px），`取消 [706,610]` `保存 [893,610]` 另起一行；追加 30 字符后 `[53,411][1027,735]`（3 行） | 整串可见，不需要横向滚动（`e15b-23.xml` / `e15b-24.xml`） |
| 首连页字号段 | 首连页同样出现 5 档 chips + 跟随开关（`FontScaleSection` 复用） | 一致（`e15b-02.xml`） |

踩坑记录（写给下一次）：`emulator-5554` 是 **Median 项目**的 AVD（`median-ui`，09:05 起，另一个会话在用），
按「同一 AVD 不可并发」的约定已把误装的 `dev.pi.hub` 从那里卸掉、改用自己的 `pihub-a35`（5556 端口）。

## mobile-r14（用户 9 条反馈的安卓 7 条：#1 #2 #4 #5 #6 #7 #9，2026-12-08）

设备 `MDX5T20730009849`（ELS-AN00，独占；所有 adb 都带 `-s`），APK =
`pi-hub-android/app/build/outputs/apk/debug/app-debug.apk`
交付构建 sha256 `c4a33365f70a5a2d706cd7a8082a686f3f77e16e41aa7d262c0c27a5850f278b`（18 952 240 B，
`versionName 0.15.2` debug 包，已安装并复验抽屉/截断提示 ×/会话列表）；
**L0 注（2026-12-09）**：#9 收口后重打包的是 `3738dbd4…`（18 951 625 B），正式包一律以 CI release 资产为准，本节 sha 仅作当时取证。
下面这些截图取自功能等价的上一构建 `230dfd62…54`（18 952 482 B，唯一差异是删掉了一个不再被调用的
`AppViewModel.exportCurrent()`，与本文任何一条验收无关）。hub `192.168.42.97:6768`（本机 pi-hub 工作树）。
截图目录 `/tmp/pi-hub-ui-r14/`（`r14-NN-*.png`）。测量一律 `adb -s MDX5T20730009849 shell uiautomator dump`
取节点 `bounds`/文案，不用肉眼估。

### 1 进会话贴底（切 3 个会话）

| 操作 | 读数 | 结论 |
|---|---|---|
| 抽屉 → `y700-elden` / 最近那条会话 | 屏内最后一块 = 最后一条回答 + 用量行 `缓存命中 100.0% · 本轮上下文 185.5k · 速率 25.5 tok/s` + 6 键操作行，下面直接是输入栏（`r14-06-session-a-bottom.png`） | 停在底部最新一轮，不是上一个会话的旧 index |
| 抽屉 → `lobcorp-remake-rs` / 44 分钟前那条 | 最后一条回答 + `缓存命中 100.0% · 本轮上下文 164.7k/1.00M · 速率 38 tok/s`（`r14-21-session-b-bottom.png`） | 同一结论，且这是**另一个工作区**，说明 listState 被正确归位 |
| 新对话（`~/pi-hub-suite`，「在此工作区新对话」）→ 一轮工具调用结束 | 回答 + `缓存命中 98.8% · 本轮上下文 15.1k/1.00M · 速率 41.9 tok/s` 贴底（`r14-17-usage-chips.png`） | 会话进入 + 首帧内容落地后贴底（`snappedFor` token 按 `id|cache/live` 两段置位） |

代码口径：`LaunchedEffect(st.currentId, reversed.size)` 里 `withFrameNanos {}` 等两帧再 `scrollToItem(0)`；
锚定循环 `LaunchedEffect(listState)` 用 `currentIdRef` 比对出「会话刚切换」⇒ `anchorAction(..., sessionChanged=true)`
返回 `Rebase(null)` 丢弃旧锚点，`pagingAnchor` 也随 `st.currentId` 清空。

### 2 折叠过程后不抖动

| 操作 | 读数 | 结论 |
|---|---|---|
| 展开态组头 | `过程 · 思考 + 1 个工具`（`r14-07-process-expanded.png`） | 展开态跟真实内容走 |
| 点组头折叠 | 组头文案变 `过程 · 已折叠`，`content-desc="展开过程"`（`r14-08-process-collapsed.png` / `r14-18-process-collapsed-stable.png`） | **折叠态是固定文案**（旧版这里会显示「过程 · 思考 + N 个工具」/「运行 bash…」，每来一个工具就变） |
| 折叠后发一轮「两次 bash（各 sleep 25s）」 | t+1s 与 t+13s 两次 dump：`过程 · 已折叠 [..,1202]`、上一条回答 `Two sequential bash calls… [600,406]`、用量行 `[564,554]` **逐项不变**（`r14-19-collapsed-tool1.png` → `r14-20-collapsed-tool2-still.png`） | 新工具调用在飞时折叠组高度/文案不动，阅读位置不跳 |

纯函数证据（真红）：`DisplayKeyTest` 7 条 —— 把 `resolveAnchorIndex` 换回「只比展示项 key」会红 3 条，
把 `processHeaderLabel` 换回「折叠态也跟工具数走」会红 2 条（读数是 A-REPORT 的坏样本表）。

### 4 工作区删除

| 步骤 | 读数 | 结论 |
|---|---|---|
| 工作区 ⋮ | 菜单最后一项 `删除工作区 [703,1843]`（`r14-14-workspace-menu-delete.png`） | 入口在一级菜单里 |
| 点「删除工作区」（真实工作区 `~/y700-elden`，5 个会话） | 对话框标题 `删除工作区`，正文 `会删除该工作区的 5 个会话（不可恢复），不会删除磁盘上的目录/文件。`，按钮 `取消 [735,1583]` / `删除 [954,1583]`（`r14-15-workspace-delete-confirm.png`） | 会话数按 canonical path 现算；文案写明不删磁盘 ⇒ 点**取消**（不毁用户数据） |
| 造一个空工作区 `/tmp/pi-r14-del-test`（`新建工作区`，宿主 `mkdir` 同目录）后删除 | 对话框 `会删除该工作区的 0 个会话…`；确认后抽屉里该行消失，App 顶部横幅 `⚠ 已删除 0 个会话（磁盘目录/文件未动）`（`r14-16-workspace-deleted.png`） | 真跑了一遍删除链路（会话删除 + 四个 prefs 来源清理 + 列表强制刷新）；`ls -d /tmp/pi-r14-del-test` 仍存在 ⇒ **磁盘未动** |
| 删完后当前 cwd | 删的是 activeCwd 时回退顺序 = 默认 cwd → 剩下最新工作区 → 空。第一次实测退了「空」导致「还没有工作目录」横幅，已补兜底（`prefs.cwd.ifBlank { 最新工作区 }`） | 修完复验：删除后不再留死状态 |

### 5 截断提示可关闭

| 状态 | 读数 | 结论 |
|---|---|---|
| 抽屉底部提示 | `已载入 50 / 共 1205 个会话 · 点此加载全部` + 右侧 `关闭提示 [961,2243]`（`r14-03-truncation-hint-before.png`） | 截断提示带 × |
| 点 × | 该行整行消失，`uiautomator` 里 `text="已载入…"` 计数 0（`r14-04-truncation-hint-closed.png`） | 本次提示可关；`rememberSaveable(st.sessionsTotal, st.sessions.size)` 让数字一变就重新出现 |

### 6 抽屉 ⋮ 只留「文件」+ 文件「上级」回根

| 检查 | 读数 | 结论 |
|---|---|---|
| 抽屉标题行 ⋮ | 下拉只有一项 `文件 [827,412]`（`r14-02-overflow-menu.png`） | 自动朗读（顶栏 `自动朗读：关 [949,241]`）与「导出并分享当前会话」（会话长按菜单 `导出会话（HTML）`）不再重复出现在 ⋮ |
| 文件面板根 | `会话目录 / 上传目录`，路径 `~/y700-elden`，条目 `out backup reports scripts wt logs archive versions`（`r14-09-files-root.png`） | 打开正常 |
| 进一级子目录 `backup` | 路径 `~/y700-elden/backup`，`上级 [297,971] enabled=true`（`r14-10-files-subdir-up-enabled.png`） | **这就是原来点不动的那个位置**：服务端给 `parent:""`，修前被 `optStringOrNull` 吞成 null ⇒ 灰；修后 `isNull("parent")` 才当 null |
| 点「上级」 | 回到 `~/y700-elden`，条目重新是根层（`r14-11-files-up-back-to-root.png`） | 空串当合法值 ⇒ 一级子目录能回根 |

### 7 每轮用量口径

| 会话 | 实测文案 | 结论 |
|---|---|---|
| 窗口已知（`ctx 1.5%` 那条） | `缓存命中 98.8% · 本轮上下文 15.1k/1.00M · 速率 41.9 tok/s`（`r14-17-usage-chips.png`） | 1 位小数、`prompt/window`、无图标，与网页 `turnUsageText` 同字段名/小数位 |
| 窗口未知（服务端 stats 没给 window） | `缓存命中 100.0% · 本轮上下文 185.5k · 速率 25.5 tok/s`（`r14-06-session-a-bottom.png`） | 只给已用值（口径要求「窗口未知时只 10.0k」） |
| 老旧会话（没有 usage） | 整段不出现 | 缺数据不显示 |

### 9 搜索去重 / 命中折叠 / 回顶部

| 检查 | 读数 | 结论 |
|---|---|---|
| 搜索框 placeholder | `搜索工作区/会话…`（与网页一致） | 文案已统一 |
| 查询 `y700` | `工作区` 段置顶：`y700-elden ~/y700-elden 253 个会话 · 最后使用 1 分钟前 · 运行中`、`y700-elden /…/xuqianhui1001/y700-elden 8 个会话`（**两个不同 home 的真实不同路径，不是重复**）；下面同名工作区的会话组只剩一行 `y700-elden ~/y700-elden 5 个会话 › + ⋮`（`r14-12-search-hit-collapsed.png`） | 命中工作区置顶且**会话组默认折起**，组头带「N 个会话」 |
| 点组头箭头 | 展开出该组会话（`r14-13-search-group-expanded.png`），再点收起 | 展开状态只在本次搜索态内 |
| 查询 `pi-hub-suite` | `工作区` 段**只有一行** `~/pi-hub-suite 47 个会话 · 最后使用 17 分钟前`，没有 `~/pi-hub-suite` + `/home/…/pi-hub-suite` 两行重复 | canonical（`~` 展开）后 `distinct` 生效 |
| 输入查询 | 列表回到第 0 项（`LaunchedEffect(searchQuery)` + `withFrameNanos` 后 `scrollToItem(0)`） | 换查询就回顶 |

### 收尾

- 设备状态复原：`svc power stayon false`、`settings put system screen_off_timeout 60000`（本轮为取证临时改过）——
  已复原；最终交付构建复验截图 `r14-23-final-build-drawer.png`（抽屉 + `已载入 50 / 共 1206 个会话 · 点此加载全部` + `关闭提示`）。
- 本轮在 `~/pi-hub-suite` 会话里留下一条验证用对话（`Run bash wice: date, whoami, uptime…` 及其后续两轮工具调用），
  未删除：它本身是 #2/#7 的取证素材。

## 2026-12-10 v0.17.9 D1/D2 复验

> 设备 vivo `10AF5J0FHQ0039G`（V2454A / Android 17 / SDK 37），租约 `pi-hub-android:lineage-d2`
> （先释放上一轮 pid 3524228 的残留租约再 take，60m，用完已释放）。**未碰 MDX5T20730009849**。
> 复验的是 `r6-compat/DEVICE-VERIFY-vivo.md` §3 的 D1（同排双徽标被裁到屏外）与 D2（面包屑三段全截成 `# M…`）；
> 截图/dump 都在本 plan 目录（`r2-*`）。

### 1. 安装

| 步骤 | 读数 | 结论 |
|---|---|---|
| 本地 APK `/tmp/pi-hub-apk/apk-0.17.9.apk` | `install -r` → `INSTALL_PARSE_FAILED_NO_CERTIFICATES: Failed to collect certificates … SHA-256 digest of contents did not verify`；`sha256sum` = `17f1696c…aacfa`，与 Release 资产 digest `a7f16880…947e72` **不一致**（同尺寸 11747889 B ⇒ 上一轮下载内容损坏，不是签名不兼容） | 不卸载、不改 App 数据，改从发布页重取 |
| `gh release download v0.17.9 --pattern pi-hub-android-v0.17.9-release.apk` → `/tmp/pi-hub-apk/apk-0.17.9-re.apk` | `sha256sum` = `a7f16880a44304f6eb32be4b284e225da5e0a0939185dda326747aadc2947e72`（= Release digest） | 资产与发布页一致 |
| `adb -s 10AF5J0FHQ0039G install -r apk-0.17.9-re.apk` | `Performing Streamed Install` / `Success` | 同签名覆盖安装成功，token/配对照旧（未重配对） |
| `dumpsys package dev.pi.hub` | `versionName=0.17.9`、`versionCode=34`、`lastUpdateTime=2026-12-10 15:29:30` | 旧版是 0.17.8 / 33 |
| `wm size` | `Physical size: 1440x3168` | D1 的「屏幕宽」判据取 **1440** |

首启弹「已更新到 v0.17.9」更新说明（文案里直接写了 D1/D2 的修法），点「知道了」进入主界面。

### 2. 连接

- App 里保存的服务器地址仍是上一轮取证用的 `127.0.0.1:6796`，**没有改 App 配置**：
  `adb reverse tcp:6796 tcp:6768` 把该端口接到生产 hub（`/v1/health` → `version 0.25.2`，`/v1/workspaces` 里 Median 17 个会话）。
- 同时加 `adb reverse tcp:6768 tcp:6768` 作备用。重启 App 后首屏不再显示「未连接服务器」，
  抽屉底部 `● 服务器设置 127.0.0.1:6796` 为绿点（`r2-01-drawer.png`）。
- 取证结束已 `reverse --remove` 两条，设备恢复原状。

### 3. D1 — 同排双徽标不再被裁到屏外

入口：抽屉 → 搜索 `Median` → 工作区 `~/Median`（17 个会话）。**注**：搜索态下「运行中」的工作区行没有展开箭头
（点行直接进工作区会话页），所以明细取在工作区会话页；它和抽屉行用同一个行组件。
`uiautomator dump` 全文见 `r2-02-d1-dump.xml`，截图 `r2-02-d1-chips.png`。

| 行 | chip 文本（dump `text`） | bounds | 右边界 vs 屏宽 1440 |
|---|---|---|---|
| 父会话 | `⑂ 派生出 # Median 浏览器 r6 收尾：重派批 3（M3 文案外置 / W4 英文…` | `[125,643][1344,833]` | 1344 < 1440 ✅ |
| 子会话 | `⑂ 派生自（TUI） # Median 浏览器 r6 收尾：重派批 3（M3 文案外置 / W4 英文…` | `[125,1134][1344,1299]` | 1344 < 1440 ✅ |
| 同一子会话 | `⑂ 派生出 # Median 浏览器 r6 收尾：重派批 3（M3 文案外置 / W4 英文…` | `[125,1299][1344,1530]` | 1344 < 1440 ✅（**换行到第二行**） |
| 下一对 | `⑂ 派生自（TUI） …` / `⑂ 派生出 …` | `[125,1831][1344,1996]` / `[125,1996][1344,2227]` | 1344 < 1440 ✅ |
| 再下一对 | `⑂ 派生自（TUI） …` / `⑂ 派生出 …` | `[125,2528][1344,2693]` / `[125,2693][1344,2924]` | 1344 < 1440 ✅ |

- 旧缺陷读数（`r6-compat/DEVICE-VERIFY-vivo.md` D1）：第二个 chip `[1229,913][1440,1144]`，右边界 = 1440（贴屏边被裁）。
- 新读数：所有 chip 右边界统一 1344（= 1440 − 24dp 边距 − 内边距），且「派生自/派生出」不再同排挤在一行，
  改为**一徽标一行**；截图里两个 chip 的文字都能看到尾部（`r2-02-d1-chips.png`）。
- 反假绿口径：上表是 dump 里的**完整 bounds**，且同一条目下两 chip 的 `y` 区间不重叠（1134–1299 / 1299–1530）。

### 4. D2 — 面包屑三段可区分

入口：抽屉 → 搜索 `memfd` → 展开 `~/P40pro` 组 → 打开子会话 `# P40pro 非持久 root 第三轮：exec 绕 MAC（memfd/f…`
（该会话 `lineage.depth=2`，父链正好三段：`我们本地的。有关非持久化root…` → `# P40pro 非持久 root：P7′ 已实证成立（uid0+41caps，…` → 当前）。
`uiautomator dump` 全文见 `r2-03-d2-dump.xml`，截图 `r2-03-d2-breadcrumb.png`。

| 段 | 顶栏 `text`（`compactBreadcrumbLabels` 结果） | bounds |
|---|---|---|
| 祖先 | `…评估的地方。暂时…` | `[232,277][462,508]` |
| 父 | `…+41caps，…` | `[489,277][720,508]` |
| 当前 | `…（memfd/f…` | `[764,356][961,429]` |

- 三段 `text` 互不相同（旧缺陷是三段都为 `# M…`，前缀相同 ⇒ 无法区分）。截图里三段渲染为 `…评… › …+… › …（…`，
  人眼也能看出三个尾部不同（Compose 在 1/3 宽内又做了一次省略，但保留的仍是各自的尾部）。
- 另在 Median 的 fork 链上复核：该批 fork 的标题截到 40 字后**逐字相同**（`# Median 浏览器 r6 收尾：重派批 3（M3 文案外置 / W4 英文…`），
  所以父/当前两段必然同文案 —— 这是标题本身相同，不是裁剪退化；`LineageTest` 第 13 条的阴性对照也按「不同标题」界定。
  可区分的三段取证以上面 P40pro 链为准。

### 5. 产物与收尾

- 截图：`mobile-r3/r2-01-drawer.png`（抽屉 + 绿点）、`r2-02-d1-chips.png`（Median 双 chip 分行）、`r2-03-d2-breadcrumb.png`（三段面包屑）。
  dump：`mobile-r3/r2-02-d1-dump.xml`、`r2-03-d2-dump.xml`；原始文件在 `/tmp/pi-hub-ui-lineage-r2/`。
- 复原：`reverse --remove tcp:6768/tcp:6796`；输入法还原 `com.sohu.inputmethod.sogou/.SogouIME`
  （取证时临时切到 KDE Connect IME 才能 `input text` 输入 ASCII 查询词）；删 `/sdcard/u.xml`。
- 租约 `dev-lease release pi-hub-android:lineage-d2 --serial 10AF5J0FHQ0039G`，`dev-lease status` 复查该机无 holder。

---

## R11 — 运行中发送方式（插队 steer / 排队 followUp）真机

- 设备：`MDX5T20730009849`（ELS-AN00，无锁屏密码，`KEYCODE_WAKEUP` + 上滑即可）；租约 `pi-hub-suite:r11-verify`。
- APK：`app-debug.apk`（09:53 构建）`sha256=8828dbbe65743ee4c833efe1f658a78dacb84f177c816c3ff756994702fa4550`，
  `versionCode=34 / versionName=0.17.9`（装前是 30 / 0.17.5，`dumpsys package dev.pi.hub` 复核）。
- 已配对：`shared_prefs/pi-hub.xml` 里 `deviceToken` 有值、`baseUrl=http://192.168.42.97:6768`、`deviceName=ELS-AN00` ⇒ 直接 UI 测，未降级 curl。
- 截图（`/tmp/pi-hub-ui-r11/`）：`r11-01` 启动（更新说明弹窗）、`r11-02` 默认「⇥ 插队」、`r11-09` 插队横幅、`r11-13` 切回插队、
  `r11-14` 切「⏳ 排队」、`r11-17` 排队横幅、`r11-19` 复原默认、`r11-21` BANANA 答复。dump：`r11-02.xml`、`r11-13-mode-steer.xml`、`r11-14-mode-queue.xml`。

### 1. 控件存在（uiautomator）

| 状态 | `content-desc` | bounds（键盘收起 / 展开） | 内层 `text` bounds |
|---|---|---|---|
| 默认 | `运行中发送方式：插队` | `[811,2454][1001,2486]` / `[811,1543][1001,1663]` | `text="⇥ 插队"` `[838,2474][974,2486]` |
| 切换后 | `运行中发送方式：排队` | — / `[801,1543][1001,1663]` | `text="⏳ 排队"` `[828,1563][974,1643]` |

（点击区域由 Compose 上层接管，dump 里该 View 节点 `clickable=false`；点 bounds 区域实测能切换，见 `r11-13`/`r11-14`。）

### 2. 插队 vs 排队语义（同一会话、同一长回合对照）

- 会话 `r11-steer-v`（cwd `/tmp/r11-boot-probe`，模型 ustc-dsf），首轮 `sleep 15 + date` ×3，总时长约 55s。
- **插队（默认）**：运行中（`status=thinking`）10:02:20.300 发 `Steer probe: the single word is BANANA.`；
  SSE `user_message` **10:02:21.487** 就到，assistant **10:02:24** 已回 `Recorded: **BANANA**.`，而同一 run 到 10:02:52 才 `idle`
  ⇒ 消息进的是**本轮**的后续 turn，不是 settled 之后。UI 横幅 `已插队，本轮立即生效`（`r11-09`）。
- **排队**：切 `⏳ 排队` 后，10:05:31.284 发 `Queue probe: the single word is CHERRY.`；`user_message` 直到 **10:05:38.628**
  才出现，紧跟在 10:05:38.618 的 run 末尾 `turn_end` 之后（status 已 idle）⇒ 确实等这一轮说完。UI 横幅 `已排队，等这一轮说完再发`（`r11-17`）。
- 复原：chip 切回 `⇥ 插队`（`r11-19`），`Settings.streamingSendMode` 落盘默认 `steer`。

### 3. 收尾

- 关掉 B-2 会话与 B-1 probe 会话（`DELETE /v1/sessions/:id` / `?delete=1`）；App 先切「开启新对话」，否则打开着的会话会被自动 resume。
  `rm -rf /tmp/r11-boot-probe` 已做；`dev-lease release pi-hub-suite:r11-verify`。
- 遗留：App 对「当前打开」的会话会 keep-live，清理顺序有讲究；另外 boot-brief 真注入要求项目目录有 `.pi/boot/INBOX.md` 或 `pointers`。

## ui-r18 真机复验（华为 ELS-AN00 / MDX5T20730009849，2026-12-12 22:00–22:05）

**实装**：CI signed release `pi-hub-android-v0.27.1-release.apk`（11,859,701 B，sha256 `2dda37be…15b75`）
`adb -s MDX5T20730009849 install -r` ⇒ `versionName=0.27.1 versionCode=51`（同签名覆盖，配对/token/缓存保留）。

| # | 项 | 读数 | 帧 |
|---|---|---|---|
| R18-1 | ＋ 回到输入框行内右侧、不再占独立一行 | 底部只剩一行：闪电（模式键）/ 文本域 / ＋ 圆键 / 发送；＋ 与发送同尺寸、不压文本 | `/tmp/pi-hub-ui-r3/r18-01-home.png` |
| R18-2 | 面板悬浮（不推高、不挤文字） | 点 ＋ 后面板**覆盖**在消息区上方展开（图片/文件/用量/排队/推理强度/模型/插件），输入栏几何不变；＋ 变 ✕ | `/tmp/pi-hub-ui-r3/r18-02-plus-panel.png` |
| R18-3 | 抽屉底部服务器行已删 + 工作区排序键 | 底部直接是会话列表（没有 48dp 服务器行）；「工作区」行右侧 = `客户端交互 ⇅`；抽屉头 ⋮ 在位 | `/tmp/pi-hub-ui-r3/r18-03-drawer.png` |
| R18-4 | ⋮ = 服务器设置 / 服务器状态 | 菜单两项：「服务器设置」（绿点 + `192.168.42.97:6795`）、「服务器状态」；无「文件」 | `/tmp/pi-hub-ui-r3/r18-04-drawer-menu.png` + `r18-04-drawer-menu.xml`（dump 里两条文本在案） |
| R18-5 | 排序三档切换（点击行为） | **未取证**：真机侧点击排序键后系统焦点被 Settings 抢走（`mCurrentFocus=com.android.settings/…`、uiautomator dump 也是 Settings，而 screencap 仍显示 App —— 当时手机很可能正被人工操作/App 在后台），无法稳定复现点击；改由 `WorkspaceSortTest`（13 条）+ `check-ui.sh #71` + 网页真浏览器 `check-web-sort.mjs`（W1–W5，点三档顺序/持久化/换序）覆盖。**待用户空闲时补一次真机点击** | — |

结论：R18-1…R18-4 真机 PASS；R18-5 诚实登记为未取证（不写 PASS）。App 崩溃日志 0 条（`logcat -b crash` 只有 uiautomator 自身
`UiAutomationService … already registered` 的历史条目，与 App 无关）。

## ADEV 补证：v0.28.1 / v0.30.0 / v0.31.0 三轮 UI 改动的真机取证（2026-12-13 20:18–20:40）

> 目的：三份实现报告（`settings-dot-r1.md` / `subagent-panel-entry-r1.md` / `subagent-switch-r1.md`）都以「待真机」收尾，本节补真机证据。
> 本轮**只取证、不改产品代码**。

### 0 环境、安装与配对（读数）

| 项 | 读数 |
|---|---|
| 设备 | 华为 ELS-AN00 `MDX5T20730009849`（1200×2640 / 530dpi），`adb -s` 独占，租约 `slots run pi-hub-android:adev --dev --`（每批结束自动释放，`dev-lease status` 末态「无占用」） |
| APK | `gh release download v0.31.0 -R xiaquwan1001/pi-hub-android -p '*release.apk' -D /tmp/pi-hub-adev/` → `pi-hub-android-v0.31.0-release.apk` 11,914,325 B，sha256 `658ad4269204662c024adf8a061ea10fed6bd41cf90c86c08b230427e5ffe36f` |
| 安装 | 首次 `install -r` **FAIL**：`INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package dev.pi.hub signatures do not match previously installed version`（设备上是 debug 签名 v0.28.0 code 54）。`adb uninstall dev.pi.hub` → `install -r` = `Success` |
| 装后读数 | `dumpsys package dev.pi.hub` → `versionCode=58`、`versionName=0.31.0`，`flags=[HAS_CODE ALLOW_CLEAR_USER_DATA]`（非 debuggable = CI release 签名），`firstInstallTime=lastUpdateTime=2026-12-13 20:21:25` |
| 连接的 hub | 隔离 hub `PI_HUB_CONFIG_DIR=/tmp/pi-hub-adev/cfg PI_HUB_PORT=6791 PI_HUB_HOST=127.0.0.1 node bin/pi-hub.mjs serve` + `adb -s … reverse tcp:6791 tcp:6791`；配对码 `POST /v1/pair/code` 生成，App 里地址 `http://127.0.0.1:6791` + 6 位码 → 已配对。**生产 hub 6768 全程只读、未配对、未重启** |
| 卸载代价 | 旧 App 数据里 `baseUrl=http://127.0.0.1:45223`（history-reach 轮次的临时 hub，早已不在）⇒ 卸载无可用的历史状态；重装后重新配对到 6791 |
| 取证目录 | `/tmp/pi-hub-ui-r3/r3-4x-*`、`r3-5x-*`（PNG + 同名 uiautomator XML） |

自动取证的两个已知坑（下面读数要用到）：

1. **配对/服务器设置页是 `FLAG_SECURE`** ⇒ 该两页 `screencap` 返回 rc=1 / 0 字节，证据只能用 `uiautomator dump` XML（与 `DEVICE-VERIFY-PAIRING.md` §2.11 同口径）。
2. **＋ 面板是独立 popup 窗口，uiautomator 不暴露其子节点**（dump 17,416 B 里 0 个「子代理」，见 `r3-49b-panel.xml`）⇒ 面板内顺序/尾注用截图 `r3-49-panel.png` 判读，坐标按截图像素给。

会话载体：`01a26f2d-29c5-70d3-bf7f-58add8b1f6b6`（cwd `/home/xuqianhui/src/kirin-tool-linux`，`/v1/subagents?agents=1` 有 `agents[]`），抽屉搜索 `kirin` → 工作区 `kirin-tool-linux` → 「全部会话（4）」第一条打开。

---

### 1 v0.28.1 · 设置标识化简（期望：状态点常驻 + ⋮ 直连设置 + 点状态点弹详情）

#### 1.1 抽屉标题行 = 「Pi」+ 常驻三色点 + 最右 ⋮（无下拉菜单）

`r3-44-drawer.png` / `r3-44-drawer.xml`（抽屉打开后 dump）：

| 节点 | `content-desc` / `text` | bounds | 中心 |
|---|---|---|---|
| π 标 | `text="π"` | `[87,227][120,307]` | (103.5, 267) |
| 标题 | `text="Pi"` | `[176,227][230,307]` | (203, 267) |
| **状态点** | `content-desc="服务器状态"` | `[237,187][396,346]` | **(316.5, 266.5)**（40dp 热区） |
| **⋮** | `content-desc="服务器设置"` | `[912,238][972,298]` | **(942, 268)** |

- 状态点颜色：`r3-44-drawer.png` 在 (316,266) 取像素 = **RGB(74,222,128) 绿**（已连接且不在检查中口径）。
- 旧形状的红点/绿点+⋮ 两项菜单**不存在**：dump 里没有任何 `DropdownMenu` 子节点，`服务器设置` 只作为 ⋮ 的 `contentDescription` 出现（这条正是 #9 断言的对象）。

**PASS**（状态点常驻标题行、⋮ 在最右）。

#### 1.2 点状态点 ⇒ 弹「服务器状态」详情（不是进设置）

`adb -s … input tap 316 266` → `r3-45-status.png` / `r3-45-status.xml`：

| 文本 | bounds |
|---|---|
| `服务器状态`（标题） | `[150,1001][545,1107]` |
| `地址` / `http://127.0.0.1:6791` | `[150,1216][468,1283]` / `[468,1216][1050,1283]` |
| `Token` / `无` | `[150,1306][468,1373]` / `[468,1306][1050,1373]` |
| `最近错误` / `无` | `[150,1396][468,1463]` / `[468,1396][1050,1463]` |
| `当前颜色` / `绿色：已连接，且不在检查中` | `[150,1486][468,1553]` / `[468,1486][1050,1553]` |
| `关闭` | `[907,1679][1001,1746]` |

**PASS**（点击弹详情，且颜色文案与点的绿色一致）。

#### 1.3 点 ⋮ ⇒ **一次点击直接进设置页**（无菜单中转）

`关闭` 后 `top tap 942 268` → `r3-46-settings.png` / `r3-46-settings.xml`：

| 文本 | bounds |
|---|---|
| `设置`（页标题） | `[225,221][342,301]` |
| `连接与配对` / `主机 / 地址 / 配对 / 令牌 / 重启与更新` | `[66,394][306,474]` / `[66,474][763,531]` |
| `Pi Hub v0.31.0 (code 58)` | `[66,1196][541,1253]` |

**PASS**（⋮ 单击落到设置页，中途无「服务器设置/服务器状态」两项菜单；版本行顺带核对为 0.31.0/58）。

---

### 2 v0.30.0 · 子代理入口搬进 ＋ 面板（期望：顶栏无胶囊、不被遮挡；面板有「子代理」行挨着「插件」）

#### 2.1 会话详情顶栏没有「子代理 N 个」胶囊

会话 `01a26f2d…`（该会话有 agents[]）打开后 `r3-47-chat.png` / `r3-47-chat.xml`：

| 节点 | `content-desc` / `text` | bounds |
|---|---|---|
| 抽屉 | `会话列表` | `[53,201][133,281]` |
| 标题 | `整理一下我们的分支相对于上游还有哪些可以pr的内容，最近上游合并了两个` | `[172,200][869,280]` |
| AI 状态 | `正在回答…` | `[433,260][608,300]`（标题下一行，居中，未被覆盖） |
| 自动朗读 | `自动朗读：关` | `[909,201][989,281]` |
| 新对话 | `新对话` | `[1068,201][1148,281]` |

- `grep -c '子代理' r3-47-chat.xml` = **0** ⇒ 顶栏体内没有胶囊文案（该会话确实有子代理，不是空态误判）。
- 标题占用到 x=869，`正在回答…` 完整显示在两行布局里 ⇒ 老问题「胶囊遮挡标题/AI 状态」不复现。

**PASS**。

#### 2.2 点输入栏 ＋ ⇒ 面板里「子代理」行紧邻「插件」

`＋` 节点 = `content-desc="扩展面板"`，dump bounds `[889,2468][1048,2486]`（被 app 窗口下沿 2486 裁切；截图里圆键圆心约 (1020,2520)）。`input tap 1020 2520` 后补点 `968 2477` 打开面板，`r3-49-panel.png`：

面板行自上而下（截图像素 y）：`图片`(~1325) → `文件`(~1470) → `用量`(~1615) → `排队`(~1760，尾注 `无`) → `推理强度`(~1905，关/低/**中**/高) → `模型`(~2080，尾注 `ustc-dsf`) → **`子代理`(~2200，尾注 `4 个（在跑 2）`）** → **`插件`(~2330，最后一项)**；＋ 圆键变 ✕。

- 顺序 = `图片/文件/用量/排队/推理强度/模型/子代理/插件`，与 `composerPanelItems()` 及 `check-ui.sh #50` 一致；「子代理」紧跟「插件」且「插件」收尾。
- 尾注只写 `N 个（在跑 k）`，行标签不重复「子代理」。
- 取证口径说明：面板是 popup 窗口，uiautomator 不暴露子节点（见 §0 坑 2），因此本条以截图为证；行序与尾注均可在 `r3-49-panel.png` 直接读。

**PASS**。

---

### 3 v0.31.0 · 子代理视图内切换（期望：列表 + 正文同屏；点另一行就地换正文且不回父会话）

#### 3.1 点面板「子代理」行 ⇒ 收起面板、打开子代理列表

`r3-50-subagent-view.png` / `r3-50-subagent-view.xml`：

| 节点 | bounds |
|---|---|
| `关闭子代理列表`（X） | `[53,201][133,281]` |
| `子代理`（页标题） | `[518,160][683,240]` |
| `子代理 3 个（在跑 0）` | `[424,240][776,320]` |
| `刷新子代理` | `[1068,201][1148,281]` |
| 行 1 `lane D: dload sentinel PR` / `已完成 · worker · 2 步` | `[67,380][630,460]`（`content-desc="子代理 lane D: dload sentinel PR"`） |
| 行 2 `lane C: sparse block-sum PR` / `已完成 · worker · 1 步` | `[67,615][705,695]` |
| 行 3 `lane A: rescue chip resolver PR` / `失败 · worker · 2 步` | `[67,850][759,930]` |

这是 v0.30.0 规格里「面板行 = 点开既有列表」的那一层（不是 v0.31.0 的切换视图）；比任务描述多一跳，**与实现报告 `subagent-panel-entry-r1.md` ② 的接线一致**，不算 FAIL。

#### 3.2 点列表行 ⇒ 子代理视图（页头 + 列表 + 正文同屏）

`tap 300 420`（行 1）→ `r3-51-subagent-child.png` / `r3-51-subagent-child.xml`：

| 元素 | 读数 |
|---|---|
| 返回 | `content-desc="返回父会话"` `[53,201][133,281]` |
| 页头标题 | `子代理 · lane D: dload sentinel PR` `[172,160][930,240]` |
| 页头 meta | `已完成 · worker · 2 步` `[369,240][734,320]` |
| steer 缝 | `content-desc="steer：服务端未接线"` `[930,154][1187,326]`，内层 `steer` / `服务端未接线` |
| 只读提示行 | `只读：子代理会话` `[40,346][1160,426]` |
| 列表（LazyRow） | `lane D…` `[33,466][590,612]`（选中：左缘 3dp 主色竖条）、`lane C…` `[610,466][1167,612]`、`lane A…` `[1187,466][1200,612]`（右侧只露 13px，可横滑） |
| 正文 | `用户` `[40,659][111,739]` + `Task: 你在 lane D（worktree …/kt-pr-d …）` |

标题/meta/只读提示/列表/正文全在同一条纵向流里，**没有覆盖层** ⇒ 页头不被列表遮挡。

#### 3.3 点第二行 ⇒ 正文就地换、不回父会话

`tap 880 530`（lane C 行中心）→ `r3-52-subagent-switch-c.png` / `r3-52-subagent-switch-c.xml`：

| 口径 | 切换前（lane D） | 切换后（lane C） |
|---|---|---|
| 页头 label | `子代理 · lane D: dload sentinel PR` | **`子代理 · lane C: sparse block-sum PR`** |
| 页头 meta | `已完成 · worker · 2 步` | **`已完成 · worker · 1 步`** |
| 正文首句 | `Task: 你在 lane D …` | **`Task: 你在 lane C（worktree …/kt-pr-c，分支 pr/next-sparse-block-sum…）`** |
| 选中行 | lane D（左缘主色竖条） | lane C（蓝色竖条 + `surfaceVariant` 底，截图可见） |
| 父会话输入栏 | — | **`扩展面板` / `输入栏动作列` 均不在 dump ⇒ 没有回父会话** |

#### 3.4 再点回第一行 ⇒ 切回（可逆）

`tap 300 530` → `r3-53-subagent-switch-back-d.png` / `r3-53-subagent-switch-back-d.xml`：页头 `子代理 · lane D: dload sentinel PR`、meta `已完成 · worker · 2 步`、正文 `Task: 你在 lane D`；`扩展面板` 仍不在 dump。

三条切换的正文首句如实取到：`r3-51`=lane D / `r3-52`=lane C / `r3-53`=lane D。

**PASS**（a→b→a 就地切换，页头/正文跟着换，全程留在子代理视图）。

---

### 4 结论与遗留（只登记，不改代码）

| 轮次 | 判据 | 结论 |
|---|---|---|
| v0.28.1 | 状态点常驻「Pi」右侧 · 点它弹「服务器状态」 · ⋮ 一次点击直进设置 | **真机 PASS** |
| v0.30.0 | 详情顶栏无「子代理 N 个」胶囊（标题/AI 状态不被遮挡）· ＋ 面板有「子代理」行且紧邻「插件」 | **真机 PASS** |
| v0.31.0 | 子代理视图列表 + 正文同屏 · 点另一行就地换正文 · 不出现父会话输入栏 · 可切回 | **真机 PASS** |

**真机三态 PASS。**

观察项（不是本轮判据，未改代码）：

- 子代理计数存在快照时差：面板尾注 `4 个（在跑 2）`（`r3-49-panel.png`）→ 列表页 `3 个（在跑 0）`（`r3-50`）→ 服务端同一会话此刻 `/v1/subagents` = `total 5 / active 2`（`final review 4 upstream PR lanes` ×2 后起的 run）。三个数字来自不同轮询快照，不是同一时刻的互相矛盾。
- ＋ 圆键的 uiautomator bounds 被 app 窗口下沿（`dumpsys window displays`：`app=1200x2486`）裁成 18px 高（`[889,2468][1048,2486]`），视觉圆心约 (1020,2520)；按 dump bounds 点可稳定打开面板。
- 装载后 App 配对到临时 hub `127.0.0.1:6791`（取证结束该 6791 进程已停），设备当前没有连生产 6768；需要真机日常用时按 `DEVICE-VERIFY-PAIRING.md` 重新对 6768 配对。

---

## dispatch-r16 / dispatch-r17 真机复验（2026-12-18）

- 设备：P40 Pro `MDX5T20730009849`（dev-lease `pi-hub:r16-device`）；安装包：当前 r17 工作树自构 debug APK（`app/build/outputs/apk/debug/app-debug.apk`，versionCode 77 / versionName 0.49.0；r17 代码已含但版本号尚未 bump，确认 r17 release 后以签名包补核版本号）。
- 配对：按 `DEVICE-VERIFY-PAIRING.md` 口径 `adb reverse tcp:6768 tcp:6768` + 生产 hub 一次性码配对，`hub journal 11:34:15 pair claim 3c49e779-… ELS-AN00`。
- **r17 新建会话/交接收口**：新会话页（`master` 配对后首屏 + 从抽屉进入）已实测：无「交棒自 null / 派生自 null」伪血缘、无「unknown session null」错误横幅；截图 `r17-01-newchat.png`、`r17-02-drawer.png`（2026-12-18 11:35 重写）；hub journal 11:30–11:36 区间 `sessions/null` 命中 **0 次**（旧 0.49.0 包 10:49:04 曾 6 连 404，见 journal）。抽屉会话列表正常，未见 null 血缘徽标。
- **r17 交接提示按工作区收口**：真机未触发跨工作区 handoff（避免在生产 hub 新建额外会话）；该条由 JVM 单测（`SessionAddedTest` 8/8）+ check-ui #119 + web `web-ui` 纯函数/阴控复核覆盖。
- **r16 运维卡死修复**：真机未点「更新/重启服务端」（生产 hub 未授权重启）；由 JVM 单测（`AdminPollTest` 12/12）+ check-ui #117（含 4 组阴控）+ 独立复核覆盖，UI 终态表现待用户下次实际更新时观察。
- 结论：本段记录只声明实际做过的真机项；未做的项已逐条标明由哪条机检覆盖。**dispatch-r16 / dispatch-r17 真机证据落盘**。


---

## 悬浮 pill 方向/中部收口真机复验（2026-12-18，e2e 真机）

- 设备：P40 Pro `MDX5T20730009849`（dev-lease `pi-hub:pill-direction`）；安装包：当前工作树自搭 debug APK（0.51.0 → 本次发布 0.52.0 前源码，`app/build/outputs/apk/debug/app-debug.apk`）；`adb reverse tcp:6768 tcp:6768` 连生产 hub，打开既有会话只读验证（未发送消息、未新建会话）。
- **静止不占视野**：进入会话首屏 dump 无 `↑ 最早` / `↓ 最新` / `收起本轮` 任一文案（旧版在 `historyTruncated` 时 `↑ 最早` 常驻）。
- **上滚才出「↑ 最早」**：手指下拖（朝更早方向）一帧后 dump 仅 `↑ 最早`（截图 `pill-01-scroll-up.png` / `pill-05-middle-oldest.png`）；反向（手指上拖朝更新方向）后 dump 仅 `↓ 最新`（`pill-03-latest-pill.png` / `pill-06-latest.png`），两者不同时出现。
- **「收起本轮」只看展开过程组的中部**：在当前轮展开态过程组里，组尾 `收起过程` 仍在视口内时 dump 只有 `收起过程`、无 `收起本轮`（`before_scroll` 读数）；往更早方向滚到组头/组尾都出视口后 dump 出现 `↑ 最早` + `收起本轮`（`pill-08-middle-collapse.png` 真机截图）；组头 `过程 · 思考 31 轮、调用工具 44 次` 刚展开可见时 dump 无 `收起本轮`（`expanded_header_visible` 读数）。
- 读数取自 `adb shell uiautomator dump` 文本匹配（正则含 `最早|最新|收起本轮|收起过程`）与 `/tmp/pi-hub-ui-r3/pill-0*.png` 截图；未改生产 hub 配置、未动 systemd。

---

## v0.54.0 真机验收（2026-12-18 21:55–22:02，ELS-AN00 / MDX5T20730009849）

- 设备：P40 Pro `MDX5T20730009849`（dev-lease `pi-hub:p3-lane-c-054`；全部 adb 带 `-s`）。无锁屏密码：`input keyevent KEYCODE_WAKEUP` + 上滑即解锁（本轮未用人工）。
- 安装包：GitHub Release `v0.54.0` 资产 `pi-hub-android-v0.54.0-release.apk`（`gh release download` 落 `/tmp/pi-hub-ui-r3/`，`sha256sum` = `842e505b1cd9857b460e83f6278cc5c8e50303e78d1e6ec09fdd37c296414ca4`，与 Release 资产 `digest` 一致；CI 签名，未重签）。
- 安装读数（`dumpsys package dev.pi.hub`）：`versionCode=83`、`versionName=0.54.0`、`flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]`（非 DEBUGGABLE）、`firstInstallTime=lastUpdateTime=2026-12-18 21:55:14`。
  - 装前设备上是 **0.51.0 debug 包**（versionCode 79，`flags=[ DEBUGGABLE …]`），`install -r` 报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match`（与 `DEVICE-VERIFY-PAIRING.md` 记的历史一致）；`uninstall dev.pi.hub` 后 `install` = `Success`。旧 App 数据随之清空，重新配对。
- 配对（`DEVICE-VERIFY-PAIRING.md` 口径）：`adb reverse tcp:6768 tcp:6768` + `pi-hub token --pair` 一次性码（生成于生产 hub 6768）。App 引导页默认地址 `http://127.0.0.1:6768` → 输入 6 位码 → 点「配对」。
  - 服务端 `journalctl --user -u pi-hub`：`21:56:21.465Z pair claim d3a38b5d-8e9f-43d5-9bd3-7d79c1e15c71 ELS-AN00` + `access POST /v1/pair/claim 200`；`~/.config/pi-hub/devices.json` 出现 `id=d3a38b5d… / name=ELS-AN00 / source=code / createdAt 21:56:21`（`lastSeenAt 22:02:27` 随轮询刷新）。
  - 踩坑一次：键盘弹起时 `input tap` 落在 IME 窗口（`dumpsys input_method` `mInputShown=true`、IME 窗口 frame 盖到底），先 `keyevent 4` 收起键盘再点「配对」才发出 claim。配对页/「已更新」对话框为 FLAG_SECURE：`screencap` **0 字节**，这两处只用 uiautomator XML（`/tmp/pi-hub-ui-r3/r054-00-first.xml`、`r054-02-code-entered.xml`、`r054-06-paired.xml`），不伪造截图。
- 只读约束：全程**未发送消息、未新建会话、未删除会话、未在 steer 输入框输入、未登录参考 App（com.deepseek.chat）、未录音**；`adb reverse` 与设备配对正常（生产 hub 已建立设备 d3a38b5d）。

### 判据逐条

| # | 判据（v0.54.0 改动面） | 真机读数 | 结论 |
|---|---|---|---|
| 1 | 安装包版本实读 | `dumpsys package dev.pi.hub` → `versionName=0.54.0` / `versionCode=83` / 非 DEBUGGABLE；首启弹「已更新到 v0.54.0」对话框（XML `r054-00-first.xml`：标题 `已更新到 v0.54.0`，正文三段 A14/多选/平台层棘轮） | **PASS** |
| 2 | 首次启动新装（已卸载重装）+ 配对 6768 | 引导页 `未配对` → 输码 → 点「配对」→ 跳主屏空态（`r054-02-paired-home.png`）；journal `pair claim d3a38b5d… ELS-AN00` | **PASS** |
| 3 | 多选进入 + 工具条显隐（`Selection.kt` `selectionToolbarVisible`/`sessionRowTap`） | 抽屉长按会话行 → 上下文菜单 `多选（选择会话）` → `已选 1` / `全选` / `取消` 工具条 + 底部 `生成分享内容` / `删除选中` / `取消`；行前出现 `已选中`/`未选中` 复选（XML `r054-05-multiselect-on.xml`，截图 `r054-02-multiselect-on.png`） | **PASS** |
| 4 | **取消最后一项自动退出多选态**（`sessionSelectionAfterToggle`） | 点掉唯一选中行 → dump 中 `已选` / `全选` / `已选中` / `未选中` / `生成分享内容` / `删除选中` 命中数全为 **0**，抽屉回到常规列表（截图 `r054-03-multiselect-autoexit.png`，XML `r054-06-multiselect-off.xml`） | **PASS** |
| 5 | 全选范围（`selectAllTargets`） | pi-plugins 组内点 `全选` → `已选 1665`（截图 `r054-10-selectall.png`，XML `r054-24-selectall.xml`）；点 `取消` 退出多选（后续 dump 0 命中）。**观测**：1665 是抽屉已加载的全部会话（跨组），与 `Selection.kt` 注释「全选范围 = 当前组」字面不一致（`Ui.kt:5123` 传的是 `groups.flatMap{…}`）；非本轮判据，只登记未改代码 | 观测（未判 FAIL） |
| 6 | ＋ 面板有「子代理」行（带计数） | 会话内点 ＋ → 面板行：`图片 / 文件 / 用量 / 排队 无 / 推理强度 [关 低 高 最大] / 模型 …/deepseek-flash / 子代理 3 个（在跑 3） / 插件`（截图 `r054-04-composer-panel.png`，XML `r054-12-panel.xml` 未含弹窗窗口，读数取截图） | **PASS** |
| 7 | 子代理只读视图（列表 + 正文同屏、无父会话输入栏） | 点「子代理」行 → 页头 `子代理 · p3-device-054` / meta `运行中 · worker · 1 步`；顶部横向列表 3 项（`p3-device-054`、`p1-orphan-reap`、`p2-baseline-archive`，均 `运行中 · worker · 1 步`）；下方正文（`思考` + 工具行 `bash · 完成 · 166ms` / `read · 完成 · 64ms`）；无「给 Pi 发送消息…」父会话输入栏；有 `返回父会话` 与 `steer 输入框`（hub `caps` 含 `subagent-steer`）。截图 `r054-05-subagent-view.png`，XML `r054-13-subagent-list.xml` | **PASS** |
| 8 | 子代理视图就地切换正文 | 点列表第二项 `p1-orphan-reap` → 页头 `子代理 · p1-orphan-reap`，正文换为 p1 的内容（`bash · 完成 · 2.1s` / `EXIT null SIGKILL`），未回父会话。截图 `r054-06-subagent-switch.png`，XML `r054-14-subagent-switch.xml` | **PASS** |
| 9 | 组头状态指示器（`workspaceHeaderIndicator`：活跃蓝转圈 / 已完成未读绿点 / 无） | pi-plugins 组（组内 4cdd1ff9 `liveness=active`）组头在标题与折叠箭头之间显示**蓝色转圈**（12dp `CircularProgressIndicator`，截图 `r054-09-group-header-spinner.png`）；同组行内徽标 `生成中`；无活跃组头（xuqianhui / y700-elden）该槽为空；另一张抽屉截图见连接点绿点（Pi 右侧） | **PASS** |
| 10 | 状态展示（行内文字徽标） | 抽屉内可见：`生成中`（active，截图 `r054-09-group-header-spinner.png` / XML `r054-drawer-subbadge.xml`）、`待唤醒`（parked，XML `r054-drawer-parked.xml`）、`不活跃`（inactive，XML `r054-20-elden-open.xml`）、`子代理 3 个（在跑 3）` 行内徽标（截图 `r054-11-drawer-subbadge.png`，XML `r054-drawer-subbadge.xml`）；搜索工作区行 `161 个会话 · 最后使用 刚刚 · 运行中`（截图 `r054-12-search-running.png`，XML `r054-09-search-elden.xml`） | **PASS** |
| 11 | 附件点击（`AttachmentIntent.kt` `messageAttachmentTap` / `attachmentTapAction`） | 打开既有会话 `4ac5762d`（含 `[附件]` 用户消息）→ 滚到顶部可见附件 chip `mxsrsjo5-c8272a-截图 2026-12-18 17-12-29.png`（截图 `r054-07-attachment-chip.png`，XML `r054-17-top.xml`）→ 点 chip 弹出底部面板：文件名 / 路径 `~/…/uploads/…` / 提示 `点「保存到下载」把文件存到本机` / `保存到下载` / `用其他应用打开` / `复制路径` / `关闭`（截图 `r054-08-attachment-sheet.png`，XML `r054-18-attach-tap.xml`）。未点「保存到下载」（写操作），点「关闭」收尾 | **PASS** |
| 12 | 交棒/血缘行与页头面包屑（回归） | 抽屉内 `⇄ 交棒自 …` / `⇄ 交棒给 …` 行正常、无 `null` 伪血缘（XML `r054-20-elden-open.xml`、`r054-drawer-parked.xml`）；会话页头面包屑 `…ial mobile路线 › …y700-elden 的 D…`（XML `r054-21-active-session.xml`） | **PASS** |

### 截图落盘（`pi-hub-android/.pi/plans/mobile-r3/`）

| 文件 | 内容 |
|---|---|
| `r054-01-drawer-paired.png` | 配对后抽屉首屏（Pi + 绿点、工作区组、会话行） |
| `r054-02-multiselect-on.png` | 会话多选态：`已选 1` / `全选` / `取消` + 复选 + 底部操作条 |
| `r054-03-multiselect-autoexit.png` | 取消最后一项后自动退出多选态（无工具条/无复选） |
| `r054-04-composer-panel.png` | ＋ 扩展面板：`子代理 3 个（在跑 3）` 等行 |
| `r054-05-subagent-view.png` | 子代理只读视图（页头 + 列表 + 正文同屏） |
| `r054-06-subagent-switch.png` | 点另一子代理行就地切换正文（`p1-orphan-reap`） |
| `r054-07-attachment-chip.png` | 已发用户消息里的附件 chip |
| `r054-08-attachment-sheet.png` | 点附件 chip 弹出的动作面板（保存到下载/用其他应用打开/复制路径/关闭） |
| `r054-09-group-header-spinner.png` | 组头蓝色转圈（pi-plugins 有 active 会话）+ 行内 `生成中` |
| `r054-10-selectall.png` | `全选` 后 `已选 1665` |
| `r054-11-drawer-subbadge.png` | 抽屉 `子代理 3 个（在跑 3）` 行内徽标 |
| `r054-12-search-running.png` | 搜索 `elden`：工作区行 `… · 运行中` |

原始 XML dump 与未裁切截图全部在 `/tmp/pi-hub-ui-r3/r054-*`。

### 未做项（诚实记录）

- **未做写操作**：未点 `删除选中` / `生成分享内容`、未点附件 `保存到下载` / `用其他应用打开`、未在子代理 `steer 输入框` 输入或发送、未发送任何消息、未新建会话。
- **未在真机做纯函数/平台门复核**：`platform-layer-check.mjs`、`protocol-check.mjs`、`ParityFixtureTest.kt` 属仓内机检/单测（v0.54.0 发布说明已列 CI 绿），真机不承载这些判据。
- **两条只读/不适用项**：`WorkspaceHeaderIndicator.UNREAD`（绿点）未在本轮真实触发（没有「最新一条已完成且未读」的组；需要用另一台客户端造未读），组头只实测到蓝转圈与空槽两种；「已更新到 v0.54.0」与配对页因 FLAG_SECURE 无截图（只有 XML）。
- **观测未改**：`全选` 选中 1665（跨组全部已加载会话），与 `Selection.kt` 注释「全选范围 = 当前组」字面不一致——非本轮判据，仅登记。
- **副作用登记**：`uninstall dev.pi.hub`（装前 0.51.0 debug 包签名不匹配所致）清掉了旧 App 数据；本轮重新配对为 `d3a38b5d`。期间只读打开了 3 个既有会话（`ee2ad60d`、`9474a9db`、`4ac5762d`）；`9474a9db` 的 `liveness` 在 22:00 后由 `active` 变为 `inactive`（可能为 auto-status 自动回收，未追因，未改任何状态）。
- **未动**：未改生产 hub 配置、未动 systemd（`systemctl --user is-active pi-hub` 全程 `active`，pid 2403915 未受信号）、`adb reverse` 仍保留 `tcp:6768 tcp:6768`（如需清理：`adb -s MDX5T20730009849 reverse --remove-all`）。设备上现装 **v0.54.0 签名包（versionCode 83）**，已配对生产 hub 6768。

---

## dual-client-align-r2 an2 真机取证（2026-12-20 17:08–17:20，ELS-AN00 / MDX5T20730009849）

- 设备：P40 Pro `MDX5T20730009849`（`wm size` 1200×2640、`wm density` 530 ⇒ 1dp=3.3125px、40dp=132.5px；所有 adb 带 `-s`；每步用 `dev-lease run pi-hub-android:an2` 拿按次租约）。无锁屏密码：`KEYCODE_WAKEUP` + 上滑解锁。
- 装包：工作区本地 `./gradlew :app:assembleDebug --offline` 产出的 debug 包（18,855,367 B，17:00:59；`dumpsys package dev.pi.hub`：`versionName=0.57.4` / `versionCode=91`，`flags=[ DEBUGGABLE …]`，`lastUpdateTime=2026-12-20 17:01:48`）。装前设备已是同 versionCode 91 的 debug 包，APK 构建时间晚于 an2 源文件最后修改（Ui.kt/Markdown.kt 16:59:50），无需 `install -r` 重装（真机 UI 读数与源码文本一致）。
- 取证方式：`uiautomator dump` XML（`/tmp/pi-hub-ui-r3/an2-*.xml`）+ `screencap` PNG（`/tmp/pi-hub-ui-r3/an2-*.png`）；关键 XML/PNG 已存档到 `.pi/plans/dual-client-align-r2/evidence/an2-device/`。
- 设备争用登记：取证期间另一 lane 同时在使用设备（Median 浏览器 / 相机曾短暂顶到前台；屏幕也会自动息屏锁定）。对策：每步先查 `dumpsys window` `mCurrentFocus` 再 `KEYCODE_WAKEUP` + 上滑 + `am start dev.pi.hub/.MainActivity`，全部操作在 `dev-lease run` 内完成；未改任何系统设置。

### 逐项读数

| # | 意图 / 改动 | 真机读数（bounds 为屏幕像素） | 结论 |
|---|---|---|---|
| 1 | **B-14** 抽屉活跃计数入口（U8=A） | 抽屉工具栏 `text="2/30"`、`content-desc="活跃会话 2/30"`，bounds `[190,996][349,1135]`（高 139px = 41.96dp ≥40dp，可点）；截图 `an2-00-launch.png`、XML `an2-00-launch.xml` | **PASS** |
| 2 | **B-19** 工作区菜单项表（U10=A） | 点组头 ⋮ 弹 `ActionSheet`，顺序：查看全部会话（17）→ 导出并分享此工作区 → 分享 → 复制工作区路径 → 移动到分组 → 固定工作区 → 标记为不活跃 → 隐藏此工作区 → 删除工作区（含 web 对齐新增的「分享」项）；组头折叠箭头 `content-desc="收起该工作区会话"` 仍留在组头 `[737,1226][786,1286]`（未进菜单，slot=header）。截图 `an2-01-ws-menu.png`、XML `an2-01-ws-menu.xml` | **PASS** |
| 3 | **B-18 / R-1** 抽屉搜索收起保词 + 清空键可见性 | 展开搜索输入 `plan` → `an2-03-search-typed.xml` 显示输入框 `text="plan"` + 出现 `content-desc="清空搜索" [869,894][949,974]`；点「搜索」收起再展开 → `an2-04-search-reopen.xml` 输入框仍为 `text="plan"`、清空键仍在（收起不再清 `searchQuery`）；空查询时（`an2-00-launch.xml`）无清空键。截图 `an2-03-search-typed.png` / `an2-04-search-reopen.png` | **PASS** |
| 4 | **B-24** 每轮用量行补字段（U11=A） | 助手回复下方一行：`模型 ustc-dsf · 耗时 1.0s · 缓存命中 99.9% · 本轮上下文 304.4k/1M · 速率 54.4 tok/s · 费用 $0.031`，bounds `[53,1941][1140,2101]`（含模型名/耗时/费用/速率，窗口格式 `1M` 与 web 同口径）。XML `an2-06-session.xml`、截图 `an2-06-session.png` | **PASS** |
| 5 | **B-34** QuickKey 触控下限 ≥40dp（U7=A） | 回答末尾快捷行 6 键（`复制`/`转发`/`朗读`/`用量统计`/`分叉会话`/`回滚编辑`）每格 bounds 例：`复制 [40,2095][180,2254]`（140×159px = 42.26×48.0dp，另一轮 `an2-44-session-up0.xml` 为 `[40,2009][180,2168]` 同尺寸），宽高均 ≥40dp（40dp=132.5px）；相邻键间距恰为步长 140px 无重叠。XML `an2-06-session.xml` | **PASS** |
| 6 | **B-10** 会话内动作菜单补 `usage` | 顶栏「会话操作」`[750,188][830,268]` → 弹 6 项：复制为新分支 → 导出会话（HTML）→ 分享 → 压缩上下文 → 压缩前历史 → 用量统计。XML `an2-07-session-menu.xml`、截图 `an2-07-session-menu.png` | **PASS** |
| 7 | **B-27 / U13=A** 长按菜单补「回滚编辑」 | 长按助手气泡 → 菜单 8 项：复制全文 → 选择文本（端适配）→ 朗读 → 回滚编辑 → 分叉会话 → 用量统计 → 分享此轮 → 选择此轮。XML `an2-08-msg-menu.xml`、截图 `an2-08-msg-menu.png` | **PASS** |
| 8 | **B-15** 设置分类表 | 设置首页五类顺序：连接与配对 → 显示 → 数据与缓存 → 插件 → 关于与教程（与 `SettingsRegistry.kt#settingsSections` 同序），底部 `Pi Hub v0.57.4 (code 91)`。XML `an2-23-settings.xml`、截图 `an2-23-settings.png` | **PASS** |
| 9 | **B-16** 插件总览三段 | 点「插件」→ ① `主机已安装（只读）`（`目录 /…/.pi/agent` + 12 个 settings 包）→ 滚动到 ② `本机 hub 已加载`（`hub-tree.js 已加载`、`启动参数：--mode, rpc`、`来源：default`）→ ③ `客户端接入点`（`斜杠命令` / `只读`）。XML `an2-24-plugins-top.xml` / `an2-35-plugins-s2.xml`、截图同名 png | **PASS** |
| 10 | **B-22** 连接状态详情弹层 | 抽屉 `服务器状态` 弹层字段：地址 `http://127.0.0.1:6768`、Token `无`、最近错误 `无`、当前颜色 `绿色：已连接，且不在检查中`（空 token 由渲染层映射 `ui.none`，不泄明文）。XML `an2-42-server-status.xml`、截图 `an2-42-server-status.png` | **PASS** |

### 未取证 / 观测（如实记录）

- **B-23 首运引导 — SKIP（条件不满足）**：设备已配对生产 hub，`/v1/reach.firstRun=false`，`firstRunGuide` 不弹；未伪造。
- **B-30 代码块复制键 — 真机点击 SKIP**：`MarkdownText` 只在 assistant 消息渲染（`Ui.kt:3346`）；本轮可达会话的 assistant 文本未含围栏代码块（API 只读扫描最新 40 会话，` ``` ` 只出现在 `toolResult` 自定义消息里，不进 `MarkdownText`）。复制键的真实接线由静态门 `check-ui.sh #128`（rc=0）+ `CodeBlockCopyTest`（5 条）+ 阴控（`block.lang+block.code` 变异必红）覆盖，未在真机点到复制键。
- **B-11 扩展面板 — 观测（非 an2 改动面）**：点输入栏 `＋`（`content-desc="扩展面板" [889,2468][1048,2499]`）多次未弹出面板（截图 `an2-09e-panel.png`）；该 Popup 是既有 composer-panel 实现，本轮 an2 未改这段代码，登记为观测供后续复核，不判 FAIL。
- 未单独真机取证的项：B-20 长按 400ms（`rowMenuTrigger` 纯函数 + 单测）、B-21 更新决策、B-26 单轮分享、B-33 用量弹层（android 侧仅核对未改）；仅静态/单测覆盖。
- **副作用**：只读打开会话 `规划下一轮并派发`（`75845312…`）等；一次误触把顶栏「自动朗读」由关切到开，已在同一脚本内切回 `自动朗读：关` 并 dump 复核；未发消息、未新建/删除会话、未改生产 hub 配置、未动 systemd、未改设备系统设置；`adb reverse tcp:6768 tcp:6768` 仍保留。

---

## user-todo-20261220-r2 N4（X23）真机取证（2026-12-20 18:28–18:30，ELS-AN00 / MDX5T20730009849）

- 设备在位（`MDX5T20730009849`）；工作区本地 `:app:assembleDebug --offline` 产出 debug 包（`versionName=0.57.4` / `versionCode=91`，`install -r` 覆盖安装成功，无卸载/清数据），`am force-stop` + `am start -n dev.pi.hub/.MainActivity` 后进入抽屉。
- 取证：`uiautomator dump` + `screencap`；截图存 `.pi/plans/user-todo-20261220-r2/evidence/n4-android-*.png`（`r3-n4-create-dialog.png` / `r3-n4-create-dialog-picked.png`）。

| # | 检查点 | 真机读数 | 结论 |
|---|---|---|---|
| 1 | `GroupManageDialog(createOnly)` 内嵌多选目录浏览器 | 抽屉 `新建分组` → 弹层依次显示：`分组名称`、`选择分组工作区目录`、`勾选要加入分组的目录，可切换目录继续选`、当前路径 `~`、`上一级` / `主目录` / `添加当前目录`、`选择目录（可多选）`、提交键 `添加所选目录（0）`、`关闭`；截图 `n4-android-r3-n4-create-dialog.png` | **PASS** |
| 2 | 服务端不可达时降级不崩 | 弹层内列表区显示冻结键 `drawer.groupPickLoadFailed`：`目录读取失败：主机目录联想超时/断网`，弹层仍可操作（不卡死）；截图同上 | **PASS** |
| 3 | 「添加当前目录」+ 已选区 + 移除无障碍 | 点 `添加当前目录` 后出现 `已选 1 个目录`、已选行 `~`、移除键 `content-desc="移除 /home/xuqianhui"`、提交键变 `添加所选目录（1）`；按钮/勾选行均 ≥40dp 下限（`heightIn(min = 40.dp)`，静态门 #130 覆盖）；截图 `n4-android-r3-n4-create-dialog-picked.png` | **PASS** |
| 4 | Back 关闭弹层不穿透 | 按 `KEYCODE_BACK` 后弹层关闭、抽屉仍在（无跳过弹层直达后退） | **PASS** |

- 未做/观测：本机 hub 未启动（`127.0.0.1:6768` 拒绝连接），未能真机实测目录列表勾选与提交校验成功路径（列表读取失败的降级路径已实测）；提交校验（`checkWorkspace`）/剥旧组/写 `prefs.workspaces`/切新组 tab 由 `WorkspaceGroupsTest` + `WorkspaceGroupPickerTest`（26 条）+ `check-ui.sh #130` + 11 条阴控覆盖。
- 副作用：未新建分组/未发消息/未改生产 hub 配置/未动 systemd/未改设备系统设置。

---

## user-todo-20261220-r2 N5（X24）真机取证（2026-12-20 19:01–19:07，ELS-AN00 / MDX5T20730009849）

- 设备在位（`MDX5T20730009849`）；`dev-lease run pi-hub-android:n5-android` 按次取租约；本地 `:app:assembleDebug --offline` 产出新 debug 包（`0.57.4/91`，`install -r` 覆盖安装，无卸载/清数据）；`adb reverse tcp:6768 tcp:6768` 已建立（生产 hub `systemctl --user is-active pi-hub` = active）。
- 取证：`uiautomator dump` XML + `screencap` PNG，存档 `.pi/plans/user-todo-20261220-r2/evidence/n5-android-r3-0{1..4}-*.{png,xml}`；仅打开既有会话（`规划下一轮并派发` / `继续`），未发送/提交任何编辑。

| # | 检查点 | 真机读数 | 结论 |
|---|---|---|---|
| 1 | 回答末尾快捷行共享 5 键同序 + `forward` 端适配排后（N5 / X24） | 会话 `规划下一轮并派发` 尾行 6 键 content-desc 依次：`复制` → `朗读` → `用量统计` → `分叉会话` → `回滚编辑` → `转发`；每格 bounds 宽 140px（42.3dp）× 高 159px（48.0dp）≥40dp；XML `n5-android-r3-01-turn-actions.xml`、截图 `n5-android-r3-01-turn-actions.png` | **PASS** |
| 2 | 回滚编辑弹窗文案改同会话（旧分支保留，不新建会话） | 点尾行 `回滚编辑` → 弹窗标题 `回滚并编辑这一轮`，正文冻结文案 `改成你编辑后的版本，在同一会话内回滚到这条消息之前重新回答（旧分支保留，不新建会话）。`；XML `n5-android-r3-02-rollback-dialog.xml`、截图 `n5-android-r3-02-rollback-dialog.png` | **PASS** |
| 3 | 用户气泡长按菜单含复制 + 原地编辑（非 fork） | 会话 `继续` 长按用户气泡 `继续` → ActionSheet 项序：`复制全文` → `选择文本`（端适配）→ `回滚编辑` → `分叉会话` → `分享此轮` → `编辑并发送` → `选择此轮`；XML `n5-android-r3-03-user-menu.xml`、截图 `n5-android-r3-03-user-menu.png` | **PASS** |
| 4 | 「编辑并发送」打开原地编辑框（MessageEditBox）+ 取消/发送 | 点菜单 `编辑并发送` → 用户气泡原地进入编辑框（`取消` / `发送` 按钮可见，编辑框预填原文；顶行 `ui.editAndSendNewBranch` 文案因气泡位于列表顶部被顶栏裁切，截图未入镜；文案值由 `ReplyActionsSpecTest` + `check-ui.sh #131` 钉住）；XML `n5-android-r3-04-editbox.xml`、截图 `n5-android-r3-04-editbox.png` | **PASS**（文案真机未入镜，见注） |

- 未做/观测：未真机点 `回滚编辑` / `编辑并发送` 的提交（不向生产会话写入，语义 `/tree` 由 `EditResendPlanTest` + `ViewModel.editAndResend` 源码锚点 + `check-ui.sh #131` 覆盖）；`MessageEditBox` 顶行新文案在真机被顶栏裁切未入镜（见 #4 注）；未新建/删除会话、未发消息、未改生产 hub 配置、未动 systemd、未改设备系统设置。
- 副作用：打开 2 个既有会话（只读浏览）；执行 `adb reverse tcp:6768 tcp:6768`（已保留）。

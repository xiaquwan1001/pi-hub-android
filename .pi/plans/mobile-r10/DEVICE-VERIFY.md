# 真机验收 · mobile-r10

- 时间：2026-12-06 13:44–14:05
- 设备：`MDX5T20730009849`（ELS-AN00，`wm size` 1200×2640，density 530dpi，`font_scale 1.0`），所有命令带 `-s`
- 客户端：HEAD `0.7.0`（versionCode 8，改动在 v0.6.0 之后），APK `app/build/outputs/apk/debug/app-debug.apk`
  - `md5sum` = `dbbb3d7d6b55740283ba447ead21742e`，18 197 039 B（13:57:31）
  - `install -r` Success；`dumpsys package dev.pi.hub | grep lastUpdateTime` = `2026-12-06 13:57`
- 服务端（**隔离实例**，避免污染真实会话库）：`pi-hub` HEAD，
  `PI_HUB_CONFIG_DIR=/tmp/pi-hub-r10/config PI_CODING_AGENT_SESSION_DIR=/tmp/pi-hub-r10/sessions PI_HUB_NO_AUTH=1 node bin/pi-hub.mjs serve --port 6779`，
  手机侧 `adb reverse tcp:6779 tcp:6779`
- 夹具：`/tmp/pi-hub-r10/sessions/--tmp-r10-proj--/…_r10test00-….jsonl`，40 轮 / 92 条原始消息；
  第 4 轮正文是 7 列宽表格（项目/服务端/客户端A/客户端B/备注/负责人/状态），第 1/8/15… 轮带 thinking + bash 工具
- 截图与 dump：`/tmp/pi-hub-ui-r10/r10-*.png`
- 说明：本轮 `adb uninstall` 了设备上旧的 **release** 包再装 debug 包（签名不同无法覆盖），
  因此真机上原有的配对/地址配置被清空；验收用的是隔离实例 + 假令牌，未读取/写入任何真实 token。

---

## 1 需求 1：先出最新的、往上翻再拉更早（增量分页）

### 1.1 首次打开只拉一页

打开会话 → 缓存文件立即生成（`files/history-cache/r10test00-…-838108e7.json`，18 235 B）：

```bash
adb -s MDX5T20730009849 shell run-as dev.pi.hub ls -l files/history-cache
adb -s MDX5T20730009849 shell run-as dev.pi.hub cat files/history-cache/<name>.json > /tmp/pi-hub-ui-r10/r10-cache3.json
```

```json
{"messages": 60, "hasMore": true, "total": 92, "elem type": "dict"}
```

首屏 60 条 = 服务端 `limit=60`；`hasMore=true` / `nextBefore` 由服务端给（不是靠「拉满一页」猜）。

### 1.2 往上翻自动续页，一路翻到第 1 轮

```bash
for i in $(seq 1 22); do adb -s MDX5T20730009849 shell input swipe 600 1000 600 2300 110; done
```

- 翻到「第 15 轮」时 dump 里已出现 `过程 · 思考 + 1 个工具`（历史默认折叠）
- 继续翻到顶后 dump 里出现 `第 1 轮：帮我看下第 1 个问题`、`第 1 轮的答复：命令输出是 turn-0。`
- 缓存文件随之增长到 **92 条 / `hasMore=false` / `total=92`**，即 60 → 92 通过
  `before=<本页最旧 entryId>` 一页页补齐（不是 `limit=0` 重拉）
- 全程无 `IllegalArgumentException: Key … was already used`（`adb logcat -b crash` 无记录）

### 1.3 服务端侧同口径（不依赖客户端）

```bash
curl -s --noproxy '*' 'http://127.0.0.1:6779/v1/sessions/r10test00-…/history?limit=4'
# → {"source":"file","hasMore":true,"total":92,"nextBefore":"eaaacb5fa","messages":[user,assistant,user,assistant]}
curl -s --noproxy '*' 'http://127.0.0.1:6779/v1/sessions/r10test00-…/history?limit=4&before=no-such-entry'
# → 409 {"error":{"code":"stale_history_cursor",…}}
```

## 2 需求 2：用过的会话缓存到本地（开关 + 清理）

### 2.1 断网/服务端挂掉后仍能打开

```bash
# 打开过一次（缓存已写），然后杀掉 hub：
kill $(ss -ltnp | grep ':6779' | grep -o 'pid=[0-9]*' | cut -d= -f2)
adb -s MDX5T20730009849 shell am force-stop dev.pi.hub
adb -s MDX5T20730009849 shell am start -n dev.pi.hub/.MainActivity
# 侧栏 → 点该会话
```

结果（`r10-08-cache-banner.png`）：列表照常渲染到「第 40 轮」，顶部橙字
`⚠ 拉取最新内容失败，先显示本地缓存：unexpected end of stream on http://127.0.0.1:6779/…`；
另有 SSE 的红字横幅（非 live 会话订阅需要 spawn pi，与缓存无关）。

### 2.2 设置页有开关 / 档位 / 立即清理

设置页（`ConnectScreen`）带 `FLAG_SECURE`，`screencap` 是空图（预期），证据用 `uiautomator dump`：
`/tmp/pi-hub-ui-r10/r10-23-settings-cache.xml`（「本地缓存会话」段）：

- 开关（关掉立即清空已缓存内容，见 `setCacheEnabled` → `historyCache.clear(0)`）
- 自动清理：`不自动清理` / `7 天未用` / `30 天未用`（默认 7 天）
- 用量行（实测 dump）：`已缓存 1 个会话 · 28 KB`；`立即清理` 按钮在 `[905,1804]`（空缓存时禁用）

dump 片段：

```
本地缓存会话 [80,1239][367,1319]
打开用过的会话先显示缓存内容，再后台拉最新；关掉会清空已缓存内容 [80,1319][921,1433]
自动清理 [80,1466][244,1546]
不自动清理 [134,1613][352,1680]   7 天未用 [487,1613][656,1680]   30 天未用 [791,1613][985,1680]
已缓存 1 个会话 · 28 KB [80,1798][865,1878]   立即清理 [905,1804][1080,1871]
```

### 2.3 「立即清理」与「关掉开关」都真的清空

```bash
adb -s MDX5T20730009849 shell input tap 990 1837     # 立即清理
# dump：用量行 已缓存 1 个会话 · 28 KB → 还没有缓存
adb -s MDX5T20730009849 shell run-as dev.pi.hub ls files/history-cache
# → ls: files/history-cache: No such file or directory（目录被删）

# 再打开一次会话（缓存写回），然后去设置把开关关掉
adb -s MDX5T20730009849 shell input tap 1030 1300    # 开关
# dump：缓存已关闭；缓存目录同样不存在（关掉即清空，正文不留在磁盘上）
```

## 3 需求 3：宽表格横向滚动（不再换行成竖排）

夹具第 4 轮是 7 列表格。滚到该处后：

```bash
adb -s MDX5T20730009849 shell uiautomator dump /sdcard/d.xml
```

滚动前（`r10-15-table-fixed.png`）列 1~4 可见、第 5 列被右边缘裁切：

| 单元格 | bounds | 高 |
|---|---|---|
| 项目 | `[86,1180][278,1240]` | 60（单行） |
| 历史分页 | `[86,1297][278,1357]` | 60（单行） |
| 会话缓存 | `[86,1474][278,1534]` | 60（单行） |
| 客户端 A | `[799,1180][991,1240]` | 60（单行） |

在表格内横滑：

```bash
adb -s MDX5T20730009849 shell input swipe 900 1150 300 1150 300
```

汇总口径（同一轮单元格，滚动前后 x 位移）：`客户端 A` `[693,952]` → `[53,952]`（**位移 640px**），
`备注`→`[332,952]`、`负责人`由不可见变为 `[742,952][888,1012]`、`状态` `[928,952][1114,1012]`。
即整表横滑、后 3 列可达，且单元格仍是 `60/120px` 的双行以内换行（不再一列一字）。

## 4 需求 4：思考过程在正文上就能收起

### 4.1 过程组（工具轮）

```bash
# 第 1 轮的「过程 · 思考 + 1 个工具」折叠条在 y≈730
adb -s MDX5T20730009849 shell input tap 400 730     # 展开
# dump：思考 / 「思考 0：先跑一条命令…」/ 收起过程 三行都在
adb -s MDX5T20730009849 shell input tap 400 590     # 点正文
# dump：思考正文与「收起过程」都不见了，只剩折叠条
```

### 4.2 单条助手的「思考过程」块

```bash
adb -s MDX5T20730009849 shell input tap 300 510     # 点标题行展开 → dump 出现「先列个对照表再说…」
adb -s MDX5T20730009849 shell input tap 400 530     # 点正文 → dump 里思考正文消失，回到折叠态
```

三处入口（标题行 / 思考正文 / 底部「收起过程」）都实测有效。

## 5 需求 5：生成中不再因段落定稿/折叠而跳

- `r10-17-streaming.png`：流式中的宽表格已按横滑渲染（3 行已出），光标内联在最后一段正文末尾，
  没有额外的 `▍` 行；`生成中 · 0 tokens` 正常刷新
- `r10-20-final-top.png`：run 结束后长回答（1471 字思考 + 表格 + 三段说明）保持展开，
  没有出现「回答开始 → 思考块整块收起」的重排
- 已知限制（写进 PLAN §未做/下一步）：条目的展开状态用 `remember` 保存，滚出视口再回来会按
  「历史默认折叠」重建；本轮不上提到 ViewModel

---

## 6 未覆盖

- 真机未覆盖：`stale_history_cursor` 的 UI 回退路径（改由服务端单测 + `check-ui` 静态检查覆盖；
  客户端逻辑见 `ViewModel.loadEarlier` 的 `stale` 分支）
- 真机未覆盖：老服务端（无 `hasMore`）的 `limit=0` 回退分支（同上，静态检查 + 代码路径）

---

## 7 发布包复测（v0.7.0 signed APK + 真实 hub）

验收完 debug 包后，装上 CI 出的签名包并接回真实 hub：

```bash
gh release download v0.7.0 -R xiaquwan1001/pi-hub-android -p '*release.apk'
aapt2 dump badging …  # package: versionCode='8' versionName='0.7.0'
adb -s MDX5T20730009849 uninstall dev.pi.hub && adb -s MDX5T20730009849 install -r pi-hub-android-v0.7.0-release.apk
adb -s MDX5T20730009849 reverse tcp:6768 tcp:6768
pi-hub pair-code   # 966194（一次性，5 min）
```

- 配对成功 → 主界面「未选模型 · 空闲」，侧栏能看到真实会话库
- 打开一条真实长会话（`~/pi-hub-suite`，1 小时前）：历史正常渲染，`ctx 24%` 等 chip 正常
- 连续上翻 15 次：出现 `过程 · 思考 + 3 个工具`（历史默认折叠），`adb logcat -b crash` 无记录 ⇒
  真实数据下 `before` 分页与缓存路径同样可用
- 截图：`/tmp/pi-hub-ui-r10/r10-24-real-session.png`

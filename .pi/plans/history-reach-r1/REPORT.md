# history-reach-r1 安卓真机取证（第二轮）

设备 `MDX5T20730009849`（ELS-AN00，1200×2640，`wm density 530` ⇒ 1dp = 3.3125px），
APK = 当前 `app/build/outputs/apk/debug/app-debug.apk`（`0.27.3`，md5 `000a72fbb9254261426e108302b40364`）。

## 0. 前置：APK 是否含本轮 P1 修复

| 事实 | 读数 |
|---|---|
| APK mtime | 2026-12-13 13:13:27 |
| `ViewModel.kt` / `HistoryPaging.kt` / `Ui.kt` / `ChatScrollBar.kt` mtime | 13:08:54 / 13:06:27 / 13:05:31 / 13:03:16（全早于 APK） |
| dex 内含 P1 修复符号 | `classes3.dex` 里 `sessionRawAfterAround` ×4、`oldestGateNote` ×1 |
| 装到设备 | `adb -s MDX5T20730009849 install -r` → `Success`；`dumpsys package` `lastUpdateTime=2026-12-13 13:13:40` |
| 就地重装 | 未重建（APK 已比全部相关源码新），直接 `install -r` |

配对目标 = **隔离 hub**（`/tmp/history-reach-r1-hub-1797136863`，port 45223，`adb reverse` 到本机），
不碰生产 6768、不碰任何真实会话库；夹具 4 个只落在该临时根（`fixtures.py` 生成）。

复跑：
```bash
cd pi-hub-android/.pi/plans/history-reach-r1
python3 verify.py --stage up        # 起隔离 hub + 夹具 + 装 APK + 配对
python3 verify.py --stage short     # ①
python3 verify.py --stage long      # ② 拖滑块三条
python3 verify.py --stage longbtn   # ② 截断态点按钮（清 App 历史缓存 + 冷启）
python3 verify.py --stage mid       # ③ 唯一入口 + 短会话点一次到开头
python3 verify.py --stage over      # ③ 超门只出说明条 + 按钮置灰
python3 measure.py r1-01-short-block.png   # ① 的离线重算
```

---

## ① 短会话（2 轮 / 4 条消息）滑块块高像素上限 — **PASS**

夹具 `HR1-A 两轮短会话`（`fixtures.py`，2 问 2 答）。

| 帧 | 轨道（px，y 区间） | 块高 | 块/轨道 | 截图 |
|---|---|---|---|---|
| 首帧（已在尾部，块 865..1181） | 2047（353..2399） | 317px = 95.7dp | **15.49 %** | `r1-01-short-block.png` |
| 二帧（滑到最早，块顶=轨道顶 353） | 2047（353..2399） | 317px = 95.7dp | **15.49 %** | `r1-01b-short-block-scrolled.png` |

判据 ≤ 约 20 % ⇒ 两帧都过。改前同一夹具按 `SCROLL_BAR_WINDOW_MAX_RATIO = 0.55` 应是 0.55×2047 = 1126px（**55 %**），
现在被像素闸压到 `SCROLL_BAR_WINDOW_MAX_PX = 96.dp`（调用点 `ChatScrollBar.kt:723`
`windowMaxPx(tickCount, 96.dp.toPx())`）= **317.9px**，实测 317px（-1px 抗锯齿），即闸门精确生效。

**量法**（`measure.py`，可离线重跑，坐标基准写死在文件头注释里）：
1. 进度条是 `ChatScrollBar.kt` 的 `align(CenterEnd).width(18.dp)` 竖条 ⇒ 取屏宽 − 9dp ≈ **x = 1170** 这一列；
2. 该列 RGB 按「相邻像素任一通道差 > 6 切段」压成纵向游程：轨道 = `onSurfaceVariant@0.18`、块 = `@0.55`，都是不透明叠加 ⇒ 各自常色；
3. 最长游程 = 轨道；与轨道游程相邻（间隙 ≤2px）且长度 ≤60 % 轨道的游程 = 块；
4. 轨道高 = 「轨道色或块色」的所有行之和（块可能压在轨道中段把轨道切成两截）；
5. 自检：`blockInsideRail=true`、`railPx + 2×8dp` 落在屏高内（`r1-01*-measure.json` 的 `checks` 全 true）。

读数文件：`r1-01-measure.json`、`r1-01b-measure.json`；dump：`r1-01*.xml`。

> 位置旁读（不影响块高判据）：首帧 dump 已在尾部（`HR1A001` 为屏内最上），但块落在轨道中段
> 865..1181（帧内比例 ≈0.30），没有贴到轨底；二帧（dump 里已出现 `HR1Q000`，即最早）块顶 = 轨道顶 353。
> 即短会话（内容 ≈2 屏）的「位置比例」在贴底那一帧不严格等于 1，块高本身两帧一致（317px）。

---

## ② 长会话（120 轮 / 240 条 ≥200）拖到轨顶不丢中间段 — **PASS**

夹具 `HR1-C 一百二十轮`（240 条，每轮 1 问 1 答，正文 2 段撑高）。

| 分项 | 结论 | 读数 | 截图 |
|---|---|---|---|
| 拖前基线（尾部） | PASS | 尾部 `HR1A119` 可见、首条 `HR1Q000` 不可见、「↑ 最早」在；块 122px(36.8dp) 贴轨底 2278..2399 | `r1-02-long-before.png` |
| ① 拖/滑到轨顶后**不是只剩首屏一页** | PASS | 拖 `(1170,2338)→(1170,356)`（900ms，起手在块内、落点在 `railTop+3`，第 2 次才落到最旧 = 首次拖触发 marks 过期重拉）；落地屏幕满是**连续**的 `HR1Q000 / HR1A000 / HR1Q001 / HR1A001 / HR1Q002 / HR1A002`（从第 0 条起连号，无空洞），块顶 353 = 轨道顶 353 | `r1-03-long-dragged-top.png` |
| ② 能反向滚回底部 | PASS | 反向 fling **22 次**后 `HR1A119` 可见（列表可继续滚、未卡死） | `r1-04-long-back-to-bottom.png` |
| ③ 「↑ 最早」点一次到第 0 问 | PASS | 见下（截断态单独一轮） | `r1-09-long-btn-before.png` / `r1-10-long-btn-oldest.png` |

③ 为什么要单独一轮：拖到轨顶会把**全量**拉下来，之后 `historyTruncated` 置假 ⇒ 按钮按设计消失（同帧读数：
「↑ 最早」不在），这一帧没有按钮可点。所以另跑 `--stage longbtn`：删 App 的 `files/history-cache` + `force-stop`
回到「首屏截断」的冷启初始态，在尾部（`HR1Q000` 不可见、「↑ 最早」在，fling 0 次即到底）**点一次**按钮：

- 落地屏幕 = `HR1Q000 / HR1A000 / HR1Q001 / HR1A001 / HR1Q002 / HR1A002`（从第 0 条起连号），`HR1Q000` 可见 = True。
- 改前同一条路径实测落在 `HR1Q092`、还要再 30 次 fling 才见第 0 问（上一轮 `run.log` 12:57 记录），本轮一次点到位 ⇒ P1（全量页 `sessionRaw` 顺序）修复在真机生效。

**量法**：滑块几何同 ①（`measure.py`，`r1-02-measure.json` 给出拖前块位置，拖拽起点 = 块中心、
落点 = `railTop + 3`，均取自这一帧的实测几何，不写死坐标）；「到没到最旧/最新」用消息文本锚点
（`HR1Q000` / `HR1A119`，`fixtures.py` 造的唯 token）在 uiautomator dump 里断言；
「连续」= dump 里 HR1 锚点按条目序号无断号。

---

## ③ 「↑ 最早」唯一入口 + 短会话点一次到开头 + 超门只出说明条 — **PASS**

### ③-1 唯一入口（上一轮 web 报过两颗）— PASS

同一帧双读数（`r1-06-mid-before.png`）：

| 方法 | 读数 |
|---|---|
| `atouch ui --json` 按「中心落在另一命中矩形内」并簇 | **1 簇**：`desc="一键回到最早"` |
| uiautomator XML 按父子链找「含『最早』叶子 → 自内向外第一个 `clickable=true` 祖先」 | **1 颗**：bounds `[40,2228][251,2387]`，`enabled=true` |

即页面上只有一颗「到最早」按钮（它的 `contentDescription` 与内部 `Text` 是两个节点，但同一颗按钮 ——
数节点会数成 2，这是上一轮 web 结论不能直接照搬到安卓的原因）。

### ③-2 中会话（`HR1-B` 8 轮 / 80 条，首屏截断）点一次到开头 — PASS

尾部基线 `HR1Q000` 不可见、按钮在 → 点一次 → 落地 `HR1Q000 / HR1A000-0 / A000-1 / A000-2`（从第 0 条起），
`HR1Q000` 可见 = True，点完按钮消失（`historyTruncated` 置假）。截图 `r1-06-mid-before.png` → `r1-07-mid-oldest-tap.png`。
改前同一条路径落在 `HR1A002-2`、还要再 12 次 fling。

### ③-3 超门（`HR1-D` 650 轮 / 1300 条 > `FULL_MAX_ENTRIES=1200`）只出说明条 + 按钮禁用 — PASS

| 时点 | 读数 |
|---|---|
| 点之前 | 1 颗按钮、`enabled=true`、文案 `一键回到最早`（超门结论此刻还不存在 —— 负缓存是**点过一次**之后才写的） |
| 点之后 | 说明条在：`会话太长（1300 条 / 473 KB），不能一次全量放到手机上；请继续用「加载更早」逐页翻`；**未跳**（`HR1DQ0000` 不可见）；按钮文案变 `↑ 最早（会话过长）`，uiautomator XML 该可点容器 `enabled="false"`（bounds `[40,2028][487,2187]`） |

截图 `r1-08-over-gate-banner.png` + `r1-08-over-gate-banner.xml`。

> 口径说明：`atouch ui --json` 在超门态下只把内层 `Text`（永远 `enabled=true`）报成一颗 ——
> 因为按钮的 `contentDescription` 被换成说明文后不再含「最早」，读不到禁用位。
> 所以禁用读数取 **uiautomator XML 的可点容器行**（`clickable="true" enabled="false"`），两种 dump 交叉印证。

---

## 观察 / 风险（不在三条判据内，供决策）

1. **底部消息操作条与「↑ 最早」按钮有坐标重叠**：`复制/转发/朗读/用量统计/分叉会话/回滚编辑` 那行
   （`r1-06-mid-before.xml` 里 `[30,2245][150,2404]` 起，逐列排到 `[630,2245][789,2404]`）与按钮
   `[40,2228][251,2387]` 重叠。实测点击落在按钮上（z 序按钮在上，跳转正常），但只是「没坏」，
   不是「不会坏」——若哪天操作条提到更高 z 序，左下的「↑ 最早」会被吃掉半个命中区。
2. **全量拉下来之后按钮就消失**（`historyTruncated=false`）。语义上没问题（已经没有更早的），
   但用户视角是「刚才那个按钮没了」。是否要在「已全量」时保留一个到顶的入口，属产品决策。
3. 本轮删掉了上一轮（12:55，**旧 APK**）留下的 `r1-05-long-oldest-tap.png` / `r1-05b-*.png`，
   避免与新结论混读；②③ 的按钮路径改由 `r1-09`/`r1-10` 承载。
4. 隔离 hub 与 `adb reverse` 由 `verify.py --stage up/down` 管理，只 kill 自己 pid 文件里记的进程；
   本轮未动生产 6768、未对任何真实会话做写操作。

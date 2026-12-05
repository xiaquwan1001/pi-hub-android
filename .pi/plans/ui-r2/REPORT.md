# UI 第二轮 · 交付报告（2026-12-05 00:0x）

设备 `MDX5T20730009849`（华为，唯一设备）。截图全部在 `/tmp/pi-hub-ui-r2/`。

## 0. 结论先给

| 项 | 结果 |
|---|---|
| 13 项待办 | 13 项全部落地（§11.3 是流程项，本报告的每个数字都带命令） |
| 会话列表闪退 | **根因推翻重写**：不是客户端 key 字面量，是**服务端 `/v1/sessions` 返回重复 id**（见 §1）；已双向修掉，连滚 30 次 `FATAL=0` |
| 构建 / 装配 | `BUILD SUCCESSFUL`（`build-slot run pi-hub-android:fixes3 --jobs 6 -- gradle :app:assembleDebug`），已装真机 |
| 服务端门禁 | `bash .pi/plans/hub-gaps/gate.sh --all` → `fails=0 skips=0 RESULT: PASS` |
| 服务端 | 已 `systemctl --user restart pi-hub`，`/v1/extensions` 可用 |

## 1. §1 闪退：真因是服务端 id 重复（旧结论作废）

**实测复现**（装 d9fb7ec 的 APK，开抽屉连甩）：

```
adb -s MDX5T20730009849 logcat -b crash -d | grep -E 'FATAL|IllegalArgument'
12-04 23:09:54.984 E AndroidRuntime: FATAL EXCEPTION: main
12-04 23:09:54.984 E AndroidRuntime: java.lang.IllegalArgumentException: Key "transcript" was already used.
```

`transcript` 不是源码里的字面量（`grep -rn transcript app/src` 无命中；APK dex 里 `strings … | grep -c transcript` = 0），
而是**服务端返回的 id**：

```
curl -s -H "authorization: Bearer $TOKEN" 'http://127.0.0.1:6768/v1/sessions?limit=1000' | python3 -c "
import json,sys,collections; d=json.load(sys.stdin)['sessions']; c=collections.Counter(s['id'] for s in d)
print([(k,v) for k,v in c.items() if v>1])"
# → [('01a24117-f1fb-74e1-a952-65260b75191e', 2), ('transcript', 4)]
```

两个来源：
1. `~/.pi/agent/sessions/--home-xuqianhui-pi-plugins--/*_worker_transcript.jsonl` —— 子代理 artifact 落在项目目录里，
   `sessions-index` 用 `文件名.replace('.jsonl','').split('_').pop()` 兜底取 id，四份文件全变成 `transcript`；
2. 同一 UUID 的会话文件在两个项目目录各有一份（其中一份是空文件）。

**修法（三处，缺一不可）**
- 服务端 `mergedSessions`：按 id 去重 + 字段级合并（空文件不覆盖真会话的 name/cwd/createdAt）+ 丢掉「既无 cwd 也无 createdAt/name/preview」的幽灵行；
  另把 live 行的 `model` 统一成 `provider/id` 字符串（原来塞整份 model 对象，客户端 chip 会显示成 `…/127.0.0.1`）。
- 客户端 `HubApi.sessions()`：`distinctBy { it.id }` 兜底（旧服务端也能活）。
- 客户端 LazyList key 前缀收口：`ws-<path>` / `s-<id>` / `more-<path>` / `wsall-<path>-<id>`，消息列表保持 `it.key`（Long）；
  静态检查 `.pi/plans/ui-r2/check-lazy-keys.sh`（把 key 改回裸 `it.id` 会 exit=1，自证过）。

**验收**（改后同一操作）

```
adb -s … shell "top -d 1 -n 50 -o PID,%CPU,ARGS -b" &   # 同时连甩 30 次
adb -s … logcat -b crash -d | grep -c 'FATAL EXCEPTION'  → 0
adb -s … shell pidof dev.pi.hub → 12514（进程没重启 = 没崩）
```

冷启动 `am start -W`（各 3 次，同一台机、同一空态）：

| 版本 | TotalTime (ms) | 样本 |
|---|---|---|
| 改前 `d9fb7ec` | 1154 / 1097 / 1099（中位 1099） | 3 |
| 改后（本轮 HEAD，装包后首次） | 1256 / 1241 / 1217 / 1208（中位 1229） | 4 |
| 改后（同包再测，隔了 20 min） | **1085 / 1091 / 1092 / 1094 / 1100**（中位 1092） | 5 |

⇒ 第一次测的 +100 ms 是**装包后的冷 dexopt / 首轮验证**，稳定后与改前持平（1092 vs 1099）。
分页没带来冷启动收益（`/v1/sessions` 不在首帧关键路径），也没带来损失。

## 2. §6 发热：两项优化落地，但**流式 CPU 没降**（结论与 TODO 的假设不同）

测量口径：`adb -s … shell "top -d 1 -n N -o PID,%CPU,ARGS -b"`，温度取 `dumpsys thermalservice` 的 `cluster1`。

| 场景 | 改前 `d9fb7ec` | 改后 HEAD |
|---|---|---|
| 空闲（会话已 settled，25–30 样本） | 4.0–6.8%（中位 5） | **0.0%**（25 样本，仅 1 次 3.0 尖峰） |
| 抽屉连甩 30 次 | 45 / 101 / 79 / 63 / 20 …（中位 5–6 的尾巴） | 54 / **143** / 71 / 62 / 54 / 28 … |
| 流式（800 字 markdown 回答） | 63–134%，中位 ~78，持续整个 45 s | 71–145%，中位 ~82，约 16 s 后回落 5–8% |
| 温度 cluster1 | 58.0 → 58.0 °C | 58.0 → 58.0 °C |
| PSS / RSS | PSS 无基线；RSS 223 MB（会话+抽屉） | PSS 139 MB / RSS 316 MB（会话+抽屉） |

**改了哪一处、降了多少**：
- `Ui.kt` MessageList 的 `animateScrollToItem(0)` → 非动画 `scrollToItem(0)` + 80 ms 合批 + 只在贴底时跟随（≈12 次/秒上限）。
- `Markdown.kt` 按 block `remember` 缓存 `inline()` 的 AnnotatedString、代码块文字色跟随主题。

**效果**：空闲 5% → 0%（这是本机可复现的真实收益，主要来自分页 + 5 s 节流 + 去掉每 token 动画）；
**流式期间的 CPU 基本没变（~78% vs ~82%）** —— 说明「每 token 动画滚动」与「Markdown 重复解析」都不是主因，
主因在更上层：每个 `text_delta` 都换一整个 `UiState`，`MainScreen` 整屏重组（Scaffold/抽屉/InputBar 全在同一个
`st` 上），以及流式正文的 Text 逐 token 重新布局。

**没做、留给下一轮**（本轮时间盒到了，且需要新的基线）：
1. 把 `UiState` 拆成 `messages / status / sessions …` 多个 StateFlow，或对 `text_delta` 做 16–33 ms 合批，减少整屏重组；
2. 用 `dumpsys gfxinfo … framestats` 做改前/改后掉帧对比（本轮只有改后：`Total 355 / Janky 21 (5.92%) / 90th 24ms / 95th 31ms`）。

## 3. 逐项验收（截图路径都在 `/tmp/pi-hub-ui-r2/`）

| § | 内容 | 证据 |
|---|---|---|
| 2 | 抽屉头部三行顺序 `开启新对话 → 新建工作区 → 搜索`，滚动逐级收起只留搜索行 | `11-drawer-top.png` / `12-drawer-scrolled.png` / `13-drawer-backtotop.png` |
| 3 | 连接状态挪到底部三色点，点开显示地址/Token 掩码/最近错误 | `16-status-dialog.png`（绿色态）；抽屉顶部已无「已连接」文字 |
| 4 | 「工作目录」改可点 chip：最近目录（倒序去重，含当前）+ 手动输入 | `26-cwd-menu-recent.png` / `21-cwd-dialog.png`；选完 `run-as … shared_prefs/pi-hub.xml` 里 `activeCwd`/`recentCwds` 均已更新 |
| 5 | 自动朗读移到顶栏图标（两态），侧边栏该行删除 | `10-main-light.png`（右侧喇叭图标）/ `11-drawer-top.png`（无该行） |
| 7 | 会话行缩进 ≥24 dp（14+12=26），「查看全部」26 dp，工作区头不缩进 | `11-drawer-top.png` |
| 8 | 工作区头 ▼/▶ 折叠 + 杀进程重进仍折叠 | `14-drawer-collapsed.png` / `15-drawer-collapsed-afterrestart.png`（`shared_prefs` 里 `collapsedWorkspaces` 有 pi-hub-suite） |
| 9 | 跟随系统深浅色 + 五档字号 | 亮 `10-main-light.png`、暗 `24-dark-main.png`、暗色抽屉 `25-dark-drawer.png`、暗色表格+代码块 `54-dark-markdown-table.png`、字号 `61-font-small.png` / `23-font-large.png` / `62-font-xlarge.png`、设置页字号两行不裁切 `60-settings-fontchips.png` |
| 10 | 底栏「模型」「插件」两个弹层 | `18-model-sheet.png`（按 provider 分组 + 上下文窗口 + 推理标记）、`19-extensions-sheet.png`（`better-custom-provider` 绿点 + 启动参数 + 来源 default） |
| 11.1 | ⋮ 锚点：`WorkspaceHeader` 本来就是 `Box { IconButton; DropdownMenu }`，实测浮层贴着被点那组 → **未改**，只加了行号注释 | `11-drawer-top.png` |
| 11.2 | 二级页删掉重复的返回箭头，只留 X，并补 `BackHandler` | 顺手发现抽屉打开时按返回会**退出 App**，已加 `BackHandler(enabled = isOpen)` 修复 |
| 12 | 服务端 `GET /v1/extensions` + smoke 断言 | `gate.sh --all` PASS；`test/smoke.mjs` 新增 `extensions listed`（ok 必须与 `fs.existsSync` 一致） |
| 12 追加 | `/v1/sessions` 的 id 唯一 + model 为字符串 | smoke 新增 `sessions ids unique`（含 ghosts 检查）与 `sessions model is string` |

## 4. 已知遗留

1. 流式发热的下一步（见 §2 末）——需要拆 state / 合批，属于结构性改动。
2. 冷启动：装包后首测 +130 ms，稳定后与改前持平（1092 vs 1099 ms，见 §1 表）——不是回归，但也没收益。
3. 抽屉列表顶部内容会钻到「工作区」标签下面（LazyColumn 正常的上边缘裁切），视觉上略糙，未修。
4. 底栏 chip 行（ctx / 推理 / 模型 / 插件）在窄屏上需要横滑才能看到最后一个。

---

# 第三轮（2026-12-05 09:50–10:20）：流式合批 + 两处视觉糙点 + 服务启动修复

承接 §4 遗留 1（流式重组）与 3/4（两处视觉糙点）。冷启动按 §4 结论不再动。

## 0. 前置修复：pi-hub 重启后 spawn pi ENOENT（不在原计划内，但阻塞一切）

- 现象：`POST /v1/sessions` 报 `spawn_error`，`GET /v1/models|commands` 全部 `spawn pi ENOENT`；手机端「已连接」但建会话/模型列表全挂。
- 根因：`systemd/pi-hub.service` 没有显式 PATH，**开机后**服务继承的是 systemd 默认 PATH，不含 `~/.pi/agent/bin`（昨晚手工 restart 时继承的是登录会话 PATH，所以看不出来）。
- 修法：unit 加 `Environment=PATH=%h/.pi/agent/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin`（repo 与 `~/.config/systemd/user/` 两处同步），`daemon-reload` + `restart`。
- 验收：`/v1/models` 200；`POST /v1/sessions` 201；`gate.sh --all` fails=0 skips=0 PASS。

## 1. 流式合批（§4 遗留 1）

- 实现（`ViewModel.kt`）：`text_delta`/`thinking_delta` 先进 `pendingText/pendingThinking`，最多每 33 ms 落一次 `UiState`；
  除增量外的任何事件（`text_end`/`assistant_message`/`tool_*`/`settled`…）都是屏障，先 flush 再处理；切会话/新建对话清缓冲。
- 对照开关（可复现 A/B，保留在代码里）：`adb shell setprop debug.pihub.deltaflush 0` = 老行为（逐 delta），`33` = 合批。
- 观测：debug 包 logcat `PIHUB_PERF`（`delta n=` / `flush text=`，release 不打）。

同一台机、同一 prompt（900 词 SSE 文章）、同一 thinking 档、键盘全程展开：

| 运行 | 模式 | deltas | flushes | 合并比 | 流时长 | 流内 CPU 均值 | frames / janky |
|---|---|---|---|---|---|---|---|
| 短回答 | 无合批 | 23 | 22 | 1.0× | — | — | — |
| 短回答 | 合批 | ~23 | 4 | 5.8× | — | — | — |
| a3 | 无合批 | 444 | 444 | 1.0× | 12.3 s | 116.0% | 665 / 268 |
| a5 | 无合批 | 571 | 572 | 1.0× | 12.9 s | 93.3% | 697 / 116 |
| b3 | 合批 | 796 | 224 | 3.6× | 17.1 s | 81.9% | 685 / 266 |
| b4 | 合批 | 393 | 131 | 3.0× | 8.1 s | 92.5% | 619 / 211 |

结论（按上面的数字，不加推断）：
- **状态更新确实降了**：长回答 3.0–3.6×（回答越长、delta 越密，33 ms 能吞掉的越多），短回答 5.8×。
- 流内 CPU 均值从 93–116% 降到 82–93%；b3 那一条 delta 密度更高（46/s vs 44/s）却比 a5 更低，方向一致。
- **jank 比例没有改善**（16–40% vs 34–39%，样本噪声大于差异）：单帧大头仍是「最后一条消息的 Text 逐帧重排 + MainScreen 整屏重组」，
  合批只降低频率、不降低单次成本。下一轮要动的是把流式正文从 `UiState` 拆出去（独立 StateFlow 只喂最后一条气泡），
  以及 `messages` 之外的状态用单独 flow，别让 Scaffold/抽屉跟着换对象。本轮不做（结构性改动，需要新的基线）。

## 2. 两处视觉糙点

- 抽屉列表上下边缘渐隐（`Ui.kt` DrawerContent）：滚到一半的工作区头/会话行以前贴着「工作区」标签和底部分隔线**硬切**；
  现在列表外包一层 `drawWithContent`，滚动时顶部 16 dp 从 `surface` 渐隐到透明、底部同理。截图 `30-drawer-fade.png` / `34-drawer-list.png`。
- 底栏 chip 行：`Row(horizontalScroll)` → `FlowRow`（自动换行），chip 横向内边距 12→10 dp、间距 8→6 dp。
  实测窄屏/长模型别名时四个 chip 全部可见（换行到第二行），不再需要横滑去看「插件」。截图 `36-session-chips.png`（两行）、`40-sanity.png`（一行放下）。

## 3. 验收与遗留

- 构建：`build-slot run pi-hub-android:r3-final --jobs 8 -- gradle :app:assembleDebug` SUCCESS；静态检查 `.pi/plans/ui-r2/check-lazy-keys.sh` exit 0（7 处 key，不合规 0）。
- 真机：`adb -s MDX5T20730009849`，装机后短/长流式各跑通，文本完整（`40-sanity.png`），快捷状态更新不丢尾字。
- 遗留：jank 未降（见 §1 结论）；流式正文拆 flow 是下一轮第一件事；本轮没有引入新的 TODO。

## 4. 第三轮追加：流式正文拆出 UiState（`StreamDraft`）

- 实现：`AppViewModel.draft: StateFlow<StreamDraft?>`（`key/text/reasoning`）。增量只更新它，`UiState.messages` 只在
  第一条增量补一条 streaming 占位、以及 `assistant_message`/`settled`/`abort` 时落最终文本。
  UI 侧只有**正在流式的那一条气泡**订阅草稿（`MessageItem` 内按 `msg.streaming` 条件订阅），列表滚动跟随用协程
  观察草稿长度，不读进 composition ⇒ 每个 delta 不再触发 MainScreen/抽屉/底栏重组。
- 一致性：`text_end`/`thinking_end` 同步全文进草稿；`assistant_message` 清草稿；`settled`/`abort` 兜底把草稿并回
  messages（否则中途停止会丢最后一段）。真机实测：正常结束文本完整（`51-flow-settled.png`），第 6 秒点停止
  保留已出文本（`52-abort-midstream.png`），无尾字丢失。
- 实测（同机同 prompt、同 thinking 档；`gfxinfo` 在发送前 reset，`top` 45 s）：

| 版本 | 模式 | deltas / flushes | frames | janky | 90th / 95th |
|---|---|---|---|---|---|
| 上一版（每次 flush 换 UiState）b3/b4 | 合批 | 796/224、393/131 | 685、619 | 266 (38.8%)、211 (34.0%) | 48/53、48/53 ms |
| 上一版 a5 | 无合批 | 571/572 | 697 | 116 (16.6%) | 40/53 ms |
| 本版（拆 flow） | 合批 | 1031/353 | 2329 | **206 (8.84%)** | **27/34 ms** |
| 本版（拆 flow） | 无合批 | 909/909 | 845 | 106 (12.54%) | 30/38 ms |

- 结论：**jank 比例从 33.6–45.7%（个别 16.6%）降到 8.8–12.5%，90th 分位 40–53 ms → 27–30 ms**；流内 CPU 没有同步下降
  （本版合批 p50 77%，但该次流更长、deltas 更多），说明拆 flow 的收益在「单帧更短」，不是「总量更少」。
  下一步若要继续压 CPU：Markdown 解析按段落增量（现在是整段重解析）与 `usage` 事件之外的整轮 state 更新。

## 5. 重组计数的确定性 A/B（比 gfxinfo 更可信的判据）

流式 jank 比例逐次波动太大（同版本 22.2% / 27.5% / 31.8%），不足以支撑结论，所以加了直接判据：
`setprop debug.pihub.recomp 1` 时在 `MainScreen` / `MessageList` / 流式气泡 `MessageItem` 上各挂一个 `SideEffect` 计数，
`settled` 时打一行 `RECOMP settled main=.. list=.. item=..`（默认关闭，零开销）。

同一台机、同一 prompt（no-tools markdown 文章）：

| 版本 | deltas | flushes | main 重组 | list 重组 | 气泡重组 |
|---|---|---|---|---|---|
| 上一版 966e66a（flush 写 UiState） | 376 | 126 | **133** | **130** | 126 |
| 本版（StreamDraft flow） | 280 | ~119 | **9** | **7** | 119 |

⇒ 每个 flush 不再重组 MainScreen/列表（只剩 usage/status/settled 这类全量事件带来的 9 次），气泡重组次数与 flush 对齐。
这也解释了为什么 CPU 总量没明显降、但单帧变短：工作从「整屏重建」缩成「一条气泡」。
gfxinfo 的 jank 比例保留为旁证（本版 8.8–31.8%，上一版 16.6–45.7%），不单独作为结论。

## 6. Markdown 增量解析（CPU 剩余大头之一）

- `Markdown.kt` 新增 `MarkdownBlockCache`：在代码围栏外最后一个空行处切刀，前缀按块缓存，只重解析尾部；
  每条消息一个实例，文本被整体替换（非追加）时自动重建。
- 自证：`setprop debug.pihub.mdverify 1` 时每次解析都比对「增量结果 vs 整段 parseMarkdown」，
  不一致打 `MD_VERIFY mismatch`。真机 3 次流式（含 2 表 + 2 代码块）**0 mismatch**；
  阴性对照：临时加 `mdsabotage` 故意丢掉尾部 → 同一 prompt 打出 **85 条 mismatch**，证明判据会红。对照代码已删。
- 渲染回归：表格/代码块/列表/段落截图 `61-md-stream.png`、`70-md-incremental.png`、`80-final-smoke.png`。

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

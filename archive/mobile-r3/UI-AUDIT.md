# UI 审计（第三轮 · 降噪 / 去重 / 懒加载）

- 时间：2026-12-05 11:54–12:25，设备 `<serial>`（1200×2640，density 530dpi ⇒ **1dp = 3.3125px**）
- 只读审计：仓库代码未改，唯一写入是本文件 + `/tmp/pi-hub-ui-r3/` 下截图与 dump。
- 代码基线：`app/src/main/java/dev/pi/hub/Ui.kt`（2794 行，HEAD）、`ViewModel.kt`、`Api.kt`、`Tts.kt`、`Markdown.kt`
- 截图（本轮，11:54 之后）：`/tmp/pi-hub-ui-r3/*.png` 25 张 + `/tmp/pi-hub-ui-r3/gest/*.png` 44 张 = **69 张**（另每个手势都有同名 `.xml` 的 uiautomator dump）；本文件引用的都是本轮文件名。
  （该目录里 09:5x–10:3x 的 39 张是上一轮遗留，未复用、未引用。）
- 参考 App：`com.deepseek.chat`（已登录、未发任何消息，仅做对照截图 `30-ds-launch.png`、`gest/ds_home.png`、`gest/ds_drawer.png`）。

**一句话结论**：功能覆盖不差，问题集中在三类——(a) **同一动作 4–5 个入口**（新对话 4 处、导出/分享 5 处、状态信息 7 处）；(b) **常驻低价值信息**（每条消息 4 个图标、每个会话第二行 preview、每个模型「推理」徽章、插件弹层的启动参数/来源、设置页 1/3 屏的 logo 块）；(c) **两处真·一次性全量加载**（`/v1/sessions/:id/history` 无分页、`limit=0` 拉全部）。另发现 2 个 P0 交互缺陷（设置页返回键退出 App、消息单击即进入多选）。

---

## 1 矩阵

### 1.1 重复入口矩阵（同一动作出现的位置）

| 动作 | 入口 A | 入口 B | 入口 C | 入口 D | 入口 E | 判定 |
|---|---|---|---|---|---|---|
| 新对话 | 顶栏 `+` `Ui.kt:780-782` | 抽屉「开启新对话」`Ui.kt:1985` | 工作区头 `+`（"在此工作区新对话"）`Ui.kt:2362` | 工作区 ⋮ →「在此工作区新对话」`Ui.kt:2373` | — | **4 处，2 处同义**（C 与 D 同一作用域、同一 header 内相邻） |
| 导出 / 分享 | 抽屉标题行 ⋮ →「导出并分享当前会话」`Ui.kt:2963`（原为抽屉底独立一行） | 工作区 ⋮ →「导出并分享此工作区」`Ui.kt:2388` | 会话多选「生成分享内容」`Ui.kt:2243` | 轮次多选「生成分享内容」`Ui.kt:2658` | 预览弹窗「分享 / 复制」`Ui.kt:2768,2772` | 5 处；A/B/C/D 是 4 个不同粒度，但文案全叫"分享/导出"，无粒度提示 |
| 多选会话 | 会话行长按 `Ui.kt:2611`（`combinedClickable`） | 工作区 ⋮ →「查看全部会话」→ 二级页内长按 `Ui.kt:2688` | 抽屉顶「全选」`Ui.kt:2211` | 二级页顶「全选」`Ui.kt:2735` | — | 抽屉与二级页复用同一 `SessionRow`，但**两条工具栏文案不一致**："已选 N" vs "已选 N 轮" |
| 模型切换 | 底栏「模型」chip `Ui.kt:1799-1830` | 用量弹窗「模型」行（只读）`Ui.kt:2486` | 模型弹层每行（读）`Ui.kt:960-1013` | — | — | 真入口只有 1 个；但**「推理」chip 与「模型」chip 用同一个图标** `Icons.Outlined.Psychology`（`Ui.kt:1749` vs `Ui.kt:1793`），视觉上两个 chip 无法区分 |
| 连接状态 | 抽屉底三色点 `Ui.kt:2124-2148` | 点状态点 →「服务器状态」弹窗 `Ui.kt:2160-2190` | 抽屉底行右侧 baseUrl `Ui.kt:2146` | 顶栏 status 行（流式中转圈）`Ui.kt:784-796` | 底栏 `StatusLine`（ui_notify）`Ui.kt:1531` / `NoticeBanner` `Ui.kt:1507` / `ErrorBanner` `Ui.kt:1547` / 空态「已连接 · 工作区 X」`Ui.kt:818` | **7 处**，其中 4 处可同时出现（截图 `01-hub-main.png`：顶栏无 status、底栏 ErrorBanner、抽屉绿点、空态文案互不相通） |
| 自动朗读 | 顶栏喇叭两态 `Ui.kt:773-779` | 每条消息「朗读」`Ui.kt:1310-1319` | — | — | — | 合理（全局开关 vs 单条触发），保留 |
| 工作目录 | 空态 CwdChip `Ui.kt:826-840` | 抽屉底「服务器设置」→ 默认工作目录 `Ui.kt:2320` | 工作区头路径 `Ui.kt:2344` | 服务器状态弹窗（无） | — | 3 处，且空态同时显示"已连接 · 工作区 /tmp/xxx"**文案**与 `/tmp/xxx` **chip**（`08-empty-state.png`）——同一字符串出现两次 |
| 返回 | `BackHandler`(抽屉) `Ui.kt:496` | `BackHandler`(二级页) `Ui.kt:2681` | 二级页 X 按钮 `Ui.kt:2705` | 设置页 ← 箭头 `Ui.kt:219` | **设置页无 BackHandler** | 见 P0-1 |
| 设置 | 抽屉底「服务器设置」`Ui.kt:2124`（整行进设置） | 状态点（进状态弹窗）`Ui.kt:2137` | 设置页内 3 个字段 + 字号 5 档 `Ui.kt:2115-2330` | — | — | 整行可点 + 内部小点可点，命中区 24dp（`Ui.kt:2135`）偏小 |

### 1.2 每屏可见元素计数（降噪基线）

| 屏 | 首屏可见的可交互元素 | 其中"同一动作的重复入口" | 证据 |
|---|---|---|---|
| 会话页（有消息） | 顶 4 + 消息动作 4×N + 底 chip 3–4 + 输入 3 = **约 22–26**（N=1） | 朗读 2、用量 2 | `20-session-msgs.png` |
| 抽屉（顶部） | 3 + 工作区头 3×M + 会话行 ×K + 导出 1 + 设置 1 = **约 20+** | 新对话 2、分享 2 | `06-hub-drawer-fresh.png` |
| 模型弹层 | 6 行 × (1 + 徽章) + 关闭 | — | `07-model-sheet.png` |
| 设置页 | 3 输入 + 5 字号 + 1 保存 + 返回 = 10 | 0 | `13-settings-page.png` |

### 1.3 懒加载矩阵（所有长列表 / 弹层 / 大文本）

| 列表/内容 | 现状 | file:line | 判定 | 建议 |
|---|---|---|---|---|
| 会话列表（抽屉） | `limit=50` 分页 + 5s 节流；进入二级页/多选/导出前才 `limit=1000` | `ViewModel.kt:194,260-276,285-300`；`Ui.kt:2039-2070`（LazyColumn + key） | **已经是对的** | 不改。可把 `FULL_SESSIONS_LIMIT=1000` 改成滚动到底增量（服务端需 offset 参数） |
| 抽屉每工作区预览条数 | 分档 3–7 + 当前工作区 +1 | `Ui.kt:2283-2295` | 已经是懒显示 | 不改 |
| **历史消息** | **一次性全量**：`a.history(session.id)` 默认 `limit=0` ⇒ 服务端返回**全部**消息；`readHistory` 还是 `fs.readFileSync` 整文件读 | 客户端 `ViewModel.kt:378`、`Api.kt:328`（审计开始时为 369/283；12:25 有并行 worker 改动这两个文件，行号已顺延，语义未变）；服务端 `pi-hub/src/server.mjs:360-366`、`src/sessions-index.mjs:138-139,178` | **P0（懒加载）** | 客户端先 `limit=60`（服务端已支持"取尾部 N"：`server.mjs:94` `out.slice(-limit)`），首屏只渲染最近 60 条，上滑到顶再拉更早。**注意**：现在服务端只有 `limit`（尾部 N），没有 `before/offset`，要支持"更早一页"必须同时给服务端加参数，否则只能来回拉大 limit |
| 消息列表渲染 | `LazyColumn(reverseLayout=true)` + `key=it.key` | `Ui.kt:1174-1203` | 对 | 不改 |
| 单条超长 Markdown | 一条消息的全部 block 在 `Column` 里**全部 compose**（非 lazy），仅按 block `remember` 缓存 AnnotatedString | `Markdown.kt:262-300` | 可接受（10k+ 字回答时首帧变慢） | 若要再压：把 block 列表改成 `LazyColumn` 或者超过 30 block 时"折叠中间部分"。**目前不建议做**（见 §4） |
| `toolResult` 大文本 | 展开后 `text.take(4000)` + `maxLines=60` | `Ui.kt:1492-1499` | 已经是截断 | 不改（截断即懒加载） |
| 模型表 | `a.models()` 在 connect 时**一次性全量**；弹层里 `LazyColumn` 分组 | `ViewModel.kt:195,205`；`Ui.kt:950-1013` | 渲染是懒的，**数据是全量** | 模型数 <100 无所谓；若到几百条，弹层加搜索框比加分页划算 |
| 命令表（slash） | `/v1/commands` 全量 + 客户端 5 min 缓存；候选只取前 8 条 | `ViewModel.kt:796-806`；`Ui.kt:1832-1836` | 对 | 不改 |
| 插件表 | 点「插件」chip 时**才**拉 `/v1/extensions` + 顺带再拉一次 `/v1/models` | `ViewModel.kt:1348-1365`；`Ui.kt:1020-1116` | 懒加载对，但**一次点击 = 2 个请求**，且 `Column(verticalScroll)` 而非 Lazy | 改成只拉 extensions；列表换 `LazyColumn`（插件 >20 时才有意义） |
| 二级页（工作区全部会话） | 全屏 overlay + `LazyColumn`，数据来自已载入的 `st.sessions` | `Ui.kt:2664-2748` | 对 | 不改 |
| 用量弹窗 | `computeStats(st.messages, st.models)` 每次打开 `remember(messages, models)` 全量重算 | `Ui.kt:2453` | 全量计算，但只在打开时 | 不改（成本 O(n)，n=消息数） |
| 待分享预览 | `st.sharePreview` 整段字符串塞进 `Text` + `verticalScroll`，**上限 420dp** | `Ui.kt:2757-2765` | 无截断，长会话会把整段 markdown 一次性放进一个 Text | 预览只取前 40 行 + 「共 N 字」 |
| TTS 分句 | `chunk(text, 3200)` 按标点切，逐条 `QUEUE_ADD` 入队 | `Tts.kt:127-150` | **已经是懒的**（边读边入队，不是一次性合成） | 不改 |
| 图片附件缩略 | `loadThumbnail(px=180)` + `inSampleSize` + `produceState` | `Attachments.kt:98-125`；`Ui.kt:1684` | 对 | 不改 |
| Markdown 内图片 | **完全不渲染**（`Markdown.kt` 无任何 image 处理，`![]()` 会被当普通文本/链接） | `Markdown.kt` 全文无 `image` 命中 | 功能缺失，不是懒加载问题 | 见 §4（本轮不列 P0/P1：参考 App 也只在有网搜时插图，我们无此需求） |
| 扩展/settings 页 | `verticalScroll` 整页；设置页 3 输入 + 5 字号 | `Ui.kt:213` | 内容少，不需要 lazy | 不改 |

---

## 2 P0

### P0-1 设置页没有 `BackHandler`，按返回键直接退出 App（实测）
- **file:line**：`Ui.kt:189-232`（`ConnectScreen`，只有 `IconButton(onClick = onBack)`，全文 `BackHandler` 仅 2 处：`Ui.kt:496`、`Ui.kt:2681`）
- **实测**：抽屉 → 服务器设置 → `input keyevent KEYCODE_BACK` ⇒ `mCurrentFocus` 从 `dev.pi.hub` 变成 `com.deepseek.chat`（切到上一个任务，App 被退到后台）。证据：命令输出记录在本轮日志、截图 `gest/41-hub-after-back-settings.png`。
- **建议**：`ConnectScreen(editing=true)` 内加 `BackHandler(enabled = editing) { onBack() }`；`editing=false`（首次连接页）保持系统默认。
- **验收**：设置页按返回 → `uiautomator dump` 里重新出现「会话列表」`content-desc`，`pidof dev.pi.hub` 不变；二级页/抽屉的返回仍各自关闭。

### P0-2 底栏 chip 行在真机上换行成 2 行，输入区被挤高（需求 4a 的直接反例）
- **file:line**：`Ui.kt:1711-1836`（`FlowRow` + 4 个 chip），`Ui.kt:1680`（附件行仍是 `horizontalScroll`）
- **实测**：会话页 4 个 chip（`ctx 28%` / `推理 低` / `ustc-dsf` / `插件`）在 1200px 宽下排成 `[ctx][推理][模型]` + `[插件]` 两行；chip 行占高 78dp×2 → 输入框被顶到 y≈2290。证据：`20-session-msgs.png`（两行）、`11-session-open.png`（`…stc-pool/ustc-dsf` 长别名时同样两行）。
- **参考 App**：`gest/ds_home.png` — 2 个 chip（深度思考/智能搜索）**固定放在输入框内部左下**，与 `＋`/语音同排，永不换行、不横滑。
- **建议（对齐 4a）**：把 chip 行改成**单行 `Row` + `horizontalScroll`**（`Modifier.widthIn(max=…)` 不换行），并把「模型」chip 文案从 `modelChipLabel()` 的 18 字符截断值改成**短名**（`ustc-dsf` 而不是 `…stc-pool/ustc-dsf`）+ 点开弹层显示全名；chip 数从 4 减到 3（把 `ctx` 并进「模型」chip 的副标题）。
- **验收**：1200px 宽 + 特大字号下 `uiautomator dump` 里 4 个 chip 的 `bounds.y` 相同（单行）；横滑能露出最后一个 chip（见 `GESTURE-REF.md` 阈值：≥26px 才滚动，<26px 仍是点击）；输入框顶边 y 比现在上移 ≥78dp。

### P0-3 消息气泡单击 = 进入整轮多选（点击语义被抢占，阅读时必然误触）
- **file:line**：`Ui.kt:1269-1276`（`onTurnClick` 传给 `MessageItem`）、`Ui.kt:1245-1250`（用户气泡 `.clickable { onTurnClick() }`）、`Ui.kt:1287-1292`（助手气泡同理）
- **实测**：按 300ms/700ms 任意时长点击消息 → 顶栏出现「已选 1 轮 / 全选 / 取消 / 生成分享内容」。证据：`21-turn-selection.png`、`gest/` 下 `hub_lp*` dump。
- **参考 App**：单击消息**无动作**；长按 400ms 才弹出上下文菜单（`gest/ds_lp800.png`：复制/选择文本/重新生成/喜欢/不喜欢/朗读/分享）。
- **建议**：改成 `combinedClickable(onClick = 无, onLongClick = 进入多选)`，或单击=折叠/展开工具行、长按=多选。至少不能单击即多选（会把"点一下看代码块/复制"这类自然动作全部变成选中）。
- **验收**：单击消息 dump 里不出现「已选 N 轮」；长按 ≥420ms 出现（阈值见 `GESTURE-REF.md`）。

### P0-4 打开会话 = 一次性拉全部历史（+ 服务端整文件同步读）
- **file:line**：客户端 `ViewModel.kt:378` `a.history(session.id)`；`Api.kt:328` `fun history(id, limit: Int = 0)`（行号以 12:25 的工作树为准）；服务端 `pi-hub/src/server.mjs:360-366`、`src/sessions-index.mjs:138-139`（`limit=0 ⇒ 全部`）+ `fs.readFileSync` 整文件
- **实测**：本机 308 个会话中，长会话打开时 `loadingHistory=true` 期间整页转圈（`Ui.kt:694-700`），消息数无上限。
- **建议**：客户端 `limit=60`；服务端加 `before=<entryId>`（或 `offset`）以支持"更早一页"；`readHistory` 改成从文件尾反向读（`readNBytes`）而不是整文件 parse。
- **验收**：打开 200+ 消息的会话，`/v1/sessions/:id/history` 响应条数 = 60，首帧 `loadingHistory` 时长比现在短 ≥50%；上滑到顶时再发一次 `before=` 请求且消息不重不漏（`key` 唯一，现已是 `it.key`）。

---

## 3 P1

### 3.1 常驻噪音 → 删 / 折叠 / 降级
| # | 元素 | file:line | 现状 | 建议 | 验收 |
|---|---|---|---|---|---|
| 1 | 每条助手消息尾部 4 个常驻图标（朗读/复制/分叉/用量） | `Ui.kt:1290-1345` | 每条消息固定 4 个 30dp 图标，N 条消息 = 4N 个可点目标（`20-session-msgs.png` 里 4 个一排） | 折叠为「复制 + ⋯」，其余进 `⋯` 菜单；或长按消息才浮出工具行（参考 App 做法，`gest/ds_lp800.png`） | 单条消息默认可见图标 ≤2；长按 400ms 后出现完整菜单 |
| 2 | 会话行第二行 preview | `Ui.kt:2622-2631` | 每行 2 行文字，抽屉首屏 7 行 = 14 行文本 | 降级：仅当前会话/长按时显示，或字号 11sp→10sp 且单行；参考 App 抽屉只有标题（`gest/ds_drawer.png`） | 抽屉首屏可见会话数 ≥10（现在 7） |
| 3 | 工作区标题下的完整路径小字 | `Ui.kt:2342-2350` | 每个工作区头 3 行（色块名 + 名称 + `/home/…`） | 保留（工作区是本 App 独有概念，路径是身份），但改 `maxLines=1` + 只在 ⋮ 菜单里给"复制路径"（已有 `Ui.kt:2397`） | 工作区头高 ≤72dp（现在 ≈90dp） |
| 4 | 模型弹层「推理」徽章 | `Ui.kt:986-997` | **6 个模型全部**带「推理」徽章 ⇒ 零信息量（`07-model-sheet.png`） | 只在**非全部**模型都支持时显示；或者反过来标记"非推理" | 该 provider 下全部支持时徽章消失 |
| 5 | 模型弹层「1.00M」上下文 | `Ui.kt:974-982` | 每行第二行都是 `1.00M`（6/6 相同） | 合并到弹层标题栏（"上下文 1.00M"）；不同值才逐行显示 | 弹层每模型 ≤1 行 |
| 6 | provider 原始 id | `Ui.kt:953-959` | 分组标题 `custom.nexavlinks-com` / `custom.ustc-pool` | 显示 `custom.` 之后的部分 + 末段去 `-com` | 分组标题 ≤18 字符或换行 |
| 7 | 插件弹层「启动参数」「来源」 | `Ui.kt:1064-1075`, `Ui.kt:1094` | 每次点开都显示 `启动参数：--mode, rpc, --no-extensions` / `来源：default`（`09-extensions.png`） | 折叠进"详情"（点整行进二级）或只在长按时显示；保留错误行 `Ui.kt:1045-1054` | 插件弹层首屏只显示 路径 + 状态点 + 错误；参数/来源在二级 |
| 8 | 空态「已连接 · 工作区 /tmp/xxx」+ 同值 CwdChip | `Ui.kt:813-840` | 同一路径字符串出现两次（`08-empty-state.png`，差 100px 上下） | 删掉文案里的"已连接 · 工作区 X"（连接状态已在抽屉点/错误 banner 上），只留 chip | 空态文本行数 3 → 2 |
| 9 | 错误 banner 常驻不自动消失 | `Ui.kt:1547-1566`（`ErrorBanner` 无 `LaunchedEffect` 定时）vs `uiNotice` 4s 自动清（`Ui.kt:717-721`） | 截图 `01-hub-main.png` 里 `pi failed to start: spawn_error` 一直挂着 | 8s 后自动降级为抽屉状态点红色 + 一条可回看记录；或成功后自动清 | 同类错误 8s 后横幅消失，状态点在抽屉里仍为红 |
| 10 | 顶栏流式 status 行（转圈 + 文案） | `Ui.kt:784-796` | 流式时顶部多出 17dp 一行 | 与底栏 chip 的 spinner 二选一（建议留顶栏，删底栏重复） | 流式时"生成中"字样只出现 1 处 |
| 11 | 设置页 1/3 屏的品牌块 | `Ui.kt:227-260`（64dp π 圆 + "Pi" + "连接你电脑上的 Agent"） | 编辑态（从抽屉进）也显示，占 y 300–600（`13-settings-page.png`） | `editing=true` 时删掉品牌块，只留标题栏 | 编辑态首屏能看全 3 个输入框 + 字号（现在要滚） |
| 12 | 字号 5 档换行 2 行 | `Ui.kt:2115-2330` | `跟随系统/小/标准/大/特大` 排成 2 行（`13-settings-page.png`） | 换 `FlowRow` 或改滑杆/单选 3 档 | 单行放得下 5 档 |
| 13 | 抽屉头部 3 行（开启新对话/新建工作区/搜索） | `Ui.kt:1983-1999` | 常驻 190dp；滚动后逐级收起（**行为正确**，已实测：滚回顶部会恢复） | 保留（这是设计），但把「新建工作区」挪进 ⋮ 或搜索行右侧图标，头部降到 2 行 | 抽屉首屏可见会话数 +1 |

### 3.2 去重（合并入口）
| # | 重复项 | file:line | 建议 |
|---|---|---|---|
| 14 | 「在此工作区新对话」两处（`+` 图标 + ⋮ 菜单项），同一 header 相邻 40dp | `Ui.kt:2362` / `Ui.kt:2373` | 删 ⋮ 里的那一项（`+` 已在可视区） |
| 15 | 分享/导出 5 处文案不区分粒度 | `Ui.kt:2120, 2388, 2243, 2658, 2768` | 统一术语：`导出 HTML`（单会话）/`分享选中 N 条`/`分享此工作区`；抽屉底那行改成「导出当前会话 HTML」 |
| 16 | 同一路径三处显示（空态文案、空态 chip、抽屉设置行右侧 baseUrl、工作区头 path） | `Ui.kt:818, 826-840, 2146, 2344` | 空态删文案（见 #8）；其余保留（用途不同），但抽屉设置行的 baseUrl 改成 host-only（`<lan-ip>`，去掉 `:6768`？——不建议：端口是连接要素，保留） |
| 17 | 「推理」chip 与「模型」chip 同图标 | `Ui.kt:1749` / `Ui.kt:1793`（都是 `Icons.Outlined.Psychology`） | 模型 chip 换 `Icons.Outlined.Memory`/`AutoAwesome`；两个 chip 一眼可分 |
| 18 | 两条多选工具栏文案「已选 N」（会话）vs「已选 N 轮」（轮次） | `Ui.kt:2211` / `Ui.kt:2645` | 保留区分（对象不同），但把会话侧改成「已选 N 个会话」 |
| 19 | Token：设置页**明文**，状态弹窗**掩码** | `Ui.kt:2290-2300`（`OutlinedTextField` 无 `PasswordVisualTransformation`）/ `Ui.kt:2168-2172`（掩码） | 设置页默认掩码 + 眼睛切换；`13-settings-page.png` 里 token 全明文 | 
| 20 | 「用量统计」3 处（ctx chip、消息图标、弹层标题）——同一对话框 | `Ui.kt:1723` / `Ui.kt:1330` / `Ui.kt:2451` | 保留（3 条路径都自然），不改 |

---

## 4 不改/不值得改

1. **顶栏 4 元素（☰ / 标题 / 朗读两态 / +）** —— 与参考 App 逐一对齐（`30-ds-launch.png` 的 ☰/标题/静音喇叭/＋ vs `20-session-msgs.png`）。不改。
2. **抽屉即会话列表（ModalNavigationDrawer + 312dp）** —— 与参考 App 一致（`gest/ds_drawer.png`）。不改。
3. **用 `AlertDialog` 而不是底部 sheet** —— 参考 App 的上下文菜单也是锚定式 popup（`gest/ds_lp800.png`），不是可拖拽 sheet；两侧都没有"拖拽关闭"的弹层，所以"弹层内拖拽关闭"没有对齐对象（详见 `GESTURE-REF.md` 手势 4）。不改。
4. **附件行用 `horizontalScroll`（`Ui.kt:1680`）** —— 附件是"多张缩略图"天然横向溢出，横滑正确；chip 行不该照抄这个模式（chip 是固定 3–4 个，应该"全部可见"，见 P0-2）。
5. **会话行 preview 保留 11sp 单行（若 #2 只降到单行）** —— 我们的会话标题经常是长 prompt 截断，preview 实际承担"区分两个同名会话"的功能；参考 App 没有这个问题（标题短）。**不值得为了对齐而删**，只降密度。
6. **工作区概念（色块 + 路径 + 折叠 + ⋮）** —— 参考 App 完全没有这一层；这是本 App 的核心差异功能，不参与"去重降噪"折算。只按 #3/#14 微调。
7. **「分叉会话」按钮 / 「工具输出」折叠行 / 推理块折叠** —— 参考 App 无对应功能，属于 agent 客户端必需信息；已是折叠态（`Ui.kt:1454`、`Ui.kt:1374-1410`），保留。
8. **`MarkdownText` 非 lazy 的 block 渲染（`Markdown.kt:262`）** —— 实测长回答（>8k 字）滚动不 jank（上一轮 gfxinfo：本版 jank 8.8–12.5%），改成 block 级 LazyColumn 会引入嵌套滚动与测量问题，收益不抵风险。不改。
9. **抽屉头部滚动收起（`Ui.kt:1946-1975`）** —— 实测滚回顶部会恢复（`gest/39-hub-header-collapsed.png` / `gest/40-hub-header-backtop.png`），不是 bug。不改。
10. **用量弹窗 12 行 StatRow（`Ui.kt:2451-2517`）** —— 数据全部来自服务端 `/stats`，滚动一屏内，参考 App 无此功能。只建议把"轮数/输入/输出/总 tokens/费用"留在首屏（已经是），其余不动。

---

## 5 证据

### 5.1 截图（本轮，`/tmp/pi-hub-ui-r3/`）
| 文件 | 内容 | 支撑的判断 |
|---|---|---|
| `01-hub-main.png` | 会话页（键盘展开）+ 常驻错误 banner | §1.1 状态 7 处、P1#9 |
| `02-hub-nokb.png` | 收键盘后的会话页 | 基线 |
| `03-hub-drawer.png` / `04-hub-drawer-top.png` / `05-hub-drawer-top2.png` | 抽屉已滚动（头部收起为只剩搜索） | §3.1#13（行为正确） |
| `06-hub-drawer-fresh.png` | 抽屉顶部三行齐全 | §1.1 新对话 4 处、分享 2 处 |
| `07-model-sheet.png` | 模型弹层：6 模型全带「推理」+ 全 `1.00M` + provider 原始 id | P1#4/#5/#6 |
| `08-empty-state.png` | 空态：「已连接 · 工作区 /tmp/…」+ 同值 chip | P1#8、§4#6 |
| `09-extensions.png` | 插件弹层：启动参数 + 来源 | P1#7 |
| `10-drawer-session-select.png` | 会话多选工具条「已选 1 / 全选 / 取消」 | §1.1 多选 |
| `11-session-open.png` | 长别名模型导致 chip 换行 | P0-2 |
| `12-usage-dialog.png` | 用量统计 12 行 | §4#10 |
| `13-settings-page.png` | 设置页：品牌块占 1/3、token 明文、字号 2 行 | P1#11/#12/#19 |
| `14-add-workspace.png` | 新建工作区弹窗 | 基线 |
| `16-workspace-menu.png` | 工作区 ⋮ 菜单 5 项（含与 `+` 重复的"在此工作区新对话"） | P1#14 |
| `17-workspace-overlay.png` | 二级页（只有 X，无返回箭头） | §1.1 返回 |
| `20-session-msgs.png` | 4 个 chip 换行 2 行 + 每条消息 4 个常驻图标 | P0-2、P1#1 |
| `21-turn-selection.png` | 单击消息 ⇒ 「已选 1 轮」工具条 + 蓝框 | P0-3 |
| `22-hub-state.png` | 抽屉滚动 + 会话高亮 | §3.1#2 |
| `gest/39-hub-header-collapsed.png` / `gest/40-hub-header-backtop.png` | 抽屉头部滚动收起 / 滚回恢复 | §4#9 |
| `gest/41-hub-after-back-settings.png` | 设置页按返回后应用已退到后台（前台是 DeepSeek） | P0-1 |
| `30-ds-launch.png` | 参考 App 会话页：顶栏 4 元素 + 消息动作行 + 输入框内 2 chip | §4#1、P1#1 对照 |
| `gest/ds_home.png` | 参考 App 空态：无建议 chip、chip 在输入框内 | P0-2 对照 |
| `gest/ds_drawer.png` | 参考 App 抽屉：只有搜索框 + 按月分组 + 单行标题 | P1#2、§4#2 |
| `gest/ds_lp800.png` | 参考 App 长按消息的上下文菜单 | P0-3、§4#3 |

### 5.2 代码引用汇总（本次审计实际读过的行）
- `Ui.kt:496, 566-620`（MainScreen 装配与 BackHandler）、`745-796`（ChatTopBar）、`799-840`（EmptyState）、`936-1018`（ModelSheet）、`1020-1116`（ExtensionsSheet）、`1135-1203`（MessageList）、`1205-1360`（MessageItem）、`1374-1418`（ReasoningBlock）、`1426-1505`（ToolRow/ToolResultRow）、`1507-1566`（两个 banner）、`1588-1644`（CommandSuggestions）、`1646-1916`（InputBar）、`1918-2190`（DrawerContent）、`2215-2282`（三条工具栏）、`2283-2295`（预览分档）、`2297-2416`（WorkspaceHeader）、`2451-2532`（UsageDialog）、`2534-2570`（AddWorkspaceDialog）、`2572-2637`（SessionRow）、`2639-2662`（TurnSelectionToolbar）、`2664-2748`（WorkspaceSessionsOverlay）、`2751-2794`（SharePreviewDialog / 文案映射）
- `ViewModel.kt:186-230`（connect：sessions/models/thinking 一次拉全）、`255-320`（refreshSessions 分页+节流、loadAllSessions）、`340-380`（openSession：`history()` 全量）、`796-806`（refreshCommands 5 min 缓存）、`1348-1365`（refreshExtensions 双请求）、`1637`（`SESSIONS_PAGE=50`）
- `Api.kt:328`（`history(limit=0)`）
- `Markdown.kt:254-300`（block 级 compose + 缓存）
- `Attachments.kt:66-125`（图片下采样 / 缩略图）
- `Tts.kt:56-150`（分句入队）
- 服务端（只读）：`pi-hub/src/server.mjs:68-94, 356-366`、`pi-hub/src/sessions-index.mjs:138-179`

### 5.3 行号与工作树状态（重要）

审计期间（11:54–12:25）**有并行 worker 在同一工作树改代码**：`app/src/main/java/dev/pi/hub/Api.kt`（+233 行）、`ViewModel.kt`（±175 行）在 12:25 落地，`git status` 显示为 ` M`。我**没有**改任何源码，本报告引用的是这两个文件改动后的行号（`Ui.kt`、`Markdown.kt`、`Tts.kt`、`Attachments.kt` 未变）。若后续再变，请按符号名（`history()`、`openSession`）搜索而不是按行号。

### 5.4 本轮**没有**验证的事（避免误读）
- 没有测「设置页字号 5 档在特大字号下是否裁切」以外的布局回归（上一轮已覆盖）。
- `history` 分页的收益（首帧耗时）没有实测——只给了"响应条数 = 60"这类可验收的判据。
- 参考 App 的登录/隐私弹窗：本轮启动即有会话（已登录），没有出现隐私弹窗，未做任何登录动作。

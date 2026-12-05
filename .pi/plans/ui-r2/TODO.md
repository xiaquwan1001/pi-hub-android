# TODO: pi-hub-android UI 第二轮（2026-12-04 23:0x 由上一轮 L0 整理）

> **状态（2026-12-05 10:20）：13 项已全部落地**；第三轮又做掉「流式合批 + 两处视觉糙点」（见 `REPORT.md` 第三轮）。
> 下一轮只剩：冷启动（已论证不是回归，无收益）。流式三件（合批/拆 flow/Markdown 增量）已在第三轮做完。
> 两处结论被实测改写：§1 崩因 = 服务端 id 重复（不是客户端 key 字面量）；§6 流式 CPU 没降（动画滚动/Markdown 解析都不是主因）。
> ~~下一轮只剩三件：流式重组优化、冷启动 +100 ms 定位、两处视觉糙点。~~（第三轮已完成合批与两处视觉；冷启动已论证无回归）



> 来源：用户 10 条需求 + 上一轮我（L0）自查的 3 条小偏差。**下一轮请按本文件执行**，不要重新调研已给证据。
> 仓库：`/home/xuqianhui/pi-hub-suite/pi-hub-android`（HEAD `2f8e992`，工作树干净，已装到真机）
> 服务端：`/home/xuqianhui/pi-hub-suite/pi-hub`（v0.2.0，systemd 用户服务在跑，`gate.sh --all` 绿）

## 0. 环境与硬约定

- 构建：`export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk`
  `build-slot run pi-hub-android:<任务> --jobs 8 -- $HOME/.gradle/wrapper/dists/gradle-8.14.3-bin/*/gradle-8.14.3/bin/gradle :app:assembleDebug`（禁手写 -j）
- 真机：`adb -s MDX5T20730009849`（华为，**独占**；`adb devices` 出现别的 serial 先停下问用户）。所有 adb 必须 `-s`。
  截图 `exec-out screencap -p > /tmp/pi-hub-ui-r2/NN-xxx.png`；控件坐标 `uiautomator dump` + `input tap`；长按 `input swipe x y x y 800`。
- 每个视觉改动都必须**装包截图自查**，不许只报「构建通过」。
- 回报里每个数字后面附命令（上一轮有子代理把「截断 4 条」自报成「3 条」）。

## 1. 会话列表闪退（已定位，别按「全量加载 OOM」查）

**证据**：`adb logcat -d -b crash` → 22:42 连续 3 次
`java.lang.IllegalArgumentException: Key "transcript" was already used. If you are using LazyColumn/Row please make sure you provide a unique key for each item.`
（该版本是子代理中间产物；HEAD 源码里已无 `transcript` 字样。HEAD 重建后开抽屉连滚 20 次：**0 崩溃**，PSS 固定 103 MB，Java heap 12.6 MB）

**结论**：崩因是 **LazyList 重复 key**，不是全量加载。但用户要的懒加载仍要做（省内存/省流量/冷启动快），两件事分开验收：
1. 全仓 Lazy key 唯一性收口：抽屉统一 `ws-<path>` / `s-<id>` / `more-<path>`，二级页 `wsall-<path>-<id>`，消息列表保持 `msg.key`；加一条静态检查（grep 所有 `item(key =`/`items(key =` 的字面前缀，输出清单人查）。
2. 抽屉分页：`GET /v1/sessions?limit=&before=` 已支持（每页 50，`before=updatedAt`），首屏只拉 1 页；`onOpen`/长按分享/进入二级页时才补拉全量（导出与「查看全部」需要）。
3. 验收：adb 连滚 30 次不崩 + `logcat -b crash` 计数为 0 + 冷启动首屏时间（`am start -W` 的 TotalTime）与分页前后对比。

## 2. 抽屉头部随滚动逐级收起

现状：抽屉顶部固定三行（`开启新对话`/`搜索`/`新建工作区`）+ 底部固定 3 行（自动朗读/导出/服务器设置），会话可视区被压缩（见 `/tmp/heat-01-drawer.png`）。
要求（从上到下）：`开启新对话` → `新建工作区` → `搜索历史对话`，滚动时**从下往上逐级收起**，最终只留搜索行常驻。
URL 建议：`LazyListState.firstVisibleItemScrollOffset` 阈值驱动 `AnimatedVisibility`（或 `nestedScroll` + 非 pinned 的搜索栏），不要整页重建。
验收：滚到第 10 条时截图只剩搜索行；回滚到顶三行复原。

## 3. 连接状态挪到底部 + 三色点

- 顶栏去掉绿色「已连接」字样（`Ui.kt` 里 `已连接` 文本）。
- 底部「服务器设置」行左侧加状态点：**绿**=ok（`serverOk && 无重连中`）、**黄**=检查中/重连中（`checking` 或 SSE 断开重试窗口）、**红**=离线/鉴权失败。
- 点一下该行可弹出简短状态（baseUrl、token 掩码、最近错误）。
验收：拔掉/打开飞行模式后 30 s 内变红，恢复后变绿（截图两张）。

## 4. 主界面工作目录改成可交互按钮

- 现在「工作目录」是一行静态文本（`st.cwd` 展示处）。改成按钮：点开下拉，列**最近使用过的目录**（新增 `Prefs.recentCwds`，最多 8 条，去重按最近使用倒序；来源：打开会话的 `cwd`、新建对话选的 cwd）。
- 选中即切换当前工作区（复用 `vm.selectWorkspace`），并保留「手动输入路径」入口。
验收：截图下拉列表；选一个后新会话的 cwd 正确（服务端 `GET /v1/sessions` 里能看到）。

## 5. 自动朗读开关挪到对话右上角

- 从侧边栏移除该行；放到会话页顶栏 `+`（新建对话）左边，图标按钮（开/关两态，`Icons.Outlined.VolumeUp` / `VolumeOff`），点击切 `vm.toggleAutoRead()`。
验收：截图两态；侧边栏不再有该行。

## 6. 发热（证据先行，别凭感觉改）

已测（HEAD，抽屉开启）：
- 空闲 0.0% CPU、PSS ~99 MB；连续 20 次甩滚期间 `top -b -n 1` 采样 **21.4 / 25.0 / 0.0 %**；温度 49.46 → 49.66 °C（几乎不变）。
- 后台轮询不失控：5 s 心跳看门狗、30 s lease、4 s banner 计时，均为常量。

按嫌疑排序去查（每项都要给「改前/改后同一测量」的数字）：
1. `Ui.kt:751` `MessageList` 的 `LaunchedEffect(st.messages.size, last.text.length, …)` 里 `animateScrollToItem(0)` —— **流式每 token 一次动画**，最像发热源。改成：仅当用户已贴底时用 `scrollToItem(0)`（非动画）或按 100 ms 节流。
2. `MarkdownText` 每次重组重新解析整段 markdown → `remember(text, streaming)` 缓存解析结果，或按段落做 `key` 分块。
3. 抽屉 `buildWorkspaceGroups` 对 1000+ 会话 filter+sort（`st.sessions` 一变就重算）→ 用 `derivedStateOf`/`remember` 并只对当前渲染需要的前 N 条排序（配合第 1 项分页后自然缓解）。
4. `refreshSessions()` 有 7 个调用点，检查是否有「每轮 settled 都全量拉 200 条」的浪费 → 改成增量或节流 ≥5 s。
5. 测量方法：`adb shell top -d 1 -n 30 -o PID,%CPU,ARGS | grep dev.pi.hub`（流式 1 分钟）+ 温度前后；`dumpsys gfxinfo dev.pi.hub framestats` 看掉帧。**不要用 5G 跑长测**，走 Wi-Fi。

## 7. 工作区内会话缩进

工作区头不缩进；其下会话行（含「查看全部 N 个会话 ›」）左内边距 ≥24 dp，形成层级。验收：截图对比。

## 8. 折叠控制从 ⋮ 挪出来

- 工作区头右侧：`+`（新建会话）旁边加折叠箭头（展开 ▼ / 折叠 ▶），点击折叠该组，状态持久化 `Prefs.collapsedWorkspaces`（StringSet）。
- ⋮ 菜单里删掉折叠相关项（当前菜单没有折叠项，别有重复）。
验收：折叠后截图 + 杀进程重进仍折叠。

## 9. 跟随系统深浅色 + 可选字号

- `Theme.kt`：用 `isSystemInDarkTheme()` 提供亮/暗两套 `PiColors`（现在疑似硬编码浅色），并补充暗色下 banner/代码块/描边对比度。
- 字号：设置页加「字号」四档（跟随系统 / 小 / 标准 / 大 / 特大），存 `Prefs.fontScale`；实现用 `CompositionLocal` 自定义倍数乘到 `sp`（**不要**用 `LocalDensity` 整体缩放，会连 dp 一起放大）。同时支持系统字体大小变化（`fontScale` 变化时重算）。
验收：亮/暗两张截图 + 三档字号各一张（正文行高不裁切）。

## 10. 底部栏加两个按钮

在「推理强度」旁加：
1. **模型/网关切换**：复用 `GET /v1/models`（按 `provider` 分组，显示 `name` + 上下文窗口 + 是否 reasoning），点击 `POST /v1/sessions/:id/model` 切换；显示当前模型别名（如 `custom.ustc-pool/ustc-dsf`）截断。
2. **查看已生效插件**：需要**服务端新增**一个小路由（记在 §12）：
   `GET /v1/extensions` → `{extensions:[{path, ok, error?}], extras:["..."]}`。
   客户端弹列表显示实际加载的扩展（hub 用 `--no-extensions -e <paths>` 启动，生效列表就是 `PI_HUB_EXTENSIONS` 解析结果 + 是否加载成功）。
   **在服务端路由上线前**，客户端可先用 `GET /v1/commands` 的 `source=="extension"` 条目兜底并标注来源。
验收：截图两个弹层。

## 11. 上一轮自查的 3 条小偏差（顺手修）

1. 工作区 ⋮ 的 `DropdownMenu` 视觉锚点错位（浮在第一个工作区附近，内容却是被点那组的）→ 用 `Box{ IconButton; DropdownMenu }` 正确锚定到各自 ⋮。
2. 「查看全部会话」二级页同时有返回箭头和 X → 保留一个（X）、返回箭头改语义或删除。
3. 流程：回报里的数字必须附命令（见 §0）。

## 12. 需要服务端配的小改动（服务端仓 `/home/xuqianhui/pi-hub-suite/pi-hub`）

1. 新增 `GET /v1/extensions`（§10.2）：返回当前实例实际加载的扩展路径与加载结果。
   实现提示：`src/pi-args.mjs` 的 `extensionPaths()` 已是唯一真源；「是否加载成功」可从 pi stderr 里 `Failed to load extension` 判定，或懒探测（`GET` 时对每个路径做 `fs.existsSync`）。
2. 若做 §6.4 的增量刷新，评估 `GET /v1/sessions` 是否要支持 `since`（按 `updatedAt` 之后的增量）；当前 `limit/before` 只够分页。
3. 服务端改动仍需跑 `bash .pi/plans/hub-gaps/gate.sh --all`（四条 lane），并补一条 smoke 断言。

## 13. 建议的批次划分（下轮可直接照此派 lane）

| 批次 | 内容 | 互斥边界 | 验收 |
|---|---|---|---|
| B1 | §1 分页+Lazy key 收口、§6 发热（1、2 项） | `ViewModel.kt`、`Api.kt`、`Ui.kt`(MessageList) | adb 连滚 30 次不崩 + 流式 CPU 采样前后对比 |
| B2 | §2 头部收起、§3 状态点、§5 朗读按钮、§7 缩进、§8 折叠 | `Ui.kt`(SessionDrawer/WorkspaceHeader) | 每项一张截图 |
| B3 | §4 工作目录按钮、§9 主题/字号、§10 模型与插件按钮、§11 两处小偏差 | `Ui.kt`(ChatScreen/Settings/Theme.kt)、`Api.kt`(Prefs) | 亮/暗 + 字号 + 两个弹层截图 |
| B4 | §12 服务端 `/v1/extensions` + smoke | 服务端仓独立 | `gate.sh --all` 绿 |

B1/B2/B3 都在同一文件里 ⟹ **必须串行**（同仓单写者）；B4 在另一个仓，可与 B1 并行。

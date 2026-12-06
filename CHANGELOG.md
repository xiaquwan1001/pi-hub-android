# 变更记录（pi-hub-android）

> 一个 tag = 一个可安装版本；`v*` tag 会触发 CI 出**签名 release APK** 并挂到 GitHub Release
> （资产名 `pi-hub-android-<tag>-release.apk`，见 `.github/workflows/ci.yml`）。
> `versionCode` 单调递增、`versionName` 与 tag 同名（去掉 `v`）——两者都在 `app/build.gradle.kts` 里。
> 版本号对不上时以**本文件 + tag** 为准：先改 `versionName/versionCode`，再打 tag。

## v0.11.1 — 2026-12-06（versionCode 14）

**「添加地址」预览与真实落盘对齐**
- v0.11.0 的坑：输入框下的「将使用 …」预览只用 `normalizeBaseUrl`，没套上「端口」框，
  于是输入 `10.1.2.3` 预览成 `http://10.1.2.3`、实际却存成 `http://10.1.2.3:9000`。
  现在预览/去重判断都走 `withDefaultPort`（真机 P40 Pro 复验：端口 9000 时预览是
  `将使用 http://10.1.2.3:9000`）

## v0.11.0 — 2026-12-06（versionCode 13）

**端口单独配（用户反馈：端口应该像 IP 一样能配）**
- 设置页新增「端口」输入框（默认 6768）：新增/编辑地址时**没写端口的 http 地址**自动套上它，
  不用再把端口和 IP 一起抄；`https` 地址不动（443 由 scheme 隐含，硬塞 `:6768` 会打不开 Funnel/反代）
- 改端口会同步更新列表里**正用着旧默认端口**的地址（`hostAddresses` + 生效地址），并重连；
  别的端口、`https://host` 一律不动 —— 判据是纯函数 `portOf`/`withPort`（单测 5 组）
- 首次连接页也给端口输入框；非法输入（0 / >65535 / 非数字）在界面上直接标红且不落盘

## v0.10.1 — 2026-12-06（versionCode 12）

**配对与地址三处新手卡点（真机 V2454A 反馈）**
- 配对失败不再把 OkHttp 原文（`failed to connect to /1.2.3.4 (port …) from … after 12000ms`）
  甩给用户：超时/链路中断折成中文短句 + 当前地址；开始配对时清掉上一次「保存并连接」的旧红字，
  卡片与底部横幅同文案只渲染一处（同一条错误不再出现两遍）
- 地址列表每行加「编辑地址」：行内改完原地替换（改的是生效地址就重连），不再逼用户「删掉再加」；
  只剩一个地址时也能改（删除仍禁用）
- 「添加地址」输入框实时显示归一结果「将使用 http://…」（只输 IP 会自动补方案）和
  「这条已经在列表里」；`normalizeBaseUrl` 折叠重复/混排方案（`http://http://x` → `http://x`，
  混排里含 https 按 https）、大小写归一（`HTTP://x` 不再被补成 `http://HTTP://x`）
- 地址测速超时按 scheme 分档：https（Funnel/反代）6 s 连接 / 12 s 整体，不再把光 TLS 握手就要
  2.5–4.2 s 的公网地址判成「超时」（真机实测：Funnel 入口现在读得出 2881 ms）

## v0.10.0 — 2026-12-06（versionCode 11）

**设置页「从服务器获取可用地址」（对齐服务端 `/v1/reach`）**
- 设置页地址区新增「从服务器获取可用地址」：拉服务端 `/v1/reach`，把**实测可用**的地址逐条列出（局域网 / Tailscale），
  一点「添加」就进地址表并自动测速；不需要用户去电脑上抄 `hostname -I` / `tailscale ip -4`
- 过滤规则收在纯函数 `suggestReachAddresses`（只留 `usable` 且非回环、与已有地址去重、保持服务端难度顺序），
  单测 5 条；`reachModeLabel` 负责中文短标签
- 服务端只监听回环时，展示它的 `nextStep`（USB `adb reverse` / `tailscale serve` 两条路），而不是干巴巴一句「没有新地址」
- 旧服务端（无 `/v1/reach`，< 0.10.0）→ 明确提示「升级 pi-hub 后重启」，不当作网络故障

## v0.9.0 — 2026-12-06（versionCode 10）

**教程屏：从易到难（对齐服务端首次部署文档）**
- 五个网络场景加难度标签（简单/中等/较难）并按「同一 WiFi → 手机热点 → Tailscale → USB（adb reverse）→
  公网反代/Funnel」排序；标题改成「从易到难：不同网络下怎么接、怎么配对」
- 公网场景补 `tailscale funnel --bg http://127.0.0.1:6768`，并区分 Serve（只在 tailnet 内）与
  Funnel（挂公网）的安全边界：先把 Serve 跑通、确认 TOTP/访问控制再开 Funnel
- 顺序与服务端 `docs/FIRST-RUN.md`、网页教程 `/tutorial.html` 的 §1–§5 一致

## v0.8.0 — 2026-12-06（versionCode 9）

**会话操作（r11）**
- 点击自己发出的消息可折叠成一行（行尾「…」提示），再点展开；折叠态随滚动回收不丢，切会话重置
- 长按自己的历史发言「编辑并发送」：气泡内联编辑器预填原文，发送后在该条上 fork 出新分支会话并立即发出
  （复用 pi 的 fork 语义；老会话没有 entryId 会明确提示不支持）
- 会话列表三态：进行中=转圈、完成未读=绿点（本地已读时间判定，打开或当前会话结束时写已读）、
  异常退出=红点（服务端 `lastStatus` 由会话文件尾部判定：error / aborted / 尾部停在工具结果）
- 往上翻加载更早历史时按消息 key 锚定滚动位置，不再跳变到新加载的内容；顶栏的 `cwd·model·status`
  副行与底部常驻状态行移除（自动朗读入口移到抽屉菜单，错误/警告横幅保留）

**交互手感（r10）**
- 输入草稿按会话隔离：每个会话（含项目里的空会话）各自留一份未发送文本；新会话窗口按工作区留草稿；
  切会话即换副本，发送即清，停止回填也落到当前会话；重启后仍在（`Drafts.kt` / `Prefs.drafts`）
- 发言后焦点回到底部：发送后输入框重新获焦、键盘保持，列表强制拍回最新一条
- 跟随滚动只认「贴底」：阈值 64→32px，用户上滑看历史时新输出不再把视图拽走；只有贴底或用户自己发言才跟随
- 执行中可发送：发送键与停止键并存（不再互斥）；执行中发送走服务端 follow-up 队列，提示「已排队」，
  不打断当前回合；排队失败/超时把文字回填输入框

**其他（r10 同批）**
- 一主机多地址：设置页可加多个地址（校园网 / Tailscale 公网 / Tailscale 内网），逐地址测速、显示延迟、
  手动选用或「自动选最快」（1.5× 防抖）；切地址后当前会话自动重订阅事件流
- 已配对后设置页只显示「已配对 · 设备名」一行，配对码输入藏到「重新配对」之后
- 字号：「跟随系统」开关 + 单行横滑档位（小/标准/大/特大/特大+）
- 未命名会话标题显示第一条用户发言（超 40 字省略），不再露出会话 id
- 会话列表新鲜度：回到前台立即刷新 + 前台 20s 轮询（全量档 60s），工作区按全局最新活动排序
- 会话长按菜单：去掉重复标题/路径，分享与删除独立成项，多选收进菜单；删除有二次确认

## v0.7.0 — 2026-12-06（versionCode 8）

会话打开变快（本地缓存 + 增量往上翻）、宽表格横滑、过程折叠三处入口、流式不再自动折叠。
对应服务端契约：`pi-hub v0.7.0` 的 `GET /v1/sessions/:id/history?limit&before`（`hasMore/total/nextBefore`，
页边界对齐 user 消息；游标失效 → `409 stale_history_cursor`）。

**会话加载（P0）**
- 首屏仍只拉最新 60 条，但服务端现在支持 `before` 游标：往上翻到「加载更早」时**只拉一页并插到列表前面**，
  不再 `limit=0` 全量重拉。更早一页的 key 落在已有 key 之下（`planOlderKeys`）⇒ 已有条目的 key 不变，
  LazyColumn 不重建，展开状态与滚动位置都不跳
- 往上翻到列表顶部会自动拉下一页（`nearTop`），按钮保留作兜底
- 老服务端（无 `hasMore`）或游标失效（压缩/分叉）⇒ 自动退回全量重拉，行为与旧版一致

**会话本地缓存（P0）**
- 打开过的会话缓存在 `filesDir/history-cache/<id>-<hash>.json`（服务端原始消息 + `hasMore/total`）；
  再次打开**先出缓存内容**，再后台拉最新一页，按重叠 `entryId` 合并（缓存的更早部分保留）
- 设置页新增「本地缓存会话」：开关（关掉同时清空已缓存内容）+ 自动清理档位（不自动清理 / 7 天未用 / 30 天未用）
  + 立即清理 + 用量（会话数 / 占用 / 最旧天数）。淘汰按缓存文件 mtime（= 最后一次打开）判，不是会话 updatedAt
- 拉最新失败但有缓存时，列表照常显示缓存内容，只加一行橙字说明（不再整屏报错）

**表格渲染（P1）**
- 宽表格改成**横向滚动**：每列按内容量宽度（`TABLE_CELL_MIN..MAX` + 实测文本宽度），整表包在 `horizontalScroll` 里；
  不再 `weight(1f)` 平分宽度（窄屏曾把中文挤成一列一字）
- 列不足补空、超出表头列数的格子并进最后一列（不丢内容）

**过程折叠 / 流式稳定（P1）**
- 思考正文本身可点收起；过程组底部新增「收起过程」——不用再翻回标题行（`ProcessItem` 三处入口）
- 流式光标内联到最后一段正文（`▍` 不再单独占一行：流式结束时整行消失会让下面全部上移）
- 运行中自动展开过的过程组、自动显示过的思考正文，**流式结束时不再自动折叠**（避免阅读中被顶飞）；
  收起只由用户点

**测试与门禁**
- 新增 `HistoryPagingTest`（13 条）：`mergeNewestPage` 重叠/无重叠/缺 id、`planOlderKeys` 单调与唯一、
  `cacheExpired` 档位、`cacheFileName` 安全字符与撞名
- `check-ui.sh` 新增 22~27 六组静态检查（表格横滑/分页契约/缓存开关与清空/折叠入口/光标内联/单测覆盖）
- 真机验收：`.pi/plans/mobile-r10/DEVICE-VERIFY.md`（ELS-AN00，含分页 60→92、离线缓存、表格横滑 613px 位移）

## v0.6.0 — 2026-12-06（versionCode 7）

跨端一致性修复（按 `.pi/plans/consistency-audit/AUDIT.md` 的 P0/P1）。对应提交：`0a2c47f`。

**新功能**
- 会话长按菜单补齐成与网页同构 5 项：重命名（新 `RenameSessionDialog`）/ 复制为新分支 / 导出会话 /
  压缩上下文 / 多选 —— 之前只有「多选（分享/删除）」1 项
- 工具卡补「完成 · 耗时」「失败」红与参数段：`toolResult` 带 `isError`，工具行透传
  `durationMs/isError/toolArgs`，正文分「参数 / 输出」两段（真机实测 完成·22ms / 1.0s / 1m48s、失败·85ms）
- 顶栏补副行 `cwd · model · status` + 连接状态点
- 会话行显示相对时间（`formatTimeRel` 纯函数 + `FormatTimeTest`）
- 思考块补「N 字」；列表滚动时触点菜单自动关闭

**视觉/文案对齐**
- 深色 token 换成与网页同一套：bg `#0f1115` / surface `#151922` / surfaceVariant `#1b2130` /
  line `#262d3b` / accent `#5aa9ff` / danger `#ff6b6b`
- 推理强度 7 档改为 `关 / 极简 / 低 / 中 / 高 / 极高 / 最大`（与网页 `web/model.js` 同一张表）
- 文案统一：缓存命中 / 速率 / 思考过程

**验收**：`check-ui.sh` 21 条断言 0 失败（17–21 各用坏样本证红后还原）；`assembleDebug` + `testDebugUnitTest`
通过；真机 release 同签名覆盖安装（配对保留）；套件根 `gate.sh --lane all` PASS。

## v0.5.0 — 2026-12-06（versionCode 6）

「过程」折叠 + 路径联想 + 统一触点菜单 + 使用教程屏。客户端侧共 6 个提交：
`ce16403` `9dfd5a9` `d216f6e` `a78053f` `9d9ec62` `70a4831`。

**新功能**
- 思考 + 中间工具调用折叠成一个「过程」标签，正文汇报在标签外（`ce16403`，单测 `ProcessGroupTest.kt`）
- 路径选择：`~` 缩写、两行候选（末段加粗 + 缩写父目录）、`PathField` 输入联想
  （服务端 `GET /v1/workspace?path=…&list=1` 一级列举，404/403/401/超时分别退化本地候选）、
  纯函数 `shortenPath/pathDisplayLabel/resolveHomePath/localPathSuggestions`（单测 15 条）（`9d9ec62`）
- 使用教程屏：五种网络（同 WiFi / 热点 / Tailscale / SSH 隧道 / 公网反代）+ 配对步骤 + 排查，命令可点复制（`9d9ec62`）
- 会话/工作区/消息气泡的菜单统一成**锚定触点的 Popup**（`TouchMenuPositionProvider` 钳制在窗口内、
  `focusable` 点外部/返回键即销毁），不再是全屏 `Dialog`（`70a4831`，单测 `ContextMenuPositionTest.kt`）
- 统计面板显示 `tok/s` 与缓存命中率（消费服务端 `/stats` 新增的 `tokensPerSecond` / `cacheHitRate`，缺失不显示）（`70a4831`）

**修复**
- 抽屉底部「导出并分享当前会话」不再单占一行，收进标题行 ⋮（`a78053f`）
- 1.3 字号下抽屉底栏与 baseUrl 重叠（`9d9ec62`）

**行为决策（写下来免得被当成漏做）**
- 会话行**不加**右侧 ⋮：长按为唯一菜单入口（与工作区「长按 = ⋮」语义对齐）
- 消息气泡菜单锚定在触点（不再固定在气泡顶部）
- 不做工具专用卡（bash/read/diff 分卡）：只渲染 pi 原生给的工具名 + 参数 + 输出 + 错误态

**验收**：`check-ui.sh` 16 条断言 0 失败；`testDebugUnitTest` 44 条全绿；
套件根 `gate.sh --lane all` PASS；真机 `MDX5T20730009849` release 同签名覆盖安装（配对保留）。

## v0.4.0 — 2026-12-05（versionCode 5）

构建链升级：AGP 9.5.3 + Gradle 9.9.3（built-in Kotlin，移除 `kotlin-android` 插件，只留 compose 编译器插件）；
CI action 升到 node24 major（`f04e315` `6af37f1`）。**无用户可见功能变更**——所以上一版安装到 v0.4.0
的升级里看不到新特性是正常的。

## v0.3.1 / v0.3.0 / v0.2.0 / v0.1.0

历史版本，细节见各 tag 的 commit 与 GitHub Release 说明（`gh release view v0.3.1`）。

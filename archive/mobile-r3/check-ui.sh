#!/usr/bin/env bash
# B2 客户端静态验收：底栏 chip 单行横滑 + 插件面板三段语义 + LazyList key。
# 用法：bash archive/mobile-r3/check-ui.sh
# 退出码：0 全过 / 1 有 FAIL / 77 有 SKIP（无 FAIL）
#
# 计数（脚本自身维护，改断言就同步改这里）：编号 1–36 共 48 条（mobile-r3 / r6 / r7 / r9 / r10 /
# r12 / r13 / r14，含 7b/10b–10e/22b/22c/23b/24b/24c/25b/26b 这些后缀条）+ mobile-r15 的 37/38 两条
# + r12-inputbar-steer 的 40/41/42/43/44/45/46 七条（编号 #39 已属「全部测速」那条）+ pin-reorder-r1 的 47/48/49
# + composer-panel-r1 的 50/51/52 + scrollbar-r1 的 #53 + r13 的 #54/#55（r13 二轮复核后按规则 30 再收紧：
#   #54 分支/顺序敏感断言 + setModel 有会话成功分支清盘；#55 selectHost 真行为 + 地址表按主机 +
#   各函数体内世代校验（refreshSessions 成功/失败两条、fetchAllSessions、refreshModels、openSession）+
#   F4 配对建档顺序 + P1-1b 配对世代校验 + HostsTest 真断言并发比；每条都做过「注入坏值必红」自证）
#   = 67 条断言，最大编号 55）+ r13-fixups 的 #56（设备身份三键按主机：PrefsKeys 纯函数 + setter 只落
#   `<base>.<hostId>` + 只读回落 legacy（仅单主机，hostCount 参与）+ 删主机只清本机三键 + PrefsKeyTest）
#   与 #57（主令牌走 SecretStore：
#   token/token.<hostId> 无明文 prefs 读写 + 迁移经 SecretStore.read 的 enc:v1 分支）+ r14-hardening 的 #58
#   （切主机时序：fetchAllSessions / refreshServerWorkspaces / openSession 三个函数体内有 `epoch != hostEpoch` 早退，
#   前两个与 selectHost 复位 sessionsLoading，deleteHost 清 prefs.activeCwd；**逐函数体 awk** 不许可全文件
#   grep，删任一处必红（规则 30 三组阴性对照见 r14-hardening/LANE-A.md））+ host-settings-r1 的 #59
#   （设置按「主机」重组：首页四分类且无独立运维分类 + 三层路由（open/close 逐函数体写/清 settingsHostId）+
#   运维/配对/令牌按 hostId + 非激活主机不准 ensureApi（体级）+ 配对徽标；同轮把 #39（地址表搬进主机详情：
#   行内测速中为 detail.probing、主按钮「保存连接」拆成添加 / 使用最快地址）与 #55（合并页四段顺序 → 三层：
#   设置首页四分类 → 主机列表 → 主机详情六段）按实装改写，意图不变）+ host-settings-r1 lane F 的 #60
#   （会话缓存按主机：目录不再扁平 / SessionCache(context, hostId) / historyCache 每取用都按激活主机 /
#   （会话缓存按主机：目录不再扁平 / SessionCache(context, hostId) / historyCache 每取用都按激活主机 /
#   cacheHostDirName + planLegacyCacheMigration 纯函数 / 数据与缓存页标「当前主机」）+ decouple-r3 的 #61
#   （首连页去掉全局「默认工作目录」：ConnectScreen 函数体无它、无 cwd 输入、onConnect 两参；
#   saveConfig 两参 + 首建主机 cwd 空 + 无 prefs.cwd 写点；主机详情仍有「默认工作目录」）+ tls-pinning-r1 lane B 的 #62
#   （TLS 指纹 pinning：HubApi 装配 CertificatePinner + configFor 带 tlsFingerprint + 两条配对路径都在世代守卫后落盘
#   + 「证书指纹不匹配」可见报错）+ ui-r16 lane A 的 #63（会话行三态徽标语义：statusBadge 先认 lastStatus=running
#   ⇒转圈（R1）+ 绿点只给「每个工作区最新那一条已完成会话」（R2，newestIdsByWorkspace 纯函数 + 抽屉逐行传参）
#   = 75 条断言，最大编号 63）+ ui-r16 lane D 的 #64（R5：＋ 提为输入框上沿浮标 —— 常驻列不再有 plus、
#   浮标在 InputBar 体内 TopEnd + offset 定位且直径 ≤ 36dp、左空隙收窄到 start=8dp、模式键仍 icon-only + 无障碍、
#   停止/发送仍在同一行）+ ui-r16 lane E 的 #65（附件按会话：attachmentsByKey + draftKeyOf 同源 + 换键 helper
#   + send/enqueuePrompt 不再整表清空）= 76 条断言，最大编号 65；ui-r16 lane B 的 #66（R4 排序：pinAndBubble 体内
#   无 currentId 置顶 + orderWorkspaceGroups 只吃交互顺序且体内不碰 rank/迟滞 + buildWorkspaceGroups/remember 带
#   activeCwd+recentCwds + 单测）= 77 条断言，最大编号 66；attach-echo-r1 lane A 的 #67（attach 回声 `user_message`
#   与乐观气泡去重：applyEvent 体内先问 planUserEcho（命中 = 确认 pending 气泡，不新增）+ send 追加乐观气泡时
#   `pending = true` + 纯函数/单测在册）= 78 条断言，最大编号 67；tls-pinning-r2 的 #68（自签 HTTPS 死锁：主机详情
#   可手填证书指纹（非法不落盘 + 激活主机立刻重建 api）+ 配对失败文案改吃本次目标地址 url）= 79 条断言，最大编号 68；
#   tls-pinning-r3 把 #68 **追加锚点**扩到「指纹即信任」（不新增编号）：HubApi 的 `tlsPinSpecFor(cfg)?.let` 范围内
#   同时有 sslSocketFactory(` + buildTrustManager(`（= 自签证书的信任，绕过系统信任链）+ certificatePinner（第二道钉子）
#   + hostnameVerifier（指纹已验过就放行主机名不匹配），且这三件一处都不许漏在 let 外；TlsTrust.kt 有
#   spkiPin/spkiPinOf/matchesPin/buildTrustManager/socketFactoryFor，matchesPin 真比列表、buildTrustManager 不命中回落系统、
#   空链抛 IllegalArgumentException；TlsTrustTest ≥14 条。条数仍 79（#68 扩容，无新编号）。
#   ui-r17 的 #69（T3 抽屉锚点：行序列 drawerRows() 单一 key 真源 + planDrawerRestore 按 key 跟住/回落不越界
#   + DrawerAnchorTest ≥8 条）= 80 条断言，最大编号 69；同轮 #64（T1 ＋ 独立一行、禁 offset 压输入框）与
#   #50（T2 面板加「用量」入口、复用 UsageDialog）都是**追加锚点/改写谓词**，意图与编号不变。
# （composer-panel-r1 把 #40/#41/#42 按新输入栏形状（常驻两格 + ＋ 面板 + icon-only 模式键）改写，
#   条数不变；ui-r16 R5 再把 #40/#41/#42 改成「默认一行 + ＋ 浮标」形状，意图（低频功能进面板、顺序有纯函数单测）
#   与编号不变；#1-#39 与 #43-#49 的谓词一字未动。）
# dispatch-r2 lane A1 的 #73（子代理可见性：SubagentRuns.kt 纯函数 + 会话行徽标「子代理 N 个（在跑 k）」
#   + 列表面板 + 只读会话页（只发 GET history / 2 s 轮询 / **不开 SSE** / 不切 currentId）+ SubagentRunsTest ≥8 条）
#   = 81 条断言，最大编号 73（阴性控制：把只读页改成 startSse ⇒ 红，见 subagent-page-r1.md）。
#   subagent-panel-entry-r1 按用户 2026-12-13 17:58 截图为 #73 改口径（编号/意图不变，条数不变）：
#   子代理入口 = 「＋」面板插件区「子代理」行（开既有 SubagentListOverlay）+ 抽屉会话行徽标，
#   详情顶栏 ChatTopBar 体内不得再出现徽标/文字/入口（阴性控制：塞回顶栏 ⇒ 红，见 subagent-panel-entry-r1.md）。
# dispatch-r4 lane A3 的 #74（子代理视图内 a→b **就地**切换：页头下纵流里一行横滑列表 + 点另一行不关层
#   （switch 体内不得出现 close/openSubagentSession）+ 切换先 stopSubagentPoll 再换世代号（旧回包不许画进新行）
#   + 正文 LaunchedEffect(view.token) 滚顶 + steer 只留「可见但禁用」的缝（SubagentUi 无网络调用、Api 无 /steer）
#   + SubagentRunsTest ≥20 条）= 82 条断言，最大编号 74。
#   阴性控制（实测见 subagent-switch-r1.md）：a) 切换改回 closeSubagentSession()+openSubagentSession()；
#   b) 只调 openSubagentSession(run)（双轮询）；c) Api 新造 /steer；d) 列表叠到页头/正文之后；
#   e) steer 入口放开 enabled —— 五组注入均实测必红。
# dispatch-r5 lane A1 的 #75/#76/#77（DUAL-CLIENT-ALIGN #A2 + TODO-2026-12-13 §0t）：#75 全局插件三段
#   搬进 设置 → 插件（分类/路由/进页即 refreshExtensions + 三段标题与空态逐句未改）；#76「＋」面板「插件」
#   弹层只留插件注入命令 + 「设置 → 插件」指路（弹层代码里不得出现主机安装/hub 已加载/接入点，面板调用点
#   不再拉 /v1/plugins）；#77 子代理入口一步直达（subagentEntryPlan 纯函数 + openSubagents 先刷新再按 plan
#   进视图、才在空/坏清单时开列表覆盖层）。三条各配阴性控制（实测见 dispatch-r5/A1.md）：
#   a) 把主机安装段塞回面板弹层 ⇒ #76 红；b) 删掉 设置 → 插件 分类/页面 ⇒ #75 红；
#   c) openSubagents 改回「先 subagentListOpen = true 再打算」⇒ #77 的顺序断言红。
#   同轮按实装改写三处**已存在**的谓词（意图不变）：#55/#59 的「设置首页四分类」→ 五分类（多一个全局
#   「插件」分类，主机相关的四类逐个仍在）；#73 的面板子代理入口锚点 openSubagentList() → openSubagents()。
#   = 89 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 77。
# dispatch-r6 lane A2 的 #78/#79/#80（子代理 steer 启用，PLAN dispatch-r6 §2.1/§2.2/§2.3）：#78 caps 三形状
#   （缺字段 / 空数组 / 不含位 ⇒ disabled 且文案「服务端未接线」，含位 ⇒ 单行 + 「发送」）+ 调用点传
#   caps/onSteerDraft/onSteerSend；#79 VM 真发一次 `POST /v1/subagents/<runId>/steer`（caps 闸门 + 防连点 +
#   五码文案 + 非轮询 + 不碰父会话/不开 SSE）；#80 上述纯函数与五码文案的单测在册。
#   同轮按实装改写两处**已存在**的谓词（意图不变，编号不变）：#73 的「只读页无写入口」—— steer 行是唯一例外，
#   且只准 `onSend = onSteerSend` 这一种接法（子代理页自己发请求仍必红）；#74 的 ④「steer 只留缝」—— 改为
#   「缝已启用但闸门/路径单拼写/UI 不发请求仍在」。
#   阴性控制（实测见 dispatch-r6/A2.md）：a) subagentSteerUi 恒 enabled ⇒ #78 红；b) 删 VM 的
#   `if (view.steerSending) return` ⇒ #79 红；c) Api 手拼 `"/v1/subagents/$runId/steer"` ⇒ #74/#79 红；
#   d) 调用点不传 caps ⇒ #78 红；e) 删「404 unknown_run」用例 ⇒ #80 红；f) 发送路径塞 `while (true)` ⇒ #79 红。
#   = 在此之前 92 条 PASS 行（最大编号 80）；本批新增下述三条后共 95 条。
# dispatch-r7 lane A1 的 #81/#82/#83（PLAN dispatch-r7 §2.2，服务端 closed 帧 + /state 兜底）：
#   #81 SSE `closed` 帧有分支（onSessionClosed 记账 + 主动 cancel，服务端**不关流**，实测读数见 A1.md）
#   + **不**重连/不退避；#82 每次流结束只打一发 `GET /v1/sessions/:id/state`（5 s 超时、404=真删、
#   live 分档、closed+deleted 也走复核而非直接摘行）；#83 裁决纯函数 StreamEnd.kt + 摘行 + StreamEndTest 13 条。
#   阴性控制（实测见 dispatch-r7/A1.md）：a) 删掉 `"closed" -> …` 这一行 ⇒ #81 红；
#   b) onSessionClosed 里改调 startSse(id) ⇒ #81 的「不重连」断言红；c) closedFrameDecision 把
#   VerifyDeleted 改成直接 Deleted（去掉 /state 复核）⇒ #82 复核断言 + #83 纯函数断言 + StreamEndTest
#   「closed deleted 先复核再定案」用例红。
#   = 95 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 83。
# dispatch-r8 lane A2 的 #84/#85/#86（PLAN dispatch-r8 §2 A2，`GET /v1/sessions/:id/entries` + `session_deleted`）：
#   #84 Api 有真 `/v1/sessions/$id/entries` 调用点 + `409 stale_cursor` **只归零重拉一次**（Entries.kt 纯函数
#   + EntriesTest）；#85 SSE `when (type)` 有 `session_deleted` 分支（摘行 + 刷新抽屉 + 正打开着回空视图 +
#   文案复用 STREAM_END_TEXT_DELETED + 不重连/不弹错误）；#86 长会话可见的只读入口（抽屉会话长按
#   「压缩前历史」+ 只读 Dialog，不出现 send/prompt/轮询）+ 两个新测试类在册。
#   阴性控制（实测见 dispatch-r8/A2.md）：a) 删掉 Ui.kt 的 `SheetAction("压缩前历史")` ⇒ #86 红；
#   b) 删掉 `"session_deleted" -> onSessionDeleted(e)` ⇒ #85 红；c) `STALE_CURSOR_MAX_RELOADS` 改 2 ⇒
#   #84 红 + EntriesTest「stale_cursor 只归零重拉一次 / withStaleCursorRetry 只发两次就放弃」红。
#   = 98 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 86。
# dispatch-r10 lane A1 的 #87（非当前会话的 `session_deleted` 不再被 `currentId` 早退吞掉）：`applyEvent`
#   体内按 `isGlobalSessionFrame(type)` **在当前会话早退之前**分流（且仍在 `flushPendingDeltas()` 屏障之后），
#   `session_added` 形状不变；`dropDeletedSessionRow` 体内无 stopSse/newChat/startSse（非当前会话被删只摘行）。
#   谓词用 awk 抽 `applyEvent` 函数体按**行号**比较（禁全文件 grep：`when(type)` 里还留着一支兜底）。
#   阴性控制（实测见 dispatch-r10/A1.md）：a) 从 `isGlobalSessionFrame` 的 true 集合删掉 `session_deleted`
#   ⇒ 本判据（函数体字面量）+ StreamEndTest「全局会话帧只有新增与删除两类」红；b) 把分流挪到
#   `currentId` 早退之后 ⇒ 本判据的顺序断言红；c) 在 `dropDeletedSessionRow` 里加一句 `stopSse(`
#   ⇒ 本判据的「只摘行」断言红。
#   = 99 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 87。
# dispatch-r11 lane H1 的 #88（双主机工作区串台：工作区 prefs 按主机分域 + 反向校验兜底）：
#   `workspaces`/`knownCwds`/`hiddenWorkspaces` 读写都走 `.<hostId>`（`PrefsKeys.scoped` + `shouldReadLegacy`，
#   只在单主机时回落 legacy 全局键；判空用「键是否存在」—— 删光工作区不许把 legacy 读回来）；
#   `orderWorkspaces` 只接线：体内调 `reverseWorkspaceCheck`（HostScope.kt 纯函数）并传 `serverWorkspacesSupported`
#   （只在 `/v1/workspaces` 真回 200 时为真，404/断网/刷新失败为 false，`selectHost` 归零）；custom 与 activeCwd 不裁。
#   阴性控制（实测见 dispatch-r11/H1.md）：a) 去掉可信证据面守卫 ⇒ 本判据的守卫断言 + 单测「serverOk=false…不裁」红；
#   b) 连 custom 一起裁 ⇒ 本判据的 `it in custom` 断言 + 单测「custom 保存项…不裁」红；
#   c) 键改回全局 ⇒ 本判据的分域键断言红。
#   = 100 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 88。
# mobile-ux-r1 lane L-A 的 #91/#92：
#   #91 契约 A（工作区不活跃）：Api 读 `/v1/workspaces` 的 `inactive`（缺省 false）+ POST
#   `/v1/workspaces/inactive`；ViewModel 有 `setWorkspaceInactive`（POST → activeCwd 回落/新对话 → 刷新）
#   + `openSession` 自动复活（先 POST inactive:false，失败/超时不阻断）；Ui 有「已标记不活跃」折叠段
#   （默认收起，搜索展开）与「标记为不活跃」/「取消不活跃标记」菜单；hiddenWorkspaces 语义保持不动；
#   WorkspaceInactiveTest 单测在册。同轮 #90 按 mobile-ux-r1 契约 B 改写**槽位谓词**（意图不变、编号不变）：
#   I-5「收起本轮」从 bottom × start 改为 left × center（CenterStart + start 12dp），其余原子三步/回锚谓词一字未改。
#   #92 契约 B：I-5 pill 在 CenterStart 且不在 BottomStart / 顶部锚点，`// intent:I-5` 标记仍在（恰好 1 处），
#   文案/无障碍/可见性/回锚纯函数未动。
#   阴性控制（实测见 plans/mobile-ux-r1/A.md）：a) I-5 改回 BottomStart ⇒ #92 红；
#   b) 删掉 Api 的 `/v1/workspaces/inactive` 路由字面量 ⇒ #91 红。
#   = 104 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 92。
# android-jump-refresh-r1 lane L-A 的 #93/#94（《PLAN android-jump-refresh-r1》）：
#   #89 按 F1 改口径（意图不变、编号不变）：I-1 从顶部占位整条改为消息区顶部浮动 pill
#   （TopCenter + top 12dp、外框不 fillMaxWidth、在 LazyColumn 之后叠加；显隐走 jumpControlsVisibility.showOldest）；
#   #93：I-2「↓ 最新」底部浮动 pill（BottomCenter + bottom 12dp；点击 onUserScroll(ScrollPos(0,0),true) +
#   scrollToItem(0,0)）+ LazyColumn contentPadding top/bottom ≥ 56dp + JumpControls.kt 纯函数 + JumpControlsTest
#   8 行真值表/2 显式阴性控制；#94：ViewModel.refreshDrawer(force=true) 同时刷 workspaces+sessions + 抽屉排序行
#   刷新 IconButton（32dp / enabled=!st.sessionsLoading / loading 转圈 / Icons.Outlined.Refresh / 「刷新会话列表」）+ 接线。
#   阴性控制（实测见 android-jump-refresh-r1/A.md）：a) showLatest 改 true ⇒ #93 + JumpControlsTest 红；
#   b) refreshDrawer 只留 refreshSessions 或删刷新键 ⇒ #94 红。
#   = 106 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 94。
#   hub-rewind-tree-r1 的 #97（安卓「编辑并发送」改走既有 `/command` 的 builtin `/tree <entryId>`：editAndResend
#   调 runNativeCommand + editRewindCommand，不再 fork/openSession；重载当前会话历史后同会话 send；失败保留
#   setDraft 回填 + 报错；显式 forkFromMessage/forkSession 仍走 fork；EditResendPlanTest 纯函数/源码锚点在册）
#   = 109 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 97。
#   search-clear-r1 的 #98（抽屉搜索框「清空搜索」一键清空按钮：UiCopy.clearSearch = "清空搜索" + 搜索框 trailing
#   IconButton 的 contentDescription 用它（不再硬编码「清空」）+ onClick = { onSearchChange("") } + 非空才显示）
#   = 110 条 PASS 行，最大编号 98。
#   android-queue-badge-r1 的 #99（输入栏「排队 N」徽标改行内占位 chip：不再用 align(Alignment.TopEnd)
#   叠在 32dp ＋ 键右上角 ⇒ 文本框与 ＋ 键之间参与 Row 布局的小胶囊，有排队才出现、无排队零占位，
#   点击开/合 panelExpanded、contentDescription = "排队消息提醒"；面板内排队列表/撤回/编辑与输入行/模式键/
#   取消行为不变）= 111 条 PASS 行，最大编号 99（阴性控制：改回 TopEnd 叠画 ⇒ 必红，见 android-queue-badge-r1/LANE.md）。
#   backlog-p2-r1 lane A1 的 #100（N4：`ViewModel.kt` 的协议事件/错误码分支改用 `ProtocolConst` 具名常量镜像
#   EVENT_*/ERROR_* ≥31/≥9，值 ∈ 生成的 EVENT_TYPES/ERROR_CODES；协议裸字面量分支标签零残留（bannerLevel 的
#   error/danger 与非协议 12 处标签原样未动）；applyEvent/配对/鉴权逐函数体断言 + N4ProtocolLiteralTest 5 条）
#   与 #101（android-dup-report 收口锚点：live 帧 since/epoch 进客户端 + onLive 走 planEpochReset 归零 lastSeq/since
#   + flushPendingDeltas 占位去重走 planLiveFrame 且同一次 `_state.update`（lastOrNull{streaming} 已消）+
#   EpochResetTest 4 条 / LiveFramePlanTest「flush 交错注入」在册）= 113 条 PASS 行，最大编号 101
#   （阴性控制：见 plans/backlog-p2-r1/LANE-A1.md）。
#   protocol-ui-unify-r1 lane W-U 的 #102（android I-4「收起全部过程 / 展开全部过程」：ProcessFold.kt 纯函数
#   （按会话 id 记 prefs 键 processFolded / 坏值回落 / processFoldLabel / processFoldOpenStates）+ 顶栏 ⋯ 菜单项
#   （// intent:I-4）+ 切换后重算全部过程组（foldedAll 最高优先级，流式新组继承折叠）+ 取消在途补偿 + 既有回锚通道
#   一次性 scrollToItem + ProcessFoldTest 真值表 5 条与 3 条源码变异阴控）= 114 条 PASS 行，最大编号 102
#   （阴性控制：删掉 foldedAll 最高优先级 / 菜单写死文案 / 删回锚 scrollToItem / 切换不落盘 ⇒ #102 + ProcessFoldTest 必红，
#   实测见 plans/protocol-ui-unify-r1/LANE-WU.md）。
#   同轮按实装改写**已存在**的谓词（意图不变，编号不变）：#81/#85 的 applyEvent 分支锚点、#87 的 session_added 行、
#   #70 的 `"queue" -> {` 锚点从裸字面量改成 `ProtocolConst.EVENT_*`；#70 还有 5 处跨仓路径按拆仓后的
#   兄弟目录名（`../pi-hub-server`，回落 `../pi-hub`）解析——只修路径，判据未动。
# dispatch-r12 lane A2 的 #105（活跃数量控制通道：Api settingsGet/settingsSet/sessionInactive/liveSessions（ProtocolPaths 契约 id）+
#   SessionItem inactive/liveness/parked/isStreaming/isCompacting + ProtocolConst 新常量 + VM loadActiveSettingsFor/setMaxLiveFor(limits 校验)/
#   setSessionInactiveFor（apiFor 按主机）+ Settings 主机详情「活跃会话」段（N/M、上限步进/输入/保存、回收槽位、失败降级隐藏）+
#   Ui 会话菜单回收槽位/取消不活跃 + LiveFrameTest 在册）与 #106（mobile-live-parked-r1：LiveFrame.kt 纯函数叶子
#   parseLiveStatusFrame/effectiveLiveness(active 优先/parked 旧服务端兼容)/sessionLivenessBadge/liveRowStatusLabel/
#   applyLiveFrameToSessions/reduceLiveRows(live:false 删行+快照全量替换) + applyEvent 在当前会话早退前分流程全局 live 帧
#   patch 行/活跃清单/liveCount + SessionRow 徽标消费 + openSession 先 sessionInactive(false) 复活失败不阻断）
#   = 118 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 106；
#   阴性控制 6 组（实测见 plans/dispatch-r12/LANE-A2.md）：a) 去掉 setMaxLiveFor limits.min 校验 ⇒ #105 红；
#   b) settingsSet 改回手拼路径 ⇒ #105 红；c) 会话语菜单去掉「回收槽位」项 ⇒ #105 红；
#   d) 去掉 effectiveLiveness 的 active 优先早退 ⇒ #106 + LiveFrameTest 6 条红；
#   e) 全局 live 帧分流挪到 currentId 早退之后 ⇒ #106 顺序断言红；f) openSession 丢掉 session.inactive 判据 ⇒ #106 红。
# dispatch-r12 lane A3 的 #107（安卓状态展示统一，与 web W2 同口径：组头活跃⇒蓝色转圈/仅完成未读⇒绿点/绿点不表示活跃 +
#   SessionRow 固定 16dp 槽位无条件占位保证标题起点恒定 + active 绝不待唤醒 + 组头随 sessions/readAt/SSE patch 重算 +
#   DrawerStatusIndicatorTest 7 条）= 119 条 PASS 行，最大编号 107；阴性控制 3 组（实测见 plans/dispatch-r12/LANE-A3.md）：
#   a) 组头 active 判成 UNREAD/绿点 ⇒ #107 + 单测红；b) 槽位去掉无条件占位 ⇒ #107 + 单测红；
#   c) sessionLivenessBadge 去掉 active 压制（待唤醒落到 active 行）⇒ #107 + 单测红。
# dispatch-r13 lane A-ATT 的 #108（附件输入区/撤回编辑/已发送附件点击统一）= 120 条 PASS 行，最大编号 108。
# dispatch-r13 lane A-LIVE 的 #109（U4 安卓侧：全局事件流 `GET /v1/events`，不依赖 peek.follow/当前会话；
#   Api.globalEvents 走契约 id + 复用 readSseStream；ViewModel.startGlobalSse/stopGlobalSse/applyGlobalEvent；
#   LiveFrame.globalFrameKind + applyLiveStatusFrameToState；GlobalLiveSseTest 7 条 + ProtocolPathsTest 78→79）
#   = 121 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 109
#   （阴性控制 3 组实测见 plans/dispatch-r13/LANE-A-LIVE.md：a) connect 不起全局流 ⇒ #109 + GlobalLiveSseTest 红；
#   b) Api 改回 `/v1/events` 字面量 ⇒ #109 + protocol-check FAIL；c) globalFrameKind 收 text_delta ⇒ GlobalLiveSseTest 红）。
#   同轮按实装改写**已存在**的谓词（意图不变、编号不变）：#106 的 `onLiveStatusFrame` 函数体四项锚点 →
#   指向从中抽出的纯函数 `applyLiveStatusFrameToState`（同四个 token，另加 onLiveStatusFrame 委派断言）。
# dispatch-r14 lane A-PROCESS 的 #110（U1/U3 安卓过程组对齐：历史 assistant 按 blocks 保序 + 无 blocks
#   先 assistant 后 toolCalls；autoExpandedTurns 轮级闩锁→按 group.key 的 autoShownGroups 组级闩锁、
#   用户手动优先）+ HistoryBlocksTest / ProcessGroupTest / ProcessExpandTest / ProcessFoldTest 在册
#   = 122 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 110。
# dispatch-r15 A-I18N 的 #111（i18n 基础层 + 首批面域 settings/drawer/composer/common/time/error/subagent）
#   = 123 条 PASS 行，最大编号 111。
# dispatch-r15 A-SUB 的 #112/#113（子代理只读视图交互对齐主会话 + 反向门；差额 i18n 键锚定）
#   = 125 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 113；
#   同轮按实装改写两处**已存在**的谓词（意图不变、编号不变）：#74 的「列表空态文案」「退出入口返回父会话」→
#   改为「键在源码 + zh-CN 值在表」双钉住（A-I18N 同口径；文案逐字未变）。
#   阴性控制（实测见 plans/dispatch-r15/LANE-A-SUB.md）：a) 往 SubagentUi.kt 塞 MessageEditBox( ⇒ #112 反向门红；
#   b) 删调用点 onOpenFile = { vm.openFileSheet(it) } ⇒ #112 红；c) 删附件 .clickable( ⇒ #112 红；
#   d) 把某 subagent.* 键改回硬编码中文 ⇒ #113 键锚定 + check-i18n 棘轮红。
# 2026-12-17 追加（用户三项需求：选择文本/会话区悬浮定位/一键已读+定期清理未读）的 #114/#115/#116
#   = 128 条 PASS 行，最大编号 116（阴性控制见下方各条注释与 SelectableTextTest/ReadAtTest/DrawerAnchorTest）。
# dispatch-r16 admin-stuck 的 #117（服务器运维更新/重启失败后不卡死：PollStep.failed + ViewModel.applyAdminStep
#   终态必清 adminProgress、结果落 adminNotice/adminNoticeError + 设置页终态提示与「刷新服务端状态」按钮
#   （走 settings.admin.refreshStatus 键）+ AdminPollTest terminalStepsCarryFailedFlag）
#   = 129 条 PASS 行，最大编号 117（阴性控制：旧卡死形状回潮/删按钮/删用例 ⇒ 必红，实测见
#   plans/dispatch-r16/LANE-admin-stuck.md）。
# dispatch-r17 a-cont 的 #118（A：续接默认开：AdminStatus.resumeAfterRestart 默认/解析 fallback=true、
#   canUpdate 仍以服务端为准；ViewModel restart/update 未知状态 fallback=true；Settings 恢复开关 caption/dialog/
#   运维卡提示走 settings.resumeAfterRestart.* 键表（新语义：重建 idle + 主动发「继续」，子代理需重派）+
#   AdminPollTest/StringsTest 在册）与 #119（B：session_added 的 parentSessionId 遇 JSON null 不得字面量
#   "null"（optStringOrNull + sessionAddedParentId/addedSessionLineage），交棒提示只在事件 cwd == 当前观察
#   工作区时写 uiNotice（shouldNoticeHandoff/observedWorkspaceCwd + handoffNoticeText 走 session.handoff*
#   键表）+ SessionAddedTest 4 新用例）= 131 条 PASS 行，最大编号 119（阴性控制：旧 false 默认/optString
#   字面量 "null"/无条件 handoff 提示回潮 ⇒ 反向断言 + 单测必红，实测见 plans/dispatch-r17/LANE-a-cont.md）。
# user-todo-20261220 N3 的 #127（撤回/撤回编辑排队消息时已发图片随之消失：sentAttachments 空附件删旧键 + 撤回/编辑/全部编辑/停止/编辑重发/排队失败清正文键 + persist 空表落盘 + SessionCache 仅附件旧缓存清理；restoredQueuedAttachments 过滤 isImage 只回填文档；UserEchoMergeTest 3 条 + AttachmentInteractionTest 2 条 N3 用例）
#   = 139 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 127
#   （阴性控制实测见 plans/user-todo-20261220/evidence/c-*：a) restoredQueuedAttachments 去掉 `if (att.isImage) continue` ⇒ #127 + AttachmentInteractionTest N3 必红；
#   b) withSentAttachments 空附件保留旧键 ⇒ UserEchoMergeTest N3 必红；c) 撤回路径去掉 forgetSentAttachments ⇒ #127 源码锚点必红）。
# rewind-any-point-r1（N6）的 #132（android 任意点位回退：RewindPoints.kt 纯函数 + ViewModel rewindToEntry/picker 状态
#   + RewindPickerDialog/RewindConfirmDialog + 会话菜单 openRewindPicker/长按 rewindHere + PLAN §3 35 键双表 +
#   RewindPointsTest 正控+阴控）= 144 条 PASS 行，最大编号 132（#17 谓词不变：会话内新入口由
#   rewindPickerSheetAction 追加在 ActionSheet 调用处，不写进 SessionContentSheet 切片块以免动跨端夹具）。
# user-todo-20261221-r3 需求 5 的 #133（长内容弹层正文统一可滚动：DialogScroll.kt#ScrollableDialogBody
#   等价容器 = fillMaxWidth + heightIn(max=cap) + verticalScroll(rememberScrollState()) + 禁 fillMaxHeight；
#   纯函数 dialogBodyMaxHeightDp（屏高 60% 夹在 [160,460]）+ UsageDialog 修复 + 首运引导/服务器状态/
#   分享预览/插件面板/移动分组/分组管理/重启控制台/推荐说明/下载面板统一接入；VersionNoticeDialog 既有等价保留；
#   docs/UI-CONVENTIONS §6 + DialogScrollTest 正控+阴控）= 145 条 PASS 行，最大编号 133。
#   阴性控制（实测见 evidence/android-usage-negative-control.log）：
#   a) 去掉 ScrollableDialogBody 的 verticalScroll ⇒ #133 红；
#   b) UsageDialog 正文改回无滚动 Column ⇒ #133 + DialogScrollTest 红；
#   c) 给正文加 fillMaxHeight ⇒ #133 + DialogScrollTest 红。
# user-todo-20261221-r3 需求 6 + 系统通知追加的 #134（rewind-entry：过程块（思考/工具调用/工具输出）
#   与已进入对话的系统通知【pi:…】长按「回到此处」；toolCall 块无独立 entry ⇒ historyAssistantRows 把所属
#   assistant message entryId 带进 tool 行、独立 toolResult 行用自身 entryId；系统通知/custom_message
#   landing=before、assistant/中断/toolResult=at 对照 pi 原生 resolveTreeNavigationTarget；UI
#   combinedClickable+≥40dp+contentDescription+RewindHereMenu(冻结键 rewind.menuHere)；VM startRewindHere
#   过 rewindHereEntryId+requestRewindConfirm；RewindHereEntryTest 正控+阴控）= 146 条 PASS 行，最大编号 134。
#   阴性控制（实测见 evidence/android-rewind-negative-controls.log）：
#   a) tool 行丢 entryId = assistant.entryId ⇒ #134 + RewindHereEntryTest 红；
#   b) 系统通知/custom_message landing 改 at（或 toolResult 并回时覆盖 entryId）⇒ #134 + RewindHereEntryTest 红；
#   c) NotifyTagRow/ProcessReasoning/ToolRow 去 combinedClickable 或去 heightIn(min=TOUCH_TARGET_MIN_DP.dp)
#      ⇒ #134 + RewindHereEntryTest 红。
# user-todo-20261221-r3 需求 2 安卓侧的 #135（附件多选意图 B-36：`planAttachmentAdds`/
#   `AttachmentCandidate`/`AttachmentPlan`/`AttachmentReject` + 配额常量从 Attachments.kt 迁到纯 Kotlin 文件
#   `AttachmentIntent.kt`（无 Compose/Android 导入，过 A14）；返回 `{accepted,rejected:[{index,key}],error:key|null}`
#   （error 是 i18n key 不本地化，分类由入口 isImage）；`Ui.kt` 保留 `OpenMultipleDocuments()` 与
#   `PickMultipleVisualMedia(maxItems=4)`；`ViewModel.addAttachments` 按 accepted 顺序入列 + `plan.error` 经
#   `attachmentReject(key,name)` 本地化；AttachmentLimitTest 覆盖 attach-plan 7 条夹具向量 + B-31 保留）
#   = 147 条 PASS 行，最大编号 135。
#   阴性控制（实测见 evidence/android-attach-negative-controls.log）：
#   a) Ui.kt 的 OpenMultipleDocuments() 改回 OpenDocument() ⇒ #135 红；
#   b) 把 planAttachmentAdds 搬回 Attachments.kt（渲染层）或删 ViewModel 调用 ⇒ #135 红。
# 2026-12-21 真机回归修复（android-queue-sheet-r1 同 lane）：排队行正文空白 + 末位「撤回」出屏——
#   ComposerQueueRow 旧版把正文与 5 个固定宽动作按钮塞进同一个 Row（360dp 上正文 weight(1f) 被压成 0 宽）；
#   修复 = 分两行（正文独占一行、动作在下一行）。#70 追加逐函数体正控+阴控（条数不变，编号不变）。
# user-todo-20261221-r4 R1 的 #136（安卓分享会话修复：ANDROID-SHARE-DESIGN Phase 1）—— Share.kt 纯函数真源
#   `shareHeadingTitle`/`shareToolSummary`/`shareLineFor`/`buildTurnShareMarkdown`；user 分支必须
#   `Strings.t("vm.share.youPrefix") + it` 拼正文；header 单次 `vm.share.excerptTitle` + `shareHeadingTitle(title)`
#   + `.append("\n\n")`；tool 有 `shareToolSummary(msg.toolArgs)` 时走 `vm.share.toolLine` 否则 `toolPrefix`+name；
#   `ViewModel.kt` 不再重复定义同名函数；`StringsZhCn`/`StringsEn` 双表 `vm.share.toolLine`；`ShareTurnTest` 新用例在册。
#   = 148 条 PASS 行，最大编号 136。阴性控制：去掉 `+ it` / 恢复重复标题 / 去 tool 摘要分支 ⇒ #136 + ShareTurnTest 必红。
# user-todo-20261221-r4 R2/R3 的 #137（更新轮询按已等待秒数不再显示「第 n 次检查」+ 更新成功弹窗/服务端 changelog/
#   关于页服务端更新段 + AdminPollTest 单测在册）与 R5 的 #138（user_message 到达即清排队本地状态与附件登记 +
#   QueueOps.kt#removeDeliveredQueuedText 纯函数 / ViewModel 接线 / QueueOpsTest 在册）——
#   = 150 条 PASS 行，最大编号 138。阴性控制：① 轮询文案恢复「第 {n} 次检查」或换回 attempt 计数 ⇒ #137 + AdminPollTest 必红；
#   ② 成功不设 serverUpdateNotice / 不取 server changelog（旧行为）⇒ #137 必红；③ removeDeliveredQueuedText 恒不改或
#   ViewModel user_message 不调用清理 ⇒ #138 + QueueOpsTest 必红（证据见 evidence/android-update-*.log / android-queue-*.log）。
# user-todo-20261222 R5 的 #141（消息意外终止/错误收尾：Api.kt ChatMessage stopReason/errorMessage + parseHistoryMessages
#   读取 + historyAssistantRows 空正文 error/aborted 终态行；LiveFrame/LiveFramePlan/liveFrameOf 透传；Ui.kt 正文条件外
#   渲染 terminationNoticeText；buildDisplayItems 终态空正文保持 Single；字符串表 6 键；HistoryBlocksTest/
#   LiveFramePlanTest/ProcessGroupTest/StringsTest 用例在册）= 最大编号 141。
# user-todo-20261222 R7 的 #142（安卓地址测速旧值：纯函数 probeUrlKey/mergeAddressProbes/mergeHostProbes/
#   hostProbes/removeHostAddressProbes + UiState.probesByHost 按 (hostId,address) 唯一真源；probeAllAddresses /
#   probeDetailAddresses 合并写回，detailFor 按 host 读取，selectHost 按新主机取表，删/改地址清旧键 +
#   AddressProbesTest 正控+阴控在册）与 R8 的 #143（远程更新同版本幂等：AdminPoll.kt ServerUpdateAction/
#   serverUpdateDecision 版本闸门 + updateHubFor 先查 /v1/update 再决定：同版本/降级直接返回提示不 POST
#   adminUpdate，admin.update.alreadyCurrent/downgradeSkipped 双表同键 + AdminPollTest 正控+阴控在册）
#   = 最大编号 143。
# user-todo-20261222 R9 的 #144（用户消息进入对话区即注册 entryId + D1 abort→settled→/tree：Api.kt
#   confirmUserEcho/mergeUserEcho 可选 entryId + ChatMessage.live + needsLiveUserEntryIds/planLiveUserEntryIds；
#   VM EVENT_USER_MESSAGE 读 additive entryId、settled/点击前按需对账、startEditMessage/rewindToEntry/
#   editAndResend 先 abortAndAwaitSettled 再 /tree；RewindPoints 去 BLOCKED+abortFirst、EditResendMode 去
#   DISABLED+abortFirst；UserEntryIdTest 17 条正控+阴控）= 最大编号 144。
# 2026-12-23 设置首页主机卡片「未配对」回归（v0.64.0，ea9e84e 上提 SettingsHostSwitcher 时漏了
#   openSettings 刷新）：openSettings + 全部配对态/建档路径都调 refreshHostsMeta()（只认去注释代码行）
#   + hostPairedAtMap 按 hostId 派生 + HostPairedBadgeTest 正/阴控）= 最大编号 150。
# attach-rewind-impl-r1 clients lane 的 #151（attach relay rewind 客户端门控：Peek.kt 解析 session.relay
#   严格 connected/ops 过滤字符串/rewindAvailable 仅桌面 owner attach；VM openSessionNow/selectHost
#   复位并消费 peek；rewindToEntry/editAndResend/requestRewindConfirm/startEditMessage 按
#   attachRewindAvailable 跳过前置 `/abort`（默认/旧端仍 abort；attached_read_only 映射不变）；
#   PeekTest/RewindPointsTest/EditResendPlanTest/AttachRewindClientTest 正阴控；#144 的
#   `abortFirst = streaming,` 锚点按实装改为 `abortFirst = streaming && !attachRewind,`（意图不变））
#   = 163 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 151。
# attach-rewind-impl-r1 复核 P1-2/P2-4 的 #152（android 对齐任务3 web 口径：HostPlugins.pluginTotal 不含
#   npmPackages + PluginsBody 主机段拆 pi install 插件/本地扩展/npm 直接装包独立只读分组（npm 行
#   name/version + 含 pi 清单/普通 npm 库标注、无删除按钮）+ hostPluginsFromPlain 纯解析与坏字段降级单测；
#   upsertHost/addHost 末尾 refreshHostsMeta() 即时同步配对徽标表）=
#   164 条 PASS 行（实测 `bash check-ui.sh | grep -c "^PASS"`，fails=0 skips=0），最大编号 152。
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../.." && pwd)
UI_MAIN="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
SETTINGS_KT="$REPO/app/src/main/java/dev/pi/hub/Settings.kt"
# i18n-r1（dispatch-r15 A-I18N）：文案表与运行时在本仓；已翻面域的 CJK 文案锚点改为「键在源码 + zh-CN 值在表」双钉住。
STRINGS_KT="$REPO/app/src/main/java/dev/pi/hub/Strings.kt"
STRINGS_ZH_KT="$REPO/app/src/main/java/dev/pi/hub/StringsZhCn.kt"
STRINGS_EN_KT="$REPO/app/src/main/java/dev/pi/hub/StringsEn.kt"
[ -f "$UI_MAIN" ] || { echo "FAIL 缺 $UI_MAIN"; exit 1; }
# update-settings-r1（P0-6）：设置首页/二级页 composable 已搬到 Settings.kt，本脚本的设置页文案断言
# 需要同时扫两个文件。**只扩不删**：拼成一个临时文件当 $UI，原有每条断言的谓词一字未改。
# 临时文件用 $$ 命名（避免与并发/复核重跑互踩），脚本末尾清理。
UI_ALL="/tmp/check-ui-all.$$.txt"
cat "$UI_MAIN" "$SETTINGS_KT" > "$UI_ALL"
UI="$UI_ALL"

FAIL=0; SKIP=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL+1)); }
skip() { echo "SKIP $*"; SKIP=$((SKIP+1)); }

# 1) FlowRow 只允许出现在底栏 chip 之外的合法处：本仓当前仅 InputBar 一处在用，
#    要求底栏改成单行横滑后全文件不再出现 FlowRow。
if grep -q 'FlowRow' "$UI"; then
  fail "1 底栏仍用 FlowRow（要求单行横滑，不得换行）: $(grep -n 'FlowRow' "$UI" | head -3 | tr '\n' ' ')"
else
  pass "1 无 FlowRow（单行约束）"
fi

# 2) InputBar 里有 horizontalScroll（chip 行）
# InputBar 本体先落到临时文件再 grep：`awk ... | grep -q` 在 `set -o pipefail` 下会因为
# grep 命中即退出、awk 继续写已关闭管道拿到 SIGPIPE(141) 而把整条 pipeline 判成失败。
INPUTBAR_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP"' EXIT
awk '/private fun InputBar\(/,/^@Composable/' "$UI" > "$INPUTBAR_DUMP"

if grep -q 'horizontalScroll' "$INPUTBAR_DUMP"; then
  pass "2 InputBar 存在 horizontalScroll"
else
  fail "2 InputBar 缺 horizontalScroll（chip 行无法横滑）"
fi

# 3) 常驻 chip 行（反向断言，composer-panel-r1 授权改写）：用户 2026-12-11 17:25 真机反馈把
#    「ctx / 推理 / 模型 / 插件」整行低频 chip 收进「＋」面板、上下文 chip 不迁移 ⇒ 原「四段按源码位置
#    单调递增」的口径被推翻，改判「四段在 InputBar 体内都不存在 + ＋ 面板接管」，编号不变。
missing=""
for n in 'ctx ' '"推理 ' 'modelChipLabel(' 'Text("插件"'; do
  grep -qF "$n" "$INPUTBAR_DUMP" && missing="$missing 仍有常驻「$n」"
done
grep -qF 'ComposerPanel(' "$INPUTBAR_DUMP" || missing="$missing InputBar 没挂 ＋ 面板"
# composer-panel-toggle-r1 改写（意图不变，编号不变）：开合键「只开」= clickable(enabled = !panelExpanded)
# { panelExpanded = true }；android-queue-sheet-r1 真机复报修复：Popup 改 focusable = true 独占外部触摸
#（旧 focusable=false 下点 × 的 DOWN 先 outside-dismiss，UP 透传宿主又触发 click；旧 toggle 会翻回 true）。
grep -qF 'clickable(enabled = !panelExpanded) { panelExpanded = true }' "$INPUTBAR_DUMP" || missing="$missing InputBar 没接面板开合（＋ 浮标/徽标的只开回调）"
# 反向断言（阴控）：出现 toggle 语义必红。
grep -qF 'panelExpanded = !panelExpanded' "$INPUTBAR_DUMP" && missing="$missing ＋ 键/徽标又写回 toggle（点 × 收回后会被同一手势翻回展开）"
if [ -z "$missing" ]; then
  pass "3 反向断言：常驻 chip 行已删（ctx/推理/模型/插件 均不在 InputBar），由 ＋ 面板接管"
else
  fail "3 常驻 chip 行未删净:$missing"
fi

# 4) 插件面板三段语义标题（B1 契约 §3）；未实现记 SKIP 不记 PASS
missing=""
for t in '主机已安装' '本机 hub 已加载' '客户端接入点'; do
  grep -q "$t" "$UI" || missing="$missing $t"
done
if [ -z "${missing:-}" ]; then pass "4 插件面板三段标题齐"; else
  if grep -q '主机已安装' "$UI"; then fail "4 插件面板缺段标题:$missing"; else skip "4 插件面板三段标题未实现（B1 契约落地前）"; fi
fi

# 5) 横滑行的可点区域高度（>=40dp 的 padding/height 声明存在）
if grep -Eq 'vertical = 7\.dp|vertical = 8\.dp|heightIn\(min = 40' "$INPUTBAR_DUMP"; then
  pass "5 chip 行可点高度声明存在"
else
  skip "5 未能静态判定 chip 高度（需真机 uiautomator）"
fi

# 6) LazyList key 检查沿用上一轮脚本
LK="$REPO/archive/ui-r2/check-lazy-keys.sh"
if [ -f "$LK" ]; then
  if bash "$LK" >/tmp/check-ui-lazyk.log 2>&1; then pass "6 lazy key 检查"; else fail "6 lazy key 检查 exit=$? log=/tmp/check-ui-lazyk.log"; fi
else
  skip "6 缺 check-lazy-keys.sh"
fi

# ---------- mobile-r6：路径选择体验 / 抽屉冗余入口 / 长按一致 ----------
# 7) 路径展示统一走纯函数（1a/1b）：只允许一处实现 + 展示处调用
missing=""
for fn in 'internal fun shortenPath(' 'internal fun pathDisplayLabel(' 'internal fun resolveHomePath(' \
          'internal fun guessHome(' 'internal fun localPathSuggestions(' 'internal fun completeDirPath('; do
  grep -qF "$fn" "$UI" || missing="$missing ${fn#internal fun }"
done
if [ -z "$missing" ]; then pass "7 路径纯函数齐（shortenPath/pathDisplayLabel/resolveHomePath/guessHome/localPathSuggestions/completeDirPath）"; else
  fail "7 路径纯函数缺:$missing"
fi
n_disp=$(grep -cF 'pathDisplayLabel(' "$UI")
n_short=$(grep -cF 'shortenPath(' "$UI")
if [ "${n_disp:-0}" -ge 3 ] && [ "${n_short:-0}" -ge 2 ]; then
  pass "7b 展示处调用 pathDisplayLabel=$n_disp shortenPath=$n_short"
else
  fail "7b 展示处没统一走缩略函数（pathDisplayLabel=$n_disp<3 或 shortenPath=$n_short<2）"
fi

# 8) 联想候选（1c/1d）：共享输入组件 + 降级文案 + 粘贴入口
missing=""
for needle in 'private fun PathField(' 'private fun PathSuggestionList(' 'private fun PathCandidateRow(' \
              'internal fun pathInputDir(' 'ui.listingHostDisabled' 'ui.listingHostFallback' 'ui.pastePath' 'ui.candidatesHint'; do
  grep -qF "$needle" "$UI" || missing="$missing $needle"
done
n_field=$(grep -cF 'PathField(' "$UI")
if [ -z "$missing" ] && [ "${n_field:-0}" -ge 3 ]; then
  pass "8 联想候选齐（PathField 调用 $n_field 处，含降级文案与粘贴入口）"
else
  fail "8 联想候选缺:$missing（PathField=$n_field<3 或组件缺失）"
fi

# 9) settings-dot-r1（用户 2026-12-13 15:53：「把那个红点/绿点标识连接状态放到外面，竖向的三个点
#    直接进入服务器设置，省的一次展开」）。取代 ui-r18 T2 的「⋮ 里两项」口径（#72 的诉求不变：
#    抽屉里不许有占整行的服务器入口）。判据：
#    ① 抽屉标题行（「Pi」右侧）常驻三色状态点，点它弹「服务器状态」详情；
#    ② DrawerOverflowMenu 体内不再有下拉菜单（无 DropdownMenu / DropdownMenuItem / 菜单文字），
#       ⋮ 的 onClick 直连 onSettings（一次点击到设置页）；
#    ③ 能力不丢：会话长按菜单必须仍有「导出会话（HTML）」，且菜单里不再出现已失效的「文件」。
bad_row=$(grep -cF 'DrawerAction("导出' "$UI")
MENU_DUMP=$(mktemp)
awk '/private fun DrawerOverflowMenu\(/,/^}/' "$UI" > "$MENU_DUMP"
HEADER_DUMP=$(awk '/Text\("Pi", fontSize = 17.sp/,/DrawerOverflowMenu\(/' "$UI")
missing=""
grep -qF 'serverStatusColor(st, c)' "$UI" || missing="$missing 没有三色状态点函数（serverStatusColor）"
grep -qF 'background(statusColor)' <<< "$HEADER_DUMP" || missing="$missing 标题行没有常驻连接状态点"
grep -qF 'clickable { showServerStatus = true }' <<< "$HEADER_DUMP" || missing="$missing 状态点没接「服务器状态」详情"
grep -qF 'contentDescription = Strings.t("ui.serverStatus")' <<< "$HEADER_DUMP" || missing="$missing 状态点缺无障碍文案「服务器状态」"
grep -qF 'DrawerOverflowMenu(onSettings = onSettings)' <<< "$HEADER_DUMP" || missing="$missing 标题行没挂直连设置的 ⋮"
grep -qF 'DropdownMenu(' "$MENU_DUMP" && missing="$missing ⋮ 仍是下拉菜单（应直接进服务器设置）"
grep -qF 'DropdownMenuItem' "$MENU_DUMP" && missing="$missing ⋮ 仍有菜单项（应直接进服务器设置）"
grep -qF 'Text("服务器设置"' "$MENU_DUMP" && missing="$missing ⋮ 仍画「服务器设置」菜单行"
grep -qF 'Text("服务器状态"' "$MENU_DUMP" && missing="$missing ⋮ 仍画「服务器状态」菜单行"
grep -qF 'onClick = onSettings' "$MENU_DUMP" || missing="$missing ⋮ 的 onClick 没直连 onSettings"
grep -qF 'Text("文件"' "$MENU_DUMP" && missing="$missing ⋮ 内仍有已失效的「文件」入口"
grep -qF 'ui.exportHtml' "$UI" || missing="$missing 会话长按菜单丢了导出会话（HTML）"
if [ "${bad_row:-0}" -eq 0 ] && [ -z "$missing" ]; then
  pass "9 抽屉标题行 = 常驻三色状态点（点开详情）+ ⋮ 直连服务器设置"
else
  fail "9 抽屉 ⋮ 口径不符（DrawerAction导出=$bad_row 缺:$missing）"
fi
rm -f "$MENU_DUMP"

# 10) 长按 / ⋮ 统一到一个动作浮层（#3）
AS=$(grep -cF 'private fun ActionSheet(' "$UI")
AS_CALLS=$(grep -cF 'ActionSheet(' "$UI")
WS_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP"' EXIT
awk '/private fun WorkspaceHeader\(/,/^@Composable/' "$UI" > "$WS_DUMP"
if [ "${AS:-0}" -eq 1 ] && [ "${AS_CALLS:-0}" -ge 3 ]; then
  pass "10 动作浮层唯一（定义 1 处，调用 $AS_CALLS 处）"
else
  fail "10 动作浮层不唯一或未被复用（定义=$AS 调用=$AS_CALLS<3）"
fi
if grep -q 'DropdownMenu(' "$WS_DUMP"; then
  fail "10b 工作区头仍用 DropdownMenu（要求走 ActionSheet）"
else
  pass "10b 工作区头不再有 DropdownMenu"
fi
if grep -q 'onLongClick = onMenu' "$WS_DUMP"; then
  pass "10c 工作区头长按 → 动作浮层"
else
  fail "10c 工作区长按未接动作浮层"
fi
if grep -qF 'onLongClick = { vm.startSessionSelection' "$UI"; then
  fail "10d 会话长按仍直接进全屏选择模式"
else
  pass "10d 会话长按不再直接进选择模式"
fi
# r10 F6：「多选」仍是浮层里的一项（标签改名为「多选（选择会话）」），分享/删除已独立成项。
if grep -qF 'ui.multiSelectSessions' "$UI"; then
  pass "10e 「多选」是浮层里的一项"
else
  fail "10e 浮层里没有「多选」项（期望「多选（选择会话）」）"
fi

# 11) 路径纯函数单测存在且覆盖 1a/1b/1d
T="$REPO/app/src/test/java/dev/pi/hub/PathDisplayTest.kt"
if [ -f "$T" ]; then
  n_t=$(grep -c '@Test' "$T")
  missing=""
  for needle in 'shortenPath' 'pathDisplayLabel' 'resolveHomePath' 'localPathSuggestions' 'pathInputDir'; do
    grep -qF "$needle" "$T" || missing="$missing $needle"
  done
  if [ -z "$missing" ] && [ "${n_t:-0}" -ge 8 ]; then
    pass "11 路径单测 $n_t 条（shortenPath/pathDisplayLabel/resolveHomePath/localPathSuggestions 均覆盖）"
  else
    fail "11 路径单测覆盖不足（@Test=$n_t<8 或缺:$missing）"
  fi
else
  fail "11 缺 $T"
fi

# 12) 教程屏（TUTORIAL-R1）：五个网络场景 + 令牌来源 + 复制入口都在，且不引新依赖
TUT="$REPO/app/src/main/java/dev/pi/hub/Tutorial.kt"
if [ -f "$TUT" ]; then
  missing=""
  for needle in '"lan"' '"hotspot"' '"tailscale"' '"tunnel"' '"proxy"' \
                'pi-hub token --pair' 'pi-hub web' 'pi-hub token' \
                'tutorial.usb.host.reverse' 'tutorial.funnel.host.env' \
                'tutorial.lan.host.install' 'pi-hub restart' 'tutorial.usb.check.refused' \
                'copyToClipboard(' 'fun TutorialScreen('; do
    grep -qF "$needle" "$TUT" || missing="$missing $needle"
  done
  # i18n：含中文注释的命令行文案已迁 `StringsZhCn.kt`（tutorial.* 键）；命令本体在 zh-CN 表里逐字仍在。
  for zh12 in 'adb reverse tcp:6768 tcp:6768' 'PI_HUB_TRUST_FORWARDED_FOR=1' 'pi-hub install --host' 'pi-hub status'; do
    grep -qF "$zh12" "$STRINGS_ZH_KT" || missing="$missing zh-CN 教程文案缺命令 $zh12"
  done
  # 教程不许再教已退役的命令（help-surface.mjs 的 HELP_FORBIDDEN 同口径：listen/serve/pair-code/web-login）
  for dead in 'pi-hub pair-code' 'pi-hub web-login' 'pi-hub listen ' 'pi-hub serve' 'pi-hub devices --revoke'; do
    grep -qF "$dead" "$TUT" && missing="$missing 退役命令:$dead"
  done
  [ -z "$missing" ] && pass "12 教程屏五场景齐全（命令与当前 CLI 一致）" || fail "12 教程屏缺:$missing"
  grep -qE '^package dev\.pi\.hub$' "$TUT" || fail "12 教程屏 package 不是 dev.pi.hub"
  if grep -qE '^import (retrofit|okhttp3\.internal|androidx\.navigation|dagger|io\.ktor)' "$TUT"; then
    fail "12 教程屏引了新依赖"
  fi
else
  fail "12 缺 $TUT"
fi

# ---------- mobile-r7 / A1-a：真·上下文菜单（锚定触点的 Popup，不是 Dialog/全屏 sheet） ----------
# 13) 菜单实现必须是 Popup：同一函数体内有 Popup + focusable，且没有 Dialog / 全屏遮罩
AS_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$AS_DUMP"' EXIT
python3 - "$UI" > "$AS_DUMP" <<'PYEOF'
import sys
lines = open(sys.argv[1], encoding='utf-8').read().split('\n')
start = next(i for i, l in enumerate(lines) if l.startswith('private fun ActionSheet('))
end = start
while lines[end] != '}':
    end += 1
print('\n'.join(lines[start:end + 1]))
PYEOF
missing=""
grep -qF 'Popup(' "$AS_DUMP" || missing="$missing Popup("
grep -qF 'properties = PopupProperties(focusable = true)' "$AS_DUMP" || missing="$missing focusable=true"
grep -qF 'popupPositionProvider' "$AS_DUMP" || missing="$missing popupPositionProvider"
bad=""
grep -qE '\bDialog\(|\bAlertDialog\(|ModalBottomSheet|fillMaxSize\(' "$AS_DUMP" && bad="Dialog/全屏遮罩"
n_touch=$(grep -cF 'class TouchMenuPositionProvider(' "$UI")
if [ -z "$missing" ] && [ -z "$bad" ] && [ "${n_touch:-0}" -eq 1 ]; then
  pass "13 菜单实现是锚定触点的 Popup（focusable=true，无 Dialog/全屏遮罩，位置钳制器 1 处）"
else
  fail "13 菜单不是锚定触点的 Popup（缺:$missing 出现:$bad 位置钳制器=$n_touch）"
fi

# 14) 四处调用点齐全：会话长按 / 工作区长按 / 工作区 ⋮ / 消息气泡长按
n_track=$(grep -cF 'trackPressPoint(' "$UI")          # 1 处定义 + 4 处触点
n_sheet=$(grep -cF 'ActionSheet(' "$UI")              # 1 处定义 + 4 处调用
n_sess=$(grep -cF 'onSessionMenu: (SessionItem, IntOffset) -> Unit' "$UI")
n_ws=$(grep -cF 'onWorkspaceMenu: (Workspace, Int, IntOffset) -> Unit' "$UI")
n_msg=$(grep -cF 'messageMenuActions(' "$UI")         # B-27：L1 定义在 MessageMenu.kt + 2 处调用（用户/助手气泡）
n_msg_sheet=$(grep -cF 'messageSheetActions(' "$UI")   # 1 处定义 + 2 处调用
n_tail=$(grep -cF 'onOpenMenu(press.tail())' "$UI")
n_long=$(grep -cF 'rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)' "$UI")  # B-20：WorkspaceHeader + SessionRow 长按阈值判据
if [ "$n_track" -ge 5 ] && [ "$n_sheet" -ge 5 ] && [ "$n_sess" -eq 2 ] && [ "$n_ws" -ge 1 ] \
   && [ "$n_msg" -ge 2 ] && [ "$n_msg_sheet" -ge 3 ] && [ "$n_tail" -ge 1 ] && [ "$n_long" -ge 1 ]; then
  pass "14 四处触点齐全（trackPressPoint=$n_track ActionSheet=$n_sheet 会话回调=$n_sess 工作区回调=$n_ws 消息菜单=$n_msg sheet=$n_msg_sheet ⋮=$n_tail 会话长按(rowMenuTrigger)=$n_long）"
else
  fail "14 上下文菜单调用点不全（trackPressPoint=$n_track<5 ActionSheet=$n_sheet<5 会话回调=$n_sess≠2 工作区回调=$n_ws 消息菜单=$n_msg<2 sheet=$n_msg_sheet<3 ⋮=$n_tail 会话长按=$n_long）"
fi

# 15) 全仓没有「长按 → 全屏/模态菜单」的路径，消息长按必须落在共享菜单上
#     android-queue-sheet-r1 改写（意图不变，编号不变）：排队独立底部面板是「点击排队徽标」打开的
#     ModalBottomSheet（非长按路径，见 #70）；断言收紧为 ModalBottomSheet( 至多一处且其邻域不得出现
#     onLongClick；长按直进选择模式 / 不带触点菜单仍禁。
bad=""
grep -qF 'onLongClick = { vm.startSessionSelection' "$UI" && bad="$bad 会话长按直进选择模式"
grep -qF 'onLongClick = { onSessionMenu(' "$UI" && bad="$bad 会话长按未带触点"
n_modal_sheet15=$(grep -cF 'ModalBottomSheet(' "$UI")
[ "${n_modal_sheet15:-0}" -le 1 ] || bad="$bad ModalBottomSheet( 多处($n_modal_sheet15)"
grep -B3 -A3 -F 'ModalBottomSheet(' "$UI" | grep -qF 'onLongClick' && bad="$bad ModalBottomSheet 在长按路径"
n_msg_long=$(grep -cF 'onLongClick = { menuOpen = true }' "$UI")
if [ -z "$bad" ] && [ "${n_msg_long:-0}" -ge 2 ]; then
  pass "15 无长按直进全屏/模态（消息气泡长按开菜单 $n_msg_long 处）"
else
  fail "15 仍有长按直进全屏/模态的路径:$bad（消息长按 $n_msg_long<2）"
fi

# ---------- mobile-r7 / A1-c：/stats 的回合级速率字段（只增，缺失不显示） ----------
API="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
missing=""
for needle in 'val tokensPerSecond: Double? = null' 'val cacheHitRate: Double? = null' \
              'optDouble("tokensPerSecond"' 'optDouble("cacheHitRate"'; do
  grep -qF "$needle" "$API" || missing="$missing $needle"
done
n_use=$(grep -cF 'server.tokensPerSecond?.let' "$UI")
n_use2=$(grep -cF 'server.cacheHitRate?.let' "$UI")
if [ -z "$missing" ] && [ "$n_use" -eq 1 ] && [ "$n_use2" -eq 1 ]; then
  pass "16 速率字段可选（可空解析 + 统计面板 ?.let 各 1 处，缺失不显示）"
else
  fail "16 速率字段接线不全（缺:$missing tokensPerSecond?.let=$n_use cacheHitRate?.let=$n_use2）"
fi


# ---------- mobile-r9 / A2：跨端一致性（PLAN plans/r9-consistency） ----------
THEME="$REPO/app/src/main/java/dev/pi/hub/Theme.kt"
VM="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
FMT="$REPO/app/src/test/java/dev/pi/hub/FormatTimeTest.kt"

# 17) 会话长按菜单（web-pin-menu-r1 U2 精简）：只留列表级操作（重命名 / 删除 / 回收槽位 / 多选 / 固定），
#     内容级操作（复制为新分支 / 导出 / 分享 / 压缩上下文 / 压缩前历史）移到会话内入口 SessionContentTarget。
SESS_DUMP=$(mktemp)
SESSC_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$AS_DUMP" "$SESS_DUMP" "$SESSC_DUMP"' EXIT
python3 - "$UI" > "$SESS_DUMP" <<'PYEOF'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
start = s.find('is ActionSheetTarget.SessionTarget -> ActionSheet(')
end = s.find('is ActionSheetTarget.SessionContentTarget -> SessionContentSheet(', start)
print(s[start:end if end > start else len(s)])
PYEOF
python3 - "$UI" > "$SESSC_DUMP" <<'PYEOF'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
start = s.find('private fun SessionContentSheet(')
print(s[start if start >= 0 else len(s):])
PYEOF
n_sess_actions=$(grep -cF 'SheetAction(' "$SESS_DUMP")
missing=""
for label in 'ui.rename' 'common.delete' 'ui.reclaimInactive' 'ui.unmarkInactive' 'ui.multiSelectSessions' 'ui.pinSession' 'ui.unpin'; do
  grep -qF "t(\"$label\")" "$SESS_DUMP" || missing="$missing $label"
done
for gone in 'ui.forkAsBranch' 'ui.exportHtml' 'ui.share' 'ui.compactContext' 'ui.preCompactHistory'; do
  grep -qF "t(\"$gone\")" "$SESS_DUMP" && missing="$missing 列表菜单残留 $gone"
done
n_content_actions=$(grep -cF 'SheetAction(' "$SESSC_DUMP")
content_order=$(grep -oE 'SheetAction\(t\("[a-zA-Z.]+"\)' "$SESSC_DUMP" | sed -E 's/.*\("([^"]+)".*/\1/' | tr '\n' ',' | sed 's/,$//')
if [ "${n_sess_actions:-0}" -ge 5 ] && [ "${n_content_actions:-0}" -eq 6 ] && [ -z "$missing" ] \
   && [ "$content_order" = 'ui.forkAsBranch,ui.exportHtml,ui.share,ui.compactContext,ui.preCompactHistory' ]; then
  pass "17 会话长按菜单 $n_sess_actions 项列表级（重命名/删除/回收槽位/多选/固定）；会话内菜单 $n_content_actions 项内容级（B-10：分叉/导出/分享/压缩/压缩前历史 + 用量）"
else
  fail "17 会话菜单分流不符（列表 SheetAction=$n_sess_actions 内容 SheetAction=$n_content_actions 预期 6 顺序=$content_order 缺:$missing）"
fi

# 18) 工具卡三类字段：耗时 / 失败色 / 参数段，一路从契约透传到渲染
missing=""
grep -qF 'val toolArgs: String? = null' "$API" || missing="$missing Api.toolArgs"
grep -qF 'val isError: Boolean = false' "$API" || missing="$missing Api.isError"
grep -qF 'toolArgsText(' "$API" || missing="$missing toolArgsText"
grep -qF 'isError = e.optBoolean("isError"' "$VM" || missing="$missing VM.tool_end.isError"
grep -qF 'durationMs = durationMs ?: it[idx].durationMs' "$VM" || missing="$missing VM.tool_end.durationMs"
grep -qF 'formatDurationLabel(' "$UI" || missing="$missing Ui.formatDurationLabel"
grep -qF 'subagent.tool.done' "$UI" || missing="$missing Ui.完成"
grep -qF 'subagent.state.failed' "$UI" || missing="$missing Ui.失败"
grep -qF 'subagent.tool.args' "$UI" || missing="$missing Ui.参数段"
grep -qF 'msg.toolArgs' "$UI" || missing="$missing Ui.toolArgs渲染"
if [ -z "$missing" ]; then
  pass "18 工具卡字段透传齐（durationMs/isError/toolArgs → 完成·耗时/失败红/参数段）"
else
  fail "18 工具卡字段透传缺:$missing"
fi

# 19) 会话菜单三步流程的契约 + ViewModel 薄封装各存在
missing=""
# 端点路径改走生成契约 id（ProtocolPaths.path），旧字面量形态保留兼容。
grep -qF '/name"' "$API" || grep -qF 'ProtocolPaths.path("session-name"' "$API" || missing="$missing POST /name"
grep -qF '/compact"' "$API" || grep -qF 'ProtocolPaths.path("session-compact"' "$API" || missing="$missing POST /compact"
grep -qF '/export"' "$API" || grep -qF 'ProtocolPaths.path("session-export"' "$API" || missing="$missing POST /export"
for fn in 'fun renameSession(' 'fun compactSession(' 'fun exportSession(' 'fun forkSession('; do
  grep -qF "$fn" "$VM" || missing="$missing $fn"
done
if [ -z "$missing" ]; then
  pass "19 会话菜单三步流程齐（rename/compact/export/fork：契约 + ViewModel）"
else
  fail "19 会话菜单流程缺:$missing"
fi

# 20) 深色 token 与网页 CSS 一致：背景 / 主色 / 危险色三值逐字相同
missing=""
grep -qF 'background = Color(0xFF0F1115)' "$THEME" || missing="$missing bg#0f1115"
grep -qF 'primary = Color(0xFF5AA9FF)' "$THEME" || missing="$missing accent#5aa9ff"
grep -qF 'danger = Color(0xFFFF6B6B)' "$THEME" || missing="$missing danger#ff6b6b"
grep -qF 'surface = Color(0xFF151922)' "$THEME" || missing="$missing bg-soft#151922"
if [ -z "$missing" ]; then
  pass "20 深色 token 对齐网页（bg #0f1115 / accent #5aa9ff / danger #ff6b6b / surface #151922）"
else
  fail "20 深色 token 未对齐:$missing"
fi

# 21) 会话行相对时间：纯函数 + 单测
if grep -qF 'internal fun formatTimeRel(' "$UI" && grep -qF 'formatTimeRel(' "$UI" \
   && [ -f "$FMT" ] && grep -qF 'formatTimeRel(' "$FMT"; then
  pass "21 相对时间纯函数 formatTimeRel + 单测存在"
else
  fail "21 相对时间纯函数/单测缺失（Ui.kt formatTimeRel 或 FormatTimeTest.kt）"
fi

# ---------- mobile-r10：历史分页 / 本地缓存 / 表格横滑 / 过程折叠 ----------
MD="$REPO/app/src/main/java/dev/pi/hub/Markdown.kt"
CACHE="$REPO/app/src/main/java/dev/pi/hub/SessionCache.kt"
PAGING="$REPO/app/src/main/java/dev/pi/hub/HistoryPaging.kt"
PAGING_TEST="$REPO/app/src/test/java/dev/pi/hub/HistoryPagingTest.kt"

# 22) 表格必须横滑（整表包在 horizontalScroll 里），且不再按列 weight(1f) 平分宽度
MD_TABLE=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE"' EXIT
awk '/private fun TableBlock\(/,/^\/\*\* 表格单元格归一/' "$MD" > "$MD_TABLE"
if [ -s "$MD_TABLE" ] && grep -q 'horizontalScroll' "$MD_TABLE"; then
  pass "22 表格 TableBlock 有 horizontalScroll"
else
  fail "22 表格没有横滑容器（窄屏会被挤成竖排文字）"
fi
if grep -qE 'weight\(1f\)' "$MD_TABLE"; then
  fail "22b 表格单元格仍用 weight(1f) 平分（会把中文挤成一列一字）"
else
  pass "22b 表格单元格不再平分宽度"
fi
missing=""
for needle in 'TABLE_CELL_MIN' 'TABLE_CELL_MAX' 'internal fun tableCells(' 'rememberTextMeasurer'; do
  grep -qF "$needle" "$MD" || missing="$missing $needle"
done
if [ -z "$missing" ]; then
  pass "22c 表格按内容量宽度（min/max 夹住 + 实测宽度 + cells 归一纯函数）"
else
  fail "22c 表格列宽实现缺:$missing"
fi

# 23) 历史分页：客户端要真的用 before 游标并按「只插前面」的方式并页
# android-sse-dedup-r1 P3：更早一页的 key 分配/去重搬进了纯函数 `planOlderPage`（PagingPrepend.kt，
# 内部调 `planOlderKeys`）⇒ VM 侧的锚点从 `planOlderKeys(` 放宽成「二选一」，意图不变：
# 更早一页仍必须按「已有 key 之下的新 key 只插前面」落地（不得整段再拼一遍）。
missing=""
grep -qF 'fun historyPage(id: String, limit: Int = 0, before: String? = null)' "$API" || missing="$missing Api.historyPage(before)"
grep -qF 'nextBefore' "$API" || missing="$missing Api.nextBefore"
grep -qF 'hasMore' "$API" || missing="$missing Api.hasMore"
grep -qF 'fun loadEarlier()' "$VM" || missing="$missing VM.loadEarlier"
grep -qF 'before = cursor' "$VM" || missing="$missing VM 传 before 游标"
grep -qE '(planOlderKeys|planOlderPage)\(' "$VM" || missing="$missing VM.planOlderKeys/planOlderPage"
grep -qF 'internal fun planOlderKeys(' "$PAGING" || missing="$missing HistoryPaging.planOlderKeys"
# 上一轮把 VM 侧锚点放宽成二选一后，补实上游：更早一页的 key 仍必须由 planOlderKeys 分配（PagingPrepend.kt 调用它）。
PAGING_PREPEND="$REPO/app/src/main/java/dev/pi/hub/PagingPrepend.kt"
grep -qF 'planOlderKeys(' "$PAGING_PREPEND" || missing="$missing PagingPrepend.kt 丢 planOlderKeys("
grep -qF 'mergeNewestPage(' "$VM" || missing="$missing VM.mergeNewestPage"
grep -qF 'internal fun mergeNewestPage(' "$PAGING" || missing="$missing HistoryPaging.mergeNewestPage"
if [ -z "$missing" ]; then
  pass "23 分页契约齐（before 游标 → 更早一页只插前面，key 落在已有 key 之下）"
else
  fail "23 分页实现缺:$missing"
fi
if grep -qF 'vm.loadEarlier()' "$UI" && grep -qF 'nearTop' "$UI"; then
  pass "23b 列表上翻到「加载更早」时自动拉一页（也保留按钮）"
else
  fail "23b 列表没有自动加载更早的触发（nearTop/loadEarlier）"
fi

# 24) 本地缓存：落盘目录 + 开关 + 自动清理档位 + 立即清理 + 关掉即清空
missing=""
grep -qF 'history-cache' "$CACHE" || missing="$missing 落盘目录"
grep -qF 'internal class SessionCache(' "$CACHE" || missing="$missing SessionCache"
grep -qF 'fun clear(retentionDays: Int' "$CACHE" || missing="$missing clear(retentionDays)"
grep -qF 'cacheExpired(' "$CACHE" || missing="$missing cacheExpired 判据"
grep -qF 'internal fun cacheExpired(' "$PAGING" || missing="$missing HistoryPaging.cacheExpired"
grep -qF 'var cacheSessions: Boolean' "$API" || missing="$missing Prefs.cacheSessions"
grep -qF 'var cacheRetentionDays: Int' "$API" || missing="$missing Prefs.cacheRetentionDays"
grep -qF 'fun setCacheEnabled(' "$VM" || missing="$missing VM.setCacheEnabled"
grep -qF 'fun clearCacheNow(' "$VM" || missing="$missing VM.clearCacheNow"
grep -qF 'fun setCacheRetentionDays(' "$VM" || missing="$missing VM.setCacheRetentionDays"
grep -qF 'historyCache.load(' "$VM" || missing="$missing 打开会话先读缓存"
# 缓存里的 messages 必须逐条 parse 成对象；JSONArray(List<String>) 会二次编码 ⇒ 读回全是 null
grep -qF 'JSONArray(kept.map { JSONObject(it) })' "$CACHE" || missing="$missing 缓存消息逐条反序列化"
if grep -qE 'JSONArray\(kept\)' "$CACHE"; then missing="$missing 缓存仍用 JSONArray(kept)（二次编码）"; fi
if [ -z "$missing" ]; then
  pass "24 本地缓存齐（先读缓存上屏 → 再拉最新一页合并；开关/档位/立即清理都在）"
else
  fail "24 本地缓存缺:$missing"
fi
missing=""
for needle in 'settings.cache.title' 'settings.cache.autoClear' 'settings.cache.days7' 'settings.cache.days30' 'settings.cache.off' 'settings.cache.clearNow'; do
  grep -qF "$needle" "$UI" || missing="$missing $needle"
done
if [ -z "$missing" ]; then
  pass "24b 设置页有缓存开关 + 三个清理档位 + 立即清理"
else
  fail "24b 设置页缓存项缺:$missing"
fi
# 关掉缓存必须顺手清空（隐私面：不能留一半）
KEEP=$(python3 - "$VM" <<'PYEOF'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
start = s.find('fun setCacheEnabled(')
end = s.find('\n    }', start)
body = s[start:end if end > 0 else len(s)]
print(1 if 'historyCache.clear(0)' in body else 0)
PYEOF
)
if [ "$KEEP" = 1 ]; then
  pass "24c 关闭缓存时清空已缓存内容"
else
  fail "24c 关闭缓存没有清空已缓存内容（正文会留在磁盘上）"
fi

# 25) 思考过程：正文与底部都能收起（不用翻回标题行）
PROC=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE" "$PROC"' EXIT
awk '/private fun ProcessItem\(/,/^\/\*\* 过程组里的一段思考正文/' "$UI" > "$PROC"
missing=""
grep -qF 'onToggleReasoning = { apply -> onToggleReasoning(msg.key, apply) }' "$PROC" || missing="$missing 思考正文行级折叠入口"
grep -qF '收起过程' "$PROC" || missing="$missing 底部收起入口"
grep -qF 'fun ProcessReasoning(' "$UI" || missing="$missing ProcessReasoning"
# 思考行（ProcessReasoning）：标签行与正文都只折叠当前思考（不再收起整组）+ 长思考默认折 3 行
#（2026-12-23 用户反馈：长思考点关闭应仅折叠当前思考，不能收起整组/跳会话顶）
PR=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE" "$PROC" "$PR"' EXIT
awk '/private fun ProcessReasoning\(/,/^}/' "$UI" > "$PR"
# rewind-entry（#134）按实装改写谓词（意图不变）：标签行/正文行 combinedClickable 长按仍弹「回到此处」。
if grep -qF 'val toggle: () -> Unit' "$PR" \
   && [ "$(grep -cF 'onClick = toggle,' "$PR")" -ge 2 ] \
   && ! grep -qF 'onClick = onCollapse,' "$PR" \
   && grep -qF 'REASONING_COLLAPSE_CHARS' "$PR"; then
  pass "25b 思考行标签/正文都只折叠当前思考 + 长思考折叠阈值"
else
  fail "25b 思考行折叠入口或折叠阈值缺失"
fi
if [ -z "$missing" ] && grep -qF 'onToggleReasoning: ((() -> Unit) -> Unit)? = null' "$UI"; then
  pass "25 过程折叠入口（组头/底部收起整组；思考标签+正文只折叠当前思考）"
else
  fail "25 过程折叠入口缺:$missing"
fi

# 26) 流式稳定：光标内联（不再单独占一行）+ 过程/思考不会在流式结束时自动收起
if grep -qF 'append("▍")' "$MD" && ! grep -qF 'Text("▍"' "$MD"; then
  pass "26 流式光标内联到最后一段正文（不额外占一行）"
else
  fail "26 流式光标仍单独占一行（流式结束会整体上移一行）"
fi
missing=""
grep -qF 'autoExpandedOnce' "$UI" || missing="$missing 过程组不自动收起"
grep -qF 'autoShownOnce' "$UI" || missing="$missing 思考块不自动收起"
if [ -z "$missing" ]; then
  pass "26b 过程组/思考块在流式结束后不再自动折叠（阅读位置不跳）"
else
  fail "26b 仍会随流式结束自动折叠:$missing"
fi

# 27) 分页/缓存纯函数单测覆盖
if [ -f "$PAGING_TEST" ]; then
  n_t=$(grep -c '@Test' "$PAGING_TEST")
  missing=""
  for needle in 'mergeNewestPage' 'planOlderKeys' 'cacheExpired' 'cacheFileName'; do
    grep -qF "$needle" "$PAGING_TEST" || missing="$missing $needle"
  done
  if [ -z "$missing" ] && [ "${n_t:-0}" -ge 10 ]; then
    pass "27 分页/缓存单测 $n_t 条（合并语义 / 更早页 key / 淘汰判据 / 文件名）"
  else
    fail "27 分页/缓存单测不足（@Test=$n_t<10 或缺:$missing）"
  fi
else
  fail "27 缺 $PAGING_TEST"
fi

# 28) 「从服务器获取可用地址」（onboarding-r13）：/v1/reach 接线 + 纯函数 + 真机可见入口
API="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
PICK="$REPO/app/src/main/java/dev/pi/hub/AddressPick.kt"
PICK_TEST="$REPO/app/src/test/java/dev/pi/hub/AddressPickTest.kt"
missing=""
grep -qF 'fun reach(): ReachInfo' "$API" || missing="$missing Api.kt:reach()"
# 端点路径改走生成契约 id（ProtocolPaths.path），旧字面量形态保留兼容。
grep -qF '"/v1/reach"' "$API" || grep -qF 'ProtocolPaths.path("reach"' "$API" || missing="$missing Api.kt:/v1/reach"
grep -qF 'fun suggestReachAddresses(' "$PICK" || missing="$missing AddressPick.kt:suggestReachAddresses"
grep -qF 'fun reachModeLabel(' "$PICK" || missing="$missing AddressPick.kt:reachModeLabel"
grep -qF 'private fun ReachSuggestionSection(' "$UI" || missing="$missing Ui.kt:ReachSuggestionSection"
grep -qF 'onLoadReach = { vm.loadReachSuggestions() }' "$UI" || missing="$missing Ui.kt:接线"
grep -qF 'fun loadReachSuggestions()' "$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt" || missing="$missing ViewModel.kt:loadReachSuggestions"
grep -qF 'suggestReachAddresses' "$PICK_TEST" || missing="$missing AddressPickTest:suggestReachAddresses"
n_reach=$(grep -c '@Test' "$PICK_TEST" 2>/dev/null || echo 0)
if [ -z "$missing" ] && [ "${n_reach:-0}" -ge 12 ]; then
  pass "28 /v1/reach 建议地址接线齐全（纯函数 + 单测 $n_reach 条 + 设置页入口）"
else
  fail "28 /v1/reach 接线缺:$missing（@Test=$n_reach<12）"
fi

# 29) 回答末尾快捷操作行（mobile-r12 F1）+ 顶栏全局自动朗读开关（mobile-r12 F2）
#     口径：只有「轮内最后一条已落定的回答」才挂（不是每条 / 不是底栏常驻），六个键齐，
#     用量标识来自本轮口径的纯函数，顶栏朗读开关与新对话同一行。
TURN_UI="$REPO/app/src/main/java/dev/pi/hub/TurnActions.kt"
TURN_TEST="$REPO/app/src/test/java/dev/pi/hub/TurnActionsTest.kt"
missing=""
[ -f "$TURN_UI" ] || missing="$missing TurnActions.kt"
grep -qF 'internal fun turnTails(' "$TURN_UI" 2>/dev/null || missing="$missing turnTails"
grep -qF 'internal fun turnUsageChips(' "$TURN_UI" 2>/dev/null || missing="$missing turnUsageChips"
grep -qF 'private fun ReplyQuickActions(' "$UI" || missing="$missing ReplyQuickActions"
# 挂点唯一：MessageItem 里只有 tail != null 一处调用（不是每条都挂、不在底栏）
n_qk=$(grep -c 'ReplyQuickActions(' "$UI")
[ "$n_qk" = "2" ] || missing="$missing ReplyQuickActions 调用点=$n_qk≠2(定义+1处)"
# 六个键的 contentDescription 文案
for label in 'common.copy' 'ui.forward' 'ui.readAloud' 'usage.title' 'ui.forkSession' 'ui.rollbackEdit'; do
  awk '/private fun ReplyQuickActions\(/,/^}/' "$UI" | grep -qF "\"$label\"" || missing="$missing 键$label"
done
# 顶栏：自动朗读开关在 ChatTopBar 内、且与新对话同一 Row
grep -qF 'onToggleAutoRead: () -> Unit,' "$UI" || missing="$missing ChatTopBar:autoRead"
grep -qF 'onToggleAutoRead = { vm.toggleAutoRead() }' "$UI" || missing="$missing 顶栏接线"
if [ -f "$TURN_TEST" ]; then
  n_turn=$(grep -c '@Test' "$TURN_TEST")
  [ "${n_turn:-0}" -ge 6 ] || missing="$missing 单测@Test=$n_turn<6"
else
  missing="$missing TurnActionsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "29 回答末尾快捷操作行（6 键 + 本轮用量标识 + 顶栏朗读开关，单测 $n_turn 条）"
else
  fail "29 回答末尾快捷操作行缺:$missing"
fi

# 30) 阅读焦点锚定（mobile-r12 F3）+ 回会话拍底（F4）：没贴底时新内容不许拉动阅读位置
ANCHOR_UI="$REPO/app/src/main/java/dev/pi/hub/ReadAnchor.kt"
ANCHOR_TEST="$REPO/app/src/test/java/dev/pi/hub/ReadAnchorTest.kt"
missing=""
[ -f "$ANCHOR_UI" ] || missing="$missing ReadAnchor.kt"
grep -qF 'internal fun anchorAction(' "$ANCHOR_UI" 2>/dev/null || missing="$missing anchorAction"
grep -qF 'internal fun shouldSnapOnResume(' "$ANCHOR_UI" 2>/dev/null || missing="$missing shouldSnapOnResume"
grep -qF 'anchorAction(held, frame.itemKey' "$UI" || missing="$missing Ui.kt:锚定接线"
grep -qF 'listState.scrollToItem(idx, action.anchor.offsetPx)' "$UI" || missing="$missing Ui.kt:纠偏滚动"
grep -qF 'shouldSnapOnResume(pausedCount, msgCountRef)' "$UI" || missing="$missing Ui.kt:回前台拍底"
grep -qF 'LaunchedEffect(st.currentId, reversed.size)' "$UI" || missing="$missing Ui.kt:切会话拍底"
if [ -f "$ANCHOR_TEST" ]; then
  n_anchor=$(grep -c '@Test' "$ANCHOR_TEST")
  [ "${n_anchor:-0}" -ge 8 ] || missing="$missing 单测@Test=$n_anchor<8"
else
  missing="$missing ReadAnchorTest.kt"
fi
if [ -z "$missing" ]; then
  pass "30 阅读焦点锚定（key 锚 + 切会话/回前台拍底，单测 $n_anchor 条）"
else
  fail "30 阅读焦点锚定缺:$missing"
fi

# 31) 过程区层级（mobile-r12 F5 主选，审计见 plans/mobile-r3/PROCESS-UI-AUDIT.md）
#     口径：组头是唯一「有底色+圆角」的折叠头；组体无底色 + 左侧竖线 + 缩进；思考行是组内纯文本块
#     （字号小于组头、字数用更淡色）；工具卡缩进更深 + 有分隔线；带思考的 assistant 折进组、正文单独成条。
missing=""
# 1) 组外不再有第二个折叠头
grep -qF 'ReasoningBlock' "$UI" && missing="$missing Ui.kt:仍存在 ReasoningBlock"
grep -qF 'private fun ProcessReasoning(' "$UI" || missing="$missing ProcessReasoning"
PROC31=$(mktemp)
REA31=$(mktemp)
TOOL31=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE" "$PROC" "$PR" "$PROC31" "$REA31" "$TOOL31"' EXIT
awk '/private fun ProcessItem\(/,/^\/\*\*$/' "$UI" > "$PROC31"
[ "$(grep -c 'Surface(' "$PROC31")" = "1" ] || missing="$missing 组内折叠卡数≠1"
grep -qF 'drawBehind' "$PROC31" || missing="$missing 组体缺竖线"
grep -qF 'padding(start = 4.dp, top = 6.dp)' "$PROC31" || missing="$missing 组体缩进（收紧后更宽）"
# 2) 思考行（组内子行）：小字号 + 淡色字数（度量比标签更淡一档）
awk '/private fun ProcessReasoning\(/,/^}/' "$UI" > "$REA31"
grep -qF 'fontSize = 11.sp, color = c.secondary' "$REA31" || missing="$missing 思考标签字号"
grep -qF 'color = c.outline' "$REA31" || missing="$missing 思考字数未降权"
# 3) 工具卡：更深缩进 + 分隔线
grep -qF 'private fun ToolRow(' "$UI" || missing="$missing ToolRow"
awk '/private fun ToolRow\(/,/^}/' "$UI" > "$TOOL31"
grep -qF 'padding(start = 4.dp, end = 0.dp, top = 7.dp, bottom = 5.dp)' "$TOOL31" || missing="$missing 工具卡缩进（收紧后更宽）"
grep -qF 'drawBehind' "$TOOL31" || missing="$missing 工具卡分隔线"
# 4) 纯函数：思考并入组 + 键不撞车 + 组头计数文案（process-stats-dividers-r1：跨端 X7）
VM="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
grep -qF 'msg.role == "assistant" && msg.reasoning.isNotBlank()' "$VM" || missing="$missing ViewModel:思考进组"
grep -qF 'key = -pending.first().key' "$VM" || missing="$missing ViewModel:负号命名空间"
grep -qF 'val turnKey: Long = 0L' "$VM" || missing="$missing ViewModel:group.turnKey"
grep -qF 'vm.processGroupTitle' "$VM" || missing="$missing ViewModel:过程组计数标题"
grep -qF '"vm.processGroupTitle" to "过程 · 思考 {reasoning} 轮、调用工具 {tools} 次"' "$STRINGS_ZH_KT" ||
  missing="$missing ViewModel:过程组计数标题 zh-CN 基准被改写"
grep -qF 'internal fun liveProcessGroup(' "$VM" || missing="$missing ViewModel:流式实时计数"
# 5) 单测：新语义（组+正文、键唯一、阈值常量）
PGT="$REPO/app/src/test/java/dev/pi/hub/ProcessGroupTest.kt"
for t in 'itemKeysAreUnique' 'finalAnswerThinkingSitsInsideTheGroupBeforeTheText' 'reasoningCollapseThresholdIsNamedConstant'; do
  grep -qF "fun $t(" "$PGT" || missing="$missing 单测:$t"
done
if [ -z "$missing" ]; then
  pass "31 过程区层级（组头唯一折叠卡 / 组体竖线+缩进 / 思考行降级 / 工具卡更深 / 思考进组）"
else
  fail "31 过程区层级缺:$missing"
fi

# ---------- 32 工作区语义（F-1/F-4/F-6） ----------
#     口径：cwd 先归一化再分组；隐藏有恢复入口；主机详情页默认 cwd 展开 ~ 且校验绝对路径。
missing=""
WP="$REPO/app/src/main/java/dev/pi/hub/WorkspacePaths.kt"
WPT="$REPO/app/src/test/java/dev/pi/hub/WorkspacePathsTest.kt"
grep -qF 'internal fun normalizeCwd(raw: String?): String' "$WP" || missing="$missing WorkspacePaths:normalizeCwd"
grep -qF 'normalizeCwd(s.optStringOrNull("cwd"))' "$API" || missing="$missing Api:cwd 未归一化"
grep -qF 'val hiddenNorm = hidden.map(::normalizeCwd).toSet()' "$VM" || missing="$missing ViewModel:orderWorkspaces 未归一化"
grep -qF 'fun unhideWorkspace(path: String)' "$VM" || missing="$missing ViewModel:unhideWorkspace"
grep -qF 'val hiddenWorkspaces: List<String> = emptyList()' "$VM" || missing="$missing UiState:hiddenWorkspaces"
grep -qF 'onUnhideWorkspace(path)' "$UI" || missing="$missing Ui:取消隐藏入口"
grep -qF 'settings.hidden.title' "$UI" || missing="$missing Ui:已隐藏工作区块"
grep -qF 'resolveHomePath(cwd, _state.value.home).trim()' "$VM" || missing="$missing 主机详情:未展开 ~"
grep -qF 'cwdText.isBlank() || resolveHomePath(cwdText, home).trim().startsWith("/")' "$UI" || missing="$missing 主机详情:未校验绝对路径"
for t in '尾斜杠与重复斜杠合并' '点与点点按 POSIX 折叠' '幂等'; do
  grep -qF "$t" "$WPT" || missing="$missing 单测:$t"
done
if [ -z "$missing" ]; then
  pass "32 工作区语义（cwd 归一化 / 隐藏可恢复 / 设置页 ~ 展开+绝对路径校验）"
else
  fail "32 工作区语义缺:$missing"
fi

# ---------- 33 会话列表分页契约（服务端 total/truncated + before 游标） ----------
missing=""
grep -qF 'data class SessionPage(' "$API" || missing="$missing Api:SessionPage"
grep -qF 'val total: Int' "$API" && grep -qF 'val truncated: Boolean' "$API" || missing="$missing Api:total/truncated"
grep -qF 'fun sessions(' "$API" && grep -qF 'cwd: String? = null' "$API" && grep -qF 'hideEmpty: Boolean = false' "$API" || missing="$missing Api:返回 SessionPage 缺 cwd/hideEmpty"
grep -qF 'sessionsTotal = page.total' "$VM" || missing="$missing connect:未接 total"
grep -qF 'sessionsFull = full || !page.truncated' "$VM" || missing="$missing refresh:未按 truncated 判全量"
grep -qF 'ensureApi().sessions(limit = FULL_SESSIONS_LIMIT, before = before)' "$VM" || missing="$missing fetchAll:未翻 before 游标"
grep -qF '加载更早会话' "$UI" || missing="$missing Ui:组内加载更早会话提示"
if [ -z "$missing" ]; then
  pass "33 会话列表分页契约（SessionPage.total/truncated + before 翻页 + 截断提示）"
else
  fail "33 会话列表分页契约缺:$missing"
fi

# ---------- 34 字号档位常驻（真机反馈「字号调节无法使用」） ----------
# 以前档位 chips 包在 `if (fontScale != "follow")` 里，而默认就是 follow ⇒ 「显示」页只有一个
# switch，用户找不到任何可点的字号档位。现在 chips 常驻、点任一档位直接落成手动档。
missing=""
grep -qF 'fontScale != "follow"' "$SETTINGS_KT" && missing="$missing Settings:档位仍被 follow 挡住"
grep -qF 'internal fun FontScaleSection(' "$SETTINGS_KT" || missing="$missing Settings:FontScaleSection 缺失"
for t in '"small" to "settings.font.small"' '"normal" to "settings.font.normal"' '"large" to "settings.font.large"' '"xlarge" to "settings.font.xlarge"' '"xxlarge" to "settings.font.xxlarge"'; do
  grep -qF "$t" "$SETTINGS_KT" || missing="$missing 档位:$t"
done
# i18n-r1：档位文案进 Strings 表，zh-CN 基准值仍逐字钉住（表被改错必红）
for t in '"settings.font.small" to "小"' '"settings.font.normal" to "标准"' '"settings.font.large" to "大"' '"settings.font.xlarge" to "特大"' '"settings.font.xxlarge" to "特大+"'; do
  grep -qF "$t" "$STRINGS_ZH_KT" || missing="$missing 档位文案:$t"
done
grep -qF 't("settings.font.hintFollow")' "$SETTINGS_KT" || missing="$missing Settings:follow 态提示文案键没被消费"
grep -qF '"settings.font.hintFollow" to "当前跟着手机系统的字号缩放' "$STRINGS_ZH_KT" || missing="$missing Settings:follow 态提示文案"
if [ -z "$missing" ]; then
  pass "34 字号档位常驻（chips 不受「跟随系统」开关影响 + follow 态有说明）"
else
  fail "34 字号档位缺:$missing"
fi

# ---------- 35 抽屉 footer 贴底（真机反馈「服务器状态栏悬空」） ----------
# inset 正常报数的机器上，固定 48dp 底边距 = 底栏悬空 + 列表白少 48dp；inset 报 0 的 EMUI
# 又需要这层兜底 ⇒ 只允许走 bottomNavInset()，不允许再写死 padding(bottom = 48.dp)。
# 2026-12-24（client-audit-20261224 A11）：inset 平台读收进 L3 适配文件 Insets.kt，锚点跟到新落点
#（意图不变：兜底唯一实现 + 抽屉真调用 + 系统导航条读数来自 Insets.kt，不许散回 Ui.kt 写死）。
INSETS_KT="$REPO/app/src/main/java/dev/pi/hub/Insets.kt"
missing=""
grep -qF 'internal fun Modifier.bottomNavInset(' "$INSETS_KT" || missing="$missing Insets:bottomNavInset 缺失"
grep -qF 'Column(Modifier.fillMaxSize().bottomNavInset()) {' "$UI_MAIN" || missing="$missing Ui:抽屉未用 bottomNavInset"
grep -qF 'WindowInsets.navigationBars.getBottom(LocalDensity.current)' "$INSETS_KT" || missing="$missing Insets:未读系统导航条 inset"
grep -qF 'padding(bottom = 48.dp)' "$UI_MAIN" && missing="$missing Ui:仍有写死 48dp 底边距"
grep -qF 'padding(bottom = 48.dp)' "$INSETS_KT" && missing="$missing Insets:有写死 48dp 底边距"
if [ -z "$missing" ]; then
  pass "35 抽屉 footer 贴底（inset 优先 + 0 时报 48dp 兜底，无写死 padding）"
else
  fail "35 抽屉 footer 缺:$missing"
fi

# ---------- 36 地址编辑不再靠横向滚动（真机反馈「网址在右边界无法滚动」） ----------
# 单行 TextField 的横向滚动只跟光标走（手指横拖是选区），而编辑行又被「保存/取消」挤掉一半宽，
# 长地址的 host:port 永远够不到 ⇒ 编辑/添加地址一律「整行宽 + 允许折行 + 按钮另起一行」。
# 2026-12-11 追加：**端口不再是独立输入框**（设置页 + 首连页都去掉，用户反馈单独一栏大半是空的）：
# 端口就是地址的一部分，两页只用一句 HintText 说清默认端口（地址里没写就用它）。
missing=""
grep -qF 'private fun AddressEditRow(' "$SETTINGS_KT" || missing="$missing Settings:AddressEditRow 缺失"
grep -qF 'PiFieldRow(label = null, value = value, onChange = onChange, mono = true, maxLines = 3)' "$SETTINGS_KT" \
  || missing="$missing Settings:编辑框未用整行宽+折行"
grep -qF 'trailing: (@Composable () -> Unit)?' "$SETTINGS_KT" && missing="$missing Settings:PiFieldRow 仍有同行 trailing 按钮"
grep -qE '^[[:space:]]+singleLine = true,?$' "$SETTINGS_KT" && missing="$missing Settings:PiTextField 仍写死 singleLine"
grep -qF 'maxLines = maxLines' "$SETTINGS_KT" || missing="$missing Settings:PiTextField 未透传 maxLines"
grep -qF 'placeholder = t("settings.hostDetail.addAddress"),' "$SETTINGS_KT" && grep -qF 'maxLines = 3,' "$SETTINGS_KT" \
  || missing="$missing Settings:添加地址框未允许折行"
grep -qF 'PortField(' "$SETTINGS_KT" && missing="$missing Settings:端口输入框回来了"
grep -qF 'PortField(' "$UI_MAIN" && missing="$missing Ui:首连页端口输入框回来了"
grep -qF 'ui.onboardingPortHint' "$UI_MAIN" || missing="$missing Ui:首连页缺默认端口提示"
grep -qF 'settings.hostDetail.portHint' "$SETTINGS_KT" || missing="$missing Settings:缺默认端口提示"
if [ -z "$missing" ]; then
  pass "36 地址编辑/添加整行宽+折行（不再被按钮挤成需要横向滚动）+ 端口改为提示"
else
  fail "36 地址编辑缺:$missing"
fi

# ---------- #37 展开锚定（mobile-r15 #1，诊断见 plans/mobile-r15/R1-EXPAND.md） ----------
#     口径：reverseLayout 的吸附边在列表末端 ⇒ 组体长高时组头 y 减少 Δ；所以展开态必须上提到
#     MessageList（滚出视口不丢）、组头要实测 y（不猜 scrollBy 符号）、高度动画改 fade 后定量补偿。
#     AD3 修订：期望补偿量取「组体自身高度增长」（独立真源），实测组头位移只做合法性判据
#     （|位移 - growth| ≤ max(4px, 2%×|growth|)）；最多两笔（主补偿 + 残差直接补），绝不循环。
#     **禁止**视口比例阈值（旧的 |Δ| > 0.6×视口 ⇒ 坏值会把大组误判成不能补偿）。
#     贴底不再 bail（PLAN 21:2x 修订后的 (C)）：同一条补偿即可，**不许**再用 contentPadding/reserve 特判。
EXPAND="$REPO/app/src/main/java/dev/pi/hub/ExpandAnchor.kt"
EXPAND_TEST="$REPO/app/src/test/java/dev/pi/hub/ExpandAnchorTest.kt"
PROC2=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE" "$PROC" "$PR" "$PROC2" "$PROC31" "$REA31" "$TOOL31"' EXIT
awk '/private fun ProcessItem\(/,/^\/\*\*$/' "$UI" > "$PROC2"
missing=""
[ -f "$EXPAND" ] || missing="$missing ExpandAnchor.kt"
grep -qF 'internal fun expandCompensationPx(' "$EXPAND" 2>/dev/null || missing="$missing expandCompensationPx"
grep -qF 'internal fun compensationSign(' "$EXPAND" 2>/dev/null || missing="$missing compensationSign"
grep -qF 'internal fun expandCompensation(' "$EXPAND" 2>/dev/null || missing="$missing expandCompensation（单次定量计划）"
grep -qF 'internal fun compensationScrollPx(' "$EXPAND" 2>/dev/null || missing="$missing compensationScrollPx（扣掉探针那 1px）"
grep -qF 'internal fun probeCompensation(' "$EXPAND" 2>/dev/null || missing="$missing probeCompensation（探针结论）"
# AD3：期望值 = 组体高度增长；实测组头位移只做合法性判据（不再拿视口比例当坏值阈值）
grep -qF 'internal fun expandGrowthTolerancePx(' "$EXPAND" 2>/dev/null || missing="$missing expandGrowthTolerancePx（growth 判据容差）"
grep -qF 'internal fun expandGrowthMatchesMeasured(' "$EXPAND" 2>/dev/null || missing="$missing expandGrowthMatchesMeasured（growth 判据）"
grep -qF 'internal fun convergeCompensation(' "$EXPAND" 2>/dev/null || missing="$missing convergeCompensation（第二笔残差）"
grep -qF 'internal fun secondCompensationOutcome(' "$EXPAND" 2>/dev/null || missing="$missing secondCompensationOutcome（第二笔裁决）"
grep -qF 'ExpandCompensation.Rollback' "$EXPAND" 2>/dev/null || missing="$missing ExpandCompensation.Rollback（坏值回滚）"
# 视口比例阈值一律不许回来（|Δ| > 0.6×视口 ⇒ 大组被误判成坏值 = 不补偿）
grep -qE 'MAX_DELTA_RATIO|0\.6f \*|viewportPx' "$EXPAND" && missing="$missing ExpandAnchor 又出现视口比例阈值"
# 旧闭环与贴底 bail 一律不许回来
grep -qF 'compensationStep(' "$EXPAND" && missing="$missing ExpandAnchor 仍有逐帧闭环 compensationStep"
grep -qF 'shouldClampCompensation' "$EXPAND" && missing="$missing ExpandAnchor 仍有贴底 bail shouldClampCompensation"
grep -qF 'shouldClampCompensation' "$UI" && missing="$missing Ui 仍有贴底 bail shouldClampCompensation"
# 不允许再用 contentPadding / reserve 换补偿余量（PLAN 修订后的 (C) 不走预留）
grep -qE 'expandReserve|bottomReserve|reservePx' "$UI" && missing="$missing Ui 又出现展开预留(reserve)特判"
grep -qE 'contentPadding = .*reserve' "$UI" && missing="$missing Ui 用 contentPadding 承载展开预留"
# 展开态上提 + 组头实测 y + 单次补偿 + 回滚
grep -qF 'val expandedGroups = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }' "$UI" || missing="$missing Ui:展开态未上提"
grep -qF 'onGloballyPositioned { onHeaderTop(' "$UI" || missing="$missing Ui:组头无 onGloballyPositioned"
grep -qF 'listState.scrollBy(compensationScrollPx(' "$UI" || missing="$missing Ui:无主补偿"
grep -qF 'convergeCompensation(remaining' "$UI" || missing="$missing Ui:无第二笔残差补偿"
grep -qF 'secondCompensationOutcome(c.px, residual)' "$UI" || missing="$missing Ui:第二笔后未裁决回滚"
grep -qF 'snapshotFlow { listState.isScrollInProgress }.first { !it }' "$UI" || missing="$missing Ui:未等滚动停稳再测"
grep -qF 'snapshotFlow { groupHeight[key] }.first { it != null && it != h0 }' "$UI" || missing="$missing Ui:未等组体高度真的变化"
grep -qF 'val groupHeight = remember(st.currentId) { mutableStateMapOf<Long, Int>() }' "$UI" || missing="$missing Ui:无组体高度表"
grep -qF '.onGloballyPositioned { onGroupHeight(it.size.height) }' "$UI" || missing="$missing Ui:过程组容器未测高度"
grep -qF 'runCatching { listState.scrollToItem(restore.index, restore.offsetPx) }' "$UI" || missing="$missing Ui:坏值未回滚到 toggle 前 scrollPos"
grep -qF 'expandJob.value?.cancel()' "$UI" || missing="$missing Ui:连点/新触摸未作废上一笔补偿"
# expanding 期间阅读锚点 Restore 必须整段跳过（不只 following）
grep -qF 'if (expanding.value) {' "$UI" || missing="$missing Ui:expanding 期间未跳过锚点 Restore"
# 高度动画必须已经换成 fade（同组头 y 口径下不允许逐帧高度动画）
grep -qE 'expandVertically|shrinkVertically' "$PROC2" && missing="$missing ProcessItem 仍有高度动画"
grep -qF 'AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut())' "$PROC2" || missing="$missing ProcessItem 未改 fade"
# 整组入口统一走 onToggleGroup(key)：组头点击 + 底部「收起过程」；思考正文只折叠当前思考并做行级回锚
n_toggle=$(grep -cF 'onToggleGroup(group.key)' "$PROC2")
[ "${n_toggle:-0}" -ge 2 ] || missing="$missing onToggleGroup 入口=$n_toggle<2"
grep -qF 'onToggleReasoning = { apply -> onToggleReasoning(msg.key, apply) }' "$PROC2" || missing="$missing 思考正文未接行级折叠"
grep -qF 'onCollapse = collapse' "$PROC2" && missing="$missing 思考正文仍收起整组"
grep -qE 'override = !expanded|override = false' "$PROC2" && missing="$missing ProcessItem 仍有本地 override 状态"
if [ -f "$EXPAND_TEST" ]; then
  n_exp=$(grep -c '@Test' "$EXPAND_TEST")
  [ "${n_exp:-0}" -ge 12 ] || missing="$missing ExpandAnchorTest @Test=$n_exp<12"
  for t in '组头被顶上去 Δ 就补 Δ' '展开与折叠对称' '容差内不动就不滚' 'growth=2898' 'growth 与实测差 200' '贴底实测样本' 'converge(remaining=50)' 'remaining=-3' 'residual 增大' '1px 探针' 'Stuck' '探针那 1px'; do
    grep -qF "$t" "$EXPAND_TEST" || missing="$missing 单测:$t"
  done
else
  missing="$missing ExpandAnchorTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#37 展开锚定（展开态上提 / 组头实测 y / fade + growth 判据 + 最多两笔定量补偿 / 贴底同一条路，单测 $n_exp 条）"
else
  fail "#37 展开锚定缺:$missing"
fi

# ---------- #38 自动贴底闸门（mobile-r15 #2，诊断见 plans/mobile-r15/R2-SCROLL.md） ----------
#     口径：跟随闸门是唯一裁决者 —— following=false 时只有「用户自己发送」与「本会话首次落位」
#     （一次性）允许贴底；32px 容差不许穿进自动贴底；MessageList 内只留 requestSnapBottom 一个出口。
GATE="$REPO/app/src/main/java/dev/pi/hub/FollowGate.kt"
GATE_TEST="$REPO/app/src/test/java/dev/pi/hub/FollowGateTest.kt"
missing=""
[ -f "$GATE" ] || missing="$missing FollowGate.kt"
grep -qF 'internal enum class SnapReason' "$GATE" 2>/dev/null || missing="$missing SnapReason"
for r in 'ExplicitSend' 'FirstPlace' 'Follow'; do
  grep -qF "    $r," "$GATE" 2>/dev/null || missing="$missing SnapReason.$r"
done
grep -qF 'fun onUserScroll(pos: ScrollPos, movedTowardsNew: Boolean)' "$GATE" 2>/dev/null || missing="$missing onUserScroll"
grep -qF 'fun shouldSnap(reason: SnapReason): Boolean' "$GATE" 2>/dev/null || missing="$missing shouldSnap"
grep -qF 'fun onEnter(sessionId: String?)' "$GATE" 2>/dev/null || missing="$missing onEnter"
grep -qF 'fun onExplicitSend()' "$GATE" 2>/dev/null || missing="$missing onExplicitSend"
grep -qF 'val atBottom: Boolean get() = lastPos?.atBottom == true' "$GATE" 2>/dev/null || missing="$missing 精确贴底口径"
# 单一出口：定义 1 处；调用点覆盖 发送 / 首次落位 / 回前台 / 流式跟随
n_def=$(grep -cF 'fun requestSnapBottom(reason: SnapReason)' "$UI")
n_call=$(grep -cF 'requestSnapBottom(SnapReason.' "$UI")
[ "$n_def" = "1" ] || missing="$missing requestSnapBottom 定义=$n_def≠1"
[ "${n_call:-0}" -ge 4 ] || missing="$missing requestSnapBottom 调用=$n_call<4"
# 旧启发式一律不许回来
grep -qF 'atBottom = true' "$UI" && missing="$missing 仍有 atBottom=true 硬编码"
grep -qF 'snappedFor' "$UI" && missing="$missing 仍有 snappedFor 去重"
n_auto=$(grep -cF 'shouldAutoSnap(' "$UI")
[ "${n_auto:-0}" -eq 0 ] || missing="$missing 自动贴底仍走 shouldAutoSnap（$n_auto 处）"
# F/G 过闸 + 分页锚点按会话/按页计数作废
grep -qF 'if (!gate.following)' "$UI" || missing="$missing 锚点/分页未过闸"
grep -qF 'internal fun pagingAnchorAppliesTo(' "$UI" || missing="$missing pagingAnchorAppliesTo"
grep -qF '!pagingAnchorAppliesTo(anchor, st.currentId, st.olderPagesLoaded)' "$UI" || missing="$missing 分页锚点未带 sessionId/计数"
# 闸门活在 MessageList 外面（卸载重挂不重置）
grep -qF 'val followGate = rememberSaveable(st.currentId, saver = FollowGateSaver) { FollowGate() }' "$UI" \
  || missing="$missing 闸门未提到 MainScreen"
if [ -f "$GATE_TEST" ]; then
  n_gate=$(grep -c '@Test' "$GATE_TEST")
  [ "${n_gate:-0}" -ge 7 ] || missing="$missing FollowGateTest @Test=$n_gate<7"
  for a in 'A1 ' 'A2 ' 'A3 ' 'A4 ' 'A5 '; do
    grep -qF "fun \`$a" "$GATE_TEST" || missing="$missing 单测:$a"
  done
else
  missing="$missing FollowGateTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#38 自动贴底闸门（唯一出口 requestSnapBottom / following=false 只准 explicit+一次性首次落位 / 无 atBottom 硬编码与 snappedFor，单测 $n_gate 条）"
else
  fail "#38 自动贴底闸门缺:$missing"
fi

# ---------- #39 「全部测速」看得见测了几个（vivo 真机反馈「体感只测了一个」） ----------
# 口径（host-settings-r1 改写：地址表搬进主机详情；意图一条未丢）：
#  a) 测全部地址（不是只测生效地址）：probeAllAddresses 取 hostAddresses 全表（空表才回退生效地址）；
#     详情页 probeDetailAddresses 取该主机 `prefs.hostAddressesOf(id)` 全表；
#  b) 进行中把「测速中…」落到每一行（以前只有按钮变字）；
#  c) 测完给一行汇总「已测 N 个地址：X 个可达（最快 M ms），Y 个不可达」，N 与行数可核对。
missing=""
VIEWMODEL="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
API_KT="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
grep -qF 'val urls = _state.value.hostAddresses' "$VIEWMODEL" || missing="$missing 测速未取全表"
PROBE_DETAIL=$(awk '/fun probeDetailAddresses\(/{b=1} b{print} b && /^    }$/{exit}' "$VIEWMODEL")
grep -qF 'prefs.hostAddressesOf(id)' <<< "$PROBE_DETAIL" || missing="$missing 详情页测速未取该主机全表"
grep -qF 'async {' "$API_KT" || missing="$missing probeAddresses 未并发"
grep -qF 'urls.map { raw ->' "$API_KT" || missing="$missing probeAddresses 未遍历全部 url"
grep -qF 'detail.probing -> t("settings.hostDetail.probing")' "$SETTINGS_KT" || missing="$missing 行内无测速中态"
# 地址段四个动作（host-settings-r1：添加 / 一键测速 / 使用最快地址（仅当前主机）/ 自动换线选最快）
grep -qF 'text = if (detail.probing) t("settings.hostDetail.probing") else t("settings.hostDetail.probeAll")' "$SETTINGS_KT" || missing="$missing 测速按钮文案不是「一键测速」"
grep -qF 'title = t("settings.hostDetail.autoFailover")' "$SETTINGS_KT" || missing="$missing 自动换线开关标题"
grep -qF 'text = t("settings.hostDetail.useFastest"),' "$SETTINGS_KT" || missing="$missing 地址段没有「使用最快地址」动作"
grep -qF 'vm.addDetailAddress(newAddress)' "$SETTINGS_KT" || missing="$missing 地址段没有「添加」动作"
grep -qF 'HintText("已连接"' "$SETTINGS_KT" && missing="$missing 地址页还留着重复的「已连接」"
# 「智能推荐连接地址」旁必须有 ⓘ 能解释原理（不是只有结论）
grep -qF 'Icons.Outlined.Info' "$SETTINGS_KT" || missing="$missing 推荐旁无 ⓘ 图标"
grep -qF 'settings.recommend.howTitle' "$SETTINGS_KT" || missing="$missing ⓘ 没有解释弹窗"
grep -qF '推荐从不静默换线' "$STRINGS_ZH_KT" || missing="$missing 解释里没写「从不静默换线」"
grep -qF 'settings.hostDetail.probeSummary' "$SETTINGS_KT" || missing="$missing 缺测速汇总行"
grep -qF 'settings.hostDetail.probeUnreachable' "$SETTINGS_KT" \
  || missing="$missing 汇总行缺不可达计数"
if [ -z "$missing" ]; then
  pass "#39 测速可见性 + 地址页四个动作 + 推荐ⓘ解释"
else
  fail "#39 全部测速可见性缺:$missing"
fi

# ---------- #40-#42 ui-r16 lane D（R5）：输入栏默认一行 + ＋ 提为浮标 ----------
# 口径：用户 2026-12-11 17:25 真机反馈——闪电动画键的「插队/排队」小字挤不下、输入框被撑高 ⇒
# 低频功能（附件/推理强度/模型/插件）收进「＋」面板；用户 2026-12-13（ui-r16 R5）——左侧模式切换单独
# 占太多空间，底部栏收成默认一行（左=模式键、中=文本域、右=停止（仅执行中）/发送），「＋」提到输入框上沿
# 做浮标。**意图不变**：低频功能进面板、顺序有纯函数单测；只换形状。
COMPOSER_PANEL="$REPO/app/src/main/java/dev/pi/hub/ComposerPanel.kt"
INPUT_ACTION_TEST="$REPO/app/src/test/java/dev/pi/hub/InputActionOrderTest.kt"
# 逐函数体 awk（不用全文件 grep）：InputActionColumn / inputActionOrder 都写在列 0，到列 0 的 `}` 收。
ACTION_COLUMN_BODY=$(awk '/^private fun InputActionColumn\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
ORDER_BODY=$(awk '/^internal fun inputActionOrder\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
missing=""
grep -qF 'InputActionColumn(' "$INPUTBAR_DUMP" || missing="$missing InputBar 没调用动作列"
grep -qF 'private fun InputActionColumn(' "$UI_MAIN" || missing="$missing 缺 InputActionColumn 实现"
[ -n "$ACTION_COLUMN_BODY" ] || missing="$missing 抽不到 InputActionColumn 函数体"
grep -qF 'INPUT_ACTION_STOP' <<< "$ACTION_COLUMN_BODY" || missing="$missing 常驻列没有停止格"
grep -qF 'INPUT_ACTION_SEND' <<< "$ACTION_COLUMN_BODY" || missing="$missing 常驻列没有发送格"
# 反向（R5）：常驻列不许再有 ＋ / 扩展面板格（提为浮标了，底部栏才会是一行）
grep -q 'INPUT_ACTION_PLUS\|扩展面板' <<< "$ACTION_COLUMN_BODY" && missing="$missing ＋ 仍占常驻列（R5 要求提为输入框上沿浮标）"
# 反向：常驻列不许再留附件格 / 发送方式格（都进了 ＋ 面板）
grep -qF 'desc = "添加附件"' "$UI_MAIN" && missing="$missing 附件仍常驻在动作列"
grep -qF 'INPUT_ACTION_SEND_MODE' "$UI_MAIN" && missing="$missing 发送方式格仍常驻在动作列"
grep -qF '"⇥ 插队"' "$INPUTBAR_DUMP" && missing="$missing 插队仍是横排长文案 chip"
if [ -z "$missing" ]; then
  pass "#40 常驻动作列只剩 停止/发送（＋ 已提为浮标；附件·推理强度·模型·插件都进面板）"
else
  fail "#40 常驻动作列缺:$missing"
fi

missing=""
grep -qF 'internal fun inputActionOrder(streaming: Boolean): List<String>' "$UI_MAIN" || missing="$missing 缺顺序纯函数"
grep -qF 'inputActionOrder(streaming)' "$UI_MAIN" || missing="$missing 顺序纯函数未被实际调用（死函数）"
grep -qF 'add(INPUT_ACTION_PLUS)' "$UI_MAIN" && missing="$missing 顺序纯函数里仍有 ＋（R5 要求它不在常驻列）"
grep -qF 'internal fun sendModeDesc(steer: Boolean)' "$UI_MAIN" || missing="$missing 缺发送方式无障碍文案函数"
grep -qF 'contentDescription = sendModeDesc(steer)' "$UI_MAIN" || missing="$missing 模式键没挂无障碍文案"
grep -qF 'desc = "扩展面板"' "$UI_MAIN" && missing="$missing 动作列还在画 ＋ 格"
grep -qF 'contentDescription = Strings.t("ui.extensionPanel")' "$INPUTBAR_DUMP" || missing="$missing ＋ 浮标没挂「扩展面板」无障碍文案"
for d in 'ui.stop' 'common.send'; do
  grep -qF "desc = t(\"$d\")" "$UI_MAIN" || missing="$missing 「$d」键不在动作列"
done
# 模式键 icon-only（中文常驻小字已删）+ 单击弹 3 s 气泡（文案来自纯函数，不复用 uiNotice 横幅）
grep -qF 'const val MODE_HINT_MS = 3000L' "$COMPOSER_PANEL" || missing="$missing 缺 MODE_HINT_MS=3000L"
grep -qF 'fun sendModeHint(steer: Boolean): String' "$COMPOSER_PANEL" || missing="$missing 缺 sendModeHint()"
grep -qF 'ModeHintBubble(sendModeHint(hintSteer))' "$UI_MAIN" || missing="$missing 气泡没走 sendModeHint 纯函数"
grep -qF 'delay(MODE_HINT_MS)' "$UI_MAIN" || missing="$missing 气泡没按 MODE_HINT_MS 定时收起"
grep -qF '"插队" else "排队"' "$INPUTBAR_DUMP" && missing="$missing 模式键仍有中文常驻小字"
if [ -z "$missing" ]; then
  pass "#41 顺序/无障碍纯函数 + 停止·发送挂 InputActionCell + ＋ 浮标带「扩展面板」文案 + 模式键 icon-only 且有 3 s 气泡纯函数"
else
  fail "#41 输入栏契约缺:$missing"
fi

missing=""
[ -f "$INPUT_ACTION_TEST" ] || missing="$missing 缺 InputActionOrderTest.kt"
grep -qF 'inputActionOrder(streaming = false)' "$INPUT_ACTION_TEST" || missing="$missing 单测未覆盖空闲态"
grep -qF 'inputActionOrder(streaming = true)' "$INPUT_ACTION_TEST" || missing="$missing 单测未覆盖执行态"
grep -qF 'INPUT_ACTION_SEND' "$INPUT_ACTION_TEST" || missing="$missing 单测未断言发送在最下"
grep -qF 'INPUT_ACTION_STOP' "$INPUT_ACTION_TEST" || missing="$missing 单测未断言停止仅执行中"
# R5：单测必须钉住「＋ 不在常驻列」，否则有人把加号塞回底部栏测试也不会红
grep -qF 'assertFalse(inputActionOrder(streaming = false).contains("plus"))' "$INPUT_ACTION_TEST" \
  || missing="$missing 单测没钉住「＋ 不在常驻列」"
grep -qF 'sendModeDesc(steer = true)' "$INPUT_ACTION_TEST" || missing="$missing 单测未覆盖文案"
if [ -z "$missing" ]; then
  pass "#42 一行/两格顺序有离线单测（InputActionOrderTest：发送最下 / 停止仅执行中 / ＋ 不在常驻列）"
else
  fail "#42 顺序单测缺:$missing"
fi

# ---------- #43 r12 U-3 + user-todo-20261221-r3 单一文案：生成中只保留一个统一状态（不区分首次输出/不画 0 tokens） ----------
missing=""
# dual-client-align-r2 B-25：判据抽到 TurnActions.kt#generatingLabel(GeneratingLabelInput)（A14 禁止 Ui 再定义同名函数）。
grep -qF 'internal fun generatingLabel(input: GeneratingLabelInput)' "$TURN_UI" ||
  missing="$missing TurnActions.kt 缺 generatingLabel 纯函数"
grep -qF 'GeneratingLabel("ui.generating")' "$TURN_UI" ||
  missing="$missing TurnActions.kt generatingLabel 未恒返单一 ui.generating"
grep -qF 'generatingLabel(GeneratingLabelInput(' "$UI_MAIN" || missing="$missing 气泡没走纯函数"
grep -qF 'Strings.t(generating.key)' "$UI_MAIN" || missing="$missing Ui.kt 生成中未按单一 key 取文案"
grep -qF 'fun generatingLabel(' "$UI_MAIN" && missing="$missing Ui.kt 仍有渲染层同名定义（A14）"
GEN_LABEL_FN=$(awk '/^internal fun generatingLabel\(input: GeneratingLabelInput\)/{b=1} b{print} b && /^}$/{exit}' "$TURN_UI" 2>/dev/null)
[ -n "$GEN_LABEL_FN" ] || missing="$missing 抽不到 TurnActions.generatingLabel 函数体"
# 反向（阴控）：恢复等待态/按 totalTokens 分支/旧文案键，任一命中即红。
grep -qF 'input.totalTokens' <<< "$GEN_LABEL_FN" && missing="$missing generatingLabel 仍读 totalTokens（应恒定单一）"
grep -qF 'formatTokens(' <<< "$GEN_LABEL_FN" && missing="$missing generatingLabel 仍返回 tokens 计数"
grep -qF 'ui.generatingWaiting' "$TURN_UI" "$UI_MAIN" "$STRINGS_ZH_KT" "$STRINGS_EN_KT" && missing="$missing 旧等待态键 ui.generatingWaiting 仍在"
grep -qF 'ui.generatingTokens' "$TURN_UI" "$UI_MAIN" "$STRINGS_ZH_KT" "$STRINGS_EN_KT" && missing="$missing 旧按 token 分支键 ui.generatingTokens 仍在"
grep -qF 'generating.tokens' "$UI_MAIN" && missing="$missing Ui.kt 仍按 tokens 分支"
grep -qF '"ui.generating" to "生成中…"' "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 ui.generating 中文文案"
grep -qF '"ui.generating" to "Generating…"' "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 ui.generating 英文文案"
grep -qF '等待首个输出' "$UI_MAIN" "$STRINGS_ZH_KT" && missing="$missing 旧的等待态文案仍在"
grep -qF '等待首个输出' "$REPO/app/src/test/java/dev/pi/hub/GeneratingLabelTest.kt" && missing="$missing 单测仍断言等待态文案"
grep -qF 'generatingLabel(GeneratingLabelInput(0L))' "$REPO/app/src/test/java/dev/pi/hub/GeneratingLabelTest.kt" || missing="$missing 单测未覆盖零用量"
grep -qF '生成中…' "$REPO/app/src/test/java/dev/pi/hub/GeneratingLabelTest.kt" || missing="$missing 单测未钉单一文案「生成中…」"
# 反向：旧写法（直接拼 usage.totalTokens）必须消失
grep -qF '"生成中 · ${formatTokens(view.usage.totalTokens)} tokens"' "$UI_MAIN" && missing="$missing 旧的「0 tokens」直书仍在"
if [ -z "$missing" ]; then
  pass "#43 生成中单一文案 ui.generating（纯函数 TurnActions.kt#generatingLabel 恒定、不读 totalTokens/不返 tokens；Ui 只 Strings.t(key)；无等待态/0 tokens；单测 + 阴控）"
else
  fail "#43 生成中文案缺:$missing"
fi

# ---------- #44 r12 U-2：SSE 不能被 callTimeout 定时掐断（60s 硬上界曾让整轮增量消失） ----------
missing=""
grep -qF 'callTimeout(0, TimeUnit.MILLISECONDS)' "$API_KT" || missing="$missing events 客户端没清 callTimeout"
grep -qF '.readTimeout(90, TimeUnit.SECONDS)' "$API_KT" || missing="$missing events 读超时兜底被删"
grep -qF 'android.util.Log.w("pi-hub-sse"' "$VIEWMODEL" || missing="$missing 断线没落日志（静默吞）"
grep -qF 'if (code == 401 || code == 403 || code == 404)' "$VIEWMODEL" || missing="$missing 4xx 仍一律永久停订"
grep -qF 'code in 400..499' "$VIEWMODEL" && missing="$missing 旧的「4xx 全部 break」仍在"
if [ -z "$missing" ]; then
  pass "#44 SSE 寿命与重连（callTimeout=0 / 断线留痕 / 只有 401·403·404 停订 / 退避重连）"
else
  fail "#44 SSE 寿命与重连缺:$missing"
fi

# ---------- #45 r12 U-2：插队回显要拍回底部（回显无乐观气泡，锚定会把它挤出视口） ----------
missing=""
grep -qF 'val userEchoTick: Int = 0,' "$VIEWMODEL" || missing="$missing UiState 缺 userEchoTick"
grep -qF 'userEchoTick = it.userEchoTick + 1' "$VIEWMODEL" || missing="$missing user_message 分支没递增"
grep -qF 'LaunchedEffect(st.userEchoTick)' "$UI_MAIN" || missing="$missing 列表没监听回显"
grep -qF 'if (st.userEchoTick > 0 && reversed.isNotEmpty()) requestSnapBottom(SnapReason.ExplicitSend)' "$UI_MAIN" \
  || missing="$missing 回显没走 ExplicitSend 贴底"
if [ -z "$missing" ]; then
  pass "#45 插队回显贴底（userEchoTick → ExplicitSend，唯一贴底出口）"
else
  fail "#45 插队回显贴底缺:$missing"
fi

# ---------- #46 r12 U-3：首 token 前不能是一片空白（补「正在写」占位） ----------
missing=""
grep -qF 'internal const val PENDING_ASSISTANT_KEY = Long.MIN_VALUE' "$VIEWMODEL" || missing="$missing 缺占位 key 常量"
grep -qF 'if (streaming && messages.lastOrNull()?.role == "user")' "$VIEWMODEL" || missing="$missing buildDisplayItems 没补占位"
[ -f "$REPO/app/src/test/java/dev/pi/hub/PendingAssistantTest.kt" ] || missing="$missing 缺 PendingAssistantTest.kt"
grep -qF 'PENDING_ASSISTANT_KEY, msg.key' "$REPO/app/src/test/java/dev/pi/hub/PendingAssistantTest.kt" 2>/dev/null \
  || missing="$missing 单测未断言占位 key"
if [ -z "$missing" ]; then
  pass "#46 首 token 前有「正在写」占位（纯函数 + 单测，四问：补/不补/不重复/key 不撞）"
else
  fail "#46 首 token 占位缺:$missing"
fi

# ---------- #47 pin-reorder-r1 P-1/P-2/P-3：固定纯函数存在且被真调用 ----------
PINS="$REPO/app/src/main/java/dev/pi/hub/Pins.kt"
missing=""
[ -f "$PINS" ] || missing="$missing 缺 Pins.kt"
grep -qF 'const val REORDER_GESTURE_ENABLED = false' "$PINS" 2>/dev/null || missing="$missing 缺 REORDER_GESTURE_ENABLED=false"
grep -qF 'fun <T> pinnedFirst(' "$PINS" 2>/dev/null || missing="$missing 缺 pinnedFirst"
grep -qF 'fun movePinned(' "$PINS" 2>/dev/null || missing="$missing 缺 movePinned"
grep -qF 'fun togglePinned(' "$PINS" 2>/dev/null || missing="$missing 缺 togglePinned"
grep -qF 'fun parsePinned(' "$PINS" 2>/dev/null || missing="$missing 缺 parsePinned"
grep -qF 'fun serializePinned(' "$PINS" 2>/dev/null || missing="$missing 缺 serializePinned（写回 Prefs 用）"
# 纯函数不能只躺着：UI 真要按它排、VM 真要按它写盘（否则就是死代码）。
# ui-r17 T3 追加锚点（意图不变）：抽屉行序列搬进纯函数 drawerRows()（DrawerRows.kt），组内固定会话仍按 pinnedFirst 排。
grep -qF 'pinnedFirst(entry.sessions, st.pinnedSessions) { it.id }' "$UI_MAIN" \
  || grep -qF 'pinnedFirst(entry.sessions, pinnedSessionIds.toList()) { it.id }' "$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt" \
  || missing="$missing 抽屉组内会话没按 pinnedFirst 排"
grep -qF 'pinnedFirst(groups, st.pinnedWorkspaces) { it.workspace.path }' "$UI_MAIN" || missing="$missing 工作区没按 pinnedFirst 排"
grep -qF 'togglePinned(_state.value.pinnedSessions, id)' "$VM" || missing="$missing togglePinSession 没走 togglePinned"
grep -qF 'togglePinned(_state.value.pinnedWorkspaces, canonical)' "$VM" || missing="$missing togglePinWorkspace 没走 togglePinned"
[ -f "$REPO/app/src/test/java/dev/pi/hub/PinsTest.kt" ] || missing="$missing 缺 PinsTest.kt"
if [ -z "$missing" ]; then
  pass "#47 固定纯函数齐（pinnedFirst/movePinned/togglePinned/parse·serialize）+ 开关 false + UI/VM 真调用"
else
  fail "#47 固定纯函数缺:$missing"
fi

# ---------- #48 pin-reorder-r1 §1.1：Prefs 两个有序键（JSON 数组，不进 Keystore） ----------
API_PIN="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
missing=""
grep -qF 'var pinnedSessions: List<String>' "$API_PIN" || missing="$missing 缺 pinnedSessions"
grep -qF 'var pinnedWorkspaces: List<String>' "$API_PIN" || missing="$missing 缺 pinnedWorkspaces"
grep -qF 'get() = parsePinned(scoped.string("pinnedSessions"))' "$API_PIN" || missing="$missing pinnedSessions 读键名不对（R6 按主机分域：scoped.string）"
grep -qF 'get() = parsePinned(scoped.string("pinnedWorkspaces"))' "$API_PIN" || missing="$missing pinnedWorkspaces 读键名不对（R6 按主机分域：scoped.string）"
grep -qF 'scoped.putString("pinnedSessions", serializePinned(v))' "$API_PIN" || missing="$missing pinnedSessions 写回没走 serializePinned（scoped.putString）"
grep -qF 'scoped.putString("pinnedWorkspaces", serializePinned(v))' "$API_PIN" || missing="$missing pinnedWorkspaces 写回没走 serializePinned（scoped.putString）"
grep -qF 'pinnedSessions = prefs.pinnedSessions' "$VM" || missing="$missing VM 初始状态没读 Prefs"
grep -qF 'pinnedWorkspaces = prefs.pinnedWorkspaces' "$VM" || missing="$missing VM 初始状态没读 Prefs"
if [ -z "$missing" ]; then
  pass "#48 Prefs 两个有序键（pinnedSessions/pinnedWorkspaces，JSON 数组 + 初始化回读）"
else
  fail "#48 Prefs 固定键缺:$missing"
fi

# ---------- #49 pin-reorder-r1 §1.3：抽屉徽标 + 两个长按菜单项 ----------
missing=""
grep -qF 'import androidx.compose.material.icons.outlined.PushPin' "$UI_MAIN" || missing="$missing 没 import PushPin"
grep -qF 'contentDescription = t("ui.pinned")' "$UI_MAIN" || missing="$missing 徽标没写「已固定」"
grep -qF 'pinned: Boolean = false,' "$UI_MAIN" || missing="$missing 会话行/工作区头没 pinned 参数"
grep -qF 'ui.pinSession' "$UI_MAIN" || missing="$missing 会话菜单没「固定会话」"
grep -qF 'ui.pinWorkspace' "$UI_MAIN" || missing="$missing 工作区菜单没「固定工作区」"
grep -qF 'ui.unpin' "$UI_MAIN" || missing="$missing 菜单没按状态切到「取消固定」"
grep -qF 'leadingIcon = Icons.Outlined.PushPin' "$UI_MAIN" || missing="$missing 菜单项没用 PushPin 作 leadingIcon"
grep -qF 'onTogglePinSession: (String) -> Unit' "$UI_MAIN" || missing="$missing 抽屉没接 togglePinSession"
grep -qF 'onTogglePinWorkspace: (String) -> Unit' "$UI_MAIN" || missing="$missing 抽屉没接 togglePinWorkspace"
if [ -z "$missing" ]; then
  pass "#49 抽屉固定徽标（PushPin「已固定」）+ 会话/工作区菜单「固定·取消固定」两项"
else
  fail "#49 固定 UI 缺:$missing"
fi

# ---------- #50 composer-panel-r1 C-2：＋ 面板七项存在且被 UI 真消费 ----------
#     ui-r17 T2（用户口径：「功能按钮里面添加一个查看计费和上下文的」）**追加锚点**（意图不变，编号不变）：
#     面板多一项「用量」（排在附件之后），复用已存在的 UsageDialog（showUsage），只加入口不新造弹窗。
#     android-queue-sheet-r1 改写（意图不变，编号不变）：用户 2026-12-19 真机反馈排队项夹在功能菜单里
#     ⇒「排队」移出「＋」功能面板（8→7 项），改由输入栏「排队 N」徽标打开独立底部弹出面板（#70 钉住）。
#     反向断言：composerPanelItems / ComposerPanel.kt 一旦回潮 queue 即红。
COMPOSER_PANEL_T="$REPO/app/src/test/java/dev/pi/hub/ComposerPanelTest.kt"
missing=""
[ -f "$COMPOSER_PANEL" ] || missing="$missing 缺 ComposerPanel.kt"
grep -qF 'fun composerPanelItems(): List<String>' "$COMPOSER_PANEL" || missing="$missing 缺 composerPanelItems()"
grep -qF 'listOf("image", "file", "usage", "reasoning", "model", "subagent", "plugins")' "$COMPOSER_PANEL" || missing="$missing 七项/顺序不符（image·file·usage·reasoning·model·subagent·plugins）"
# 反向断言（android-queue-sheet-r1）：queue 不得回到 ＋ 功能面板（已移独立底部弹出面板）
QUEUE_ITEM50='"queue"'
COMPOSER_ITEMS50=$(awk '/^fun composerPanelItems\(/{b=1} b{print} b && /^$/{exit}' "$COMPOSER_PANEL")
grep -qF "$QUEUE_ITEM50" <<< "$COMPOSER_ITEMS50" && missing="$missing composerPanelItems 又含 queue（排队应走独立底部面板）"
# i18n-r1：id 稳定、文案在 Strings 表（zh-CN 逐字钉成今天的七项；composer.panel.queue 作为兼容键保留）
for t in '"composer.panel.image" to "图片"' '"composer.panel.file" to "文件"' '"composer.panel.usage" to "用量"' '"composer.panel.queue" to "排队"' '"composer.panel.reasoning" to "推理强度"' '"composer.panel.model" to "模型"' '"composer.panel.subagent" to "子代理"' '"composer.panel.plugins" to "插件"'; do
  grep -qF "$t" "$STRINGS_ZH_KT" || missing="$missing 面板文案:$t"
done
grep -qF 'composerPanelItems().forEach' "$UI_MAIN" || missing="$missing UI 没按纯函数顺序渲染面板（死函数）"
grep -qF 'private fun ComposerPanel(' "$UI_MAIN" || missing="$missing 缺 ComposerPanel 实现"
# ui-r16 R5 改写：＋ 从动作列格子变成输入框上方的面板开关；composer-panel-toggle-r1 改写（意图不变）：
# 开合键只开（enabled = !panelExpanded），toggle 会被 Popup outside-dismiss 的 DOWN 翻回展开。
grep -qF 'clickable(enabled = !panelExpanded) { panelExpanded = true }' "$INPUTBAR_DUMP" || missing="$missing ＋ 不是面板开合开关"
# 「点 × 收回后又弹开」修复：弹层 focusable=true 独占外部触摸（同一次点击不再透传宿主）；反向断言禁回退 false。
grep -qF 'PopupProperties(focusable = true)' "$INPUTBAR_DUMP" || missing="$missing ＋ 面板弹层未设 focusable=true（点 × 收回会被同手势透传宿主又弹开）"
grep -qF 'PopupProperties(focusable = false)' "$INPUTBAR_DUMP" && missing="$missing ＋ 面板弹层又回退 focusable=false（点 × 收回后会被同一手势弹开）"
grep -qF 'contentDescription = Strings.t("ui.extensionPanel")' "$UI_MAIN" || missing="$missing 面板没挂无障碍文案"
[ -f "$COMPOSER_PANEL_T" ] || missing="$missing 缺 ComposerPanelTest.kt"
grep -qF 'composerPanelItems()' "$COMPOSER_PANEL_T" 2>/dev/null || missing="$missing 单测未断言六项顺序"
# ui-r17 T2「用量」入口：面板行 → InputBar 回调 → 调用点走既有 showUsage（复用弹窗，不新造）。
grep -qF '"usage" -> ComposerPanelRow(' "$UI_MAIN" || missing="$missing 面板没有「用量」行"
grep -qF 'onOpenUsage: () -> Unit' "$UI_MAIN" || missing="$missing ComposerPanel/InputBar 缺 onOpenUsage 参数"
grep -qF 'onOpenUsage = {' "$INPUTBAR_DUMP" || missing="$missing InputBar 没把「用量」接到 onOpenUsage"
grep -qF 'onOpenUsage = { vm.showUsage() }' "$UI_MAIN" || missing="$missing 调用点没接既有 vm.showUsage()（会变成新造弹窗）"
grep -qF 'private fun UsageDialog(' "$UI_MAIN" || missing="$missing 复用的 UsageDialog 不见了"
if [ -z "$missing" ]; then
  pass "#50 ＋ 面板七项（图片/文件/用量/推理强度/模型/子代理/插件）存在且被 UI 顺序消费（＋用量入口复用 UsageDialog；排队已移出功能面板改独立底部面板 #70）+ 只开语义与 Popup focusable=true（点 × 收回不再被同手势弹开）"
else
  fail "#50 ＋ 面板缺:$missing"
fi

# ---------- #51 composer-panel-r1 C-1：3 s 提示气泡常量与文案 ----------
missing=""
grep -qF 'const val MODE_HINT_MS = 3000L' "$COMPOSER_PANEL" || missing="$missing 缺 MODE_HINT_MS = 3000L"
grep -qF 'Strings.t("composer.sendMode.steer")' "$COMPOSER_PANEL" || missing="$missing 插队气泡没走 Strings.t 键"
grep -qF 'Strings.t("composer.sendMode.followUp")' "$COMPOSER_PANEL" || missing="$missing 排队气泡没走 Strings.t 键"
grep -qF '"composer.sendMode.steer" to "已切到「插队」：这句话马上加进这一轮"' "$STRINGS_ZH_KT" || missing="$missing 插队气泡文案（zh-CN 基准）不符"
grep -qF '"composer.sendMode.followUp" to "已切到「排队」：等这一轮说完再发"' "$STRINGS_ZH_KT" || missing="$missing 排队气泡文案（zh-CN 基准）不符"
grep -qF 'fun sendModeHint(steer: Boolean): String' "$COMPOSER_PANEL" || missing="$missing 缺 sendModeHint()"
grep -qF 'MODE_HINT_MS' "$COMPOSER_PANEL_T" 2>/dev/null || missing="$missing 单测未断言气泡时长"
grep -qF 'sendModeHint(steer = true)' "$COMPOSER_PANEL_T" 2>/dev/null || missing="$missing 单测未断言插队文案"
# 反向：气泡不许复用 uiNotice 横幅（那是服务端提示通道）
grep -qF 'uiNotice' "$INPUTBAR_DUMP" && missing="$missing 气泡复用了 uiNotice 横幅通道"
if [ -z "$missing" ]; then
  pass "#51 模式键 3 s 气泡（MODE_HINT_MS=3000L + 两态文案纯函数 + 不复用 uiNotice）"
else
  fail "#51 气泡缺:$missing"
fi

# ---------- #52 composer-panel-r1 C-3：输入框上方常驻 chip 行已删 ----------
missing=""
grep -qF 'Text("ctx ' "$INPUTBAR_DUMP" && missing="$missing ctx chip 仍在常驻行"
grep -qF 'Text("推理 ' "$INPUTBAR_DUMP" && missing="$missing 推理 chip 仍在常驻行"
grep -qF 'modelChipLabel(' "$INPUTBAR_DUMP" && missing="$missing 模型 chip 仍在常驻行"
grep -qF 'Text("插件"' "$INPUTBAR_DUMP" && missing="$missing 插件 chip 仍在常驻行"
grep -qF 'var reasoningMenu' "$UI_MAIN" && missing="$missing reasoningMenu 常驻触发点仍在"
if [ -z "$missing" ]; then
  pass "#52 常驻 chip 行整行已删（ctx/推理/模型/插件 + reasoningMenu 触发点）"
else
  fail "#52 常驻 chip 行未删净:$missing"
fi

# ---------- #53 scrollbar-r1：滑块长度只由检查点个数决定（位置无关，负相关） ----------
SB="$REPO/app/src/main/java/dev/pi/hub/ChatScrollBar.kt"
SB_TEST="$REPO/app/src/test/java/dev/pi/hub/ChatScrollBarTest.kt"
missing=""
grep -qF 'internal fun windowHeightFor(count: Int): Float' "$SB" || missing="$missing 缺长度纯函数"
grep -qF 'internal const val SCROLL_BAR_VIEWPORT_TICKS' "$SB" || missing="$missing 缺一屏刻度常量"
grep -qF 'heightRatio = barHeight' "$SB" || missing="$missing 帧里长度没走统一值（可能还在用可见跨度）"
grep -qF 'val bottom = ((kMax + 1).toFloat() / count)' "$SB" && missing="$missing 旧的「首末可见刻度跨度」算高度仍在"
grep -qF 'windowHeightFor(4)' "$SB_TEST" || missing="$missing 单测未覆盖窗口高度恒定"
grep -qF 'windowHeightFor 与检查点个数负相关' "$SB_TEST" || missing="$missing 单测未覆盖负相关"
if [ -z "$missing" ]; then
  pass "#53 滑块长度只由检查点个数决定（windowHeightFor + 帧统一取值 + 负相关/位置无关单测）"
else
  fail "#53 滑块长度缺:$missing"
fi


# ---------- #54 r13 C3：无会话也能选模型（待生效 pendingModel → 建会话带 body.model） ----------
#     口径（r13 复核后收紧，规则 30：每条都要「写错也红」）：
#     ① setModel 的 currentId==null 分支只写 pendingModel + `warnLevel = BannerLevel.INFO`（不是「不是 WARN 就行」），
#        且不发任何请求；② 发送路径的 createSession 实参来自 `_state.value.pendingModel`（两行显式局部变量都在）；
#     ③ 建会话成功块（createSession → startSse 之间）里清盘，不是全文件任意一处；
#     ④ 模型弹层打开时补拉模型表，且 refreshExtensions 体内没有「无会话早退」。
missing=""
grep -qF 'val pendingModel: String = ""' "$VM" || missing="$missing UiState.pendingModel"
grep -qF 'pendingModel.ifBlank { null } else sessionModel' "$VM" || missing="$missing UiState.currentModel 回显 pending"
# ① 抽 `if (id == null) { ... return }` 这一块（到该分支的 return 为止，不含有会话分支）
NO_SESSION=$(awk '/fun setModel\(/{f=1} f && /if \(id == null\) \{/{b=1} b{print} b && /^            return$/{exit}' "$VM")
[ -n "$NO_SESSION" ] || missing="$missing 抽不到 setModel 的无会话分支"
grep -qF 'prefs.pendingModel = alias' <<< "$NO_SESSION" || missing="$missing 无会话没写 prefs.pendingModel"
grep -qF 'warnLevel = BannerLevel.INFO' <<< "$NO_SESSION" || missing="$missing 无会话横幅不是 INFO"
grep -qF 'BannerLevel.WARN' <<< "$NO_SESSION" && missing="$missing 无会话仍弹 WARN"
grep -q 'ensureApi()' <<< "$NO_SESSION" && missing="$missing 无会话分支仍发请求"
grep -qF 'vm.modelSelected' <<< "$NO_SESSION" || missing="$missing 无会话 INFO 横幅文案"
grep -qF '先开一个会话再切换模型' "$VM" && missing="$missing 旧的「先开一个会话」WARN 仍在"
grep -qF 'fun createSession(cwd: String, model: String? = null, clientRequestId: String? = null): SessionItem' "$API" || missing="$missing Api.createSession(cwd, model?, clientRequestId?)"
grep -qF 'body.put("model", model)' "$API" || missing="$missing createSession 未带 body.model"
# ② 实参来自 state.pendingModel（改成恒 null 就红）
grep -qF 'val pending = _state.value.pendingModel.takeIf { it.isNotBlank() }' "$VM" || missing="$missing 建会话的 pending 不是取自 _state.value.pendingModel"
grep -qF 'apiNow.createSession(cwd, pending, clientRequestId = createAttempt.key)' "$VM" || missing="$missing 发送路径没带 pending/clientRequestId"
# ③ 成功块位置敏感地清盘
CREATED=$(awk '/apiNow.createSession\(cwd, pending, clientRequestId = createAttempt.key\)/{b=1} b{print} b && /startSse\(id\)/{exit}' "$VM")
grep -qF 'prefs.pendingModel = ""' <<< "$CREATED" || missing="$missing 建会话成功块里没清 prefs.pendingModel"
grep -qF 'pendingModel = "",' <<< "$CREATED" || missing="$missing 建会话成功块里没清 UiState.pendingModel"
# 已断言「建会话成功块」清盘；「有会话切换成功」那半句另算（复核 P2-e②，限定在 setModel 体内）
SET_MODEL=$(awk '/fun setModel\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$SET_MODEL" ] || missing="$missing 抽不到 setModel 函数体"
grep -qF 'prefs.pendingModel = ""' <<< "$SET_MODEL" || missing="$missing setModel 有会话成功分支没清 prefs.pendingModel"
# ④ 弹层补拉模型表 + refreshExtensions 无「无会话早退」
grep -A3 'onOpenModelSheet = {' "$UI_MAIN" | grep -qF 'vm.refreshExtensions()' || missing="$missing 打开模型弹层没补拉模型表"
EXT=$(awk '/fun refreshExtensions\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'currentId == null' <<< "$EXT" && missing="$missing refreshExtensions 里又有「无会话早退」"
grep -qF 'pluginsError = Strings.t("vm.noServerConfig")' <<< "$EXT" || missing="$missing refreshExtensions 未配置时没给错误文案"
if [ -z "$missing" ]; then
  pass "#54 无会话选模型（pendingModel 落盘 + INFO 横幅 + createSession 取 state.pendingModel + 成功块清空 + 弹层无早退）"
else
  fail "#54 无会话选模型缺:$missing"
fi

# ---------- #55 r13 C4：设置合并（连接与配对）+ 多主机数据模型 + 地址表按主机 ----------
#     口径（r13 复核后收紧）：connection 路由存在、旧路由常量与 `normalizeSettingsSection` 死映射都已删
#     （`settingsSection` 不持久化、分类 id 只来自 SETTINGS_CATEGORIES）；Hosts.kt 纯函数 + HostsTest；
#     selectHost 体内真的断开 SSE / 清会话 / 重拉（不是只有签名）；
#     三层路由顺序（host-settings-r1：#55 原「合并页四段」已随主机详情页取代 —— 设置首页四分类 → 主机列表 →
#     主机详情六段，逐函数体判；意图「层级不能接反」不变）；
#     地址表每主机一份（`addresses.<id>`）且迁移决策是纯函数。
HOSTS="$REPO/app/src/main/java/dev/pi/hub/Hosts.kt"
HOSTS_TEST="$REPO/app/src/test/java/dev/pi/hub/HostsTest.kt"
missing=""
grep -qF 'SETTINGS_SECTION_CONNECTION = "connection"' "$SETTINGS_KT" || missing="$missing SETTINGS_SECTION_CONNECTION"
grep -qF 'SETTINGS_SECTION_ADDRESS' "$SETTINGS_KT" && missing="$missing 旧 address 路由仍在"
grep -qF 'SETTINGS_SECTION_PAIRING' "$SETTINGS_KT" && missing="$missing 旧 pairing 路由仍在"
grep -qF 'normalizeSettingsSection' "$SETTINGS_KT" "$VM" && missing="$missing 死代码 normalizeSettingsSection 又回来了"
grep -qF 'private fun ConnectionSettingsPage(' "$SETTINGS_KT" || missing="$missing ConnectionSettingsPage"
grep -qF 'private fun HostsSection(' "$SETTINGS_KT" || missing="$missing HostsSection"
grep -qF 'SettingsPage(title = t("settings.category.connection")' "$SETTINGS_KT" || missing="$missing 页面标题不是「连接与配对」键"
grep -qF '"settings.category.connection" to "连接与配对"' "$STRINGS_ZH_KT" || missing="$missing 页面标题 zh-CN 基准不是「连接与配对」"
grep -qF 'SectionLabel(t("settings.hosts.title"))' "$SETTINGS_KT" || missing="$missing 页面缺「主机」段"
# ui-r16 R3（用户口径）：隐私窗口只罩**主机详情**（含配对/令牌），选主机列表层放开可真机截屏。
# 判据两条：必须按 `inHostDetail` 开；**不得**再按整段 connection 开（旧口径，改回必红）。
grep -qF 'SecureWindow(enabled = inHostDetail)' "$SETTINGS_KT" || missing="$missing 安全窗口没收到主机详情层（inHostDetail）"
grep -qF 'SecureWindow(enabled = section == SETTINGS_SECTION_CONNECTION)' "$SETTINGS_KT" &&
  missing="$missing 安全窗口仍罩着整段连接与配对（选主机页不能截屏）"
grep -qF 'val inHostDetail = section == SETTINGS_SECTION_CONNECTION && st.settingsHostId != null' "$SETTINGS_KT" ||
  missing="$missing inHostDetail 判定丢了"
# 三层结构（host-settings-r1 取代 r13 的「合并页四段顺序」）：设置首页四分类 → 主机列表 → 主机详情六段。
# 逐函数体取（定义顺序与调用顺序无关，文件行号排不出层级）；每层都用 awk 抽体，不用全文件 grep。
HOME_PAGE=$(awk '/^private fun SettingsHomePage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
CONN_PAGE=$(awk '/^private fun ConnectionSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
HOSTS_SEC=$(awk '/^private fun HostsSection\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
DETAIL_PAGE=$(awk '/^private fun HostSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
CATS=$(awk '/^internal val SETTINGS_CATEGORIES/{b=1} b{print} b && /^\)$/{exit}' "$SETTINGS_KT")
# dispatch-r5 A1（DUAL-CLIENT-ALIGN #A2）：首页新增「插件」分类（全局插件信息从会话级 ＋ 面板搬来）
# ⇒ 四类变五类；**主机相关的四类一个都不许少**（层级口径不变，只多一个全局插件入口）。
n_cats=$(grep -c 'SettingsCategory(SETTINGS_SECTION_' <<< "$CATS")
[ "${n_cats:-0}" -eq 5 ] || missing="$missing 设置首页不是五分类（实际 ${n_cats:-0}）"
for cid in SETTINGS_SECTION_CONNECTION SETTINGS_SECTION_DISPLAY SETTINGS_SECTION_DATA SETTINGS_SECTION_ABOUT; do
  grep -qF "$cid" <<< "$CATS" || missing="$missing 设置首页缺分类 $cid"
done
grep -q '服务器运维' <<< "$CATS" && missing="$missing 分类里仍有独立「服务器运维」"
grep -qF 'SETTINGS_CATEGORIES' <<< "$HOME_PAGE" || missing="$missing 设置首页没消费 SETTINGS_CATEGORIES"
grep -qF 'HostSettingsPage(vm, st, hostId' <<< "$CONN_PAGE" || missing="$missing 连接与配对页没接主机详情"
grep -qF 'HostsSection(vm, st)' <<< "$CONN_PAGE" || missing="$missing 连接与配对页没挂主机列表"
grep -qF 'openHostSettings(' <<< "$HOSTS_SEC" || missing="$missing 主机卡片点不进详情（没调 openHostSettings）"
# 主机详情六段顺序（① 主机 → ② 服务器地址 → ③ 配对 → ④ 连接凭据 → ⑤ 服务器运维 → ⑥ 删除主机）
idx_seg1=$(grep -nF 'SectionLabel(t("settings.hostDetail.host"))' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
idx_seg2=$(grep -nF 'SectionLabel(t("settings.hostDetail.serverAddress"))' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
idx_seg3=$(grep -nF 'SectionLabel(t("settings.hostDetail.pairing"))' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
idx_seg4=$(grep -nF 'SectionLabel(t("settings.hostDetail.credentials"))' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
idx_seg5=$(grep -nF 'SectionLabel(t("settings.hostDetail.admin"))' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
idx_seg6=$(grep -nF 'title = { Text(t("settings.hostDetail.deleteHostTitle")) }' <<< "$DETAIL_PAGE" | head -1 | cut -d: -f1)
if [ -z "$idx_seg1" ] || [ -z "$idx_seg2" ] || [ -z "$idx_seg3" ] || [ -z "$idx_seg4" ] ||
   [ -z "$idx_seg5" ] || [ -z "$idx_seg6" ] ||
   [ "$idx_seg1" -ge "$idx_seg2" ] || [ "$idx_seg2" -ge "$idx_seg3" ] ||
   [ "$idx_seg3" -ge "$idx_seg4" ] || [ "$idx_seg4" -ge "$idx_seg5" ] || [ "$idx_seg5" -ge "$idx_seg6" ]; then
  missing="$missing 主机详情六段顺序不是 主机($idx_seg1)→地址($idx_seg2)→配对($idx_seg3)→凭据($idx_seg4)→运维($idx_seg5)→删除($idx_seg6)"
fi
[ -f "$HOSTS" ] || missing="$missing Hosts.kt"
grep -qF 'data class HostProfile(' "$HOSTS" 2>/dev/null || missing="$missing HostProfile"
grep -qF 'internal fun labelFromUrl(' "$HOSTS" 2>/dev/null || missing="$missing labelFromUrl"
grep -qF 'internal fun pickActiveAfterDelete(' "$HOSTS" 2>/dev/null || missing="$missing pickActiveAfterDelete"
grep -qF 'internal fun planLegacyHostMigration(' "$HOSTS" 2>/dev/null || missing="$missing 主机迁移决策纯函数"
grep -qF 'internal fun planLegacyAddressMigration(' "$HOSTS" 2>/dev/null || missing="$missing 地址表迁移决策纯函数"
grep -qF 'internal fun decodeAddresses(' "$HOSTS" 2>/dev/null || missing="$missing 地址表编解码"
grep -qF 'var hosts: List<HostProfile>' "$API" || missing="$missing Prefs.hosts"
grep -qF 'fun hostToken(id: String)' "$API" || missing="$missing 凭据键 token.<id>"
grep -qF 'fun hostDeviceToken(id: String)' "$API" || missing="$missing 凭据键 deviceToken.<id>"
# 地址表每主机一份（P1-1）：键前缀 + 迁移落盘 + 清除
grep -qF 'ADDRESSES_KEY_PREFIX = "addresses."' "$API" || missing="$missing 地址表未按主机存（addresses.<id>）"
grep -qF 'p.getString(ADDRESSES_KEY_PREFIX + host.id' "$API" || missing="$missing 地址表读的不是激活主机那份"
grep -qF 'migrateLegacyHostAddressesIfNeeded()' "$API" || missing="$missing legacy 地址表迁移没接进 init"
grep -qF 'remove(ADDRESSES_KEY_PREFIX + id)' "$API" || missing="$missing 删主机没清它自己的地址表"
# 自动选路写 baseUrl 之前必须再校验一次世代（P1-1 的静默改写就发生在「测速回来时已切主机」）
PROBE=$(awk '/fun probeAllAddresses\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -B3 'selectHostAddress(picked)' <<< "$PROBE" | grep -qF 'if (epoch != hostEpoch) return@launch' ||
  missing="$missing 测速自动选路没在写 baseUrl 前校验主机世代"
grep -qF 'fun selectHost(id: String)' "$VM" || missing="$missing VM.selectHost"
grep -qF 'fun upsertHost(host: HostProfile)' "$VM" || missing="$missing VM.upsertHost"
grep -qF 'fun deleteHost(id: String)' "$VM" || missing="$missing VM.deleteHost"
grep -qF 'fun renameHost(id: String, label: String)' "$VM" || missing="$missing VM.renameHost"
grep -qF 'pickActiveAfterDelete(list, id, prefs.activeHost)' "$VM" || missing="$missing 删除回落在 VM"
grep -qF 'vm.selectHost(host.id)' "$SETTINGS_KT" || missing="$missing 主机行没接显式切换"
# selectHost 体内真行为（空体/漏清理必须红）
SELECT_HOST=$(awk '/fun selectHost\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$SELECT_HOST" ] || missing="$missing 抽不到 selectHost 函数体"
for need in 'prefs.activeHost = id' 'stopSse()' 'currentId = null' 'pendingModel = scope.pendingModel' 'refreshSessions(force = true)' 'refreshModels()'; do
  grep -qF "$need" <<< "$SELECT_HOST" || missing="$missing selectHost 体内缺 $need"
done
# R6（user-todo-20261222）：切主机 = 从本机 scoped 键重读快照（rebuildForHost），不再清全局 activeCwd/pendingModel
grep -qF 'val scope = rebuildForHost(id)' <<< "$SELECT_HOST" || missing="$missing selectHost 没走统一重建 rebuildForHost（R6）"
grep -qF '                activeCwd = scope.activeCwd,' <<< "$SELECT_HOST" || missing="$missing selectHost 没按主机重读 state.activeCwd（R6）"
grep -qF 'prefs.activeCwd = ""' <<< "$SELECT_HOST" && missing="$missing selectHost 还在清全局 prefs.activeCwd（按主机分域后切回 A 会丢）"
grep -qF 'prefs.pendingModel = ""' <<< "$SELECT_HOST" && missing="$missing selectHost 还在清全局 prefs.pendingModel（按主机分域后切回 A 会丢）"
# 切主机竞态：世代号 + 三处在途响应丢弃
grep -qF 'private var hostEpoch = 0' "$VM" || missing="$missing 主机世代号 hostEpoch"
# 世代校验必须落在各自函数体内（全文件 grep 会被 connect 那行满足 ⇒ 写错也绿；r13 复核 P2-e①）
REFRESH_SESSIONS=$(awk '/fun refreshSessions\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$REFRESH_SESSIONS" ] || missing="$missing 抽不到 refreshSessions 函数体"
# 成功/失败两条回调都要丢（只留一条 = 另一种「写错也绿」）
[ "$(grep -c 'if (epoch != hostEpoch)' <<< "$REFRESH_SESSIONS")" -ge 2 ] ||
  missing="$missing refreshSessions 的成功/失败回调没有各自按世代丢弃在途响应"
# 两条陈旧分支各自都要归位 loading（只留一处 = 另一条分支仍会永久转圈；R3 复核 P2）
[ "$(grep -cF 'if (!quiet) _state.update { it.copy(sessionsLoading = false) }' <<< "$REFRESH_SESSIONS")" -ge 2 ] ||
  missing="$missing refreshSessions 只有一条陈旧分支把 sessionsLoading 归位"
CONNECT=$(awk '/fun connect\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$CONNECT" ] || missing="$missing 抽不到 connect 函数体"
grep -qF 'if (epoch != hostEpoch)' <<< "$CONNECT" || missing="$missing connect 没有按世代丢弃在途响应"
REFRESH_MODELS=$(awk '/fun refreshModels\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'if (epoch != hostEpoch)' <<< "$REFRESH_MODELS" || missing="$missing refreshModels 没有按世代丢弃在途响应"
FETCH_ALL=$(awk '/private suspend fun fetchAllSessions\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'if (epoch != hostEpoch)' <<< "$FETCH_ALL" || missing="$missing fetchAllSessions 没有按世代丢弃在途响应"
# 3 个陈旧出口 + 最终成功写入各一处（删任一个都会让某条早退路径永久转圈；R3 复核 P2）
[ "$(grep -cF 'sessionsLoading = false' <<< "$FETCH_ALL")" -ge 4 ] ||
  missing="$missing fetchAllSessions 的陈旧出口没逐个归位 sessionsLoading"
grep -qF '                sessionsLoading = false,' <<< "$SELECT_HOST" || missing="$missing selectHost 没重置 sessionsLoading"
# F4 行为断言（复核 P2-e④）：配对成功而还没有主机时真的建档，且先建主机再写凭据
COMPLETE_PAIRING=$(awk '/private suspend fun completePairing\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$COMPLETE_PAIRING" ] || missing="$missing 抽不到 completePairing 函数体"
grep -qF 'HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, normalizeCwd(prefs.cwd))' <<< "$COMPLETE_PAIRING" ||
  missing="$missing 配对成功没有建 default 主机"
idx_active=$(grep -n 'prefs.activeHost = host.id' <<< "$COMPLETE_PAIRING" | head -1 | cut -d: -f1)
idx_devtok=$(grep -n 'prefs.deviceToken = deviceToken' <<< "$COMPLETE_PAIRING" | head -1 | cut -d: -f1)
if [ -z "$idx_active" ] || [ -z "$idx_devtok" ] || [ "$idx_active" -ge "$idx_devtok" ]; then
  missing="$missing 配对建主机的 activeHost($idx_active) 不在 deviceToken($idx_devtok) 之前"
fi
grep -qF 'hosts = prefs.hosts,' <<< "$COMPLETE_PAIRING" || missing="$missing 配对成功没把 state.hosts 同步"
# P1-1b：claim 在途时切主机 ⇒ 配对结果必须丢弃（世代 + 目标主机；终验 P2 补了「首建同地址主机不算切走」）
grep -qF 'pairingTargetStillCurrent(targetHostId, activeHost.id, activeHost.baseUrl, baseUrl)' <<< "$COMPLETE_PAIRING" ||
  missing="$missing 配对成功没校验目标主机是否还是那台"
grep -qF 'epoch != hostEpoch || !targetStillCurrent' <<< "$COMPLETE_PAIRING" ||
  missing="$missing 配对成功没按世代丢弃在途结果"
grep -qF 'targetStillCurrent && targetHostId.isBlank()' <<< "$COMPLETE_PAIRING" ||
  missing="$missing 首建主机自增世代被误判成「主机已切换」（真实成功的配对会被丢）"
# 分支值也要看：只断言条件不看结果的话，把 false↔true 对调仍会绿（终验 P2）
grep -A1 -F 'targetStillCurrent && targetHostId.isBlank()) {' <<< "$COMPLETE_PAIRING" | grep -qF 'false' ||
  missing="$missing 首建主机分支没有把 switchedAway 置 false"
# 纯函数本体：首连页空白 target 只在地址相同时放行
grep -qF 'internal fun pairingTargetStillCurrent(' "$HOSTS" || missing="$missing 配对目标判定没有抽成纯函数"
PAIRING_GUARD=$(awk '/internal fun pairingTargetStillCurrent\(/{b=1} b{print} b && /^}/{exit}' "$HOSTS")
grep -qF 'normalizeBaseUrl(activeBaseUrl) == normalizeBaseUrl(pairingBaseUrl)' <<< "$PAIRING_GUARD" ||
  missing="$missing 配对目标判定没比对地址"
grep -qF 'return activeHostId == targetHostId' <<< "$PAIRING_GUARD" ||
  missing="$missing 配对目标判定有目标主机时没比对 id"
# P2-b：删到 0 台也要清 prefs.activeCwd（与 selectHost 同口径）
DELETE_HOST=$(awk '/fun deleteHost\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'prefs.activeCwd = ""' <<< "$DELETE_HOST" || missing="$missing deleteHost 零台分支没清 prefs.activeCwd"
# P2-d：建主机后要搬 legacy 地址表（按函数体各查一次：全文件数次数会被搬进别处的写法骗绿；R3 复核 P2）
SAVE_CONFIG=$(awk '/fun saveConfig\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$SAVE_CONFIG" ] || missing="$missing 抽不到 saveConfig 函数体"
grep -qF 'prefs.migrateLegacyHostAddressesIfNeeded()' <<< "$SAVE_CONFIG" ||
  missing="$missing saveConfig 建主机后没调用地址表迁移"
grep -qF 'prefs.migrateLegacyHostAddressesIfNeeded()' <<< "$COMPLETE_PAIRING" ||
  missing="$missing completePairing 建主机后没调用地址表迁移"
if [ -f "$HOSTS_TEST" ]; then
  n_hosts=$(grep -c '@Test' "$HOSTS_TEST")
  [ "${n_hosts:-0}" -ge 19 ] || missing="$missing HostsTest @Test=$n_hosts<19"
  # 真断言调用计数（复核 P2-e⑤）：`assert` 字面量会把 import/注释也算进去，且空测试也能凑数；
  # 要求断言调用数 ≥ 2×@Test（32 个测试至少 64 处断言）。
  n_asserts=$(grep -oE 'assert(Equals|True|False|Null|NotNull|Throws)\(' "$HOSTS_TEST" | wc -l | tr -d ' ')
  [ "${n_asserts:-0}" -ge $((2 * ${n_hosts:-0})) ] ||
    missing="$missing HostsTest 真断言=$n_asserts<2×@Test($((2 * ${n_hosts:-0})))"
  for t in 'labelFromUrl' 'decodeHosts' 'decodeAddresses' 'planLegacyHostMigration' 'planLegacyAddressMigration' 'pairingTargetStillCurrent' 'pickActiveAfterDelete' 'uniqueLabel'; do
    grep -qF "$t" "$HOSTS_TEST" || missing="$missing 单测:$t"
  done
else
  missing="$missing HostsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#55 设置合并 + 多主机（connection 路由 + Hosts 纯函数/单测 + selectHost 真行为 + 地址表按主机 + 世代号）"
else
  fail "#55 设置合并/多主机缺:$missing"
fi

# ---------- #56 r13-fixups R13-1：设备身份三键按主机 ----------
#     口径：键名生成是纯函数（PrefsKeys.scoped / shouldReadLegacy，有离线单测）；有主机读写 `<base>.<hostId>`，
#     没有主机读写 legacy `<base>`；`<base>.<hostId>` 为空时**只读**回落 legacy（旧安装升级配对卡不空），
#     但回落**只在单主机时生效**（多主机时 legacy 值属于旧单主机时代那台 ⇒ 读到新主机卡片上就是串台，R13-1 复核 P1）；
#     写入只落 scoped 键（setter 不再写裸键）；删主机只清它自己的三键，**legacy 键不删**（回退旧 APK 仍可用）。
API="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
KEYGEN="$REPO/app/src/main/java/dev/pi/hub/PrefsKeys.kt"
KEYGEN_TEST="$REPO/app/src/test/java/dev/pi/hub/PrefsKeyTest.kt"
missing=""
grep -qF 'object PrefsKeys' "$KEYGEN" 2>/dev/null || missing="$missing PrefsKeys.kt"
grep -qF 'fun scoped(base: String, hostId: String?)' "$KEYGEN" 2>/dev/null || missing="$missing 键名生成 scoped(base, hostId)"
# 回落判定签名必须带 hostCount（三参单行，便于离线测「两台以上不回落」）
grep -qF 'fun shouldReadLegacy(hostId: String?, scopedValueIsEmpty: Boolean, hostCount: Int)' "$KEYGEN" 2>/dev/null ||
  missing="$missing 只读回落判定纯函数 shouldReadLegacy(hostId, scopedValueIsEmpty, hostCount)"
grep -qF 'scopedValueIsEmpty && hostCount <= 1' "$KEYGEN" || missing="$missing 回落判定没把 hostCount≤1 算进去（多主机串台）"
# 三个 setter 都必须走 identityKey（= PrefsKeys.scoped）而不是写裸键（逐键断言，写错一个就跑红）
grep -qF 'putString(identityKey("deviceId"), v)' "$API" || missing="$missing deviceId setter 没走 identityKey"
grep -qF 'putString(identityKey("deviceName"), v)' "$API" || missing="$missing deviceName setter 没走 identityKey"
grep -qF 'putLong(identityKey("pairedAt"), v)' "$API" || missing="$missing pairedAt setter 没走 identityKey"
n_naked=$(grep -cE 'putString\("(deviceId|deviceName|pairedAt)"' "$API")
[ "${n_naked:-0}" -eq 0 ] || missing="$missing 仍在写裸身份键（$n_naked 处 ⇒ 多主机串台）"
# 主机维度键名模板三处都在（`deviceId.<hostId>` 形状真出现过，不是只有 helper）
for k in deviceId deviceName pairedAt; do
  grep -qF "\"$k.\${id}\"" "$API" || missing="$missing 缺主机维度键 $k.<hostId>"
done
# 只读回落真的接在 getter 上（String 与 Long 两条读路径），且传入的是「当前主机台数」不是恒定量
[ "$(grep -cF 'PrefsKeys.shouldReadLegacy(' "$API")" -ge 2 ] ||
  missing="$missing getter 没走只读回落（$(grep -cF 'PrefsKeys.shouldReadLegacy(' "$API")<2）"
grep -qF 'PrefsKeys.shouldReadLegacy(hostId, scoped.isEmpty(), hostCount)' "$API" ||
  missing="$missing identityString 没把 hostCount 传给回落判定"
grep -qF 'PrefsKeys.shouldReadLegacy(hostId, scoped == 0L, hostCount)' "$API" ||
  missing="$missing identityLong 没把 hostCount 传给回落判定"
HOST_SCOPE=$(awk '/private fun hostScope\(\)/{b=1} b{print} b && /^    }$/{exit}' "$API")
[ -n "$HOST_SCOPE" ] || missing="$missing 抽不到 hostScope（一次读 hosts 拿 id+台数）"
grep -qF 'list.size' <<< "$HOST_SCOPE" || missing="$missing hostScope 没从 hosts.size 取台数"
n_legacy_del=$(grep -cE 'remove\("(deviceId|deviceName|pairedAt)"\)' "$API")
[ "${n_legacy_del:-0}" -eq 0 ] || missing="$missing 删了 legacy 身份键（$n_legacy_del 处，旧 APK 回退会丢展示）"
grep -qF 'clearHostIdentity(id)' "$API" || missing="$missing 删主机没清它自己的身份三键"
# 解除配对仍按主机落空值（三键都清，不是只清 deviceToken）
grep -qF 'prefs.deviceId = ""' "$VM" || missing="$missing 解除配对没清 deviceId"
grep -qF 'prefs.pairedAt = 0L' "$VM" || missing="$missing 解除配对没清 pairedAt"
if [ -f "$KEYGEN_TEST" ]; then
  n_keygen=$(grep -c '@Test' "$KEYGEN_TEST")
  [ "${n_keygen:-0}" -ge 6 ] || missing="$missing PrefsKeyTest @Test=$n_keygen<6"
  n_keygen_asserts=$(grep -oE 'assert(Equals|True|False|Null|NotNull|NotEquals)\(' "$KEYGEN_TEST" | wc -l | tr -d ' ')
  [ "${n_keygen_asserts:-0}" -ge $((2 * ${n_keygen:-0})) ] ||
    missing="$missing PrefsKeyTest 真断言=$n_keygen_asserts<2×@Test($((2 * ${n_keygen:-0})))"
  grep -qF 'PrefsKeys.scoped(' "$KEYGEN_TEST" || missing="$missing 单测没测 scoped"
  grep -qF 'PrefsKeys.shouldReadLegacy(' "$KEYGEN_TEST" || missing="$missing 单测没测只读回落"
  grep -qF 'hostCount = 1)' "$KEYGEN_TEST" || missing="$missing 单测没测单主机回落（hostCount=1）"
  grep -qF 'hostCount = 2)' "$KEYGEN_TEST" || missing="$missing 单测没测多主机不回落（hostCount=2）"
else
  missing="$missing PrefsKeyTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#56 设备身份按主机（PrefsKeys 纯函数 + setter 只落 scoped 键 + 只读回落 legacy（hostCount≤1）+ 删主机只清本机三键 + 单测）"
else
  fail "#56 设备身份按主机缺:$missing"
fi

# ---------- #57 r13-fixups R13-2：主令牌进 SecretStore ----------
#     口径：`token` / `token.<hostId>` 的 getter/setter 一律 secrets.read/write（键名不变，只是值变密文）；
#     Api.kt 里不再有明文的 putString/getString("token…；旧明文迁移不写新代码 —— SecretStore.read 的
#     「非 enc:v1: 前缀 ⇒ 当明文并立刻改写密文」分支仍在（升级路径）。
SECRETS="$REPO/app/src/main/java/dev/pi/hub/SecretStore.kt"
missing=""
TOKEN_PROP=$(awk '/^    var token: String/{b=1} b{print} b && /^$/{exit}' "$API")
[ -n "$TOKEN_PROP" ] || missing="$missing 抽不到 token 属性"
grep -qF 'PrefsKeys.scoped("token"' <<< "$TOKEN_PROP" || missing="$missing token 键名没按主机（token.<hostId>）"
grep -qF 'secrets.read(' <<< "$TOKEN_PROP" || missing="$missing token getter 没走 SecretStore.read"
grep -qF 'secrets.write(' <<< "$TOKEN_PROP" || missing="$missing token setter 没走 SecretStore.write"
n_plain_tok=$(grep -cE '(putString|getString)\("token' "$API")
[ "${n_plain_tok:-0}" -eq 0 ] || missing="$missing Api.kt 仍有明文 prefs 读写 token（${n_plain_tok} 处）"
grep -qF 'fun hostToken(id: String): String = secrets.read("token.$id")' "$API" ||
  missing="$missing hostToken 没走 SecretStore"
grep -qF 'secrets.write("token.${host.id}", plan.token)' "$API" ||
  missing="$missing legacy 令牌迁移落盘没走 SecretStore"
# 迁移路径不写新代码：SecretStore.read 的明文分支必须还在（读一次就改写密文）
grep -qF 'if (!raw.startsWith(PREFIX))' "$SECRETS" || missing="$missing SecretStore 明文迁移分支不见了"
grep -qF 'write(key, plain)' "$SECRETS" || missing="$missing SecretStore 明文分支没改写密文"
if [ -z "$missing" ]; then
  pass "#57 主令牌走 SecretStore（token/token.<hostId> + 无明文 prefs 读写 + 明文迁移经 read 的 enc:v1 分支）"
else
  fail "#57 主令牌进 SecretStore 缺:$missing"
fi

# ---------- #58 r14-hardening H-1/H-2：(切主机时序) ----------
#      口径：**逐函数体**断言（从 `fun <名>(` 声明行 awk 到顶层 `}`），不许可全文件 grep ——
#      r13-tidy P2-e 的「写错也绿」就是全文件满足出来的。四组必满足项：
#      ① fetchAllSessions / refreshServerWorkspaces / openSession 三个函数体内都有 `epoch != hostEpoch` 早退（世代校验）；
#      ② 前两个函数体内同时有 `sessionsLoading = false`（世代早退前必须先复位 loading，否则抽屉永远转圈）；
#      ③ selectHost 函数体内有 `sessionsLoading = false`（切主机即复位：新主机没令牌时 refreshSessions 直接早退）；
#      ④ deleteHost 函数体内有 `prefs.activeCwd = ""`（删光主机不留旧路径）。
VM="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
vm_fn_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?(suspend |inline )*fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM"
}
missing=""
for fn in fetchAllSessions refreshServerWorkspaces openSession selectHost deleteHost; do
  body=$(vm_fn_body "$fn")
  [ -n "$body" ] || missing="$missing 抽不到 $fn 函数体"
done
for fn in fetchAllSessions refreshServerWorkspaces openSession; do
  body=$(vm_fn_body "$fn")
  [ -z "$body" ] && continue
  grep -qF '!= hostEpoch' <<< "$body" || missing="$missing $fn 函数体内没有 epoch != hostEpoch 早退校验（旧主机响应会覆写新主机）"
done
for fn in fetchAllSessions refreshServerWorkspaces; do
  body=$(vm_fn_body "$fn")
  [ -z "$body" ] && continue
  grep -q 'sessionsLoading = false' <<< "$body" || missing="$missing $fn 世代早退没复位 sessionsLoading（抽屉永远转圈）"
done
body=$(vm_fn_body selectHost)
[ -n "$body" ] && ! grep -q 'sessionsLoading = false' <<< "$body" && \
  missing="$missing selectHost 没复位 sessionsLoading（新主机无令牌时 refreshSessions 直接早退）"
body=$(vm_fn_body deleteHost)
[ -n "$body" ] && ! grep -qF 'prefs.activeCwd = ""' <<< "$body" && \
  missing="$missing deleteHost 函数体内没清 prefs.activeCwd（删最后一台会复活旧路径）"
if [ -z "$missing" ]; then
  pass "#58 切主机时序（fetchAllSessions/refreshServerWorkspaces/openSession 逐函数体校 epoch != hostEpoch + 早退复位 sessionsLoading + selectHost 复位 + deleteHost 清 activeCwd）"
else
  fail "#58 切主机时序缺:$missing"
fi

# ---------- #59 host-settings-r1：设置按「主机」重组（三层 + 运维/配对/令牌按主机） ----------
#     口径（PLAN plans/host-settings-r1 §2/§4）：设置首页四分类 →「连接与配对」= 主机列表 → 主机详情（第三层）；
#     运维 / 配对 / 令牌 / 地址表全部以 hostId 为单位；非激活主机的请求不许借激活主机的 api。
#     **逐函数体 awk**（不用全文件 grep）：函数体写错才必红（规则 30 阴性对照见 host-settings-r1/LANE-C.md）。
HUB_SRC="$REPO/app/src/main/java/dev/pi/hub"
HUB_TESTS="$REPO/app/src/test/java/dev/pi/hub"
# hsr1_body <函数名>：从 `    fun <名>(` 到该函数的顶层缩进 `    }`（与 #58 同口径）。
hsr1_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?(suspend |inline )*fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM"
}
missing=""
# a) 首页恰四项、无独立「服务器运维」；独立运维页/常量全仓 0 命中
# dispatch-r5 A1：新增全局「插件」分类 ⇒ 四类变五类（三层与「无独立服务器运维」口径不变）。
n59_cats=$(grep -c 'SettingsCategory(SETTINGS_SECTION_' <<< "$CATS")
[ "${n59_cats:-0}" -eq 5 ] || missing="$missing SETTINGS_CATEGORIES 不是五项(${n59_cats:-0})"
grep -q '服务器运维' <<< "$CATS" && missing="$missing 分类里仍有「服务器运维」"
grep -rqF 'SETTINGS_SECTION_ADMIN' "$HUB_SRC" "$HUB_TESTS" && missing="$missing SETTINGS_SECTION_ADMIN 全仓仍有引用"
grep -rqF 'AdminSettingsPage' "$HUB_SRC" "$HUB_TESTS" && missing="$missing AdminSettingsPage 全仓仍在"
# b) 三层路由（逐函数体）：进详情写 settingsHostId，两个退出层都清
for pair in 'openHostSettings:settingsHostId = host.id' 'closeHostSettings:settingsHostId = null' \
            'closeSettingsSection:settingsHostId = null' 'closeSettings:settingsHostId = null'; do
  fn=${pair%%:*}; want=${pair#*:}
  body=$(hsr1_body "$fn")
  [ -n "$body" ] || { missing="$missing 抽不到 $fn 函数体"; continue; }
  grep -qF "$want" <<< "$body" || missing="$missing $fn 体内没有「$want」（三层路由不闭合）"
done
# c) 运维按主机：四个 *For 存在、无参定义 0 命中、loadAdminStatusFor 体内有归属比对
for fn in loadAdminStatusFor restartHubFor updateHubFor setResumeAfterRestartFor; do
  grep -q "^    fun $fn(" "$VM" || missing="$missing 缺 $fn(hostId)"
done
for fn in loadAdminStatus restartHub updateHub setResumeAfterRestart; do
  grep -qE "^    fun $fn\\(\\s*\\)" "$VM" && missing="$missing 无参 $fn() 定义仍在（双路径）"
done
body=$(hsr1_body loadAdminStatusFor)
# 串台防线只认**早退比对**那一行（host-settings-r1 复核 P1-2）：同函数体内还有写语句
# `adminForHost = hostId` 和状态更新里的 `if (it.adminForHost == hostId)`，泛式 grep 会被它们满足。
grep -qF 'if (_state.value.adminForHost != hostId) return@launch' <<< "$body" \
  || missing="$missing loadAdminStatusFor 缺早退比对 if (_state.value.adminForHost != hostId) return@launch（A 的状态会盖到 B）"
# d) 配对按主机：claim 用该主机 configFor；unpairFor 存在；令牌不进 UiState
body=$(hsr1_body claimPairingFor)
grep -qF 'configFor(' <<< "$body" || missing="$missing claimPairingFor 没用 configFor(（会配到激活主机）"
grep -q '^    fun unpairFor(' "$VM" || missing="$missing 缺 unpairFor(hostId)"
DETAIL_STATE=$(awk '/^data class HostDetailState\(/,/^\)/' "$VM")
[ -n "$DETAIL_STATE" ] || missing="$missing 抽不到 HostDetailState"
grep -qE 'val (token|deviceToken)\b' <<< "$DETAIL_STATE" && missing="$missing HostDetailState 带了令牌字段（令牌不许进 UiState）"
# e) 非激活主机不发请求：详情页动作用 apiFor(/configFor(，不得直接 ensureApi()（体级）
for fn in restartHubFor updateHubFor setResumeAfterRestartFor loadAdminStatusFor; do
  body=$(hsr1_body "$fn")
  grep -qF 'apiFor(hostId)' <<< "$body" || missing="$missing $fn 体内没用 apiFor(hostId)（非激活主机会借激活主机的 api）"
  grep -qF 'ensureApi()' <<< "$body" && missing="$missing $fn 体内直接用了 ensureApi()（只认激活主机配置）"
done
body=$(hsr1_body claimPairingFor)
grep -qF 'ensureApi()' <<< "$body" && missing="$missing claimPairingFor 体内用了 ensureApi()"
body=$(hsr1_body probeDetailAddresses)
grep -qF 'prefs.configFor(id)' <<< "$body" || missing="$missing probeDetailAddresses 没用该主机的 configFor(id) 取令牌"
grep -qF 'if (hostId == _state.value.activeHostId) ensureApi() else HubApi(prefs.configFor(hostId))' "$VM" \
  || missing="$missing apiFor 非激活分支不是 HubApi(prefs.configFor(hostId))"
# f) 列表/详情都用 pairedAt 做配对徽标
body=$(awk '/^private fun HostsSection\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
grep -qF 'hostPairedAt' <<< "$body" || missing="$missing 主机列表没读 hostPairedAt 徽标"
# 配对徽标必须是**去注释后的代码行**（复核 P1-3）：注释「缺 / 0 = 未配对」不算，
# 真正的徽标行 `if (pairedAt > 0) Badge("已配对", …) else Badge("未配对", …)` 删掉必须红。
hosts_code=$(grep -vE '^[[:space:]]*//' <<< "$body")
grep -qE 'pairedAt > 0.*settings.hosts.pairedTag' <<< "$hosts_code" || missing="$missing 主机列表没有「pairedAt > 0 ⇒ 已配对」的代码行"
grep -qF 'settings.hosts.unpairedTag' <<< "$hosts_code" || missing="$missing 主机列表没有「未配对」的代码行"
body=$(awk '/^private fun HostSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
grep -qF 'pairedAt' <<< "$body" || missing="$missing 主机详情没显示 pairedAt"
grep -qF 'if (detail.pairedAt > 0) t("settings.hostDetail.pairedAt", "at" to pairedAtLabel(detail.pairedAt)) else t("settings.hostDetail.unpaired")' <<< "$body" \
  || missing="$missing 详情页配对态不是「0 ⇒ 未配对 / >0 ⇒ 已配对+时间」"
# g) 令牌读取单入口（lane C 收口）：UI 不自建 Prefs 实例，只读 vm.hostTokenOf
[ -n "$(grep -F 'fun hostTokenOf(hostId: String): String = prefs.hostTokenOf(hostId)' "$VM")" ] \
  || missing="$missing VM 缺 hostTokenOf(hostId) 只读访问器"
grep -qF 'vm.hostTokenOf(hostId)' "$SETTINGS_KT" || missing="$missing 详情页没走 vm.hostTokenOf(hostId)"
grep -qF 'Prefs(appContext)' "$SETTINGS_KT" && missing="$missing UI 又自建第二个 Prefs 实例（会重跑 legacy 迁移侧效应）"
# h) 改令牌 = 恢复路径（复核 P1-1）：激活主机必须走 applyEffectiveAddress「唯一入口」——
#    它重建 api + 重连 + **按当前会话重订阅 SSE**；只调 connect() 的话 401 停订后事件流仍是死的。
body=$(hsr1_body setHostTokenFor)
[ -n "$body" ] || missing="$missing 抽不到 setHostTokenFor 函数体"
grep -qF 'applyEffectiveAddress(prefs.baseUrl, silent = true)' <<< "$body" \
  || missing="$missing setHostTokenFor 激活分支没走 applyEffectiveAddress（改对令牌后 SSE 不会重订阅）"
grep -qF 'connect(silent = true)' <<< "$body" \
  && missing="$missing setHostTokenFor 仍直接调 connect(silent = true)（绕过生效地址唯一入口）"
if [ -z "$missing" ]; then
  pass "#59 设置按主机（五分类三层路由 + 运维/配对/令牌按 hostId + 非激活主机不借 apiFor/ensureApi + 配对徽标）"
else
  fail "#59 设置按主机缺:$missing"
fi

# ---------- #60 host-settings-r1 lane F：会话缓存按主机（G8） ----------
#     口径（PLAN plans/host-settings-r1 §1 G8）：磁盘目录 `history-cache/<hostId>/`；ViewModel 每次取用
#     都按 `prefs.activeHost` 现构造实例（不缓存旧主机）；用量/清理只算当前主机；legacy 扁平缓存只在单主机时
#     搬一次（多主机不搬）。**逐函数体 awk**，删任一处必红（阴性对照见 host-settings-r1/LANE-F.md）。
CACHE_KT="$REPO/app/src/main/java/dev/pi/hub/SessionCache.kt"
# cache_body <方法名>：SessionCache.kt 里 `    fun <名>(` 到该类方法顶层的 `    }`。
cache_body() {
  awk -v n="$1" '$0 ~ "^    fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$CACHE_KT"
}
# settings_body <函数名>：Settings.kt 顶层 composable（`private fun <名>(` 在行首）到第一个 4 空格 `}`，
# 与 host-settings-r1 gate.sh 的 dump_fn 同口径（函数体被同名子块截断是既有行为，故文案锚点必须在前段）。
settings_body() {
  awk -v n="$1" 'index($0,"fun " n "("){b=1} b{print} b && /^    }$/{exit}' "$SETTINGS_KT"
}
missing=""
[ -f "$CACHE_KT" ] || missing="$missing 缺 SessionCache.kt"
# a) 目录不再扁平：旧的 `File(context.filesDir, "history-cache")` 平铺写法必须消失，且目录名走纯函数
grep -qF 'File(context.filesDir, "history-cache")' "$CACHE_KT"   && missing="$missing SessionCache 仍用扁平目录 history-cache/（未按 hostId 分）"
grep -qE 'fun cacheHostDirName\(hostId: String\)' "$CACHE_KT"   || missing="$missing 缺纯函数 cacheHostDirName(hostId)"
grep -qF 'cacheHostDirName(hostId)' "$CACHE_KT"   || missing="$missing 目录构造没用 cacheHostDirName(hostId)"
# 类必须收 hostId 参数（单参形状 = 又回到与主机无关）
grep -qE 'internal class SessionCache\(context: Context, hostId: String\)' "$CACHE_KT"   || missing="$missing SessionCache 构造缺 hostId 参数"
# b) legacy 迁移：纯决策 + 落盘入口都在，且迁移入口被 ViewModel 调过
grep -qE 'fun planLegacyCacheMigration\(' "$CACHE_KT" \
  || missing="$missing 缺 planLegacyCacheMigration(（legacy 扁平缓存会成孤儿）"
grep -qE 'fun migrateLegacyFlat\(hostCount: Int, activeHostId: String\)' "$CACHE_KT"   || missing="$missing 缺 migrateLegacyFlat(hostCount, activeHostId)"
body=$(cache_body migrateLegacyFlat)
[ -n "$body" ] || missing="$missing 抽不到 migrateLegacyFlat 函数体"
grep -qF 'planLegacyCacheMigration(' <<< "$body" || missing="$missing migrateLegacyFlat 没走 planLegacyCacheMigration（决策与落盘分叉）"
grep -qF 'runCatching' <<< "$body" || missing="$missing migrateLegacyFlat 没包 runCatching（迁移失败会挡住读写）"
# c) ViewModel：不是 lazy 单例，取用带激活主机，且首次取用调迁移
grep -qE 'val historyCache by lazy' "$VM" && missing="$missing historyCache 仍是 lazy 单例（切主机后读到旧主机的缓存）"
hc_line=$(grep -nE 'fun historyCache|val historyCache' "$VM" | head -1)
[ -n "$hc_line" ] || missing="$missing 找不到 historyCache 取用声明"
grep -qE 'prefs\.activeHost|activeHostId' <<< "${hc_line#*:}"   || missing="$missing historyCache 取用未绑定激活主机（${hc_line}）"
body=$(hsr1_body newHistoryCache)
[ -n "$body" ] || missing="$missing 抽不到 newHistoryCache（按主机新建实例的唯一入口）"
grep -qF 'migrateLegacyFlat(' <<< "$body" || missing="$missing newHistoryCache 没调 migrateLegacyFlat（legacy 缓存永远搬不过来）"
# 旧单参构造 `SessionCache(getApplication())` 不许再出现（与主机无关的实例）
grep -qF 'SessionCache(getApplication())' "$VM" && missing="$missing VM 里还有 SessionCache(getApplication())（不带 hostId）"
# d) 数据与缓存页标明只算当前主机（逐函数体，注释外的代码行不算数）
body=$(settings_body SessionCacheSection)
[ -n "$body" ] || missing="$missing 抽不到 SessionCacheSection 函数体"
code=$(grep -vE '^[[:space:]]*//' <<< "$body")
# i18n：归属文案走「当前主机」键（`settings.cache.statsWithAge` / `noCache`）；`settings_body` 抽到首个 `    }`
# 就停了，所以「本页标明当前主机」用整文件 + 本段标题双锚。
grep -qF 'settings.cache.statsWithAge' "$SETTINGS_KT" && grep -qF 'settings.cache.title' <<< "$code" ||
  missing="$missing 数据与缓存页没标明缓存归属（切主机后看不出统计范围）"
# e) 单测文件在
[ -f "$HUB_TESTS/SessionCacheHostTest.kt" ] || missing="$missing 缺 SessionCacheHostTest.kt"
if [ -z "$missing" ]; then
  pass "#60 会话缓存按主机（目录带 hostId + historyCache 按激活主机 + legacy 迁移 + 数据与缓存页标当前主机）"
else
  fail "#60 会话缓存按主机缺:$missing"
fi

# ---------- #61 decouple-r3 lane A：首连页去掉全局「默认工作目录」（G9） ----------
#     口径（PLAN plans/decouple-r3 §1 G9 / §2.4）：路径只存在于每台主机档案。
#     ① ConnectScreen 函数体（awk 到顶层 `}`）无「默认工作目录」、无 cwd 输入（占位符/状态/Field/校验），
#        有指向主机详情的说明，且 onConnect 只收 (url, token)（形参与调用点各查一次）；
#     ② ViewModel.saveConfig 两参定义、首建主机 cwd 为空、体内无 prefs.cwd 写点，空目录提示指向主机详情；
#     ③ 主机详情页（Settings.kt HostSettingsPage）仍有「默认工作目录」（防误删）。
#     阴性对照：加回 Field("默认工作目录", …) / 把 saveConfig 改回三参 / 删掉 Settings.kt 的 label 行，各自必红。
missing=""
CONNECT_BODY=$(awk '/^fun ConnectScreen\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
[ -n "$CONNECT_BODY" ] || missing="$missing 抽不到 ConnectScreen 函数体"
grep -qF '默认工作目录' <<< "$CONNECT_BODY" && missing="$missing 首连页还有「默认工作目录」输入框"
grep -qE 'UiCopy\.cwd' <<< "$CONNECT_BODY" && missing="$missing 首连页还在用 cwd 占位符"
grep -qF 'var cwd by rememberSaveable' <<< "$CONNECT_BODY" && missing="$missing 首连页还留着 cwd 输入状态"
grep -qE 'Field\([^)]*cwd' <<< "$CONNECT_BODY" && missing="$missing 首连页还有 cwd 输入 Field"
grep -qF 'resolveHomePath(' <<< "$CONNECT_BODY" && missing="$missing 首连页还在校验 cwd 绝对路径"
grep -qF 'ui.onboardingWorkdirHint' <<< "$CONNECT_BODY" || missing="$missing 首连页没说明目录在主机详情里配"
grep -qF 'onConnect: (String, String) -> Unit' <<< "$CONNECT_BODY" || missing="$missing onConnect 不是两参"
grep -qF 'onConnect: (String, String, String)' <<< "$CONNECT_BODY" && missing="$missing onConnect 仍是三参"
grep -qF 'vm.saveConfig(u, t)' "$UI_MAIN" || missing="$missing 首连页调用点不是 saveConfig(u, t)"
grep -qF 'vm.saveConfig(u, t, c)' "$UI_MAIN" && missing="$missing 首连页调用点仍是三参"
grep -qF 'fun saveConfig(baseUrl: String, token: String) {' "$VM" || missing="$missing saveConfig 不是两参定义"
grep -qF 'fun saveConfig(baseUrl: String, token: String, cwd' "$VM" && missing="$missing saveConfig 还有三参定义"
SAVE_BODY=$(vm_fn_body saveConfig)
[ -n "$SAVE_BODY" ] || missing="$missing 抽不到 saveConfig 函数体"
grep -qF 'HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, cwd = "")' <<< "$SAVE_BODY" ||
  missing="$missing 首建主机的 cwd 不是空（首连页不该再收集目录）"
code=$(grep -vE '^[[:space:]]*//' <<< "$SAVE_BODY")
grep -qF 'prefs.cwd =' <<< "$code" && missing="$missing saveConfig 还在写全局 prefs.cwd"
grep -qF 'vm.noWorkdir' "$VM" ||
  missing="$missing 空目录提示没指向主机详情/抽屉工作区"
SETTINGS_HOST_BODY=$(awk '/^private fun HostSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
[ -n "$SETTINGS_HOST_BODY" ] || missing="$missing 抽不到 HostSettingsPage 函数体"
grep -qF 'label = t("settings.hostDetail.defaultCwd")' <<< "$SETTINGS_HOST_BODY" || missing="$missing 主机详情没有「默认工作目录」（路径该归主机）"
if [ -z "$missing" ]; then
  pass "#61 首连页去全局目录（ConnectScreen 无 cwd 输入 + onConnect 两参 + saveConfig 两参/首建空目录 + 主机详情仍是唯一入口）"
else
  fail "#61 首连页去全局目录缺:$missing"
fi

# ---------- #62 tls-pinning-r1 lane B：TLS 指纹 pinning 接进 OkHttp + 配对落盘 ----------
#     口径（PLAN plans/tls-pinning-r1 §0/§2）：
#     ① https 且该主机存了指纹 ⇒ 吐 OkHttp CertificatePinner 钉死；没指纹/http 主机一个不挂（零回归）
#        —— 装配发生在 HubApi 类体，`pinsFor(` 在它调的 `tlsPinSpecFor(` 体内（**两个 seam 都查**，
#        删掉任何一边都红）；
#     ② 指纹只从配对通道来：configFor 把它放给 HubConfig，claim 响应的 tlsFingerprint 配对成功后落盘，
#        且**必须在世代守卫（epoch != hostEpoch）之后**（用行号比）；
#     ③ 证书不符 ⇒ 「证书指纹不匹配」可读报错，不得吞成「连接失败」。
#     **逐函数体 awk**（不用全文件 grep）：函数体写错/删锚点才必红（六组阴性对照见 lane B 报告）。
TLSPIN_KT="$REPO/app/src/main/java/dev/pi/hub/TlsPin.kt"
API_KT62="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
VM62="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
# body62 <文件> <函数名>：`fun <名>(` 到函数体收尾的 `}`（顶层函数 `^}` 与类方法 `^    }` 都收，
# 与 #58/#59 同口径；tlsPinSpecFor 是顶层函数，configFor/completePairingFor 是类方法）。
body62() {
  awk -v n="$2" '$0 ~ "^(    )?(private |internal |public )?(suspend |inline )?fun " n "\\(" {b=1} b{print} b && (/^}$/ || /^    }$/){exit}' "$1"
}
missing=""
[ -f "$TLSPIN_KT" ] || missing="$missing 缺 TlsPin.kt"
if [ -f "$TLSPIN_KT" ]; then
  grep -qF 'fun toPin(' "$TLSPIN_KT" || missing="$missing TlsPin 缺纯函数 toPin(（指纹归一没了）"
  grep -qF 'fun pinsFor(' "$TLSPIN_KT" || missing="$missing TlsPin 缺纯函数 pinsFor(（该不该 pin 的判据没了）"
fi
# a) 主 client 装配（逐 seam）：HubApi 类体有 CertificatePinner 且走 tlsPinSpecFor；后者体内调 TlsPin.pinsFor
HUBAPI_BODY=$(awk '/^class HubApi\(/{b=1} b{print} b && /^}$/{exit}' "$API_KT62")
[ -n "$HUBAPI_BODY" ] || missing="$missing 抽不到 HubApi 类体"
grep -qF 'CertificatePinner' <<< "$HUBAPI_BODY" || missing="$missing HubApi 类体没挂 CertificatePinner（指纹不参与握手校验）"
grep -qF 'tlsPinSpecFor(' <<< "$HUBAPI_BODY" || missing="$missing HubApi 类体没走 tlsPinSpecFor(（pin 列表没接线）"
PIN_BODY=$(body62 "$API_KT62" tlsPinSpecFor)
[ -n "$PIN_BODY" ] || missing="$missing 抽不到 tlsPinSpecFor 函数体"
grep -qF 'pinsFor(' <<< "$PIN_BODY" || missing="$missing tlsPinSpecFor 体内没调 TlsPin.pinsFor("
# b) 指纹随 HubConfig 走（configFor 逐一主机给）：函数体里必须有 `tlsFingerprint =`
CFG_BODY=$(body62 "$API_KT62" configFor)
[ -n "$CFG_BODY" ] || missing="$missing 抽不到 configFor 函数体"
grep -qF 'tlsFingerprint = tlsFingerprint(host.id)' <<< "$CFG_BODY" \
  || missing="$missing configFor 没把该主机的 tlsFingerprint 填进 HubConfig（永远不 pin）"
# c) 配对落盘必须在世代守卫之后（行号比，不接受「函数里有就算过」）
CPF_BODY=$(body62 "$VM62" completePairingFor)
[ -n "$CPF_BODY" ] || missing="$missing 抽不到 completePairingFor 函数体"
grep -qF 'setTlsFingerprint(' <<< "$CPF_BODY" || missing="$missing completePairingFor 没落盘指纹（配对拿到的指纹丢了）"
GUARD_LN=$(grep -nF 'epoch != hostEpoch' <<< "$CPF_BODY" | head -1 | cut -d: -f1)
WRITE_LN=$(grep -nF 'setTlsFingerprint(' <<< "$CPF_BODY" | head -1 | cut -d: -f1)
[ -n "$GUARD_LN" ] || missing="$missing completePairingFor 没有世代守卫（在途配对会串台）"
if [ -n "$GUARD_LN" ] && [ -n "$WRITE_LN" ] && [ "$WRITE_LN" -le "$GUARD_LN" ]; then
  missing="$missing 指纹写盘在世代守卫之前（guard@$GUARD_LN write@$WRITE_LN：切了主机仍会把 A 的指纹落给 B）"
fi
# c2) 首连页配对（claimPairing → completePairing）同样要落盘，且同样在 switchedAway 守卫之后：
#     这条路径是 Ui.kt `onClaimPairing` 真在用的，不写则第一次装 App 从连接页配上的主机永远不 pin。
CP_BODY=$(body62 "$VM62" completePairing)
[ -n "$CP_BODY" ] || missing="$missing 抽不到 completePairing 函数体"
grep -qF 'setTlsFingerprint(' <<< "$CP_BODY" || missing="$missing completePairing（首连页配对）没落盘指纹"
SW_LN=$(grep -nF 'if (switchedAway) {' <<< "$CP_BODY" | head -1 | cut -d: -f1)
CPW_LN=$(grep -nF 'setTlsFingerprint(' <<< "$CP_BODY" | head -1 | cut -d: -f1)
[ -n "$SW_LN" ] || missing="$missing completePairing 没有 switchedAway 世代守卫（在途配对会串台）"
if [ -n "$SW_LN" ] && [ -n "$CPW_LN" ] && [ "$CPW_LN" -le "$SW_LN" ]; then
  missing="$missing 首连页指纹写盘在 switchedAway 守卫之前（guard@$SW_LN write@$CPW_LN）"
fi
# d) 可见报错：pinning 失败的文案必须在**异常 message 里**（注释提一句不算数）；
#    legacy 分支的 `tlsFingerprint = ""` 同理不能给上面的锚点充当替身。
grep -qF 'error.client.tlsPinMismatch' "$API_KT62" || missing="$missing Api.kt 缺「证书指纹不匹配」报错文案（HubTlsPinException 的 message）"
grep -qF '证书指纹不匹配：{host} 的证书与配对时记录的不一致' "$STRINGS_ZH_KT" ||
  missing="$missing zh-CN 缺 tlsPinMismatch 基准文案"
if [ -z "$missing" ]; then
  pass "#62 TLS 指纹 pinning（HubApi 装 CertificatePinner + configFor 带指纹 + 配对写盘在世代守卫之后 + 「证书指纹不匹配」报错）"
else
  fail "#62 TLS 指纹 pinning 缺:$missing"
fi

# ---------- #63 ui-r16 lane A：会话行三态徽标语义（R1 转圈优先 / R2 绿点只给每工作区最新一条） ----------
#     口径（PLAN plans/ui-r16 §0 R1/R2）：
#     ① `statusBadge` 函数体内：`lastStatus == "running"` 直接 ⇒ SPINNER，且这一判断**在红点之前**（行号比：
#        R1 的根因正是红点把本轮的 running 盖住）；`live && status ∈ starting/running/thinking/compacting` 仍兜底；
#     ② 绿点 UNREAD 必须带 `isNewestInWorkspace`（每个工作区最新那一条）且限「已完成（done 或 null）」；
#     ③ `newestIdsByWorkspace(` 纯函数存在：按 `canonicalWorkspacePath(s.cwd, home)` 分组、同值按 id 字典序取最小（稳定）；
#     ④ 抽屉 `DrawerContent` 函数体内算一次 `newestIdsByWorkspace(st.sessions, st.home)` 并按 id 传给行
#        （`isNewestInWorkspace = s.id in newestSessionIds`）——只在行内判等于丢失「每工作区」口径；
#     ⑤ 单测 `SessionBadgeTest` 覆盖 R1（live+running+lastStatus=error ⇒ SPINNER、live+idle+lastStatus=running ⇒ SPINNER）
#        与 R2（非最新且未读 ⇒ NONE）。
#     **逐函数体 awk**（不用全文件 grep）：函数体写错/删锚点才必红（阴性对照见 ui-r16/LANE-A.md）。
# body63 <函数名>：Ui.kt 的**顶层**函数 —— `^(private |internal |public )?fun <名>(` 到列 0 的 `}`。
# 不收「缩进的 `    }`」当结尾：#63 的三个函数体内都有 `    ) {` … `    }` 的嵌套块，按缩进收会截在第一个内层块。
body63() {
  awk -v n="$1" '$0 ~ "^(private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^}$/{exit}' "$UI_MAIN"
}
missing=""
BADGE_BODY=$(body63 statusBadge)
[ -n "$BADGE_BODY" ] || missing="$missing 抽不到 statusBadge 函数体"
RUNNING_LN=$(grep -nF 'if (last == "running") return SessionBadge.SPINNER' <<< "$BADGE_BODY" | head -1 | cut -d: -f1)
[ -n "$RUNNING_LN" ] || missing="$missing statusBadge 体内没有「lastStatus == running ⇒ SPINNER」（R1：在跑的会话仍被画红/无徽标）"
LIVESTATUS_LN=$(grep -nF 'liveStatus == "starting"' <<< "$BADGE_BODY" | head -1 | cut -d: -f1)
[ -n "$LIVESTATUS_LN" ] || missing="$missing statusBadge 体内没有 live && status ∈ starting/running/thinking/compacting 兜底"
ERROR_LN=$(grep -nF 'if (last == "error" || last == "aborted") return SessionBadge.ERROR' <<< "$BADGE_BODY" | head -1 | cut -d: -f1)
[ -n "$ERROR_LN" ] || missing="$missing statusBadge 体内没有 error/aborted ⇒ ERROR"
if [ -n "$RUNNING_LN" ] && [ -n "$ERROR_LN" ] && [ "$ERROR_LN" -le "$RUNNING_LN" ]; then
  missing="$missing 红点判定在 running 之前（running@$RUNNING_LN error@$ERROR_LN：本轮在跑会被上一轮 error 的红点盖住 = R1 原样）"
fi
grep -qF 'isNewestInWorkspace && completed && updatedMs > readAtMs' <<< "$BADGE_BODY" ||
  missing="$missing 绿点不是「isNewestInWorkspace && 已完成 && updatedMs > readAtMs」（R2：旧会话会被全部标绿）"
grep -qF 'val completed = last == null || last == "done"' <<< "$BADGE_BODY" ||
  missing="$missing 绿点没限「已完成（lastStatus 是 done 或 null）」"
NEWEST_BODY=$(body63 newestIdsByWorkspace)
[ -n "$NEWEST_BODY" ] || missing="$missing 缺纯函数 newestIdsByWorkspace(（「每工作区最新一条」没处可算）"
grep -qF 'canonicalWorkspacePath(s.cwd, home)' <<< "$NEWEST_BODY" ||
  missing="$missing newestIdsByWorkspace 没用 canonicalWorkspacePath 归一（同名不同形目录会各算一条）"
grep -qF 's.updatedMs == prev.updatedMs && s.id < prev.id' <<< "$NEWEST_BODY" ||
  missing="$missing newestIdsByWorkspace 同值没有 id 字典序兜底（结果随输入顺序抖动）"
DRAWER_BODY=$(body63 DrawerContent)
[ -n "$DRAWER_BODY" ] || missing="$missing 抽不到 DrawerContent 函数体"
grep -qF 'newestIdsByWorkspace(st.sessions, st.home)' <<< "$DRAWER_BODY" ||
  missing="$missing 抽屉没有按全量会话算「每工作区最新」集合"
grep -qF 'isNewestInWorkspace = s.id in newestSessionIds' <<< "$DRAWER_BODY" ||
  missing="$missing 抽屉调用点没有把每工作区最新集合传给会话行（绿点会回来成「全都绿」）"
if [ -f "$HUB_TESTS/SessionBadgeTest.kt" ]; then
  n_badge=$(grep -c '@Test' "$HUB_TESTS/SessionBadgeTest.kt")
  [ "${n_badge:-0}" -ge 14 ] || missing="$missing SessionBadgeTest @Test=$n_badge<14"
  grep -qF 'R1：live + status=idle + lastStatus=running ⇒ 转圈' "$HUB_TESTS/SessionBadgeTest.kt" ||
    missing="$missing 单测缺 R1（lastStatus=running ⇒ SPINNER）用例"
  grep -qF 'R2：同工作区的非最新会话即使未读 ⇒ 不标绿（不追溯）' "$HUB_TESTS/SessionBadgeTest.kt" ||
    missing="$missing 单测缺 R2（非最新且未读 ⇒ NONE）用例"
  grep -qF 'newestIdsByWorkspace(' "$HUB_TESTS/SessionBadgeTest.kt" ||
    missing="$missing 单测没测 newestIdsByWorkspace"
else
  missing="$missing SessionBadgeTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#63 会话行徽标语义（lastStatus=running ⇒ 转圈且先于红点 + 绿点只给每工作区最新一条已完成 + newestIdsByWorkspace 归一稳定 + 抽屉传参 + 单测）"
else
  fail "#63 会话行徽标语义缺:$missing"
fi

# ---------- #64 ui-r16 lane D（R5）：＋ 入口定位 + 底部栏默认一行 ----------
#     口径（PLAN plans/ui-r16 §0 R5）：底部输入栏默认**只有一行**——左=模式键（紧凑 icon-only）、
#     中=文本域、右=停止（仅执行中）/发送；点击同一个 panelExpanded 开关面板。
#     **ui-r17 T1**：禁止 offset 压输入框上沿（旧形状必红）。
#     **ui-r18 T1 改写（意图不变，编号不变）**：用户 2026-12-12 真机反馈——上一版把 ＋ 做成输入框上方
#     独立一行 = 固定栏（吃固定高度、挤文字）。新形状：
#     ① ＋ 在输入框 Surface 那一行**内**、文本域之后 / 动作列之前（右侧，且不在独立 Row 里；
#        定位断言：＋ 块的行号 **大于** 输入框 `Box(Modifier.fillMaxWidth()) {` 的行号）；32dp 圆键 + 边框；
#     ② 面板走 `Popup(` 悬浮层 + `panelExpanded` 开合 ⇒ 展开不占 Column 高度；
#     ③ 禁用形状：＋ 块内不得出现 `offset(` / `Alignment.TopEnd`；也不得再有一个独立 `Row(` 包它；
#     ④ 常驻列仍只有 停止/发送（inputActionOrder / InputActionColumn 无 plus）。
#     **逐函数体/逐块 awk**：锚点被改坏必红（阴性对照见 ui-r18/A-REPORT.md）。
missing=""
grep -q 'INPUT_ACTION_PLUS' <<< "$ORDER_BODY" && missing="$missing inputActionOrder 仍含 ＋（底部栏又多一格）"
grep -q 'INPUT_ACTION_PLUS' <<< "$ACTION_COLUMN_BODY" && missing="$missing InputActionColumn 仍含 ＋"
# ＋ 块：从 ui-r18 入口注释到它的 contentDescription 收（整条 Modifier 链都在里面）
PLUS_FLOAT=$(awk '/「＋」入口（ui-r18 T1）/{b=1} b{print} b && /PopupProperties\(focusable = true\)/{exit}' "$INPUTBAR_DUMP")
[ -n "$PLUS_FLOAT" ] || missing="$missing InputBar 体内找不到 ＋ 入口块"
# 反形状只查「＋ 键本体」（入场注释 → contentDescription = "扩展面板"）；排队徽标已改行内 chip
# （android-queue-badge-r1），不再叠在 ＋ 块内，由 #99 钉住禁 align(Alignment.TopEnd) 叠画。
PLUS_HEAD=$(awk '/「＋」入口（ui-r18 T1）/{b=1} b{print} b && /contentDescription = "扩展面板"/{exit}' <<< "$PLUS_FLOAT")
grep -qF 'offset(' <<< "$PLUS_HEAD" && missing="$missing ＋ 仍在用 offset 压输入框（ui-r17 T1 明确禁止）"
grep -qF 'Alignment.TopEnd' <<< "$PLUS_HEAD" && missing="$missing ＋ 仍贴输入框角（TopEnd = 旧压边形状）"
grep -qF 'Row(' <<< "$PLUS_HEAD" && missing="$missing ＋ 仍包在独立 Row 里（ui-r18 T1：那一行就是固定栏）"
grep -qF '.size(32.dp)' <<< "$PLUS_FLOAT" || missing="$missing ＋ 直径不是 32dp"
PLUS_SIZE=$(grep -oE '\.size\([0-9]+\.dp\)' <<< "$PLUS_FLOAT" | head -1 | grep -oE '[0-9]+')
if [ -z "${PLUS_SIZE:-}" ]; then
  missing="$missing 抽不到 ＋ 尺寸"
elif [ "$PLUS_SIZE" -gt 36 ]; then
  missing="$missing ＋ 直径 ${PLUS_SIZE}dp > 36dp（会盖住输入文本）"
fi
grep -qF 'CircleShape' <<< "$PLUS_FLOAT" || missing="$missing ＋ 不是圆形（CircleShape）"
grep -qF '.border(1.dp' <<< "$PLUS_FLOAT" || missing="$missing ＋ 没有边框（贴内容时看不出边界）"
grep -qF 'clickable(enabled = !panelExpanded) { panelExpanded = true }' <<< "$PLUS_FLOAT" || missing="$missing ＋ 没接同一个 panelExpanded 开合（只开语义）"
# 面板必须悬浮（Popup），且不能是 Column 里的常驻块
grep -qF 'Popup(' <<< "$PLUS_FLOAT" || missing="$missing 面板没走 Popup 悬浮层（展开会推高输入栏）"
grep -qF 'PopupProperties(focusable = true)' <<< "$PLUS_FLOAT" || missing="$missing Popup 未设 focusable=true（不会独占外部触摸，点 × 收回被同手势弹开）"
grep -qF 'PopupProperties(focusable = false)' <<< "$PLUS_FLOAT" && missing="$missing Popup 又回退 focusable=false（点 × 收回后会被同一手势弹开）"
grep -qF 'onDismissRequest = { panelExpanded = false }' <<< "$PLUS_FLOAT" || missing="$missing 点面板外不会收起"
# ＋ 必须在输入框 Box 之后（同一行内、文本域右侧），而不是之前独立成行
PLUS_LINE=$(grep -nF '「＋」入口（ui-r18 T1）' "$INPUTBAR_DUMP" | head -1 | cut -d: -f1)
BOX_LINE=$(grep -nF 'Box(Modifier.fillMaxWidth()) {' "$INPUTBAR_DUMP" | head -1 | cut -d: -f1)
if [ -z "${PLUS_LINE:-}" ] || [ -z "${BOX_LINE:-}" ]; then
  missing="$missing 抽不到 ＋ 行/输入框 Box 的行号（定位断言失效）"
elif [ "$PLUS_LINE" -le "$BOX_LINE" ]; then
  missing="$missing ＋ 不在输入框 Box 之后（又变成上方独立一行）"
fi
# 左空隙 + 模式键紧凑
grep -qF 'padding(start = 8.dp' "$INPUTBAR_DUMP" || missing="$missing InputBar 左空隙没收窄到 start = 8.dp"
grep -qF '.width(32.dp)' "$INPUTBAR_DUMP" || missing="$missing 模式键宽度没收窄到 32dp"
grep -qF 'contentDescription = sendModeDesc(steer)' "$INPUTBAR_DUMP" || missing="$missing 模式键丢了无障碍文案"
# 同一行：底部对齐的 Row 里同时有文本域与动作列
grep -qF 'verticalAlignment = Alignment.Bottom' "$INPUTBAR_DUMP" || missing="$missing 输入栏不是单行底对齐布局"
grep -qF 'BasicTextField(' "$INPUTBAR_DUMP" || missing="$missing 输入栏没有文本域"
if [ -z "$missing" ]; then
  pass "#64 一行输入栏（左模式键 / 右 ＋·停止·发送）+ ＋ 在行内右侧、面板 Popup 悬浮不占高度（focusable=true 独占外部触摸）"
else
  fail "#64 一行输入栏 / ＋ 入口缺:$missing"
fi

# ---------- #65 ui-r16 lane E（R6）：附件按会话（草稿键）隔离 ----------
# 用户 2026-12-12：切换会话时草稿文字是独立的，但「附加的插件」是全局的 —— 语义不对。
# 口径：唯一真源 `UiState.attachmentsByKey`，键与草稿同源（`draftKeyOf`）；`attachments` 只是当前键的视图；
# 换键/删会话必须重挂或清键。判据只认「写入口」与「换键点」，不认某个具体 Map 实现。
ATT_TEST="$REPO/app/src/test/java/dev/pi/hub/AttachmentsBySessionTest.kt"
missing=""
grep -qF 'attachmentsByKey' "$VM" || missing="$missing 缺 attachmentsByKey（附件仍全局单条）"
# helper 是 UiState 扩展（`private fun UiState.xxx()`），只认函数名在场，不咬死接收者写法。
for fn in 'pendingAttachments(' 'setPendingAttachments(' 'dropAttachmentsOfSessions(' 'rekeyAttachments('; do
  { grep -qF "fun UiState.${fn}" "$VM" || grep -qF "fun ${fn}" "$VM"; } || missing="$missing 缺 helper ${fn}"
done
grep -qF 'attachmentsFor(' "$REPO/app/src/main/java/dev/pi/hub/Attachments.kt" || missing="$missing Attachments.kt 缺纯函数 attachmentsFor"
grep -qF 'withAttachments(' "$REPO/app/src/main/java/dev/pi/hub/Attachments.kt" || missing="$missing Attachments.kt 缺纯函数 withAttachments"
grep -qF 'dropAttachmentsKey(' "$REPO/app/src/main/java/dev/pi/hub/Attachments.kt" || missing="$missing Attachments.kt 缺纯函数 dropAttachmentsKey"
# 键单一来源：附件的读写只允许经过上面那四个 helper（出现了 attachmentsByKey 直接手写 map 就是绕过）。
[ "$(grep -c 'attachmentsByKey' "$VM")" -ge 3 ] || missing="$missing attachmentsByKey 没被真正使用"
grep -qF 'private fun draftKeyOf(st: UiState): String = draftKeyOf(' "$VM" ||
  missing="$missing 附件的键不是 draftKeyOf（与草稿不同源）"
# 旧全局清空写法不许回到发送路径：send / enqueuePrompt 函数体里不得再出现整表清空。
for fn in send enqueuePrompt; do
  BODY=$(awk -v n="$fn" '$0 ~ "^[[:space:]]*(private |internal )?fun " n "\\(" {b=1} b{print} b && /^[[:space:]]*}[[:space:]]*$/ {exit}' "$VM")
  if [ -n "$BODY" ] && grep -qE 'attachments = emptyList\(\)' <<< "$BODY"; then
    missing="$missing ${fn}() 仍整表清空附件（应按草稿键）"
  fi
done
[ -f "$ATT_TEST" ] || missing="$missing 缺 AttachmentsBySessionTest.kt"
if [ -z "$missing" ]; then
  pass "#65 附件按会话（attachmentsByKey + 键与草稿同源 + 换键 helper + send/enqueuePrompt 不再整表清空 + 单测在册）"
else
  fail "#65 附件按会话缺:$missing"
fi

# ---------- #66 ui-r16 lane B（R4）：会话组内只按活跃时间 / 工作区组间按用户交互 ----------
#     口径（PLAN plans/ui-r16 §0 R4，用户原话：「只有工作区的排列顺序是按照用户点击交互来决定」）：
#     ① 组内：`pinAndBubble` 体内**没有** currentId 分支（点开看一眼不置顶），但 streaming 上浮与 90 s 迟滞仍在；
#        `commitSessionOrder` 体内也不许再出现 currentId（删干净，不留死参数）；
#     ② 组间：`orderWorkspaceGroups(` 签名吃 `interactionOrder: List<String>`，体内不出现 moveUpMs/groupRanks/rankMs
#        （组序与时间戳解耦），且保留「交互缺项回落 prev 相对顺序」与「未分类固定最后」；
#     ③ `workspaceInteractionOrder` 把 activeCwd + recentCwds 用 canonicalWorkspacePath 归一；
#     ④ `buildWorkspaceGroups` 体内按 (activeCwd, recentCwds, home) 算交互顺序并传给 orderWorkspaceGroups；
#        抽屉 remember key 带 st.activeCwd / st.recentCwds（否则点了工作区组序不刷新）；
#     ⑤ ViewModel 提交点不再传 currentId；
#     ⑥ 单测在册（SessionOrderTest：打开会话不改组内顺序 / streaming 上浮 / 90 s 迟滞 / 组序=交互 / 未分类最后 /
#        交互缺项保持 prev / 归一）。
#     **逐函数体 awk**（不用全文件 grep）：任一处被改回旧口径必红（阴性对照见 ui-r16/LANE-B.md）。
SO_KT="$REPO/app/src/main/java/dev/pi/hub/SessionOrder.kt"
SO_TEST="$HUB_TESTS/SessionOrderTest.kt"
# so_body <函数名>：SessionOrder.kt 的**顶层**函数 —— `^(private |internal |public )?fun <名>(` 到列 0 的 `}`。
so_body() {
  awk -v n="$1" '$0 ~ "^(private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^}$/{exit}' "$SO_KT"
}
missing=""
PIN_BODY66=$(so_body pinAndBubble)
[ -n "$PIN_BODY66" ] || missing="$missing 抽不到 pinAndBubble 函数体"
if grep -q 'currentId' <<< "$PIN_BODY66"; then
  missing="$missing pinAndBubble 体内仍有 currentId 置顶（R4：点开会话就跳到最前，压过在跑的会话）"
fi
grep -qF 'streamingIds' <<< "$PIN_BODY66" || missing="$missing pinAndBubble 丢了 streaming 上浮（正在干活的会话该在最前）"
grep -qF 'rankOf(a) + moveUpMs' <<< "$PIN_BODY66" || missing="$missing pinAndBubble 丢了 90 s 迟滞（小幅领先也换位 = 列表抖）"
COMMIT_BODY66=$(so_body commitSessionOrder)
[ -n "$COMMIT_BODY66" ] || missing="$missing 抽不到 commitSessionOrder 函数体"
if grep -q 'currentId' <<< "$COMMIT_BODY66"; then
  missing="$missing commitSessionOrder 仍吃/用 currentId（死参数或置顶残留）"
fi
grep -qF 'pinAndBubble(ids, rankOf, streamingIds, moveUpMs)' <<< "$COMMIT_BODY66" ||
  missing="$missing commitSessionOrder 没按「只 streaming + 迟滞」调 pinAndBubble"
GROUP_SIG=$(awk '/^fun orderWorkspaceGroups\(/{b=1} b{print} b && /\): List<String> \{/{exit}' "$SO_KT")
[ -n "$GROUP_SIG" ] || missing="$missing 抽不到 orderWorkspaceGroups 签名"
grep -qF 'interactionOrder: List<String>' <<< "$GROUP_SIG" ||
  missing="$missing orderWorkspaceGroups 签名没吃交互顺序（组序仍在看 rank）"
GROUP_BODY66=$(so_body orderWorkspaceGroups)
[ -n "$GROUP_BODY66" ] || missing="$missing 抽不到 orderWorkspaceGroups 函数体"
if grep -qE 'moveUpMs|groupRanks|rankMs' <<< "$GROUP_BODY66"; then
  missing="$missing orderWorkspaceGroups 体内仍用 rank/迟滞决定组顺序（R4：组间只认用户交互）"
fi
grep -qF '(interactionOrder + prevGroupOrder)' <<< "$GROUP_BODY66" ||
  missing="$missing 交互顺序缺项时没回落 prev 相对顺序（组会乱跳）"
grep -qF 'UNCLASSIFIED_WORKSPACE' <<< "$GROUP_BODY66" || missing="$missing 未分类组没固定最后"
IA_BODY66=$(so_body workspaceInteractionOrder)
[ -n "$IA_BODY66" ] || missing="$missing 缺纯函数 workspaceInteractionOrder("
grep -qF 'activeCwd' <<< "$IA_BODY66" || missing="$missing 交互顺序没用 activeCwd（当前工作区不置前）"
grep -qF 'recentCwds' <<< "$IA_BODY66" || missing="$missing 交互顺序没用 recentCwds"
grep -qF 'canonicalWorkspacePath(' <<< "$IA_BODY66" ||
  missing="$missing 交互顺序没走 canonicalWorkspacePath（~/w 与 /home/me/w 会各算一组）"
WSGROUPS_BODY=$(body63 buildWorkspaceGroups)
[ -n "$WSGROUPS_BODY" ] || missing="$missing 抽不到 buildWorkspaceGroups 函数体"
grep -qF 'workspaceInteractionOrder(activeCwd, recentCwds, home)' <<< "$WSGROUPS_BODY" ||
  missing="$missing buildWorkspaceGroups 没把 activeCwd/recentCwds 变成交互顺序"
grep -qF 'orderWorkspacePaths(sortMode, sortInputs)' <<< "$WSGROUPS_BODY" ||
  missing="$missing buildWorkspaceGroups 没把三档排序交给 orderWorkspacePaths（R4 的交互顺序仍要作为 INTERACTION 档）"
DRAWER_BODY66=$(body63 DrawerContent)
[ -n "$DRAWER_BODY66" ] || missing="$missing 抽不到 DrawerContent 函数体"
# 只认 remember 的 **keys 段**（`val groups = remember(` 到 `) {`）：函数调用的实参里也出现 st.activeCwd，
# 用整段函数体 grep 会把「key 漏了」判成绿（阴性对照实测过这一点）。
GROUPS_KEYS=$(awk '/^    val groups = remember\(/{b=1} b{print} b && /^    \) \{/{exit}' <<< "$DRAWER_BODY66")
[ -n "$GROUPS_KEYS" ] || missing="$missing 抽不到抽屉分组的 remember key 段"
grep -qF 'st.activeCwd' <<< "$GROUPS_KEYS" ||
  missing="$missing 抽屉分组的 remember key 没带 activeCwd（点了工作区组序不刷新）"
grep -qF 'st.recentCwds' <<< "$GROUPS_KEYS" ||
  missing="$missing 抽屉分组的 remember key 没带 recentCwds（点了工作区组序不刷新）"
VM_COMMIT66=$(awk '/fun commitSessionOrder\(\) \{/{b=1} b{print} b && /^    }$/{exit}' "$VM")
[ -n "$VM_COMMIT66" ] || missing="$missing 抽不到 ViewModel.commitSessionOrder() 函数体"
if grep -q 'currentId' <<< "$VM_COMMIT66"; then
  missing="$missing ViewModel 提交点仍传 currentId（组内还会置顶）"
fi
if [ -f "$SO_TEST" ]; then
  n_so=$(grep -c '@Test' "$SO_TEST")
  [ "${n_so:-0}" -ge 15 ] || missing="$missing SessionOrderTest @Test=$n_so<15"
  for fn in openingSessionDoesNotMoveItToFront streamingSessionFloatsWithoutHysteresis \
            workspaceGroupsFollowInteractionOrder unclassifiedStaysLastRegardlessOfInteraction \
            groupsMissingFromInteractionKeepPrevOrder interactionOrderCanonicalizesAndDedupes; do
    grep -qF "fun ${fn}(" "$SO_TEST" || missing="$missing 单测缺 ${fn}"
  done
  grep -qF 'workspaceInteractionOrder(' "$SO_TEST" || missing="$missing 单测没测 workspaceInteractionOrder"
  if grep -q 'currentId' "$SO_TEST"; then
    missing="$missing 单测仍在传 currentId（删掉的参数没同步）"
  fi
else
  missing="$missing SessionOrderTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#66 会话/工作区排序（组内无 currentId 置顶 + streaming 上浮 + 90 s 迟滞 + 组间按 activeCwd→recentCwds→prev→未分类 + 抽屉 remember + 单测）"
else
  fail "#66 会话/工作区排序缺:$missing"
fi

# ---------- #67 attach-echo-r1 lane A：attach 回声 `user_message` 与乐观气泡去重 ----------
#     口径（PLAN plans/attach-echo-r1 §1/§3，用户报障：「TUI 发的内容 web 必须 F5 刷新才能看到用户发言」）：
#     ① 桌面 TUI 是会话写者（attach）时 hub 补发 `user_message`（新字段 `source:"attach"`，spawn 路径缺省）；
#     ② 客户端收到回显先问一句「这是我刚发出去的那条吗」：最近 200 条 / 120 s 内 `role==user && pending`
#        且正文键相同 ⇒ 只把那条标成已确认（`pending=false`），**不新增**；未命中 ⇒ 照旧合并/追加；
#     ③ 只有本机发送的乐观气泡 `pending=true`（历史/刷新进来的恒 false）；
#     ④ `source` 缺省与 `"attach"` 走同一条判定（两个客户端同一套算法，不许按来源分支）。
#     **逐函数体 awk**（不用全文件 grep）：三处锚点任一处改坏必红（阴性对照见 attach-echo-r1/LANE-A.md）。
ECHO_TEST="$HUB_TESTS/UserEchoPlanTest.kt"
# vm_body <函数名>：ViewModel.kt 的类成员函数体（4 空格缩进的 `fun <名>(` 到同缩进的 `}`）。
vm_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM"
}
# pure_body <函数名>：Api.kt 的**顶层**函数体（`^(internal |private )?fun <名>(` 到列 0 的 `}`）。
pure_body() {
  awk -v n="$1" '$0 ~ "^(private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^}$/{exit}' "$API_KT"
}
API_KT="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
missing=""
APPLY_BODY67=$(vm_body applyEvent)
[ -n "$APPLY_BODY67" ] || missing="$missing 抽不到 ViewModel.applyEvent 函数体"
grep -qF 'planUserEcho(' <<< "$APPLY_BODY67" ||
  missing="$missing applyEvent 的 user_message 分支没先问 planUserEcho（回显仍是无条件 append/merge）"
grep -qF 'is UserEchoPlan.Confirm' <<< "$APPLY_BODY67" ||
  missing="$missing applyEvent 没按 UserEchoPlan.Confirm 分岔（命中也走追加）"
grep -qF 'confirmUserEcho(' <<< "$APPLY_BODY67" ||
  missing="$missing applyEvent 命中后没调 confirmUserEcho（乐观气泡不会被标成已确认）"
SEND_BODY67=$(vm_body send)
[ -n "$SEND_BODY67" ] || missing="$missing 抽不到 ViewModel.send 函数体"
grep -qF 'pending = true' <<< "$SEND_BODY67" ||
  missing="$missing send 追加乐观气泡时没置 pending = true（去重永远命不中）"
grep -qF 'sentAtMs = System.currentTimeMillis()' <<< "$SEND_BODY67" ||
  missing="$missing send 的乐观气泡没记本机发送时刻（120 s 窗口无法判定）"
# 纯函数本体：窗口两个常量、只看 pending、按正文键比（带附件的尾注写法不同，r13 #4）
grep -qF 'USER_ECHO_SCAN_MAX = 200' "$API_KT" || missing="$missing 缺 USER_ECHO_SCAN_MAX = 200"
grep -qF 'USER_ECHO_WINDOW_MS = 120_000L' "$API_KT" || missing="$missing 缺 USER_ECHO_WINDOW_MS = 120_000L"
PLAN_BODY67=$(pure_body planUserEcho)
[ -n "$PLAN_BODY67" ] || missing="$missing 缺纯函数 planUserEcho("
grep -qF 'USER_ECHO_SCAN_MAX' <<< "$PLAN_BODY67" || missing="$missing planUserEcho 体内没用 USER_ECHO_SCAN_MAX"
grep -qF 'USER_ECHO_WINDOW_MS' <<< "$PLAN_BODY67" || missing="$missing planUserEcho 体内没用 USER_ECHO_WINDOW_MS"
grep -qF '!msg.pending' <<< "$PLAN_BODY67" || missing="$missing planUserEcho 没过滤 pending=false 的旧消息"
grep -qF 'attachmentBodyKey(' <<< "$PLAN_BODY67" || missing="$missing planUserEcho 没按正文键比（带附件会漏配成两条）"
CONFIRM_BODY67=$(pure_body confirmUserEcho)
[ -n "$CONFIRM_BODY67" ] || missing="$missing 缺纯函数 confirmUserEcho("
grep -qF 'pending = false' <<< "$CONFIRM_BODY67" || missing="$missing confirmUserEcho 没把 pending 落下"
grep -qF 'sentAtMs = ' <<< "$CONFIRM_BODY67" || missing="$missing confirmUserEcho 没把时刻换成服务端 ts"
# ChatMessage 的字段（挂在 data class 末尾，历史/刷新路径不置 ⇒ 缺省 false）
CM_BODY67=$(awk '/^data class ChatMessage\(/{b=1} b{print} b && /^\)$/{exit}' "$API_KT")
[ -n "$CM_BODY67" ] || missing="$missing 抽不到 ChatMessage data class"
grep -qF 'val pending: Boolean = false' <<< "$CM_BODY67" || missing="$missing ChatMessage 缺 pending: Boolean = false"
grep -qF 'val sentAtMs: Long = 0L' <<< "$CM_BODY67" || missing="$missing ChatMessage 缺 sentAtMs: Long = 0L"
if [ -f "$ECHO_TEST" ]; then
  n_echo=$(grep -c '@Test' "$ECHO_TEST")
  [ "${n_echo:-0}" -ge 12 ] || missing="$missing UserEchoPlanTest @Test=$n_echo<12"
  for fn in '窗内同文本的乐观气泡被确认且下标正确' '超窗的乐观气泡不参与确认'             '文本不同不确认' '已确认过的旧消息不参与确认' '空列表必追加'             'source 缺省与 attach 行为一致'; do
    grep -qF "fun \`${fn}\`" "$ECHO_TEST" || missing="$missing 单测缺「${fn}」"
  done
  grep -qF 'UserEchoPlan.Confirm(' "$ECHO_TEST" || missing="$missing 单测没断言 Confirm 下标"
  grep -qF 'UserEchoPlan.Append' "$ECHO_TEST" || missing="$missing 单测没断言 Append"
else
  missing="$missing UserEchoPlanTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#67 attach 回声去重（applyEvent 先问 planUserEcho + 命中只确认 pending 气泡 + send 置 pending = true + 200 条/120 s 窗口按正文键 + source 两两一致 + 单测 $n_echo 条）"
else
  fail "#67 attach 回声去重缺:$missing"
fi

# ---------- #68 tls-pinning-r2：自签 HTTPS 的「先有指纹才能连」引导 + 配对失败文案按目标地址 ----------
#     口径（PLAN plans/tls-pinning-r1 §2 + 2026-12-12 真机实测）：自签证书的主机在存指纹之前，
#     连 claim 都握手不过（系统信任链必拒）—— 而此前 App 里**没有任何入口**能手填指纹 ⇒ 自签 HTTPS 死锁。
#     ① 主机详情（HostSettingsPage）有「证书指纹（自签 HTTPS 用）」输入 + 保存调用（setHostTlsFingerprint）+ 只读现状行；
#     ② `setHostTlsFingerprint` 体内**先** `TlsPin.toPin` 判非法再写盘（非法不写），激活主机走 applyEffectiveAddress 重建 api；
#     ③ `pairingErrorMessage(` 吃本次**配对目标地址**（url），连接失败文案不再用激活主机的 `prefs.baseUrl`；
#        两条配对路径都传 url。
#     **逐函数体 awk**（不用全文件 grep）：三处锚点任一处改坏必红（阴性对照见 plans/tls-pinning-r2/REPORT.md）。
missing=""
HSP_BODY68=$(awk '/^private fun HostSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT")
[ -n "$HSP_BODY68" ] || missing="$missing 抽不到 HostSettingsPage 函数体"
grep -qF 'settings.hostDetail.fingerprintLabel' <<< "$HSP_BODY68" ||
  missing="$missing 主机详情没「证书指纹（自签 HTTPS 用）」字段（自签主机仍无手填入口）"
grep -qF 'vm.setHostTlsFingerprint(hostId, ' <<< "$HSP_BODY68" ||
  missing="$missing 主机详情没有保存指纹的调用 vm.setHostTlsFingerprint(hostId,"
grep -qF 'TlsPin.toPin(' <<< "$HSP_BODY68" ||
  missing="$missing 主机详情没在本地判格式（TlsPin.toPin：非法值要靠禁用 + 红字拦）"
grep -qF 'tlsFingerprintLabel(' <<< "$HSP_BODY68" ||
  missing="$missing 主机详情没显示已存指纹现状（tlsFingerprintLabel）"
FP_BODY68=$(vm_body setHostTlsFingerprint)
[ -n "$FP_BODY68" ] || missing="$missing 抽不到 ViewModel.setHostTlsFingerprint 函数体"
# 顺序敏感：判非法的那一行必须在写盘前（否则非法指纹会落盘 ⇒ 下次连接必失败）。
fp_guard=$(grep -n 'TlsPin.toPin(' <<< "$FP_BODY68" | head -1 | cut -d: -f1)
fp_write=$(grep -n 'prefs.setTlsFingerprint(' <<< "$FP_BODY68" | head -1 | cut -d: -f1)
[ -n "$fp_guard" ] || missing="$missing setHostTlsFingerprint 体内没有 TlsPin.toPin（非法指纹会落盘）"
[ -n "$fp_write" ] || missing="$missing setHostTlsFingerprint 体内没有 prefs.setTlsFingerprint"
if [ -n "$fp_guard" ] && [ -n "$fp_write" ] && [ "$fp_guard" -ge "$fp_write" ]; then
  missing="$missing setHostTlsFingerprint 先写盘后判格式（顺序反了：非法值已经落盘）"
fi
grep -qF '== null) return' <<< "$FP_BODY68" ||
  missing="$missing setHostTlsFingerprint 判非法时没早退（不合法不写盘）"
grep -qF 'if (hostId == _state.value.activeHostId)' <<< "$FP_BODY68" ||
  missing="$missing setHostTlsFingerprint 没单独处理激活主机（pin 不立刻生效）"
grep -qF 'applyEffectiveAddress(' <<< "$FP_BODY68" ||
  missing="$missing 激活主机没走 applyEffectiveAddress（api 缓存旧配置，pin 不生效）"
DETAIL_STATE68=$(awk '/^data class HostDetailState\(/,/^\)/' "$VM")
[ -n "$DETAIL_STATE68" ] || missing="$missing 抽不到 HostDetailState"
grep -qF 'val tlsFingerprint: String = ""' <<< "$DETAIL_STATE68" ||
  missing="$missing HostDetailState 没有 tlsFingerprint 字段（详情页显示不了已存指纹）"
DETAIL_FOR68=$(vm_body detailFor)
[ -n "$DETAIL_FOR68" ] || missing="$missing 抽不到 ViewModel.detailFor 函数体"
grep -qF 'tlsFingerprint = prefs.tlsFingerprint(host.id)' <<< "$DETAIL_FOR68" ||
  missing="$missing detailFor 没把该主机的指纹填进详情快照（显示会永远为空）"
# ③ 报错文案必须用**本次配对的目标地址**：签名吃 url 且体内不得再出现 prefs.baseUrl。
PEM_BODY68=$(vm_body pairingErrorMessage)
[ -n "$PEM_BODY68" ] || missing="$missing 抽不到 ViewModel.pairingErrorMessage 函数体"
grep -qF 'url: String' <<< "$PEM_BODY68" ||
  missing="$missing pairingErrorMessage 签名没吃本次配对目标地址（url）"
if grep -q 'prefs.baseUrl' <<< "$PEM_BODY68"; then
  missing="$missing pairingErrorMessage 仍拿激活主机的 prefs.baseUrl 拼连接失败文案（非激活主机会报错另一台）"
fi
grep -qF 'normalizeBaseUrl(url)' <<< "$PEM_BODY68" ||
  missing="$missing pairingErrorMessage 没用本次目标地址 normalizeBaseUrl(url)"
for fn in claimPairing claimPairingFor; do
  body=$(vm_body "$fn")
  [ -n "$body" ] || { missing="$missing 抽不到 $fn 函数体"; continue; }
  grep -qF 'pairingErrorMessage(err, url)' <<< "$body" ||
    missing="$missing $fn 没把本次目标地址交给 pairingErrorMessage(err, url)"
done
# ④ 扩到「指纹即信任」（tls-pinning-r3）：自签证书在**链校验**阶段就被系统信任链拒 ⇒ 只挂 `CertificatePinner`
#    根本走不到 pin（真机 v0.25.2 实测 `CertPathValidatorException: Trust anchor …`）。自签主机要的是信任侧接管：
#    叶子 SPKI SHA-256 命中已存 pin ⇒ 自己认；否则回落系统默认校验。三件装配必须全在 `tlsPinSpecFor(cfg)?.let`
#    范围内（pins 为空时一行都不挂：http / 公网反代零回归）。
TLSTRUST_KT="$REPO/app/src/main/java/dev/pi/hub/TlsTrust.kt"
TLSTRUST_TEST="$HUB_TESTS/TlsTrustTest.kt"
[ -f "$TLSTRUST_KT" ] ||
  missing="$missing 缺 TlsTrust.kt（自签主机只有 pinner，握手照样被系统信任链拒）"
HUBAPI_BODY68=$(awk '/^class HubApi\(/{b=1} b{print} b && /^    private val httpPrompt = /{exit}' "$API_KT")
[ -n "$HUBAPI_BODY68" ] || missing="$missing 抽不到 HubApi 主客户端装配（class HubApi 到 httpPrompt 之间）"
PIN_LET68=$(awk '/tlsPinSpecFor\(cfg\)\?\.let \{/{b=1} b{print} b && /^            }$/{exit}' <<< "$HUBAPI_BODY68")
[ -n "$PIN_LET68" ] || missing="$missing 抽不到 HubApi 里 tlsPinSpecFor(cfg)?.let 的装配范围"
for anchor in 'sslSocketFactory(' 'buildTrustManager(' 'hostnameVerifier' 'certificatePinner('; do
  grep -qF "$anchor" <<< "$PIN_LET68" ||
    missing="$missing tlsPinSpecFor(cfg)?.let 范围内没有 $anchor（自签主机：没有信任 TM ⇒ 握手仍被拒）"
done
# 一条都不许漏在 let 范围外：pins 为空时（http / 公网反代）必须一行都不挂。
for anchor in 'sslSocketFactory(' 'buildTrustManager(' 'hostnameVerifier'; do
  n_all=$(grep -F "$anchor" <<< "$HUBAPI_BODY68" | grep -vc '^[[:space:]]*//')
  n_in=$(grep -F "$anchor" <<< "$PIN_LET68" | grep -vc '^[[:space:]]*//')
  [ "${n_all:-0}" -eq "${n_in:-0}" ] ||
    missing="$missing $anchor 有 ${n_all:-0} 处、let 范围内只有 ${n_in:-0} 处（挪出范围 ⇒ 没存指纹的主机也被接管）"
done
grep -qF 'matchesPin(pins, spkiPin(it))' <<< "$PIN_LET68" ||
  missing="$missing hostnameVerifier 没按「叶子证书指纹命中 pin」放行（自签配 IP 时仍会卡主机名）"
if [ -f "$TLSTRUST_KT" ]; then
  for fn in 'fun spkiPin(' 'fun spkiPinOf(' 'fun matchesPin(' 'fun buildTrustManager(' 'fun socketFactoryFor('; do
    grep -qF "$fn" "$TLSTRUST_KT" || missing="$missing TlsTrust.kt 缺 $fn"
  done
  grep -qF 'delegate.checkServerTrusted(' "$TLSTRUST_KT" ||
    missing="$missing buildTrustManager 不命中时没回落系统默认校验（绕过变成无条件信任）"
  MP_BODY68=$(awk '/^internal fun matchesPin\(/{b=1} b{print} b && /^}$/{exit}' "$TLSTRUST_KT")
  [ -n "$MP_BODY68" ] || missing="$missing 抽不到 TlsTrust.matchesPin 函数体"
  grep -qF 'pins.any' <<< "$MP_BODY68" ||
    missing="$missing matchesPin 没真比列表（恒 true = 任何证书都信）"
  grep -qF '== target' <<< "$MP_BODY68" ||
    missing="$missing matchesPin 没做等值比较（恒 true = 任何证书都信）"
  TM_BODY68=$(awk '/^internal fun buildTrustManager\(/{b=1} b{print} b && /^}$/{exit}' "$TLSTRUST_KT")
  [ -n "$TM_BODY68" ] || missing="$missing 抽不到 buildTrustManager 函数体"
  grep -qF 'matchesPin(pins, spkiPin(chain[0]))' <<< "$TM_BODY68" ||
    missing="$missing buildTrustManager 没比叶子证书（chain[0]）的 SPKI 指纹"
  grep -qF 'IllegalArgumentException' <<< "$TM_BODY68" ||
    missing="$missing buildTrustManager 空证书链没抛 IllegalArgumentException"
fi
if [ -f "$TLSTRUST_TEST" ]; then
  n_trust=$(grep -c '@Test' "$TLSTRUST_TEST")
  [ "${n_trust:-0}" -ge 14 ] || missing="$missing TlsTrustTest @Test=$n_trust<14"
else
  missing="$missing TlsTrustTest.kt"
fi
# 纯函数/单测：只读行文案（未设置 vs 已生效）与 TlsPin 判据各有断言。
grep -qF 'fun tlsFingerprintLabel(' "$SETTINGS_KT" || missing="$missing 缺纯函数 tlsFingerprintLabel("
grep -qF 'fun `没存指纹时提示自签主机必填`' "$HUB_TESTS/HostSettingsTest.kt" ||
  missing="$missing 单测缺「没存指纹时提示自签主机必填」"
grep -qF 'fun `存了指纹时显示原值并注明已生效`' "$HUB_TESTS/HostSettingsTest.kt" ||
  missing="$missing 单测缺「存了指纹时显示原值并注明已生效」"
if [ -z "$missing" ]; then
  pass "#68 自签 HTTPS 指纹引导（主机详情可手填 + 非法不落盘 + 激活主机立刻生效 + 配对失败文案按目标地址 + 单测）+ 指纹即信任（let 内 sslSocketFactory/buildTrustManager/hostnameVerifier/certificatePinner 齐全 + TlsTrust 比对与回落 + 单测 $n_trust 条）"
else
  fail "#68 自签 HTTPS 指纹引导缺:$missing"
fi

# ---------- #69 ui-r17 T3：抽屉滚动锚点按 item key 恢复（不按 index） ----------
#     出处（用户 2026-12-14 真机反馈）：抽屉一开就 force 刷新 + 提交稳定顺序（F3 新鲜度保留），
#     旧实现 LazyColumn 只按 index 记位置 ⇒ 重排/截断一变，同一个 index 指向另一行，用户丢位置。
#     口径：行序列抽成纯函数 drawerRows()（UI 与锚点同一份 key 真源）；关闭时记首可见行 key，
#     打开并等刷新落地后用 planDrawerRestore() 按 key 找回（行没了才回落原 index 且钳范围）。
DRAWER_ROWS="$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt"
DRAWER_TEST="$HUB_TESTS/DrawerAnchorTest.kt"
missing=""
[ -f "$DRAWER_ROWS" ] || missing="$missing 缺 DrawerRows.kt（行序列/锚点纯函数）"
grep -qF 'internal fun drawerRows(' "$DRAWER_ROWS" || missing="$missing 缺纯函数 drawerRows()"
grep -qF 'internal fun planDrawerRestore(' "$DRAWER_ROWS" || missing="$missing 缺纯函数 planDrawerRestore()"
grep -qF 'internal data class DrawerAnchor(' "$DRAWER_ROWS" || missing="$missing 缺 DrawerAnchor(key+index+offset)"
for k in '"s-${' '"ws-${' '"ws-tier-${' '"more-${' '"ws-hit-${'; do
  grep -qF "$k" "$DRAWER_ROWS" || missing="$missing DrawerRows.kt 的 key 前缀 $k 没了（与 LazyColumn key 漂移）"
done
grep -qF 'afterKeys.indexOf(anchorKey)' "$DRAWER_ROWS" || missing="$missing planDrawerRestore 没有按 key 找 index"
grep -qF 'fallbackIndex.coerceIn(0, afterKeys.lastIndex)' "$DRAWER_ROWS" ||
  missing="$missing planDrawerRestore 回落没钳进列表范围（会越界）"
# UI 真消费：LazyColumn 逐行来自 rows（item key = row.key），不是另一套手写 item(key=)
grep -qF 'item(key = row.key)' "$UI_MAIN" || missing="$missing LazyColumn 没按 drawerRows() 的 key 逐行渲染"
grep -qF 'drawerRows(' "$UI_MAIN" || missing="$missing UI 没真调用 drawerRows()（死函数）"
n_old_items=$(grep -c 'item(key = "ws-\|key = { "s-\|item(key = "more-\${' "$UI_MAIN")
[ "${n_old_items:-0}" -eq 0 ] || missing="$missing LazyColumn 里还有手写 item(key=...) $n_old_items 处（两套 key 会漂）"
# 关闭记锚点 / 打开按 key 恢复：只认「首可见行 key」+ planDrawerRestore + scrollToItem(target)
grep -qF 'listState.layoutInfo.visibleItemsInfo.firstOrNull()' "$UI_MAIN" || missing="$missing 没读首可见行（锚点只能按 index 记）"
grep -qF 'onRecordAnchor(' "$UI_MAIN" || missing="$missing 关闭抽屉没记锚点"
grep -qF 'planDrawerRestore(rowsNow.value.map { it.key }, saved.key, saved.index)' "$UI_MAIN" ||
  missing="$missing 打开抽屉没按 key 恢复（还是 index 锚点）"
grep -qF 'listState.scrollToItem(target, saved.offset)' "$UI_MAIN" || missing="$missing 恢复没落到 scrollToItem(target, offset)"
grep -qF 'open = drawerState.isOpen,' "$UI_MAIN" || missing="$missing DrawerContent 没拿到抽屉开关态"
[ -f "$DRAWER_TEST" ] || missing="$missing 缺 DrawerAnchorTest.kt"
if [ -f "$DRAWER_TEST" ]; then
  for a in '顺序变了仍跟住那一行' '行没了回落原位置且不越界' '每个 key 都唯一' '行序列与旧 LazyColumn 的 key 形状一致'; do
    grep -qF "$a" "$DRAWER_TEST" || missing="$missing 单测缺「$a」"
  done
  n_drawer=$(grep -c '@Test' "$DRAWER_TEST")
  [ "${n_drawer:-0}" -ge 8 ] || missing="$missing DrawerAnchorTest @Test=$n_drawer<8"
fi
if [ -z "$missing" ]; then
  pass "#69 抽屉锚点按 item key（drawerRows 单一 key 真源 + planDrawerRestore 跟住/回落/不越界 + DrawerAnchorTest $n_drawer 条）"
else
  fail "#69 抽屉锚点缺:$missing"
fi

# ---------- #70 ui-r17 T4：排队中消息（查看 / 撤回 / 编辑） ----------
#     出处（用户 2026-12-14 真机反馈）：「客户端的功能按钮还需要添加一个看排队中消息/撤回/编辑的功能」。
#     口径：服务端新增 /queue/remove 与 /queue/update（clear_queue 拿全量 → 改一项 → 按原顺序/原行为重投，
#     src/queue-ops.mjs，单测 test/queue-ops.mjs）；客户端消费已有的 `queue` 事件（UiState 两个字段）+
#     ＋ 面板「排队」项（展开列每条 + 撤回/编辑）+ Api 调用。判据只认「消费/接线/纯函数/单测」。
# 并排兄弟仓的目录名在 2026-12-16 拆仓后从 `pi-hub` 改成 `pi-hub-server`（suite 根 AGENTS.md「独立仓并排」）：
# 两种布局都认（先认新名，缺则回落旧名）——只修路径解析，判据意图与谓词一字未动。
QUEUE_HUB_SIB="$REPO/../pi-hub-server"
[ -d "$QUEUE_HUB_SIB" ] || QUEUE_HUB_SIB="$REPO/../pi-hub"
QUEUE_OPS_SRC="$QUEUE_HUB_SIB/src/queue-ops.mjs"
QUEUE_OPS_TEST="$QUEUE_HUB_SIB/test/queue-ops.mjs"
QUEUE_KT="$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt"
QUEUE_TEST="$HUB_TESTS/QueueOpsTest.kt"
missing=""
[ -f "$QUEUE_OPS_SRC" ] || missing="$missing 服务端缺 src/queue-ops.mjs（单项操作纯函数）"
for fn in 'export function applyQueueRemove(' 'export function applyQueueUpdate(' 'export function queueResubmitPlan('; do
  grep -qF "$fn" "$QUEUE_OPS_SRC" 2>/dev/null || missing="$missing queue-ops.mjs 缺 $fn"
done
[ -f "$QUEUE_OPS_TEST" ] || missing="$missing 缺 pi-hub/test/queue-ops.mjs"
grep -qF 'invalid_queue_index' "$QUEUE_OPS_TEST" 2>/dev/null || missing="$missing 服务端单测没覆盖 index 越界"
grep -qF 'invalid_queue_kind' "$QUEUE_OPS_TEST" 2>/dev/null || missing="$missing 服务端单测没覆盖 kind 非法"
grep -qF 'queue/remove' "$QUEUE_HUB_SIB/src/server.mjs" || missing="$missing server.mjs 没接 /queue/remove"
grep -qF 'queue/update' "$QUEUE_HUB_SIB/src/server.mjs" || missing="$missing server.mjs 没接 /queue/update"
grep -qF 'restoreQueue(session' "$QUEUE_HUB_SIB/src/server.mjs" || missing="$missing 服务端失败没走回滚（restoreQueue）"
# 客户端：事件消费 + UiState 字段 + Api 调用 + 独立底部弹出面板（android-queue-sheet-r1）+ 动作回调
grep -qF 'ProtocolConst.EVENT_QUEUE -> {' "$VM" || missing="$missing ViewModel 没消费 queue 事件"
grep -qF 'val queueSteering: List<String>' "$VM" || missing="$missing UiState 缺 queueSteering"
grep -qF 'val queueFollowUp: List<String>' "$VM" || missing="$missing UiState 缺 queueFollowUp"
grep -qF 'queueSteering = emptyList(),' "$VM" || missing="$missing 切会话没清排队字段（会把上个会话的队列画出来）"
grep -qF 'fun queueRemove(id: String, kind: String, index: Int)' "$API_KT" || missing="$missing Api 缺 queueRemove"
grep -qF 'fun queueUpdate(id: String, kind: String, index: Int, text: String)' "$API_KT" || missing="$missing Api 缺 queueUpdate"
grep -qF '/queue/remove' "$API_KT" || missing="$missing Api 没真打 /queue/remove"
grep -qF '/queue/update' "$API_KT" || missing="$missing Api 没真打 /queue/update"
grep -qF 'fun queueRemove(kind: String, index: Int)' "$VM" || missing="$missing VM 缺 queueRemove 动作"
grep -qF 'fun queueEdit(kind: String, index: Int, text: String)' "$VM" || missing="$missing VM 缺 queueEdit（撤回+回填）"
# android-queue-sheet-r1：排队徽标打开独立底部弹出面板（不再等价于展开 ＋ 功能面板）
grep -qF 'ModalBottomSheet(' "$UI_MAIN" || missing="$missing 缺独立底部弹出面板（ModalBottomSheet）"
grep -qF 'rememberModalBottomSheetState()' "$UI_MAIN" || missing="$missing 底部面板缺 rememberModalBottomSheetState"
grep -qF 'onDismissRequest = { queueSheetOpen = false }' "$UI_MAIN" || missing="$missing 底部面板缺 onDismissRequest 收起"
grep -qF 'queueSheetOpen = true' "$UI_MAIN" || missing="$missing 排队徽标没打开独立底部面板（queueSheetOpen = true）"
grep -qF 'queueSheetTitle(' "$UI_MAIN" || missing="$missing 底部面板缺标题 queueSheetTitle"
grep -qF 'queueEmptyHint()' "$UI_MAIN" || missing="$missing 底部面板缺空态 queueEmptyHint()"
grep -qF 'ComposerPanelQueue(' "$UI_MAIN" && grep -qF 'rows = queueRows,' "$UI_MAIN" && grep -qF 'onQueueMove = onQueueMove,' "$UI_MAIN" || missing="$missing 底部面板没把排队列表/动作接上"
grep -qF 't("ui.recall")' "$UI_MAIN" || missing="$missing 面板没有「撤回」动作"
grep -qF 't("ui.edit")' "$UI_MAIN" || missing="$missing 面板没有「编辑」动作"
grep -qF 'queueBadgeText(queued.size)' "$INPUTBAR_DUMP" || grep -qF 'queueBadgeText(queued.size)' "$UI_MAIN" || missing="$missing 输入栏没有「排队 N」徽标"
# REVIEW P1（用户交互缺口）：编辑/全部编辑会把文本回填到输入框，sheet 带 scrim 盖住输入栏 ⇒
# 两个回填回调必须先 queueSheetOpen = false 再调原回调；撤回/↑↓/切 kind 保持 sheet 开着。
QUEUE_SHEET70=$(awk 'index($0,"if (queueSheetOpen) {"){b=1} b && $0=="        }"{exit} b{print}' "$UI_MAIN")
[ -n "$QUEUE_SHEET70" ] || missing="$missing 抽不到排队 sheet 块（if (queueSheetOpen) {）"
if [ -n "$QUEUE_SHEET70" ]; then
  grep -qF 'onQueueEdit = { kind, index, text -> queueSheetOpen = false; onQueueEdit(kind, index, text) }' <<< "$QUEUE_SHEET70" || missing="$missing sheet 内「编辑」没先收起 sheet 再回填（onQueueEdit 闭包缺 queueSheetOpen = false）"
  grep -qF 'onQueueEditAll = { queueSheetOpen = false; onQueueEditAll() }' <<< "$QUEUE_SHEET70" || missing="$missing sheet 内「撤回并编辑（全部）」没先收起 sheet 再回填（onQueueEditAll 闭包缺 queueSheetOpen = false）"
  grep -qF 'onQueueEdit = onQueueEdit,' <<< "$QUEUE_SHEET70" && missing="$missing sheet 内「编辑」回退成直接透传 onQueueEdit（回填文本会被 sheet+scrim 挡住）"
  grep -qF 'onQueueEditAll = onQueueEditAll,' <<< "$QUEUE_SHEET70" && missing="$missing sheet 内「撤回并编辑（全部）」回退成直接透传 onQueueEditAll"
  grep -qF 'onQueueRemove = onQueueRemove,' <<< "$QUEUE_SHEET70" || missing="$missing sheet 内「撤回」应保持 sheet 开着（直接透传 onQueueRemove）"
fi
# 2026-12-21 真机回归：排队行正文空白 + 末位「撤回」出屏（正文与 5 个固定宽动作按钮挤同一 Row ⇒
# 正文 weight(1f) 被压成 0 宽、按钮溢出屏外）。修复 = ComposerQueueRow 分两行：正文独占一行，动作在下一行。
QUEUE_ROW70=$(awk '/^private fun ComposerQueueRow\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
[ -n "$QUEUE_ROW70" ] || missing="$missing 抽不到 ComposerQueueRow 函数体"
if [ -n "$QUEUE_ROW70" ]; then
  grep -qF 'Column(Modifier.fillMaxWidth())' <<< "$QUEUE_ROW70" || missing="$missing ComposerQueueRow 不是纵向两行（正文与动作仍挤同一 Row）"
  # 正控：正文（queueDisplayText(msg.text)）之前不得出现 TextButton/IconButton（按钮全在正文行之后）
  QUEUE_BEFORE_TEXT70=$(awk '/queueDisplayText\(msg\.text\)/{exit} {print}' <<< "$QUEUE_ROW70")
  grep -qF 'TextButton(' <<< "$QUEUE_BEFORE_TEXT70" && missing="$missing 正文之前又出现 TextButton（动作按钮与正文同一 Row 会压扁正文）"
  grep -qF 'IconButton(' <<< "$QUEUE_BEFORE_TEXT70" && missing="$missing 正文之前又出现 IconButton（↑↓ 与正文同一 Row 会压扁正文）"
  # 正文之后仍要有切 kind / 编辑 / 撤回 / ↑↓ + Spacer(weight) 推右（交互与无障碍不变）
  QUEUE_AFTER_TEXT70=$(awk 'f{print} /queueDisplayText\(msg\.text\)/{f=1}' <<< "$QUEUE_ROW70")
  for q70 in 'queueKindToggleLabel(msg)' 't("ui.edit")' 't("ui.recall")' 'Spacer(Modifier.weight(1f))' 'Icons.Outlined.KeyboardArrowUp' 'Icons.Outlined.KeyboardArrowDown'; do
    grep -qF "$q70" <<< "$QUEUE_AFTER_TEXT70" || missing="$missing 排队行动作行缺 $q70"
  done
  # 阴控：旧单行坏形状（正文前有 TextButton）喂给同一判据必被抓红（自证不是永真）
  QUEUE_BAD70=$'Row(Modifier.fillMaxWidth()) {\n  TextButton(x) {}\n  Text(queueDisplayText(msg.text))\n}'
  QUEUE_BAD_BEFORE70=$(awk '/queueDisplayText\(msg\.text\)/{exit} {print}' <<< "$QUEUE_BAD70")
  grep -qF 'TextButton(' <<< "$QUEUE_BAD_BEFORE70" || missing="$missing 阴控失效：旧单行坏形状未被判据抓到"
fi
# 反向断言：queue 不得回功能面板（内联分支）；排队徽标点击不得再只写 panelExpanded = true
QUEUE_BRANCH70='"queue" -> {'
grep -qF "$QUEUE_BRANCH70" "$UI_MAIN" && missing="$missing Ui.kt 功能面板又出现 queue 内联分支（排队应走独立底部面板）"
grep -qF "$QUEUE_BRANCH70" "$COMPOSER_PANEL" && missing="$missing ComposerPanel.kt 又出现 queue 分支"
BADGE_TAP70=$(awk '/排队徽标（android-queue-badge-r1）/{b=1} b{print} b && /「＋」入口（ui-r18 T1）/{exit}' "$UI_MAIN")
[ -n "$BADGE_TAP70" ] || missing="$missing 抽不到排队徽标块（徽标→「＋」入口 之间）"
if [ -n "$BADGE_TAP70" ]; then
  grep -qF 'clickable(enabled = !panelExpanded) { panelExpanded = true }' <<< "$BADGE_TAP70" && missing="$missing 排队徽标点击仍等价展开 ＋ 面板（panelExpanded = true）"
  grep -qF 'queueSheetOpen = true' <<< "$BADGE_TAP70" || missing="$missing 排队徽标点击没打开独立底部面板"
fi
[ -f "$QUEUE_TEST" ] || missing="$missing 缺 QueueOpsTest.kt"
if [ -f "$QUEUE_TEST" ]; then
  for a in '插队在前排队在后' '空队列摊平为空列表且动作不可用' '本地撤回不越界且不动原表' '底部弹出面板标题'; do
    grep -qF "$a" "$QUEUE_TEST" || missing="$missing QueueOpsTest 缺「$a」"
  done
  n_queue=$(grep -c '@Test' "$QUEUE_TEST")
  [ "${n_queue:-0}" -ge 5 ] || missing="$missing QueueOpsTest @Test=$n_queue<5"
fi
[ -f "$QUEUE_KT" ] || missing="$missing 缺客户端 QueueOps.kt 纯函数"
if [ -z "$missing" ]; then
  pass "#70 排队中消息（服务端 remove/update 纯函数+回滚 + 客户端消费 queue 事件/UiState/Api + 排队徽标打开独立底部弹出面板 ModalBottomSheet 复用 ComposerPanelQueue（rows/编辑/撤回/全部编辑/改序/标题/空态）+ 反向断言 queue 不回功能面板 + 编辑/全部编辑先收起 sheet（P1 闭包顺序正/反控）+ 排队行正文独占一行（2026-12-21 空白回归正/阴控）+ QueueOpsTest $n_queue 条单测）"
else
  fail "#70 排队中消息缺:$missing"
fi

# ---------- #71 ui-r18 T3：工作区排序三档（最近活跃 / 客户端交互 / 工作区体积） ----------
#     口径（PLAN plans/ui-r18 §1，跨端规范 X7）：判据全部抽成纯函数（安卓 WorkspaceSort.kt，
#     网页 web/model.js 同口径）；标题行一个图标键循环三档，模式持久化（prefs drawerSortMode）；
#     INTERACTION 档复用既有 orderWorkspaceGroups（不新造第三套），未分类固定最后。
#     **逐函数体/逐断言**：改回「组序只看交互」或按钮变死键必红（阴性对照见 ui-r18/A-REPORT.md）。
WS_SORT_KT="$REPO/app/src/main/java/dev/pi/hub/WorkspaceSort.kt"
WS_SORT_TEST="$HUB_TESTS/WorkspaceSortTest.kt"
missing=""
[ -f "$WS_SORT_KT" ] || missing="$missing 缺 WorkspaceSort.kt（判据没抽离）"
grep -qF 'enum class WorkspaceSortMode(' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺 WorkspaceSortMode 枚举"
grep -qF 'val WORKSPACE_SORT_CYCLE' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺循环顺序常量"
grep -qF 'const val DEFAULT_WORKSPACE_SORT = "interaction"' "$WS_SORT_KT" 2>/dev/null || missing="$missing 默认档不是 interaction"
grep -qF 'fun workspaceSortModeOf(raw: String?)' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺坏值回落解析 workspaceSortModeOf"
grep -qF 'fun nextWorkspaceSortMode(mode: WorkspaceSortMode)' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺 nextWorkspaceSortMode（循环）"
grep -qF 'fun orderWorkspacePaths(' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺 orderWorkspacePaths（排序真源）"
grep -qF 'fun workspaceSortLabel(mode: WorkspaceSortMode)' "$WS_SORT_KT" 2>/dev/null || missing="$missing 缺 workspaceSortLabel（按钮文案单一来源）"
SORT_BODY71=$(awk '/^fun orderWorkspacePaths\(/{b=1} b{print} b && /^}$/{exit}' "$WS_SORT_KT" 2>/dev/null)
grep -qF 'orderWorkspaceGroups(prev, interaction, items.map { it.path })' <<< "$SORT_BODY71" ||
  missing="$missing INTERACTION 档没复用 orderWorkspaceGroups（又一套组序，R4 口径会漂）"
grep -qF 'UNCLASSIFIED_WORKSPACE' <<< "$SORT_BODY71" || missing="$missing 未分类没固定最后"
grep -qF 'lastUsedMs' <<< "$SORT_BODY71" || missing="$missing RECENT 档没看 lastUsedMs"
grep -qF 'sessionCount' <<< "$SORT_BODY71" || missing="$missing SIZE 档没看 sessionCount"
# UI：标题行图标键 + 循环回显 + remember key(模式/服务端汇总)
grep -qF 'contentDescription = workspaceSortLabel(sortMode)' "$UI_MAIN" || missing="$missing 标题行排序键没挂无障碍文案（死在页面上）"
grep -qF 'onClick = onCycleWorkspaceSort' "$UI_MAIN" || missing="$missing 排序键没接循环动作"
grep -qF 'Icons.Outlined.SwapVert' "$UI_MAIN" || missing="$missing 排序键图标不对（不是 SwapVert）"
grep -qF 'onCycleWorkspaceSort = { vm.cycleWorkspaceSortMode() }' "$UI_MAIN" || missing="$missing 调用点没接 VM 的循环切档"
SORT_KEYS71=$(awk '/^    val groups = remember\(/{b=1} b{print} b && /^    \) \{/{exit}' "$UI_MAIN")
grep -qF 'st.workspaceSortMode' <<< "$SORT_KEYS71" || missing="$missing 抽屉分组 remember key 没带排序模式（切档不刷新）"
grep -qF 'st.serverWorkspaces' <<< "$SORT_KEYS71" || missing="$missing 抽屉分组 remember key 没带服务端汇总（体积档不刷新）"
# 状态 + 持久化
grep -qF 'val workspaceSortMode: WorkspaceSortMode' "$VM" || missing="$missing UiState 缺 workspaceSortMode"
grep -qF 'workspaceSortMode = workspaceSortModeOf(prefs.drawerSortMode)' "$VM" || missing="$missing 启动没从 prefs 读排序档"
grep -qF 'fun cycleWorkspaceSortMode()' "$VM" || missing="$missing VM 缺 cycleWorkspaceSortMode"
grep -qF 'prefs.drawerSortMode = next.id' "$VM" || missing="$missing 切档没写盘（重启丢失）"
grep -qF 'var drawerSortMode: String' "$API_KT" || missing="$missing Prefs 缺 drawerSortMode"
# 单测在册
grep -qF 'WORKSPACE_SORT_CYCLE' "$WS_SORT_TEST" 2>/dev/null || missing="$missing 单测没验循环顺序"
grep -qF 'orderWorkspacePaths(WorkspaceSortMode.RECENT' "$WS_SORT_TEST" 2>/dev/null || missing="$missing 单测没验最近活跃档"
grep -qF 'orderWorkspacePaths(WorkspaceSortMode.SIZE' "$WS_SORT_TEST" 2>/dev/null || missing="$missing 单测没验体积档"
n_sort=0
[ -f "$WS_SORT_TEST" ] && n_sort=$(grep -c '@Test' "$WS_SORT_TEST")
[ "${n_sort:-0}" -ge 12 ] || missing="$missing WorkspaceSortTest @Test=$n_sort<12"
if [ -z "$missing" ]; then
  pass "#71 工作区排序三档（纯函数 WorkspaceSort.kt + 标题行图标键 + prefs 持久化 + $n_sort 条单测）"
else
  fail "#71 工作区排序缺:$missing"
fi

# ---------- #72 ui-r18 T2：抽屉底部服务器行删除（入口已进标题行 ⋮） ----------
#     用户口径：「把底部的服务器状态设置入口移动到右上角的三个点。这样底部会话栏的空间可以留出来，
#     用于展示会话」。⇒ DrawerContent 函数体内不得再有那行（含它的无障碍文案）；
#     入口与状态点在标题行（⋮ 直连设置 + 常驻状态点，见 #9）；多选操作条不受影响。
DRAWER_BODY72=$(body63 DrawerContent)
missing=""
[ -n "$DRAWER_BODY72" ] || missing="$missing 抽不到 DrawerContent 函数体"
grep -qF 'contentDescription = "服务器设置"' <<< "$DRAWER_BODY72" &&
  missing="$missing 抽屉底部仍有一整行服务器设置（入口应只在标题行 ⋮）"
grep -qF 'Text("服务器设置"' <<< "$DRAWER_BODY72" &&
  missing="$missing DrawerContent 体内仍画「服务器设置」文字（入口应在标题行 ⋮）"
grep -qF 'DrawerOverflowMenu(' <<< "$DRAWER_BODY72" || missing="$missing 抽屉没挂标题行 ⋮"
grep -qF 'onCycleWorkspaceSort' <<< "$DRAWER_BODY72" || missing="$missing 抽屉没接排序切档"
if [ -z "$missing" ]; then
  pass "#72 抽屉底部服务器行已删（⋮ 直连设置 + 状态点在标题行，底部高度归会话列表）"
else
  fail "#72 抽屉底部服务器行缺:$missing"
fi

# ---------- #73 dispatch-r2 lane A1：子代理可见性（面板入口 + 列表 + 只读会话页） ----------
#     契约（hub v0.36.0，web `model.js#subagentRow` / `web/subagent.js` 同口径）：`agents[]` 带
#     `childSessionId`/`stepCount`；子会话 `readOnly:true`，写路径 409 `read_only_session`。
#     判据：① 徽标文案 + 缺字段降级 ② 列表/只读页只发 GET history、2 s 轮询、**不开 SSE**、不切 currentId
#     ③ 只读页结构上没有输入栏/发送/停止/排队 ④ 纯函数 + SubagentRunsTest ≥8 条
#     ⑤（subagent-panel-entry-r1 改口径）子代理入口 = 「＋」面板插件区一行 + 抽屉会话行徽标，
#       **详情顶栏 ChatTopBar 体内一个字都不许有**（用户 2026-12-13 17:58 截图：徽标遮挡标题/AI 工作状态）。
#     阴性控制：① `pollSubagentChild` 体内出现 `startSse`（或 `openSubagentSession` 切 currentId）⇒ 红；
#     ② 把徽标塞回 ChatTopBar（或让 ChatTopBar 重新吃 subagentBadge）⇒ 红；③ 删掉面板「子代理」行 /
#       把「子代理」挪出插件区（ComposerPanelTest 顺序断言 + 面板行 anchor）⇒ 红。
SUBAGENT_KT="$REPO/app/src/main/java/dev/pi/hub/SubagentRuns.kt"
SUBAGENT_UI="$REPO/app/src/main/java/dev/pi/hub/SubagentUi.kt"
SUBAGENT_TEST="$HUB_TESTS/SubagentRunsTest.kt"
missing=""
[ -f "$SUBAGENT_KT" ] || missing="$missing 缺 SubagentRuns.kt（判据没抽离）"
[ -f "$SUBAGENT_UI" ] || missing="$missing 缺 SubagentUi.kt（徽标/列表/只读页 UI）"
[ -f "$SUBAGENT_TEST" ] || missing="$missing 缺 SubagentRunsTest.kt"
grep -qF 'val SUBAGENT_READ_ONLY_NOTE: String get() = Strings.t("subagent.readOnlyNote")' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 缺只读提示常量（criterion ③）"
grep -qF '"subagent.readOnlyNote" to "只读：子代理会话"' "$STRINGS_ZH_KT" 2>/dev/null || missing="$missing 只读提示 zh-CN 基准文案被改写"
grep -qF 'const val SUBAGENT_POLL_MS = 2000L' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 轮询间隔不是 2 s"
grep -qF 'fun subagentBadgeText(runs: List<SubagentRun>): String' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 缺徽标纯函数 subagentBadgeText"
BADGE_BODY73=$(awk '/^fun subagentBadgeText\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_KT" 2>/dev/null)
grep -qF 'Strings.t("subagent.badge"' <<< "$BADGE_BODY73" || missing="$missing 徽标文案没走 Strings.t("subagent.badge")"
grep -qF '"subagent.badge" to "子代理 {total} 个（在跑 {running}）"' "$STRINGS_ZH_KT" || missing="$missing 徽标文案 zh-CN 基准缺「子代理 N 个（在跑 k）」"
grep -qF 'runs.count { it.alive }' <<< "$BADGE_BODY73" || missing="$missing 在跑计数没按 alive（与服务端 active 判据不同源）"
ROW_BODY73=$(awk '/^fun subagentRowOf\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_KT" 2>/dev/null)
grep -qF 'stepCount = (stepCount ?: 0).coerceAtLeast(0)' <<< "$ROW_BODY73" || missing="$missing stepCount 负值/缺失没降级成 0（criterion ①）"
grep -qF 'childSessionId?.trim()?.takeIf { it.isNotEmpty() }' <<< "$ROW_BODY73" || missing="$missing childSessionId 缺失/空白没降级成 null"
grep -qF 'fun subagentReadOnlyNote(readOnly: Boolean? = null)' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 缺 readOnly 缺省判据"
grep -qF 'fun subagentPollIntervalMs(attached: Boolean, alive: Boolean): Long?' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 缺轮询开关判据"
grep -qF 'fun subagentHistorySignature(raw: List<String>): String' "$SUBAGENT_KT" 2>/dev/null || missing="$missing 缺历史指纹（每 2 s 整块重画）"
# Api：真打 /v1/subagents?agents=1
API73="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
grep -qF '/v1/subagents?session=' "$API73" || missing="$missing Api 没真打 /v1/subagents?session="
grep -qF 'agents=1' "$API73" || missing="$missing Api 没带 agents=1（拿不到清单）"
grep -qF 'fun subagents(id: String' "$API73" || missing="$missing Api 缺 subagents()"
# VM：状态 + 入口 + 只读页循环（不得开 SSE / 不得切 currentId）
grep -qF 'val subagentRuns: List<SubagentRun>' "$VM" || missing="$missing UiState 缺 subagentRuns"
grep -qF 'val subagentBadge: String' "$VM" || missing="$missing UiState 缺 subagentBadge"
grep -qF 'val subagentView: SubagentChildView?' "$VM" || missing="$missing UiState 缺 subagentView（只读页）"
grep -qF 'subagentBadge = subagentBadgeText(runs)' "$VM" || missing="$missing 徽标没走纯函数（另算一套）"
grep -qF 'fun openSubagentSession(run: SubagentRun)' "$VM" || missing="$missing VM 缺 openSubagentSession"
grep -qF 'fun closeSubagentSession()' "$VM" || missing="$missing VM 缺 closeSubagentSession"
OPEN_BODY73=$(awk '/    fun openSubagentSession\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
grep -qF 'startSse' <<< "$OPEN_BODY73" && missing="$missing 打开只读页时接了 SSE（子会话不开流）"
grep -qF 'currentId =' <<< "$OPEN_BODY73" && missing="$missing 打开只读页切了 currentId（= 主会话被换了）"
POLL_BODY73=$(awk '/    private suspend fun pollSubagentChild\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$POLL_BODY73" ] || missing="$missing 抽不到 pollSubagentChild 函数体"
grep -qF 'historyPage(childId' <<< "$POLL_BODY73" || missing="$missing 只读页不是拉 history"
grep -qF 'startSse' <<< "$POLL_BODY73" && missing="$missing 只读页开了 SSE（阴性控制：子会话只能 2 s 轮询 history）"
grep -qF 'subagentPollIntervalMs(' <<< "$POLL_BODY73" || missing="$missing 轮询开关没走纯函数"
grep -qF 'subagentHistorySignature(' <<< "$POLL_BODY73" || missing="$missing 轮询没做内容指纹（每 2 s 整块重画）"
grep -qF 'st.copy(messages' <<< "$POLL_BODY73" &&
  missing="$missing 只读页写了主聊天的 messages（串了主会话）"
# UI（subagent-panel-entry-r1 改口径：用户 2026-12-13 17:58 截图——详情顶栏的徽标遮挡标题 + AI 工作状态）：
#     ① 详情顶栏 ChatTopBar **体内**不得出现子代理徽标/文字/入口（阴性控制：把徽标塞回 ChatTopBar ⇒ 红）；
#     ② 入口搬进「＋」面板「子代理」行（插件区，紧邻「插件」），点它开**既有** SubagentListOverlay；
#     ③ 抽屉会话行徽标保留（不遮挡内容，且是唯一发现性提示）。
# 只看代码行（注释里解释了「这里为什么没有徽标」，不能算作徽标还在）。
TOPBAR_BODY73=$(body63 ChatTopBar | grep -v '^[[:space:]]*//' | grep -v '^[[:space:]]*\*')
[ -n "$TOPBAR_BODY73" ] || missing="$missing 抽不到 ChatTopBar 函数体"
grep -qF 'subagentBadge' <<< "$TOPBAR_BODY73" && missing="$missing 详情顶栏又挂了子代理徽标（遮挡标题/AI 工作状态）"
grep -qF '子代理' <<< "$TOPBAR_BODY73" && missing="$missing 详情顶栏体内出现「子代理」文字/胶囊"
grep -qF 'onOpenSubagents' <<< "$TOPBAR_BODY73" && missing="$missing 详情顶栏仍接子代理入口"
grep -qF 'subagentBadge = if (s.id == st.currentId) st.subagentBadge else ""' "$UI_MAIN" ||
  missing="$missing 会话行没挂子代理徽标（抽屉的唯一发现性提示）"
PANEL_BODY73=$(body63 ComposerPanel)
[ -n "$PANEL_BODY73" ] || missing="$missing 抽不到 ComposerPanel 函数体"
grep -qF '"subagent" -> ComposerPanelRow(' <<< "$PANEL_BODY73" || missing="$missing ＋ 面板没有「子代理」行"
grep -qF 'trailing = composerSubagentTrailing(subagentBadge)' <<< "$PANEL_BODY73" ||
  missing="$missing 面板「子代理」行尾巴没走纯函数（0 个会画出「子代理 0 个」）"
grep -qF 'onClick = onOpenSubagents,' <<< "$PANEL_BODY73" || missing="$missing 面板「子代理」行没接打开动作"
grep -qF 'subagentBadge: String,' <<< "$PANEL_BODY73" || missing="$missing ComposerPanel 没吃徽标文案"
# 面板行 → InputBar 回调（点完收起）→ 调用点走既有 vm.openSubagentList()（复用列表覆盖层，不新写 UI）
grep -qF 'subagentBadge = subagentBadge,' "$INPUTBAR_DUMP" || missing="$missing InputBar 没把徽标传进 ＋ 面板"
SUBAGENT_PANEL_DUMP73=$(grep -A2 'onOpenSubagents = {' "$INPUTBAR_DUMP" 2>/dev/null)
[ -n "$SUBAGENT_PANEL_DUMP73" ] || missing="$missing InputBar 没接面板「子代理」行动作"
grep -qF 'panelExpanded = false' <<< "$SUBAGENT_PANEL_DUMP73" || missing="$missing 面板「子代理」点完没收起"
grep -qF 'onOpenSubagents()' <<< "$SUBAGENT_PANEL_DUMP73" || missing="$missing 面板「子代理」没调到外层回调"
grep -qF 'subagentBadge = st.subagentBadge,' "$UI_MAIN" || missing="$missing InputBar 调用点没把徽标传进面板"
# dispatch-r5 A1 把入口改成 openSubagents()（一步直达，见 #77）；意图不变：面板行仍由 VM 统一开层。
grep -qF 'onOpenSubagents = { vm.openSubagents() }' "$UI_MAIN" || missing="$missing 面板「子代理」没接 vm.openSubagents()"
grep -qF 'fun composerSubagentTrailing(badge: String): String?' "$COMPOSER_PANEL" || missing="$missing 缺面板尾注纯函数 composerSubagentTrailing"
grep -qF '子代理 必须紧邻「插件」（插件区）' "$COMPOSER_PANEL_T" 2>/dev/null ||
  missing="$missing ComposerPanelTest 没断言「子代理」在插件区（顺序变更无人钉）"
grep -qF 'SubagentListOverlay(' "$UI_MAIN" || missing="$missing MainScreen 没挂子代理列表面板"
grep -qF 'SubagentChildScreen(' "$UI_MAIN" || missing="$missing MainScreen 没挂只读会话页"
CHILD_UI73=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
[ -n "$CHILD_UI73" ] || missing="$missing 抽不到 SubagentChildScreen 函数体"
for n in 'InputBar(' 'onStop' 'abort(' 'queue' 'prompt(' 'sendMessage('; do
  grep -qF "$n" <<< "$CHILD_UI73" && missing="$missing 只读页里竟有写入口「$n」"
done
# dispatch-r6 lane A2 起的**唯一例外**：steer 插话行 —— 它打的是父会话级
# `POST /v1/subagents/:runId/steer`（不是子会话写路径），且只把动作转交给 VM（onSteerSend）。
# 准许的接法只有 `onSend = onSteerSend` 这一种：自己发请求 / 直接给子会话拼 prompt ⇒ 红。
n_send73=$(grep -F 'onSend' <<< "$CHILD_UI73" | grep -vcF 'onSend = onSteerSend')
grep -qF 'onSend = onSteerSend' <<< "$CHILD_UI73" || missing="$missing steer 行没把发送动作交给 VM（onSteerSend）"
[ "${n_send73:-0}" -eq 0 ] || missing="$missing 只读页还有别的 onSend 接法 $n_send73 处（只准转交 onSteerSend）"
grep -qF 'view.note' <<< "$CHILD_UI73" || missing="$missing 只读页没挂「只读：子代理会话」提示"
# 单测在册（含坏入参/childSessionId 缺失/readOnly 缺省/stepCount 负值）
for a in '坏入参' 'childSessionId 缺失' 'readOnly 缺省' 'stepCount 负值'; do
  grep -qF "$a" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing SubagentRunsTest 缺「$a」用例"
done
n_sub=0
[ -f "$SUBAGENT_TEST" ] && n_sub=$(grep -c '@Test' "$SUBAGENT_TEST")
[ "${n_sub:-0}" -ge 8 ] || missing="$missing SubagentRunsTest @Test=$n_sub<8"
if [ -z "$missing" ]; then
  pass "#73 子代理可见性（详情顶栏无徽标 + ＋ 面板插件区「子代理」行开既有列表 + 会话行徽标保留 + 只读页只发 GET history / 2 s 轮询 / 不开 SSE / 无写入口，纯函数 $n_sub 条单测）"
else
  fail "#73 子代理可见性缺:$missing"
fi

# ---------- #74 dispatch-r4 lane A3：子代理视图内 a→b 就地切换 + steer 缝 ----------
#     用户口径（2026-12-13）：从 subagent a 到 b 必须回父再进 b，太绕；要照侧边栏会话列表那样能列表能切换，
#     并为后续 subagent steer 接线留缝。契约见 PLAN dispatch-r4 §2（共同规格）+ §3（steer 缝）。
#     判据：① 列表与正文**同屏**（页头下的纵流里一行横滑 LazyRow，不遮标题/AI 状态）；
#       ② 点第二行 = 就地换正文：switch 体内**不得**出现 closeSubagentSession/openSubagentSession（= 回父再进）；
#       ③ 切换先 cancel 旧轮询 + 换世代号（旧回包不许画进新行）+ 正文滚回顶部；
#       ④ steer 沿纯函数缝启用（dispatch-r6 A2 授权改口径）：能力位闸门仍在（caps 缺失 ⇒ server_no_steer），
#          路径只有 subagentSteerPath 一处拼写，SubagentUi.kt 自己一请求都不发（请求只从 VM 出）。
#       ⑤ 纯函数 + SubagentRunsTest ≥20 条（含空清单 / 旧服务端无 agents / childSessionId 缺失 / readOnly 缺省 /
#          坏入参 / 能力位缺失）。
#     阴性控制（每条谓词都处在「改回坏写法必红」的位置）：
#       a) 把 switchSubagentSession 体改成 `closeSubagentSession(); openSubagentSession(run)` ⇒ ②③ 必红（同层出现空档）；
#       b) 把 switchSubagentSession 体改成 `openSubagentSession(run)`（不先停旧轮询）⇒ ③ 必红（双轮询）；
#       c) 把 Api 的 subagentSteerPath(runId) 换成手拼字符串（或把 plan 的 path 自己拼）⇒ ④ 必红；
#       d) 把列表搬出纵流（叠在页头上）⇒ ① 的「列表在页头之后、正文之前」顺序断言必红。
missing=""
SUBAGENT_VM_SWITCH=$(awk '/    fun switchSubagentSession\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$SUBAGENT_VM_SWITCH" ] || missing="$missing 抽不到 VM.switchSubagentSession 函数体（就地切换入口）"
grep -qF 'fun switchSubagentSession(run: SubagentRun)' "$VM" || missing="$missing VM 缺 switchSubagentSession"
grep -qF 'subagentChildSwitchPlan(' <<< "$SUBAGENT_VM_SWITCH" || missing="$missing 切换没走纯函数 subagentChildSwitchPlan"
grep -qF 'closeSubagentSession(' <<< "$SUBAGENT_VM_SWITCH" && missing="$missing 切换竟是「先关再开」（必须回父再进，用户要的就是这步）"
grep -qF 'openSubagentSession(' <<< "$SUBAGENT_VM_SWITCH" && missing="$missing 切换又调了 openSubagentSession（同层换行不该走打开路径）"
grep -qF 'currentId =' <<< "$SUBAGENT_VM_SWITCH" && missing="$missing 切换动了 currentId（父会话的流/草稿会被打断）"
grep -qF 'showSubagentChild(' <<< "$SUBAGENT_VM_SWITCH" || missing="$missing 切换没走 showSubagentChild（打开/切换不同一条路）"
SHOW_BODY74=$(awk '/    private fun showSubagentChild\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$SHOW_BODY74" ] || missing="$missing 抽不到 VM.showSubagentChild 函数体"
grep -qF 'stopSubagentPoll()' <<< "$SHOW_BODY74" || missing="$missing 换行前没停旧轮询（双轮询）"
grep -qF 'subagentViewToken = token' <<< "$SHOW_BODY74" || missing="$missing 换行没重置世代号（旧回包会画进新行）"
grep -qF 'subagentPollJob = viewModelScope.launch { pollSubagentChild(childId, parent, token) }' <<< "$SHOW_BODY74" ||
  missing="$missing 换行后没起（恰好）一条带世代号的轮询"
grep -qF 'private var subagentViewToken = 0L' "$VM" || missing="$missing VM 缺世代号 subagentViewToken"
grep -qF 'private suspend fun pollSubagentChild(childId: String, parent: String, token: Long)' "$VM" ||
  missing="$missing pollSubagentChild 不带世代号"
POLL_BODY74=$(awk '/    private suspend fun pollSubagentChild\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
grep -qF 'token != subagentViewToken' <<< "$POLL_BODY74" || missing="$missing 轮询循环没比世代号（旧回包不丢）"
CLOSE_BODY74=$(awk '/    fun closeSubagentSession\(\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
grep -qF 'stopSubagentPoll()' <<< "$CLOSE_BODY74" || missing="$missing 退出视图没清轮询"
# ① UI：列表与正文同屏（页头 → 只读提示 → 横滑列表 → 正文，全在同一个 Column 纵流里）
CHILD_UI74=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
[ -n "$CHILD_UI74" ] || missing="$missing 抽不到 SubagentChildScreen 函数体"
grep -qF 'runs: List<SubagentRun>,' <<< "$CHILD_UI74" || missing="$missing 只读页没吃子代理清单（没法同屏列表）"
grep -qF 'onSwitch: (SubagentRun) -> Unit,' <<< "$CHILD_UI74" || missing="$missing 只读页没接「切到另一行」回调"
grep -qF 'SubagentSwitchStrip(' <<< "$CHILD_UI74" || missing="$missing 只读页没挂可切换列表"
# 列表必须落在纵流里、且在正文 Box 之前（叠在页头上 = A2 的老问题：遮标题/AI 状态）
STRIP_LINE=$(grep -n 'SubagentSwitchStrip(' "$SUBAGENT_UI" | grep -v 'private fun' | head -1 | cut -d: -f1)
BODY_LINE=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b && /Box\(Modifier.fillMaxWidth\(\).weight\(1f\)\)/{print NR; exit}' "$SUBAGENT_UI" 2>/dev/null)
[ -n "$STRIP_LINE" ] && [ -n "$BODY_LINE" ] && [ "$STRIP_LINE" -lt "$BODY_LINE" ] ||
  missing="$missing 可切换列表没在正文之前（叠层会遮标题/AI 状态）"
grep -qF 'Box(Modifier.fillMaxWidth().weight(1f))' <<< "$CHILD_UI74" || missing="$missing 正文没占剩余高度（列表抢了正文空间）"
STRIP_BODY74=$(awk '/^private fun SubagentSwitchStrip\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
grep -qF 'LazyRow(' <<< "$STRIP_BODY74" || missing="$missing 列表不是一行横滑（LazyRow）"
grep -qF 'subagentRowPick(run, selectedRunId)' <<< "$STRIP_BODY74" || missing="$missing 列表行状态没走纯函数（选中/可切/置灰）"
# dispatch-r15 A-SUB：i18n 键锚定（键在源码 + zh-CN 值在表，意图不变）
grep -qF 't("subagent.list.empty")' <<< "$STRIP_BODY74" || missing="$missing 列表空态（旧服务端无 agents[]）没走 subagent.list.empty"
grep -qF '"subagent.list.empty" to "没有可切换的子代理（旧服务端没有 agents[]，或这个会话还没派出子代理）。"' "$STRINGS_ZH_KT" || missing="$missing 列表空态 zh-CN 基准被改写"
ROW_BODY74=$(awk '/^private fun SubagentSwitchRow\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
grep -qF 'subagentMetaText(run)' <<< "$ROW_BODY74" || missing="$missing 行副标题不是「状态 · agent · N 步」口径"
grep -qF 'subagentRowBlockedReason(run)' <<< "$ROW_BODY74" || missing="$missing 置灰行没给原因"
grep -qF 'run.alive' <<< "$ROW_BODY74" || missing="$missing 在跑的行没给标记"
grep -qF 'LaunchedEffect(view.token)' <<< "$CHILD_UI74" || missing="$missing 换行后正文没滚回顶部（绑定世代号）"
grep -qF 'listState.scrollToItem(0)' <<< "$CHILD_UI74" || missing="$missing 换行后正文没滚回顶部"
grep -qF 'onSwitch = { run -> vm.switchSubagentSession(run) }' "$UI_MAIN" ||
  missing="$missing MainScreen 没把列表点击接到 switchSubagentSession（点了还回父）"
# dispatch-r15 A-SUB：退出入口文案走 subagent.back 键（zh-CN 基准仍是「返回父会话」）
grep -qF 'contentDescription = t("subagent.back")' "$SUBAGENT_UI" || missing="$missing 退出入口没走 subagent.back（返回父会话）"
grep -qF '"subagent.back" to "返回父会话"' "$STRINGS_ZH_KT" || missing="$missing 退出入口 zh-CN 基准不是「返回父会话」"
# ④ steer：dispatch-r6 lane A2 起**已启用**（摊开在 caps 上）—— 旧口径「Api 不许有 /steer、入口恒禁用」推翻：
#     现在要求 ① 纯函数 subagentSteerPlan 多一道 session 闸（caps 缺失仍退回 server_no_steer）；
#     ② 路径只有一处拼写（subagentSteerPath），Api 不另拼；③ UI 按 caps 决定可用性、禁用时仍写「服务端未接线」，
#     且 SubagentUi.kt 自己一个请求都不发（请求只从 VM 出）。
#     阴性控制（从 r6 起）：把 Api 里的 subagentSteerPath(runId) 换成手拼字符串 ⇒ ④ 必红；
#     把 subagentSteerUi 改成恒 enabled（不看 caps）⇒ #78 必红。
RULE_KT="$SUBAGENT_KT"
grep -qF 'fun subagentSteerPlan(' "$RULE_KT" ||
  missing="$missing 缺 subagentSteerPlan（steer 闸门）"
grep -qF '    sessionId: String?,' "$RULE_KT" || missing="$missing subagentSteerPlan 没吃 session（§2.1 body 缺参）"
grep -qF 'const val SUBAGENT_NO_STEER_REASON = "server_no_steer"' "$RULE_KT" || missing="$missing 缺 server_no_steer 理由常量"
grep -qF 'const val SUBAGENT_STEER_CAPABILITY = "subagent-steer"' "$RULE_KT" || missing="$missing 缺能力位常量"
STEER_BODY74=$(awk '/^fun subagentSteerPlan\(/{b=1} b{print} b && /^}$/{exit}' "$RULE_KT" 2>/dev/null)
grep -qF '!subagentSteerAvailable(capabilities)' <<< "$STEER_BODY74" || missing="$missing 能力位缺失时没退回 server_no_steer"
grep -qF 'subagentSteerPath(id)' <<< "$STEER_BODY74" || missing="$missing plan 的 path 没走 subagentSteerPath（另拼一份路径）"
grep -qE 'body = "\{' <<< "$STEER_BODY74" && missing="$missing plan 又手拼 body JSON（序列化该归 Api/org.json）"
grep -qF 'subagentSteerUi(caps, steerable)' "$SUBAGENT_UI" || missing="$missing steer 行没吃纯函数 subagentSteerUi(caps, steerable)（可用性另算一套）"
grep -qF 'ui.note' "$SUBAGENT_UI" || missing="$missing steer 入口禁用时没把文案（ui.note = 服务端未接线）写在脸上"
grep -qF 'subagentSteerPath(runId)' "$API73" || missing="$missing Api.kt 没走 subagentSteerPath(runId)（路径拼写分叉）"
for n in 'ensureApi(' 'historyPage(' '.post(' 'runCatching' 'viewModelScope'; do
  grep -qF "$n" "$SUBAGENT_UI" && missing="$missing SubagentUi.kt 里竟有网络/请求调用「$n」（steer 请求只许从 VM 发）"
done
grep -qF 'subagentSteerPath(runId)' "$API73" || missing="$missing Api.kt 没走 subagentSteerPath(runId)（路径拼写分叉）"
# ⑤ 单测：空清单 / 旧服务端无 agents / childSessionId 缺失 / readOnly 缺省 / 坏入参 / 能力位缺失
for a in '空清单（含旧服务端无 agents）' 'childSessionId 缺失的行不可切' '坏入参不抛且一律不切' \
         '能力位缺失返回 server_no_steer' '能力位为空或多余坏值' '切换仿真' 'readOnly 缺省'; do
  grep -qF "$a" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing SubagentRunsTest 缺「$a」用例"
done
n_sub74=0
[ -f "$SUBAGENT_TEST" ] && n_sub74=$(grep -c '@Test' "$SUBAGENT_TEST")
[ "${n_sub74:-0}" -ge 20 ] || missing="$missing SubagentRunsTest @Test=$n_sub74<20"
if [ -z "$missing" ]; then
  pass "#74 子代理视图内就地切换（列表与正文同屏 + 点另一行不回父 + 切换先清旧轮询/换世代号/正文滚顶 + steer 只留禁用缝不发请求，纯函数 $n_sub74 条单测）"
else
  fail "#74 子代理视图内就地切换缺:$missing"
fi

# ---------- #75 插件管理归位：设置首页删「插件」分类，三段+搜索/安装/删除并入主机详情服务端运维 ----------
#     2026-12-23 用户改版：插件栏目合并到主机内的服务端运维；旧全局插件二级页删除；
#     `PluginsBody` 三段正文/旧服务端/空态文案保留，宿主改为 HostPluginsSection（按 hostId 拉取）。
HOST_PLUGINS75=$(awk '/^private fun HostPluginsSection\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT" 2>/dev/null)
PLUGINS_BODY75=$(awk '/^private fun PluginsBody\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT" 2>/dev/null)
PLUGINS_BODY75_CODE=$(printf '%s\n' "$PLUGINS_BODY75" | grep -v '^[[:space:]]*//' | grep -v '^[[:space:]]*\*')
missing=""
grep -qF 'SettingsCategory(SETTINGS_SECTION_GATEWAY, "settings.category.gateway"' <<< "$CATS" || missing="$missing SETTINGS_CATEGORIES 里没有「模型网关」分类"
grep -qF 'SETTINGS_SECTION_PLUGINS' "$SETTINGS_KT" && missing="$missing 旧「插件」分类路由常量仍残留"
grep -qF 'private fun PluginsSettingsPage(' "$SETTINGS_KT" && missing="$missing 旧插件二级页仍存在（应并入主机详情）"
[ -n "$HOST_PLUGINS75" ] || missing="$missing 抽不到 HostPluginsSection 函数体"
[ -n "$PLUGINS_BODY75" ] || missing="$missing 抽不到 PluginsBody 函数体（三段正文不存在）"
grep -qF 'LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }' <<< "$HOST_PLUGINS75" || missing="$missing 主机插件段没按 hostId 刷新（刷新时机/隔离丢了）"
grep -qF 'PluginsBody(' <<< "$HOST_PLUGINS75" || missing="$missing 主机插件段没渲染三段正文（PluginsBody）"
grep -qF 'vm.pluginSearch(hostId, query)' <<< "$HOST_PLUGINS75" || missing="$missing 主机插件段没接插件搜索"
grep -qF 'vm.pluginInstall(hostId, installSource)' <<< "$HOST_PLUGINS75" || missing="$missing 主机插件段没接确认安装"
grep -qF 'vm.pluginRemove(hostId, removeSource)' <<< "$HOST_PLUGINS75" || missing="$missing 主机插件段没接确认删除"
grep -qF 'HostPluginsSection(vm, st, hostId)' "$SETTINGS_KT" || missing="$missing HostSettingsPage 没接 HostPluginsSection"
for t in 'PluginSectionTitle(t("settings.plugins.hostInstalled"))' 'PluginSectionTitle(t("settings.plugins.hubLoaded"))' 'PluginSectionTitle(t("settings.plugins.clientPoints"))'; do
  grep -qF "$t" <<< "$PLUGINS_BODY75_CODE" || missing="$missing 插件三段正文缺段 $t"
done
for k75 in 'settings.plugins.oldServer' 'settings.plugins.hubEmpty' 'settings.plugins.hostEmpty' 'settings.plugins.unknownOldServer' 'settings.plugins.notDeclared'; do
  grep -qF "\"$k75\"" <<< "$PLUGINS_BODY75_CODE" || missing="$missing 插件三段正文文案未走键 $k75"
done
grep -qF '旧服务端：没有 /v1/plugins，主机侧插件无法浏览（只能看 hub 已加载）。' "$STRINGS_ZH_KT" || missing="$missing 旧服务端标注被改写"
grep -qF 'hub 没加载任何扩展（启动参数里没有 -e）；这不等于主机上没装插件。' "$STRINGS_ZH_KT" || missing="$missing ② 空态文案被改写"
grep -qF '主机未配置 pi 包或扩展（~/.pi/agent 下没有 settings 包/npm 包/本地包）。' "$STRINGS_ZH_KT" || missing="$missing ① 空态文案被改写"
grep -qF '未知（旧服务端）' "$STRINGS_ZH_KT" || missing="$missing ① 旧服务端空态被改写"
grep -qF '服务端未声明接入点。' "$STRINGS_ZH_KT" || missing="$missing ③ 空态文案被改写"
if [ -z "$missing" ]; then
  pass "#75 插件管理归位：设置首页移除旧「插件」分类/二级页；三段正文+搜索/安装/删除并入 HostSettingsPage 的 HostPluginsSection（按 hostId 刷新/确认安装/确认删除；旧服务端与空态文案保留）"
else
  fail "#75 插件管理归位缺:$missing"
fi

# ---------- #76 dispatch-r5 lane A1：＋ 面板「插件」行只留本会话可做的事 ----------
#     口径（DUAL-CLIENT-ALIGN #A2）：面板弹层只列插件注入的斜杠命令 + 一句指路
#     （COMPOSER_PLUGIN_HINT = 「全局安装/加载的插件在：设置 → 插件」），**不得**再渲染
#     主机已安装 / hub 已加载 / 客户端接入点 三段（同一信息不许同时出现在会话级与全局入口）。
#     取样 = ComposerPluginSheet 的**函数体去注释**（注释里解释「为什么搬走」不算违规）。
#     阴性控制：把主机安装段塞回弹层 / 把 plugins 传进面板 ⇒ 必红（见 dispatch-r5/A1.md）。
PLUGIN_SHEET76=$(body63 ComposerPluginSheet | grep -v '^[[:space:]]*//' | grep -v '^[[:space:]]*\*')
missing=""
[ -n "$PLUGIN_SHEET76" ] || missing="$missing 抽不到 ComposerPluginSheet 函数体（面板插件弹层）"
grep -qF 'fun composerPluginEntryItems(extensionCommandCount: Int): List<String>' "$COMPOSER_PANEL" ||
  missing="$missing 缺纯函数 composerPluginEntryItems（面板插件行显示哪些段）"
grep -qF 'val COMPOSER_PLUGIN_HINT: String get() = Strings.t("composer.pluginHint")' "$COMPOSER_PANEL" ||
  missing="$missing 缺指路句 COMPOSER_PLUGIN_HINT（Strings 键）"
grep -qF '"composer.pluginHint" to "全局安装/加载的插件在：设置 → 插件"' "$STRINGS_ZH_KT" ||
  missing="$missing 指路句 zh-CN 基准文案被改写"
grep -qF 'composerPluginEntryItems(extensionCommands.size)' <<< "$PLUGIN_SHEET76" ||
  missing="$missing 弹层段序没走纯函数（另算一套）"
grep -qF 'COMPOSER_PLUGIN_HINT' <<< "$PLUGIN_SHEET76" || missing="$missing 弹层没写指路句"
grep -qF 'status == "extension"' <<< "$PLUGIN_SHEET76" && missing="$missing 弹层自己筛命令了（应由调用点同一份 fallbackCommands 同源传入）"
for t in '主机已安装' '本机 hub 已加载' '客户端接入点' 'PluginsBody' 'PluginsInfo'; do
  grep -qF "$t" <<< "$PLUGIN_SHEET76" && missing="$missing 面板插件弹层又渲染了全局段「$t」"
done
# 调用点：只传插件注入的命令（= 旧 fallbackCommands 同源），不再拉 /v1/plugins
PLUGIN_CALL76=$(grep -A4 'if (showPluginSheet) {' "$UI_MAIN" 2>/dev/null)
grep -qF 'extensionCommands = st.commands.filter { it.source == "extension" }' <<< "$PLUGIN_CALL76" ||
  missing="$missing 面板弹层没传插件注入命令（extensionCommands）"
grep -qF 'vm.refreshExtensions()' <<< "$PLUGIN_CALL76" && missing="$missing 打开面板插件弹层还在拉 /v1/plugins（全局数据源该只在设置页）"
grep -qF 'onOpenPlugins = { showPluginSheet = true }' "$UI_MAIN" || missing="$missing 面板「插件」行的开合回调没接上"
grep -qF 'ExtensionsSheet(' "$UI_MAIN" && missing="$missing 旧 ExtensionsSheet 还在（两个弹层并存）"
# 单测：正负样本（负样本 = 面板弹层永远不含 host/hub/clients）
for a in '正样本：有插件注入命令时只显示命令段 + 指路句' '正样本：没有插件命令时是空态 + 指路句（不画空列表）' \
         '负样本：面板插件弹层永远不含全局三段'; do
  grep -qF "$a" "$COMPOSER_PANEL_T" 2>/dev/null || missing="$missing ComposerPanelTest 缺「$a」用例"
done
grep -qF 'globalPluginSegments' "$COMPOSER_PANEL_T" 2>/dev/null || missing="$missing ComposerPanelTest 没把 host/hub/clients 做成负样本"
if [ -z "$missing" ]; then
  pass "#76 ＋ 面板插件行（只留插件注入命令 + 「设置 → 插件」指路；弹层代码里无主机安装/hub 已加载/接入点，调用点不再拉 /v1/plugins）"
else
  fail "#76 ＋ 面板插件行缺:$missing"
fi

# ---------- #77 dispatch-r5 lane A1：子代理入口一步直达 ----------
#     口径（TODO-2026-12-13 §0t）：＋ 面板「子代理」以前先开列表覆盖层、再点一行才进只读页（多一跳）。
#     现在：先 refreshSubagentRuns()，按纯函数 subagentEntryPlan(runs) 走 —— 有能打开的 run ⇒ 直接进视图
#     （复用 openSubagentSession，不新开第二条轮询）；一个都没有 ⇒ 才开列表覆盖层看空态。
#     阴性控制：改回「先 subagentListOpen = true 再打算」⇒ 下面的顺序断言必红（见 dispatch-r5/A1.md）。
ENTRY_KT77=$(awk '/^fun subagentEntryPlan\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_KT" 2>/dev/null)
OPEN77=$(awk '/    fun openSubagents\(\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
missing=""
grep -qF 'fun subagentEntryPlan(runs: List<SubagentRun>?): SubagentEntryPlan' "$SUBAGENT_KT" ||
  missing="$missing 缺纯函数 subagentEntryPlan"
grep -qF 'const val SUBAGENT_ENTRY_VIEW = "view"' "$SUBAGENT_KT" || missing="$missing 缺 SUBAGENT_ENTRY_VIEW 常量"
grep -qF 'const val SUBAGENT_ENTRY_LIST = "list"' "$SUBAGENT_KT" || missing="$missing 缺 SUBAGENT_ENTRY_LIST 常量"
[ -n "$ENTRY_KT77" ] || missing="$missing 抽不到 subagentEntryPlan 函数体"
grep -qF 'firstOrNull { it.alive }' <<< "$ENTRY_KT77" || missing="$missing 没优先取 alive 的 run"
grep -qF '!run.childSessionId.isNullOrBlank()' <<< "$ENTRY_KT77" || missing="$missing 没跳过 childSessionId 为空的 run（不可点的当入口）"
grep -qF 'SUBAGENT_ENTRY_LIST' <<< "$ENTRY_KT77" || missing="$missing 空清单没退回列表"
[ -n "$OPEN77" ] || missing="$missing 抽不到 VM.openSubagents 函数体"
grep -qF 'openSubagentList' "$VM" && missing="$missing 旧的 openSubagentList 仍在（两条入口并存）"
grep -qF 'fetchSubagentRuns(id, epoch)' <<< "$OPEN77" || missing="$missing 开面板前没先拉一次清单"
grep -qF 'subagentEntryPlan(runs)' <<< "$OPEN77" || missing="$missing 入口没按纯函数 subagentEntryPlan 走"
grep -qF 'openSubagentSession(run)' <<< "$OPEN77" || missing="$missing 直达路径没复用 openSubagentSession"
grep -qF 'subagentListOpen = true' <<< "$OPEN77" || missing="$missing 空表/旧服务端时没保留列表覆盖层（空态看不见）"
# 顺序：先 plan → 再 view 路径 → 最后才是 subagentListOpen = true（改回「先开列表」必红）
L_PLAN77=$(grep -nF 'subagentEntryPlan(runs)' <<< "$OPEN77" | head -1 | cut -d: -f1)
L_VIEW77=$(grep -nF 'openSubagentSession(run)' <<< "$OPEN77" | head -1 | cut -d: -f1)
L_LIST77=$(grep -nF 'subagentListOpen = true' <<< "$OPEN77" | head -1 | cut -d: -f1)
[ -n "$L_PLAN77" ] && [ -n "$L_LIST77" ] && [ "$L_PLAN77" -lt "$L_LIST77" ] ||
  missing="$missing openSubagents 仍是「先置 subagentListOpen 再打算」（多一跳）"
[ -n "$L_VIEW77" ] && [ -n "$L_LIST77" ] && [ "$L_VIEW77" -lt "$L_LIST77" ] ||
  missing="$missing openSubagents 的直达分支在列表分支之后（先开列表 = 还是多一跳）"
grep -qF 'onOpenSubagents = { vm.openSubagents() }' "$UI_MAIN" || missing="$missing 面板「子代理」行没接 openSubagents()"
# 单测：alive 优先 / 无 alive 取最新 / childSessionId 空跳过 / 全空 ⇒ list / null / 坏字段不抛
for a in '一步直达：有 alive 行就去最新那条' '一步直达：没有 alive 就取最新一条已完成' \
         '一步直达：childSessionId 为空的行跳过' '一步直达：全空与旧服务端无 agents 都给列表' \
         '一步直达：runId 空白的行不算可打开' '一步直达：坏入参不抛'; do
  grep -qF "$a" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing SubagentRunsTest 缺「$a」用例"
done
n_sub77=0
[ -f "$SUBAGENT_TEST" ] && n_sub77=$(grep -c '@Test' "$SUBAGENT_TEST")
[ "${n_sub77:-0}" -ge 27 ] || missing="$missing SubagentRunsTest @Test=$n_sub77<27（+7 条一步直达）"
if [ -z "$missing" ]; then
  pass "#77 子代理一步直达（subagentEntryPlan 纯函数 + openSubagents 先刷新再按 plan 进视图/才开列表 + 面板行接线，SubagentRunsTest $n_sub77 条）"
else
  fail "#77 子代理一步直达缺:$missing"
fi

# ---------- #78 dispatch-r6 lane A2：子代理页 steer 只在 caps 含位时可用 ----------
#     口径（PLAN dispatch-r6 §2.2/§2.3）：`GET /v1/subagents` 的 `caps[]` 含 `subagent-steer` ⇒ 单行输入 +「发送」；
#     缺字段 / 空数组 / 不含位（旧服务端、attach 父会话、扩展关闭）⇒ 保持 disabled 外观，说明文案仍是「服务端未接线」。
#     取样 = 纯函数 subagentSteerUi / 纯函数 subagentSteerAvailable / SubagentSteerBar 函数体 / Ui.kt 调用点。
#     阴性控制：把 `enabled` 改成恒 true（不看 caps）⇒ 红；SubagentSteerUiState 的 disabled 分支删掉 note ⇒ 红。
STEER_UI78=$(awk '/^fun subagentSteerUi\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_KT" 2>/dev/null)
STEER_AVAIL78=$(awk '/^fun subagentSteerAvailable\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_KT" 2>/dev/null)
STEER_BAR78=$(awk '/^private fun SubagentSteerBar\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
STEER_CALL78=$(grep -A9 'SubagentChildScreen(' "$UI_MAIN" 2>/dev/null)
missing=""
grep -qF 'const val SUBAGENT_STEER_CAPABILITY = "subagent-steer"' "$SUBAGENT_KT" || missing="$missing 缺能力位常量 subagent-steer"
grep -qF 'val SUBAGENT_STEER_PLACEHOLDER: String get() = Strings.t("subagent.steer.placeholder")' "$SUBAGENT_KT" ||
  missing="$missing 缺占位文案（§2.3 原句的 Strings 键）"
grep -qF 'val SUBAGENT_STEER_SEND_TEXT: String get() = Strings.t("common.send")' "$SUBAGENT_KT" || missing="$missing 缺发送键文案「发送」键"
grep -qF 'val SUBAGENT_STEER_DISABLED_TEXT: String get() = Strings.t("error.server_no_steer")' "$SUBAGENT_KT" || missing="$missing 禁用文案被改写"
for t in '"subagent.steer.placeholder" to "给这个子代理补一句（本轮插话）"' '"common.send" to "发送"' '"error.server_no_steer" to "服务端未接线"'; do
  grep -qF "$t" "$STRINGS_ZH_KT" || missing="$missing steer 文案 zh-CN 基准:$t"
done
[ -n "$STEER_AVAIL78" ] || missing="$missing 抽不到纯函数 subagentSteerAvailable（caps 解析）"
grep -qF 'it == SUBAGENT_STEER_CAPABILITY' <<< "$STEER_AVAIL78" || missing="$missing subagentSteerAvailable 没逐位比对能力位（含位判定变了）"
grep -qF 'caps.orEmpty()' <<< "$STEER_AVAIL78" || missing="$missing subagentSteerAvailable 没把 caps 缺字段/空数组当空表"
[ -n "$STEER_UI78" ] || missing="$missing 抽不到纯函数 subagentSteerUi（caps → 可用性）"
grep -qF 'subagentSteerAvailable(caps)' <<< "$STEER_UI78" || missing="$missing subagentSteerUi 没按能力位判可用性"
grep -qF 'enabled = true' <<< "$STEER_UI78" || missing="$missing subagentSteerUi 没有可用分支"
grep -qF 'enabled = false' <<< "$STEER_UI78" || missing="$missing subagentSteerUi 没有禁用分支（caps 缺 ⇒ 必须 disabled）"
grep -qF 'note = SUBAGENT_STEER_DISABLED_TEXT' <<< "$STEER_UI78" || missing="$missing 禁用分支没写「服务端未接线」"
[ -n "$STEER_BAR78" ] || missing="$missing 抽不到 SubagentSteerBar 函数体（steer 行）"
grep -qF 'enabled = ui.enabled && !sending' <<< "$STEER_BAR78" || missing="$missing 输入框没按 caps 可用性 + sending 禁用"
grep -qF 'val canSend = ui.enabled && !sending && draft.isNotBlank()' <<< "$STEER_BAR78" ||
  missing="$missing 发送键没按 caps 可用性 + sending + 非空 判定"
grep -qF 'singleLine = true' <<< "$STEER_BAR78" || missing="$missing steer 输入框不是单行（§2.3）"
grep -qF 'ui.placeholder' <<< "$STEER_BAR78" || missing="$missing 占位没走纯函数给的文案（另写一套）"
grep -qF 'ui.sendLabel' <<< "$STEER_BAR78" || missing="$missing 发送键文案没走纯函数（另写一套）"
grep -qF 'SubagentSteerStub' "$SUBAGENT_UI" && missing="$missing 旧的禁用桩 SubagentSteerStub 还在（两个入口并存）"
# 子代理页：一个网络调用都没有（请求只从 VM 发）
for n in 'ensureApi(' 'HubApi' 'execute(' 'steerSubagent(' 'startSse' 'EventSource' 'SSE'; do
  grep -qF "$n" "$SUBAGENT_UI" && missing="$missing 子代理页自己发请求了（$n）"
done
# 调用点：caps 与两个 lambda 都从 MainScreen 传进去（唯一调用点，别处不许直连 vm）
grep -qF 'caps = st.subagentCaps' <<< "$STEER_CALL78" || missing="$missing 调用点没传 caps = st.subagentCaps（入口可用性凭空算）"
# 归属可操作门（交接后旧会话的 run steerable=false ⇒ 禁用并提示）：纯函数 + 调用点都按清单里选中 run 的 steerable 判
grep -qF 'subagentSteerUi(caps, steerable)' "$SUBAGENT_UI" || missing="$missing SubagentUi 没把选中 run 的 steerable 传给 subagentSteerUi"
grep -qF 'val steerable = subagentRunSteerable(runs, view.runId)' "$SUBAGENT_UI" || missing="$missing SubagentUi 没从清单取当前 run 的 steerable"
grep -qF 'steerable == false' <<< "$STEER_UI78" || missing="$missing subagentSteerUi 没有 run steerable=false 的禁用分支"
grep -qF 'SUBAGENT_STEER_NOT_STEERABLE_TEXT' <<< "$STEER_UI78" || missing="$missing subagentSteerUi 没给旧会话 run 明确提示文案"
grep -qF 'onSteerDraft = { vm.setSubagentSteerDraft(it) }' <<< "$STEER_CALL78" || missing="$missing 调用点没接 onSteerDraft"
grep -qF 'onSteerSend = { vm.sendSubagentSteer() }' <<< "$STEER_CALL78" || missing="$missing 调用点没接 onSteerSend"
n_steer_call78=$(grep -cF 'SubagentChildScreen(' "$UI_MAIN")
[ "${n_steer_call78:-0}" -eq 1 ] || missing="$missing SubagentChildScreen 调用点有 $n_steer_call78 处（应只有 MainScreen 一处）"
if [ -z "$missing" ]; then
  pass "#78 子代理页 steer 按 caps 开关（纯函数 subagentSteerUi：缺字段/空数组/不含位 ⇒ disabled「服务端未接线」，含位 ⇒ 单行 + 「发送」；调用点传 caps/onSteerDraft/onSteerSend）"
else
  fail "#78 子代理页 steer 按 caps 开关缺:$missing"
fi

# ---------- #79 dispatch-r6 lane A2：ViewModel 真发 POST /v1/subagents/<runId>/steer 且只发一次 ----------
#     口径（PLAN §2.1）：点发送 ⇒ 一次 `POST /v1/subagents/<runId>/steer`（body {session, text}），**不重试、不轮询**；
#     闸门仍是纯函数 subagentSteerPlan（caps 不含位 ⇒ 根本不发）；回包按 subagentSteerReply 落提示。
#     红线（上一批 A2）：子代理页不开 SSE、不切父会话 currentId、不碰父会话草稿。
#     阴性控制：把 `if (view.steerSending) return` 删掉 ⇒ 防连点断言红；把 steerSubagent 改成 startSse 轮询 ⇒ 红。
STEER_SEND79=$(awk '/^    fun sendSubagentSteer\(\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
STEER_DRAFT79=$(awk '/^    fun setSubagentSteerDraft\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
STEER_API79=$(grep -A7 'fun steerSubagent(' "$API" 2>/dev/null)
STEER_PATH79=$(awk '/^fun subagentSteerPath\(/{print; exit}' "$SUBAGENT_KT" 2>/dev/null)
missing=""
[ -n "$STEER_PATH79" ] || missing="$missing 抽不到 subagentSteerPath（路径拼写唯一真源）"
grep -qF 'fun subagentSteerPath(runId: String): String = "$SUBAGENT_STEER_PATH_PREFIX/$runId/steer"' <<< "$STEER_PATH79" ||
  missing="$missing subagentSteerPath 拼错（应为 \$SUBAGENT_STEER_PATH_PREFIX/runId/steer）"
grep -qF 'const val SUBAGENT_STEER_PATH_PREFIX = "/v1/subagents"' "$SUBAGENT_KT" || missing="$missing 路径前缀不是 /v1/subagents"
[ -n "$STEER_API79" ] || missing="$missing Api.kt 没有 steerSubagent（客户端根本没发请求）"
grep -qF 'subagentSteerPath(runId)' <<< "$STEER_API79" || missing="$missing steerSubagent 没走 subagentSteerPath（另拼一份路径）"
grep -qF '"POST"' <<< "$STEER_API79" || missing="$missing steerSubagent 不是 POST"
grep -qF '.put("session", sessionId).put("text", text)' <<< "$STEER_API79" || missing="$missing steerSubagent 没带 {session, text}（§2.1 body）"
n_exec79=$(grep -cF 'execute(' <<< "$STEER_API79")
[ "${n_exec79:-0}" -eq 1 ] || missing="$missing steerSubagent 的 execute( 出现 $n_exec79 次（必须只发一次，不重试）"
[ -n "$STEER_SEND79" ] || missing="$missing 抽不到 VM.sendSubagentSteer 函数体"
grep -qF 'if (view.steerSending) return' <<< "$STEER_SEND79" || missing="$missing 缺防连点闸（sending 中还会再发一条）"
grep -qF 'subagentSteerPlan(_state.value.subagentCaps' <<< "$STEER_SEND79" || missing="$missing 发送前没走能力位闸门 subagentSteerPlan"
grep -qF 'subagentRunSteerable(_state.value.subagentRuns, view.runId)' <<< "$STEER_SEND79" || missing="$missing 发送前没按选中 run 的 steerable 过归属闸"
grep -qF 'SUBAGENT_NOT_STEERABLE_REASON -> SUBAGENT_STEER_NOT_STEERABLE_TEXT' <<< "$STEER_SEND79" || missing="$missing 发送闸拒绝 not_steerable 时没给旧会话提示"
grep -qF 'ensureApi().steerSubagent(runId, parent, text)' <<< "$STEER_SEND79" || missing="$missing 没有真发 steerSubagent（还是空转）"
grep -qF 'steerSending = true' <<< "$STEER_SEND79" || missing="$missing 发送中没置 steerSending（UI 无从禁用）"
grep -qF 'subagentSteerReply(' <<< "$STEER_SEND79" || missing="$missing 回包没走纯函数 subagentSteerReply（文案另写一套）"
grep -qF 'reply.clearInput' <<< "$STEER_SEND79" || missing="$missing 202 后没清空输入框"
grep -qF 'reply.dropCapability' <<< "$STEER_SEND79" || missing="$missing 409 server_no_steer 后没丢掉能力位（入口退不回 disabled）"
grep -qF 'steerSending = false' <<< "$STEER_SEND79" || missing="$missing 回包后没复位 steerSending（会永久卡住）"
# 只发一次 = 非轮询：发送路径里没有循环/延时/定时器
for n in 'while (' 'delay(' 'repeat(' 'ScheduledExecutor' 'Timer(' 'startSse' 'startSubagentPoll'; do
  grep -qF "$n" <<< "$STEER_SEND79" && missing="$missing 发送路径里有 $n（会重发/轮询，不是一次请求）"
done
# 红线：不碰父会话（currentId / 草稿 / 消息 / 队列）
for n in 'currentId =' 'setDraft(' 'draftRestore' 'messages =' 'queue' 'startSse'; do
  grep -qF "$n" <<< "$STEER_SEND79" && missing="$missing 发送路径碰了父会话状态（$n）"
done
[ -n "$STEER_DRAFT79" ] || missing="$missing 抽不到 VM.setSubagentSteerDraft 函数体"
grep -qF 'steerDraft = text' <<< "$STEER_DRAFT79" || missing="$missing 草稿没落在子代理层 steerDraft"
for n in 'setDraft(' 'draftRestore' '"drafts"'; do
  grep -qF "$n" <<< "$STEER_DRAFT79" && missing="$missing steer 草稿写进父会话草稿了（$n）"
done
# caps 同源：清单与能力位一次读出（缺 caps ⇒ 空表 ⇒ disabled）
grep -qF 'caps = subagentCaps(obj.optJSONArray("caps"))' "$API" || missing="$missing Api.subagents 没解析 caps[]"
grep -qF 'subagentCaps = listing?.caps ?: emptyList()' "$VM" || missing="$missing VM 没把 caps 落进 state（入口无从判断）"
grep -qF 'fun subagentCaps(caps: JSONArray?): List<String>' "$SUBAGENT_KT" || missing="$missing 缺纯函数 subagentCaps（caps 解析）"
if [ -z "$missing" ]; then
  pass "#79 ViewModel 真发 POST /v1/subagents/<runId>/steer（单次、非轮询、不重试；caps 闸门 + 防连点 + 五码文案 + 不碰父会话与 SSE）"
else
  fail "#79 ViewModel 真发 steer 缺:$missing"
fi

# ---------- #80 dispatch-r6 lane A2：steer 纯函数与五码文案的单测在册 ----------
#     判据（PLAN §3 的 A2 条）：caps 三形状（缺字段 / 空数组 / 含位）× 五码文案 + 路径拼写 + 防连点。
#     阴性控制：删掉 subagentSteerReply 的 not_alive 分支 ⇒ 「409 not_alive」用例红；删 sending 闸 ⇒ 防连点用例红。
missing=""
for a in 'steer UI：caps 缺字段保持 disabled 且文案是服务端未接线' \
         'steer UI：caps 空数组同样保持 disabled' \
         'steer UI：caps 含位才可用并给占位与发送键文案' \
         'steer 文案：202 已发送且清空输入' \
         'steer 文案：409 not_alive 说这个子代理已经结束了' \
         'steer 文案：409 server_no_steer 退回 disabled' \
         'steer 文案：400 invalid_text 内容不能为空' \
         'steer 文案：404 unknown_run 找不到这个子代理 run' \
         'steer 文案：其它码与断网兜底带状态码' \
         'steer 路径：唯一拼写 POST 斜杠 v1 斜杠 subagents 斜杠 runId 斜杠 steer' \
         'steer 防连点：sending 期间连点只发一次 POST' \
         'steer：run steerable=false 时计划拒绝 not_steerable，旧服务端缺字段保持可发' \
         'steer UI：run steerable=false 禁用并提示旧会话，旧服务端缺字段保持可用' \
         'steer 文案：409 not_steerable 提示旧会话不能指挥' \
         'steer：清单按 runId 取 steerable，缺行或缺字段给 null'; do
  grep -qF "$a" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing SubagentRunsTest 缺「$a」用例"
done
for t in subagent.steer.sent error.not_alive error.invalid_text error.unknown_run subagent.steer.network; do
  grep -qF "\"$t\"" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing 五码文案表在单测里没被引用「$t」"
done
for t in '已发送（服务端已接受）' '这个子代理已经结束了（不能插话）' '内容不能为空' '找不到这个子代理 run'; do
  grep -qF "$t" "$STRINGS_ZH_KT" 2>/dev/null || missing="$missing 五码文案表 zh-CN 基准缺「$t」"
done
n_sub80=0
[ -f "$SUBAGENT_TEST" ] && n_sub80=$(grep -c '@Test' "$SUBAGENT_TEST")
[ "${n_sub80:-0}" -ge 41 ] || missing="$missing SubagentRunsTest @Test=$n_sub80<41（+10 条 steer 启用）"
if [ -z "$missing" ]; then
  pass "#80 steer 单测在册（caps 三形状 × 五码文案 + 路径拼写 + 防连点，SubagentRunsTest $n_sub80 条）"
else
  fail "#80 steer 单测在册缺:$missing"
fi

# ---------- #81 dispatch-r7 lane A1：SSE `closed` 帧有分支 + 主动 cancel（服务端不关流） ----------
#     背景（实测，见 plans/dispatch-r7/A1.md）：服务端 emit `closed` 之后**不关流**（closed 帧之后
#     `: ping` 照发），所以客户端必须自己收；原来的 `when (type)` 没有 closed 分支 ⇒ 帧被静默丢弃。
#     谓词：applyEvent 的 `when (type)` 里有 closed 分支且落在 onSessionClosed；该函数记账 + cancel Call，
#     并且**不**重连（不许出现 startSse / 退避 delay / lease 续期）。
#     阴性控制（实测见 A1.md）：a) 删掉 `"closed" -> …` 这一行 ⇒ 本判据红；b) 在 onSessionClosed 里改调
#     startSse(id) ⇒ 「不重连」断言红。
APPLY_EVENT81=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
CLOSED_FN81=$(awk '/private fun onSessionClosed\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
missing=""
[ -n "$APPLY_EVENT81" ] || missing="$missing 抽不到 VM.applyEvent 函数体"
grep -qF 'ProtocolConst.EVENT_CLOSED -> onSessionClosed(session, e.optString("reason"))' <<< "$APPLY_EVENT81" ||
  missing="$missing applyEvent 的 when(type) 没有 closed 分支（帧仍被静默丢弃）"
[ -n "$CLOSED_FN81" ] || missing="$missing 抽不到 VM.onSessionClosed 函数体"
grep -qF 'session.closedReason = reason' <<< "$CLOSED_FN81" || missing="$missing onSessionClosed 没记账 reason（收尾分支无从裁决）"
grep -qF 'session.call?.cancel()' <<< "$CLOSED_FN81" || missing="$missing onSessionClosed 没主动 cancel Call（服务端不关流，会一直挂着）"
for n in 'startSse(' 'delay(' 'while (' 'repeat(' 'startLeaseLoop(' 'sseBackoffMs('; do
  grep -qF "$n" <<< "$CLOSED_FN81" && missing="$missing onSessionClosed 里出现 $n（closed 之后不许重连/退避）"
done
if [ -z "$missing" ]; then
  pass "#81 SSE closed 帧有分支（onSessionClosed 记账 + 主动 cancel，且不重连/不退避）"
else
  fail "#81 SSE closed 帧分支缺:$missing"
fi

# ---------- #82 dispatch-r7 lane A1：流结束后打一次 GET /v1/sessions/:id/state ----------
#     口径（PLAN §2.2）：每次流结束**只打一次**，不轮询、不重试；响应 {state,live} 只读不改；
#     live:false ⇒ 不重连；live:true ⇒ 允许一次重连；请求失败/超时 ⇒ 保留现状。
#     阴性控制（实测见 A1.md）：把 probeSessionState 改成循环重试 ⇒ 本判据的「非轮询」断言红。
PROBE_FN82=$(awk '/private suspend fun probeSessionState\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
STATE_API82=$(grep -A2 'fun state(id: String): SessionState' "$API" 2>/dev/null)
missing=""
[ -n "$PROBE_FN82" ] || missing="$missing 抽不到 VM.probeSessionState 函数体"
grep -qF 'ensureApi().state(id)' <<< "$PROBE_FN82" || missing="$missing probeSessionState 没打 /state"
grep -qF 'STREAM_END_PROBE_TIMEOUT_MS' <<< "$PROBE_FN82" || missing="$missing /state 没有超时上限（失败/超时口径缺）"
grep -qF 'code == 404' <<< "$PROBE_FN82" || missing="$missing /state 的 404 没单独认（unknown_session = 真删）"
grep -qF 'SessionStateProbe.Missing' <<< "$PROBE_FN82" || missing="$missing 404 没落成 SessionStateProbe.Missing"
grep -qF 'SessionStateProbe.Live' <<< "$PROBE_FN82" && grep -qF 'SessionStateProbe.Idle' <<< "$PROBE_FN82" ||
  missing="$missing live:true / live:false 没分开落档"
for n in 'delay(' 'while (' 'repeat(' 'ScheduledExecutor' 'Timer(' 'startSse('; do
  grep -qF "$n" <<< "$PROBE_FN82" && missing="$missing probeSessionState 里出现 $n（复查不许轮询/重试/重连）"
done
n_probe82=$(grep -cF 'probeSessionState(id)' "$VM")
[ "${n_probe82:-0}" -eq 2 ] || missing="$missing probeSessionState 调用点 $n_probe82 处（应为 2：closed 复核 + EOF 各一次）"
[ -n "$STATE_API82" ] || missing="$missing Api.kt 没有 state(id)（客户端根本没打 /state）"
# 端点路径改走生成契约 id（ProtocolPaths.path），旧字面量形态保留兼容。
grep -qF '"/v1/sessions/$id/state"' <<< "$STATE_API82" || grep -qF 'ProtocolPaths.path("session-state", "id" to id)' <<< "$STATE_API82" || missing="$missing Api.state 路径不是 /v1/sessions/\$id/state"
grep -qF 'optBoolean("live", false)' <<< "$STATE_API82" || missing="$missing Api.state 没读 live"
n_exec82=$(grep -cF 'execute(' <<< "$STATE_API82")
[ "${n_exec82:-0}" -eq 1 ] || missing="$missing Api.state 的 execute( 出现 $n_exec82 次（必须只发一次）"
# 裁决表接线：closed 路径要复核，deleted 只由复核结论给出（不许 reason 直接当删除）
grep -qF 'deletedProbeDecision(probeSessionState(id))' "$VM" || missing="$missing closed+deleted 没走 /state 复核（stop 会被误判成删除）"
grep -qF 'streamEndProbeDecision(probeSessionState(id))' "$VM" || missing="$missing 流结束没走 streamEndProbeDecision（EOF 分不清会话没了与网络断）"
if [ -z "$missing" ]; then
  pass "#82 流结束打一次 GET /v1/sessions/:id/state（超时 5 s、404=真删、live 分档、单次非轮询；closed+deleted 走复核）"
else
  fail "#82 /state 兜底缺:$missing"
fi

# ---------- #83 dispatch-r7 lane A1：裁决纯函数 + 摘行 + 单测在册 ----------
#     判据（PLAN §3 A1 额外）：裁决表 4 行 × 至少 1 例（含 closed/deleted 不重连、EOF+live:false 不重连）；
#     文案只用一份常量；真删摘行复用 insertNewSessions/orderEntries（顺序表也要跟着掉）。
#     阴性控制（实测见 A1.md）：c) 把 closedFrameDecision 的 VerifyDeleted 改成直接 Deleted（去掉复核）⇒
#     「不直接判删」用例与 #82 的复核断言红。
STREAMEND_KT83="$REPO/app/src/main/java/dev/pi/hub/StreamEnd.kt"
STREAMEND_TEST83="$HUB_TESTS/StreamEndTest.kt"
APPLY_END83=$(awk '/private fun applyStreamEnd\(session: SseSession, id: String, action: StreamEndAction\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
DROP_FN83=$(awk '/private fun dropDeletedSession\(session: SseSession, id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
missing=""
[ -f "$STREAMEND_KT83" ] || missing="$missing 缺 StreamEnd.kt"
for f in 'internal fun closedFrameDecision(reason: String)' 'internal fun deletedProbeDecision(probe: SessionStateProbe)'          'internal fun streamEndProbeDecision(probe: SessionStateProbe)'          'internal fun removeSessionRow(sessions: List<SessionItem>, id: String)' 'internal enum class StreamEndAction'          'internal sealed interface SessionStateProbe'; do
  grep -qF "$f" "$STREAMEND_KT83" 2>/dev/null || missing="$missing StreamEnd.kt 缺 $f"
done
grep -qF 'if (reason == CLOSED_REASON_DELETED) StreamEndAction.VerifyDeleted else StreamEndAction.Ended' "$STREAMEND_KT83" 2>/dev/null ||
  missing="$missing closedFrameDecision 没把 deleted 落成 VerifyDeleted（reason 被直接当删除）"
grep -qF 'SessionStateProbe.Idle, SessionStateProbe.Failed -> StreamEndAction.Ended' "$STREAMEND_KT83" 2>/dev/null ||
  missing="$missing deletedProbeDecision 没把 stop/失败落成 Ended"
[ -n "$APPLY_END83" ] || missing="$missing 抽不到 VM.applyStreamEnd 函数体"
for n in 'STREAM_END_TEXT_ENDED' 'PEEK_NOTE_IDLE' 'dropDeletedSession(session, id)'; do
  grep -qF "$n" <<< "$APPLY_END83" || missing="$missing applyStreamEnd 没接 $n"
done
[ -n "$DROP_FN83" ] || missing="$missing 抽不到 VM.dropDeletedSession 函数体"
for n in 'removeSessionRow(st.sessions, id)' 'insertNewSessions(st.sessionOrder, orderEntries(next))'          'sessionsTotal = remainingSessionTotal(st.sessionsTotal)' 'STREAM_END_TEXT_DELETED' 'BannerLevel.INFO'; do
  grep -qF "$n" <<< "$DROP_FN83" || missing="$missing dropDeletedSession 缺 $n"
done
grep -qF 'BannerLevel.ERROR' <<< "$DROP_FN83" && missing="$missing 真删弹了 ERROR 横幅（§2.1 要求不弹错误）"
for a in 'closed deleted 先复核再定案' 'closed 其它 reason 均已结束且不重连' '复核 404 判真删且不重连'          '复核 live false 只当 stop 不摘行' '复核失败按已结束' '复核 live true 允许一次重连'          'EOF live false 不重连' 'EOF live true 允许一次重连' 'EOF 404 判真删' 'EOF 请求失败保留现状'          '摘行命中删除该行' '摘行不命中返回同一实例' '文案常量固定'; do
  grep -qF "$a" "$STREAMEND_TEST83" 2>/dev/null || missing="$missing StreamEndTest 缺「$a」用例"
done
n_se83=0
[ -f "$STREAMEND_TEST83" ] && n_se83=$(grep -c '@Test' "$STREAMEND_TEST83")
[ "${n_se83:-0}" -ge 13 ] || missing="$missing StreamEndTest @Test=$n_se83<13（裁决表 4 行 × 至少 1 例 + 摘行 + 文案）"
if [ -z "$missing" ]; then
  pass "#83 流结束裁决纯函数 + 摘行 + 单测在册（StreamEnd.kt / StreamEndTest $n_se83 条，closed 与 EOF 都不误重连）"
else
  fail "#83 流结束裁决缺:$missing"
fi

# ---------- #84 dispatch-r8 lane A2：Api 有 /entries 调用点 + 409 stale_cursor 只归零重拉一次 ----------
#     契约（pi-hub/docs/PROTOCOL.md:164）：`GET /v1/sessions/:id/entries?since=&limit=` →
#     `{entries,leafId,nextSince}`；`since` 是 entry id 持久游标；游标对不上 → `409 {code:"stale_cursor"}`
#     ⇒ 归零（since=null）**重拉一次**，再失效就放弃并提示（不循环、不轮询）；非 live 诚实回空集不 spawn。
#     谓词：Api.entries 走 withStaleCursorRetry；staleCursorPlan 的上限常量 = 1；EntriesTest 在册。
#     阴性控制（实测见 dispatch-r8/A2.md）：c) STALE_CURSOR_MAX_RELOADS 改 2 ⇒ 本判据 + EntriesTest
#     「stale_cursor 只归零重拉一次」「withStaleCursorRetry 只发两次就放弃」红。
ENTRIES_KT84="$REPO/app/src/main/java/dev/pi/hub/Entries.kt"
ENTRIES_TEST84="$HUB_TESTS/EntriesTest.kt"
ENTRIES_API84=$(awk '/fun entries\(id: String, since: String\? = null, limit: Int = ENTRIES_LIMIT_NONE\)/{b=1} b{print} b && /^        withStaleCursorRetry/{n++} n && /^    }$/{exit}' "$API" 2>/dev/null)
missing=""
[ -f "$ENTRIES_KT84" ] || missing="$missing 缺 Entries.kt"
for f in 'internal fun mergeEntries(prev: SessionEntriesPage, page: SessionEntriesPage): SessionEntriesPage' \
         'internal fun staleCursorPlan(attempts: Int, stale: Boolean): StaleCursorAction' \
         'internal fun <T> withStaleCursorRetry(since: String?, fetch: (String?) -> T): T' \
         'internal fun isStaleCursor(err: Throwable): Boolean' \
         'internal const val STALE_CURSOR_MAX_RELOADS = 1' \
         'internal fun entryTypeLabel(type: String): String' \
         'data class SessionEntry(' 'data class SessionEntriesPage(' 'data class SessionEntriesView('; do
  grep -qF "$f" "$ENTRIES_KT84" 2>/dev/null || missing="$missing Entries.kt 缺 $f"
done
grep -qF 'if (stale && attempts < STALE_CURSOR_MAX_RELOADS) StaleCursorAction.ReloadFromScratch' "$ENTRIES_KT84" 2>/dev/null ||
  missing="$missing staleCursorPlan 没把重拉上限定成一次（staleCursorPlan 形状变了）"
for n in 'staleCursorPlan(attempts, isStaleCursor(err)) == StaleCursorAction.GiveUp' 'attempts++' 'cursor = null'; do
  grep -qF "$n" "$ENTRIES_KT84" 2>/dev/null || missing="$missing withStaleCursorRetry 缺 $n（归零重拉没接线）"
done
[ -n "$ENTRIES_API84" ] || missing="$missing 抽不到 Api.entries"
grep -qF 'withStaleCursorRetry(since)' <<< "$ENTRIES_API84" || missing="$missing Api.entries 没走 withStaleCursorRetry（409 stale_cursor 不会归零重拉）"
# 端点路径改走生成契约 id（ProtocolPaths.path），旧字面量形态保留兼容。
grep -qF '"/v1/sessions/$id/entries$suffix"' <<< "$ENTRIES_API84" ||
  grep -qF '/v1/sessions/$id/entries' <<< "$ENTRIES_API84" ||
  grep -qF 'ProtocolPaths.path("session-entries", "id" to id)' <<< "$ENTRIES_API84" ||
  missing="$missing Api 没有 /v1/sessions/\$id/entries 调用点"
ENTRIES_ONCE84=$(awk '/private fun entriesOnce\(id: String, since: String\?, limit: Int\)/{b=1} b{print} b && /^    }$/{exit}' "$API" 2>/dev/null)
[ -n "$ENTRIES_ONCE84" ] || missing="$missing 抽不到 Api.entriesOnce"
grep -qF '/v1/sessions/$id/entries' <<< "$ENTRIES_ONCE84" || grep -qF 'ProtocolPaths.path("session-entries", "id" to id)' <<< "$ENTRIES_ONCE84" || missing="$missing entriesOnce 没打 /entries"
n_exec84=$(grep -cF 'execute(' <<< "$ENTRIES_ONCE84")
[ "${n_exec84:-0}" -eq 1 ] || missing="$missing Api.entriesOnce 的 execute( 出现 $n_exec84 次（一次读取只发一次请求）"
for n in 'while (' 'delay(' 'repeat(' 'ScheduledExecutor'; do
  grep -qF "$n" <<< "$ENTRIES_ONCE84" && missing="$missing entriesOnce 里出现 $n（读原始条目不许轮询/重试循环）"
done
grep -qF 'optJSONArray("entries")' <<< "$ENTRIES_ONCE84" || missing="$missing entriesOnce 没读 entries 数组"
grep -qF 'optStringOrNull("nextSince")' <<< "$ENTRIES_ONCE84" || missing="$missing entriesOnce 没读 nextSince（游标无处落地）"
grep -qF 'sessionEntryOf(o)' <<< "$ENTRIES_ONCE84" || missing="$missing entriesOnce 没走 sessionEntryOf 解析"
for a in 'merge 追加新条目并推进 nextSince' '同 entryId 就地覆盖不重复追加' '同一页合并两次结果不变' \
         '非 live 空集不丢条目也不推进游标' 'stale_cursor 只归零重拉一次' \
         'withStaleCursorRetry 只发两次就放弃' '非游标错误一次都不重拉' '正常路径只发一次' '条目类型标签口径固定'; do
  grep -qF "$a" "$ENTRIES_TEST84" 2>/dev/null || missing="$missing EntriesTest 缺「$a」用例"
done
n_entries84=0
[ -f "$ENTRIES_TEST84" ] && n_entries84=$(grep -c '@Test' "$ENTRIES_TEST84")
[ "${n_entries84:-0}" -ge 9 ] || missing="$missing EntriesTest @Test=$n_entries84<9"
if [ -z "$missing" ]; then
  pass "#84 Api 有 /v1/sessions/:id/entries 调用点（stale_cursor 只归零重拉一次，EntriesTest $n_entries84 条）"
else
  fail "#84 /entries 接线缺:$missing"
fi

# ---------- #85 dispatch-r8 lane A2：SSE `when (type)` 有 session_deleted 分支 ----------
#     帧形状（PLAN dispatch-r7 §2.1 冻结）：`{"type":"session_deleted","id":"<会话 id>","reason":"delete"}`。
#     行为：摘行 + 提示（文案复用 STREAM_END_TEXT_DELETED，INFO 不弹错误）；正打开着它 ⇒ 回空视图；
#     **不**重连、**不**轮询、不碰别的会话的流。
#     阴性控制（实测见 dispatch-r8/A2.md）：b) 删掉 `"session_deleted" -> onSessionDeleted(e)` ⇒ 本判据红。
DELETED_FN85=$(awk '/private fun onSessionDeleted\(e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
DELETED_ROW85=$(awk '/private fun dropDeletedSessionRow\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
missing=""
grep -qF 'ProtocolConst.EVENT_SESSION_DELETED -> onSessionDeleted(e)' <<< "$APPLY_EVENT81" ||
  missing="$missing applyEvent 的 when(type) 没有 session_deleted 分支（帧被静默丢弃）"
[ -n "$DELETED_FN85" ] || missing="$missing 抽不到 VM.onSessionDeleted 函数体"
grep -qF 'deletedFrameSessionId(e.optString("id"))' <<< "$DELETED_FN85" || missing="$missing onSessionDeleted 没校验帧 id（空 id 必须不动手）"
grep -qF 'sseSession?.takeIf { it.id == id }' <<< "$DELETED_FN85" || missing="$missing onSessionDeleted 没判「删的是不是本流所在会话」"
grep -qF 'dropDeletedSession(stream, id)' <<< "$DELETED_FN85" || missing="$missing 正打开的会话被删没走 dropDeletedSession（不回空视图）"
grep -qF 'dropDeletedSessionRow(id)' <<< "$DELETED_FN85" || missing="$missing 非当前会话被删没走 dropDeletedSessionRow（抽屉不摘行）"
for n in 'startSse(' 'delay(' 'while (' 'repeat(' 'refreshSessions(' 'ScheduledExecutor' 'Timer('; do
  grep -qF "$n" <<< "$DELETED_FN85" && missing="$missing onSessionDeleted 里出现 $n（收到删除帧不许重连/轮询）"
done
[ -n "$DELETED_ROW85" ] || missing="$missing 抽不到 VM.dropDeletedSessionRow 函数体"
for n in 'removeSessionRow(st.sessions, id)' 'insertNewSessions(st.sessionOrder, orderEntries(next))' \
         'sessionsTotal = remainingSessionTotal(st.sessionsTotal)' 'STREAM_END_TEXT_DELETED' 'BannerLevel.INFO'; do
  grep -qF "$n" <<< "$DELETED_ROW85" || missing="$missing dropDeletedSessionRow 缺 $n"
done
grep -qF 'BannerLevel.ERROR' <<< "$DELETED_ROW85" && missing="$missing 收到删除帧弹了 ERROR 横幅（§2.1 要求 INFO 不弹错误）"
grep -qF 'internal fun deletedFrameSessionId(id: String?): String?' "$REPO/app/src/main/java/dev/pi/hub/StreamEnd.kt" 2>/dev/null ||
  missing="$missing StreamEnd.kt 缺 deletedFrameSessionId（帧 id 口径没有可测的出口）"
DELETED_TEST85="$HUB_TESTS/SessionDeletedTest.kt"
for a in 'session_deleted 帧缺 id 不动手' 'session_deleted 命中摘行' 'session_deleted 不命中返回同一实例' '已删除文案与流结束路径同一份'; do
  grep -qF "$a" "$DELETED_TEST85" 2>/dev/null || missing="$missing SessionDeletedTest 缺「$a」用例"
done
n_del85=0
[ -f "$DELETED_TEST85" ] && n_del85=$(grep -c '@Test' "$DELETED_TEST85")
[ "${n_del85:-0}" -ge 4 ] || missing="$missing SessionDeletedTest @Test=$n_del85<4"
if [ -z "$missing" ]; then
  pass "#85 SSE session_deleted 分支（摘行 + 抽屉刷新 + 正打开着回空视图，INFO 文案复用、不重连；StreamEndTest 之外另有 SessionDeletedTest $n_del85 条）"
else
  fail "#85 session_deleted 消费缺:$missing"
fi

# ---------- #86 dispatch-r8 lane A2：长会话可见的「压缩前历史」只读入口 ----------
#     口径（PLAN §2 A2 第 3 条 + 父会话 2026-12-14 授权）：抽屉会话长按菜单一行「压缩前历史」+
#     一个只读 Dialog（LazyColumn 展示原始条目，含加载/空/错误态）；**只读**、打开时才拉一次、
#     `nextSince` 续页靠用户点按钮，**不**开轮询/定时器、不碰主聊天窗口与刻度。
#     阴性控制（实测见 dispatch-r8/A2.md）：a) 删掉 `SheetAction("压缩前历史")` 那一行 ⇒ 本判据红。
ENTRIES_DLG86=$(awk '/^private fun SessionEntriesDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
ENTRIES_OPEN86=$(awk '/fun openSessionEntries\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
ENTRIES_MORE86=$(awk '/fun loadMoreSessionEntries\(\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
missing=""
grep -qF 'SheetAction(t("ui.preCompactHistory")) { vm.openSessionEntries(id) }' "$UI_MAIN" ||
  missing="$missing 会话内菜单没有「压缩前历史」入口"
grep -qF 'st.sessionEntries?.let { entries ->' "$UI_MAIN" || missing="$missing MainScreen 没挂只读 Dialog（有状态但没入口=死代码）"
grep -qF 'SessionEntriesDialog(' "$UI_MAIN" || missing="$missing MainScreen 没渲染 SessionEntriesDialog"
grep -qF 'onLoadMore = { vm.loadMoreSessionEntries() }' "$UI_MAIN" || missing="$missing Dialog 没接「加载后续条目」（nextSince 无处用）"
grep -qF 'onDismiss = { vm.closeSessionEntries() }' "$UI_MAIN" || missing="$missing Dialog 没接关闭"
[ -n "$ENTRIES_DLG86" ] || missing="$missing 抽不到 Ui.SessionEntriesDialog 函数体"
grep -qF 'LazyColumn(' <<< "$ENTRIES_DLG86" || missing="$missing Dialog 没有列表（原始条目无处展示）"
grep -qF 'view.loading' <<< "$ENTRIES_DLG86" || missing="$missing Dialog 没有加载态"
grep -qF 'view.error != null' <<< "$ENTRIES_DLG86" || missing="$missing Dialog 没有错误态"
grep -qF 'view.entries.isEmpty()' <<< "$ENTRIES_DLG86" || missing="$missing Dialog 没有空态"
for n in 'prompt(' 'send(' 'abort(' 'startSse(' 'LaunchedEffect(' 'delay(' 'ScheduledExecutor' 'vm.'; do
  grep -qF "$n" <<< "$ENTRIES_DLG86" && missing="$missing 只读 Dialog 里出现 $n（不许写操作/轮询）"
done
[ -n "$ENTRIES_OPEN86" ] || missing="$missing 抽不到 VM.openSessionEntries"
grep -qF 'ensureApi().entries' "$VM" || missing="$missing VM 没有调 Api.entries（数据层没接）"
grep -qF 'loadEntriesPage(id, since = null)' <<< "$ENTRIES_OPEN86" || missing="$missing openSessionEntries 没拉首屏"
n_open86=$(grep -cF 'loadEntriesPage(' <<< "$ENTRIES_OPEN86")
[ "${n_open86:-0}" -eq 1 ] || missing="$missing openSessionEntries 里 loadEntriesPage 出现 $n_open86 次（打开只许拉一次）"
[ -n "$ENTRIES_MORE86" ] || missing="$missing 抽不到 VM.loadMoreSessionEntries"
grep -qF 'val cursor = view.nextSince ?: return' <<< "$ENTRIES_MORE86" || missing="$missing 续页没吃 nextSince"
grep -qF 'loadEntriesPage(view.sessionId, since = cursor)' <<< "$ENTRIES_MORE86" || missing="$missing 续页没带游标"
for n in 'while (' 'delay(' 'repeat(' 'startSse('; do
  grep -qF "$n" <<< "$ENTRIES_MORE86" && missing="$missing loadMoreSessionEntries 里出现 $n（续页不许轮询/重连）"
done
grep -qF 'mergeEntries(' "$VM" || missing="$missing VM 没用 mergeEntries 合并（同 entryId 覆盖没接线）"
if [ -z "$missing" ]; then
  pass "#86 长会话可见的「压缩前历史」只读入口（会话内菜单 + 只读 Dialog，打开拉一次 / nextSince 续页，不写不轮询）"
else
  fail "#86 压缩前历史入口缺:$missing"
fi

# ---------- #87 dispatch-r10 lane A1：非当前会话的 session_deleted 不被 currentId 早退吞掉 ----------
#   缺陷（实测 dispatch-r10/A1.md）：applyEvent 在 `flushPendingDeltas()` 之后紧接着
#   `if (_state.value.currentId != id) return`，`session_deleted` 只在最后的 `when (type)` 里有分支
#   ⇒ 「别的客户端删了我没打开的那条」整帧被吞，抽屉行只能等 20 s 列表刷新（dropDeletedSessionRow 走不到）。
#   口径：`session_added` / `session_deleted` 是**全局**会话帧，判据 `isGlobalSessionFrame`；
#   分流顺序 = `flushPendingDeltas()`（屏障）之后、`currentId` 早退之前；删除帧只摘行 + INFO 提示，
#   体内不得 stopSse/newChat/startSse（不停止当前流、不 newChat、不重连）。
#   谓词按行号比较（awk 抽函数体，禁全文件 grep）。
#   阴性控制（实测见 dispatch-r10/A1.md）：a) true 集合删掉 session_deleted ⇒ 本判据红 + StreamEndTest 红；
#   b) 分流挪到 early-return 之后 ⇒ 顺序断言红；c) dropDeletedSessionRow 里加 stopSse( ⇒ 只摘行断言红。
STREAM_END_KT87="$REPO/app/src/main/java/dev/pi/hub/StreamEnd.kt"
APPLY_EVENT87=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
DELETED_ROW87=$(awk '/private fun dropDeletedSessionRow\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
GLOBAL_FN87=$(awk '/internal fun isGlobalSessionFrame\(/{b=1;c=0} b{print; c++} c>=4{exit}' "$STREAM_END_KT87" 2>/dev/null)
missing=""
# 行号取值不走 `grep | head`：pipefail 下 grep 命中即退出会拿 SIGPIPE(141) 把整条 pipeline 判失败。
line_of() { awk -v pat="$1" 'index($0, pat) { print NR; exit }' <<< "$2"; }
EV_LINE87=$(line_of 'if (isGlobalSessionFrame(type))' "$APPLY_EVENT87")
EARLY_LINE87=$(line_of 'if (_state.value.currentId != id) return' "$APPLY_EVENT87")
FLUSH_LINE87=$(line_of 'flushPendingDeltas()' "$APPLY_EVENT87")
ADDED_LINE87=$(line_of 'if (type == ProtocolConst.EVENT_SESSION_ADDED) {' "$APPLY_EVENT87")
[ -n "$APPLY_EVENT87" ] || missing="$missing 抽不到 VM.applyEvent 函数体"
[ -n "$GLOBAL_FN87" ] || missing="$missing StreamEnd.kt 缺 isGlobalSessionFrame（全局帧口径没有可测出口）"
grep -qF '"session_added"' <<< "$GLOBAL_FN87" || missing="$missing isGlobalSessionFrame 的 true 集合缺 session_added"
grep -qF '"session_deleted"' <<< "$GLOBAL_FN87" || missing="$missing isGlobalSessionFrame 的 true 集合缺 session_deleted（真删帧不算全局 ⇒ 回到旧形状）"
[ -n "$EV_LINE87" ] || missing="$missing applyEvent 没有按 isGlobalSessionFrame(type) 分流全局帧"
[ -n "$EARLY_LINE87" ] || missing="$missing 抽不到 applyEvent 的 currentId 早退行"
[ -n "$FLUSH_LINE87" ] || missing="$missing 抽不到 applyEvent 的 flushPendingDeltas 屏障行"
[ -n "$ADDED_LINE87" ] || missing="$missing applyEvent 丢了 session_added 的全局特判"
if [ -n "$EV_LINE87" ] && [ -n "$EARLY_LINE87" ]; then
  [ "$EV_LINE87" -lt "$EARLY_LINE87" ] ||
    missing="$missing 全局帧分流在 currentId 早退之后（第 $EV_LINE87 行 vs 早退第 $EARLY_LINE87 行 ⇒ 整帧被吞）"
fi
if [ -n "$EV_LINE87" ] && [ -n "$FLUSH_LINE87" ]; then
  [ "$FLUSH_LINE87" -lt "$EV_LINE87" ] ||
    missing="$missing 全局帧分流跑到了 flushPendingDeltas 屏障之前（第 $EV_LINE87 行 vs 屏障第 $FLUSH_LINE87 行）"
fi
if [ -n "$ADDED_LINE87" ] && [ -n "$EARLY_LINE87" ]; then
  [ "$ADDED_LINE87" -lt "$EARLY_LINE87" ] || missing="$missing session_added 的全局特判跑到 currentId 早退之后"
fi
# 分流块的落点必须贴在那个 if 里（复核 P2-3）：旧写法在全函数体上 grep，把 when(type) 里的残留兜底
# 分支也算命中 ⇒ 分流块改成调别的函数时仍会假绿。只抽「分流行 → 早退行」这一段。
DISPATCH_BLOCK87=""
if [ -n "$EV_LINE87" ] && [ -n "$EARLY_LINE87" ] && [ "$EV_LINE87" -lt "$EARLY_LINE87" ]; then
  DISPATCH_BLOCK87=$(sed -n "${EV_LINE87},${EARLY_LINE87}p" <<< "$APPLY_EVENT87")
fi
grep -qF 'onSessionDeleted(e)' <<< "${DISPATCH_BLOCK87:-}" || missing="$missing 全局分流的落点不是 onSessionDeleted(e)"
[ -n "$DELETED_ROW87" ] || missing="$missing 抽不到 VM.dropDeletedSessionRow 函数体"
for n in 'stopSse(' 'newChat(' 'startSse('; do
  grep -qF "$n" <<< "$DELETED_ROW87" && missing="$missing dropDeletedSessionRow 里出现 $n（非当前会话被删不许停流/回空视图/重连）"
done
for n in 'removeSessionRow(st.sessions, id)' 'STREAM_END_TEXT_DELETED' 'remainingSessionTotal(st.sessionsTotal)'; do
  grep -qF "$n" <<< "$DELETED_ROW87" || missing="$missing dropDeletedSessionRow 缺 $n"
done
grep -qF '全局会话帧只有新增与删除两类' "$HUB_TESTS/StreamEndTest.kt" 2>/dev/null ||
  missing="$missing StreamEndTest 缺「全局会话帧只有新增与删除两类」用例"
for a in '摘行命中连带顺序表同步' '摘行计数与列表同源且停在零'; do
  grep -qF "$a" "$HUB_TESTS/SessionDeletedTest.kt" 2>/dev/null || missing="$missing SessionDeletedTest 缺「$a」用例"
done
if [ -z "$missing" ]; then
  pass "#87 全局会话帧（isGlobalSessionFrame）在 currentId 早退之前、flush 屏障之后分流 session_deleted（行 $EV_LINE87 < 早退 $EARLY_LINE87，屏障 $FLUSH_LINE87），dropDeletedSessionRow 只摘行不碰流"
else
  fail "#87 session_deleted 全局分流缺:$missing"
fi

# ---------- #88 dispatch-r11 lane H1：工作区 prefs 按主机分域 + 反向校验兜底 ----------
#   缺陷（实测 dispatch-r11/H1.md）：`prefs.workspaces` / `prefs.knownCwds` / `prefs.hiddenWorkspaces` 都是
#   **全局键**（Api.kt），切主机后上一台的路径仍灌进 `orderWorkspaces` 的候选集 ⇒ 抽屉里出现另一台主机的
#   工作区；切主机归零清单 `HostSwitch.kt#HOST_SCOPED_RESETS` 只清 UiState，清不到 prefs。
#   口径（PLAN dispatch-r11 §2「反向校验守卫」冻结）：prefs 三键改 `.<hostId>`（`PrefsKeys.scoped` +
#   `shouldReadLegacy`，只在单主机时回落 legacy 全局键；判空用「键是否存在」而不是空值 —— 删光工作区不许
#   把 legacy 读回来）；`orderWorkspaces` 体内调 `reverseWorkspaceCheck`（HostScope.kt 纯函数）并传
#   `serverWorkspacesSupported`（只在 `/v1/workspaces` 真回 200 时为真，404/断网/刷新失败为 false），
#   该标志在 `selectHost` 归零；custom 与 activeCwd 不裁。
#   阴性控制（实测见 dispatch-r11/H1.md）：a) 去掉可信证据面守卫 ⇒ 本判据 + WorkspaceHostScopeTest
#   「serverOk=false 时别机的弱证据一律不裁」红；b) 连 custom 一起裁 ⇒ 本判据 + 单测「custom 保存项…不裁」红；
#   c) 键改回全局（`p.getString("workspaces")`）⇒ 本判据的分域键断言红。
WS_HOST88="$REPO/app/src/main/java/dev/pi/hub/HostScope.kt"
HOST_SWITCH88="$REPO/app/src/main/java/dev/pi/hub/HostSwitch.kt"
prop_body88() { awk -v p="var $1" 'index($0,p){b=1} b && /^$/{exit} b' "$API"; }
fn_body_between88() { awk -v n="$1" -v x="$2" 'index($0,"fun " n "("){b=1} b{print} b && index($0,"fun " x "("){exit}' "$3"; }
missing=""
# ① 三个属性：读写都走分域（getter = 分域读侧 helper，setter = identityKey），且不残留全局键字面量
for base in workspaces hiddenWorkspaces knownCwds; do
  body=$(prop_body88 "$base")
  if [ -z "$body" ]; then missing="$missing 抽不到 Api.$base 属性体"; continue; fi
  grep -qF "identityKey(\"$base\")" <<< "$body" ||
    missing="$missing Api.$base setter 没走 identityKey（键改回全局 ⇒ 双主机继续串台）"
  if ! grep -qF "get() = scopedLines(\"$base\")" <<< "$body"; then
    grep -qF "get() = scopedPathSet(\"$base\")" <<< "$body" ||
      missing="$missing Api.$base getter 没走分域读侧 helper（scopedLines/scopedPathSet）"
  fi
  for bad in "p.getString(\"$base\"" "p.getStringSet(\"$base\"" "putString(\"$base\"" "putStringSet(\"$base\""; do
    grep -qF "$bad" <<< "$body" && missing="$missing Api.$base 还有全局键读写：$bad"
  done
done
# ② 读侧 helper：R6 起薄委托到统一落点 HostPrefs.kt（HostScopedPrefs），回落/判空/迁移在那边核
grep -qF 'private fun scopedLines(base: String): List<String> = scoped.lines(base)' "$API" ||
  missing="$missing Api.scopedLines 没委托给 HostScopedPrefs.lines（分域唯一落点丢了）"
grep -qF 'private fun scopedPathSet(base: String): Set<String> = scoped.pathSet(base)' "$API" ||
  missing="$missing Api.scopedPathSet 没委托给 HostScopedPrefs.pathSet"
HOSTPREFS88="$REPO/app/src/main/java/dev/pi/hub/HostPrefs.kt"
[ -f "$HOSTPREFS88" ] || missing="$missing 缺 HostPrefs.kt（按主机分域唯一落点）"
if [ -f "$HOSTPREFS88" ]; then
  for nm88 in raw pathSet; do
    body=$(awk -v n="fun $nm88(" 'index($0,n){b=1} b{print} b && /^    }$/{exit}' "$HOSTPREFS88")
    if [ -z "$body" ]; then missing="$missing 抽不到 HostScopedPrefs.$nm88（prefs 分域读侧丢了）"; continue; fi
    grep -qF 'PrefsKeys.shouldReadLegacy(' <<< "$body" ||
      missing="$missing HostScopedPrefs.$nm88 缺 shouldReadLegacy（单主机 legacy 回落口径）"
    grep -qF 'kv.contains(' <<< "$body" ||
      missing="$missing HostScopedPrefs.$nm88 判空没用键存在性（删光工作区会把 legacy 读回来）"
  done
  body=$(awk -v n="fun migrateLegacyString(" 'index($0,n){b=1} b{print} b && /^    }$/{exit}' "$HOSTPREFS88")
  grep -qF 'PrefsKeys.shouldMigrateLegacy(' <<< "$body" ||
    missing="$missing HostScopedPrefs 缺 legacy→首个主机迁移（加第二台主机后老工作区会丢）"
fi
# ③ orderWorkspaces 只接线：体内调反向校验纯函数并传可信证据面标志
ORDER_WS88=$(awk 'index($0,"fun orderWorkspaces("){b=1} b{print} b && index($0,"fun workspaceSessionIds("){exit}' "$VM")
if [ -z "$ORDER_WS88" ]; then
  missing="$missing 抽不到 VM.orderWorkspaces 函数体"
else
  grep -qF 'reverseWorkspaceCheck(' <<< "$ORDER_WS88" ||
    missing="$missing orderWorkspaces 没调反向校验纯函数（候选集不设防）"
  grep -qF 'serverWorkspacesSupported = serverWorkspacesSupported' <<< "$ORDER_WS88" ||
    missing="$missing orderWorkspaces 没把 serverWorkspacesSupported 传下去（守卫失效）"
fi
# ④ 纯函数本体：两道守卫 + custom 不裁
REV88=$(awk 'index($0,"fun reverseWorkspaceCheck("){b=1} b{print} b && /^}$/{exit}' "$WS_HOST88" 2>/dev/null)
if [ -z "$REV88" ]; then
  missing="$missing HostScope.kt 抽不到 reverseWorkspaceCheck（反向校验没有可测出口）"
else
  grep -qF 'if (!serverWorkspacesSupported) return candidates' <<< "$REV88" ||
    missing="$missing reverseWorkspaceCheck 缺「404/离线一律不裁」守卫"
  grep -qF 'if (sessionCwds.isEmpty() && serverCwds.isEmpty()) return candidates' <<< "$REV88" ||
    missing="$missing reverseWorkspaceCheck 缺「本机没有可信证据面不裁」守卫"
  grep -qF 'it in custom' <<< "$REV88" ||
    missing="$missing reverseWorkspaceCheck 会把 custom 保存项一起裁（手建未聊的工作区会消失）"
fi
# ⑤ 可信证据面的来源与归零
grep -qF 'WorkspacesPage(emptyList(), supported = false)' "$API" ||
  missing="$missing Api.workspaces 的 404 分支没把 supported 置 false（老服务端会被当成证据面）"
grep -qF 'WorkspacesPage(out, supported = true)' "$API" ||
  missing="$missing Api.workspaces 成功分支没把 supported 置 true"
grep -qF '"serverWorkspacesSupported = false"' "$HOST_SWITCH88" ||
  missing="$missing HostSwitch.kt#HOST_SCOPED_RESETS 没登记 serverWorkspacesSupported"
SELECT_HOST88=$(vm_fn_body selectHost)
if [ -z "$SELECT_HOST88" ]; then
  missing="$missing 抽不到 selectHost 函数体"
else
  grep -qF 'serverWorkspacesSupported = false' <<< "$SELECT_HOST88" ||
    missing="$missing selectHost 没归零 serverWorkspacesSupported（上一台的回过 200 会拿去裁新主机）"
fi
# ⑥ 单测矩阵在册
HOST_SCOPE_TEST88="$HUB_TESTS/WorkspaceHostScopeTest.kt"
[ -f "$HOST_SCOPE_TEST88" ] || missing="$missing 缺单测 WorkspaceHostScopeTest.kt"
for a in 'serverOk=false 时别机的弱证据一律不裁' 'serverOk=true 且本机有证据时裁掉别机的弱证据' \
         'serverOk=true 但本机没有可信证据面时不裁' 'custom 保存项没有会话也不裁' \
         'shouldReadLegacy 只在单主机且本机键缺失时回落' '三个工作区键都带 hostId 后缀'; do
  grep -qF "$a" "$HOST_SCOPE_TEST88" 2>/dev/null || missing="$missing 单测缺「$a」用例"
done
# ⑦ 追加锚点（复核 P1）：legacy 全局键 → 首个主机分域键的一次性迁移必须在场
#    不加的话，加第二台主机后第一台的老工作区/knownCwds/隐藏项永久看不到（升级即丢数据）。
# R6 起唯一落点在 HostPrefs.kt：raw 走 migrateLegacyString，pathSet 体内内联；两处都要有 shouldMigrateLegacy
for nm88 in raw pathSet; do
  body=$(awk -v n="fun $nm88(" 'index($0,n){b=1} b{print} b && /^    }$/{exit}' "$HOSTPREFS88")
  if [ "$nm88" = "raw" ]; then
    body="$body$(awk -v n="fun migrateLegacyString(" 'index($0,n){b=1} b{print} b && /^    }$/{exit}' "$HOSTPREFS88")"
  fi
  grep -qF 'shouldMigrateLegacy(' <<< "$body" ||
    missing="$missing HostScopedPrefs.$nm88 缺 legacy→首个主机迁移（加第二台主机后老工作区会丢）"
done
grep -qF 'fun shouldMigrateLegacy(' "$REPO/app/src/main/java/dev/pi/hub/PrefsKeys.kt" ||
  missing="$missing PrefsKeys 缺 shouldMigrateLegacy 纯函数"
grep -qF '首个主机、本机键缺失、legacy 有值时才迁移' "$HUB_TESTS/PrefsKeyTest.kt" 2>/dev/null ||
  missing="$missing PrefsKeyTest 缺迁移判定用例"
if [ -z "$missing" ]; then
  pass "#88 工作区按主机分域（prefs 三键 .<hostId> + 单主机回落 legacy）+ 反向校验守卫（serverWorkspacesSupported 门控，custom/activeCwd 不裁，切主机归零；WorkspaceHostScopeTest 6 组矩阵）"
else
  fail "#88 工作区主机归属缺:$missing"
fi

# ---------- #89 android-jump-refresh-r1 F1：I-1「↑ 最早」= 消息区顶部浮动 pill（真悬浮 R3′） ----------
#   需求（TODO-2026-12-15 §0e / PLAN F1）：原顶部占位整条把正文往下推；改成 Box 叠层里的浮动 pill：
#   `.align(Alignment.TopCenter).padding(top = 12.dp)`、外框不 fillMaxWidth（只有胶囊吃事件）、
#   标记块在 LazyColumn 之后（不再是外层 Column 直接子项、行容器零高）；显隐由 jumpControlsVisibility 的
#   showOldest 决定（不再只看 historyTruncated）；vm.loadOldest / 置灰 / 超门文案语义保持。
#   谓词用 awk 抽 MessageList 函数体（标记行 → 下一个 intent 标记），禁全文件 grep。
#   阴性控制（实测见 android-jump-refresh-r1/A.md）：a) 把 I-1 改回 fillMaxWidth 占位整条 ⇒ 本条红。
ML_BODY89=$(awk 'index($0,"private fun MessageList("){b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
OLDEST89=$(awk 'index($0,"// intent:I-1"){b=1} b && (index($0,"// intent:I-2") || index($0,"// intent:I-5")){exit} b{print}' <<< "$ML_BODY89")
missing=""
[ -n "$ML_BODY89" ] || missing="$missing 抽不到 MessageList 函数体"
if [ -z "$OLDEST89" ]; then
  missing="$missing MessageList 体内找不到 // intent:I-1 标记块"
else
  for bad in 'Alignment.BottomStart' 'Alignment.BottomEnd' 'Alignment.BottomCenter'; do
    grep -qF "$bad" <<< "$OLDEST89" && missing="$missing I-1 块里还有底部锚点 $bad（上意图贴底 = 违反 R1）"
  done
  grep -qF 'Alignment.TopCenter' <<< "$OLDEST89" ||
    missing="$missing I-1 块不是 TopCenter 顶部锚点"
  grep -qF '.align(Alignment.TopCenter)' <<< "$OLDEST89" ||
    missing="$missing I-1 块没走 .align(Alignment.TopCenter) 浮动落点"
  grep -qF 'fillMaxWidth()' <<< "$OLDEST89" &&
    missing="$missing I-1 块又用 fillMaxWidth()（外框整条会拦手势 / 占满整行）"
  grep -qF 'Modifier.fillMaxWidth().padding(12.dp)' <<< "$OLDEST89" &&
    missing="$missing I-1 块退回旧顶部占位整条（fillMaxWidth + 12dp）"
  grep -qF 'st.messages.isNotEmpty() && st.historyTruncated' <<< "$OLDEST89" &&
    missing="$missing I-1 的可见性又退回只看 st.historyTruncated（不走 jumpControlsVisibility）"
  grep -qF 'if (jumpVisibility.showOldest)' <<< "$OLDEST89" ||
    missing="$missing I-1 的显隐没走 jumpControlsVisibility 结果（showOldest）"
  grep -qF 'jumpControlsVisibility(' <<< "$ML_BODY89" ||
    missing="$missing MessageList 没调 jumpControlsVisibility（显隐判据没有单一出口）"
  grep -qF 'vm.loadOldest()' <<< "$OLDEST89" ||
    missing="$missing I-1 块丢了 vm.loadOldest() 点击动作"
  grep -qF 'enabled = !st.loadingOldest && !st.loadingMoreHistory && overGate == null' <<< "$OLDEST89" ||
    missing="$missing I-1 的置灰语义被改了"
  grep -qF 'st.oldestOverGateNote' <<< "$OLDEST89" ||
    missing="$missing I-1 丢了超门负缓存（oldestOverGateNote 置灰原因）"
  grep -qF 'ui.jumpOldest' <<< "$OLDEST89" || missing="$missing I-1 块里没有「↑ 最早」控件"
fi
# 真悬浮：标记块必须在当前位置的列表 LazyColumn 之后（不在外层 Column 直接子项 / 不再占位）
L89_MARK=$(grep -n -F '// intent:I-1' <<< "$ML_BODY89" | head -1 | cut -d: -f1)
L89_LAZY=$(grep -n -F 'LazyColumn(' <<< "$ML_BODY89" | head -1 | cut -d: -f1)
if [ -n "$L89_MARK" ] && [ -n "$L89_LAZY" ]; then
  [ "$L89_MARK" -gt "$L89_LAZY" ] ||
    missing="$missing I-1 标记块仍在 LazyColumn 之前（顶部占位整条未删）"
else
  missing="$missing 抽不到 I-1 标记或 LazyColumn 行号"
fi
[ "$(grep -cF '// intent:I-1' "$UI_MAIN")" -eq 1 ] ||
  missing="$missing Ui.kt 的 // intent:I-1 标记应恰好 1 处（实测 $(grep -cF '// intent:I-1' "$UI_MAIN")）"
# 全文件的「↑ 最早」**文案字面量**只剩 MessageList 里这一行（只数带引号的字面量，注释不算）。
[ "$(grep -cF 't("ui.jumpOldestShort")' "$UI_MAIN")" -eq 1 ] ||
  missing="$missing 「↑ 最早」文案键出现 $(grep -cF 't("ui.jumpOldestShort")' "$UI_MAIN") 处（应只剩 MessageList 顶部浮动 pill 这一处）"
if [ -z "$missing" ]; then
  pass "#89 I-1「↑ 最早」= 消息区顶部浮动 pill（TopCenter + top 12dp，无 fillMaxWidth/底部锚点，在 LazyColumn 之后叠加；显隐由 jumpControlsVisibility.showOldest 裁决；vm.loadOldest/置灰/超门语义未改）"
else
  fail "#89 I-1 落点缺:$missing"
fi

# ---------- #90 client-intent-r1 lane L-A：`收起本轮`（意图 I-5）left × center pill + 原子三步 ----------
#   缺陷（实测见 client-intent-r1/L-A.md）：收起入口只有组头（本轮顶部）与组尾「收起过程」（本轮底部），
#   用户读到本轮**中间**必须先翻到一端才能收。
#   mobile-ux-r1 契约 B 改写槽位谓词（意图/编号不变）：bottom × start → left × center（CenterStart）。
#   口径（INTENT.md §3 冻结 / PLAN §2.3）：可见性由纯函数 `collapseRunVisibility`（不看 streaming）裁决；
#   点击动作**原子三步** = 取消在途逐组补偿（expandJob）→ 本轮**所有**过程组写折叠（collapsedTurns[turnKey]
#   + expandedGroups[key]=false，与 toggleGroup 同一张表）→ 一次性 `scrollToItem(collapseRunLanding(...), 0)`
#   回锚（只用 index 口径，不 animate）。**不是**逐组 `toggleGroup` 循环（那是 I-3 的通道，整轮重排下无意义）。
#   阴性控制（实测见 L-A.md）：b) 用 `runGroups.forEach { toggleGroup(...) }` 代替整轮一次收起 ⇒ 本条红。
ML_BODY90="$ML_BODY89"
PILL90=$(awk 'index($0,"// intent:I-5"){b=1} b{print} b && index($0,"Text(\"收起本轮\""){exit}' <<< "$ML_BODY90")
RCI90="$REPO/app/src/main/java/dev/pi/hub/RunCollapse.kt"
RCT90="$HUB_TESTS/RunCollapseTest.kt"
missing=""
if [ -z "$PILL90" ]; then
  missing="$missing MessageList 体内抽不到 // intent:I-5 的 pill 块"
else
  grep -qF '.align(Alignment.CenterStart)' <<< "$PILL90" ||
    missing="$missing pill 不在 left × center（mobile-ux-r1 契约 B：I-5 槽位冻结）"
  for bad in 'Alignment.TopStart' 'Alignment.TopCenter' 'Alignment.TopEnd'; do
    grep -qF "$bad" <<< "$PILL90" && missing="$missing pill 混到顶部锚点 $bad（与 I-1 同槽 = 违反 R2）"
  done
  grep -qF 'if (showCollapseRun)' <<< "$PILL90" ||
    missing="$missing pill 的显隐没走 collapseRunVisibility 的结果（showCollapseRun）"
  grep -qF 'expandJob.value?.cancel()' <<< "$PILL90" ||
    missing="$missing 动作第①步丢了（没取消在途的逐组补偿）"
  grep -qF 'collapsedTurns[turnKey] = true' <<< "$PILL90" ||
    missing="$missing 动作第②步丢了（没把本轮记成已折叠 ⇒ ProcessExpand 会再弹开）"
  grep -qF 'expandedGroups[it.key] = false' <<< "$PILL90" ||
    missing="$missing 动作第②步没把本轮**所有**过程组写折叠"
  grep -qF 'collapseRunLanding(' <<< "$PILL90" ||
    missing="$missing 动作第③步丢了回锚纯函数 collapseRunLanding（落点由列表自己决定 = R4 违反）"
  # 复核 P1-2：只断言「调了纯函数」不够 —— 两个实参对调后 `turnLastIndex < turnFirstIndex` ⇒ 恒返回 null
  # ⇒ 回锚静默失效而全门全绿（reviewer 变异 e 实测）。所以实参口径也要钉（§3.3 的底部端/顶部端）。
  grep -qF 'turnFirstIndex = range.first,' <<< "$PILL90" ||
    missing="$missing 回锚实参错：turnFirstIndex 必须是本轮在 reversed 里的**最小** index（底部/最新端 = range.first）"
  grep -qF 'turnLastIndex = range.second,' <<< "$PILL90" ||
    missing="$missing 回锚实参错：turnLastIndex 必须是本轮在 reversed 里的**最大** index（顶部/最旧端 = range.second）"
  grep -qF 'scrollToItem(target, 0)' <<< "$PILL90" ||
    missing="$missing 回锚不是一次性 scrollToItem(target, 0)"
  grep -qF 'animateScrollToItem' <<< "$PILL90" &&
    missing="$missing 回锚用了 animateScrollToItem（只许一次性 scrollToItem）"
  grep -qF 'toggleGroup(' <<< "$PILL90" &&
    missing="$missing pill 用逐组 toggleGroup 循环代替整轮一次收起（整轮重排下逐组补偿无意义）"
  grep -qF 'contentDescription = Strings.t("ui.collapseRunProcess")' <<< "$PILL90" ||
    missing="$missing pill 缺无障碍描述「收起本轮过程」"
  # 三步顺序：取消补偿 → 写折叠 → 回锚
  L90_CANCEL=$(grep -n -F 'expandJob.value?.cancel()' <<< "$PILL90" | head -1 | cut -d: -f1)
  L90_FOLD=$(grep -n -F 'collapsedTurns[turnKey] = true' <<< "$PILL90" | head -1 | cut -d: -f1)
  L90_LAND=$(grep -n -F 'collapseRunLanding(' <<< "$PILL90" | head -1 | cut -d: -f1)
  if [ -n "$L90_CANCEL" ] && [ -n "$L90_FOLD" ] && [ -n "$L90_LAND" ]; then
    [ "$L90_CANCEL" -lt "$L90_FOLD" ] || missing="$missing 三步顺序错：取消补偿排到了写折叠之后"
    [ "$L90_FOLD" -lt "$L90_LAND" ] || missing="$missing 三步顺序错：回锚排到了写折叠之前"
  fi
fi
# 事件源在 MessageList 体内：可见性纯函数 + 本轮 = 最后一条 turn + 本轮 index 区间（reverseLayout 口径）
grep -qF 'collapseRunVisibility(' <<< "$ML_BODY90" ||
  missing="$missing MessageList 没接 collapseRunVisibility（可见性判据没有单一出口）"
grep -qF 'buildTurns(st.messages).lastOrNull()?.first' <<< "$ML_BODY90" ||
  missing="$missing MessageList 里没取「本轮 = 最后一条 turn」"
grep -qF 'hits.first() to hits.last()' <<< "$ML_BODY90" ||
  missing="$missing MessageList 里没算本轮在列表里的 index 区间（首/末 index）"
# 纯函数本体与单测矩阵
for fn90 in 'internal fun collapseRunVisibility(' 'internal fun collapseRunLanding('; do
  grep -qF "$fn90" "$RCI90" 2>/dev/null || missing="$missing RunCollapse.kt 缺 $fn90"
done
grep -qF 'turnFirstIndex: Int,' "$RCI90" 2>/dev/null || missing="$missing collapseRunLanding 的入参不是 index 口径"
grep -qF 'visibleItemCount: Int,' "$RCI90" 2>/dev/null || missing="$missing collapseRunLanding 缺 visibleItemCount（视口口径）"
for bad90 in 'density' '.dp' 'heightPx' 'offsetPx'; do
  grep -qF "$bad90" "$RCI90" 2>/dev/null && missing="$missing RunCollapse.kt 出现像素/高度估算 $bad90（只许 index 口径）"
done
for a90 in '视口偏本轮底部时回到底部端' '视口偏本轮顶部时回到顶部端' '两侧等距时取底部端' \
           '整轮可见时取底部端' '没有可回锚的轮时返回 null' \
           '本轮有展开态过程组且视野在过程中部时显示收起本轮' '本轮没有展开态过程组时隐藏收起本轮' \
           '阴性控制_视野不在过程中部时也弹必红'; do
  grep -qF "$a90" "$RCT90" 2>/dev/null || missing="$missing RunCollapseTest 缺「$a90」用例"
done
if [ -z "$missing" ]; then
  pass "#90 I-5「收起本轮」= left × center 浮动 pill（collapseRunVisibility 裁决，不看 streaming）+ 原子三步（取消 expandJob → 本轮全部组写 collapsedTurns/expandedGroups → collapseRunLanding 一次性 scrollToItem）+ 纯函数/7 条单测在册"
else
  fail "#90 I-5 收起本轮缺:$missing"
fi

#   client-intent-r1 lane L-A 追加 #89/#90 后 = 102 条 PASS 行（fails=0 skips=0），最大编号 90。
#   mobile-ux-r1 lane L-A 追加 #91/#92 后 = 104 条 PASS 行（fails=0 skips=0），最大编号 92。
#   android-jump-refresh-r1 lane L-A 追加 #93/#94 后 = 106 条 PASS 行（fails=0 skips=0），最大编号 94。
API_KT91="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
VM_KT91="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
DR_KT91="$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt"
WI_KT91="$REPO/app/src/main/java/dev/pi/hub/WorkspaceInactive.kt"
WT_KT91="$HUB_TESTS/WorkspaceInactiveTest.kt"

# ---------- #91 mobile-ux-r1 契约 A：工作区「不活跃」标记（android 客户端） ----------
missing=""
grep -qF 'w.optBoolean("inactive", false)' "$API_KT91" ||
  missing="$missing Api 解析 /v1/workspaces 没有 inactive（旧服务端缺字段应默认 false）"
API_INACTIVE91=$(awk '/fun setWorkspaceInactive\(/{b=1} b{print} b && /^    }$/{exit}' "$API_KT91")
if [ -n "$API_INACTIVE91" ]; then
  # 端点路径改走生成契约 id（ProtocolPaths.path），旧字面量形态保留兼容。
  grep -qF 'req("/v1/workspaces/inactive", "POST"' <<< "$API_INACTIVE91" ||
    grep -qF 'req(ProtocolPaths.path("workspaces-inactive"), "POST"' <<< "$API_INACTIVE91" ||
    missing="$missing Api.setWorkspaceInactive 没发 POST /v1/workspaces/inactive"
  grep -qF 'body = JSONObject().put("path", path).put("inactive", inactive)' <<< "$API_INACTIVE91" ||
    missing="$missing Api.setWorkspaceInactive 请求体缺 {path, inactive}"
  grep -qF 'optInt("stopped"' <<< "$API_INACTIVE91" ||
    missing="$missing Api.setWorkspaceInactive 没解析响应 stopped"
  grep -qF 'optBoolean("inactive"' <<< "$API_INACTIVE91" ||
    missing="$missing Api.setWorkspaceInactive 没解析响应 inactive"
else
  missing="$missing 抽不到 Api.setWorkspaceInactive 函数体"
fi
grep -qF 'fun setWorkspaceInactive(' "$API_KT91" ||
  missing="$missing Api 缺 setWorkspaceInactive"
grep -qF 'fun setWorkspaceInactive(' "$VM_KT91" ||
  missing="$missing ViewModel 缺 setWorkspaceInactive"
SET_INACTIVE91=$(awk '/fun setWorkspaceInactive\(/{b=1} b{print} b && /^    }$/{exit}' "$VM_KT91")
if [ -n "$SET_INACTIVE91" ]; then
  grep -qF 'ensureApi().setWorkspaceInactive(' <<< "$SET_INACTIVE91" ||
    missing="$missing setWorkspaceInactive 没调用 Api.setWorkspaceInactive（没 POST）"
  grep -qF 'refreshServerWorkspaces(force = true)' <<< "$SET_INACTIVE91" ||
    missing="$missing setWorkspaceInactive 没强制刷新 workspaces"
  grep -qF 'refreshSessions(force = true)' <<< "$SET_INACTIVE91" ||
    missing="$missing setWorkspaceInactive 没刷新 sessions"
  grep -qF 'inactiveCwdFallback(' <<< "$SET_INACTIVE91" ||
    missing="$missing setWorkspaceInactive 标记后没清 activeCwd 回落"
  grep -qF 'newChat(' <<< "$SET_INACTIVE91" ||
    missing="$missing setWorkspaceInactive 没复用切新对话路径 newChat"
else
  missing="$missing 抽不到 ViewModel.setWorkspaceInactive 函数体"
fi
OPEN91=$(awk '/fun openSession\(session: SessionItem\)/{b=1} b{print} b && /^    }$/{exit}' "$VM_KT91")
if [ -n "$OPEN91" ]; then
  grep -qF 'inactiveWorkspacePathOf(' <<< "$OPEN91" ||
    missing="$missing openSession 没接自动复活判定 inactiveWorkspacePathOf"
  grep -qF 'setWorkspaceInactive(revivePath, inactive = false)' <<< "$OPEN91" ||
    missing="$missing openSession 打开 inactive 工作区会话前没 POST inactive:false"
  grep -qF '!= hostEpoch' <<< "$OPEN91" ||
    missing="$missing openSession 自动复活丢了世代校验"
else
  missing="$missing 抽不到 ViewModel.openSession 包装体（自动复活）"
fi
for fn91 in 'inactiveWorkspacePaths(' 'inactiveWorkspacePathOf(' 'inactiveCwdFallback('; do
  grep -qF "internal fun $fn91" "$WI_KT91" 2>/dev/null ||
    missing="$missing WorkspaceInactive.kt 缺纯函数 $fn91"
done
grep -qF 'InactiveHead' "$DR_KT91" ||
  missing="$missing DrawerRows 缺 InactiveHead 折叠段"
grep -qF 'it.workspace.inactive' "$DR_KT91" ||
  missing="$missing DrawerRows 没有按 workspace.inactive 收进折叠段"
grep -qF 'expanded = true' "$DR_KT91" ||
  missing="$missing DrawerRows 搜索非空时没有展开 inactive 段"
grep -qF 'ui.markedInactiveCount' "$UI_MAIN" ||
  missing="$missing Ui 缺「已标记不活跃」折叠段标题"
grep -qF 'ui.markInactive' "$UI_MAIN" ||
  missing="$missing Ui 缺「标记为不活跃」菜单项"
grep -qF 'ui.unmarkInactive' "$UI_MAIN" ||
  missing="$missing Ui 缺「取消不活跃标记」菜单项"
grep -qF 'vm.setWorkspaceInactive(' "$UI_MAIN" ||
  missing="$missing Ui 菜单没接 vm.setWorkspaceInactive"
# hiddenWorkspaces 保持原语义不动：纯前端隐藏的读写入口仍在
grep -qF 'fun hideWorkspace(path: String)' "$VM_KT91" &&
  grep -qF 'fun unhideWorkspace(path: String)' "$VM_KT91" &&
  grep -qF 'hidden = prefs.hiddenWorkspaces' "$VM_KT91" ||
  missing="$missing 现有 hiddenWorkspaces（纯前端隐藏）逻辑被改/删了"
for a91 in 'inactive 工作区收进折叠段且普通分组里不再出现'            'inactive 段展开后出现工作区头与会话行'            '搜索非空时 inactive 段自动展开且可搜到'            '打开已标记工作区的会话前返回需要复活的路径'            '标记不活跃后 activeCwd 回落到别的目录'            '旧服务端缺 inactive 字段时为 false 且不隐藏任何工作区'; do
  grep -qF "$a91" "$WT_KT91" 2>/dev/null || missing="$missing WorkspaceInactiveTest 缺「$a91」用例"
done
if [ -z "$missing" ]; then
  pass "#91 契约 A 工作区不活跃：Api inactive(缺省 false)+POST /v1/workspaces/inactive；VM 标记→回落 newChat→刷新 + openSession 先复活再打开；Ui 折叠段「已标记不活跃（N）」+菜单两项；hiddenWorkspaces 未动；单测在册"
else
  fail "#91 契约 A 工作区不活跃缺:$missing"
fi

# ---------- #92 mobile-ux-r1 契约 B：I-5「收起本轮」槽位移到 left × center ----------
PILL92=$(awk 'index($0,"// intent:I-5"){b=1} b{print} b && index($0,"Text(\"收起本轮\""){exit}' <<< "$ML_BODY90")
missing=""
[ -n "$PILL92" ] || missing="$missing MessageList 体内抽不到 // intent:I-5 的 pill 块"
if [ -n "$PILL92" ]; then
  grep -qF '.align(Alignment.CenterStart)' <<< "$PILL92" ||
    missing="$missing I-5 pill 不在 CenterStart（左缘垂直居中）"
  for bad92 in 'Alignment.BottomStart' 'Alignment.BottomEnd' 'Alignment.BottomCenter'                'Alignment.TopStart' 'Alignment.TopCenter' 'Alignment.TopEnd'; do
    grep -qF "$bad92" <<< "$PILL92" && missing="$missing I-5 pill 出现了已禁槽位 $bad92"
  done
  grep -qF '.padding(start = 12.dp)' <<< "$PILL92" ||
    missing="$missing I-5 pill 缺左内边距 12dp（padding start = 12.dp）"
  grep -qF 'Text(t("ui.collapseRun")' <<< "$PILL92" ||
    missing="$missing I-5 pill 文案「收起本轮」被改"
  grep -qF 'contentDescription = Strings.t("ui.collapseRunProcess")' <<< "$PILL92" ||
    missing="$missing I-5 pill 无障碍「收起本轮过程」被改"
fi
[ "$(grep -cF '// intent:I-5' "$UI_MAIN")" -eq 1 ] ||
  missing="$missing Ui.kt 的 // intent:I-5 标记应恰好 1 处（实测 $(grep -cF '// intent:I-5' "$UI_MAIN")）"
grep -qF 'collapseRunVisibility(' <<< "$ML_BODY90" ||
  missing="$missing MessageList 丢了 collapseRunVisibility 可见性判据"
grep -qF 'collapseRunLanding(' <<< "$ML_BODY90" ||
  missing="$missing MessageList 丢了 collapseRunLanding 回锚纯函数"
if [ -z "$missing" ]; then
  pass "#92 契约 B I-5：收起本轮 pill 落点 left × center（CenterStart + start 12dp，不在任何底部/顶部锚点）+ // intent:I-5 标记仍在 + 文案/无障碍/可见性/回锚未动"
else
  fail "#92 契约 B I-5 侧边槽位缺:$missing"
fi
# ---------- #93 android-jump-refresh-r1 F2+F3：I-2「↓ 最新」底部浮动 pill + 纯函数显隐判据 ----------
#   口径（PLAN §2.1/§2.2）：I-2 = Box 叠层里的 BottomCenter 浮动 pill（不 fillMaxWidth），文案「↓ 最新」，
#   contentDescription「回到最新」；点击重开跟随闸 `onUserScroll(ScrollPos(0, 0), movedTowardsNew = true)`
#   并一次性 `scrollToItem(0, 0)`（复用 jumping 抑制锚点 Restore）。R3′ 第③条：LazyColumn contentPadding
#   top/bottom 均 ≥ 56dp（正文能滚出胶囊）。F3：JumpControls.kt 纯函数 + 8 行真值表 + 2 条显式阴性控制。
#   阴性控制（实测见 android-jump-refresh-r1/A.md）：a) showLatest 改 true ⇒ 本条 + JumpControlsTest 必红。
PILL93=$(awk 'index($0,"// intent:I-2"){b=1} b && (index($0,"// intent:I-5") || index($0,"// intent:I-1")){exit} b{print}' <<< "$ML_BODY89")
JC93="$REPO/app/src/main/java/dev/pi/hub/JumpControls.kt"
JCT93="$HUB_TESTS/JumpControlsTest.kt"
missing=""
[ -n "$ML_BODY89" ] || missing="$missing 抽不到 MessageList 函数体"
if [ -z "$PILL93" ]; then
  missing="$missing MessageList 体内找不到 // intent:I-2 标记块"
else
  grep -qF '.align(Alignment.BottomCenter)' <<< "$PILL93" ||
    missing="$missing I-2 pill 不在 BottomCenter（下行意图必须锚底 = R1）"
  grep -qF 'Alignment.BottomCenter' <<< "$PILL93" || missing="$missing I-2 缺 BottomCenter 锚点"
  for bad93 in 'Alignment.TopStart' 'Alignment.TopCenter' 'Alignment.TopEnd'; do
    grep -qF "$bad93" <<< "$PILL93" && missing="$missing I-2 块出现顶部锚点 $bad93（下意图贴顶 = 违反 R1）"
  done
  grep -qF 'fillMaxWidth()' <<< "$PILL93" &&
    missing="$missing I-2 外框用了 fillMaxWidth()（只有胶囊自身可以吃事件）"
  grep -qF 'Text(t("subagent.jumpLatest")' <<< "$PILL93" ||
    missing="$missing I-2 pill 文案不是「↓ 最新」"
  grep -qF 'contentDescription = Strings.t("subagent.jumpLatestAria")' <<< "$PILL93" ||
    missing="$missing I-2 pill 缺无障碍描述「回到最新」"
  grep -qF 'gate.onUserScroll(ScrollPos(0, 0), movedTowardsNew = true)' <<< "$PILL93" ||
    missing="$missing I-2 点击没有重开跟随闸 onUserScroll(ScrollPos(0, 0), movedTowardsNew = true)"
  grep -qF 'scrollToItem(0, 0)' <<< "$PILL93" ||
    missing="$missing I-2 点击没有一次性 scrollToItem(0, 0)"
  grep -qF 'if (jumpVisibility.showLatest)' <<< "$PILL93" ||
    missing="$missing I-2 显隐没走 jumpControlsVisibility 结果（showLatest）"
fi
[ "$(grep -cF '// intent:I-2' "$UI_MAIN")" -eq 1 ] ||
  missing="$missing Ui.kt 的 // intent:I-2 标记应恰好 1 处（实测 $(grep -cF '// intent:I-2' "$UI_MAIN")）"
[ "$(grep -cF 't("subagent.jumpLatest")' "$UI_MAIN")" -eq 1 ] ||
  missing="$missing 「↓ 最新」文案键出现 $(grep -cF 't("subagent.jumpLatest")' "$UI_MAIN") 处（应恰好 1 处）"
# R3′ 第③条：LazyColumn contentPadding top/bottom ≥ 56dp（解析数字，不靠字面量整串）
CP93=$(grep -F 'contentPadding = PaddingValues(' <<< "$ML_BODY89" | head -1)
TOP93=$(sed -n 's/.*top *= *\([0-9][0-9]*\)\.dp.*/\1/p' <<< "$CP93")
BOT93=$(sed -n 's/.*bottom *= *\([0-9][0-9]*\)\.dp.*/\1/p' <<< "$CP93")
if [ -z "$TOP93" ] || [ "$TOP93" -lt 56 ]; then
  missing="$missing 消息列表 contentPadding top=${TOP93:-缺}dp（须 ≥ 56dp 让正文滚出胶囊）"
fi
if [ -z "$BOT93" ] || [ "$BOT93" -lt 56 ]; then
  missing="$missing 消息列表 contentPadding bottom=${BOT93:-缺}dp（须 ≥ 56dp 让正文滚出胶囊）"
fi
# F3：纯函数本体（无 Android 依赖）+ 真值表/阴性控制单测在册
if [ -f "$JC93" ]; then
  grep -qF 'internal fun jumpControlsVisibility(' "$JC93" ||
    missing="$missing JumpControls.kt 缺 internal fun jumpControlsVisibility("
  for arg93 in 'following: Boolean,' 'atBottom: Boolean,' 'direction: JumpDirection,'; do
    grep -qF "$arg93" "$JC93" || missing="$missing JumpControls.kt 缺入参 $arg93"
  done
  # 判据口径也钉住（用户 2026-12-18 方向口径）：离开贴底后只显示当前滚动方向那一边的胶囊。
  grep -qF 'val away = !following && !atBottom' "$JC93" ||
    missing="$missing JumpControls.kt 缺 away = !following && !atBottom"
  grep -qF 'showOldest = away && direction == JumpDirection.TowardOlder' "$JC93" ||
    missing="$missing JumpControls.kt 的 showOldest 不是 away && direction == TowardOlder（上滚才弹↑最早）"
  grep -qF 'showLatest = away && direction == JumpDirection.TowardNewer' "$JC93" ||
    missing="$missing JumpControls.kt 的 showLatest 不是 away && direction == TowardNewer（下滚才弹↓最新）"
  for ext93 in 'import androidx' 'import android'; do
    grep -qF "$ext93" "$JC93" && missing="$missing JumpControls.kt 引入了 Android 依赖（$ext93，应为纯函数）"
  done
else
  missing="$missing 缺 JumpControls.kt"
fi
if [ -f "$JCT93" ]; then
  for t93 in '贴底且跟随时两键都收起' '离开贴底但仍在跟随时两键都收起' \
             '离开贴底且往上滚时只显示最早' '离开贴底且往下滚时只显示最新' \
             '离开贴底但还没滚动过时两键都收起' \
             '阴性控制_不看方向离开贴底常住必红' '阴性控制_贴底时任何方向都不得弹任一键'; do
    grep -qF "$t93" "$JCT93" || missing="$missing JumpControlsTest 缺「$t93」用例"
  done
else
  missing="$missing 缺 JumpControlsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#93 I-2「↓ 最新」= 消息区底部浮动 pill（BottomCenter + bottom 12dp，无 fillMaxWidth/顶部锚点；点击 onUserScroll(ScrollPos(0,0),true) + scrollToItem(0,0)）+ LazyColumn contentPadding top/bottom ≥ 56dp + JumpControls 方向口径真值表/2 阴性控制单测在册"
else
  fail "#93 I-2 / 跳转控件缺:$missing"
fi

# ---------- #94 android-jump-refresh-r1 F4：抽屉排序行刷新键 + ViewModel.refreshDrawer ----------
#   口径（PLAN §3）：refreshDrawer(force = true) 同时 refreshServerWorkspaces(force = force) +
#   refreshSessions(force = force)（先 workspaces 再 sessions，避免 refreshSessions 里再发非 force 请求）；
#   抽屉「工作区」排序行加刷新 IconButton（size 32dp、enabled = !st.sessionsLoading、loading 转圈、
#   否则 Icons.Outlined.Refresh、contentDescription = "刷新会话列表"），MainScreen 接线
#   onRefreshDrawer = { vm.refreshDrawer() }；排序键语义（onCycleWorkspaceSort / workspaceSortMode）未改。
#   阴性控制（实测见 android-jump-refresh-r1/A.md）：b) refreshDrawer 只留 refreshSessions / 删刷新键 ⇒ 本条红。
VM_KT94="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
RD94=$(awk 'index($0,"fun refreshDrawer("){b=1} b{print} b && /^    }$/{exit}' "$VM_KT94")
SORT94=$(awk 'index($0,"onClick = onCycleWorkspaceSort"){b=1} b{print} b && index($0,"Icons.Outlined.Refresh"){exit}' "$UI_MAIN")
missing=""
if [ -z "$RD94" ]; then
  missing="$missing ViewModel.kt 抽不到 fun refreshDrawer( 函数体"
else
  grep -qF 'fun refreshDrawer(force: Boolean = true)' "$VM_KT94" ||
    missing="$missing refreshDrawer 默认值不是 force: Boolean = true（无参调用会退化成非强制刷新）"
  grep -qF 'refreshServerWorkspaces(force = force)' <<< "$RD94" ||
    missing="$missing refreshDrawer 没调 refreshServerWorkspaces(force = force)"
  grep -qF 'refreshSessions(force = force)' <<< "$RD94" ||
    missing="$missing refreshDrawer 没调 refreshSessions(force = force)"
  RD94_WS=$(grep -n -F 'refreshServerWorkspaces(force = force)' <<< "$RD94" | head -1 | cut -d: -f1)
  RD94_SES=$(grep -n -F 'refreshSessions(force = force)' <<< "$RD94" | head -1 | cut -d: -f1)
  if [ -n "$RD94_WS" ] && [ -n "$RD94_SES" ]; then
    [ "$RD94_WS" -lt "$RD94_SES" ] ||
      missing="$missing refreshDrawer 顺序错：refreshServerWorkspaces 应排在 refreshSessions 之前"
  fi
fi
grep -qF 'onRefreshDrawer: () -> Unit,' "$UI_MAIN" ||
  missing="$missing DrawerContent 缺参数 onRefreshDrawer: () -> Unit"
if [ -z "$SORT94" ]; then
  missing="$missing Ui.kt 排序行区域抽不到（onCycleWorkspaceSort → Icons.Outlined.Refresh）"
else
  grep -qF 'onClick = onCycleWorkspaceSort' <<< "$SORT94" ||
    missing="$missing 排序键 onClick = onCycleWorkspaceSort 被改"
  grep -qF 'Icons.Outlined.SwapVert' <<< "$SORT94" ||
    missing="$missing 排序键图标 SwapVert 被改"
  # drawer-toolbar-parity-r1：刷新键 onClick 改为「弹气泡 + onRefreshDrawer()」（意图不变：仍直连刷新）。
  grep -qF 'onRefreshDrawer()' <<< "$SORT94" ||
    missing="$missing 刷新键缺 onRefreshDrawer() 调用"
  grep -qF 'enabled = !st.sessionsLoading' <<< "$SORT94" ||
    missing="$missing 刷新键缺 enabled = !st.sessionsLoading（loading 期间禁用）"
  grep -qF 'Modifier.size(32.dp)' <<< "$SORT94" ||
    missing="$missing 刷新键缺 Modifier.size(32.dp)"
  grep -qF 'contentDescription = Strings.t("drawer.refresh")' <<< "$SORT94" ||
    missing="$missing 刷新键缺 contentDescription = Strings.t(\"drawer.refresh\")"
  grep -qF '"drawer.refresh" to "刷新会话列表"' "$STRINGS_ZH_KT" ||
    missing="$missing 刷新键 zh-CN 基准文案不是「刷新会话列表」"
  grep -qF 'CircularProgressIndicator' <<< "$SORT94" ||
    missing="$missing 刷新键缺 loading 转圈分支 CircularProgressIndicator"
  grep -qF 'Icons.Outlined.Refresh' <<< "$SORT94" ||
    missing="$missing 刷新键缺 Icons.Outlined.Refresh 图标"
fi
[ "$(grep -cF 'followingUi = gate.following' "$UI_MAIN")" -ge 6 ] ||
  missing="$missing followingUi = gate.following 同步点少于 6 处（改闸点漏同步会让跳转键显隐滞后）"
grep -qF 'onRefreshDrawer = { vm.refreshDrawer() }' "$UI_MAIN" ||
  missing="$missing MainScreen 没接线 onRefreshDrawer = { vm.refreshDrawer() }"
# 排序语义未被改
grep -qF 'val sortMode = st.workspaceSortMode' "$UI_MAIN" ||
  missing="$missing 排序模式真源 workspaceSortMode 被改"
grep -qF 'onClick = onCycleWorkspaceSort' "$UI_MAIN" ||
  missing="$missing 排序键 onCycleWorkspaceSort 被改/删除"
if [ -z "$missing" ]; then
  pass "#94 抽屉刷新键：ViewModel.refreshDrawer(force=true) 同时 refreshServerWorkspaces + refreshSessions；DrawerContent 排序行刷新 IconButton（32dp / enabled=!st.sessionsLoading / loading 转圈 / Icons.Outlined.Refresh / 「刷新会话列表」）；MainScreen 接线；排序键语义未改"
else
  fail "#94 抽屉刷新键缺:$missing"
fi

# ---------- #95 dispatch-r11 lane A1：组内「加载更早会话」走 sessions(cwd=…, before=…) 增量合并（D5） ----------
#   口径（PLAN §1 A1 / §2 冻结 / D5）：抽屉工作区组内「加载更早会话」不再走一级 loadAllSessions()，
#   而是 `sessions(cwd=…, before=…)` 增量合并（[mergeSessionPage] 幂等、id 去重 ⇒ 不撞 LazyColumn key），
#   `Api.sessions()` 必须带 `cwd=` 与 `hide_empty=1`（与网页组头/组内翻页同口径）；组内三态
#   LOADING/MORE/DONE 由纯函数 [groupPagePhase] 判定，UI 行 `GroupOlderRow` 逐态分发。
#   阴性控制（实测见 dispatch-r11/LANE-A1.md）：a) 组内入口改回 loadAllSessions() ⇒ 本条红；
#   b) sessions() 丢掉 hide_empty=1 ⇒ 本条红；c) 一级文案不看 workspaceTier ⇒ #96 红。
SESS_API95=$(awk 'index($0,"fun sessions("){b=1} b{print} b && index($0,"val path = if (q.isEmpty())"){exit}' "$API")
missing=""
if [ -z "$SESS_API95" ]; then
  missing="$missing Api.kt 抽不到 fun sessions("
else
  grep -qF 'cwd=${URLEncoder.encode(cwd, "UTF-8")}' <<< "$SESS_API95" ||
    missing="$missing Api.sessions 没把 cwd 编码进查询串"
  grep -qF 'add("hide_empty=1")' <<< "$SESS_API95" ||
    missing="$missing Api.sessions 丢 hide_empty=1（D5：与网页组头不同口径）"
  grep -qF 'hideEmpty: Boolean = false' <<< "$SESS_API95" ||
    missing="$missing Api.sessions 缺 hideEmpty 形参"
fi
SESS_CALL95=$(awk 'index($0,"fun loadOlderSessions("){b=1} b{print} b && /^    }$/{exit}' "$VM")
if [ -z "$SESS_CALL95" ]; then
  missing="$missing ViewModel.kt 抽不到 fun loadOlderSessions("
else
  grep -qF 'ensureApi().sessions(' <<< "$SESS_CALL95" ||
    missing="$missing loadOlderSessions 没调 sessions()"
  grep -qF 'before = before' <<< "$SESS_CALL95" ||
    missing="$missing loadOlderSessions 没带 before 游标"
  grep -qF 'cwd = path' <<< "$SESS_CALL95" ||
    missing="$missing loadOlderSessions 没带 cwd"
  grep -qF 'hideEmpty = true' <<< "$SESS_CALL95" ||
    missing="$missing loadOlderSessions 没带 hideEmpty = true"
  grep -qF 'mergeSessionPage(page.items, st.sessions)' <<< "$SESS_CALL95" ||
    missing="$missing loadOlderSessions 没增量合并（整块覆盖会丢已载入组内会话）"
  grep -qF 'loadAllSessions()' <<< "$SESS_CALL95" &&
    missing="$missing loadOlderSessions 仍调 loadAllSessions()（一级全量语义没下沉）"
fi
DR95="$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt"
grep -qF 'internal enum class GroupPagePhase { LOADING, MORE, DONE }' "$DR95" ||
  missing="$missing DrawerRows.kt 缺组内三态枚举 GroupPagePhase{LOADING,MORE,DONE}"
grep -qF 'fun groupPagePhase(' "$DR95" || missing="$missing DrawerRows.kt 缺纯函数 groupPagePhase"
grep -qF 'data class MoreSessionsInGroup(' "$DR95" || missing="$missing DrawerRows.kt 缺组内加载行 MoreSessionsInGroup"
grep -qF 'older-sessions-${workspace.path}' "$DR95" || missing="$missing 组内加载行 key 没与 MoreSessions 分开"
grep -qF 'onLoadOlderSessions = { path -> vm.loadOlderSessions(path) }' "$UI_MAIN" ||
  missing="$missing MainScreen 没接线 onLoadOlderSessions = { path -> vm.loadOlderSessions(path) }"
grep -qF 'onLoadOlderSessions: (String) -> Unit' "$UI_MAIN" ||
  missing="$missing DrawerContent 缺 onLoadOlderSessions 参数"
grep -qF 'is DrawerRow.MoreSessionsInGroup -> GroupOlderRow(row)' "$UI_MAIN" ||
  missing="$missing Ui 没画组内加载行 GroupOlderRow"
grep -qF 'onLoadOlderSessions(row.workspace.path)' "$UI_MAIN" ||
  missing="$missing 组内加载行点击没接 onLoadOlderSessions(workspace.path)"
for ph95 in "GroupPagePhase.LOADING" "GroupPagePhase.MORE" "GroupPagePhase.DONE"; do
  grep -qF "$ph95" "$UI_MAIN" || missing="$missing Ui 缺组内三态分支 $ph95"
done
grep -qF 'serverSessionCounts = serverSessionCounts' "$UI_MAIN" ||
  missing="$missing DrawerContent 没把服务端每组会话数传进 drawerRows"
grep -qF 'groupPages = st.groupPages' "$UI_MAIN" ||
  missing="$missing DrawerContent 没把 groupPages 传进 drawerRows"
SPMT95="$HUB_TESTS/SessionPageMergeTest.kt"
for t95 in '组内翻页增量合并幂等且不撞 LazyColumn key' '组内分页三态与游标取该组最旧一条' '组内还有更早会话时 drawerRows 给出独立 key 的加载行'; do
  grep -qF "$t95" "$SPMT95" 2>/dev/null || missing="$missing 单测缺「$t95」用例"
done
if [ -z "$missing" ]; then
  pass "#95 组内「加载更早会话」走 sessions(cwd=…, before=…) 增量合并（mergeSessionPage 幂等/去重不撞 key；Api.sessions 带 cwd + hide_empty=1；组内三态 LOADING/MORE/DONE + GroupOlderRow；单测 3 条在册）"
else
  fail "#95 组内分页缺:$missing"
fi

# ---------- #96 dispatch-r11 lane A1 / D2：一级横幅改「加载更早工作区（不活跃 N 个）」 ----------
#   口径（PLAN §0 D2）：一级横幅改语义不改删 —— 文案 = 「加载更早工作区（不活跃 N 个）」，N 复用
#   [workspaceTier] 的 DORMANT_7D/30D 档；点击展开折叠的久未使用档（不再是一级「加载全部会话」）。
#   阴性控制（实测见 dispatch-r11/LANE-A1.md）：c) 一级文案不看 tier（dormantWorkspaceCount 忽略
#   workspaceTier）⇒ 本条 + WorkspaceOrderTest 红。
BANNER96=$(awk 'index($0,"if (dormantCount > 0 && !allDormantExpanded)"){b=1} b{print} b && index($0,"IconButton("){exit}' "$UI_MAIN")
missing=""
if [ -z "$BANNER96" ]; then
  missing="$missing Ui.kt 抽不到一级横幅（dormantCount > 0 && !allDormantExpanded）"
else
  grep -qF 'olderWorkspaceBannerLabel(dormantCount)' <<< "$BANNER96" ||
    missing="$missing 一级横幅文案没走 olderWorkspaceBannerLabel(dormantCount)"
  grep -qF 'expandedTiers + WorkspaceTier.DORMANT_7D.name + WorkspaceTier.DORMANT_30D.name' <<< "$BANNER96" ||
    missing="$missing 一级横幅点击没展开 DORMANT_7D/DORMANT_30D 档"
  grep -qF 'onLoadAllSessions' <<< "$BANNER96" &&
    missing="$missing 一级横幅仍是「加载全部会话」接线"
fi
WT96="$REPO/app/src/main/java/dev/pi/hub/WorkspaceTier.kt"
grep -qF 'internal fun dormantWorkspaceCount(' "$WT96" ||
  missing="$missing WorkspaceTier.kt 缺 dormantWorkspaceCount 纯函数"
grep -qF 'workspaceTier(g.rankMs, nowMs) != WorkspaceTier.RECENT' "$WT96" ||
  missing="$missing dormantWorkspaceCount 不看 workspaceTier 的 DORMANT 档（一级文案口径错）"
grep -qF 'internal fun olderWorkspaceBannerLabel(count: Int): String = Strings.t("workspace.tier.olderBanner", "n" to count)' "$WT96" ||
  missing="$missing olderWorkspaceBannerLabel 文案不是「加载更早工作区（不活跃 N 个）」（应走 workspace.tier.olderBanner 键）"
grep -qF '"workspace.tier.olderBanner" to "加载更早工作区（不活跃 {n} 个）"' "$STRINGS_ZH_KT" ||
  missing="$missing zh-CN 缺 workspace.tier.olderBanner 基准文案"
grep -qF 'dormantWorkspaceCount(unpinnedGroups, st.pinnedWorkspaces.toSet(), nowMs)' "$UI_MAIN" ||
  missing="$missing Ui 没把分组/固定态/nowMs 交给 dormantWorkspaceCount"
grep -qF '已载入 ${st.sessions.size} / 共 ${st.sessionsTotal} 个会话' "$UI_MAIN" &&
  missing="$missing 旧一级「已载入 X / 共 Y 个会话 · 点此加载全部」文案仍在"
grep -qF 'onLoadAllSessions' "$UI_MAIN" &&
  missing="$missing Ui.kt 仍残留 onLoadAllSessions（一级不再有加载全部会话语义）"
WOT96="$HUB_TESTS/WorkspaceOrderTest.kt"
grep -qF 'olderWorkspaceBannerUsesDormantTier' "$WOT96" 2>/dev/null ||
  missing="$missing 单测缺 olderWorkspaceBannerUsesDormantTier 用例"
if [ -z "$missing" ]; then
  pass "#96 一级横幅改「加载更早工作区（不活跃 N 个）」（dormantWorkspaceCount 复用 workspaceTier 的 DORMANT_7D/30D 档，排固定/inactive/未知时间；点击展开档位；不再走 onLoadAllSessions；WorkspaceOrderTest 在册）"
else
  fail "#96 一级横幅缺:$missing"
fi

# ---------- #97 hub-rewind-tree-r1 安卓客户端改道：「编辑并发送」走同会话 `/tree <entryId>`（不再 fork） ----------
#   口径（plans/hub-rewind-tree-r1/PLAN.md §1 + LANE-CA.md）：`editAndResend` 调既有
#   `POST /v1/sessions/:id/command {text:"/tree <entryId>"}`（`runNativeCommand(id, editRewindCommand(entryId))`），
#   成功后**不切会话 id**（无 `openSession(`），重载当前会话历史（`historyPage(id, limit = 0)` + `applyHistory(`）后
#   在同一会话 `send(typed)`；失败（409/400/网络/超时）保留 `setDraft(draftKeyBefore, typed)` 回填 + `编辑发送失败：` 报错且不发 prompt；
#   显式分叉 `forkFromMessage`/`forkSession` 仍走 `ensureApi().fork(`（行为不变）；EditResendPlanTest 有纯函数与源码锚点在册。
#   阴性控制（实测见 LANE-CA.md）：把 editAndResend 的回调改回 `ensureApi().fork(` ⇒ 本条 + EditResendPlanTest 源码锚点红。
EDIT97=$(vm_fn_body editAndResend)
missing=""
if [ -z "$EDIT97" ]; then
  missing="$missing 抽不到 editAndResend 函数体"
else
  grep -qF 'runNativeCommand(id, editRewindCommand(targetEntryId))' <<< "$EDIT97" ||
    missing="$missing editAndResend 没走 runNativeCommand + editRewindCommand（/tree <entryId>）"
  grep -qF '.fork(' <<< "$EDIT97" &&
    missing="$missing editAndResend 仍调 fork（同会话原地换叶必须走 /tree）"
  grep -qF 'openSession(' <<< "$EDIT97" &&
    missing="$missing editAndResend 仍切会话（回滚必须留在同一 session id）"
  grep -qF 'historyPage(id, limit = 0)' <<< "$EDIT97" ||
    missing="$missing editAndResend 成功后没重载当前会话历史（historyPage(id, limit = 0)）"
  grep -qF 'applyHistory(' <<< "$EDIT97" ||
    missing="$missing editAndResend 历史重载没落到 applyHistory"
  grep -qF 'send(typed)' <<< "$EDIT97" ||
    missing="$missing editAndResend 没在同一会话发编辑后的文本"
  grep -qF 'setDraft(draftKeyBefore, typed)' <<< "$EDIT97" ||
    missing="$missing editAndResend 失败路径没把文本回填草稿"
  grep -qF 'vm.editSendFailed' <<< "$EDIT97" ||
    missing="$missing editAndResend 失败路径没给错误提示"
fi
grep -qF 'internal fun editRewindCommand(entryId: String): String = "/tree ${entryId.trim()}"' "$VM" ||
  missing="$missing ViewModel 缺 editRewindCommand（builtin /tree <entryId> 命令构造）"
FORK_FROM97=$(vm_fn_body forkFromMessage)
grep -qF 'ensureApi().fork(id, forkEntryId, forkUserIndex' <<< "$FORK_FROM97" ||
  missing="$missing 显式分叉 forkFromMessage 被改动（必须仍走 fork）"
FORK_CLONE97=$(vm_fn_body forkSession)
grep -qF 'ensureApi().fork(id, null, null, clone = true)' <<< "$FORK_CLONE97" ||
  missing="$missing 显式分叉 forkSession 被改动（必须仍走 fork clone）"
ERPT97="$HUB_TESTS/EditResendPlanTest.kt"
for t97 in 'user 且带 entryId 走同会话回滚' '编辑并发送的命令是 builtin tree 带 entryId' \
           '源码锚点：editAndResend 调 command tree 而非 fork，且不切会话' \
           '源码锚点：显式分叉仍走 fork（forkFromMessage 与 forkSession 不变）'; do
  grep -qF "$t97" "$ERPT97" 2>/dev/null || missing="$missing EditResendPlanTest 缺「$t97」用例"
done
if [ -z "$missing" ]; then
  pass "#97 安卓「编辑并发送」同会话回滚：editAndResend 走 runNativeCommand + editRewindCommand(/tree <entryId>)、不 fork/不 openSession、重载历史后同会话 send、失败 setDraft 回填+报错；显式 fork 不变；EditResendPlanTest 纯函数/源码锚点在册"
else
  fail "#97 安卓编辑并发送改道缺:$missing"
fi

# ---------- #98 search-clear-r1：抽屉搜索框「清空搜索」一键清空按钮（PLAN §1 定义） ----------
#   口径：UiCopy.clearSearch = "清空搜索"（与 web aria-label/title 逐字一致）；搜索框 trailing 清空 IconButton
#   改用 UiCopy.clearSearch 作 contentDescription（不再硬编码「清空」），onClick 绑定 onSearchChange("")（行为保留：
#   清空搜索词并退出搜索态），可见判据 searchQuery.isNotEmpty()；不改 ViewModel/协议。
#   阴性控制（实测见 plans/search-clear-r1/LANE.md）：a) contentDescription 改回硬编码「清空」⇒ 本条红；
#   b) IconButton 不绑定 onSearchChange("") ⇒ 本条红。
missing=""
grep -qF 'val clearSearch: String get() = Strings.t("composer.clearSearch")' "$UI_MAIN" ||
  missing="$missing UiCopy 别名 clearSearch 不见了（应委托 Strings.t(\"composer.clearSearch\")）"
grep -qF '"composer.clearSearch" to "清空搜索"' "$STRINGS_ZH_KT" ||
  missing="$missing clearSearch zh-CN 基准文案不是「清空搜索」"
SEARCH_CLEAR98=$(awk '/value = searchQuery,/{b=1} b{print} b && /^                \)$/{exit}' "$UI_MAIN")
if [ -z "$SEARCH_CLEAR98" ]; then
  missing="$missing Ui.kt 抽不到搜索框 OutlinedTextField（value = searchQuery）"
else
  grep -qF 'contentDescription = UiCopy.clearSearch' <<< "$SEARCH_CLEAR98" ||
    missing="$missing 搜索框清空 Icon 没用 UiCopy.clearSearch 作 contentDescription"
  grep -qF 'contentDescription = "清空"' <<< "$SEARCH_CLEAR98" &&
    missing="$missing 搜索框清空 Icon 仍硬编码 contentDescription = 清空"
  grep -qF 'onClick = { onSearchChange("") }' <<< "$SEARCH_CLEAR98" ||
    missing="$missing 清空 IconButton 没绑定 onClick = { onSearchChange(\"\") }"
  grep -qF 'if (searchState.clearVisible)' <<< "$SEARCH_CLEAR98" ||
    missing="$missing 清空按钮可见判据不是 DrawerSearch.kt#drawerSearchState 的 clearVisible"
fi
if [ -z "$missing" ]; then
  pass "#98 抽屉搜索框「清空搜索」按钮：UiCopy.clearSearch 存在 + trailing IconButton 用 UiCopy.clearSearch + onClick onSearchChange(\"\") + drawerSearchState.clearVisible 可见"
else
  fail "#98 抽屉搜索框清空搜索按钮缺:$missing"
fi

# ---------- #99 android-queue-badge-r1：输入栏「排队 N」徽标改行内占位 chip（不再叠画 ＋ 键右上角） ----------
#   出处：用户 2026-12-15 20:01 截图——「排队 N」徽标以 align(Alignment.TopEnd) 叠在 32dp ＋ 键右上角（9sp），
#   文本宽过 32dp 向右溢出，与右侧动作列（执行中停止 / 发送竖排）及展开中的关闭键重叠。
#   口径（PLAN plans/android-queue-badge-r1 §1）：改动最小形状——参与 Row 布局的行内小胶囊（夹在文本框与
#   ＋ 键之间，自身有边距不遮不让键），有排队才出现（其基于 queueBadgeText 返回 null 的 let ⇒ 无排队零占位），
#   contentDescription = "排队消息提醒"；旧 TopEnd 叠画形状一旦回归必红。
#   android-queue-sheet-r1 改写（意图不变，编号不变）：徽标点击不再等价展开 ＋ 面板（panelExpanded），
#   改开独立底部弹出面板（queueSheetOpen = true，见 #70）；反向断言：徽标块内不得再写 panelExpanded = true。
#   阴性控制（实测见 plans/android-queue-badge-r1/LANE.md）：/tmp 副本把徽标改回 align(Alignment.TopEnd) 叠画
#   ⇒ 本条红（chip 块缺 contentDescription/点击 且 出现 TopEnd + ＋ 块又含 queueBadgeText）。
missing=""
QUEUE_BADGE99=$(awk '/排队徽标（android-queue-badge-r1）/{b=1} b{print} b && /「＋」入口（ui-r18 T1）/{exit}' "$UI_MAIN")
if [ -z "$QUEUE_BADGE99" ]; then
  missing="$missing Ui.kt 找不到排队徽标 chip 块（排队徽标（android-queue-badge-r1）→「＋」入口 之间）"
else
  grep -qF 'queueBadgeText(queued.size)' <<< "$QUEUE_BADGE99" || missing="$missing 徽标块没消费 queueBadgeText(queued.size)"
  grep -qF 'contentDescription = Strings.t("ui.queueReminder")' <<< "$QUEUE_BADGE99" || missing="$missing 徽标块缺 contentDescription = 排队消息提醒"
  grep -qF 'queueSheetOpen = true' <<< "$QUEUE_BADGE99" || missing="$missing 徽标 chip 没打开独立底部面板（queueSheetOpen = true）"
  grep -qF 'panelExpanded = true' <<< "$QUEUE_BADGE99" && missing="$missing 徽标 chip 仍写 panelExpanded = true（等价展开功能面板，应打开独立底部面板）"
  grep -qF 'heightIn(min = 24.dp)' <<< "$QUEUE_BADGE99" || missing="$missing 徽标 chip 不是有自身尺寸的小胶囊"
  grep -qF 'Alignment.TopEnd' <<< "$QUEUE_BADGE99" && missing="$missing 徽标仍用 align(Alignment.TopEnd) 叠画（会压住 ＋/停止/发送键）"
  grep -qF '.align(' <<< "$QUEUE_BADGE99" && missing="$missing 徽标块仍用 .align( 绝对叠画（必须参与 Row 布局）"
fi
# 行内定位：徽标块必须在文本域之后、＋ 键之前（夹在两者之间，不是右上角叠画）
BADGE_LINE99=$(grep -nF '排队徽标（android-queue-badge-r1）' "$INPUTBAR_DUMP" | head -1 | cut -d: -f1)
TEXTFIELD_LINE99=$(grep -nF 'BasicTextField(' "$INPUTBAR_DUMP" | head -1 | cut -d: -f1)
if [ -z "${BADGE_LINE99:-}" ] || [ -z "${TEXTFIELD_LINE99:-}" ] || [ -z "${PLUS_LINE:-}" ]; then
  missing="$missing 抽不到 徽标/文本域/＋ 的行号（行内定位断言失效）"
elif [ "$BADGE_LINE99" -le "$TEXTFIELD_LINE99" ]; then
  missing="$missing 排队徽标不在文本域之后（不是文本框与 ＋ 键之间的行内 chip）"
elif [ "$BADGE_LINE99" -ge "$PLUS_LINE" ]; then
  missing="$missing 排队徽标不在 ＋ 键之前（行内 chip 应夹在文本框与 ＋ 之间）"
fi
# 反形状：＋ 块内不得再出现排队徽标（旧 TopEnd 叠画就在这里面）
grep -qF 'queueBadgeText(' <<< "$PLUS_FLOAT" && missing="$missing 排队徽标仍叠在 ＋ 块里（旧 TopEnd 形状）"
# 全文件配对规则：queueBadgeText( 附近不得再配 Alignment.TopEnd 叠画（锚点被改回叠画必红）
QUEUE_BADGE_WINDOW99=$(awk '/queueBadgeText\(/{if (NR+8>end) end=NR+8} end && NR<=end{print}' "$UI_MAIN")
grep -qF 'Alignment.TopEnd' <<< "$QUEUE_BADGE_WINDOW99" && missing="$missing queueBadgeText( 附近又出现 Alignment.TopEnd 叠画（禁止的旧形状）"
if [ -z "$missing" ]; then
  pass "#99 安卓输入栏「排队 N」改行内占位 chip（文本框与 ＋ 键之间参与 Row 布局、有排队才出现零占位、点击打开独立底部弹出面板 queueSheetOpen、contentDescription=排队消息提醒、禁 align(Alignment.TopEnd) 叠画）"
else
  fail "#99 安卓输入栏排队徽标仍叠画/缺锚点:$missing"
fi

# ---------- #100 backlog-p2-r1 lane A1 / N4：协议事件/错误码分支改用 ProtocolConst 常量 ----------
#   出处：decouple-r3 REPORT §5 N4 + suite-triage-r1/A-DECOUPLE.md §2 第 14 条（`grep -cE '^\s*"[a-z_]+" ->'
#   ViewModel.kt` = 47，`EVENT_TYPES`/`ERROR_CODES` 零消费点）。
#   口径：PROTOCOL 取值域仍由生成器落盘（`EVENT_TYPES` / `ERROR_CODES` 两个 setOf），在独立手写文件 `ProtocolConst.kt` 里放一组**具名常量镜像**（EVENT_* / ERROR_*，值逐字等于集合项），
#   `ViewModel.kt` 的协议分支标签全部改走这些常量；非协议字面量（内置命令名 / ui_notify method /
#   banner level / status 值 / 消息角色 / 子代理计划原因）保持原样不动。
#   谓词（逐函数体 awk，禁全文件 grep）：
#     a) 具名常量镜像在场（EVENT_* ≥ 31 / ERROR_* ≥ 9）；
#     b) 生成集合里的**每个**取值都不许再以 `"tok" ->` / `"tok",` 的形式出现在 ViewModel.kt
#        （扫的是剔掉 bannerLevel 的副本：`"error"` 是 banner 级别合法撞名，那一处另钉）；
#     c) applyEvent 体内引用的 EVENT_ 常量去重后 ≥ 31 个，且 closed / session_deleted / tool_call 三条锚点在；
#     d) 配对/鉴权两张错误码人话表的分支走 ERROR_ 常量；
#     e) 单测矩阵 N4ProtocolLiteralTest 在册（5 条，含「零裸字面量」与常量值 ∈ 生成集合）。
#   阴性控制（实测见 plans/backlog-p2-r1/LANE-A1.md）：
#     a) 把 applyEvent 的 session_deleted 改回 `"session_deleted" ->` ⇒ 本判据 (b) + N4ProtocolLiteralTest 红；
#     b) 把 ProtocolConst.ERROR_INVALID_CODE 的值改成 "invalid_code_x" ⇒ 单测「常量值 ∈ 生成取值域」红。
PG100="$REPO/app/src/main/java/dev/pi/hub/ProtocolGenerated.kt"
N4T100="$HUB_TESTS/N4ProtocolLiteralTest.kt"
missing=""
[ -f "$PG100" ] || missing="$missing 缺 ProtocolGenerated.kt"
if [ -f "$PG100" ]; then
  EV100=$(awk '/val EVENT_TYPES: Set<String> = setOf\(/{b=1;next} b && /^    \)/{exit} b{print}' "$PG100" | grep -oE '"[a-z_]+"' | tr -d '"')
  CODE100=$(awk '/val ERROR_CODES: Set<String> = setOf\(/{b=1;next} b && /^    \)/{exit} b{print}' "$PG100" | grep -oE '"[a-z_]+"' | tr -d '"')
  nEV100=$(grep -c . <<< "$EV100"); nCODE100=$(grep -c . <<< "$CODE100")
  [ "$nEV100" -ge 38 ] || missing="$missing 生成集合 EVENT_TYPES 抽不到（$nEV100 条，应 ≥ 38）"
  [ "$nCODE100" -ge 100 ] || missing="$missing 生成集合 ERROR_CODES 抽不到（$nCODE100 条，应 ≥ 100）"
  PC100="$REPO/app/src/main/java/dev/pi/hub/ProtocolConst.kt"
  nN4EV=$(grep -cE '^[[:space:]]*const val EVENT_[A-Z0-9_]+ = "' "$PC100" 2>/dev/null)
  nN4CODE=$(grep -cE '^[[:space:]]*const val ERROR_[A-Z0-9_]+ = "' "$PC100" 2>/dev/null)
  [ "$nN4EV" -ge 31 ] || missing="$missing ProtocolConst 缺具名常量镜像 EVENT_*（实测 $nN4EV 条，应 ≥ 31）"
  [ "$nN4CODE" -ge 9 ] || missing="$missing ProtocolConst 缺具名常量镜像 ERROR_*（实测 $nN4CODE 条，应 ≥ 9）"
fi
# bannerLevel 里的 `"error", "danger" ->` 是 banner 级别（与事件名 "error" 撞字面量，但语义无关）⇒ 扫描时剔掉它
VM_NB100=$(awk '/private fun bannerLevel\(/{skip=1} skip && /^    }$/{skip=0; next} !skip{print}' "$VM")
for tok in $EV100 $CODE100; do
  grep -qE "^[[:space:]]*\"${tok}\"[[:space:]]*(,|->)" <<< "$VM_NB100" &&
    missing="$missing ViewModel.kt 仍有协议裸字面量分支标签 \"$tok\" ->（应改用 ProtocolConst 常量）"
done
grep -qF '"error", "danger" -> BannerLevel.ERROR' "$VM" ||
  missing="$missing bannerLevel 的 error/danger 分支被动了（它不是事件面，不该改协议常量）"
APPLY100=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
if [ -z "$APPLY100" ]; then
  missing="$missing 抽不到 VM.applyEvent 函数体"
else
  nAPPLY100=$(grep -oE 'ProtocolConst\.EVENT_[A-Z0-9_]+' <<< "$APPLY100" | sort -u | wc -l)
  [ "$nAPPLY100" -ge 31 ] || missing="$missing applyEvent 引用的 EVENT_ 常量只有 $nAPPLY100 个（应 ≥ 31）"
  grep -qF 'ProtocolConst.EVENT_CLOSED -> onSessionClosed(session, e.optString("reason"))' <<< "$APPLY100" ||
    missing="$missing applyEvent 的 closed 分支没走 ProtocolConst.EVENT_CLOSED"
  grep -qF 'ProtocolConst.EVENT_SESSION_DELETED -> onSessionDeleted(e)' <<< "$APPLY100" ||
    missing="$missing applyEvent 的 session_deleted 分支没走 ProtocolConst.EVENT_SESSION_DELETED"
  grep -qF 'ProtocolConst.EVENT_TOOL_CALL, ProtocolConst.EVENT_TOOL_START -> {' <<< "$APPLY100" ||
    missing="$missing applyEvent 的 tool_call/tool_start 分支没走 ProtocolConst.EVENT_* 常量"
  grep -qF 'it.role == "tool" && it.toolId == tid' <<< "$APPLY100" ||
    missing="$missing applyEvent 的工具卡按同 id 复用（tool_call/tool_start/tool_end 同一张卡）"
  grep -qF 'if (type == ProtocolConst.EVENT_SESSION_ADDED) {' <<< "$APPLY100" ||
    missing="$missing applyEvent 的 session_added 全局特判没走 ProtocolConst.EVENT_SESSION_ADDED"
fi
PAIR100=$(awk '/private fun pairingErrorMessage\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
AUTH100=$(awk '/private fun deviceAuthHint\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$PAIR100" ] || missing="$missing 抽不到 pairingErrorMessage 函数体"
[ -n "$AUTH100" ] || missing="$missing 抽不到 deviceAuthHint 函数体"
for n in ERROR_INVALID_CODE ERROR_CODE_USED ERROR_CODE_EXPIRED ERROR_CODE_LOCKED ERROR_RATE_LIMITED; do
  grep -qF "ProtocolConst.$n ->" <<< "$PAIR100" || missing="$missing pairingErrorMessage 的分支没走 ProtocolConst.$n"
done
grep -qF 'ProtocolConst.ERROR_INVALID_NAME, ProtocolConst.ERROR_INVALID_PLATFORM ->' <<< "$PAIR100" ||
  missing="$missing pairingErrorMessage 的 invalid_name/invalid_platform 并列分支没走常量"
for n in ERROR_DEVICE_REVOKED ERROR_BAD_SIGNATURE; do
  grep -qF "ProtocolConst.$n ->" <<< "$AUTH100" || missing="$missing deviceAuthHint 的分支没走 ProtocolConst.$n"
done
if [ -f "$N4T100" ]; then
  for t100 in '协议具名常量的值全部落在生成取值域里' 'ViewModel 分支标签零协议裸字面量' \
              '剩下的字面量分支标签只有非协议取值' 'applyEvent 的事件分支全部走 ProtocolGenerated 常量' \
              '错误码分支全部走 ProtocolGenerated 常量'; do
    grep -qF "$t100" "$N4T100" || missing="$missing N4ProtocolLiteralTest 缺「$t100」用例"
  done
else
  missing="$missing 缺单测 N4ProtocolLiteralTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#100 N4：协议事件/错误码分支改用 ProtocolConst 具名常量（EVENT_* ≥31 / ERROR_* ≥9 镜像值 ∈ 生成集合；ViewModel 协议裸字面量分支标签零残留，bannerLevel 的 error/danger + 12 处非协议标签未动；applyEvent/配对/鉴权逐函数体断言 + N4ProtocolLiteralTest 5 条）"
else
  fail "#100 N4 协议常量面缺:$missing"
fi

# ---------- #101 backlog-p2-r1 lane A1：android-dup-report 未收口项收口锚点（epoch 归零 + flush 占位去重） ----------
#   出处：plans/android-dup-report/RESEARCH.md §2 R1/R5 + §3 P1/P2（suite-triage-r1/B-TODO.md §6 登记
#   「调研有结论、未派实现」）。实装已在 a00c4f7（重复正文防线），本判据把它钉成**静态门**——
#   以前只剩 JVM 单测，接线断了（onLive 不比 epoch / flush 又用 lastOrNull{streaming} 补占位）门全绿。
#   谓词：
#     a) Api.kt：`SseStreamFrame.Live` 带 since/epoch + 解析层交出 epoch + `planEpochReset` 纯函数在场；
#     b) ViewModel onLive 块：`planEpochReset(liveEpoch, nextEpoch, lastSeq)` 且变了就把 lastSeq/since 一起归零；
#     c) flushPendingDeltas：补占位走 `planLiveFrame` / `LiveFrame` 且在**同一次 `_state.update`** 里
#        （旧判据 `lastOrNull { it.role == "assistant" && it.streaming }` 不许再出现——那是双线程各建一条的根因）；
#     d) 单测矩阵：EpochResetTest 4 条 + LiveFramePlanTest 的「flush 交错注入」1 条。
#   阴性控制（实测见 plans/backlog-p2-r1/LANE-A1.md）：
#     a) 把 onLive 里的 planEpochReset 换回 `lastSeq`（不比 epoch）⇒ 本判据 (b) + EpochResetTest 红；
#     b) 把 flushPendingDeltas 的占位改回 `lastOrNull { it.role == "assistant" && it.streaming }` ⇒ 本判据 (c) 红。
missing=""
LIVE_DECL101=$(awk '/data class Live\(/{b=1} b{print} b && /\) : SseStreamFrame/{exit}' "$API" 2>/dev/null)
if [ -z "$LIVE_DECL101" ]; then
  missing="$missing Api.kt 抽不到 SseStreamFrame.Live 声明"
else
  grep -qF 'val since: Long? = null,' <<< "$LIVE_DECL101" &&
    grep -qF 'val epoch: String? = null,' <<< "$LIVE_DECL101" &&
    grep -qF 'val sessionsDigest: String? = null,' <<< "$LIVE_DECL101" ||
    missing="$missing Api.kt 的 SseStreamFrame.Live 没带 since/epoch/sessionsDigest（解析层又丢命名空间字段）"
fi
grep -qF 'is SseStreamFrame.Live -> onLive(frame.since, frame.epoch, frame.sessionsDigest)' "$API" ||
  missing="$missing Api.kt 没把 live 的 since/epoch 交给 onLive"
grep -qF 'epoch = sseStringField(raw, "epoch")' "$API" ||
  missing="$missing Api.kt 解析层没取出 live 帧的 epoch"
grep -qF 'internal fun planEpochReset(prevEpoch: String?, nextEpoch: String?, lastSeq: Long): Long' "$API" ||
  missing="$missing Api.kt 缺纯函数 planEpochReset（epoch 归零口径没有可测出口）"
ONLIVE101=$(awk '/onLive = \{/{b=1} b{print} b && /onEvent = \{/{exit}' "$VM" 2>/dev/null)
if [ -z "$ONLIVE101" ]; then
  missing="$missing 抽不到 startSse 的 onLive 回调块"
else
  grep -qF 'planEpochReset(liveEpoch, nextEpoch, lastSeq)' <<< "$ONLIVE101" ||
    missing="$missing onLive 没按 planEpochReset 比对 live.epoch（hub 重启后拿旧游标回放）"
  grep -qF 'if (!nextEpoch.isNullOrBlank()) liveEpoch = nextEpoch' <<< "$ONLIVE101" ||
    missing="$missing onLive 没记住上一帧 epoch（下次无从比对）"
  grep -qF 'since = nextSeq' <<< "$ONLIVE101" ||
    missing="$missing onLive 归零后没把重连游标 since 也置 0"
fi
FLUSH101=$(awk '/private fun flushPendingDeltas\(\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
if [ -z "$FLUSH101" ]; then
  missing="$missing 抽不到 flushPendingDeltas 函数体"
else
  grep -qF 'planLiveFrame(s.messages, placeholderFrame' <<< "$FLUSH101" ||
    missing="$missing flushPendingDeltas 补占位没走 planLiveFrame（身份判据不要，双线程各建一条）"
  grep -qF 'placeholderFrame = LiveFrame(' <<< "$FLUSH101" ||
    missing="$missing flushPendingDeltas 没构造 LiveFrame 占位帧"
  grep -qF '_state.update {' <<< "$FLUSH101" ||
    missing="$missing flushPendingDeltas 没在同一次 _state.update 里建占位（CAS 重试才是去重根）"
  grep -qF 'lastOrNull { it.role == "assistant" && it.streaming }' <<< "$FLUSH101" &&
    missing="$missing flushPendingDeltas 又退回 lastOrNull{streaming} 判据（R5 双线程竞态原形状）"
fi
if [ -f "$HUB_TESTS/EpochResetTest.kt" ]; then
  for t101 in 'epoch 变了就归零（含首次拿到非空）' '同 epoch 保持游标不动（正常重连不能重放窗口）' \
              '缺 epoch 或空串时保持游标不动（老服务端不能乱归零）' '归零后的游标是 0 而不是旧值的最小值'; do
    grep -qF "$t101" "$HUB_TESTS/EpochResetTest.kt" || missing="$missing EpochResetTest 缺「$t101」用例"
  done
else
  missing="$missing 缺单测 EpochResetTest.kt"
fi
grep -qF 'flush 交错注入：同一身份两次补占位只建 1 条 streaming item' "$HUB_TESTS/LiveFramePlanTest.kt" 2>/dev/null ||
  missing="$missing LiveFramePlanTest 缺「flush 交错注入」用例"
if [ -z "$missing" ]; then
  pass "#101 android-dup-report 收口锚点：live 帧 since/epoch 进客户端（planEpochReset 在 onLive 归零 lastSeq+since）+ flushPendingDeltas 占位去重走 planLiveFrame 且同一次 _state.update（lastOrNull{streaming} 已消）+ EpochResetTest 4 条 / LiveFramePlanTest flush 交错注入 在册"
else
  fail "#101 android-dup-report 收口缺:$missing"
fi

# ---------- #102 protocol-ui-unify-r1 lane W-U：android I-4「收起全部过程 / 展开全部过程」 ----------
#   口径（PLAN §1 C-U1 / INTENT.md I-4）：按会话 id 持久化偏好（prefs 键 processFolded，坏值回落）；
#   顶栏 ⋯ 菜单项文案由纯函数 processFoldLabel(folded) 给「收起全部过程 / 展开全部过程」；
#   切换后重算全部过程组展开态（foldedAll 最高优先级，压过 autoExpandedTurns / 单组 expandedGroups，
#   流式新组继承折叠），先取消在途补偿再走既有回锚通道一次性 scrollToItem（不让列表自己决定落点）；
#   不改 I-3/I-5 既有语义与 FollowGate。
#   阴性控制（实测见 plans/protocol-ui-unify-r1/LANE-WU.md）：
#   a) 删掉 ProcessExpand 的 foldedAll 最高优先级 ⇒ 本条 + ProcessFoldTest「阴性控制_删掉 foldedAll 最高优先级必红」红；
#   b) 顶栏菜单项写死文案（不走 processFoldLabel）或删 applyProcessFold 的 scrollToItem ⇒ 本条 + ProcessFoldTest 红；
#   c) toggleProcessFold 不落盘或不递增 tick ⇒ 本条 + ProcessFoldTest 红。
PF102="$REPO/app/src/main/java/dev/pi/hub/ProcessFold.kt"
PFT102="$HUB_TESTS/ProcessFoldTest.kt"
PE102="$REPO/app/src/main/java/dev/pi/hub/ProcessExpand.kt"
missing=""
if [ -f "$PF102" ]; then
  for fn102 in 'internal const val PROCESS_FOLDED_KEY = "processFolded"' 'internal fun processFoldLabel(' \
              'internal fun parseProcessFolded(' 'internal fun encodeProcessFolded(' \
              'internal fun withProcessFolded(' 'internal fun processFoldedFor(' \
              'internal fun processFoldOpenStates('; do
    grep -qF "$fn102" "$PF102" || missing="$missing ProcessFold.kt 缺 $fn102"
  done
  grep -qF 'process.collapseAll' "$PF102" || missing="$missing ProcessFold.kt 缺文案「收起全部过程」"
  grep -qF 'process.expandAll' "$PF102" || missing="$missing ProcessFold.kt 缺文案「展开全部过程」"
  for ext102 in 'import android' 'import androidx'; do
    grep -qF "$ext102" "$PF102" && missing="$missing ProcessFold.kt 引入了 Android 依赖（$ext102，应为纯函数）"
  done
else
  missing="$missing 缺 ProcessFold.kt（I-4 纯函数）"
fi
# ProcessExpand：foldedAll 最高优先级（压过单组 override 与自动展开，流式新组也继承）
if [ -f "$PE102" ]; then
  grep -qF 'foldedAll: Boolean = false,' "$PE102" || missing="$missing ProcessExpand 缺 foldedAll 入参"
  grep -qF 'if (foldedAll) false else' "$PE102" || missing="$missing ProcessExpand.resolveGroupExpanded 丢了 foldedAll 最高优先级"
  grep -qF '!foldedAll && active' "$PE102" || missing="$missing ProcessExpand.shouldAutoExpand 没被 foldedAll 压住（流式新组会自己弹开）"
fi
# dispatch-r14 A-FOLD（用户 2026-12-17）：顶栏右上角固定 I-4 入口已移除（与 I-5 浮动气泡重合）。
# 断言：Ui.kt 不再有 // intent:I-4 标记 / processFoldLabel(processFolded) / MoreVert / DropdownMenu /
# onToggleProcessFold 接线；ChatTopBar 不再接 processFolded；I-5 浮动 pill 文案仍在。
[ "$(grep -cF '// intent:I-4' "$UI_MAIN")" -eq 0 ] ||
  missing="$missing Ui.kt 仍残留 // intent:I-4 标记（顶栏固定入口应已移除）"
grep -qF 'processFoldLabel(processFolded)' "$UI_MAIN" &&
  missing="$missing 顶栏仍渲染 processFoldLabel(processFolded)"
grep -qF 'Icon(Icons.Outlined.MoreVert, contentDescription = "更多"' "$UI_MAIN" &&
  missing="$missing 顶栏仍残留 ⋯ 菜单按钮（MoreVert）"
grep -qF 'DropdownMenu(expanded = moreMenu' "$UI_MAIN" &&
  missing="$missing 顶栏仍残留 DropdownMenu"
grep -qF 'onToggleProcessFold = { vm.toggleProcessFold() }' "$UI_MAIN" &&
  missing="$missing MainScreen 仍接线 onToggleProcessFold"
grep -qF 'processFolded = processFoldedFor(st.processFoldedSessions, st.currentId),' "$UI_MAIN" &&
  missing="$missing ChatTopBar 仍传 processFolded"
# I-5 浮动气泡（收起本轮）必须仍在（不能把本轮收起入口一起删掉）
grep -qF 'Text(t("ui.collapseRun")' "$UI_MAIN" ||
  missing="$missing I-5 浮动 pill「收起本轮」文案缺失（不能把本轮收起入口一起删掉）"
# C6（dispatch-r14 用户截图）：VersionNoticeDialog 内容超出时可滚动 + 限高
C6_BODY=$(awk '/private fun VersionNoticeDialog\(/{b=1} b{print} b && /^\}/{exit}' "$UI_MAIN")
if [ -z "$C6_BODY" ]; then
  missing="$missing Ui.kt 抽不到 VersionNoticeDialog"
else
  grep -qF 'verticalScroll(rememberScrollState())' <<< "$C6_BODY" ||
    missing="$missing VersionNoticeDialog 内容未加 verticalScroll（超出被截断无法翻阅）"
  grep -qF 'heightIn(max = 420.dp)' <<< "$C6_BODY" ||
    missing="$missing VersionNoticeDialog 内容未限高"
fi
# 切换后重算全部过程组（foldedAll 传入三处判据）+ 取消在途补偿 + 既有回锚通道
PF102_BODY=$(awk '/fun applyProcessFold\(/{b=1} b{print} b && /^    }$/{exit}' <<< "$ML_BODY90")
if [ -z "$PF102_BODY" ]; then
  missing="$missing MessageList 体内抽不到 applyProcessFold（I-4 重算+回锚）"
else
  grep -qF 'expandJob.value?.cancel()' <<< "$PF102_BODY" || missing="$missing applyProcessFold 没取消在途补偿 expandJob"
  grep -qF 'processFoldOpenStates(' <<< "$PF102_BODY" || missing="$missing applyProcessFold 没用 processFoldOpenStates 重算全部过程组"
  [ "$(grep -cF 'processFoldOpenStates(' <<< "$PF102_BODY")" -ge 2 ] ||
    missing="$missing applyProcessFold 没同时算切换前后展开态（无法判断高度是否真变）"
  grep -qF 'listState.scrollToItem(restore.index, restore.offsetPx)' <<< "$PF102_BODY" ||
    missing="$missing applyProcessFold 没一次性回锚 scrollToItem（R4：落点交给列表自己决定）"
  grep -qF 'expanding.value = true' <<< "$PF102_BODY" || missing="$missing applyProcessFold 回锚期间没覆盖 expanding（阅读锚点/跟随闸会抢）"
  grep -qF 'animateScrollToItem' <<< "$PF102_BODY" && missing="$missing applyProcessFold 用了 animateScrollToItem（只许一次性 scrollToItem）"
fi
grep -qF 'LaunchedEffect(st.processFoldTick)' "$UI_MAIN" || missing="$missing MessageList 没按 st.processFoldTick 触发一次性重算+回锚"
grep -qF 'foldedAll = processFolded,' "$UI_MAIN" || missing="$missing MessageList 没把 foldedAll 传进 shouldAutoExpand / I-5 可见性"
grep -qF 'resolveGroupExpanded(override, turnCollapsed, item.group.active, processFolded)' "$UI_MAIN" ||
  missing="$missing ProcessItem 调用点没把 foldedAll 传进 resolveGroupExpanded"
# ViewModel：按会话 id 落 prefs（键 processFolded）+ tick 触发重算
if [ -f "$VM" ]; then
  grep -qF 'val processFoldedSessions: Set<String> = emptySet(),' "$VM" || missing="$missing UiState 缺 processFoldedSessions"
  grep -qF 'val processFoldTick: Int = 0,' "$VM" || missing="$missing UiState 缺 processFoldTick"
  grep -qF 'processFoldedSessions = prefs.processFolded,' "$VM" ||
    missing="$missing ViewModel 启动没从 Prefs 回放 processFolded（R6：按主机分域）"
  grep -qF 'parseProcessFolded(scoped.string(PROCESS_FOLDED_KEY))' "$API" ||
    missing="$missing Prefs.processFolded 没走 scoped + parseProcessFolded 坏值回落（R6）"
  # dual-client-align-r2 U5=A：I-4 已冻结 android 不做 ⇒ 孤儿 toggleProcessFold() 必须已清理（不复现）。
  grep -qF 'fun toggleProcessFold(' "$VM" && missing="$missing ViewModel 仍残留孤儿 toggleProcessFold()（U5=A 应清理）"
fi
# 单测矩阵：真值表 5 条 + 3 条源码变异阴控
if [ -f "$PFT102" ]; then
  for t102 in 'foldedAll 最高优先级：压过自动展开与单组 expandedGroups' \
                '流式新组继承折叠：active=true 的新组在 foldedAll 下仍然关且不自动展开' \
                '切换后标签与偏好状态' '切换后全部过程组展开态重算' '坏 prefs 值回落为没有收起过' \
                '阴性控制_删掉 foldedAll 最高优先级必红' '阴性控制_删掉顶栏文案或回锚接线必红' \
                '孤儿 toggleProcessFold 已清理（U5）不复现'; do
    grep -qF "$t102" "$PFT102" || missing="$missing ProcessFoldTest 缺「$t102」用例"
  done
else
  missing="$missing 缺单测 ProcessFoldTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#102 安卓 I-4 顶栏固定入口已退役（dispatch-r14：无 ⋯/processFoldLabel/onToggleProcessFold/标记；本轮收起只走 I-5 浮动 pill）+ 孤儿 toggleProcessFold 已清理（U5=A）+ ProcessFold.kt/foldedAll/回锚内部仍绿 + C6 VersionNoticeDialog verticalScroll+heightIn(max=420dp) 可滚动 + ProcessFoldTest 真值表 5 条/阴控/清理 在册"
else
  fail "#102 安卓 I-4 收起全部过程缺:$missing"
fi

# ---------- #103 dispatch-r12 lane A1：queue-parity-r1（排队撤回并编辑全部 + 停止取回 + 附件尾注剥离） ----------
#   口径（INTERACTION-AUDIT §4 #1 + web state.js#dequeuePlan）：QueueOps.kt 纯函数唯一真源
#   （stripQueuedAttachments / queueDisplayText / mergeDequeueText / dequeuePlan：steering 在前、followUp 在后、
#   `\n\n` 连接、队列排在当前草稿之前、逐条剥掉尾部 `[附件] <path>`）；ViewModel.queueEditAll 走 clearQueue +
#   dequeuePlan，abort/queueEdit 共用同一纯函数；Ui 面板加「撤回并编辑（全部）」按钮并把列表文本走 queueDisplayText；
#   draftRestore 通道直接替换为 dequeuePlan 的最终文本（不再 Ui 侧单换行拼接）。QueueOpsTest 用例在册。
#   阴性控制（实测见 plans/dispatch-r12/LANE-A1.md）：a) dequeuePlan 分隔符改回 `\n` ⇒ 本条 + QueueOpsTest 红；
#   b) Ui 列表改回 msg.text（不剥尾注）⇒ 本条红。
QO="$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt"
QOT="$HUB_TESTS/QueueOpsTest.kt"
missing=""
if [ -f "$QO" ]; then
  grep -qF 'val QUEUE_ATTACH_PREFIX: String get() = Strings.t("protocol.attachmentPrefix")' "$QO" ||
    missing="$missing QueueOps.kt 缺 QUEUE_ATTACH_PREFIX = [附件]（i18n：协议冻结键 protocol.attachmentPrefix）"
  grep -qF '"protocol.attachmentPrefix" to "[附件]"' "$STRINGS_ZH_KT" ||
    missing="$missing zh-CN 缺 protocol.attachmentPrefix = [附件]"
  grep -qF '"protocol.attachmentPrefix" to "[附件]"' "$STRINGS_EN_KT" ||
    missing="$missing EN 缺 protocol.attachmentPrefix = [附件]（冻结键两表必须同值）"
  for fn103 in 'fun stripQueuedAttachments(' 'fun queueDisplayText(' 'fun mergeDequeueText(' 'fun dequeuePlan('; do
    grep -qF "$fn103" "$QO" || missing="$missing QueueOps.kt 缺 $fn103"
  done
  grep -qF 'listOf(queuedText, currentText).filter { it.isNotBlank() }.joinToString("\n\n")' "$QO" ||
    missing="$missing mergeDequeueText 口径不是「队列在前 + 当前草稿、空白过滤、\n\n 连接」"
  DQP103=$(awk 'index($0,"fun dequeuePlan("){b=1} b{print} b && /^}$/{exit}' "$QO")
  if [ -z "$DQP103" ]; then
    missing="$missing 抽不到 dequeuePlan 函数体"
  else
    grep -qF 'queuedMessages(steering, followUp)' <<< "$DQP103" ||
      missing="$missing dequeuePlan 没按 queuedMessages(steering, followUp) 摊平"
    grep -qF 'stripQueuedAttachments(' <<< "$DQP103" ||
      missing="$missing dequeuePlan 没剥 [附件] 尾注"
    grep -qF 'mergeDequeueText(queued, currentText)' <<< "$DQP103" ||
      missing="$missing dequeuePlan 没走 mergeDequeueText（顺序/分隔符口径）"
  fi
else
  missing="$missing 缺 QueueOps.kt"
fi
QE103=$(vm_fn_body queueEdit)
QEA103=$(vm_fn_body queueEditAll)
AB103=$(vm_fn_body abort)
if [ -z "$QE103" ]; then missing="$missing 抽不到 ViewModel.queueEdit"; else
  # dispatch-r13 A-ATT（R12-1）：取回同时带附件登记 records；文本口径与经 dequeuePlan 的意图不变。
  grep -qF 'dequeuePlan(listOf(text), emptyList(), draft, records)' <<< "$QE103" ||
    missing="$missing queueEdit 没走 dequeuePlan(…, 当前草稿, records)"
fi
if [ -z "$QEA103" ]; then missing="$missing 抽不到 ViewModel.queueEditAll"; else
  grep -qF 'ensureApi().clearQueue(id)' <<< "$QEA103" ||
    missing="$missing queueEditAll 没走 POST /queue/clear（clearQueue）"
  grep -qF 'dequeuePlan(q.steering, q.followUp, draft, records)' <<< "$QEA103" ||
    missing="$missing queueEditAll 没走 dequeuePlan(q.steering, q.followUp, 当前草稿, records)"
  grep -qF 'queueSteering = emptyList(),' <<< "$QEA103" ||
    missing="$missing queueEditAll 成功后没清本地 queueSteering"
  grep -qF 'queueFollowUp = emptyList(),' <<< "$QEA103" ||
    missing="$missing queueEditAll 成功后没清本地 queueFollowUp"
  grep -qF 'draftRestore = plan.text,' <<< "$QEA103" ||
    missing="$missing queueEditAll 没走 draftRestore 通道"
fi
if [ -z "$AB103" ]; then missing="$missing 抽不到 ViewModel.abort"; else
  grep -qF 'dequeuePlan(snapshot?.steering.orEmpty(), snapshot?.followUp.orEmpty(), draft)' <<< "$AB103" ||
    missing="$missing abort 取回队列没走同一 dequeuePlan"
fi
grep -qF 'onQueueEditAll = { vm.queueEditAll() }' "$UI_MAIN" ||
  missing="$missing MainScreen 没接线 onQueueEditAll = { vm.queueEditAll() }"
grep -qF 'onQueueEditAll: () -> Unit,' "$UI_MAIN" ||
  missing="$missing Ui.kt 缺 onQueueEditAll 参数接线"
[ "$(grep -cF 'onQueueEditAll: () -> Unit,' "$UI_MAIN")" -ge 2 ] ||
  missing="$missing onQueueEditAll 没穿过 InputBar/ComposerPanelQueue 两层（android-queue-sheet-r1：ComposerPanel 不再内联排队）"
grep -qF 'Text(t("ui.recallAllAndEdit")' "$UI_MAIN" ||
  missing="$missing 排队面板缺「撤回并编辑（全部）」按钮"
grep -qF 'onClick = onQueueEditAll' "$UI_MAIN" ||
  missing="$missing 「撤回并编辑（全部）」按钮没绑定 onQueueEditAll"
grep -qF 'queueDisplayText(msg.text)' "$UI_MAIN" ||
  missing="$missing 排队列表仍画 msg.text（没剥 [附件] 尾注）"
if [ -f "$QOT" ]; then
  for t103 in '尾注剥离：只剥尾部连续的附件行并还原路径' '只剥尾部：正文中间的附件同样文案不动' \
               '队列展示文本隐藏附件尾注（列表不再画机器文案）' \
               'dequeuePlan：steering 在前 followUp 在后、空行分隔、排在当前草稿之前' \
               'dequeuePlan：当前草稿空白不产生尾随空行，0 条时原样返回草稿' \
               'dequeuePlan：每条先剥掉附件尾注（附件项正文为空也不抛）'; do
    grep -qF "$t103" "$QOT" || missing="$missing QueueOpsTest 缺「$t103」用例"
  done
else
  missing="$missing 缺 QueueOpsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#103 queue-parity-r1：QueueOps 纯函数（[附件] 尾注剥离/queueDisplayText/dequeuePlan：队列在前 + \n\n + 当前草稿）+ ViewModel.queueEditAll(clearQueue+dequeuePlan) / abort / queueEdit 共用 + Ui「撤回并编辑（全部）」按钮与 queueDisplayText 展示 + QueueOpsTest 6 条在册"
else
  fail "#103 queue-parity-r1 排队取回缺:$missing"
fi

# ---------- #104 dispatch-r12 lane A1：android-search-backfill-r1（搜索三字段判据 + 5 页/400 行补拉） ----------
#   口径（INTERACTION-AUDIT §4 #3 + web drawer.js）：SessionOrder.searchRowMatches 三字段（name/preview/cwd 大小写不敏感子串）
#   唯一判据，searchRelevance 用同一闸门；DrawerRows 常量化 SEARCH_BACKFILL_*（250ms/100/PAGE 5/400/ZERO 2）+
#   initialSearchBackfill/nextSearchBackfill/recordSearchBackfillPage/lastSearchCursor 纯函数；
#   ViewModel.scheduleSearchBackfill 去抖起链 + runSearchBackfill 逐页 sessions(before=游标, hideEmpty=true) 整页并入；
#   Ui buildWorkspaceGroups 过滤用 searchRowMatches；SearchBackfillTest 纯函数 + 源码锚点在册。
#   阴性控制（实测见 plans/dispatch-r12/LANE-A1.md）：a) 去掉连续两页零新增即停 ⇒ 本条 + SearchBackfillTest 红；
#   b) 去掉 5 页/400 行上限 ⇒ SearchBackfillTest 「补拉有界」红。
SO104="$REPO/app/src/main/java/dev/pi/hub/SessionOrder.kt"
DR104="$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt"
SBT104="$HUB_TESTS/SearchBackfillTest.kt"
missing=""
grep -qF 'fun searchRowMatches(name: String?, preview: String?, cwd: String?, query: String): Boolean' "$SO104" ||
  missing="$missing SessionOrder.kt 缺 searchRowMatches(name, preview, cwd, query) 三字段判据"
SRM104=$(awk 'index($0,"fun searchRowMatches("){b=1} b{print} b && /^}$/{exit}' "$SO104")
if [ -z "$SRM104" ]; then
  missing="$missing 抽不到 searchRowMatches 函数体"
else
  grep -qF 'listOfNotNull(name, workspaceNameOf(cwd))' <<< "$SRM104" ||
    missing="$missing searchRowMatches 没扫两字段 name/workspaceNameOf(cwd)"
  grep -qF 'preview' <<< "$SRM104" && grep -qF 'listOfNotNull(preview' <<< "$SRM104" &&
    missing="$missing searchRowMatches 不应把 preview 计入简单搜索（正文走高级搜索）"
  grep -qF 'lowercase()' <<< "$SRM104" ||
    missing="$missing searchRowMatches 不是大小写不敏感"
  grep -qF 'contains(needle)' <<< "$SRM104" ||
    missing="$missing searchRowMatches 不是子串匹配"
  grep -qF '.trim()' <<< "$SRM104" ||
    missing="$missing searchRowMatches 没 trim 搜索词"
fi
grep -qF 'if (!searchRowMatches(name, preview, cwd, query)) return null' "$SO104" ||
  missing="$missing searchRelevance 没走同一 searchRowMatches 闸门"
for c104 in 'const val SEARCH_BACKFILL_DEBOUNCE_MS = ProtocolGenerated.Shared.SEARCH_BACKFILL_DEBOUNCE_MS' \
             'const val SEARCH_BACKFILL_PAGE_SIZE = ProtocolGenerated.Shared.SEARCH_BACKFILL_PAGE_SIZE' \
             'const val SEARCH_BACKFILL_MAX_PAGES = ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_PAGES' \
             'const val SEARCH_BACKFILL_MAX_ROWS = ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_ROWS' \
             'const val SEARCH_BACKFILL_ZERO_STREAK_STOP = ProtocolGenerated.Shared.SEARCH_BACKFILL_ZERO_STREAK'; do
  grep -qF "$c104" "$DR104" || missing="$missing DrawerRows.kt 缺 $c104"
done
for fn104 in 'fun initialSearchBackfill(' 'fun nextSearchBackfill(' 'fun recordSearchBackfillPage(' 'fun lastSearchCursor('; do
  grep -qF "$fn104" "$DR104" || missing="$missing DrawerRows.kt 缺 $fn104"
done
NSB104=$(awk 'index($0,"fun nextSearchBackfill("){b=1} b{print} b && /^}$/{exit}' "$DR104")
grep -qF 'progress.zeroStreak >= SEARCH_BACKFILL_ZERO_STREAK_STOP' <<< "$NSB104" ||
  missing="$missing nextSearchBackfill 缺连续两页零新增即停"
grep -qF 'progress.pages >= SEARCH_BACKFILL_MAX_PAGES' <<< "$NSB104" ||
  missing="$missing nextSearchBackfill 缺 5 页上限"
grep -qF 'progress.rows >= SEARCH_BACKFILL_MAX_ROWS' <<< "$NSB104" ||
  missing="$missing nextSearchBackfill 缺 400 行上限"
RSB104=$(awk 'index($0,"fun recordSearchBackfillPage("){b=1} b{print} b && /^}$/{exit}' "$DR104")
grep -qF 'searchRowMatches(row.name, row.preview, row.cwd, progress.query)' <<< "$RSB104" ||
  missing="$missing recordSearchBackfillPage 的命中计数没复用 searchRowMatches"
SCH104=$(vm_fn_body scheduleSearchBackfill)
RUN104=$(vm_fn_body runSearchBackfill)
if [ -z "$SCH104" ]; then missing="$missing 抽不到 ViewModel.scheduleSearchBackfill"; else
  grep -qF 'initialSearchBackfill(q, lastSearchCursor(_state.value.sessions))' <<< "$SCH104" ||
    missing="$missing scheduleSearchBackfill 没从已载入窗口最后一行起链"
  grep -qF 'delay(SEARCH_BACKFILL_DEBOUNCE_MS)' <<< "$SCH104" ||
    missing="$missing scheduleSearchBackfill 缺去抖（delay(SEARCH_BACKFILL_DEBOUNCE_MS)）"
  grep -qF 'runSearchBackfill(chain, epoch)' <<< "$SCH104" ||
    missing="$missing scheduleSearchBackfill 没起补拉链"
fi
if [ -z "$RUN104" ]; then missing="$missing 抽不到 ViewModel.runSearchBackfill"; else
  grep -qF 'nextSearchBackfill(searchBackfillProgress).proceed' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没按 nextSearchBackfill 裁决"
  grep -qF 'ensureApi().sessions(' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没调 sessions()"
  grep -qF 'limit = SEARCH_BACKFILL_PAGE_SIZE' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没带每页 100 条"
  grep -qF 'before = searchBackfillProgress.cursor' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没带 before 游标"
  grep -qF 'hideEmpty = true' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没带 hideEmpty = true"
  grep -qF 'recordSearchBackfillPage(searchBackfillProgress, page.items, knownIds)' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没走 recordSearchBackfillPage"
  grep -qF 'mergeSessionPage(page.items, st.sessions)' <<< "$RUN104" ||
    missing="$missing runSearchBackfill 没整页并入（游标会不连续）"
fi
grep -qF 'searchRowMatches(s.name, s.preview, s.cwd, q)' "$UI_MAIN" ||
  missing="$missing Ui buildWorkspaceGroups 过滤没走 searchRowMatches"
grep -qF 'vm.scheduleSearchBackfill(searchQuery)' "$UI_MAIN" ||
  missing="$missing MainScreen 没接线 vm.scheduleSearchBackfill(searchQuery)"
if [ -f "$SBT104" ]; then
  for t104 in '补拉常量对齐 web（250ms 去抖、100 条一页、5 页、400 行、连续 2 页零新增）' \
               'searchRowMatches 两字段大小写不敏感子串（名称、工作区名称）' \
               'searchRowMatches 简单搜索不搜 preview（正文走高级搜索）' \
               '初始进度：页行命中零新增全 0、未停、可带起链游标' \
               '该不该继续补拉：停止原因按优先级返回' \
               '记录一页：累加页行命中、新增命中重置零新增、游标取本页最后一行' \
               '空页 ⇒ exhausted；补拉有界（5 页、400 行、连续两页零新增）' \
               '源码锚点：ViewModel 补拉走 sessions(before=游标, hideEmpty) 且 Ui 过滤用 searchRowMatches'; do
    grep -qF "$t104" "$SBT104" || missing="$missing SearchBackfillTest 缺「$t104」用例"
  done
else
  missing="$missing 缺单测 SearchBackfillTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#104 android-search-backfill-r1：searchRowMatches 两字段唯一判据（name/workspaceNameOf(cwd)，preview 不进简单搜索，searchRelevance 同闸门）+ DrawerRows 补拉纯函数（250ms/100/5 页/400 行/2 页零新增）+ ViewModel 去抖链 sessions(before=游标, hideEmpty) 整页并入 + Ui 接线 + SearchBackfillTest 7 条在册"
else
  fail "#104 android-search-backfill-r1 搜索补拉缺:$missing"
fi


# ---------- #105 dispatch-r12 lane A2：活跃数量控制通道（U2）+ 会话级不活跃标记（U1） ----------
#   口径（PLAN dispatch-r12 §1.1 / §2 U1+U2）：
#   Api：settingsGet/settingsSet(maxLive)/sessionInactive(id,inactive)/liveSessions()（走 ProtocolPaths 契约 id）+ SessionItem 新增
#     inactive/liveness/parked/isStreaming/isCompacting（旧服务端缺字段降级 false/null）；ProtocolConst 增 EVENT_SESSION_LIVE/
#     EVENT_LIVE_SESSIONS 与 invalid_inactive/invalid_max_live/invalid_settings/session_not_found；
#   ViewModel：loadActiveSettingsFor(hostId)（apiFor 不借 ensureApi，串台早退）、setMaxLiveFor(hostId)（limits.min/max 校验）、
#     setSessionInactiveFor(hostId)（成功后 refreshSessions + 重拉活跃清单）；
#   Settings：HostSettingsPage 新增「活跃会话」段（活跃 N/M + 上限步进/输入/保存 + 回收槽位按钮 + 失败降级）；
#   Ui：抽屉会话菜单「回收槽位（标记不活跃）」/「取消不活跃标记」。
#   阴性控制（实测见 plans/dispatch-r12/LANE-A2.md）：a) 把 settingsSet 改成不走 ProtocolPaths("settings-set") ⇒ #105 红；
#   b) 去掉 setMaxLiveFor 的 min/max 校验 ⇒ #105 红；c) 删掉会话菜单「回收槽位」项 ⇒ #105 红。
LF105="$REPO/app/src/main/java/dev/pi/hub/LiveFrame.kt"
LFT105="$HUB_TESTS/LiveFrameTest.kt"
PC105="$REPO/app/src/main/java/dev/pi/hub/ProtocolConst.kt"
missing=""
API105="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
for fn105 in 'fun settingsGet(): HubSettings' 'fun settingsSet(maxLive: Int?): HubSettings' 'fun sessionInactive(id: String, inactive: Boolean): SessionInactiveResult' 'fun liveSessions(): List<SessionItem>'; do
  grep -qF "$fn105" "$API105" || missing="$missing Api 缺 $fn105"
done
SG105=$(awk '/fun settingsGet\(\)/{b=1} b{print} b && /^    }$/{exit}' "$API105")
grep -qF 'ProtocolPaths.path("settings-get")' <<< "$SG105" || missing="$missing settingsGet 没走 ProtocolPaths.path(\"settings-get\")"
SS105=$(awk '/fun settingsSet\(/{b=1} b{print} b && /^    }$/{exit}' "$API105")
grep -qF 'ProtocolPaths.path("settings-set")' <<< "$SS105" || missing="$missing settingsSet 没走 ProtocolPaths.path(\"settings-set\")"
grep -qF '"POST"' <<< "$SS105" || missing="$missing settingsSet 不是 POST"
grep -qF 'put("maxLive", maxLive ?: JSONObject.NULL)' <<< "$SS105" || missing="$missing settingsSet body 缺 maxLive（null 要写 JSONObject.NULL）"
SF105=$(awk '/private fun settingsFrom\(/{b=1} b{print} b && /^    }$/{exit}' "$API105")
for k105 in 'optJSONObject("settings")' 'optJSONObject("effective")' 'optJSONObject("limits")' 'optJSONObject("live")' 'optStringOrNull("error")'; do
  grep -qF "$k105" <<< "$SF105" || missing="$missing settingsFrom 没解析 $k105"
done
SI105=$(awk '/fun sessionInactive\(/{b=1} b{print} b && /^    }$/{exit}' "$API105")
grep -qF 'ProtocolPaths.path("session-inactive", "id" to id)' <<< "$SI105" || missing="$missing sessionInactive 没走 ProtocolPaths.path(\"session-inactive\", \"id\" to id)"
grep -qF 'put("inactive", inactive)' <<< "$SI105" || missing="$missing sessionInactive 请求体缺 {inactive}"
grep -qF 'optInt("stopped", 0)' <<< "$SI105" || missing="$missing sessionInactive 没解析 stopped"
grep -qF 'optBoolean("ok")' <<< "$SI105" || missing="$missing sessionInactive 没解析 ok"
LS105=$(awk '/fun liveSessions\(\)/{b=1} b{print} b && /^    }$/{exit}' "$API105")
grep -qF '?live=1' <<< "$LS105" || missing="$missing liveSessions 没带 ?live=1"
grep -qF 'sessionRowOf(s)' <<< "$LS105" || missing="$missing liveSessions 没走 sessionRowOf 同口径解析"
for f105 in 'val inactive: Boolean = false' 'val liveness: String? = null' 'val parked: Boolean = false' 'val isStreaming: Boolean = false' 'val isCompacting: Boolean = false'; do
  grep -qF "$f105" "$API105" || missing="$missing SessionItem 缺 $f105"
done
ROW105=$(awk '/internal fun sessionRowOf\(/{b=1} b{print} b && /^\)$/{exit}' "$API105")
for f105 in 's.optBoolean("inactive", false)' 'normalizeLiveness(s.optStringOrNull("liveness"))' 's.optBoolean("parked", false)' 's.optBoolean("isStreaming", false)' 's.optBoolean("isCompacting", false)'; do
  grep -qF "$f105" <<< "$ROW105" || missing="$missing sessionRowOf 缺 $f105"
done
for c105 in 'EVENT_SESSION_LIVE = "session_live"' 'EVENT_LIVE_SESSIONS = "live_sessions"' 'ERROR_INVALID_INACTIVE = "invalid_inactive"' 'ERROR_INVALID_MAX_LIVE = "invalid_max_live"' 'ERROR_INVALID_SETTINGS = "invalid_settings"' 'ERROR_SESSION_NOT_FOUND = "session_not_found"'; do
  grep -qF "$c105" "$PC105" || missing="$missing ProtocolConst 缺 $c105"
done
LOAD105=$(vm_fn_body loadActiveSettingsFor)
if [ -z "$LOAD105" ]; then missing="$missing 抽不到 ViewModel.loadActiveSettingsFor"; else
  grep -qF 'apiFor(hostId).settingsGet()' <<< "$LOAD105" || missing="$missing loadActiveSettingsFor 没调 apiFor(hostId).settingsGet()"
  grep -qF 'apiFor(hostId).liveSessions()' <<< "$LOAD105" || missing="$missing loadActiveSettingsFor 没调 apiFor(hostId).liveSessions()"
  grep -qF 'if (_state.value.activeSettings.hostId != hostId) return@launch' <<< "$LOAD105" || missing="$missing loadActiveSettingsFor 缺串台早退"
  grep -qF 'ensureApi()' <<< "$LOAD105" && missing="$missing loadActiveSettingsFor 直接用了 ensureApi()（非激活主机串台）"
fi
MAX105=$(vm_fn_body setMaxLiveFor)
if [ -z "$MAX105" ]; then missing="$missing 抽不到 ViewModel.setMaxLiveFor"; else
  grep -qF 'cur.settings?.minMaxLive ?: 0' <<< "$MAX105" || missing="$missing setMaxLiveFor 没读 limits.min"
  grep -qF 'cur.settings?.maxMaxLive ?: 1_000_000' <<< "$MAX105" || missing="$missing setMaxLiveFor 没读 limits.max"
  grep -qF 'apiFor(hostId).settingsSet(maxLive)' <<< "$MAX105" || missing="$missing setMaxLiveFor 没调 apiFor(hostId).settingsSet(maxLive)"
  grep -qF 'activeSettingsErrorText(err)' <<< "$MAX105" || missing="$missing setMaxLiveFor 失败没走 activeSettingsErrorText（401/400 提示）"
  grep -qF 'ensureApi()' <<< "$MAX105" && missing="$missing setMaxLiveFor 直接用了 ensureApi()"
fi
SIN105=$(vm_fn_body setSessionInactiveFor)
if [ -z "$SIN105" ]; then missing="$missing 抽不到 ViewModel.setSessionInactiveFor"; else
  grep -qF 'apiFor(hostId).sessionInactive(id, inactive)' <<< "$SIN105" || missing="$missing setSessionInactiveFor 没调 apiFor(hostId).sessionInactive"
  grep -qF 'refreshSessions(force = true)' <<< "$SIN105" || missing="$missing setSessionInactiveFor 成功后没刷新会话列表"
  grep -qF 'loadActiveSettingsFor(hostId, force = true)' <<< "$SIN105" || missing="$missing setSessionInactiveFor 成功后没重拉活跃清单/计数"
  grep -qF 'ensureApi()' <<< "$SIN105" && missing="$missing setSessionInactiveFor 直接用了 ensureApi()"
fi
grep -qF 'fun setSessionInactive(id: String, inactive: Boolean)' "$VM" || missing="$missing ViewModel 缺 setSessionInactive 便捷入口"
for s105 in 'SectionLabel(t("settings.hostDetail.liveSessions"))' 'ActiveSessionsSection(' 'ActiveSessionsBody(' 'LaunchedEffect(hostId) { vm.loadActiveSettingsFor(hostId) }' 'settings.active.count' 'settings.active.effective' 'settings.active.save' 'settings.active.mustBeInteger' 'settings.active.reclaim' 'vm.setMaxLiveFor(hostId, it)' 'vm.setSessionInactiveFor(hostId, row.id, true)' 'settings.active.notLoaded'; do
  grep -qF "$s105" "$SETTINGS_KT" || missing="$missing Settings 缺 $s105"
done
grep -qF 'SheetAction(t("ui.reclaimInactive")) { vm.setSessionInactive(target.item.id, true) }' "$UI_MAIN" || missing="$missing 会话菜单缺「回收槽位（标记不活跃）」入口"
grep -qF 'SheetAction(t("ui.unmarkInactive")) { vm.setSessionInactive(target.item.id, false) }' "$UI_MAIN" || missing="$missing 会话菜单缺「取消不活跃标记」入口"
[ -f "$LF105" ] || missing="$missing 缺 LiveFrame.kt"
if [ -f "$LFT105" ]; then
  for t105 in 'liveness 三态解析：active parked inactive 与未知值归一' 'active 优先：干活中（status-isStreaming-isCompacting-lastStatus）即使 liveness=parked 也绝不判待唤醒' 'parked 旧服务端兼容：无 liveness 字段只有 parked 布尔' 'live false：活跃清单删行，抽屉行只标非 live 不删历史行' 'live_sessions 快照全量替换活跃清单并保留已载入的展示字段' '未知字段与未知帧忽略：不破坏已识别字段' '活跃控制错误文案：401-400 错误码-404 各有明确提示'; do
    grep -qF "$t105" "$LFT105" || missing="$missing LiveFrameTest 缺「$t105」用例"
  done
else
  missing="$missing 缺单测 LiveFrameTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#105 活跃数量控制通道 + 会话不活跃：Api settingsGet/settingsSet/sessionInactive/liveSessions（ProtocolPaths 契约 id + 旧服务端降级）+ SessionItem inactive/liveness/parked/isStreaming + ProtocolConst 新常量 + VM loadActiveSettingsFor/setMaxLiveFor(limits 校验)/setSessionInactiveFor（apiFor 按主机）+ Settings 活跃会话段（N/M、步进/输入/保存、回收槽位、失败隐藏）+ Ui 会话菜单回收/取消 + LiveFrameTest 在册"
else
  fail "#105 活跃数量控制通道缺:$missing"
fi

# ---------- #106 dispatch-r12 lane A2 / P3 mobile-live-parked-r1：live/parked/liveness/inactive 消费 ----------
#   口径（PLAN dispatch-r12 §1.2 / §1.2b + INTERACTION-AUDIT §4 #2）：
#   LiveFrame.kt 纯函数叶子：parseLiveStatusFrame（session_live/live_sessions）+ effectiveLiveness（active 优先 / parked 旧服务端兼容）+
#     sessionLivenessBadge（active 绝不待唤醒；idle+parked=待唤醒；非 live+inactive=不活跃）+ liveRowStatusLabel +
#     applyLiveFrameToSessions（抽屉行 patch）+ reduceLiveRows（live:false 删行 / 快照全量替换）；
#   ViewModel.applyEvent 在「当前会话早退」之前分流程全局 live 帧并 patch 抽屉行 + 活跃清单 + 重算 liveCount；
#   Ui.SessionRow 消费 sessionLivenessBadge；openSession 打开已标记 inactive 会话前先 sessionInactive(id,false) 复活。
#   阴性控制（实测见 plans/dispatch-r12/LANE-A2.md）：a) 删 effectiveLiveness 的 active 早退 ⇒ 本判据 + LiveFrameTest 必红；
#   b) live 帧分流挪到 currentId 早退之后 ⇒ 顺序断言必红；c) 删 openSession 的 sessionInactive 复活 ⇒ #106 红。
missing=""
for fn106 in 'fun parseLiveStatusFrame(raw: String): LiveStatusFrame?' 'fun effectiveLiveness(' 'fun sessionLivenessBadge(session: SessionItem): String?' 'fun liveRowStatusLabel(session: SessionItem): String' 'fun applyLiveFrameToSessions(' 'fun reduceLiveRows('; do
  grep -qF "$fn106" "$LF105" 2>/dev/null || missing="$missing LiveFrame.kt 缺 $fn106"
done
EFF106=$(awk '/internal fun effectiveLiveness\(/{b=1} b{print} b && /^}$/{exit}' "$LF105")
if [ -z "$EFF106" ]; then missing="$missing 抽不到 effectiveLiveness"; else
  grep -qF 'if (!live) return LIVENESS_INACTIVE' <<< "$EFF106" || missing="$missing effectiveLiveness 缺非 live ⇒ inactive"
  grep -qF 'if (active) return LIVENESS_ACTIVE' <<< "$EFF106" || missing="$missing effectiveLiveness 缺 active 优先早退（U4 误判待唤醒）"
  grep -qF 'else -> if (parked) LIVENESS_PARKED else LIVENESS_INACTIVE' <<< "$EFF106" || missing="$missing effectiveLiveness 缺 parked 旧服务端兼容兜底"
fi
RED106=$(awk '/internal fun reduceLiveRows\(/{b=1} b{print} b && /^    }$/{exit}' "$LF105")
grep -qF 'current.filterNot { it.id == patch.id }' <<< "$RED106" || missing="$missing reduceLiveRows 缺 live:false 删行"
grep -qF 'frame.rows.map { patch ->' <<< "$RED106" || missing="$missing reduceLiveRows 缺快照全量替换"
APPLY106=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM")
line_live106=$(grep -nF 'if (type == ProtocolConst.EVENT_SESSION_LIVE || type == ProtocolConst.EVENT_LIVE_SESSIONS) {' <<< "$APPLY106" | head -1 | cut -d: -f1)
line_early106=$(grep -nF 'if (_state.value.currentId != id) return' <<< "$APPLY106" | head -1 | cut -d: -f1)
if [ -z "$line_live106" ]; then
  missing="$missing applyEvent 缺全局 live 帧（EVENT_SESSION_LIVE/EVENT_LIVE_SESSIONS）分流"
elif [ -z "$line_early106" ] || [ "$line_live106" -ge "$line_early106" ]; then
  missing="$missing applyEvent 的全局 live 帧分流不在 currentId 早退之前（live=${line_live106:-?} early=${line_early106:-?}）"
fi
LIVE106=$(awk '/^internal fun applyLiveStatusFrameToState\(/{b=1} b{print} b && /^}$/{exit}' "$VM")
if [ -z "$LIVE106" ]; then missing="$missing 抽不到 ViewModel.applyLiveStatusFrameToState"; else
  # dispatch-r13 A-LIVE（U4）：随纯函数从 onLiveStatusFrame 抽出（意图/谓词不变，只是抽到可 JVM 单测的顶层函数），
  # 全局流与 per-session SSE 共用这一份；onLiveStatusFrame 只做 JSONObject → 原始文本适配。
  grep -qF 'parseLiveStatusFrame(raw)' <<< "$LIVE106" || missing="$missing applyLiveStatusFrameToState 没走 parseLiveStatusFrame"
  grep -qF 'applyLiveFrameToSessions(st.sessions, frame)' <<< "$LIVE106" || missing="$missing applyLiveStatusFrameToState 没 patch 抽屉行"
  grep -qF 'reduceLiveRows(aset.liveSessions, frame)' <<< "$LIVE106" || missing="$missing applyLiveStatusFrameToState 没更新活跃清单"
  grep -qF 'settings.copy(liveCount = nextLive.size)' <<< "$LIVE106" || missing="$missing applyLiveStatusFrameToState 没重算 liveCount（倒数）"
fi
ONLIVE106=$(vm_fn_body onLiveStatusFrame)
[ -n "$ONLIVE106" ] || missing="$missing 抽不到 ViewModel.onLiveStatusFrame"
grep -qF 'applyLiveStatusFrameToState(it, raw)' <<< "$ONLIVE106" || missing="$missing onLiveStatusFrame 没走纯函数 applyLiveStatusFrameToState"
ROW106=$(awk '/private fun SessionRow\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
grep -qF 'val livenessBadge = sessionLivenessBadge(session)' <<< "$ROW106" || missing="$missing Ui.SessionRow 没消费 sessionLivenessBadge"
grep -qF 'if (rowStatusTag != null)' <<< "$ROW106" || missing="$missing Ui.SessionRow 没渲染行内状态文字徽标 rowStatusTag（由 livenessBadge + active 生成中派生）"
OPEN106=$(vm_fn_body openSession)
if [ -z "$OPEN106" ]; then missing="$missing 抽不到 ViewModel.openSession"; else
  grep -qF 'val reviveSession = session.inactive' <<< "$OPEN106" || missing="$missing openSession 没读 session.inactive 复活判据"
  grep -qF 'ensureApi().sessionInactive(session.id, inactive = false)' <<< "$OPEN106" || missing="$missing openSession 打开已标记 inactive 的会话前没先复活"
  grep -qF 'runCatching { ensureApi().sessionInactive(session.id, inactive = false) }' <<< "$OPEN106" || missing="$missing openSession 的会话复活没包 runCatching（失败会阻断打开）"
fi
if [ -z "$missing" ]; then
  pass "#106 mobile-live-parked-r1 + 会话 inactive：LiveFrame 纯函数（parseLiveStatusFrame/effectiveLiveness active 优先/parked 旧兼容/sessionLivenessBadge/liveRowStatusLabel/applyLiveFrameToSessions/reduceLiveRows live:false 删行+快照全量替换）+ applyEvent 早退前分流 patch 行/清单/liveCount + SessionRow 徽标消费 + openSession 先 sessionInactive(false) 复活（失败不阻断）+ LiveFrameTest 11 条在册"
else
  fail "#106 live/parked/liveness 消费缺:$missing"
fi

# ---------- #107 dispatch-r12 lane A3：安卓状态展示统一（组头蓝转圈/绿未读 + 会话行固定槽位） ----------
#   口径（PLAN dispatch-r12 §1.2c #3，与 web W2 同口径）：
#   ① 工作区组头：组内有活跃（active/生成中，statusBadge==SPINNER 或 effectiveLiveness==active）⇒ 蓝色转圈（c.primary）；
#      否则有已完成未读（UNREAD，基于 readAt/newestIds 现有口径）⇒ 绿色圆点（c.success）；否则不显示；绿点绝不表示活跃；
#   ② 会话行（用户 2026-12-17 追加）：不再前置蓝转圈/状态槽位、标题不缩进；仅工作区组头用蓝转圈；
#      行内状态只用文字徽标（生成中绿色 / 待唤醒 / 不活跃）trailing；
#   ③ active 绝不显示待唤醒（lastStatus=running 的转圈行也不叠不活跃徽标）；刷新/列表/SSE patch 后组头指示器随状态重算；
#   ④ 单测 DrawerStatusIndicatorTest.kt。
#   阴性控制（实测见 plans/dispatch-r12/LANE-A3.md）：a) workspaceHeaderIndicator 把 active 判成 UNREAD（绿点表示活跃）⇒ 本判据红；
#   b) SessionRow 槽位改回有符号才画（无固定占位）⇒ 槽位无条件断言红；c) sessionLivenessBadge 去掉 active 压制（待唤醒可显示在 active 上）⇒ #107 + 单测红。
missing=""
# PLAN-IMPL4 EXTRACT（A14）：WorkspaceHeaderIndicator 枚举与 workspaceHeaderIndicator 已抽到纯 Kotlin 文件
# `WorkspaceHeader.kt`（A6/A5 纯逻辑层）；workspaceGroupIndicator 仍在 Ui.kt。
WH_FILE107="$REPO/app/src/main/java/dev/pi/hub/WorkspaceHeader.kt"
[ -f "$WH_FILE107" ] || missing="$missing 缺 WorkspaceHeader.kt（组头指示器纯函数）"
for fn107 in 'internal enum class WorkspaceHeaderIndicator' 'internal fun workspaceHeaderIndicator('; do
  grep -qF "$fn107" "$WH_FILE107" || missing="$missing WorkspaceHeader.kt 缺 $fn107"
done
grep -qF 'internal fun workspaceGroupIndicator(' "$UI_MAIN" || missing="$missing Ui 缺 internal fun workspaceGroupIndicator("
grep -qF 'internal const val SESSION_STATUS_SLOT_DP = 16' "$UI_MAIN" || missing="$missing Ui 缺 SESSION_STATUS_SLOT_DP = 16 常量"
WHI107=$(awk '/internal fun workspaceHeaderIndicator\(/{b=1} b{print} b && /^}$/{exit}' "$WH_FILE107")
if [ -z "$WHI107" ]; then missing="$missing 抽不到 workspaceHeaderIndicator"; else
  ACT_LN107=$(grep -nF 'hasActive -> WorkspaceHeaderIndicator.SPINNER' <<< "$WHI107" | head -1 | cut -d: -f1)
  UNR_LN107=$(grep -nF 'hasUnread -> WorkspaceHeaderIndicator.UNREAD' <<< "$WHI107" | head -1 | cut -d: -f1)
  if [ -z "$ACT_LN107" ]; then
    missing="$missing workspaceHeaderIndicator 缺 hasActive -> SPINNER（活跃必须是蓝转圈）"
  elif [ -z "$UNR_LN107" ] || [ "$ACT_LN107" -ge "$UNR_LN107" ]; then
    missing="$missing workspaceHeaderIndicator 的活跃判断不在未读之前（active=蓝转圈 必须压过 unread=绿点，绿点绝不表示活跃）"
  fi
fi
WGI107=$(awk '/internal fun workspaceGroupIndicator\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
if [ -z "$WGI107" ]; then missing="$missing 抽不到 workspaceGroupIndicator"; else
  grep -qF 'badge == SessionBadge.SPINNER || effectiveLiveness(s) == LIVENESS_ACTIVE' <<< "$WGI107" ||
    missing="$missing workspaceGroupIndicator 的活跃判据没同时覆盖 statusBadge==SPINNER 与 effectiveLiveness==active"
  grep -qF 'badge == SessionBadge.UNREAD' <<< "$WGI107" ||
    missing="$missing workspaceGroupIndicator 的未读判据没复用 statusBadge==UNREAD（readAt/newest 口径）"
  grep -qF 'isNewestInWorkspace = s.id in newestSessionIds && s.id != currentId' <<< "$WGI107" ||
    missing="$missing workspaceGroupIndicator 没把 newestSessionIds 传给 statusBadge（并按 currentId 排除当前会话绿点）"
  grep -qF 'currentId: String? = null' <<< "$WGI107" ||
    missing="$missing workspaceGroupIndicator 缺 currentId 参数（与 web newestUnreadIdsByWorkspace 同口径）"
fi
HEADER107=$(awk '/^private fun WorkspaceHeader\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
if [ -z "$HEADER107" ]; then missing="$missing 抽不到 WorkspaceHeader"; else
  grep -qF 'val indicator = remember(sessions, readAt, newestSessionIds, currentId) {' <<< "$HEADER107" ||
    missing="$missing WorkspaceHeader 的组头指示器没有按 sessions/readAt/newestSessionIds/currentId 重算（刷新/SSE patch 后陈旧）"
  grep -qF 'workspaceGroupIndicator(sessions, readAt, newestSessionIds, currentId)' <<< "$HEADER107" ||
    missing="$missing WorkspaceHeader 没走纯函数 workspaceGroupIndicator（含 currentId）"
  BLK107=$(awk '/Box\(Modifier.size\(SESSION_STATUS_SLOT_DP.dp\)/{b=1} b{print} b && /^        }$/{exit}' <<< "$HEADER107")
  grep -qF 'WorkspaceHeaderIndicator.SPINNER' <<< "$BLK107" || missing="$missing 组头缺活跃转圈分支"
  grep -qF 'color = c.primary' <<< "$BLK107" || missing="$missing 组头活跃转圈不是蓝色（c.primary）"
  grep -qF 'WorkspaceHeaderIndicator.UNREAD' <<< "$BLK107" || missing="$missing 组头缺未读绿点分支"
  grep -qF 'background(c.success)' <<< "$BLK107" || missing="$missing 组头未读点不是绿色（c.success）"
fi
ROW107=$(awk '/^private fun SessionRow\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
if [ -z "$ROW107" ]; then missing="$missing 抽不到 SessionRow"; else
  grep -qF 'Modifier.size(SESSION_STATUS_SLOT_DP.dp)' <<< "$ROW107" &&
    missing="$missing SessionRow 仍有前置状态槽位（会话不再缩进，槽位只能在工作区组头）"
  grep -qF 'when (badge) {' <<< "$ROW107" &&
    missing="$missing SessionRow 仍有前置 when(badge) 状态符号块"
  grep -qF 'CircularProgressIndicator' <<< "$ROW107" &&
    missing="$missing SessionRow 仍有蓝色转圈（仅工作区组头使用蓝转圈）"
  grep -qF 'val rowStatusTag = when' <<< "$ROW107" ||
    missing="$missing SessionRow 缺行内文字状态徽标 rowStatusTag"
  grep -qF -- '-> t("live.generating")' <<< "$ROW107" ||
    missing="$missing SessionRow 缺「生成中」文字标识"
  grep -qF 'if (rowStatusTag != null)' <<< "$ROW107" ||
    missing="$missing SessionRow 丢了行内文字状态徽标渲染（生成中/待唤醒/不活跃）"
  grep -qF 'color = if (rowStatusTag == t("live.inactive")) c.secondary else c.success' <<< "$ROW107" ||
    missing="$missing SessionRow 状态文字徽标颜色不对（生成中/待唤醒绿色，不活跃次级色）"
fi
LFB107=$(awk '/internal fun sessionLivenessBadge\(/{b=1} b{print} b && /^}$/{exit}' "$LF105")
if [ -z "$LFB107" ]; then missing="$missing 抽不到 sessionLivenessBadge"; else
  grep -qF 'lv == LIVENESS_ACTIVE || spinnerEvidence -> null' <<< "$LFB107" ||
    missing="$missing sessionLivenessBadge 没有压制 active（active/生成中 绝不显示待唤醒）"
  SUP_LN107=$(grep -nF 'lv == LIVENESS_ACTIVE || spinnerEvidence -> null' <<< "$LFB107" | head -1 | cut -d: -f1)
  PARK_LN107=$(grep -nF 'live.parked' <<< "$LFB107" | head -1 | cut -d: -f1)
  if [ -z "$SUP_LN107" ] || [ -z "$PARK_LN107" ] || [ "$SUP_LN107" -ge "$PARK_LN107" ]; then
    missing="$missing sessionLivenessBadge 的 active 压制不在所有「待唤醒」分支之前（sup@${SUP_LN107:-?} parked@${PARK_LN107:-?}：待唤醒会显示在 active 行上）"
  fi
  grep -qF 'val spinnerEvidence = session.lastStatus?.trim()?.equals("running", ignoreCase = true) == true' <<< "$LFB107" ||
    missing="$missing sessionLivenessBadge 没把 lastStatus=running 当转圈/active 证据压制徽标"
  grep -qF 'session.live && lv == LIVENESS_PARKED -> Strings.t("live.parked")' <<< "$LFB107" ||
    missing="$missing sessionLivenessBadge 待唤醒不是 idle+parked 口径"
fi
DRAWER107=$(awk '/^private fun DrawerContent\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
grep -qF 'readAt = st.readAt' <<< "$DRAWER107" || missing="$missing DrawerContent 没把 readAt 传给 WorkspaceHeader"
grep -qF 'newestSessionIds = newestSessionIds' <<< "$DRAWER107" || missing="$missing DrawerContent 没把 newestSessionIds 传给 WorkspaceHeader"
DSI107="$HUB_TESTS/DrawerStatusIndicatorTest.kt"
if [ -f "$DSI107" ]; then
  n_dsi107=$(grep -c '@Test' "$DSI107")
  [ "${n_dsi107:-0}" -ge 7 ] || missing="$missing DrawerStatusIndicatorTest @Test=$n_dsi107<7"
  for t107 in '组头指示器优先级：活跃 ⇒ 蓝转圈压过未读，绿点只给已完成未读' \
               '组头指示器：组内有活跃会话 ⇒ SPINNER（即使同时有未读绿点会话）' \
               '组头指示器：无活跃且最新已完成未读 ⇒ UNREAD；已读或非最新未读 ⇒ NONE' \
               '组头指示器：待唤醒（idle+parked）与不活跃不算活跃 ⇒ 不显示转圈' \
               'active 绝不显示待唤醒：转圈行压制判活徽标（lastStatus=running 也不显示不活跃）' \
               'SSE patch 后组头指示器随状态重算（未读绿点 ⇒ 活跃转圈）' \
               '会话行无前置状态槽位锚点：仅组头用蓝转圈、会话行只用文字状态徽标'; do
    grep -qF "$t107" "$DSI107" || missing="$missing DrawerStatusIndicatorTest 缺「$t107」用例"
  done
else
  missing="$missing 缺单测 DrawerStatusIndicatorTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#107 安卓状态展示统一（用户 2026-12-17 追加后）：组头 workspaceHeaderIndicator 活跃⇒蓝色转圈压过未读、仅已完成未读⇒绿色圆点（readAt/newest 口径）、绿点不表示活跃；SessionRow 无前置状态槽位/蓝转圈、标题不缩进，行内只用文字状态徽标（生成中绿色/待唤醒/不活跃 trailing，active 绝不待唤醒/lastStatus=running 压制）；组头随 sessions/readAt/SSE patch 重算；DrawerStatusIndicatorTest 7 条在册"
else
  fail "#107 安卓状态展示统一缺:$missing"
fi

# ---------- #108 dispatch-r13 lane A-ATT：附件输入区 + 撤回编辑 + 已发送附件点击交互统一（对齐 DeepSeek 网页版） ----------
#   口径（PLAN dispatch-r13 §1.3 / INTERACTION-SPEC U2 / DUAL-CLIENT-ALIGN R12-1）：
#   ① 输入区附件卡片（AttachmentCard）整卡可点（图片全屏预览 / 文档本地打开或下载面板）+ 可移除；
#   ② 正常发送框 / 队列撤回并编辑 / 回滚编辑（内联编辑 + 回滚对话框）共用同一附件卡片与去向判据；
#      撤回编辑恢复原文时同时把附件登记回输入区（queuedAttachments：enqueuePrompt 收到 disposition:queued 登记，
#      queueEdit/queueEditAll/abort 取回时 restoredPendingAttachments，queueRemove/SSE queue 帧/删除会话消费）；
#   ③ 已发送消息附件（含历史 `[附件] <path>` 尾注）卡片可点：messageAttachmentTap 统一去向——图片走 FullScreenImage，
#      有 hub 路径走 FileDownloadSheet（保存到下载/用其他应用打开/复制路径），本地 uri 用其他应用打开，失效也有明确提示，绝不无反应。
#   阴性控制（实测见 plans/dispatch-r13/LANE-A-ATT.md）：a) InputBar 卡片去掉 onClick/改回不可点 ⇒ 本判据 + 单测红；
#   b) dequeuePlan 不返回 records/tailPaths 或三层取回路径不调 restoredPendingAttachments ⇒ 本判据 + 单测红；
#   c) openSentAttachment 对无 hub/失效附件不弹提示（点击无反应）或改回旧 when 分支无 EXPIRED 提示 ⇒ 本判据红；
#   d) 去掉 enqueuePrompt 的 disposition==queued 登记 ⇒ 本判据 + 单测源码锚点红。
ATT108="$REPO/app/src/main/java/dev/pi/hub/Attachments.kt"
ATT_T108="$HUB_TESTS/AttachmentInteractionTest.kt"
missing=""
# PLAN-IMPL4 EXTRACT（A14）：AttachmentTapAction 枚举与 attachmentTapAction/pendingAttachmentTap/
# messageAttachmentTap 已抽到纯 Kotlin 文件 `AttachmentIntent.kt`；Attachments.kt 只留 Compose 卡片等。
ATT_INTENT108="$REPO/app/src/main/java/dev/pi/hub/AttachmentIntent.kt"
[ -f "$ATT_INTENT108" ] || missing="$missing 缺 AttachmentIntent.kt（附件点击去向纯函数）"
for needle108 in 'internal enum class AttachmentTapAction' 'internal fun attachmentTapAction(' \
                  'internal fun pendingAttachmentTap(' 'internal fun messageAttachmentTap('; do
  grep -qF "$needle108" "$ATT_INTENT108" || missing="$missing AttachmentIntent.kt 缺 $needle108"
done
for needle108 in 'fun AttachmentCard(' 'val hubPath: String? = null' \
                  'internal fun restoredPendingAttachments(' 'internal fun mergePendingAttachments(' \
                  'internal fun attachPendingHubPaths('; do
  grep -qF "$needle108" "$ATT108" || missing="$missing Attachments.kt 缺 $needle108"
done
TAP108=$(awk '/internal fun attachmentTapAction\(/{b=1} b{print} b && /^}$/{exit}' "$ATT_INTENT108")
for branch108 in 'isImage && !uri.isNullOrBlank() -> AttachmentTapAction.PREVIEW_IMAGE' \
                  '!hubPath.isNullOrBlank() -> AttachmentTapAction.DOWNLOAD_SHEET' \
                  '!uri.isNullOrBlank() -> AttachmentTapAction.OPEN_LOCAL' \
                  'else -> AttachmentTapAction.EXPIRED'; do
  grep -qF "$branch108" <<< "$TAP108" || missing="$missing attachmentTapAction 缺分支 $branch108"
done
CARD108=$(awk '/^fun AttachmentCard\(/{b=1} b{print} b && /^}$/{exit}' "$ATT108")
grep -qF 'clickable { onClick() }' <<< "$CARD108" || missing="$missing AttachmentCard 卡片不可点（缺 clickable { onClick() }）"
grep -qF 'if (onRemove != null)' <<< "$CARD108" || missing="$missing AttachmentCard 缺可移除分支"
INPUT108=$(awk '/private fun InputBar\(/{b=1} b{print} /^internal const val INPUT_ACTION_STOP/{exit}' "$UI_MAIN")
if [ -z "$INPUT108" ]; then missing="$missing 抽不到 InputBar 函数体"; else
  grep -qF 'AttachmentCard(' <<< "$INPUT108" || missing="$missing InputBar 附件卡片没走共享 AttachmentCard"
  grep -qF 'onClick = { openPendingAttachment(att) }' <<< "$INPUT108" || missing="$missing 输入区附件卡片不可点（缺 onClick = openPendingAttachment）"
  grep -qF 'onRemove = { onRemoveAttachment(att.id) }' <<< "$INPUT108" || missing="$missing 输入区附件卡片不可移除"
  grep -qF 'pendingAttachmentTap(att)' <<< "$INPUT108" || missing="$missing 输入区附件点击没走统一去向判据 pendingAttachmentTap"
  grep -qF 'FullScreenImage(' <<< "$INPUT108" || missing="$missing 输入区图片附件点击没走全屏查看器"
  grep -qF 'onOpenFile = { vm.openFileSheet(it) }' "$UI_MAIN" || missing="$missing MainScreen 没给 InputBar 接文件下载面板（带 hub 路径附件）"
fi
MSG108=$(awk '/private fun MessageItem\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
if [ -z "$MSG108" ]; then missing="$missing 抽不到 MessageItem"; else
  grep -qF 'messageAttachmentTap(att)' <<< "$MSG108" || missing="$missing MessageItem 附件点击没走统一去向判据 messageAttachmentTap"
  grep -qF 'onOpenFile(FileRef(raw = path, path = path, name = att.name))' <<< "$MSG108" || missing="$missing 已发送文档附件没接下载/保存面板"
  grep -qF 'AttachmentTapAction.EXPIRED ->' <<< "$MSG108" || missing="$missing 失效附件点击没有明确提示分支（会点击无反应）"
  grep -qF 'ui.attachmentExpiredDetail' <<< "$MSG108" || missing="$missing 失效附件提示文案缺失"
  grep -qF 'attachments = msg.attachments,' <<< "$MSG108" || missing="$missing 内联编辑框没把原消息附件带进同一卡片口径"
  grep -qF 'attachments = tail.userMsg.attachments,' <<< "$MSG108" || missing="$missing 回滚编辑对话框没把原消息附件带进同一卡片口径"
fi
EDITBOX108=$(awk '/private fun MessageEditBox\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
grep -qF 'AttachmentCard(' <<< "$EDITBOX108" || missing="$missing MessageEditBox 没复用 AttachmentCard"
grep -qF 'onRemove = { kept = kept - att }' <<< "$EDITBOX108" || missing="$missing MessageEditBox 附件不可移除"
grep -qF 'onSubmit(value, kept)' <<< "$EDITBOX108" || missing="$missing MessageEditBox 提交没带上保留的附件"
ROLLBACK108=$(awk '/private fun RollbackEditDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN")
grep -qF 'AttachmentCard(' <<< "$ROLLBACK108" || missing="$missing RollbackEditDialog 没复用 AttachmentCard"
grep -qF 'onSubmit(value, kept)' <<< "$ROLLBACK108" || missing="$missing RollbackEditDialog 提交没带上保留的附件"
for needle108 in 'fun recordQueuedAttachments(' 'fun queuedAttachmentSnapshot(' 'fun dropQueuedAttachments(' \
                  'fun removedQueueTexts(' 'fun restoredQueuedAttachments('; do
  grep -qF "$needle108" "$QO" || missing="$missing QueueOps.kt 缺 $needle108"
done
DQP108=$(awk 'index($0,"fun dequeuePlan("){b=1} b{print} b && /^}$/{exit}' "$QO")
grep -qF 'records: List<QueuedAttachmentRecord> = emptyList()' <<< "$DQP108" || missing="$missing dequeuePlan 没接附件登记 records（R12-1）"
grep -qF 'tailPaths = tailPaths,' <<< "$DQP108" || missing="$missing dequeuePlan 没返回尾注路径 tailPaths"
grep -qF 'attachments = attachments,' <<< "$DQP108" || missing="$missing dequeuePlan 没返回登记附件 attachments"
gen108=$(vm_fn_body enqueuePrompt)
[ -n "$gen108" ] || missing="$missing 抽不到 ViewModel.enqueuePrompt"
grep -qF 'recordQueuedAttachments(queuedAttachments, id, composed.text' <<< "$gen108" || missing="$missing enqueuePrompt 没登记排队附件"
grep -qF 'optString("disposition") == "queued"' <<< "$gen108" || missing="$missing enqueuePrompt 没按 disposition==queued 登记（对齐 web）"
grep -qF 'restorePendingAttachments(atts)' <<< "$gen108" || missing="$missing enqueuePrompt 失败没把附件还回输入区"
for fn108 in queueEdit queueEditAll abort; do
  b108=$(vm_fn_body "$fn108")
  [ -n "$b108" ] || missing="$missing 抽不到 ViewModel.$fn108"
  grep -qF 'restoredPendingAttachments(plan)' <<< "$b108" || missing="$missing ViewModel.$fn108 取回没把附件登记回输入区"
  grep -qF 'dropQueuedAttachments(queuedAttachments, id' <<< "$b108" || missing="$missing ViewModel.$fn108 没消费附件登记"
done
rm108=$(vm_fn_body queueRemove)
grep -qF 'dropQueuedAttachments(queuedAttachments, id' <<< "$rm108" || missing="$missing ViewModel.queueRemove 没消费附件登记"
APPLY108=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removed)' <<< "$APPLY108" || missing="$missing applyEvent 的 queue 帧没消费消失项的附件登记"
EDIT108=$(vm_fn_body editAndResend)
grep -qF 'attachments: List<MessageAttachment> = emptyList()' <<< "$EDIT108" || missing="$missing editAndResend 没接回滚编辑保留的附件"
grep -qF 'send(typed)' <<< "$EDIT108" || missing="$missing editAndResend 丢了 send(typed)（#97 口径破坏）"
if [ -f "$ATT_T108" ]; then
  n_att108=$(grep -c '@Test' "$ATT_T108")
  [ "${n_att108:-0}" -ge 9 ] || missing="$missing AttachmentInteractionTest @Test=$n_att108<9"
  for t108 in '卡片点击去向真值表：图片预览、文档下载面板、本地打开、已失效' \
               '已发送附件沿用同一去向判据' \
               '排队附件登记：没有附件不占位，按会话隔离' \
               '排队附件登记按同文本 FIFO 消费，快照副本与源表隔离' \
               '队列帧前后差异按出现次数给出被撤文本' \
               'dequeuePlan 带回登记附件与尾注路径，文本口径不变' \
               'restoredQueuedAttachments 去重：登记文档与尾注同路径不堆两张，尾注补漏' \
               '源码锚点：enqueuePrompt 登记、三条取回路径回填、queue 帧与撤回消费登记' \
               '源码锚点：输入区卡片可点可移除，已发送与编辑框共用同一去向判据'; do
    grep -qF "$t108" "$ATT_T108" || missing="$missing AttachmentInteractionTest 缺「$t108」用例"
  done
else
  missing="$missing 缺单测 AttachmentInteractionTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#108 dispatch-r13 A-ATT：附件输入区/撤回编辑/已发送附件点击交互统一（AttachmentCard 可点可移除 + 去向纯函数 attachmentTapAction；队列附件登记 record/snapshot/FIFO drop/dequeuePlan 带回 + 三条取回路径回填文档附件（N3：图片不回填，随撤回消失）+ enqueuePrompt 按 disposition:queued 登记；已发送附件含历史尾注走查看器/下载面板/明确失效提示；AttachmentInteractionTest 11 条在册）"
else
  fail "#108 附件交互统一缺:$missing"
fi

# ---------- #109 dispatch-r13 lane A-LIVE：U4 安卓侧 — 全局事件流 `GET /v1/events`（不依赖 peek.follow / 当前会话） ----------
#   口径（PLAN dispatch-r13 §1.2 + LANE-S-LIVE.md §5）：服务端新增契约端点 `global-events`（`GET /v1/events`），
#   连接即发 `live` 边界 + `live_sessions` 快照，随后只推 `session_live/live_sessions/session_added/session_deleted`
#   （无 since/seq/回放）。安卓侧：
#   ① Api.kt `globalEvents` 走 `ProtocolPaths.path("global-events")` + 复用共用读循环 readSseStream
#      （认证/callTimeout=0/SseStreamParser 边界同口径），Api 内不得出现 `/v1/events` 路径字面量；
#   ② ViewModel `startGlobalSse` 在 connect 起流（不依赖 peek.follow / currentId，不喊当前会话 SSE），
#      切主机（selectHost）/换地址（applyEffectiveAddress）/删光主机/退后台/onCleared 断开，回前台重起；
#      `applyGlobalEvent` 只分四类全局帧（`globalFrameKind`），不碰 messages（不串会话消息）；
#   ③ LiveFrame.kt `globalFrameKind` 真值表 + `applyLiveStatusFrameToState`（无当前会话也落行/更新活跃清单）
#      + GlobalLiveSseTest 单测（含 SSE 握手/源码锚点）在册；ProtocolPathsTest 含 global-events 且与契约全集一致。
#   阴性控制（实测见 plans/dispatch-r13/LANE-A-LIVE.md）：
#     a) 改回仅 peek.follow 建流（connect 不调 startGlobalSse）⇒ #109 + GlobalLiveSseTest 必红；
#     b) Api 去掉 `globalEvents` / 不走 `ProtocolPaths.path("global-events")` ⇒ #109 必红；
#     c) `globalFrameKind` 把 `text_delta` 也归成 LIVE（串会话消息）⇒ 本判据 + GlobalLiveSseTest 必红。
missing=""
API109="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
LF109="$REPO/app/src/main/java/dev/pi/hub/LiveFrame.kt"
GLSSE_T109="$HUB_TESTS/GlobalLiveSseTest.kt"
PROT_T109="$HUB_TESTS/ProtocolPathsTest.kt"
GE109=$(awk '/suspend fun globalEvents\(/{b=1} b{print} b && /^    }$/{exit}' "$API109")
# globalEvents 是表达式体（= readSseStream(...)），抽到下一个私有函数 / 类尾
[ -n "$GE109" ] || GE109=$(awk '/suspend fun globalEvents\(/{b=1} b{print} b && /private suspend fun readSseStream\(/{exit}' "$API109")
if [ -z "$GE109" ]; then
  missing="$missing Api.kt 缺 globalEvents（全局事件流没入口）"
else
  grep -qF 'ProtocolPaths.path("global-events")' <<< "$GE109" || missing="$missing globalEvents 没走 ProtocolPaths.path(\"global-events\")"
  grep -qF 'readSseStream(' <<< "$GE109" || missing="$missing globalEvents 没复用共用 SSE 读循环"
  grep -qF 'firstConnect = true' <<< "$GE109" || missing="$missing globalEvents 没按连接即边界（firstConnect=true）"
fi
grep -qF '"/v1/events"' "$API109" && missing="$missing Api.kt 仍有 /v1/events 路径字面量（应走契约生成物）"
READ109=$(awk '/private suspend fun readSseStream\(/{b=1} b{print} b && /^    }$/{exit}' "$API109")
[ -n "$READ109" ] || missing="$missing Api.kt 缺共用读循环 readSseStream"
grep -qF 'SseStreamParser(firstConnect)' <<< "$READ109" || missing="$missing readSseStream 没用同一个 SseStreamParser 边界解析器"
grep -qF 'callTimeout(0, TimeUnit.MILLISECONDS)' <<< "$READ109" || missing="$missing readSseStream 弄丢了 callTimeout(0)（#44 口径）"
CONN109=$(vm_fn_body connect)
grep -qF 'startGlobalSse()' <<< "$CONN109" || missing="$missing connect 没起全局事件流（U4：无会话时收不到全局帧）"
START109=$(vm_fn_body startGlobalSse)
if [ -z "$START109" ]; then
  missing="$missing 抽不到 ViewModel.startGlobalSse"
else
  grep -qF 'apiNow.globalEvents(' <<< "$START109" || missing="$missing startGlobalSse 没调 apiNow.globalEvents"
  grep -qF 'applyGlobalEvent(obj)' <<< "$START109" || missing="$missing startGlobalSse 没把帧交给 applyGlobalEvent"
  grep -qF 'sseBackoffMs(fails)' <<< "$START109" || missing="$missing startGlobalSse 断了没退避重连"
  grep -qF 'shouldGiveUp(code)' <<< "$START109" || missing="$missing startGlobalSse 旧服务端 404 没静默停订"
  grep -qF 'peek' <<< "$START109" && missing="$missing startGlobalSse 又依赖 peek.follow（U4 根因）"
  grep -qF 'currentId' <<< "$START109" && missing="$missing startGlobalSse 又依赖当前会话（U4 根因）"
fi
[ -n "$(vm_fn_body stopGlobalSse)" ] || missing="$missing ViewModel 缺 stopGlobalSse"
APPLYGL=$(vm_fn_body applyGlobalEvent)
if [ -z "$APPLYGL" ]; then
  missing="$missing 抽不到 ViewModel.applyGlobalEvent"
else
  for k109 in 'GlobalFrameKind.LIVE' 'GlobalFrameKind.SNAPSHOT' 'GlobalFrameKind.ADDED' 'GlobalFrameKind.DELETED'; do
    grep -qF "$k109" <<< "$APPLYGL" || missing="$missing applyGlobalEvent 缺 $k109 分流"
  done
  grep -qF 'messages' <<< "$APPLYGL" && missing="$missing applyGlobalEvent 碰了 messages（全局流会串会话消息）"
fi
for pair109 in 'selectHost:stopGlobalSse()' 'deleteHost:stopGlobalSse()' 'applyEffectiveAddress:stopGlobalSse()' \
                'setAppResumed:startGlobalSse()' 'setAppResumed:stopGlobalSse()'; do
  fn109=${pair109%%:*}; want109=${pair109#*:}
  body109=$(vm_fn_body "$fn109")
  grep -qF "$want109" <<< "$body109" || missing="$missing $fn109 没调 $want109（全局流生命周期/切主机断开重连）"
done
ONCLEARED109=$(awk '/override fun onCleared\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'stopGlobalSse()' <<< "$ONCLEARED109" || missing="$missing onCleared 没调 stopGlobalSse()（进程回收要断全局流）"
for needle109 in 'internal enum class GlobalFrameKind' 'internal fun globalFrameKind(type: String?): GlobalFrameKind' \
                  'internal fun applyLiveStatusFrameToState(st: UiState, raw: String): UiState'; do
  grep -qF "$needle109" "$LF109" "$VM" 2>/dev/null || grep -rqF "$needle109" "$HUB_SRC" || missing="$missing 缺纯函数 $needle109"
done
if [ -f "$GLSSE_T109" ]; then
  n_gl109=$(grep -c '@Test' "$GLSSE_T109")
  [ "${n_gl109:-0}" -ge 5 ] || missing="$missing GlobalLiveSseTest @Test=$n_gl109<5"
  for t109 in '全局流只认四类全局帧，会话增量与未知帧一律忽略' \
               '没有当前会话时 live_sessions 快照也更新活跃清单与组头蓝转圈' \
               'session_live 增量在无当前会话时同样落行，live false 从活跃清单删行' \
               '全局流握手：live 注释与边界帧之后的无 id 帧照常交付' \
               '源码锚点：Api 走契约 id 且不留路径字面量' \
               '源码锚点：connect 起全局流，不依赖 peek follow；切主机与退出断开'; do
    grep -qF "$t109" "$GLSSE_T109" || missing="$missing GlobalLiveSseTest 缺「$t109」用例"
  done
else
  missing="$missing 缺单测 GlobalLiveSseTest.kt"
fi
grep -qF '"global-events"' "$PROT_T109" || missing="$missing ProtocolPathsTest 端点 id 列表没补 global-events"
# 校验单测的实际端点集合，不再依赖容易过时的条数注释。
if ! python3 - "$PROT_T109" "${PI_HUB_PROTOCOL_REPO:-$REPO/../pi-hub-server/packages/protocol}/endpoints.json" <<'PYEOF'
import json, pathlib, re, sys
source = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8')
ids = re.search(r'val\s+contractIds\s*=\s*listOf\((.*?)\)', source, re.S)
actual = re.findall(r'^\s*"([^"]+)"\s*,?\s*$', ids.group(1), re.M) if ids else []
expected = [ep['id'] for ep in json.loads(pathlib.Path(sys.argv[2]).read_text(encoding='utf-8'))['endpoints']]
if 'global-events' not in actual or sorted(actual) != sorted(expected):
    sys.exit('ProtocolPathsTest: missing=%s extra=%s count=%d/%d' % (
        sorted(set(expected) - set(actual)), sorted(set(actual) - set(expected)), len(actual), len(expected)))
PYEOF
then
  missing="$missing ProtocolPathsTest.contractIds 与契约端点集合不一致"
fi
if [ -z "$missing" ]; then
  pass "#109 dispatch-r13 A-LIVE：全局事件流 GET /v1/events（契约 id global-events）——Api.globalEvents 走 ProtocolPaths + 复用 readSseStream（认证/callTimeout=0/边界解析同口径，无路径字面量）+ ViewModel.startGlobalSse 在 connect 起流（不依赖 peek.follow/currentId，心跳判死/退避重连/404 静默）+ 切主机/换地址/删光主机/退后台/onCleared 断开、回前台重起 + applyGlobalEvent 只分四类全局帧不碰 messages + LiveFrame globalFrameKind + applyLiveStatusFrameToState（无当前会话也落行/liveCount/组头蓝转圈）+ GlobalLiveSseTest 6 条 + ProtocolPathsTest 契约全集在册"
else
  fail "#109 全局事件流（U4 安卓侧）缺:$missing"
fi

# ---------- #110 dispatch-r14 lane A-PROCESS：U1 历史 blocks 保序 + U3 组级自动展开闩锁 ----------
#   U1（RESEARCH.md §1）：parseHistoryMessages 历史 assistant 消息按服务端保序 `blocks` 输出（text/thinking
#   合进 assistant、toolCall 各自成 tool 行）；无 blocks 的旧形状按「先 assistant(text/thinking)，再 toolCalls」
#   顺序（先 tool 后 assistant 会把正文后的 tool 折进旧过程组 grp:0）。纯函数 historyAssistantRows /
#   legacyHistoryBlocks 承接顺序口径（JVM 可测）+ HistoryBlocksTest 6 条（含旧顺序必红阴控 + 源码变异锚点）。
#   U3（RESEARCH.md §2）：Ui.kt autoExpandedTurns（轮级闩锁）删除 → autoShownGroups 按 group.key 组级闩锁
#   （每段自动展开一次，用户手动覆盖 override 优先；收起本轮/foldedAll 仍压住）；ProcessExpand.planAutoExpand
#   纯函数 + ProcessGroupTest U3 用例 + ProcessExpandTest 真值表 + ProcessFoldTest 阴控 4 在册。
#   阴性控制：a) 把 autoShownGroups 改回按 turnKey/加回 autoExpandedTurns/丢掉 override ⇒ 本条 + ProcessFoldTest 红；
#   b) parseHistoryMessages 不读 blocks 或退回旧顺序 ⇒ 本条 + HistoryBlocksTest 红。
missing=""
API110="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
PE110="$REPO/app/src/main/java/dev/pi/hub/ProcessExpand.kt"
HBT110="$HUB_TESTS/HistoryBlocksTest.kt"
PGT110="$HUB_TESTS/ProcessGroupTest.kt"
PET110="$HUB_TESTS/ProcessExpandTest.kt"
PFT110="$HUB_TESTS/ProcessFoldTest.kt"
PH110=$(awk '/^internal fun parseHistoryMessages\(/{b=1} b{print}' "$API110")
if [ -z "$PH110" ]; then
  missing="$missing 抽不到 Api.kt#parseHistoryMessages"
else
  for tok110 in 'optJSONArray("blocks")' 'historyAssistantRows(' 'legacyHistoryBlocks(' \
                'val (rows, nextKey) = historyAssistantRows(key, blocks, template)'; do
    grep -qF "$tok110" <<< "$PH110" || missing="$missing parseHistoryMessages 缺 $tok110"
  done
  I_BLOCKS110=$(grep -n -F 'optJSONArray("blocks")' <<< "$PH110" | head -1 | cut -d: -f1)
  I_LEGACY110=$(grep -n -F 'legacyHistoryBlocks(' <<< "$PH110" | head -1 | cut -d: -f1)
  I_ROWS110=$(grep -n -F 'historyAssistantRows(' <<< "$PH110" | head -1 | cut -d: -f1)
  if [ -n "$I_BLOCKS110" ] && [ -n "$I_LEGACY110" ] && [ -n "$I_ROWS110" ]; then
    [ "$I_BLOCKS110" -lt "$I_LEGACY110" ] && [ "$I_LEGACY110" -lt "$I_ROWS110" ] ||
      missing="$missing parseHistoryMessages 接线顺序不是 blocks→legacy→historyAssistantRows（U1 保序）"
  else
    missing="$missing parseHistoryMessages 保序接线行号抽不到"
  fi
fi
for fn110 in 'internal fun historyAssistantRows(' 'internal fun legacyHistoryBlocks('; do
  grep -qF "$fn110" "$API110" || missing="$missing Api.kt 缺 $fn110"
done
if [ -f "$HBT110" ]; then
  n_hbt110=$(grep -c '@Test' "$HBT110")
  [ "${n_hbt110:-0}" -ge 6 ] || missing="$missing HistoryBlocksTest @Test=$n_hbt110<6"
  for t110 in 'blocks 保序：正文后的 toolCall 排在 assistant 之后（不折回旧过程组）' \
               'blocks 多段：toolCall 切断 assistant，后段思考与正文独立成条' \
               '无 blocks 旧形状：先 assistant(text thinking) 再 toolCalls' \
               '阴性控制_旧顺序 tool 在前时展示层判据必红' \
               '源码锚点：parseHistoryMessages 读 blocks 保序并在缺省时走 legacy 顺序'; do
    grep -qF "$t110" "$HBT110" || missing="$missing HistoryBlocksTest 缺「$t110」用例"
  done
else
  missing="$missing 缺单测 HistoryBlocksTest.kt"
fi
# U3：组级自动展开闩锁 + 用户手动优先
if [ -f "$PE110" ]; then
  grep -qF 'internal fun planAutoExpand(' "$PE110" || missing="$missing ProcessExpand.kt 缺纯函数 planAutoExpand"
  grep -qF 'override == null && shouldAutoExpand(' "$PE110" || missing="$missing planAutoExpand 丢掉用户手动优先（override == null 前置）"
else
  missing="$missing 缺 ProcessExpand.kt"
fi
if [ -z "$ML_BODY89" ]; then
  missing="$missing 抽不到 MessageList 函数体（U3 自动展开闩锁）"
else
  grep -qF 'autoShownGroups' <<< "$ML_BODY89" || missing="$missing MessageList 缺 autoShownGroups（组级自动展开闩锁）"
  grep -qF 'autoShownGroups[groupKey] == true' <<< "$ML_BODY89" || missing="$missing autoExpandedOnce 没按 group.key 读 autoShownGroups"
  grep -qF 'autoShownGroups[groupKey] = true' <<< "$ML_BODY89" || missing="$missing autoExpandedOnce 没按 group.key 记 autoShownGroups"
  grep -qF 'override = expandedGroups[groupKey],' <<< "$ML_BODY89" || missing="$missing autoExpandedOnce 没传用户覆盖 override（用户手动优先）"
  grep -qF 'planAutoExpand(' <<< "$ML_BODY89" || missing="$missing autoExpandedOnce 没走 planAutoExpand"
  grep -qF 'autoExpandedTurns' <<< "$ML_BODY89" && missing="$missing MessageList 仍残留轮级 autoExpandedTurns 闩锁"
fi
[ "$(grep -cF 'autoExpandedTurns' "$UI_MAIN")" -eq 0 ] ||
  missing="$missing Ui.kt 仍残留 autoExpandedTurns（轮级闩锁应改为按 group.key 的 autoShownGroups）"
for t110 in 'U3：同轮两段过程组 key 独立，组级自动展开每段一次（不共用轮级闩锁）'; do
  grep -qF "$t110" "$PGT110" 2>/dev/null || missing="$missing ProcessGroupTest 缺「$t110」用例"
done
grep -qF '组级自动展开：每段一次、用户手动覆盖优先、收起本轮与 foldedAll 压住' "$PET110" 2>/dev/null ||
  missing="$missing ProcessExpandTest 缺组级自动展开真值表用例"
grep -qF '阴性控制_自动展开退回轮级闩锁或丢掉用户优先必红' "$PFT110" 2>/dev/null ||
  missing="$missing ProcessFoldTest 缺 U3 阴性控制用例"
if [ -z "$missing" ]; then
  pass "#110 dispatch-r14 A-PROCESS U1/U3：parseHistoryMessages 历史 assistant 按 blocks 保序（无 blocks 先 assistant 后 toolCalls；historyAssistantRows/legacyHistoryBlocks 纯函数 + HistoryBlocksTest 6 条含旧顺序阴控）+ Ui.kt autoExpandedTurns 轮级闩锁→autoShownGroups 组级闩锁（每段一次、override 手动优先、planAutoExpand 纯函数、ProcessGroupTest/ProcessExpandTest/ProcessFoldTest 阴控在册）"
else
  fail "#110 安卓过程组 U1/U3 对齐缺:$missing"
fi

# ---------- #111 dispatch-r15 A-I18N：i18n 基础层 + 首批面域（settings/drawer/composer/common/time/error/subagent） ----------
#   口径（plans/i18n-r1/RESEARCH.md §6–§8.3 + dispatch-r15 PLAN §0.1）：
#     a) Strings.kt 运行时 API 齐（normalizeLocaleMode/resolveLocale(mode, systemLanguage)/setLocale/t/tOr/missing）；
#     b) StringsZhCn.kt / StringsEn.kt 键集合双向相等、值非空、占位符一致、error.<code> ⊆ ERROR_CODES
#        （调 scripts/check-i18n.mjs --android；棘轮=每文件 CJK 字面量 ≤ 基线，只许降不许升）；
#     c) Prefs.localeMode 是**全局键**（不得走 PrefsKeys.scoped）；三档常量 + 坏值归一；
#     d) UiState.localeMode + ViewModel.setLocaleMode（即改即生效 + 切档位清空一次性提示）+ init 落 locale；
#     e) AppRoot 用 CompositionLocalProvider(LocalStrings provides …) 让组合期文案随 locale 重组；
#     f) 显示页新增「语言」SectionLabel + ChipRow 三档（对齐 THEME_OPTIONS 排法），分类描述含「语言」；
#     g) UiCopy 6 个文案常量迁入 Strings 表并保留旧常量名别名（技术占位符 serverUrl/token/cwd 不动）；
#     h) 首批面域：time.*（formatTimeRelMs）、error.<code>（LiveFrame/ViewModel/SubagentRuns）、
#        subagent.*（SubagentRuns/SubagentPanel）、composer.*（ComposerPanel）；
#     i) 单测：StringsTest.kt（键集合/缺键/占位符/档位/resolveLocale/zh-CN 基准）+ FormatTimeTest 双 locale。
#   阴性控制（实测见 plans/dispatch-r15/LANE-A-I18N.md）：
#     a) check-i18n --selftest：删 EN 键 / 破占位符 / 注入硬编码中文 / 未知 error code 四类坏样本必红；
#     b) 把 Ui.kt 的 `Strings.t("time.justNow")` 改回字面量「刚刚」⇒ 本条的 time.* 源码断言 + check-i18n 棘轮红；
#     c) 把 localeMode 塞进 PrefsKeys.scoped ⇒ 本条 c) 红；
#     d) 删掉 StringsTest 的英文档断言 ⇒ 本条 i) 红。
missing=""
I18N_TEST="$HUB_TESTS/StringsTest.kt"
[ -f "$STRINGS_KT" ] || missing="$missing 缺 Strings.kt"
[ -f "$STRINGS_ZH_KT" ] || missing="$missing 缺 StringsZhCn.kt"
[ -f "$STRINGS_EN_KT" ] || missing="$missing 缺 StringsEn.kt"
[ -f "$REPO/scripts/check-i18n.mjs" ] || missing="$missing 缺 scripts/check-i18n.mjs"
for n in 'object Strings' 'fun normalizeLocaleMode(raw: String?): String' 'fun resolveLocale(mode: String, systemLanguage: String?): String' 'fun setLocale(locale: String)' 'fun t(key: String, vararg args: Pair<String, Any?>): String' 'fun tOr(key: String, fallback: String, vararg args: Pair<String, Any?>): String' 'val missing: MutableSet<String>'; do
  grep -qF "$n" "$STRINGS_KT" || missing="$missing Strings.kt 缺「$n」"
done
# a/b) 键表完整性 + 占位符 + error 键域 + 硬编码棘轮（门自己跑一次；--selftest 证明门不是假绿）
if [ -f "$REPO/scripts/check-i18n.mjs" ]; then
  node "$REPO/scripts/check-i18n.mjs" --android >/dev/null 2>&1 || missing="$missing check-i18n.sh --android 失败"
  node "$REPO/scripts/check-i18n.mjs" --android --selftest >/dev/null 2>&1 || missing="$missing check-i18n.sh --selftest 失败（阴控未全红/好样本未绿）"
fi
# c) Prefs.localeMode 全局键 + 三档常量
for n in 'const val LOCALE_MODE_FOLLOW = "follow"' 'const val LOCALE_MODE_ZH_CN = "zh-CN"' 'const val LOCALE_MODE_EN = "en"' 'var localeMode: String' 'p.getString("localeMode", LOCALE_MODE_FOLLOW)'; do
  grep -qF "$n" "$API_KT" || missing="$missing Api.kt 缺「$n」"
done
grep -qF 'PrefsKeys.scoped("localeMode"' "$API_KT" && missing="$missing Prefs.localeMode 走了 PrefsKeys.scoped（应为全局键）"
grep -qF 'localeMode' "$REPO/app/src/main/java/dev/pi/hub/PrefsKeys.kt" && missing="$missing localeMode 混进 PrefsKeys（应为全局键）"
# d) UiState / ViewModel.setLocaleMode / init 落 locale
grep -qF 'val localeMode: String = LOCALE_MODE_FOLLOW' "$VM" || missing="$missing UiState 缺 localeMode"
grep -qF 'localeMode = prefs.localeMode' "$VM" || missing="$missing 初始 state 没从 prefs 读 localeMode"
grep -qF 'applyLocaleMode(prefs.localeMode)' "$VM" || missing="$missing init 没落一次生效 locale"
SETLC_BODY=$(awk '/^    fun setLocaleMode\(mode: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$SETLC_BODY" ] || missing="$missing 抽不到 ViewModel.setLocaleMode 函数体"
for n in 'prefs.localeMode = normalized' 'applyLocaleMode(normalized)' 'localeMode = normalized' 'error = null' 'statusText = null' 'warnBanner = null' 'uiNotice = null' 'appInfo = it.appInfo.copy(error = null)' 'activeSettings = it.activeSettings.copy(error = null)'; do
  grep -qF "$n" <<< "$SETLC_BODY" || missing="$missing setLocaleMode 缺「$n」"
done
# e) AppRoot CompositionLocalProvider(LocalStrings provides …)
grep -qF 'internal val LocalStrings = compositionLocalOf' "$UI_MAIN" || missing="$missing Ui.kt 缺 LocalStrings CompositionLocal"
grep -qF 'CompositionLocalProvider(LocalStrings provides locale)' "$UI_MAIN" || missing="$missing AppRoot 没 provide LocalStrings"
grep -qF 'Strings.resolveLocale(st.localeMode, systemLanguage)' "$UI_MAIN" || missing="$missing AppRoot 没按 st.localeMode + 系统语言解析 locale"
SET_LOC_LINE=$(grep -nF 'Strings.setLocale(locale)' "$UI_MAIN" | head -1 | cut -d: -f1)
PROVIDE_LINE=$(grep -nF 'CompositionLocalProvider(LocalStrings provides locale)' "$UI_MAIN" | head -1 | cut -d: -f1)
[ -n "$SET_LOC_LINE" ] && [ -n "$PROVIDE_LINE" ] && [ "$SET_LOC_LINE" -lt "$PROVIDE_LINE" ] ||
  missing="$missing AppRoot 没在 CompositionLocalProvider 之前同步把解析结果落到 Strings（P2-1）"
# f) 显示页语言三档 + 分类描述含「语言」
DISPLAY_BODY=$(awk '/^private fun DisplaySettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT" 2>/dev/null)
[ -n "$DISPLAY_BODY" ] || missing="$missing 抽不到 DisplaySettingsPage 函数体"
grep -qF 'SectionLabel(t("settings.language"))' <<< "$DISPLAY_BODY" || missing="$missing 显示页缺「语言」SectionLabel"
grep -qF 'LOCALE_OPTIONS.forEach { (mode, labelKey) ->' <<< "$DISPLAY_BODY" || missing="$missing 显示页缺语言三档 ChipRow"
grep -qF 'onClick = { vm.setLocaleMode(mode) }' <<< "$DISPLAY_BODY" || missing="$missing 语言 chip 没接 vm.setLocaleMode"
for n in 'LOCALE_MODE_FOLLOW to "settings.locale.follow"' 'LOCALE_MODE_ZH_CN to "settings.locale.zhCn"' 'LOCALE_MODE_EN to "settings.locale.en"'; do
  grep -qF "$n" "$SETTINGS_KT" || missing="$missing LOCALE_OPTIONS 缺「$n」"
done
grep -qF '"settings.category.display.subtitle" to "深浅色主题 / 字号 / 语言 / 运行中发送方式"' "$STRINGS_ZH_KT" ||
  missing="$missing 设置分类「显示」描述没同步加「语言」"
# g) UiCopy 6 个文案别名仍在（委托 Strings）；技术占位符 3 个不动
for n in 'val pairCode: String get() = Strings.t("settings.pairCodePlaceholder")' 'val searchSessions: String get() = Strings.t("composer.searchPlaceholder")' 'val clearSearch: String get() = Strings.t("composer.clearSearch")' 'val composeMessage: String get() = Strings.t("composer.composePlaceholder")' 'val uiInput: String get() = Strings.t("composer.uiInputPlaceholder")' 'val uiEditor: String get() = Strings.t("composer.uiEditorPlaceholder")' 'const val serverUrl = "http://127.0.0.1:6768"' 'const val token = "~/.config/pi-hub/token"' 'const val cwd = EXAMPLE_PATH'; do
  grep -qF "$n" "$UI_MAIN" || missing="$missing UiCopy 别名缺「$n」"
done
# h) 首批面域真用上 Strings.t
for n in 'Strings.t("time.justNow")' 'Strings.t("time.minutesAgo", "n" to diff / 60_000L)' 'Strings.t("time.hoursAgo", "n" to diff / 3_600_000L)'; do
  grep -qF "$n" "$UI_MAIN" || missing="$missing formatTimeRelMs 未走「$n」"
done
for n in 'Strings.t("error.client.activeUnauthorized401")' 'Strings.t("error.invalid_max_live", "message" to err.message)' 'Strings.t("error.session_not_found")'; do
  grep -qF "$n" "$REPO/app/src/main/java/dev/pi/hub/LiveFrame.kt" || missing="$missing LiveFrame 错误码映射未走「$n」"
done
for n in 'Strings.t("error.invalid_code")' 'Strings.t("error.bad_signature")' 'Strings.t("error.unknown_ui_request")' 'Strings.errorText(err.errorCode' ; do
  grep -qF "$n" "$VM" || missing="$missing ViewModel 错误码映射未走「$n」"
done
for n in 'Strings.t("subagent.readOnlyNote")' 'Strings.t("subagent.badge"' 'Strings.t("subagent.state.running")' 'Strings.t("error.server_no_steer")' 'Strings.t("error.not_alive")'; do
  grep -qF "$n" "$SUBAGENT_KT" || missing="$missing SubagentRuns 文案未走「$n」"
done
grep -qF 'Strings.t("subagent.expand")' "$REPO/app/src/main/java/dev/pi/hub/SubagentPanel.kt" || missing="$missing SubagentPanel 折叠文案未走 Strings"
grep -qF 't("drawer.newChat")' "$UI_MAIN" || missing="$missing 抽屉文案未走 Strings"
# i) StringsTest + FormatTimeTest 双 locale
if [ -f "$I18N_TEST" ]; then
  for t in '两表键集合双向相等' '缺键返回 key 本身并记入 missing' '两表每键占位符集合一致' 'normalizeLocaleMode 只认三档 坏值回落 follow' 'resolveLocale follow 三支（zh-CN 中文 en-US 英文 ja 英文）' 'zh-CN 基准文案回归'; do
    grep -qF "$t" "$I18N_TEST" || missing="$missing StringsTest 缺「$t」用例"
  done
  n_i18n=$(grep -c '@Test' "$I18N_TEST")
  [ "${n_i18n:-0}" -ge 10 ] || missing="$missing StringsTest @Test=$n_i18n<10"
else
  missing="$missing 缺单测 StringsTest.kt"
fi
grep -qF 'englishLocaleProducesEnglishCopy' "$HUB_TESTS/FormatTimeTest.kt" || missing="$missing FormatTimeTest 缺英文档双 locale 断言"
if [ -z "$missing" ]; then
  pass "#111 dispatch-r15 A-I18N：i18n 基础层（Strings/ZH_CN/EN 键集合相等 · Prefs.localeMode 全局键 · setLocaleMode 即改即生效+清一次性提示 · AppRoot LocalStrings 重组 · 显示页语言三档 · UiCopy 别名保留）+ 首批面域（settings/drawer/composer/common/time/error/subagent）+ check-i18n --android/--selftest + StringsTest/FormatTimeTest 在册"
else
  fail "#111 android i18n 缺:$missing"
fi

# ---------- #112 dispatch-r15 A-SUB：子代理只读视图交互对齐主会话（只读不变量 + 反向门） ----------
#   口径（plans/dispatch-r15/SUBAGENT-PARITY-AUDIT.md §1/§2.2/§4 T4–T6）：
#     O2 附件 chip 可点（clickable → subagentAttachmentTap → messageAttachmentTap 三条去向：全屏预览 / 下载面板 / 失效提示）
#     O3 正文文件引用复用 findFileRefs + FileChipRow（onOpen 走调用点传入的 onOpenFile）
#     R4 只读长按菜单（combinedClickable + clipboard）只有「复制全文」（空文本不给菜单，纯函数 subagentCopyMenuActions）
#     R5 在跑过程组自动展开（subagentProcessActive：未手动选择 alive 展开、手动优先）
#     S1 贴底跟随 + 「↓ 最新」回底（FollowGate + jumpControlsVisibility 委托 subagentFollowVisible）
#     E1/E2 错误横幅保留正文（subagentErrorBanner）；404 友好文案 subagentNotFoundText/subagentErrorStatus
#     A1/A2/A3 steer 提示/结果 liveRegion=Polite、选中行 semantics{selected}、SubagentToolRow 触控高度 ≥40dp
#   反向门（§2.2）：SubagentUi.kt 不得出现写入口（MessageEditBox(/RollbackEditDialog(/ReplyQuickActions(/
#     InputBar(/ComposerPanel(/onSubmitEdit/forkSession/vm.send/vm.compact/vm.delete）与网络调用（与 #74/#78 并集）。
#   阴性控制（实测见 plans/dispatch-r15/LANE-A-SUB.md）：
#     a) 往 SubagentUi.kt 塞 MessageEditBox( ⇒ 本条反向门红；
#     b) 删调用点 onOpenFile = { vm.openFileSheet(it) } ⇒ 本条红；
#     c) 删 SubagentAttachmentRows 的 .clickable( ⇒ 本条红。
missing=""
SUBAGENT_PANEL="$REPO/app/src/main/java/dev/pi/hub/SubagentPanel.kt"
SUBAGENT_PANEL_TEST="$HUB_TESTS/SubagentPanelTest.kt"
ATT_BODY112=$(awk '/^private fun SubagentAttachmentRows\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
CHILD_UI112=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
CALL112=$(grep -A10 'SubagentChildScreen(' "$UI_MAIN" 2>/dev/null)
[ -f "$SUBAGENT_PANEL" ] || missing="$missing 缺 SubagentPanel.kt"
[ -f "$SUBAGENT_PANEL_TEST" ] || missing="$missing 缺 SubagentPanelTest.kt"
# 正向：只读交互对齐
grep -qF 'combinedClickable(' "$SUBAGENT_UI" || missing="$missing SubagentUi 缺 combinedClickable（只读长按菜单）"
grep -qF 'copyToClipboard(context, msg.text, copiedToast)' "$SUBAGENT_UI" || missing="$missing SubagentUi 缺剪贴板复制（copyToClipboard(context, msg.text, copiedToast)）"
grep -qF 'subagentCopyMenuActions(' "$SUBAGENT_UI" || missing="$missing SubagentUi 长按菜单没走纯函数 subagentCopyMenuActions"
[ -n "$ATT_BODY112" ] || missing="$missing 抽不到 SubagentAttachmentRows 函数体"
grep -qF '.clickable(' <<< "$ATT_BODY112" || missing="$missing 子代理附件 chip 没有 clickable（点了无反应）"
grep -qF 'onOpenAttachment' <<< "$ATT_BODY112" || missing="$missing 子代理附件 chip 没接 onOpenAttachment"
grep -qF 'subagentAttachmentTap(' "$SUBAGENT_UI" || missing="$missing 子代理附件点击没走 subagentAttachmentTap（复用 messageAttachmentTap 三条去向）"
grep -qF 'FullScreenImage(' "$SUBAGENT_UI" || missing="$missing 子代理附件图片缺全屏预览入口"
grep -qF 'openLocalAttachment(' "$SUBAGENT_UI" || missing="$missing 子代理附件缺本地打开兜底"
grep -qF 'findFileRefs(' "$SUBAGENT_UI" || missing="$missing 子代理正文没复用 findFileRefs"
grep -qF 'FileChipRow(' "$SUBAGENT_UI" || missing="$missing 子代理正文没复用 FileChipRow"
grep -qF 'FollowGate()' "$SUBAGENT_UI" || missing="$missing 子代理正文没接 FollowGate 贴底跟随"
grep -qF 'subagentFollowVisible(' "$SUBAGENT_UI" || missing="$missing 子代理正文「↓ 最新」没走 subagentFollowVisible/jumpControlsVisibility"
grep -qF 'SnapReason.Follow' "$SUBAGENT_UI" || missing="$missing 子代理正文自动贴底没走 FollowGate.shouldSnap(SnapReason.Follow)"
grep -qF 'LiveRegionMode.Polite' "$SUBAGENT_UI" || missing="$missing 子代理 steer 提示/结果缺 liveRegion=Polite"
grep -qF 'selected = isSelected' "$SUBAGENT_UI" || missing="$missing 子代理列表选中行缺 semantics { selected = … }"
grep -qF 'heightIn(min = 40.dp)' "$SUBAGENT_UI" || missing="$missing SubagentToolRow 触控高度 <40dp"
grep -qF 'subagentProcessActive(' "$SUBAGENT_UI" || missing="$missing 子代理过程组展开没走纯函数 subagentProcessActive"
grep -qF 'subagentErrorBanner(' "$SUBAGENT_UI" || missing="$missing 子代理错误态没走顶部横幅纯函数 subagentErrorBanner"
grep -qF 'onOpenFile = { vm.openFileSheet(it) }' <<< "$CALL112" || missing="$missing SubagentChildScreen 调用点没传 onOpenFile = { vm.openFileSheet(it) }"
# 正向：纯函数落位（SubagentPanel / SubagentRuns）
for fn112 in 'fun subagentCopyMenuActions(' 'fun subagentAttachmentTap(' 'fun subagentErrorBanner(' 'fun subagentProcessActive(' 'fun subagentFollowVisible('; do
  grep -qF "$fn112" "$SUBAGENT_PANEL" || missing="$missing SubagentPanel.kt 缺 $fn112"
done
for fn112 in 'fun subagentNotFoundText(' 'fun subagentErrorStatus('; do
  grep -qF "$fn112" "$SUBAGENT_KT" || missing="$missing SubagentRuns.kt 缺 $fn112"
done
# 反向门（§2.2）：只读页不得出现写入口 / 网络调用 / 父会话状态
for bad112 in 'MessageEditBox(' 'RollbackEditDialog(' 'ReplyQuickActions(' 'InputBar(' 'ComposerPanel(' \
              'onSubmitEdit' 'forkSession' 'vm.send' 'vm.compact' 'vm.delete' \
              'ensureApi(' 'HubApi' 'execute(' 'steerSubagent(' 'startSse' 'EventSource' 'SSE' 'HttpURLConnection'; do
  grep -qF "$bad112" "$SUBAGENT_UI" && missing="$missing SubagentUi.kt 出现只读页禁入项「$bad112」"
 done
[ -n "$CHILD_UI112" ] || missing="$missing 抽不到 SubagentChildScreen 函数体"
for bad112 in 'startSse' 'currentId =' 'state.drafts' 'onSubmitEdit' 'forkSession' 'MessageEditBox('; do
  grep -qF "$bad112" <<< "$CHILD_UI112" && missing="$missing SubagentChildScreen 体内出现禁入项「$bad112」"
done
# 单测在册（本轮基线 19 / 41；至少 +5 / +1）
n_panel112=0; [ -f "$SUBAGENT_PANEL_TEST" ] && n_panel112=$(grep -c '@Test' "$SUBAGENT_PANEL_TEST")
n_runs112=0; [ -f "$SUBAGENT_TEST" ] && n_runs112=$(grep -c '@Test' "$SUBAGENT_TEST")
[ "${n_panel112:-0}" -ge 24 ] || missing="$missing SubagentPanelTest @Test=$n_panel112<24（+5 纯函数/阴控）"
[ "${n_runs112:-0}" -ge 42 ] || missing="$missing SubagentRunsTest @Test=$n_runs112<42（+1 404 友好化）"
for t112 in '复制菜单：非空文本只给复制全文 空文本不给菜单' '阴性控制_复制菜单空文本也给项必红' \
            '附件点击去向：与主会话 messageAttachmentTap 逐条一致' '阴性控制_附件点击另算一套必红' \
            '错误横幅：保留正文 空正文404友好 其它带原因' '阴性控制_错误横幅恒返回空串必红' \
            '过程组在跑自动展开 手动优先 结束后折叠' '阴性控制_过程组忽略alive必红' \
            '贴底跟随可见性：离开贴底且往下滚给最新 其余不给' '阴性控制_贴底跟随恒false必红'; do
  grep -qF "$t112" "$SUBAGENT_PANEL_TEST" 2>/dev/null || missing="$missing SubagentPanelTest 缺「$t112」用例"
done
for t112 in '404 未落盘子会话给友好文案 其它状态给带码通用文案' '错误文案辨认状态码 unknown session 按404' '阴性控制_404分支删掉必红'; do
  grep -qF "$t112" "$SUBAGENT_TEST" 2>/dev/null || missing="$missing SubagentRunsTest 缺「$t112」用例"
done
if [ -z "$missing" ]; then
  pass "#112 dispatch-r15 A-SUB：子代理只读视图交互对齐（附件 chip clickable+subagentAttachmentTap、正文 findFileRefs+FileChipRow、长按只读菜单 combinedClickable+clipboard 只复制全文、FollowGate 贴底跟随+↓最新、过程组在跑展开 subagentProcessActive、错误横幅保留正文+404 友好 subagentErrorBanner/subagentNotFoundText、liveRegion/selected/≥40dp 触控；反向门 18 项写入口/网络禁入；SubagentPanelTest $n_panel112 / SubagentRunsTest $n_runs112 条）"
else
  fail "#112 子代理只读交互对齐缺:$missing"
fi

# ---------- #113 dispatch-r15 A-SUB：子代理差额 i18n 键锚定（键在表 + 源码走 t()/Strings.t） ----------
#   口径（审计 §3.3）：A-I18N 已落 33 个 subagent.* 键；本批补差额键（child/steer/role/reasoning/process/tool/
#   attachment.more/list/row/title/header/copyAll/jumpLatest）+ 会话面板/列表空态/复制与失效提示。
#   阴性控制（实测见 LANE-A-SUB.md）：把某键改回硬编码中文 ⇒ check-i18n --android 棘轮红 + 本条键锚定红。
missing=""
for k113 in 'subagent.title' 'subagent.header.title' 'subagent.back' 'subagent.copyAll' 'subagent.jumpLatest' \
            'subagent.jumpLatestAria' 'subagent.reasoning' 'subagent.role.user' 'subagent.role.assistant' \
            'subagent.role.tool' 'subagent.process.expand' 'subagent.process.collapse' \
            'subagent.tool.args' 'subagent.tool.output' 'subagent.tool.expandDetail' \
            'subagent.tool.collapseDetail' 'subagent.tool.aria' 'subagent.attachment.more' \
            'subagent.list.refresh' 'subagent.list.close' 'subagent.list.aria' 'subagent.list.empty' \
            'subagent.list.emptyAria' 'subagent.panel.empty' 'subagent.row.aria' 'subagent.row.ariaMeta' \
            'subagent.child.loading' 'subagent.child.empty' 'subagent.child.notPersisted' \
            'subagent.child.loadFailed' 'subagent.child.unknownError' 'subagent.steer.send' \
            'subagent.steer.disabled' 'subagent.steer.notAlive' 'subagent.steer.invalidText' \
            'subagent.steer.unknownRun' 'subagent.steer.inputAria' 'common.copied' \
            'error.client.attachmentExpired'; do
  grep -qF "\"$k113\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k113"
  grep -qF "\"$k113\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k113"
done
for k113 in 'subagent.copyAll' 'subagent.child.notPersisted' 'subagent.child.loadFailed' 'subagent.child.empty' 'subagent.child.loading'; do
  grep -qF "\"$k113\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 基准缺 $k113"
done
# 源码真走键（不是只往表里塞键没人用）
for pair113 in \
  'SubagentPanel.kt:Strings.t("subagent.copyAll")' \
  'SubagentRuns.kt:Strings.t("subagent.child.notPersisted")' \
  'SubagentRuns.kt:Strings.t("subagent.child.loadFailed"' \
  'SubagentUi.kt:t("subagent.title")' \
  'SubagentUi.kt:t("subagent.header.title"' \
  'SubagentUi.kt:t("subagent.back")' \
  'SubagentUi.kt:t("subagent.jumpLatest")' \
  'SubagentUi.kt:t("subagent.reasoning")' \
  'SubagentUi.kt:t("subagent.role.user")' \
  'SubagentUi.kt:t("subagent.role.assistant")' \
  'SubagentUi.kt:t("subagent.role.tool")' \
  'SubagentUi.kt:t("subagent.process.collapse")' \
  'SubagentUi.kt:t("subagent.process.expand")' \
  'SubagentUi.kt:t("subagent.tool.args")' \
  'SubagentUi.kt:t("subagent.tool.output")' \
  'SubagentUi.kt:t("subagent.tool.expandDetail")' \
  'SubagentUi.kt:t("subagent.tool.collapseDetail")' \
  'SubagentUi.kt:t("subagent.tool.aria"' \
  'SubagentUi.kt:t("subagent.attachment.more"' \
  'SubagentUi.kt:t("subagent.list.refresh")' \
  'SubagentUi.kt:t("subagent.list.close")' \
  'SubagentUi.kt:t("subagent.list.aria")' \
  'SubagentUi.kt:t("subagent.list.empty")' \
  'SubagentUi.kt:t("subagent.panel.empty")' \
  'SubagentUi.kt:t("subagent.row.aria"' \
  'SubagentUi.kt:t("subagent.row.ariaMeta"' \
  'SubagentUi.kt:t("subagent.child.loading")' \
  'SubagentUi.kt:t("subagent.child.empty")' \
  'SubagentUi.kt:t("subagent.steer.inputAria")' \
  'SubagentUi.kt:t("common.copied")'; do
  f113=${pair113%%:*}; tok113=${pair113#*:}
  grep -qF "$tok113" "$REPO/app/src/main/java/dev/pi/hub/$f113" || missing="$missing $f113 未走键 $tok113"
done
# 旧常量名 getter 别名形状保留（与 A-I18N 同形）
grep -qF 'val SUBAGENT_EXPAND_TEXT: String get() = Strings.t("subagent.expand")' "$SUBAGENT_PANEL" ||
  missing="$missing SubagentPanel 旧常量名 SUBAGENT_EXPAND_TEXT getter 别名被破坏"
grep -qF 'val SUBAGENT_READ_ONLY_NOTE: String get() = Strings.t("subagent.readOnlyNote")' "$SUBAGENT_KT" ||
  missing="$missing SubagentRuns 旧常量名 SUBAGENT_READ_ONLY_NOTE getter 别名被破坏"
grep -qF 'val SUBAGENT_STEER_NOT_ALIVE_TEXT: String get() = Strings.t("error.not_alive")' "$SUBAGENT_KT" ||
  missing="$missing SubagentRuns steer 五码仍按 error.<code>（PLAN §0.1.4）被改写"
if [ -f "$REPO/scripts/check-i18n.mjs" ]; then
  node "$REPO/scripts/check-i18n.mjs" --android >/dev/null 2>&1 || missing="$missing check-i18n --android 失败"
  node "$REPO/scripts/check-i18n.mjs" --android --selftest >/dev/null 2>&1 || missing="$missing check-i18n --android --selftest 失败"
fi
if [ -z "$missing" ]; then
  pass "#113 dispatch-r15 A-SUB：子代理差额 i18n 键落表并真用上（39 键 zh-CN/EN 双向存在，SubagentUi 全部 t(subagent.*) / Panel+Runs Strings.t，旧 SUBAGENT_*_TEXT getter 别名保留，steer 五码仍走 error.<code>；check-i18n --android/--selftest 绿）"
else
  fail "#113 子代理 i18n 差额键缺:$missing"
fi

# ---------- #114 文本选择（B-37：内联选择替代独立弹窗） ----------
missing=""
SEL_KT="$REPO/app/src/main/java/dev/pi/hub/SelectableText.kt"
SEL_TEST="$HUB_TESTS/SelectableTextTest.kt"
[ -f "$SEL_KT" ] || missing="$missing 缺 SelectableText.kt"
[ -f "$SEL_TEST" ] || missing="$missing 缺 SelectableTextTest.kt"
grep -qF 'fun selectionSlice(' "$SEL_KT" || missing="$missing 缺纯函数 selectionSlice"
for needle114 in 'SelectionContainer' 'LocalTextToolbar' 'TextToolbar' 'InlineSelectableText(' 'shareCard.copy' 'shareCard.selectAll' 'shareCard.share'; do
  grep -qF "$needle114" "$SEL_KT" || missing="$missing 缺内联选择锚点 $needle114"
done
grep -qF 'SelectableTextDialog(' "$SEL_KT" && missing="$missing SelectableText.kt 仍保留旧独立选择弹窗"
grep -qF 'InlineSelectableText(' "$UI_MAIN" || missing="$missing Ui 未挂 InlineSelectableText"
grep -qF 'ShareCardDialog(text = text' "$UI_MAIN" || missing="$missing Ui 分享选中未接 ShareCardDialog"
grep -qF 'SelectableTextDialog(' "$UI_MAIN" && missing="$missing Ui 仍挂旧 SelectableTextDialog"
grep -qF 'onSelectText = { selectOpen = true }' "$UI_MAIN" || missing="$missing 消息菜单未接选择文本"
grep -qF 't("message.selectText")' "$UI_MAIN" || missing="$missing 消息菜单缺选择文本入口"
for k114 in 'message.selectText' 'message.selectText.hint' 'message.copySelection' 'message.shareSelection' 'message.processSelection'; do
  grep -qF "\"$k114\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k114"
  grep -qF "\"$k114\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k114"
done
n_sel_test=0; [ -f "$SEL_TEST" ] && n_sel_test=$(grep -c '@Test' "$SEL_TEST")
[ "${n_sel_test:-0}" -ge 5 ] || missing="$missing SelectableTextTest @Test=$n_sel_test<5"
if [ -z "$missing" ]; then
  pass "#114 选择文本（B-37 内联选择）：会话内 SelectionContainer + 自定义 TextToolbar「复制/全选/分享」替代独立 SelectableTextDialog 弹窗；消息长按菜单「选择文本」进入内联选择态；分享选中接 ShareCardDialog；selectionSlice 纯函数 + SelectableTextTest $n_sel_test 条"
else
  fail "#114 选择文本缺:$missing"
fi

# ---------- #115 会话区悬浮定位按钮 ----------
missing=""
grep -qF 'fun locateSessionRowIndex(' "$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt" || missing="$missing 缺 locateSessionRowIndex"
grep -qF 'fun locateWorkspaceHeadIndex(' "$REPO/app/src/main/java/dev/pi/hub/DrawerRows.kt" || missing="$missing 缺 locateWorkspaceHeadIndex"
grep -qF 'drawer.locateCurrent' "$UI_MAIN" || missing="$missing 悬浮按钮缺无障碍文案键 drawer.locateCurrent"
grep -qF 'locateSessionRowIndex(rows, st.currentId)' "$UI_MAIN" || missing="$missing 悬浮按钮未按当前会话定位"
grep -qF 'listState.scrollToItem(direct)' "$UI_MAIN" || missing="$missing 悬浮按钮未 scrollToItem"
grep -qF '定位当前会话返回对应 SessionLine 的 index' "$HUB_TESTS/DrawerAnchorTest.kt" || missing="$missing 定位纯函数单测缺失"
grep -qF "\"drawer.locateCurrent\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 drawer.locateCurrent"
grep -qF "\"drawer.locateCurrent\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 drawer.locateCurrent"
if [ -z "$missing" ]; then
  pass "#115 会话区悬浮按钮「定位当前会话」：纯函数 locateSessionRowIndex/locateWorkspaceHeadIndex（折叠/截断退工作区头）+ DrawerContent 悬浮按钮点击 scrollToItem + 单测在册"
else
  fail "#115 会话区悬浮定位缺:$missing"
fi

# ---------- #116 一键已读 + 设置定期清理会话未读 ----------
missing=""
VM116="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
grep -qF 'fun markAllSessionsRead(' "$VM116" || missing="$missing VM 缺 markAllSessionsRead"
grep -qF 'fun withAllReadAt(' "$API" || missing="$missing Api 缺 withAllReadAt 纯函数"
grep -qF 'onMarkAllRead = { vm.markAllSessionsRead() }' "$UI_MAIN" || missing="$missing DrawerContent 未接一键已读"
grep -qF 'onMarkAllRead' "$UI_MAIN" || missing="$missing DrawerContent 缺 onMarkAllRead"
grep -qF 'drawer.markAllRead' "$UI_MAIN" || missing="$missing 一键已读按钮缺文案键"
grep -qF 'UnreadCleanupSection(' "$SETTINGS_KT" || missing="$missing 设置页缺 UnreadCleanupSection"
grep -qF 'setUnreadClearDays' "$VM116" || missing="$missing VM 缺 setUnreadClearDays"
grep -qF 'maybeAutoClearUnread' "$VM116" || missing="$missing VM 缺 maybeAutoClearUnread"
grep -qF 'fun unreadClearDue(' "$API" || missing="$missing Api 缺 unreadClearDue 纯函数"
grep -qF 'fun normalizeUnreadClearDays(' "$API" || missing="$missing Api 缺 normalizeUnreadClearDays 纯函数"
for k116 in 'drawer.markAllRead' 'drawer.markAllRead.done' 'settings.unreadCleanup' 'settings.unreadCleanup.off' 'settings.unreadCleanup.day1' 'settings.unreadCleanup.days7' 'settings.unreadCleanup.days30' 'settings.unreadCleanup.hint'; do
  grep -qF "\"$k116\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k116"
  grep -qF "\"$k116\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k116"
done
for t116 in 'withAllReadAt 把所有会话记成已读且取 max' '定期清理档位只认 0 1 7 30' '未读定期清理到期判据'; do
  grep -qF "$t116" "$HUB_TESTS/ReadAtTest.kt" || missing="$missing ReadAtTest 缺「$t116」用例"
done
if [ -z "$missing" ]; then
  pass "#116 一键已读 + 定期清理会话未读：顶部工作区管理按钮 onMarkAllRead→VM markAllSessionsRead→withAllReadAt；设置→数据与缓存 UnreadCleanupSection 0/1/7/30 天→setUnreadClearDays/maybeAutoClearUnread→unreadClearDue；ReadAtTest 3 条在册"
else
  fail "#116 一键已读/定期清理缺:$missing"
fi

# ---------- #117 dispatch-r16 admin-stuck：服务器运维更新/重启失败后不卡死 ----------
#   用户 2026-12-18 报「更新 fail 两次一直卡在这里没机会刷新」：旧形状把轮询终态写进 adminProgress 且永不
#   清除，progress != null 让「重启/更新」按钮永久禁用。本批：PollStep.failed 区分终态语气 + ViewModel
#   applyAdminStep 统一写状态（终态**必须**清 adminProgress，结果落 adminNotice/adminNoticeError，按主机
#   隔离、删主机/下次操作清理）+ 设置页终态提示（失败红色）+「刷新服务端状态」按钮（status != null 时显示，
#   文案走 settings.admin.refreshStatus 键）+ AdminPollTest failed 标记用例（正负样本）。
#   阴性控制（实测见 plans/dispatch-r16/LANE-admin-stuck.md）：a) 把终态改回写 adminProgress（旧卡死
#   形状）⇒ 反向断言 + 计数断言必红；b) 删「刷新服务端状态」按钮 ⇒ 红；c) 删 AdminPollTest 用例 ⇒ 红。
missing=""
ADMIN_POLL_KT117="$REPO/app/src/main/java/dev/pi/hub/AdminPoll.kt"
ADMIN_POLL_T117="$HUB_TESTS/AdminPollTest.kt"
grep -qF 'val failed: Boolean = false' "$ADMIN_POLL_KT117" || missing="$missing AdminPoll.kt 的 PollStep 缺 failed 标记"
grep -qF 'failed = true' "$ADMIN_POLL_KT117" || missing="$missing AdminPoll.kt 失败/超时终态没标 failed=true"
grep -qF 'private fun applyAdminStep' "$VM" || missing="$missing ViewModel 缺统一终态写状态入口 applyAdminStep"
APPLY_ADMIN_STEP117=$(awk '/private fun applyAdminStep\(/{b=1} b{print} b && /^    }$/{exit}' "$VM")
if [ -z "$APPLY_ADMIN_STEP117" ]; then
  missing="$missing 抽不到 applyAdminStep 函数体"
else
  grep -qF 'adminProgress = null' <<< "$APPLY_ADMIN_STEP117" || missing="$missing applyAdminStep 终态没清 adminProgress（会一直转圈+按钮禁用）"
  n_clear117=$(grep -cF 'adminProgress = null' <<< "$APPLY_ADMIN_STEP117" || true)
  [ "${n_clear117:-0}" -ge 2 ] || missing="$missing applyAdminStep 终态两分支未都清 adminProgress（命中 $n_clear117 < 2）"
  grep -qF 'adminNotice = step.message' <<< "$APPLY_ADMIN_STEP117" || missing="$missing applyAdminStep 终态没落 adminNotice"
  grep -qF 'adminNoticeError = true' <<< "$APPLY_ADMIN_STEP117" || missing="$missing applyAdminStep 失败终态没标 adminNoticeError"
  grep -qF 'step.keepPolling ->' <<< "$APPLY_ADMIN_STEP117" || missing="$missing applyAdminStep 缺 keepPolling 分支"
  grep -qF 'step.failed ->' <<< "$APPLY_ADMIN_STEP117" || missing="$missing applyAdminStep 缺 failed 分支"
  # 顺序断言：keepPolling 分支必须在 failed/else 终态分支之前（否则终态全被当在跑）
  kp_line117=$(grep -nF 'step.keepPolling ->' <<< "$APPLY_ADMIN_STEP117" | head -1 | cut -d: -f1)
  fl_line117=$(grep -nF 'step.failed ->' <<< "$APPLY_ADMIN_STEP117" | head -1 | cut -d: -f1)
  if [ -n "$kp_line117" ] && [ -n "$fl_line117" ] && [ "$kp_line117" -lt "$fl_line117" ]; then :; else
    missing="$missing applyAdminStep 的 keepPolling/failed 分支顺序不对"
  fi
  # 反向断言（旧卡死形状）：adminProgress = step.message 全 VM 只准出现在 applyAdminStep 的 keepPolling 分支
  n_prog_msg117=$(grep -cF 'adminProgress = step.message' "$VM" || true)
  if [ "${n_prog_msg117:-0}" -ne 1 ]; then
    missing="$missing VM 的 adminProgress = step.message 命中 $n_prog_msg117 处（只准 applyAdminStep.keepPolling 1 处；≠1 疑似旧卡死形状回潮）"
  fi
  if grep -qF 'adminProgress = step.message' "$VM" && ! grep -qF 'adminProgress = step.message' <<< "$APPLY_ADMIN_STEP117"; then
    missing="$missing VM 的 adminProgress = step.message 不在 applyAdminStep 内（旧卡死形状）"
  fi
fi
# 反向断言（旧卡死形状本体）：恢复/更新轮询调用点不得再把终态写进 adminProgress
if grep -qF '_state.update { it.copy(adminProgress = step.message) }' "$VM"; then
  missing="$missing VM 仍出现无条件 _state.update { it.copy(adminProgress = step.message) }（旧卡死形状：终态会一直挂在 adminProgress）"
fi
grep -qF 'adminProgress = polled.message' "$VM" && missing="$missing VM 仍出现 adminProgress = polled.message（旧卡死形状）"
n_apply117=$(grep -cF 'applyAdminStep(hostId,' "$VM" || true)
[ "${n_apply117:-0}" -ge 3 ] || missing="$missing restart/update 轮询调用点未统一走 applyAdminStep（命中 $n_apply117 < 3）"
grep -qF 'val adminNotice: String? = null' "$VM" || missing="$missing UiState 缺 adminNotice"
grep -qF 'val adminNoticeError: Boolean = false' "$VM" || missing="$missing UiState 缺 adminNoticeError"
grep -qF 'adminNotice = if (owned) null else it.adminNotice' "$VM" || missing="$missing deleteHost 没清 adminNotice（按主机清理）"
grep -qF 'adminNotice = if (it.adminForHost == hostId) it.adminNotice else null' "$VM" || missing="$missing loadAdminStatusFor 没按主机隔离 adminNotice"
grep -qF 'val notice = st.adminNotice.takeIf { st.adminForHost == hostId }' "$SETTINGS_KT" || missing="$missing Settings 没按主机取 adminNotice"
grep -qF 'val noticeIsError = st.adminNoticeError' "$SETTINGS_KT" || missing="$missing Settings 没取 adminNoticeError"
grep -qF 'tone = if (noticeIsError) HintTone.Danger else HintTone.Body' "$SETTINGS_KT" || missing="$missing Settings 终态提示失败没标红（Danger）"
grep -qF 'text = t("settings.admin.refreshStatus")' "$SETTINGS_KT" || missing="$missing Settings 缺走键的「刷新服务端状态」按钮"
if grep -qF '"刷新服务端状态"' "$SETTINGS_KT"; then
  missing="$missing Settings 仍硬编码「刷新服务端状态」（必须走 settings.admin.refreshStatus 键）"
fi
grep -qF 'enabled = progress == null && !(st.adminLoading && st.adminForHost == hostId)' "$SETTINGS_KT" || missing="$missing Settings「刷新服务端状态」按钮没在终态/非加载时可点"
grep -qF '"settings.admin.refreshStatus" to "刷新服务端状态"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 settings.admin.refreshStatus"
grep -qF '"settings.admin.refreshStatus" to ' "$STRINGS_EN_KT" || missing="$missing EN 缺键 settings.admin.refreshStatus"
grep -qF 'fun terminalStepsCarryFailedFlag' "$ADMIN_POLL_T117" || missing="$missing AdminPollTest 缺 terminalStepsCarryFailedFlag 用例"
grep -qF 'assertTrue(restartPollStep(2, "failed").failed)' "$ADMIN_POLL_T117" || missing="$missing AdminPollTest failed 用例缺失败正样本"
grep -qF 'assertFalse(restartPollStep(2, "ready").failed)' "$ADMIN_POLL_T117" || missing="$missing AdminPollTest failed 用例缺成功负样本"
grep -qF 'assertFalse(updatePollStep(1, "running").failed)' "$ADMIN_POLL_T117" || missing="$missing AdminPollTest failed 用例缺在跑负样本"
if [ -z "$missing" ]; then
  pass "#117 dispatch-r16 admin-stuck：服务器运维终态不卡死（PollStep.failed + applyAdminStep 终态必清 adminProgress、结果落 adminNotice/adminNoticeError 按主机隔离 + 设置页失败红色提示与「刷新服务端状态」键按钮 + AdminPollTest failed 正负样本）；反向断言禁止旧卡死形状"
else
  fail "#117 服务器运维更新失败卡死修复缺:$missing"
fi

# ---------- #118 dispatch-r17 a-cont A：续接默认开（重启/更新恢复 + 主动发「继续」） ----------
#   用户 2026-12-18 10:4x 口径：重启/更新可对中断会话主动发一句「继续」，让 agent 知道子代理因重启需要
#   重新派发；客户端远程控服务端更新/重启默认开。本批安卓侧：AdminStatus.resumeAfterRestart 默认/解析
#   fallback=true；canUpdate 仍以服务端返回为准；VM restart/update 未知状态 fallback=true；Settings 恢复
#   开关 checked fallback=true，caption/dialog/运维卡提示改走 settings.resumeAfterRestart.* 键表（新语义＋
#   子代理需重派）。阴性控制（脚本内反向断言）：旧 false 默认 / 旧硬编码 caption 回潮 ⇒ #118 + AdminPollTest
#   /StringsTest 必红。
missing=""
SETTINGS118="$SETTINGS_KT"
API118="$API"
VM118="$VM"
ADMIN_POLL_T118="$HUB_TESTS/AdminPollTest.kt"
STRINGS_T118="$HUB_TESTS/StringsTest.kt"
grep -qF 'val resumeAfterRestart: Boolean = true' "$API118" || missing="$missing Api.kt AdminStatus.resumeAfterRestart 默认未改 true"
grep -qF 'resumeAfterRestart = obj.optBoolean("resumeAfterRestart", true)' "$API118" || missing="$missing Api.kt adminStatus 解析 resumeAfterRestart fallback 未改 true"
# 反向断言：旧 false 默认形状不得回潮
grep -qF 'val resumeAfterRestart: Boolean = false' "$API118" && missing="$missing Api.kt 仍有 resumeAfterRestart 默认 false（旧形状）"
grep -qF 'resumeAfterRestart = obj.optBoolean("resumeAfterRestart", false)' "$API118" && missing="$missing Api.kt 解析 fallback 仍是 false（旧形状）"
# canUpdate 仍以服务端返回为准（不得改成默认 true）
grep -qF 'canUpdate = obj.optBoolean("canUpdate", false)' "$API118" || missing="$missing Api.kt canUpdate 不再以服务端返回为准（缺省 false）"
grep -qF 'canUpdate = obj.optBoolean("canUpdate", true)' "$API118" && missing="$missing Api.kt canUpdate 被改成默认 true（服务端说不能更新会变假能力）"
for fn118 in restartHubFor updateHubFor; do
  body118=$(vm_fn_body "$fn118")
  [ -n "$body118" ] || missing="$missing 抽不到 ViewModel.$fn118"
  grep -qF 'adminStatus?.resumeAfterRestart ?: true' <<< "$body118" || missing="$missing $fn118 未知状态 resume fallback 未改 true"
done
grep -qF 'adminStatus?.resumeAfterRestart ?: false' "$VM118" && missing="$missing ViewModel 仍有 resumeAfterRestart ?: false（旧默认关形状）"
grep -qF 'checked = status?.resumeAfterRestart ?: true' "$SETTINGS118" || missing="$missing Settings 恢复开关 checked fallback 未改 true"
grep -qF 'status?.resumeAfterRestart ?: false' "$SETTINGS118" && missing="$missing Settings 仍有 status?.resumeAfterRestart ?: false（旧形状）"
grep -qF 'caption = t("settings.resumeAfterRestart.caption")' "$SETTINGS118" || missing="$missing Settings 恢复开关 caption 未走 settings.resumeAfterRestart.caption 键"
grep -qF 't("settings.resumeAfterRestart.dialogOn")' "$SETTINGS118" || missing="$missing Settings 重启确认框未走 settings.resumeAfterRestart.dialogOn 键"
grep -qF 't("settings.resumeAfterRestart.dialogOff")' "$SETTINGS118" || missing="$missing Settings 重启确认框未走 settings.resumeAfterRestart.dialogOff 键"
grep -qF 't("settings.resumeAfterRestart.restoredHint")' "$SETTINGS118" || missing="$missing Settings 运维卡恢复提示未走 settings.resumeAfterRestart.restoredHint 键"
# 反向断言：旧文案（“不重发消息”与新语义相反）不得残留
grep -qF '不重发消息、不跑工具' "$SETTINGS118" && missing="$missing Settings 仍残留旧 caption「不重发消息、不跑工具」"
grep -qF 'idle 重建，不重发消息' "$SETTINGS118" && missing="$missing Settings 仍残留旧确认框「不重发消息」（与主动发「继续」矛盾）"
for k118 in 'settings.resumeAfterRestart.caption' 'settings.resumeAfterRestart.dialogOn' 'settings.resumeAfterRestart.dialogOff' 'settings.resumeAfterRestart.restoredHint' 'settings.resumeAfterRestart.notRestoredHint'; do
  grep -qF "\"$k118\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k118"
  grep -qF "\"$k118\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k118"
done
# zh-CN caption 新语义三要素：主动发「继续」+ 子代理随重启中断 + 未完成需重新派发
zh_cap118=$(grep -F '"settings.resumeAfterRestart.caption" to ' "$STRINGS_ZH_KT" || true)
grep -qF '继续' <<< "$zh_cap118" || missing="$missing zh-CN caption 未说明主动发「继续」"
grep -qF '子代理' <<< "$zh_cap118" || missing="$missing zh-CN caption 未说明子代理随重启中断"
grep -qF '重新派发' <<< "$zh_cap118" || missing="$missing zh-CN caption 未说明未完成子代理需重新派发"
grep -qF 'fun adminStatusResumeAfterRestartDefaultsTrue' "$ADMIN_POLL_T118" || missing="$missing AdminPollTest 缺 resumeAfterRestart 默认值用例"
grep -qF 'assertTrue(AdminStatus().resumeAfterRestart)' "$ADMIN_POLL_T118" || missing="$missing AdminPollTest 缺默认 true 断言"
grep -qF 'assertFalse(AdminStatus().canUpdate)' "$ADMIN_POLL_T118" || missing="$missing AdminPollTest 缺 canUpdate 不被本地冒充断言"
grep -qF 'dispatch-r17 续接与交棒键' "$STRINGS_T118" || missing="$missing StringsTest 缺 dispatch-r17 键表用例"
if [ -z "$missing" ]; then
  pass "#118 dispatch-r17 A：续接默认开（AdminStatus.resumeAfterRestart 默认/解析 fallback=true、canUpdate 仍以服务端为准；VM restart/update fallback=true；Settings 恢复开关 caption/dialog/运维卡提示走 settings.resumeAfterRestart.* 键表，新语义＝重建 idle 并主动发「继续」+ 子代理需重新派发；AdminPollTest/StringsTest 在册）"
else
  fail "#118 续接默认开缺:$missing"
fi

# ---------- #119 dispatch-r17 a-cont B：session_added null 血缘修复 + 交棒提示按工作区收口 ----------
#   用户 2026-12-18 10:5x 口径：新建会话顶栏显示「交棒自 null」且交棒提示跨工作区弹全局浮窗。根因：
#   ① onSessionAdded 的 e.optString("parentSessionId") 遇 JSON null 得字面量 "null"，造伪 lineage 并触发
#   GET /v1/sessions/null/… 404；② reason=="handoff" 无条件写 uiNotice。修法：optStringOrNull + sessionAddedParentId
#   /addedSessionLineage 不建伪血缘；shouldNoticeHandoff 只在事件 cwd == 当前观察工作区（当前会话 cwd，
#   无当前会话时 activeCwd / hostCwd）时提示；文案走 session.handoffNotice 键。阴性控制（脚本内反向断言）：
#   退回 e.optString("parentSessionId") 或无条件 handoff 提示 ⇒ #119 + SessionAddedTest 必红。
missing=""
LINEAGE119="$REPO/app/src/main/java/dev/pi/hub/Lineage.kt"
ADDED_KT119="$HUB_TESTS/SessionAddedTest.kt"
ADDED119=$(awk '/private fun onSessionAdded\(e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$ADDED119" ] || missing="$missing 抽不到 VM.onSessionAdded 函数体"
grep -qF 'internal fun JSONObject.optStringOrNull(name: String): String?' "$API" || missing="$missing Api.kt optStringOrNull 未改为 internal（onSessionAdded 无法复用判空）"
grep -qF 'if (isNull(name)) null else optString(name)' "$API" || missing="$missing Api.kt optStringOrNull 没用 isNull 判 JSON null"
if [ -n "$ADDED119" ]; then
  grep -qF 'e.optStringOrNull("parentSessionId")' <<< "$ADDED119" || missing="$missing onSessionAdded 未用 optStringOrNull 读 parentSessionId"
  grep -qF 'sessionAddedParentId(' <<< "$ADDED119" || missing="$missing onSessionAdded 未走 sessionAddedParentId 归一"
  grep -qF 'addedSessionLineage(' <<< "$ADDED119" || missing="$missing onSessionAdded 未走 addedSessionLineage 建血缘"
  grep -qF 'shouldNoticeHandoff(' <<< "$ADDED119" || missing="$missing onSessionAdded 交棒提示未按 shouldNoticeHandoff 收口"
  grep -qF 'handoffNoticeText(' <<< "$ADDED119" || missing="$missing onSessionAdded 提示文案未走 handoffNoticeText"
  # 反向断言：旧 bug 形状（optString 遇 null 变字面量 / 无条件 handoff 提示 / 硬编码中文）不得回潮
  grep -qF 'e.optString("parentSessionId")' "$VM" && missing="$missing ViewModel 仍有 e.optString(\"parentSessionId\")（JSON null 会变字面量 \"null\"）"
  grep -qF 'if (reason == "handoff") {' <<< "$ADDED119" && missing="$missing onSessionAdded 仍有无条件 if (reason == \"handoff\") 提示（跨工作区弹全局浮窗）"
  grep -qF 'if (reason == "handoff" && shouldNoticeHandoff(' <<< "$ADDED119" || missing="$missing onSessionAdded 的 handoff 分支未同时判 shouldNoticeHandoff"
fi
grep -qF '"交棒已建立：' "$VM" && missing="$missing ViewModel 仍硬编码「交棒已建立：」（应走 session.handoffNotice 键）"
for fn119 in 'internal fun sessionAddedParentId(' 'internal fun addedSessionLineage(' 'internal fun observedWorkspaceCwd(' 'internal fun shouldNoticeHandoff(' 'internal fun handoffNoticeText('; do
  grep -qF "$fn119" "$LINEAGE119" || missing="$missing Lineage.kt 缺纯函数 $fn119"
done
grep -qF '"session.handoffNotice" to "交棒已建立：{parent} → {child}"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键/值 session.handoffNotice"
grep -qF '"session.handoffNotice" to ' "$STRINGS_EN_KT" || missing="$missing EN 缺键 session.handoffNotice"
grep -qF '"session.handoffParentFallback" to "上一会话"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 session.handoffParentFallback"
grep -qF '"session.handoffParentFallback" to ' "$STRINGS_EN_KT" || missing="$missing EN 缺键 session.handoffParentFallback"
if [ -f "$ADDED_KT119" ]; then
  n_added119=$(grep -c '@Test' "$ADDED_KT119")
  [ "${n_added119:-0}" -ge 8 ] || missing="$missing SessionAddedTest @Test=$n_added119<8"
  for t119 in 'null parentSessionId 不建血缘' '同工作区 handoff 提示文案' '异工作区 handoff 不写 uiNotice' '无当前会话时按 activeCwd 判定'; do
    grep -qF "$t119" "$ADDED_KT119" || missing="$missing SessionAddedTest 缺「$t119」用例"
  done
  grep -qF 'assertNull(sessionAddedParentId("null"))' "$ADDED_KT119" || missing="$missing SessionAddedTest 缺字面量 \"null\" 阴控断言"
  grep -qF 'assertFalse(' "$ADDED_KT119" || missing="$missing SessionAddedTest 缺异工作区不提示阴控断言"
else
  missing="$missing 缺单测 SessionAddedTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#119 dispatch-r17 B：session_added null 血缘修复 + 交棒提示按工作区收口（optStringOrNull/sessionAddedParentId/addedSessionLineage 不造 parentId=\"null\" 伪血缘；shouldNoticeHandoff 只在事件 cwd == 当前观察工作区（当前会话 cwd / 无会话时 activeCwd→hostCwd，canonicalWorkspacePath 口径）时写 uiNotice；文案走 session.handoffNotice 键；SessionAddedTest 4 新用例 + 反向断言禁止旧 optString/无条件提示）"
else
  fail "#119 null 血缘/跨工作区交棒收口缺:$missing"
fi

# ---------- #120 用户 2026-12-18：三颗悬浮 pill 跟方向/中部走（不再常驻占视野） ----------
#   口径：
#   a) 「↑ 最早 / ↓ 最新」只在用户**往上/往下滚**时出现，否则收起：MessageList 记 `jumpDirection`
#      （只在 `next != prev` 的真实滚动帧更新；贴底/点跳转/进度条 seek 重置 None），传给
#      `jumpControlsVisibility(following, atBottom, direction)`；子代理正文同样接 `jumpDirection`。
#   b) 「收起本轮」pill 只在视野落在**展开态过程组的中部**（组头与组尾都在视口外）时才弹：
#      `ProcessViewport.kt#viewportInExpandedProcessMiddle` 纯函数按 `visibleItemsInfo` 几何判定，
#      MessageList 用 `derivedStateOf` 接 `viewportInProcessMiddle` 再进 `collapseRunVisibility`。
#   阴性控制：a) 删掉方向门（回到 !following && !atBottom 常显）⇒ JumpControlsTest 方向用例 + 本条锚点红；
#             b) 去掉 `viewportInProcessMiddle` 入参（只看 turnHasExpandedGroup）⇒ RunCollapseTest 必红。
PVT120="$REPO/app/src/main/java/dev/pi/hub/ProcessViewport.kt"
PVTT120="$HUB_TESTS/ProcessViewportTest.kt"
missing=""
[ -n "$ML_BODY89" ] || missing="$missing 抽不到 MessageList 函数体"
grep -qF 'var jumpDirection by remember(st.currentId)' <<< "$ML_BODY89" ||
  missing="$missing MessageList 缺 jumpDirection 状态（滚动方向）"
grep -qF 'jumpDirection = if (towardsOlder) JumpDirection.TowardOlder else JumpDirection.TowardNewer' <<< "$ML_BODY89" ||
  missing="$missing MessageList 没按 towardsOlder 更新 jumpDirection"
grep -qF 'if (next != prev)' <<< "$ML_BODY89" ||
  missing="$missing jumpDirection 更新没有 next != prev 闸（isScrollInProgress 翻转帧会误翻方向）"
[ "$(grep -cF 'jumpDirection = JumpDirection.None' <<< "$ML_BODY89")" -ge 4 ] ||
  missing="$missing jumpDirection 重置点不足 4 处（贴底/回到最早/点最新/进度条 seek）"
grep -qF 'direction = jumpDirection,' <<< "$ML_BODY89" ||
  missing="$missing MessageList 没把 jumpDirection 传进 jumpControlsVisibility"
grep -qF 'viewportInExpandedProcessMiddle(' <<< "$ML_BODY89" ||
  missing="$missing MessageList 没接 viewportInExpandedProcessMiddle（中部判据）"
grep -qF 'viewportInProcessMiddle = viewportInProcessMiddle,' <<< "$ML_BODY89" ||
  missing="$missing collapseRunVisibility 没接 viewportInProcessMiddle"
grep -qF 'viewportInProcessMiddle by remember(listState)' <<< "$ML_BODY89" ||
  missing="$missing viewportInProcessMiddle 没走 derivedStateOf（布局变化不驱动可见性）"
grep -qF 'subagentFollowVisible(following, atBottom, jumpDirection)' "$REPO/app/src/main/java/dev/pi/hub/SubagentUi.kt" ||
  missing="$missing 子代理正文没把滚动方向传给 subagentFollowVisible"
if [ -f "$PVT120" ]; then
  grep -qF 'internal fun viewportInExpandedProcessMiddle(' "$PVT120" ||
    missing="$missing ProcessViewport.kt 缺 viewportInExpandedProcessMiddle 纯函数"
  for ext120 in 'import androidx' 'import android'; do
    grep -qF "$ext120" "$PVT120" && missing="$missing ProcessViewport.kt 引入了 Android 依赖（$ext120）"
  done
else
  missing="$missing 缺 ProcessViewport.kt"
fi
if [ -f "$PVTT120" ]; then
  for t120 in '展开过程组两端都越过视口时判为中部' '组头还在视口内时不算中部' \
             '组尾收起过程还在视口内时不算中部' '阴性控制_整组可见或未展开时不得判为中部'; do
    grep -qF "$t120" "$PVTT120" || missing="$missing ProcessViewportTest 缺「$t120」用例"
  done
else
  missing="$missing 缺 ProcessViewportTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#120 悬浮 pill 跟滚动方向/过程中部走：↑最早 仅上滚、↓最新 仅下滚（无方向/贴底/跟随一律收起；真实滚动帧更新并 4 处重置）；收起本轮 仅当展开过程组覆盖整屏（组头组尾都在视口外）才弹；纯函数 ProcessViewport + JumpControls 方向真值表/阴性控制单测在册"
else
  fail "#120 pill 方向/中部收口缺:$missing"
fi

# ---------- #121 suite-decouple-ui-i18n-r1 G3：android i18n 全量（I18NA1 / I18NA2） ----------
#   口径（PLAN G3 + 用户 2026-12-18「i18n 支持」）：
#     a) 用户可见面硬编码 CJK 归零：`scripts/check-i18n.mjs --android --strict-zero` 必须 PASS
#        （基线全表 0 + 逐文件计数 0 + 键集合/值/占位符/error.<code> ⊆ ERROR_CODES/别名白名单同判）；
#     b) 两表键集合双向相等且 EN 真翻译（同值只允许 4 个白名单键：语言自称 ×2 / 协议冻结 [附件] / 无文字模板）；
#     c) 迁移后的域真走键：Ui.kt / Settings.kt / ViewModel.kt / Tutorial.kt / FileBrowser.kt / 小文件（Lineage/LiveFrame/
#        NativeSlash/QueueOps/AdminPoll/Attachments/…）；协议冻结 `[附件]` 两表同值（绝不翻译）；
#     d) locale 格式化与 web `pi-hub-web/locale-format.js` 同口径（LocaleFormat.kt 纯函数 + 时间相对分档 + 文件大小 +
#        日期时刻拆件 + 数字小数百分比金额），并接到 formatTimeRelMs / formatFileSize / turnUsageChips；
#     e) 单测：StringsTest 补缺键/占位符/语言切换/全表真翻译/冻结键；LocaleFormatTest 纯 JVM 覆盖 9+ 条含阴控。
#   阴性控制（本段脚本内实测）：
#     a) 往临时扫描目录注入一条 CJK 字面量 ⇒ `--strict-zero` 必红（门不是假绿；同时 ratchet 也必红）；
#     b) check-i18n --android --selftest 自带 7 类坏样本（删 EN 键/破占位符/注入硬编码/strict-zero 注入/
#        strict-zero 基线回潮/未知 error code/白名单缺键）必红 + 好样本必绿，本段要求其 rc=0。
missing=""
CHECK_I18N="$REPO/scripts/check-i18n.mjs"
LOCALE_FMT="$REPO/app/src/main/java/dev/pi/hub/LocaleFormat.kt"
LOCALE_FMT_TEST="$HUB_TESTS/LocaleFormatTest.kt"
[ -f "$CHECK_I18N" ] || missing="$missing 缺 scripts/check-i18n.mjs"
[ -f "$LOCALE_FMT" ] || missing="$missing 缺 LocaleFormat.kt"
[ -f "$LOCALE_FMT_TEST" ] || missing="$missing 缺 LocaleFormatTest.kt"
# a) 严格清零门 + 自测（阴控）
if [ -f "$CHECK_I18N" ]; then
  I18N_OUT121=$(node "$CHECK_I18N" --android --strict-zero 2>&1); I18N_RC121=$?
  [ "$I18N_RC121" -eq 0 ] || missing="$missing check-i18n --android --strict-zero rc=$I18N_RC121"
  grep -qF 'hardcoded CJK literals=0 across 0 files' <<< "$I18N_OUT121" ||
    missing="$missing strict-zero 输出不是 0 字面量/0 文件"
  node "$CHECK_I18N" --android --selftest >/dev/null 2>&1 ||
    missing="$missing check-i18n --android --selftest 失败（阴控未全红/好样本未绿）"
  # 阴控 a：注入一条 CJK 字面量到临时扫描目录 ⇒ 严格清零门必红
  I18N_BAD121=$(mktemp -d)
  cp "$UI_MAIN" "$I18N_BAD121/Ui.kt"
  printf '\nprivate val injectedI18nProbe = "新硬编码"\n' >> "$I18N_BAD121/Ui.kt"
  if I18N_SCAN_DIR="$I18N_BAD121" node "$CHECK_I18N" --android --strict-zero >/dev/null 2>&1; then
    missing="$missing 阴控失败：注入硬编码 CJK 后 --strict-zero 仍 PASS（门假绿）"
  fi
  if I18N_SCAN_DIR="$I18N_BAD121" node "$CHECK_I18N" --android >/dev/null 2>&1; then
    missing="$missing 阴控失败：注入硬编码 CJK 后 --android 棘轮仍 PASS"
  fi
  rm -rf "$I18N_BAD121"
fi
# b) 键表在册 + EN 真翻译 + 冻结键两表同值
for k121 in 'ui.rename' 'ui.collapseRunProcess' 'ui.attachmentExpiredDetail' 'ui.queueReminder' 'ui.serverStatus' \
            'settings.hostDetail.unpair' 'settings.recommend.whyLoopback' 'settings.cache.statsWithAge' \
            'vm.noServerConfig' 'vm.processGroupTitle' 'vm.editSendFailed' 'tutorial.tagline' 'tutorial.lan.title' \
            'fileBrowser.saveToDownloads' 'lineage.parent.handoff' 'live.parked' 'slash.builtinHeader' \
            'admin.poll.restartReady' 'attach.remove' 'queue.label' 'protocolPaths.unknownId' \
            'protocol.attachmentPrefix' 'time.dateFormat'; do
  grep -qF "\"$k121\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k121"
  grep -qF "\"$k121\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k121"
done
grep -qF '"protocol.attachmentPrefix" to "[附件]"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 协议冻结键协议附件前缀不是 [附件]"
grep -qF '"protocol.attachmentPrefix" to "[附件]"' "$STRINGS_EN_KT" || missing="$missing EN 协议冻结键不是 [附件]（会被翻译坏）"
grep -qF '"time.dateFormat" to "{month}/{day} {time}"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺 time.dateFormat 模板"
grep -qF '"time.dateFormat" to "{month}/{day} {time}"' "$STRINGS_EN_KT" || missing="$missing EN 缺 time.dateFormat 模板"
# c) 迁移后的域真走键（不是只往表里塞键没人用）
grep -qF 't("ui.rename")' "$UI_MAIN" || missing="$missing Ui.kt 未走 ui.rename"
grep -qF 'Strings.t("ui.serverStatus")' "$UI_MAIN" || missing="$missing Ui.kt semantics 未走 Strings.t(ui.serverStatus)"
grep -qF 'Strings.t("ui.attachmentExpiredDetail"' "$UI_MAIN" || missing="$missing Ui.kt Toast 未走 ui.attachmentExpiredDetail"
grep -qF 't("settings.hostDetail.unpair")' "$SETTINGS_KT" || missing="$missing Settings.kt 未走 settings.hostDetail.unpair"
grep -qF 'Strings.t("settings.recommend.whyLoopback")' "$SETTINGS_KT" || missing="$missing Settings.kt 纯函数未走 Strings.t"
grep -qF 'Strings.t("vm.noServerConfig")' "$VM" || missing="$missing ViewModel.kt 未走 vm.noServerConfig"
grep -qF 'Strings.t("vm.processGroupTitle"' "$VM" || missing="$missing ViewModel.kt 未走 vm.processGroupTitle"
grep -qF 't("tutorial.tagline")' "$REPO/app/src/main/java/dev/pi/hub/Tutorial.kt" || missing="$missing Tutorial.kt 未走 tutorial.tagline"
grep -qF 'Strings.t("tutorial.lan.title")' "$REPO/app/src/main/java/dev/pi/hub/Tutorial.kt" || missing="$missing Tutorial.kt 教程数据未走 Strings.t"
grep -qF 't("fileBrowser.saveToDownloads")' "$REPO/app/src/main/java/dev/pi/hub/FileBrowser.kt" || missing="$missing FileBrowser.kt 未走 fileBrowser.saveToDownloads"
grep -qF 'val QUEUE_ATTACH_PREFIX: String get() = Strings.t("protocol.attachmentPrefix")' "$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt" ||
  missing="$missing QueueOps.kt 未走 protocol.attachmentPrefix"
grep -qF 'Strings.t("protocol.attachmentPrefix")' "$API" || missing="$missing Api.kt 未走 protocol.attachmentPrefix"
# 反向：四个大文件不得再出现 CJK 字面量（复用官方扫描器 --print 的 JSON：只看这四个文件是否上榜）
I18N_PRINT121=$(node "$CHECK_I18N" --print 2>/dev/null)
for big121 in Ui.kt Settings.kt ViewModel.kt Tutorial.kt; do
  grep -qF "\"$big121\":" <<< "$I18N_PRINT121" && missing="$missing $big121 仍残留 CJK 字面量"
done
# d) locale 格式化与 web 同口径
for fn121 in 'internal val LOCALE_TAGS' 'internal fun localeTagOf(' 'internal fun formatDecimal(' \
             'internal fun formatNumber(' 'internal fun formatPercent(' 'internal fun formatCost(' \
             'internal fun formatFileSizeLocale(' 'internal fun formatDateParts(' 'internal fun relativeTimeSlot(' \
             'internal const val RELATIVE_JUST_NOW_MAX_MS = 60_000L' \
             'internal const val RELATIVE_MINUTES_MAX_MS = 3_600_000L' \
             'internal const val RELATIVE_HOURS_MAX_MS = 86_400_000L'; do
  grep -qF "$fn121" "$LOCALE_FMT" || missing="$missing LocaleFormat.kt 缺 $fn121"
done
for ext121 in 'import android' 'import androidx'; do
  grep -qF "$ext121" "$LOCALE_FMT" && missing="$missing LocaleFormat.kt 引入了 Android 依赖（$ext121，应为纯 JVM 函数）"
done
grep -qF 'val parts = formatDateParts(ts)' "$UI_MAIN" || missing="$missing formatTimeRelMs 未走 formatDateParts"
grep -qF 'Strings.t("time.dateFormat", "month" to parts.month, "day" to parts.day, "time" to parts.time)' "$UI_MAIN" ||
  missing="$missing formatTimeRelMs 日期档未走 time.dateFormat 模板"
grep -qF 'fun formatFileSize(bytes: Long): String = formatFileSizeLocale(bytes)' "$REPO/app/src/main/java/dev/pi/hub/FileDownload.kt" ||
  missing="$missing FileDownload.formatFileSize 未委托 formatFileSizeLocale"
grep -qF 'formatPercent(usage.cacheHitRate, 1)' "$REPO/app/src/main/java/dev/pi/hub/TurnActions.kt" ||
  missing="$missing TurnActions 缓存命中未走 formatPercent"
grep -qF 'formatDecimal(usage.output * 1000.0 / ms, 1)' "$REPO/app/src/main/java/dev/pi/hub/TurnActions.kt" ||
  missing="$missing TurnActions 速率未走 formatDecimal"
# e) 单测在册（StringsTest 扩充 + LocaleFormatTest）
if [ -f "$LOCALE_FMT_TEST" ]; then
  n_lf121=$(grep -c '@Test' "$LOCALE_FMT_TEST")
  [ "${n_lf121:-0}" -ge 9 ] || missing="$missing LocaleFormatTest @Test=$n_lf121<9"
  for t121 in 'localeTagOf 归一 zh 与 en' 'formatNumber 带千分位' 'formatDecimal 固定小数位' \
              'formatPercent 与 formatCost' 'formatFileSize 与 web 口径逐档一致' \
              'formatDateParts 双 locale 拆件' 'relativeTimeSlot 阈值与 web RELATIVE_SLOTS 逐档一致' \
              'formatTimeRelMs 日期档走 time_dateFormat 模板（zh-CN）'; do
    grep -qF "$t121" "$LOCALE_FMT_TEST" || missing="$missing LocaleFormatTest 缺「$t121」用例"
  done
  grep -c '阴控' "$LOCALE_FMT_TEST" >/dev/null || missing="$missing LocaleFormatTest 缺阴控断言注释"
else
  missing="$missing 缺单测 LocaleFormatTest.kt"
fi
if [ -f "$I18N_TEST" ]; then
  n_st121=$(grep -c '@Test' "$I18N_TEST")
  [ "${n_st121:-0}" -ge 16 ] || missing="$missing StringsTest @Test=$n_st121<16"
  for t121 in 'EN 全表真翻译 除白名单同值键外都不同于 zh-CN' '协议冻结键两表同值 附件' \
              '语言切换全表即时生效且不产生缺键' '占位符 漏传保留 多传忽略' \
              '新迁入模板占位符可替换（zh-CN 与 en）' '阴性控制 缺键返回 key 并记账'; do
    grep -qF "$t121" "$I18N_TEST" || missing="$missing StringsTest 缺「$t121」用例"
  done
else
  missing="$missing 缺单测 StringsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#121 suite-decouple-ui-i18n-r1 G3 android i18n 全量：硬编码 CJK 923→0（check-i18n --android --strict-zero PASS + selftest PASS，基线全表 0 且脚本内注入 CJK 阴控必红）；两表 995 键双向相等 + EN 真翻译（仅 4 白名单同值键：语言自称×2 / 协议冻结 [附件] / time.dateFormat 模板）；Ui/Settings/ViewModel/Tutorial/FileBrowser 与 27 小文件全走键；LocaleFormat.kt 与 web locale-format.js 同口径（数字/小数/百分比/金额/文件大小/日期时刻/相对分档）+ formatTimeRelMs/formatFileSize/turnUsageChips 接线；LocaleFormatTest $n_lf121 条 + StringsTest $n_st121 条在册"
else
  fail "#121 android i18n 全量缺:$missing"
fi

# ---------- #122 web-pin-menu-r1 U2：安卓会话列表菜单精简 + 会话内内容菜单（对齐 web） ----------
#   口径：SessionTarget 只留列表级（重命名/删除/回收槽位/多选/固定）；SessionContentTarget 承接内容级
#   （复制为新分支/导出/分享/压缩上下文/压缩前历史，只作用于当前会话）；ChatTopBar 有会话菜单键（MoreHoriz
#   + trackPressPoint ⇒ onSessionMenu）接到 SessionContentTarget；不复活旧顶栏 MoreVert/DropdownMenu（#102）。
#   阴性控制：SessionMenuTest.kt 源码变异（把 fork 塞回 SessionTarget / 删 ChatTopBar 会话菜单接线 / 内容菜单改
#   非当前会话 id）必红。
SESSMENU_TEST="$HUB_TESTS/SessionMenuTest.kt"
missing=""
grep -qF 'data class SessionContentTarget(val id: String, override val anchor: IntOffset) : ActionSheetTarget' "$UI_MAIN" ||
  missing="$missing Ui.kt 缺 SessionContentTarget"
grep -qF 'onSessionMenu: (IntOffset) -> Unit,' "$UI_MAIN" || missing="$missing ChatTopBar 缺 onSessionMenu 参数"
grep -qF 'Icons.Outlined.MoreHoriz' "$UI_MAIN" || missing="$missing 会话菜单键图标不是 MoreHoriz"
grep -qF 'clickable(role = Role.Button) { onSessionMenu(sessionMenuPress.lastPress) }' "$UI_MAIN" || missing="$missing 会话菜单键没接 onSessionMenu（需 role = Role.Button）"
grep -qF 'ActionSheetTarget.SessionContentTarget(id, anchor)' "$UI_MAIN" || missing="$missing MainScreen 没接 SessionContentTarget"
grep -qF 't("ui.sessionMenu")' "$UI_MAIN" || missing="$missing 会话菜单键缺无障碍文案 ui.sessionMenu"
grep -qF '"ui.sessionMenu" to "会话操作"' "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 ui.sessionMenu"
grep -qF '"ui.sessionMenu" to "Session actions"' "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 ui.sessionMenu"
if [ -f "$SESSMENU_TEST" ]; then
  n_sm=$(grep -c '@Test' "$SESSMENU_TEST")
  [ "${n_sm:-0}" -ge 4 ] || missing="$missing SessionMenuTest @Test=$n_sm<4"
  for t_sm in '列表菜单只留列表级操作' '会话内菜单承接内容级操作且按序' 'ChatTopBar 会话菜单键接到当前会话' '阴性控制_把内容级操作塞回列表菜单必红'; do
    grep -qF "$t_sm" "$SESSMENU_TEST" || missing="$missing SessionMenuTest 缺「$t_sm」用例"
  done
else
  missing="$missing 缺单测 SessionMenuTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#122 web-pin-menu-r1 U2 安卓菜单分流：列表长按只留列表级（重命名/删除/回收槽位/多选/固定）+ 会话内 SessionContentTarget（分叉/导出/分享/压缩/压缩前历史，按序）+ ChatTopBar 会话菜单键（MoreHoriz + trackPressPoint → onSessionMenu；不复活 MoreVert/DropdownMenu）+ SessionMenuTest $n_sm 条（含阴控）"
else
  fail "#122 web-pin-menu-r1 U2 安卓菜单分流缺:$missing"
fi

# ---------- #123 workspace-groups-r1（X19）：工作区自定义分组 + 分组切换条 + 移动/管理弹层 ----------
#   口径：WorkspaceGroups.kt 纯函数（与 web workspace-groups.js 同形，JSON 手写解析不依赖 org.json）；
#   prefs `workspaceGroups` 对齐 web `pihub.workspaceGroups`；DrawerContent 分组 tab 条（搜索态隐藏/跨全部组）+
#   非搜索态先按 tab 过滤再排序与 pinnedFirst + WorkspaceTarget「移动到分组」+ 分组管理弹层（改名/上移下移/
#   删除二次确认/新建）。阴性控制：WorkspaceGroupsTest 含坏实现对照（只追加不剥旧组必与判据冲突）+ 源码变异
#   （删过滤/删 tab/删二次确认）必红。
WG_KT="$REPO/app/src/main/java/dev/pi/hub/WorkspaceGroups.kt"
WG_TEST="$HUB_TESTS/WorkspaceGroupsTest.kt"
missing=""
if [ -f "$WG_KT" ]; then
  for fn123 in 'const val ALL_GROUP_TAB = "__all__"' 'const val UNGROUPED_GROUP_TAB = "__ungrouped__"' \
               'data class WorkspaceGroupEntry(' 'fun normalizeWorkspaceGroups(' 'fun parseWorkspaceGroups(' \
               'fun serializeWorkspaceGroups(' 'fun groupOfWorkspace(' 'fun workspaceInGroupTab(' \
               'fun moveWorkspaceToGroup(' 'fun createWorkspaceGroup(' 'fun renameWorkspaceGroup(' \
               'fun deleteWorkspaceGroup(' 'fun moveWorkspaceGroup(' 'fun workspaceGroupTabs(' \
               'fun activeWorkspaceGroupTab(' 'fun resolveGroupTab('; do
    grep -qF "$fn123" "$WG_KT" || missing="$missing WorkspaceGroups.kt 缺 $fn123"
  done
  for ext123 in 'import android' 'import androidx' 'org.json'; do
    grep -qF "$ext123" "$WG_KT" && missing="$missing WorkspaceGroups.kt 引入了非纯 JVM 依赖（$ext123）"
  done
else
  missing="$missing 缺 WorkspaceGroups.kt"
fi
grep -qF 'var workspaceGroups: List<WorkspaceGroupEntry>' "$API" || missing="$missing Api.kt 缺 workspaceGroups prefs"
VM_MAIN="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
grep -qF 'val workspaceGroups: List<WorkspaceGroupEntry> = emptyList()' "$VM_MAIN" || missing="$missing UiState 缺 workspaceGroups"
grep -qF 'fun saveWorkspaceGroups(groups: List<WorkspaceGroupEntry>)' "$UI_MAIN" && missing="$missing saveWorkspaceGroups 应在 ViewModel 不在 Ui.kt"
grep -qF 'fun saveWorkspaceGroups(groups: List<WorkspaceGroupEntry>)' "$VM_MAIN" || missing="$missing ViewModel 缺 saveWorkspaceGroups"
grep -qF 'fun assignWorkspaceToGroup(path: String, groupId: String)' "$VM_MAIN" || missing="$missing ViewModel 缺 assignWorkspaceToGroup"
grep -qF 'val tab = resolveGroupTab(st.workspaceGroups, activeGroupTab)' "$UI_MAIN" || missing="$missing DrawerContent 未按分组 tab 过滤"
grep -qF 'all.filter { workspaceInGroupTab(st.workspaceGroups, tab, it.workspace.path) }' "$UI_MAIN" || missing="$missing 过滤未走 workspaceInGroupTab 纯函数"
grep -qF 'if (searchQuery.isBlank()) {' "$UI_MAIN" || missing="$missing 搜索态未隐藏分组 tab"
grep -qF 'private fun WorkspaceGroupTabsRow(' "$UI_MAIN" || missing="$missing 缺分组切换条 WorkspaceGroupTabsRow"
grep -qF 'Text(t("drawer.groupCreateChip"), fontSize = 12.sp, color = c.secondary)' "$UI_MAIN" || missing="$missing 分组切换条末按钮不是「＋ 新建分组」"
grep -qF 'onClick = { onSelect(id) }' "$UI_MAIN" || missing="$missing 单击分组气泡未只选中（仍走管理弹层）"
grep -qF 'combinedClickable(' "$UI_MAIN" || missing="$missing 分组气泡缺长按入口 combinedClickable"
grep -qF 'workspaceGroupMenuActions(' "$UI_MAIN" || missing="$missing 分组气泡长按菜单未走 workspaceGroupMenuActions"
grep -qF 'WorkspaceGroupInlineRenameField(' "$UI_MAIN" || missing="$missing 重命名未走气泡内联编辑"
grep -qF 'if (id != ALL_GROUP_TAB && id == current) onManage()' "$UI_MAIN" && missing="$missing 分组气泡又回到单击当前组开管理弹层"
grep -qF 'UNGROUPED_GROUP_TAB -> t("drawer.groupUngrouped")' "$UI_MAIN" && missing="$missing 分组切换条仍画「未分组」chip"
grep -qF 'private fun MoveGroupDialog(' "$UI_MAIN" || missing="$missing 缺移动到分组弹层 MoveGroupDialog"
grep -qF 'private fun GroupManageDialog(' "$UI_MAIN" || missing="$missing 缺新建分组弹层 GroupManageDialog"
GM123=$(awk '/^private fun GroupManageDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$GM123" ] || missing="$missing 抽不到 Ui.kt GroupManageDialog 函数体"
grep -qF 'newWorkspaceGroupWithPaths(newName, submitPaths)' <<< "$GM123" || missing="$missing GroupManageDialog 不是新建表单（缺 newWorkspaceGroupWithPaths）"
grep -qE 'renameGroup\(|reorderGroup\(|removeGroup\(' <<< "$GM123" && missing="$missing GroupManageDialog 又含已有分组管理列表"
grep -qF 'onDismiss()' <<< "$GM123" || missing="$missing 新建分组模式建完未关层"
grep -qF 't("drawer.groupMoveTo"), enabled = target.item.path.isNotBlank()' "$UI_MAIN" || missing="$missing 工作区菜单缺「移动到分组」"
grep -qF 't("ui.groupDeleteConfirm", "name" to group.name)' "$UI_MAIN" || missing="$missing 删除分组缺二次确认"
grep -qF 'heightIn(min = 40.dp)' "$UI_MAIN" || missing="$missing 分组 chip 触控高度不足 40dp"
for key123 in drawer.groupAll drawer.groupUngrouped drawer.groupManage drawer.groupMoveTo drawer.groupMoveHint \
           drawer.groupRename drawer.groupMoveUp drawer.groupMoveDown drawer.groupDelete drawer.groupEmpty \
           drawer.groupNamePlaceholder drawer.groupCreate ui.groupDeleteConfirm; do
  grep -qF "\"$key123\" to" "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 $key123"
  grep -qF "\"$key123\" to" "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 $key123"
done
if [ -f "$WG_TEST" ]; then
  n_wg123=$(grep -c '@Test' "$WG_TEST")
  [ "${n_wg123:-0}" -ge 13 ] || missing="$missing WorkspaceGroupsTest @Test=$n_wg123<13"
  for t123 in '坏值回空表' '跨组路径保首次' '往返一致' 'moveWorkspaceToGroup 剥离旧组且幂等' \
              'createWorkspaceGroup 追加且空名忽略' 'renameWorkspaceGroup 与 deleteWorkspaceGroup' \
              'workspaceInGroupTab 默认只含未归属 自定义组' 'workspaceGroupTabs 只有全部与自定义组 无未分组' \
              'activeWorkspaceGroupTab 与 resolveGroupTab' '阴性控制 坏实现必被上述判据抓红'; do
    grep -qF "$t123" "$WG_TEST" || missing="$missing WorkspaceGroupsTest 缺「$t123」用例"
  done
else
  missing="$missing 缺单测 WorkspaceGroupsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#123 workspace-groups-r1 X19：工作区自定义分组（WorkspaceGroups.kt 纯函数 15 条 + prefs/save 单入口 + tab 过滤前置于排序/固定 + 搜索态隐藏跨组 + 移动/管理弹层/删除二次确认 + ≥40dp + i18n 键齐全 + WorkspaceGroupsTest $n_wg123 条含阴控）"
else
  fail "#123 workspace-groups-r1 X19 缺:$missing"
fi

# ---------- #124 web-group-ux-r1（X19/X20）：分组无未分组 chip / 新建分组按钮 / 新建表单无模型选择 / cwd 不弹自身候选 ----------
missing=""
grep -qF 'val tab = resolveGroupTab(st.workspaceGroups, activeGroupTab)' "$UI_MAIN" || missing="$missing DrawerContent 未按分组 tab 过滤"
grep -qF 'val tabs = remember(st.workspaceGroups, workspacePaths) { workspaceGroupTabs(st.workspaceGroups, workspacePaths) }' "$UI_MAIN" || missing="$missing 分组 tab 来源变了"
grep -qF 'UNGROUPED_GROUP_TAB' "$REPO/app/src/main/java/dev/pi/hub/WorkspaceGroups.kt" || missing="$missing WorkspaceGroups.kt 缺兼容常量"
grep -qF '.filter { it != resolved && it.startsWith(resolved) }' "$UI_MAIN" || missing="$missing 本地路径候选未排除当前输入自身"
grep -qF "e -> (resolvedDir.trimEnd('/') + \"/\" + e.name) != resolvedQuery" "$UI_MAIN" || missing="$missing 主机目录候选未排除当前输入自身"
grep -qF 'fun AddWorkspaceDialog(' "$UI_MAIN" || missing="$missing 缺 AddWorkspaceDialog"
if sed -n '/private fun AddWorkspaceDialog(/,/^}/p' "$UI_MAIN" | grep -qE 'ModelSheet|model-select|new-model|模型\(可选\)'; then
  missing="$missing 新建工作区弹层又出现模型选择（应只保留输入栏模型入口）"
fi
if [ -f "$HUB_TESTS/PathDisplayTest.kt" ]; then
  grep -qF 'localSuggestionsExcludeSelfExactMatchAndRespectLimit' "$HUB_TESTS/PathDisplayTest.kt" || missing="$missing PathDisplayTest 缺自身候选排除用例"
else
  missing="$missing 缺单测 PathDisplayTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#124 web-group-ux-r1：无未分组 chip（未归属进全部）+ 顶栏新建分组按钮走 createOnly 弹层 + 新建工作区无重复模型选择 + cwd 联想排除当前输入自身（PathDisplayTest 含用例）"
else
  fail "#124 web-group-ux-r1 缺:$missing"
fi


# ---------- #125 queue-reorder-r1 Stage 3：Android 端改序/切 kind/来源徽标/丢失面警告/降级/409/单飞 ----------
#   口径（DESIGN §6 Stage 3 + §5.1/§5.2 + web model-queue.js/state.js）：
#   纯函数 QueueOps.kt（无 Android/Compose/org.json 依赖）：queueItemsOf/queueSupportsReorder/movePlan/
#   toggleKindTarget（保持原相对位置钳制 min(fromIndex,targetLen)）/toggleKindPlan（请求省略 to.index）/
#   sourceBadgeOf（不产 plugin）/reconcileQueuedAttachments（id 优先 + 文本守卫 + 文本 FIFO 回绑）/
#   applyQueueSnapshot（version 合并 + in-flight 同旧帧不闪回 + 旧帧 items=null）/queueMoveRequestBody/
#   dragPlan（跨组 stub 返回 null）/queueMoveEnabled+queueKindToggleEnabled（首尾/locked/单飞禁用）；
#   Api.kt：queueMove（POST session-queue-move，切 kind 省略 to.index）+ queueGet（GET session-queue-get）+
#   queueSnapshotOf 解析 items/version/known + HubHttpException.data（error.data.current）；ProtocolConst 新增
#   queue_conflict/queue_entry_not_movable/invalid_queue_move 具名常量；
#   ViewModel：queueMove 乐观更新 + 单飞 in-flight token（dequeueAll/openSessionNow/newChat/selectHost/abort
#   作废，对齐 web P2-2）+ 会话校验 + 409 error.data.current 优先回滚/无 data 回退 GET queue + 500/网络回滚 +
#   附件按 id 对账 + 首次改序/切 kind 丢失面确认（prefs queueReorderWarned「不再提示」）+ SSE queue 帧走
#   applyQueueSnapshot（旧帧保留文本差）；复核 P2-4：400 invalid_queue_move（known:false 用 id）→ GET queue 刷新 + 提示；
#   Ui.kt：分组头 + kind 切换 chip（省略 to.index）/来源徽标/↑↓（≥40dp + contentDescription + PlainTooltip title，
#   moveUpTitle/moveDownTitle 真接线）/首尾与 locked 禁用/旧服务端无 items 隐藏新控件/确认对话框（Checkbox 不再提示）/
#   既有撤回/编辑/撤回并编辑不回归；
#   阴性控制（真实变异必红，见 REPORT-S3 + QueueOpsTest 的 阴性控制_* 用例）：
#     a) toggleKindTarget 回退追加末尾 ⇒ QueueOpsTest「阴性控制_切kind回退追加末尾必红」+ 钳制用例红；
#     b) reconcileQueuedAttachments id 命中不校验文本 ⇒ 「阴性控制_id命中不校验文本必红」+ 文本守卫用例红；
#     c) 旧帧不降级（queueSupportsReorder 恒 true）⇒ 「阴性控制_旧帧不降级必红」+ 旧帧兼容用例红；
#     d) dragPlan 跨组放开 ⇒ 「阴性控制_跨组拖动放开必红」红；
#     e) 同 kind to=index=len 误判非 noop ⇒ 「阴性控制_同kind等价目标误判非noop必红」红。
missing=""
QO125="$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt"
API125="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
VM125="$VM"
UI125="$UI_MAIN"
PROTO125="$REPO/app/src/main/java/dev/pi/hub/ProtocolConst.kt"
QOT125="$HUB_TESTS/QueueOpsTest.kt"
for fn125 in 'fun queueItemsOf(' 'fun queueSupportsReorder(' 'fun movePlan(' 'fun toggleKindTarget(' \
              'fun toggleKindPlan(' 'fun sourceBadgeOf(' 'fun reconcileQueuedAttachments(' \
              'fun reconcileQueuedAttachmentsInMap(' 'fun applyQueueSnapshot(' 'fun queueWithRows(' \
              'fun queueMoveRequestBody(' 'fun dragPlan(' 'fun queueMoveEnabled(' 'fun queueKindToggleEnabled('; do
  grep -qF "$fn125" "$QO125" || missing="$missing QueueOps.kt 缺 $fn125"
done
for ext125 in 'import android' 'import androidx' 'org.json'; do
  grep -qF "$ext125" "$QO125" && missing="$missing QueueOps.kt 引入了非纯 JVM 依赖（$ext125）"
done
grep -qF 'minOf(fromIndex, targetLen)' "$QO125" || missing="$missing toggleKindTarget 未按 min(fromIndex,targetLen) 钳制（切 kind 沉底）"
grep -qF 'if (toKind != item.kind) return null' "$QO125" || missing="$missing dragPlan 跨组 stub 缺失（第一阶段不接线）"
grep -qF 'nextRows[rowIndex].text == record.text' "$QO125" || missing="$missing reconcileQueuedAttachments 缺 id 命中文本守卫"
grep -qF 'if (inFlight && frameVersion <= prevVersion)' "$QO125" || missing="$missing applyQueueSnapshot 缺 in-flight 同/旧帧不闪回"
grep -qF 'items = if (hasItems) rows else null' "$QO125" || missing="$missing applyQueueSnapshot 旧帧未保留 items=null 降级"
# Api：新端点 + items/version/known 解析 + 409 error.data
grep -qF 'fun queueMove(id: String, body: QueueMoveRequest)' "$API125" || missing="$missing Api.kt 缺 queueMove"
grep -qF 'fun queueGet(id: String)' "$API125" || missing="$missing Api.kt 缺 queueGet"
grep -qF 'ProtocolPaths.path("session-queue-move", "id" to id)' "$API125" || missing="$missing queueMove 未走契约 id session-queue-move"
grep -qF 'ProtocolPaths.path("session-queue-get", "id" to id)' "$API125" || missing="$missing queueGet 未走契约 id session-queue-get"
grep -qF 'val data: JSONObject? = null' "$API125" || missing="$missing HubHttpException 缺 data 字段（409 error.data.current）"
grep -qF 'val data = err?.optJSONObject("data")' "$API125" || missing="$missing httpError 未解析 error.data"
grep -qF 'QueueItem(' "$API125" || missing="$missing queueSnapshotOf 未解析 items[]"
for c125 in 'ERROR_INVALID_QUEUE_MOVE' 'ERROR_QUEUE_CONFLICT' 'ERROR_QUEUE_ENTRY_NOT_MOVABLE'; do
  grep -qF "const val $c125 =" "$PROTO125" || missing="$missing ProtocolConst 缺 $c125"
done
# ViewModel：queueMove/confirm/单飞/409/回退/作废/附件对账
for vm125 in 'fun queueMove(id: String, toKind: String, toIndex: Int?)' 'fun confirmQueueReorder(dontAsk: Boolean)' \
             'private fun runQueueMove(' 'private fun invalidateQueueOps()' \
             'ProtocolConst.ERROR_QUEUE_CONFLICT' 'ProtocolConst.ERROR_QUEUE_ENTRY_NOT_MOVABLE' \
             'ProtocolConst.ERROR_INVALID_QUEUE_MOVE' \
             'http.data?.optJSONObject("current")' 'ensureApi().queueGet(sid)' \
             'reconcileQueuedAttachmentsInMap(queuedAttachments' 'prefs.queueReorderWarned'; do
  grep -qF "$vm125" "$VM125" || missing="$missing ViewModel 缺 $vm125"
done
grep -qF 'ensureApi().queueMove(sid, body)' "$VM125" || missing="$missing ViewModel 没发 POST /queue/move（ensureApi().queueMove）"
grep -qF 'toggleKindPlan(rows, id)' "$VM125" || missing="$missing ViewModel 切 kind 未走 toggleKindPlan（省略 to.index）"
grep -qF 'queueMoveInFlight' "$VM125" || missing="$missing ViewModel 缺改序单飞标记"
grep -qF 'queueOpToken' "$VM125" || missing="$missing ViewModel 缺操作 token（切会话/清队列作废挂起回调）"
VM_OPEN125=$(vm_fn_body openSessionNow)
grep -qF 'invalidateQueueOps()' <<< "$VM_OPEN125" || missing="$missing openSessionNow 未作废改序 token（切会话迟到回包会画旧队列）"
grep -qF 'queueItems = null,' <<< "$VM_OPEN125" || missing="$missing openSessionNow 未清 queueItems"
grep -qF 'queueReorderConfirm = null,' <<< "$VM_OPEN125" || missing="$missing openSessionNow 未清挂起的改序确认"
VM_EDITALL125=$(vm_fn_body queueEditAll)
grep -qF 'invalidateQueueOps()' <<< "$VM_EDITALL125" || missing="$missing queueEditAll 未作废改序 token（web P2-2 对齐）"
VM_ABORT125=$(vm_fn_body abort)
grep -qF 'invalidateQueueOps()' <<< "$VM_ABORT125" || missing="$missing abort 未作废改序 token"
VM_NEW125=$(vm_fn_body newChat)
grep -qF 'invalidateQueueOps()' <<< "$VM_NEW125" || missing="$missing newChat 未作废改序 token"
VM_RUNMOVE125=$(vm_fn_body runQueueMove)
grep -qF 'ProtocolConst.ERROR_INVALID_QUEUE_MOVE ->' <<< "$VM_RUNMOVE125" || missing="$missing runQueueMove 缺 invalid_queue_move 分支（known:false 用 id 会 400 且不刷新）"
grep -qF 'ensureApi().queueGet(sid)' <<< "$VM_RUNMOVE125" || missing="$missing invalid_queue_move 分支未回退 GET /queue 刷新快照"
grep -qF 'queue.snapshotRefreshed' <<< "$VM_RUNMOVE125" || missing="$missing invalid_queue_move 分支缺刷新提示（queue.snapshotRefreshed）"
VM_APPLY125=$(awk '/private fun applyEvent\(session: SseSession, e: JSONObject\)/{b=1} b{print} b && /^    }$/{exit}' "$VM")
grep -qF 'applyQueueSnapshot(prev, frame, inFlight = queueMoveInFlight)' <<< "$VM_APPLY125" || missing="$missing SSE queue 帧未走 applyQueueSnapshot（version 合并 + in-flight 不闪回）"
grep -qF 'reconcileQueuedAttachmentsInMap(queuedAttachments, id, queueRowsOf(next))' <<< "$VM_APPLY125" || missing="$missing SSE 新帧未按 id 对账附件"
grep -qF 'queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removed)' <<< "$VM_APPLY125" || missing="$missing SSE 旧帧保留文本差消费附件登记"
grep -qF 'fun queueMove(' "$UI125" && missing="$missing Ui.kt 不应定义 queueMove"
# Ui：分组头/kind chip/来源徽标/↑↓/≥40dp/contentDescription/locked/降级/警告对话框
for ui125 in 'queue.groupSteering' 'queue.groupQueue' 'queueKindToggleLabel(msg)' 'queueKindToggleEnabled(msg, busy)' \
             'sourceBadgeOf(msg)' 'queue.moveUpDesc' 'queue.moveDownDesc' 'queueKindToggleDescription(msg)' \
             'Icons.Outlined.KeyboardArrowUp' 'Icons.Outlined.KeyboardArrowDown' \
             'queueMoveEnabled(msg, -1, kindCount, busy)' 'queueMoveEnabled(msg, 1, kindCount, busy)' \
             'onQueueMove(it, targetKind, null)' 'QueueReorderWarnDialog' 'Checkbox(checked = dontAsk' \
             'queue.reorderWarn' 'queue.reorderWarnDontAsk' 'queue.reorderWarnOk' 'supportsReorder' \
             'queueItems: List<QueueItem>?,' 'queueMoveBusy: Boolean,' \
             't("queue.moveUpTitle")' 't("queue.moveDownTitle")' 'PlainTooltip'; do
  grep -qF "$ui125" "$UI125" || missing="$missing Ui.kt 缺 $ui125"
done
# 触控 ≥40dp：kind chip + 上下移按钮都带 heightIn(min=40.dp) / widthIn(min=40.dp)
grep -qF 'modifier = Modifier.heightIn(min = 40.dp),' "$UI125" || missing="$missing Ui.kt kind 切换 chip 触控 <40dp"
grep -qF 'modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp),' "$UI125" || missing="$missing Ui.kt ↑↓ 按钮触控 <40dp"
grep -cF 'modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp),' "$UI125" | grep -qE '^[2-9]' ||
  missing="$missing Ui.kt ↑↓ 两个按钮都要 ≥40dp 触控"
# 旧服务端无 items 时隐藏新控件：新控件都在 if (supportsReorder) 内，且 queueSupportsReorder(null)=false 有测试钉
grep -qF 'if (supportsReorder) {' "$UI125" || missing="$missing Ui.kt 新控件未受 supportsReorder 闸门（旧服务端会露出新按钮）"
# i18n：新键两表齐全
for k125 in queue.groupSteering queue.groupQueue queue.kindSteering queue.kindQueue queue.kindSwitchLabel \
            queue.kindSwitchDesc queue.moveUpTitle queue.moveDownTitle queue.moveUpDesc queue.moveDownDesc \
            queue.sourceSystem queue.sourceSystemPlain queue.sourceUnknown queue.reorderWarn \
            queue.reorderWarnDontAsk queue.reorderWarnOk queue.conflictRefreshed queue.snapshotRefreshed \
            queue.notMovable queue.moveFailed; do
  grep -qF "\"$k125\" to" "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 $k125"
  grep -qF "\"$k125\" to" "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 $k125"
done
if [ -f "$QOT125" ]; then
  n_qr125=$(grep -c '@Test' "$QOT125")
  [ "${n_qr125:-0}" -ge 16 ] || missing="$missing QueueOpsTest @Test=$n_qr125<16（应含 queue-reorder-r1 用例）"
  for t125 in 'queueItemsOf：新帧按 items 归一 kind 内下标并重排 steering 在前' \
              '旧帧兼容：无 items 时合成为 legacy 行且不支持新控件' \
              '切 kind 保持原相对位置：A 从插队 0 切排队落到 followUp 0（不沉底）' \
              '切 kind 保持原相对位置：X 从排队 0 切插队置顶 steering 0' \
              '切 kind 钳制：目标组够长停同槽位，不够长落目标组末尾' \
              '同 kind 等价目标与越界：to=index=len 规范化为末尾并判 noop，坏下标返回 null' \
              '请求体：同 kind 带 to index，切 kind 省略 to index，expectedVersion 与 opId 可选' \
              '首尾与锁定禁用：首项不可上移、末项不可下移、locked 扩展位恒禁用、单飞禁用' \
              '跨组拖动第一阶段 stub：dragPlan 跨组返回 null 不产生 move 请求，同组走 movePlan' \
              '附件按 id 对账：切 kind 改序后附件跟着项走，文本守卫防 id 复用串台' \
              '阴性控制_切kind回退追加末尾必红' '阴性控制_id命中不校验文本必红' \
              '阴性控制_旧帧不降级必红' '阴性控制_跨组拖动放开必红'; do
    grep -qF "$t125" "$QOT125" || missing="$missing QueueOpsTest 缺「$t125」用例"
  done
else
  missing="$missing 缺 QueueOpsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#125 queue-reorder-r1 Stage 3（Android）：QueueOps 纯函数（移动/切 kind 钳制 min(fromIndex,targetLen)/来源徽标/附件 id 对账+文本守卫/快照 version 合并/跨组拖动 stub/请求体省略 to.index）+ Api queueMove/queueGet/items/version/error.data + ViewModel 乐观+单飞 token+409 current/GET 回退+丢失面确认 prefs + Ui 分组/切换 chip/来源徽标/↑↓ ≥40dp/locked/旧帧降级/确认对话框 + i18n 键两表 + QueueOpsTest $n_qr125 条（含阴控）"
else
  fail "#125 queue-reorder-r1 Stage 3 缺:$missing"
fi

# ---------- #126 drawer-toolbar-parity-r1：抽屉工作区工具栏三键统一仅图标 + 短暂悬浮气泡 ----------
#   口径（PLAN drawer-toolbar-parity-r1；用户 2026-12-19 截图反馈）：排序键去掉常驻 sortMode.label，
#   排序/一键已读/刷新三键均仅图标（保留 contentDescription/semantics）；点击或切档弹与 web 同款
#   短暂悬浮气泡（DRAWER_HINT_MS = 1500L 自动消失；排序=当前档位 workspaceSortLabel，一键已读=
#   drawer.markAllRead.done，刷新=正在刷新…/已刷新，失败留给错误横幅不冒充成功）；复用 HintBubble，
#   不复用 uiNotice 常驻横幅。
#   阴性控制（实测见 plans/drawer-toolbar-parity-r1/evidence/）：a) 把 Text(sortMode.label) 塞回
#   ⇒ 本条第 1 项红；b) 删 HintBubble/drawerHint 计时 ⇒ 气泡项红；c) markAllSessionsRead 写回 uiNotice
#   ⇒ 反向项红；d) 三个 contentDescription 任一改坏 ⇒ 红。
missing=""
UI126="$UI_MAIN"
WS126="$REPO/app/src/main/java/dev/pi/hub/WorkspaceSort.kt"
VM126="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
SORT126=$(awk 'index($0,"// 排序三档"){b=1} b{print} b && index($0,"Icons.Outlined.Refresh"){exit}' "$UI126")
[ -n "$SORT126" ] || missing="$missing 抽不到抽屉工具栏区域（// 排序三档 → Icons.Outlined.Refresh）"
grep -qF 'Text(sortMode.label' <<< "$SORT126" && missing="$missing 排序键仍渲染常驻文字 Text(sortMode.label)"
grep -qF 'contentDescription = Strings.t("drawer.markAllRead")' <<< "$SORT126" || missing="$missing 一键已读缺 contentDescription"
grep -qF 'contentDescription = workspaceSortLabel(sortMode)' <<< "$SORT126" || missing="$missing 排序键缺 contentDescription=workspaceSortLabel(sortMode)"
grep -qF 'contentDescription = Strings.t("drawer.refresh")' <<< "$SORT126" || missing="$missing 刷新键缺 contentDescription"
grep -qF 'onClick = onCycleWorkspaceSort' <<< "$SORT126" || missing="$missing 排序键 onClick 被改"
grep -qF 'onRefreshDrawer()' <<< "$SORT126" || missing="$missing 刷新键没接 onRefreshDrawer()"
grep -qF 'enabled = !st.sessionsLoading' <<< "$SORT126" || missing="$missing 刷新键 loading 禁用被删"
grep -qF 'CircularProgressIndicator' <<< "$SORT126" || missing="$missing 刷新键 loading 转圈被删"
grep -qF 'showDrawerHint(Strings.t("drawer.markAllRead.done"))' <<< "$SORT126" || missing="$missing 一键已读没走短暂气泡（drawer.markAllRead.done）"
grep -qF 'showDrawerHint(drawerRefreshStartHint())' <<< "$SORT126" || missing="$missing 刷新点击没弹「正在刷新…」气泡"
grep -qF 'private fun HintBubble(text: String, modifier: Modifier = Modifier)' "$UI126" || missing="$missing 缺可复用 HintBubble"
grep -qF 'Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { HintBubble(text) }' "$UI126" || missing="$missing 模式键气泡未复用 HintBubble"
grep -qF 'const val DRAWER_HINT_MS = 1500L' "$WS126" || missing="$missing WorkspaceSort.kt 缺 DRAWER_HINT_MS = 1500L"
grep -qF 'delay(DRAWER_HINT_MS)' "$UI126" || missing="$missing 气泡没按 DRAWER_HINT_MS 自动消失"
grep -qF 'showDrawerHint(workspaceSortLabel(sortMode))' "$UI126" || missing="$missing 排序切档没弹当前档位气泡"
grep -qF 'drawerRefreshDoneHint(st.serverOk)' "$UI126" || missing="$missing 刷新结果没走 drawerRefreshDoneHint"
grep -qF 'drawerHint?.let { text ->' "$UI126" || missing="$missing 抽屉缺气泡悬浮叠层"
grep -qF 'Alignment.BottomCenter' "$UI126" || missing="$missing 气泡未底部居中"
grep -qF 'fun drawerRefreshStartHint(): String = Strings.t("drawer.refresh.doing")' "$WS126" || missing="$missing 缺 drawerRefreshStartHint()"
grep -qF 'fun drawerRefreshDoneHint(serverOk: Boolean): String? =' "$WS126" || missing="$missing 缺 drawerRefreshDoneHint()"
grep -qF 'if (serverOk) Strings.t("drawer.refresh.done") else null' "$WS126" || missing="$missing drawerRefreshDoneHint 失败分支需返回 null"
# 反向：一键已读不再写 uiNotice 常驻横幅（常驻行只属服务端/错误提示通道）
grep -qF 'uiNotice = Strings.t("drawer.markAllRead.done")' "$VM126" && missing="$missing markAllSessionsRead 仍写 uiNotice 常驻横幅（应由气泡提示）"
# i18n 两表齐全
for k126 in drawer.refresh.doing drawer.refresh.done; do
  grep -qF "\"$k126\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k126"
  grep -qF "\"$k126\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k126"
done
grep -qF '"drawer.refresh.doing" to "正在刷新…"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 正在刷新… 文案不符"
grep -qF '"drawer.refresh.done" to "已刷新"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 已刷新 文案不符"
grep -qF '"drawer.refresh.doing" to "Refreshing…"' "$STRINGS_EN_KT" || missing="$missing EN Refreshing… 文案不符"
grep -qF '"drawer.refresh.done" to "Refreshed"' "$STRINGS_EN_KT" || missing="$missing EN Refreshed 文案不符"
# 单测在册（时长/刷新文案/失败不冒充成功/排序档位/一键已读）
HINT_TEST126="$HUB_TESTS/DrawerToolbarHintTest.kt"
if [ -f "$HINT_TEST126" ]; then
  n_hint126=$(grep -c '@Test' "$HINT_TEST126")
  [ "${n_hint126:-0}" -ge 5 ] || missing="$missing DrawerToolbarHintTest @Test=$n_hint126<5"
  for t126 in 'hintDurationMatchesWebToast' 'refreshStartHintUsesI18nKey' 'refreshDoneHintOnlyOnSuccess' 'sortHintMatchesCurrentLabel' 'markAllReadHintUsesExistingDoneKey'; do
    grep -qF "$t126" "$HINT_TEST126" || missing="$missing DrawerToolbarHintTest 缺 $t126"
  done
else
  missing="$missing 缺 DrawerToolbarHintTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#126 drawer-toolbar-parity-r1：抽屉工作区工具栏三键仅图标（排序不再常驻 sortMode.label，contentDescription 全保留）+ 点击/切档短暂气泡（DRAWER_HINT_MS=1500L：排序=当前档位/一键已读=已全部标为已读/刷新=正在刷新…→已刷新，失败留给错误横幅）+ 复用 HintBubble + 一键已读不再写 uiNotice 常驻横幅 + i18n 双表 + DrawerToolbarHintTest $n_hint126 条"
else
  fail "#126 drawer-toolbar-parity-r1 缺:$missing"
fi


# ---------- #127 user-todo-20261220 N3：撤回/撤回编辑排队消息时已发图片随之消失（不残留/不复现） ----------
#   口径（LANE-c 父裁定分支 B + 根因 1/3；INTERACTION-SPEC X10）：
#   ① android `sentAttachments` 生命周期收口：`withSentAttachments` 空附件也删旧键（不再早退）；
#      `forgetSentAttachments` 在 queueRemove/queueEdit/queueEditAll/abort/editAndResend/enqueuePrompt 失败超时清对应正文键；
#      `persistSentAttachments` 空表也落盘（SessionCache.patchAttachments 删仅附件旧缓存）；
#   ② 撤回编辑/全部编辑/停止取回**不回填图片**（`restoredQueuedAttachments` 跳过 `isImage`，只回填文档）；
#   ③ 单测：UserEchoMergeTest/AttachmentInteractionTest N3 正控+阴控在册。
#   阴性控制（实测见 plans/user-todo-20261220/evidence/c-*）：a) rememberSentAttachments 恢复空附件早退 ⇒ UserEchoMergeTest N3 必红；
#   b) restoredQueuedAttachments 去掉 `if (att.isImage) continue` ⇒ AttachmentInteractionTest N3 + 本条必红；
#   c) 撤回路径去掉 forgetSentAttachments ⇒ 本条 + 源码锚点必红。
missing=""
VM127="$VM"
QO127="$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt"
API127="$API_KT"
ATT127="$HUB_TESTS/AttachmentInteractionTest.kt"
ECHO127="$HUB_TESTS/UserEchoMergeTest.kt"
CACHE127="$REPO/app/src/main/java/dev/pi/hub/SessionCache.kt"
REM127=$(vm_fn_body rememberSentAttachments)
[ -n "$REM127" ] || missing="$missing 抽不到 ViewModel.rememberSentAttachments"
grep -qF 'withSentAttachments(sentAttachments, body, emptyList())' <<< "$REM127" || missing="$missing rememberSentAttachments 空附件没删旧键"
grep -qF 'withSentAttachments(sentAttachments, body, meta)' <<< "$REM127" || missing="$missing rememberSentAttachments 没走 withSentAttachments"
grep -qF 'if (atts.isEmpty()) return emptyList()' <<< "$REM127" && missing="$missing rememberSentAttachments 仍早退（旧图残留）"
grep -qF 'internal fun withSentAttachments(' "$API127" || missing="$missing Api.kt 缺 withSentAttachments"
grep -qF 'internal fun forgetSentAttachmentsForTexts(' "$API127" || missing="$missing Api.kt 缺 forgetSentAttachmentsForTexts"
for fn127 in queueRemove queueEdit queueEditAll abort editAndResend enqueuePrompt; do
  b127=$(vm_fn_body "$fn127")
  [ -n "$b127" ] || missing="$missing 抽不到 ViewModel.$fn127"
  grep -qF 'forgetSentAttachments(id' <<< "$b127" || missing="$missing ViewModel.$fn127 没清已发附件索引"
done
PERSIST127=$(vm_fn_body persistSentAttachments)
grep -qF 'sentAttachments.isEmpty()' <<< "$PERSIST127" && missing="$missing persistSentAttachments 空表不落盘（缓存残留旧图）"
grep -qF 'if (id.isBlank() || !_state.value.cacheEnabled) return' <<< "$PERSIST127" || missing="$missing persistSentAttachments 守卫没放宽到空表"
grep -qF 'if (cached != null && cached.raw.isEmpty() && attachments.isEmpty())' "$CACHE127" || missing="$missing SessionCache.patchAttachments 没清理空的仅附件缓存"
REST127=$(awk '/fun restoredQueuedAttachments\(/{b=1} b{print} b && /^}$/{exit}' "$QO127")
grep -qF 'if (att.isImage) continue' <<< "$REST127" || missing="$missing restoredQueuedAttachments 没过滤图片（N3 分支 B）"
if [ -f "$ATT127" ]; then
  for t127 in 'N3 restoredQueuedAttachments 过滤已发图片（图片不回填输入区，文档仍回填）' \
               'N3 源码锚点：sentAttachments 生命周期收口 + 取回不回填图片'; do
    grep -qF "$t127" "$ATT127" || missing="$missing AttachmentInteractionTest 缺「$t127」用例"
  done
else
  missing="$missing 缺 AttachmentInteractionTest.kt"
fi
if [ -f "$ECHO127" ]; then
  for t127 in 'N3 空附件也要删旧键（rememberSentAttachments 不再早退保留旧图）' \
               'N3 撤回清键后同文本回显与历史不再贴回旧图' \
               'N3 清键只删对应正文键，别条消息索引不动'; do
    grep -qF "$t127" "$ECHO127" || missing="$missing UserEchoMergeTest 缺「$t127」用例"
  done
else
  missing="$missing 缺 UserEchoMergeTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#127 user-todo-20261220 N3：撤回/撤回编辑排队消息时已发图片随之消失（sentAttachments 空附件删旧键 + 撤回/编辑/全部编辑/停止/编辑重发/排队失败清正文键 + persist 空表落盘 + SessionCache 仅附件旧缓存清理；restoredQueuedAttachments 过滤 isImage 只回填文档；UserEchoMergeTest 3 条 + AttachmentInteractionTest 2 条 N3 用例在册）"
else
  fail "#127 user-todo-20261220 N3 已发图片残留缺:$missing"
fi

# ---------- #128 dual-client-align-r2 B-30（U6=A）：Markdown 代码块复制键 ----------
#   判据：Markdown.kt 的 CodeBlock 有复制键并调用 CodeBlockCopy.kt#codeBlockCopy（复制文本只含代码原文，
#   不含语言标签/围栏/行号）；提示时长走 CODE_COPY_HINT_MS=1500L；Markdown 属渲染层不得定义同名纯函数（A14）。
#   阴控：Markdown.kt 出现 fun codeBlockCopy( / 复制不走 codeBlockCopy( / 缺 CODE_COPY_HINT_MS ⇒ 本条必红。
missing=""
CODE_COPY_KT="$REPO/app/src/main/java/dev/pi/hub/CodeBlockCopy.kt"
[ -f "$CODE_COPY_KT" ] || missing="$missing 缺 CodeBlockCopy.kt"
grep -qF 'internal fun codeBlockCopy(' "$CODE_COPY_KT" || missing="$missing CodeBlockCopy.kt 缺 codeBlockCopy"
grep -qF 'internal const val CODE_COPY_HINT_MS = 1500L' "$CODE_COPY_KT" || missing="$missing 缺 CODE_COPY_HINT_MS=1500L"
CODE_BLOCK128=$(awk '/^private fun CodeBlock\(/{b=1} b{print} b && /^}$/{exit}' "$REPO/app/src/main/java/dev/pi/hub/Markdown.kt" 2>/dev/null)
[ -n "$CODE_BLOCK128" ] || missing="$missing 抽不到 Markdown.kt CodeBlock 函数体"
grep -qF 'codeBlockCopy(lang = block.lang, code = block.code)' <<< "$CODE_BLOCK128" ||
  missing="$missing CodeBlock 复制内容没走纯函数 codeBlockCopy"
grep -qF 'CODE_COPY_HINT_MS' <<< "$CODE_BLOCK128" || missing="$missing CodeBlock 没用 CODE_COPY_HINT_MS（1.5s 提示）"
grep -qF 'copyToClipboard(context, codeBlockCopy(' <<< "$CODE_BLOCK128" || missing="$missing CodeBlock 复制没写剪贴板"
grep -qF 'fun codeBlockCopy(' "$REPO/app/src/main/java/dev/pi/hub/Markdown.kt" &&
  missing="$missing Markdown.kt 渲染层定义了同名 codeBlockCopy（A14）"
grep -qF 'block.lang + block.code' <<< "$CODE_BLOCK128" && missing="$missing CodeBlock 复制直接拼了语言标签"
if [ -z "$missing" ]; then
  pass "#128 dual-client-align-r2 B-30：Markdown CodeBlock 复制键走 CodeBlockCopy.kt#codeBlockCopy（只复制代码原文）+ CODE_COPY_HINT_MS=1500L + 剪贴板提示；A14 渲染层不重定义"
else
  fail "#128 B-30 代码块复制缺:$missing"
fi

# ---------- #129 dual-client-align-r2 B-34（U7=A）：QuickKey 触控下限 ≥40dp ----------
#   判据：QuickKey 尺寸走常量 TouchTargets.kt#TOUCH_TARGET_MIN_DP（=40），不得回到 34dp 字面量。
#   阴控（实测见 plans/dual-client-align-r2/LANE-an2.md）：把 QuickKey 改回 .size(34.dp) ⇒ 本条必红。
missing=""
QUICKKEY129=$(awk '/^private fun QuickKey\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$QUICKKEY129" ] || missing="$missing 抽不到 Ui.kt QuickKey 函数体"
grep -qF 'TOUCH_TARGET_MIN_DP = 40' "$REPO/app/src/main/java/dev/pi/hub/TouchTargets.kt" || missing="$missing TouchTargets.kt 缺 TOUCH_TARGET_MIN_DP = 40"
QK_SIZE129=$(grep -m1 'size(' <<< "$QUICKKEY129")
grep -qF '.size(TOUCH_TARGET_MIN_DP.dp)' <<< "$QK_SIZE129" ||
  missing="$missing QuickKey 尺寸没走 TOUCH_TARGET_MIN_DP.dp（要求 ≥40dp）"
grep -Eq 'size\((3[0-9]|[0-2][0-9])\.dp\)' <<< "$QK_SIZE129" &&
  missing="$missing QuickKey 尺寸回退成小于 40dp 的固定字面量（34dp 必须红）"
if [ -z "$missing" ]; then
  pass "#129 dual-client-align-r2 B-34：QuickKey 触控下限 40dp（size(TOUCH_TARGET_MIN_DP.dp)+常量 40；34dp 等小尺寸字面量必红）"
else
  fail "#129 B-34 触控下限缺:$missing"
fi


# ---------- #130 user-todo-20261220-r2 N4（X49）：新建分组直接多选添加目录为分组工作区 ----------
#   口径（LANE-n4.md 统一口径 + PLAN §3 冻结键表）：
#   ① GroupDirPicker.kt 纯函数（仅目录/隐藏点目录/按名排序/跨目录累积/移除，无 Android 依赖）；
#   ② WorkspaceGroups.kt 新函数 createWorkspaceGroupWithPaths（空名忽略/归一去重/剥旧组）+ newGroupIdSince + localWorkspacesWithAdded；
#   ③ ViewModel.newWorkspaceGroupWithPaths：逐条 checkWorkspace（任一无效 ⇒ drawer.groupBadDir 不建组）+ 写 prefs.workspaceGroups
#      （saveWorkspaceGroups 单入口）+ 登记 prefs.workspaces + 清 prefs.hiddenWorkspaces 同路径，绝不走 .fork(；
#   ④ Ui.kt GroupManageDialog(createOnly)：内嵌 GroupDirPickerSection（vm.listPathDir/st.pathListing），勾选行 ≥40dp +
#      Role.Checkbox + 移除按钮 contentDescription，提交走 newWorkspaceGroupWithPaths 且成功后切到新组 tab（D-N4-1）；
#   ⑤ Strings 双表 12 键（PLAN §3 冻结键表 + cwdPicker.up/home，与 web 同键同值）；单测 WorkspaceGroupsTest + WorkspaceGroupPickerTest 在册。
#   阴控（实测见 plans/user-todo-20261220-r2/evidence/n4-android-negative-controls.log）：
#   a) createWorkspaceGroupWithPaths 忽灭 paths ⇒ WorkspaceGroupsTest 必红；b) 不剥旧组 ⇒ 必红；
#   c) ViewModel 删 checkWorkspace / 不写 prefs.workspaces / 走 .fork( ⇒ WorkspaceGroupPickerTest 必红；
#   d) Ui 提交只传最后一个目录 / 删多选区 / 去 Role.Checkbox / 不切新组 tab ⇒ WorkspaceGroupPickerTest 必红；
#   e) check-ui 静态：把 newWorkspaceGroupWithPaths 改成 newWorkspaceGroup 或删 GroupDirPickerSection ⇒ 本条必红。
missing=""
GDP_KT="$REPO/app/src/main/java/dev/pi/hub/GroupDirPicker.kt"
[ -f "$GDP_KT" ] || missing="$missing 缺 GroupDirPicker.kt"
if [ -f "$GDP_KT" ]; then
  for fn130 in 'data class PickerDirEntry(' 'fun pickerSubdirs(' 'fun pickerJoinDir(' 'fun togglePickedDir(' \
               'fun addPickedDir(' 'fun removePickedDir('; do
    grep -qF "$fn130" "$GDP_KT" || missing="$missing GroupDirPicker.kt 缺 $fn130"
  done
  for ext130 in 'import android' 'import androidx' 'org.json'; do
    grep -qF "$ext130" "$GDP_KT" && missing="$missing GroupDirPicker.kt 引入了非纯 JVM 依赖（$ext130）"
  done
fi
for fn130 in 'fun createWorkspaceGroupWithPaths(' 'fun newGroupIdSince(' 'fun localWorkspacesWithAdded(' 'fun cleanGroupPaths('; do
  grep -qF "$fn130" "$WG_KT" || missing="$missing WorkspaceGroups.kt 缺 $fn130"
done
grep -qF 'createWorkspaceGroupWithPaths(groups, name, emptyList())' "$WG_KT" || missing="$missing 旧 createWorkspaceGroup 未委托 createWorkspaceGroupWithPaths（旧签名兼容）"
VM130=$(vm_fn_body newWorkspaceGroupWithPaths)
[ -n "$VM130" ] || missing="$missing 抽不到 ViewModel.newWorkspaceGroupWithPaths"
grep -qF 'checkWorkspace(path)' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没逐条 checkWorkspace 校验"
grep -qF 'drawer.groupBadDir' <<< "$VM130" || missing="$missing 校验失败没提示 drawer.groupBadDir"
grep -qF 'saveWorkspaceGroups(next)' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没走 saveWorkspaceGroups 单入口"
grep -qF 'prefs.workspaces = savedLocal' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没登记 prefs.workspaces"
grep -qF 'localWorkspacesWithAdded(' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没走 localWorkspacesWithAdded 纯函数"
grep -qF 'prefs.hiddenWorkspaces' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没清 prefs.hiddenWorkspaces 同路径"
grep -qF 'newGroupIdSince(' <<< "$VM130" || missing="$missing newWorkspaceGroupWithPaths 没算新组 id"
grep -qF '.fork(' <<< "$VM130" && missing="$missing newWorkspaceGroupWithPaths 出现了 .fork(（N4 不新建会话）"
GM130=$(awk '/^private fun GroupManageDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$GM130" ] || missing="$missing 抽不到 Ui.kt GroupManageDialog 函数体"
grep -qF 'GroupDirPickerSection(' <<< "$GM130" || missing="$missing GroupManageDialog 缺 GroupDirPickerSection（多选目录选择器）"
grep -qF 'var pickedDirs by remember' <<< "$GM130" || missing="$missing GroupManageDialog 缺多选状态 pickedDirs"
grep -qF 'newWorkspaceGroupWithPaths(newName, submitPaths)' <<< "$GM130" || missing="$missing GroupManageDialog 提交没传全部已选目录"
grep -qE 'renameGroup\(|reorderGroup\(|removeGroup\(' <<< "$GM130" && missing="$missing GroupManageDialog 又含已有分组管理列表"
grep -qF 'onDismiss()' <<< "$GM130" || missing="$missing 新建分组成功后没关层"
grep -qF 'onCreated = { activeGroupTab = it }' "$UI_MAIN" || missing="$missing 新建分组后没切到新组 tab（D-N4-1）"
GP130=$(awk '/^private fun GroupDirPickerSection\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$GP130" ] || missing="$missing 抽不到 Ui.kt GroupDirPickerSection 函数体"
grep -qF 'drawer.groupCreateConfirm' <<< "$GM130" || missing="$missing GroupManageDialog 提交按钮缺 drawer.groupCreateConfirm"
for id130 in 'pickerSubdirs(' 'togglePickedDir(' 'addPickedDir(' 'removePickedDir(' 'vm.listPathDir(' 'Role.Checkbox' \
             'heightIn(min = 40.dp)' 't("drawer.groupPickRemove", "path" to path)' 'contentDescription = removeLabel' \
             'drawer.groupPickEmpty' 'drawer.groupPickLoadFailed' 'drawer.groupAddCurrentDir' 'cwdPicker.up' 'cwdPicker.home'; do
  grep -qF "$id130" <<< "$GP130" || missing="$missing GroupDirPickerSection 缺 $id130"
done
for key130 in drawer.groupPickTitle drawer.groupPickDirs drawer.groupPickConfirm drawer.groupAddCurrentDir \
              drawer.groupPickPicked drawer.groupPickRemove drawer.groupPickEmpty drawer.groupPickLoadFailed \
              drawer.groupBadDir drawer.groupPickMultiHint cwdPicker.up cwdPicker.home; do
  grep -qF "\"$key130\" to" "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 $key130"
  grep -qF "\"$key130\" to" "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 $key130"
done
grep -qF '"drawer.groupPickTitle" to "选择分组工作区目录"' "$STRINGS_ZH_KT" || missing="$missing zh-CN groupPickTitle 文案与 PLAN §3 冻结值不符"
grep -qF '"drawer.groupPickConfirm" to "添加所选目录（{n}）"' "$STRINGS_ZH_KT" || missing="$missing zh-CN groupPickConfirm 文案与 PLAN §3 冻结值不符"
grep -qF '"drawer.groupBadDir" to "不是有效目录：{path}"' "$STRINGS_ZH_KT" || missing="$missing zh-CN groupBadDir 文案与 PLAN §3 冻结值不符"
grep -qF '"drawer.groupPickTitle" to "Choose folders for the group"' "$STRINGS_EN_KT" || missing="$missing EN groupPickTitle 文案与 PLAN §3 冻结值不符"
grep -qF '"drawer.groupBadDir" to "Not a valid folder: {path}"' "$STRINGS_EN_KT" || missing="$missing EN groupBadDir 文案与 PLAN §3 冻结值不符"
PICK_TEST="$HUB_TESTS/WorkspaceGroupPickerTest.kt"
if [ -f "$PICK_TEST" ]; then
  n_pick130=$(grep -c '@Test' "$PICK_TEST")
  [ "${n_pick130:-0}" -ge 6 ] || missing="$missing WorkspaceGroupPickerTest @Test=$n_pick130<6"
  for t130 in 'pickerSubdirs 只留目录 隐藏点目录 按名排序' 'pickerJoinDir 根目录不产生双斜杠' \
              'togglePickedDir 跨目录累积 保选择顺序 归一后幂等' 'addPickedDir 与 removePickedDir' \
              'ViewModel newWorkspaceGroupWithPaths 校验目录 写分组与本地工作区 清 hidden' \
              'Ui GroupManageDialog 内嵌多选目录选择器且 40dp 与无障碍语义' 'Strings 冻结 N4 键表两端齐备'; do
    grep -qF "$t130" "$PICK_TEST" || missing="$missing WorkspaceGroupPickerTest 缺「$t130」用例"
  done
else
  missing="$missing 缺 WorkspaceGroupPickerTest.kt"
fi
for t130 in 'createWorkspaceGroupWithPaths 空名忽略且带路径建组' 'createWorkspaceGroupWithPaths 路径归一去重并从旧组剥除' \
            'localWorkspacesWithAdded 保序去重' '阴性控制 N4 坏实现必被上述判据抓红'; do
  grep -qF "$t130" "$WG_TEST" || missing="$missing WorkspaceGroupsTest 缺「$t130」用例"
done
if [ -z "$missing" ]; then
  pass "#130 user-todo-20261220-r2 N4（X49）：新建分组直接多选添加目录（GroupDirPicker.kt 纯函数 + createWorkspaceGroupWithPaths 剥旧组/登记 prefs.workspaces/清 hidden + ViewModel.checkWorkspace 校验 drawer.groupBadDir + createOnly 弹层多选目录 ≥40dp/Role.Checkbox/移除 aria + D-N4-1 切新组 tab + Strings 12 键双表 + WorkspaceGroupsTest/WorkspaceGroupPickerTest 在册）"
else
  fail "#130 user-todo-20261220-r2 N4 缺:$missing"
fi

# ---------- #131 user-todo-20261220-r2 N5（X50）：编辑/回滚文案同会话不分叉 + 用户长按菜单 copy/原地编辑 + ReplyQuickActions 规范 ----------
#   口径（LANE-n5.md 统一口径 ①②③ + PLAN §3 冻结文案）：
#   ① ui.rollbackNote / ui.editAndSendNewBranch（键名不改）zh/en 值按 PLAN §3 冻结，不得再出现「新分支 / new branch」；
#   ② ReplyQuickActions 共享 5 键同序（copy→speak→usage→fork→rewind）、icon 语义走 TurnActions.kt#turnActionIconKeys、
#      6 键都有 contentDescription，朗读态切 Stop 且 active=speaking；android 额外 forward(share) 是端适配（D-N5-1）；
#   ③ 用户长按菜单：copy 有文本必出（hasText = msg.text.isNotBlank()），rewind 与 editAndSend 都接原地编辑
#      （onStartEdit → startEditMessage → MessageEditBox），不得接 onFork；显式分叉仍走 forkFromMessage；
#   ④ EditResendPlan 锚点：editAndResend 调 /tree 非 fork（EditResendPlanTest 已覆盖，本条复核 test 在册）；
#   ⑤ 单测在册：ReplyActionsSpecTest（新）/ TurnActionsTest / MessageMenuTest / EditResendPlanTest / StringsTest。
#   阴控（实测见 plans/user-todo-20261220-r2/evidence/n5-android-negative-controls.log）：
#   a) ui.rollbackNote 改回旧「新分支」/ en 改回 starts a new branch ⇒ ReplyActionsSpecTest 必红 + 本条必红；
#   b) ReplyQuickActions 把 Share 挪回 copy 与 speak 之间 / 删 contentDescription / 朗读不切 Stop ⇒ ReplyActionsSpecTest 必红；
#   c) 用户菜单 onRewind 或 onEditResend 改接 onFork / 去掉 hasText 判据 ⇒ ReplyActionsSpecTest 必红 + 本条必红；
#   d) turnActionIconKeys 序错或少一项 ⇒ TurnActionsTest 必红；e) check-ui 静态：把 onRewind = onStartEdit 改 onFork ⇒ 本条必红。
missing=""
# ① 文案冻结值
grep -qF '"ui.rollbackNote" to "改成你编辑后的版本，在同一会话内回滚到这条消息之前重新回答（旧分支保留，不新建会话）。"' "$STRINGS_ZH_KT" ||
  missing="$missing zh-CN ui.rollbackNote 文案与 PLAN §3 冻结值不符"
grep -qF '"ui.editAndSendNewBranch" to "编辑并发送 · 同会话回滚（旧分支保留）"' "$STRINGS_ZH_KT" ||
  missing="$missing zh-CN ui.editAndSendNewBranch 文案与 PLAN §3 冻结值不符"
grep -qF '"ui.rollbackNote" to "Uses your edited version and rewinds to before this message in the same session to answer again (the old branch is kept; no new session)."' "$STRINGS_EN_KT" ||
  missing="$missing EN ui.rollbackNote 文案与 PLAN §3 冻结值不符"
grep -qF '"ui.editAndSendNewBranch" to "Edit and send · rewinds in the same session (old branch kept)"' "$STRINGS_EN_KT" ||
  missing="$missing EN ui.editAndSendNewBranch 文案与 PLAN §3 冻结值不符"
# 这两键 zh/en 不得再出现「新分支 / new branch」（只扫这两行，不误伤 ui.forkAsBranch「复制为新分支」）
grep -E '"ui\.(rollbackNote|editAndSendNewBranch)" to' "$STRINGS_ZH_KT" | grep -qF '新分支' &&
  missing="$missing zh-CN 编辑/回滚文案仍含「新分支」"
grep -E '"ui\.(rollbackNote|editAndSendNewBranch)" to' "$STRINGS_EN_KT" | grep -Eqi 'new branch' &&
  missing="$missing EN 编辑/回滚文案仍含 new branch"
# 显式分叉文案保留（不得误伤 fork 键）
grep -qF '"ui.forkAsBranch" to "复制为新分支"' "$STRINGS_ZH_KT" || missing="$missing zh-CN ui.forkAsBranch 显式分叉文案被误改"
grep -qF '"ui.forkSession" to "分叉会话"' "$STRINGS_ZH_KT" || missing="$missing zh-CN ui.forkSession 被误改"
# ② ReplyQuickActions 规范
RQA131=$(awk '/^private fun ReplyQuickActions\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$RQA131" ] || missing="$missing 抽不到 Ui.kt ReplyQuickActions 函数体"
for desc131 in 'common.copy' 'ui.readAloud' 'ui.stopReading' 'usage.title' 'ui.forkSession' 'ui.rollbackEdit' 'ui.forward'; do
  grep -qF "\"$desc131\"" <<< "$RQA131" || missing="$missing ReplyQuickActions 缺 contentDescription 键 $desc131"
done
for icon131 in 'Icons.Outlined.ContentCopy' 'Icons.Outlined.VolumeUp' 'Icons.Outlined.Stop' 'Icons.Outlined.QueryStats' \
                'Icons.Outlined.CallSplit' 'Icons.Outlined.Edit' 'Icons.Outlined.Share'; do
  grep -qF "$icon131" <<< "$RQA131" || missing="$missing ReplyQuickActions 缺 icon $icon131"
done
grep -qF 'active = speaking' <<< "$RQA131" || missing="$missing ReplyQuickActions 朗读态缺 active = speaking"
# 共享 5 键同序：ContentCopy < VolumeUp < QueryStats < CallSplit < Edit；forward(Share) 排在其后（不夹在中间）
RQA131_POS_COPY=$(awk '/Icons\.Outlined\.ContentCopy/{print NR; exit}' <<< "$RQA131")
RQA131_POS_VOL=$(awk '/Icons\.Outlined\.VolumeUp/{print NR; exit}' <<< "$RQA131")
RQA131_POS_USG=$(awk '/Icons\.Outlined\.QueryStats/{print NR; exit}' <<< "$RQA131")
RQA131_POS_FORK=$(awk '/Icons\.Outlined\.CallSplit/{print NR; exit}' <<< "$RQA131")
RQA131_POS_EDIT=$(awk '/Icons\.Outlined\.Edit/{print NR; exit}' <<< "$RQA131")
RQA131_POS_SHARE=$(awk '/Icons\.Outlined\.Share/{print NR; exit}' <<< "$RQA131")
if [ -z "$RQA131_POS_COPY" ] || [ -z "$RQA131_POS_VOL" ] || [ -z "$RQA131_POS_USG" ] || [ -z "$RQA131_POS_FORK" ] || [ -z "$RQA131_POS_EDIT" ]; then
  missing="$missing ReplyQuickActions 共享 5 键 icon 顺序无法定位"
else
  { [ "$RQA131_POS_COPY" -lt "$RQA131_POS_VOL" ] && [ "$RQA131_POS_VOL" -lt "$RQA131_POS_USG" ] &&
    [ "$RQA131_POS_USG" -lt "$RQA131_POS_FORK" ] && [ "$RQA131_POS_FORK" -lt "$RQA131_POS_EDIT" ]; } ||
    missing="$missing ReplyQuickActions 共享 5 键 icon 顺序不符（copy→speak→usage→fork→rewind）"
fi
if [ -n "$RQA131_POS_SHARE" ] && [ -n "$RQA131_POS_EDIT" ] && [ "$RQA131_POS_SHARE" -lt "$RQA131_POS_EDIT" ]; then
  missing="$missing ReplyQuickActions forward(Share) 夹在共享 5 键中间（端适配键应排在共享键之后）"
fi
# 共享 icon 表纯函数
grep -qF 'internal fun turnActionIconKeys()' "$TURN_UI" || missing="$missing TurnActions.kt 缺 turnActionIconKeys"
grep -qF 'internal const val TURN_ACTION_ICON_KEYS: String =' "$TURN_UI" || missing="$missing TurnActions.kt 缺 TURN_ACTION_ICON_KEYS"
grep -qF '"copy=content-copy,speak=volume-up,usage=query-stats,fork=call-split,rewind=edit"' "$TURN_UI" ||
  missing="$missing TurnActions.kt icon 表值与网页 TURN_ACTION_ICONS 不一致"
# ③ 用户长按菜单：copy 有文本必出 + 编辑/回滚接原地编辑（非 fork）
USER131_START=$(awk '/role = "user",/{print NR; exit}' "$UI_MAIN")
[ -n "$USER131_START" ] || missing="$missing Ui.kt 找不到 user 菜单 role = \"user\""
USER131=$(awk -v s="$USER131_START" 'NR>=s && NR<=s+45' "$UI_MAIN" 2>/dev/null)
[ -n "$USER131" ] || missing="$missing 抽不到 Ui.kt user 菜单块"
grep -qF 'hasText = msg.text.isNotBlank(),' <<< "$USER131" || missing="$missing user 菜单 copy 未按文本判据（hasText=msg.text.isNotBlank()）"
grep -qF 'canEditResend = msg.entryId != null,' <<< "$USER131" || missing="$missing user 菜单 editAndSend 未按 entryId 判据"
grep -qF 'onRewind = onStartEdit,' <<< "$USER131" || missing="$missing user 菜单 rewind 未接原地编辑 onStartEdit"
grep -qF 'onEditResend = if (msg.entryId != null) onStartEdit else null,' <<< "$USER131" || missing="$missing user 菜单 editAndSend 未接原地编辑 onStartEdit"
grep -qF 'onRewind = onFork' <<< "$USER131" && missing="$missing user 菜单 rewind 接了 fork"
grep -qF 'onEditResend = if (msg.entryId != null) onFork' <<< "$USER131" && missing="$missing user 菜单 editAndSend 接了 fork"
grep -qF 'onFork = { vm.forkFromMessage(item.msg) }' "$UI_MAIN" || missing="$missing 显式分叉 forkFromMessage 接线不在（onFork）"
grep -qF 'onStartEdit = { vm.startEditMessage(item.msg) }' "$UI_MAIN" || missing="$missing onStartEdit 未接 vm.startEditMessage"
grep -qF 'MessageEditBox(' "$UI_MAIN" || missing="$missing Ui.kt 缺 MessageEditBox（原地编辑）"
# ④ EditResendPlan 锚点（行为已由 EditResendPlanTest 钉住，这里复核纯函数与单测在册）
grep -qF 'internal fun editRewindCommand(' "$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt" || missing="$missing ViewModel.kt 缺 editRewindCommand"
ED_131="$REPO/app/src/test/java/dev/pi/hub/EditResendPlanTest.kt"
if [ -f "$ED_131" ]; then
  grep -qF '源码锚点：editAndResend 调 command tree 而非 fork，且不切会话' "$ED_131" || missing="$missing EditResendPlanTest 缺 tree/fork 源码锚点用例"
  grep -qF '源码锚点：显式分叉仍走 fork（forkFromMessage 与 forkSession 不变）' "$ED_131" || missing="$missing EditResendPlanTest 缺显式分叉用例"
else
  missing="$missing 缺 EditResendPlanTest.kt"
fi
# ⑤ 单测在册
RAS_131="$HUB_TESTS/ReplyActionsSpecTest.kt"
if [ -f "$RAS_131" ]; then
  n_ras131=$(grep -c '@Test' "$RAS_131")
  [ "${n_ras131:-0}" -ge 7 ] || missing="$missing ReplyActionsSpecTest @Test=$n_ras131<7"
  for t131 in 'N5 编辑与回滚文案同会话保留旧分支且不含新分支' 'N5 阴控 文案退回旧新分支措辞必红' \
              'N5 ReplyQuickActions 共享 5 键同序同 icon 且都有 contentDescription' \
              'N5 阴控 ReplyQuickActions 序错或删 contentDescription 必红' \
              'N5 用户长按菜单 copy 有文本必出 编辑与回滚均接原地编辑而非 fork' \
              'N5 阴控 用户菜单 rewind 或 editAndSend 改接 fork 必红'; do
    grep -qF "$t131" "$RAS_131" || missing="$missing ReplyActionsSpecTest 缺「$t131」用例"
  done
else
  missing="$missing 缺 ReplyActionsSpecTest.kt"
fi
if [ -f "$TURN_TEST" ] && grep -qF 'N5 turnActionIconKeys 与网页 TURN_ACTION_ICONS 同序同值' "$TURN_TEST"; then
  :
else
  missing="$missing TurnActionsTest 缺 N5 icon 表用例"
fi
if [ -f "$HUB_TESTS/MessageMenuTest.kt" ] && grep -qF 'N5 user 菜单有文本必有 copy 且 rewind 与 editAndSend 同义并存' "$HUB_TESTS/MessageMenuTest.kt"; then
  :
else
  missing="$missing MessageMenuTest 缺 N5 user 菜单用例"
fi
[ -f "$HUB_TESTS/StringsTest.kt" ] || missing="$missing 缺 StringsTest.kt"
if [ -z "$missing" ]; then
  pass "#131 user-todo-20261220-r2 N5（X50）：编辑/回滚文案改同会话回滚（旧分支保留，无新分支）+ ReplyQuickActions 共享 5 键同序同 icon/contentDescription（forward 端适配排后）+ TurnActions.turnActionIconKeys + 用户长按菜单 copy/原地编辑接线（非 fork）+ ReplyActionsSpecTest/TurnActionsTest/MessageMenuTest/EditResendPlanTest 在册"
else
  fail "#131 user-todo-20261220-r2 N5 缺:$missing"
fi

# ---------- #132 rewind-any-point-r1（N6）：android 端任意点位回退（纯函数 + ViewModel + 选择器 + 入口 + i18n 键表） ----------
#   口径（plans/rewind-any-point-r1/PLAN.md §1 S3 + LANE-android-rewind-any.md）：
#   ① 新纯文件 RewindPoints.kt（无 Android / 无 org.json）：parseRewindEntries / rewindPointsFromEntries /
#      rewindConfirmPlan / rewindCommandText / RewindPoint / RewindEntry / RewindPickerState；
#   ② ViewModel.kt：rewindToEntry 走 runNativeCommand + rewindCommandText（同会话 /tree <entryId>）→
#      historyPage(id, limit = 0) → applyHistory + saveCache；**不** fork / 不 openSession / 不 send；
#      流式/缺 entry 由 rewindConfirmPlan 拦；picker 状态 openRewindPicker/closeRewindPicker/
#      toggleRewindIncludeBranches/confirmRewindEntry/startRewindHere/requestRewindConfirm；
#   ③ Ui.kt：RewindPickerDialog（≥40dp / semantics contentDescription / 旧分支开关 / warning 文案 / 当前 leaf）
#      + RewindConfirmDialog（confirmBody/confirmWarnBody）+ 安装接线 + 会话菜单 openRewindPicker +
#      长按菜单 onRewindHere（不改 B-27 项表：跨端夹具冻结，spec lane 改表才动）；
#   ④ Strings 双表含 PLAN §3 全部 rewind.* 键；RewindPointsTest（正控 + 阴控）在册。
#
#   阴控（实测见 evidence/android-negative-controls.log）：
#   a) 把 rewindToEntry 的命令改成 forkSession/openSession（或 `send(`）⇒ 本条 + 源码锚点必红；
#   b) RewindPoints.kt 把 user 落点改成 entry.id / 漏 toolResult/system/aborted / warning 恒无 / 旧支过滤失效
#      ⇒ RewindPointsTest 必红（实测注入失败）；
#   c) RewindPickerDialog 去掉 ≥40dp 或 semantics contentDescription / 去掉旧分支开关 ⇒ 本条必红。
missing=""
RW_PURE="$REPO/app/src/main/java/dev/pi/hub/RewindPoints.kt"
RW_TEST132="$HUB_TESTS/RewindPointsTest.kt"
[ -f "$RW_PURE" ] || missing="$missing 缺 RewindPoints.kt"
for need in 'internal fun parseRewindEntries(' 'internal fun rewindPointsFromEntries(' \
            'internal fun rewindConfirmPlan(' 'internal fun rewindCommandText(' \
            'data class RewindPoint(' 'data class RewindEntry(' \
            'data class RewindPickerState(' 'data class RewindConfirmState('; do
  grep -qF "$need" "$RW_PURE" 2>/dev/null || missing="$missing RewindPoints.kt 缺 $need"
done
# 纯 Kotlin：不得有 Android/org.json 依赖（JVM 单测直接跑）
grep -qE '^import (android|androidx|org\.json)' "$RW_PURE" && missing="$missing RewindPoints.kt 引了 Android/org.json 依赖（必须纯 Kotlin）"
grep -qF 'activeRewritePath' "$RW_PURE" && missing="$missing RewindPoints.kt 遗留拼写错误 activeRewritePath"
# ② ViewModel 源码锚点（逐函数体 awk，不许可全文件 grep）
RW_TREE=$(awk '/^    fun rewindToEntry\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$RW_TREE" ] || missing="$missing 抽不到 VM.rewindToEntry 函数体"
grep -qF 'runNativeCommand(id, rewindCommandText(target))' <<< "$RW_TREE" ||
  missing="$missing rewindToEntry 没走 runNativeCommand + rewindCommandText（同会话 /tree <entryId>）"
grep -qF 'historyPage(id, limit = 0)' <<< "$RW_TREE" || missing="$missing rewindToEntry 没重载 history（/history?limit=0）"
grep -qF 'applyHistory(' <<< "$RW_TREE" || missing="$missing rewindToEntry 没 applyHistory"
grep -qF 'saveCache(' <<< "$RW_TREE" || missing="$missing rewindToEntry 没 saveCache"
for bad in '.fork(' 'openSession(' 'forkSession(' 'send(' 'editAndResend('; do
  grep -qF "$bad" <<< "$RW_TREE" && missing="$missing rewindToEntry 出现 $bad（回退只许 /tree，不 fork/不切会话/不自动 send）"
done
grep -qF 'rewindConfirmPlan(' <<< "$RW_TREE" || missing="$missing rewindToEntry 没过 rewindConfirmPlan（流式中/缺 entry 拦不住）"
for fn in 'fun openRewindPicker(' 'fun toggleRewindIncludeBranches(' 'fun closeRewindPicker(' \
          'fun confirmRewindEntry(' 'fun startRewindHere(' 'fun requestRewindConfirm('; do
  grep -qF "$fn" "$VM" || missing="$missing ViewModel.kt 缺 $fn"
done
grep -qF 'val rewindPicker: RewindPickerState? = null' "$VM" || missing="$missing UiState 缺 rewindPicker"
grep -qF 'val rewindConfirm: RewindConfirmState? = null' "$VM" || missing="$missing UiState 缺 rewindConfirm"
grep -qF 'ensureApi().entries(sid)' "$VM" || missing="$missing openRewindPicker 没拉 Api.entries"
# ③ Ui.kt 选择器 + 安装 + 入口
RW_DLG=$(awk '/^private fun RewindPickerDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
RW_ROW=$(awk '/^private fun RewindPointRow\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
RW_CFM=$(awk '/^private fun RewindConfirmDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$RW_DLG" ] || missing="$missing 抽不到 Ui.RewindPickerDialog 函数体"
[ -n "$RW_ROW" ] || missing="$missing 抽不到 Ui.RewindPointRow 函数体"
[ -n "$RW_CFM" ] || missing="$missing 抽不到 Ui.RewindConfirmDialog 函数体"
for k in 'rewind.pickerTitle' 'rewind.pickerSubtitle' 'rewind.pickerAria' 'rewind.pickerIncludeBranches' \
         'rewind.pickerInactive' 'rewind.pickerEmpty'; do
  grep -qF "\"$k\"" <<< "$RW_DLG" || missing="$missing RewindPickerDialog 缺 $k"
done
for k in 'rewind.confirmTitle' 'rewind.confirmBody' 'rewind.confirmWarnBody' 'rewind.confirmOk' 'rewind.confirmCancel'; do
  grep -qF "\"$k\"" <<< "$RW_CFM" || missing="$missing RewindConfirmDialog 缺 $k"
done
grep -qF 'rewindPointsFromEntries(' <<< "$RW_DLG" || missing="$missing RewindPickerDialog 没用纯函数 rewindPointsFromEntries（死函数）"
grep -qF 'LazyColumn(' <<< "$RW_DLG" || missing="$missing RewindPickerDialog 没有列表"
grep -qF 'rewind.pickerWarnDangling' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺 dangling warning 文案"
grep -qF 'rewind.pickerCurrentLeaf' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺当前 leaf 标注"
grep -qF 'rewind.pickerLandingBefore' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺 before landing 文案"
grep -qF 'rewind.pickerLandingAt' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺 at landing 文案"
grep -qF 'TOUCH_TARGET_MIN_DP.dp' <<< "$RW_ROW" || missing="$missing RewindPointRow 触控下限没走 TOUCH_TARGET_MIN_DP（≥40dp）"
grep -qF 'semantics { contentDescription = desc }' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺无障碍 contentDescription"
grep -qF 'Role.Button' <<< "$RW_ROW" || missing="$missing RewindPointRow 缺 Role.Button 语义"
grep -qF 'TOUCH_TARGET_MIN_DP.dp' <<< "$RW_DLG" || missing="$missing RewindPickerDialog 旧分支开关触控下限没走 TOUCH_TARGET_MIN_DP"
# 安装与入口：选择器挂在 MainScreen（st.rewindPicker?.let）+ 会话菜单 openRewindPicker + 长按 rewindHere
[ "$(grep -cF 'RewindPickerDialog(' "$UI_MAIN")" -ge 2 ] || missing="$missing Ui.kt 没安装 RewindPickerDialog（只有定义=死代码）"
[ "$(grep -cF 'RewindConfirmDialog(' "$UI_MAIN")" -ge 2 ] || missing="$missing Ui.kt 没安装 RewindConfirmDialog"
grep -qF 'st.rewindPicker?.let' "$UI_MAIN" || missing="$missing MainScreen 没监听 st.rewindPicker"
grep -qF 'st.rewindConfirm?.let' "$UI_MAIN" || missing="$missing MainScreen 没监听 st.rewindConfirm"
grep -qF 'vm.openRewindPicker(id)' "$UI_MAIN" || missing="$missing 会话内菜单没接 vm.openRewindPicker(id)"
grep -qF 'SheetAction(t("rewind.menuOpenPicker"))' "$UI_MAIN" || missing="$missing 会话内菜单缺 rewind.menuOpenPicker 项"
grep -qF 'onPick = { point -> vm.requestRewindConfirm(point.entryId, point.warning) }' "$UI_MAIN" ||
  missing="$missing RewindPickerDialog 点选没走 vm.requestRewindConfirm(entryId, warning)"
grep -qF 'onConfirm = { vm.confirmRewindEntry(confirm.entryId) }' "$UI_MAIN" ||
  missing="$missing RewindConfirmDialog 确认没走 vm.confirmRewindEntry"
grep -qF 'onRewindHere = onRewindHere,' "$UI_MAIN" || missing="$missing messageSheetActions 没接 onRewindHere（长按直达）"
grep -qF 'vm.startRewindHere(item.msg)' "$UI_MAIN" || missing="$missing 消息列表没接 vm.startRewindHere(item.msg)"
grep -qF 't("rewind.menuHere")' "$UI_MAIN" || missing="$missing 长按菜单缺 rewind.menuHere 项"
# 旧语义保持：现有 rewind（落本轮 user）与编辑/分叉入口不得被本案改掉
grep -qF 'onRewind = onStartEdit,' "$UI_MAIN" || missing="$missing 用户菜单旧 rewind 接法变了"
grep -qF 'vm.forkFromMessage(item.msg)' "$UI_MAIN" || missing="$missing 显式分叉 forkFromMessage 接线不见了"
# B-27 项表未改（跨端夹具冻结；改表须 spec lane 同轮）：项表里不得突然多出 rewindHere
if grep -qF '"rewindHere"' "$REPO/app/src/main/java/dev/pi/hub/MessageMenu.kt"; then
  missing="$missing MessageMenu.kt 改了 B-27 项表（跨端夹具冻结；请走 spec lane 同轮）"
fi
# ④ Strings 双表：PLAN §3 全部 35 键
n_rw_keys=0
for k in rewind.pickerTitle rewind.pickerOpen rewind.pickerAria rewind.pickerSubtitle \
         rewind.pickerLoading rewind.pickerEmpty rewind.pickerInactive rewind.pickerError \
         rewind.pickerIncludeBranches rewind.pickerCurrentLeaf rewind.pickerGroupTurn \
         rewind.pickerKindUser rewind.pickerKindSystem rewind.pickerKindAssistant \
         rewind.pickerKindInterrupted rewind.pickerKindToolResult rewind.pickerKindToolCall \
         rewind.pickerKindCustom rewind.pickerLandingBefore rewind.pickerLandingAt \
         rewind.pickerWarnDangling rewind.pickerWarnUnsafe rewind.confirmTitle rewind.confirmBody \
         rewind.confirmWarnBody rewind.confirmOk rewind.confirmCancel rewind.confirmBusy \
         rewind.confirmReadOnly rewind.confirmNoEntry rewind.done rewind.failed \
         rewind.menuHere rewind.menuOpenPicker rewind.menuEditBefore; do
  n_rw_keys=$((n_rw_keys + 1))
  grep -qF "\"$k\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k"
  grep -qF "\"$k\" to " "$STRINGS_EN_KT" || missing="$missing en 缺键 $k"
done
# ⑤ 单测在册
if [ -f "$RW_TEST132" ]; then
  n_rw_tests=$(grep -c '@Test' "$RW_TEST132")
  [ "${n_rw_tests:-0}" -ge 12 ] || missing="$missing RewindPointsTest @Test=$n_rw_tests<12"
  for t in '活动路径顺序 root 到 leaf 且分类正确' '阴控 user 和 system 的落点用 entry id 是坏的' \
           '阴控 漏 toolResult system 或 aborted 任何一种都必红' \
           '记账条目默认不列且 settings 仅 includeAll 列 system 归 systemEntry custom_message 列为 customMessage' \
           '阴控 漏新类型或 systemEntry 被丢弃都必红' '阴控 all 默认泄漏 settings 或 usage 泄漏都必红' \
           '默认只列活动路径 includeOffPath 打开后旧分支按 append 序追加' 'warning：悬空 toolCall 的 assistant' \
           '阴控 warning 恒无或恒有都必红' '环与未知 leaf 不无限循环不崩' 'rewindConfirmPlan 全部状态' \
           'PLAN §3 冻结 rewind 键 zh-CN 与 en 双表齐全且占位符一致'; do
    grep -qF "$t" "$RW_TEST132" || missing="$missing RewindPointsTest 缺「$t」用例"
  done
else
  missing="$missing 缺 RewindPointsTest.kt"
fi
[ -f "$HUB_TESTS/MessageMenuTest.kt" ] || missing="$missing 缺 MessageMenuTest.kt"
[ -f "$HUB_TESTS/EditResendPlanTest.kt" ] || missing="$missing 缺 EditResendPlanTest.kt"
if [ -z "$missing" ]; then
  pass "#132 rewind-any-point-r1 N6 android：RewindPoints.kt 纯逻辑（分类/landing/warning/过滤/坏形安全/confirmPlan/command）+ VM rewindToEntry 同会话 /tree（不 fork/不换会话/不自动 send，流式拦）+ RewindPickerDialog/RewindConfirmDialog（≥40dp/semantics/旧支开关/当前 leaf/warning）+ 会话菜单 openRewindPicker 与长按 rewindHere（不改 B-27 表）+ PLAN §3 35 键双表 + RewindPointsTest $n_rw_tests 条（正控+阴控）"
else
  fail "#132 rewind-any-point-r1 N6 android 缺:$missing"
fi

# ---------- #133 user-todo-20261221-r3 需求 5：长内容弹层正文统一可滚动（UsageDialog 截断修复） ----------
#   口径（PLAN §1 android-usage-scroll + D4 + docs/UI-CONVENTIONS.md §6）：
#   ① DialogScroll.kt：ScrollableDialogBody（fillMaxWidth + heightIn(max=cap) + verticalScroll(rememberScrollState())，
#      禁 fillMaxHeight；AlertDialog text 槽位自带 weight(1f, fill=false) 保证按钮不被顶出）+ 纯函数
#      dialogBodyMaxHeightDp（屏高 60% 夹 [160,460]）；
#   ② UsageDialog 改走统一容器（根因：旧正文 Column 无 verticalScroll，超屏被裁剪且滑不动）；
#   ③ 同类长内容弹层一并收口：首运引导 / 服务器状态 / 分享预览 / 插件面板 / 移动分组 / 分组管理（Ui.kt）
#      + 重启控制台 / 推荐说明（Settings.kt）+ 下载面板（FileBrowser.kt）；VersionNoticeDialog 既有
#      heightIn(max=420.dp)+verticalScroll 等价保留（#102 继续钉住）；
#   ④ docs/UI-CONVENTIONS.md §6 条款 + DialogScrollTest 在册（正控 + 阴控）。
DLG_SCROLL133="$REPO/app/src/main/java/dev/pi/hub/DialogScroll.kt"
DLG_CONV133="$REPO/docs/UI-CONVENTIONS.md"
DLG_TEST133="$HUB_TESTS/DialogScrollTest.kt"
missing=""
[ -f "$DLG_SCROLL133" ] || missing="$missing 缺 DialogScroll.kt"
if [ -f "$DLG_SCROLL133" ]; then
  for need in 'const val DIALOG_BODY_MAX_HEIGHT_DP' 'const val DIALOG_BODY_MIN_HEIGHT_DP' \
              'fun dialogBodyMaxHeightDp(' 'fun ScrollableDialogBody('; do
    grep -qF "$need" "$DLG_SCROLL133" || missing="$missing DialogScroll.kt 缺 $need"
  done
  grep -qF '.fillMaxWidth()' "$DLG_SCROLL133" || missing="$missing DialogScroll 正文没有 fillMaxWidth"
  grep -qF '.heightIn(max = cap)' "$DLG_SCROLL133" || missing="$missing DialogScroll 正文没有高度封顶"
  grep -qF '.verticalScroll(rememberScrollState())' "$DLG_SCROLL133" || missing="$missing DialogScroll 正文没有纵向滚动"
  grep -vE '^[[:space:]]*(//|\*|/\*)' "$DLG_SCROLL133" | grep -qF 'fillMaxHeight' && missing="$missing DialogScroll 出现 fillMaxHeight（会把按钮区顶出）"
fi
# UsageDialog：函数体内必须走统一容器（旧坏形状：无滚动 Column）
USAGE133=$(awk '/^private fun UsageDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$USAGE133" ] || missing="$missing 抽不到 Ui.UsageDialog 函数体"
grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$USAGE133" || missing="$missing UsageDialog 正文没有走 ScrollableDialogBody（超出被截断无法滚动）"
grep -qF 'Column(Modifier.fillMaxWidth(), verticalArrangement' <<< "$USAGE133" && missing="$missing UsageDialog 又写回无滚动 Column 正文"
# 其它长内容弹层：统一容器或既有显式等价（verticalScroll）
for fn133 in 'FirstRunGuideDialog' 'VersionNoticeDialog' 'SharePreviewDialog' 'ComposerPluginSheet' 'MoveGroupDialog' 'GroupManageDialog'; do
  body133=$(awk -v name="private fun ${fn133}(" 'index($0, name) > 0 {b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
  [ -n "$body133" ] || missing="$missing 抽不到 Ui.$fn133"
  if ! grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$body133" && ! grep -qF 'verticalScroll(rememberScrollState())' <<< "$body133"; then
    missing="$missing Ui.$fn133 正文不可滚动"
  fi
done
STATUS133=$(awk '/if \(showServerStatus\) \{/{b=1} b{print} b && /^    }$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$STATUS133" ] || missing="$missing 抽不到服务器状态弹层块"
grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$STATUS133" || missing="$missing 服务器状态弹层正文没有走 ScrollableDialogBody"
# Settings.kt：重启控制台 + 推荐说明弹层
RST133=$(awk '/private fun RestartConsoleDialog\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT" 2>/dev/null)
[ -n "$RST133" ] || missing="$missing 抽不到 Settings.RestartConsoleDialog 函数体"
grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$RST133" || missing="$missing RestartConsoleDialog 正文没有走 ScrollableDialogBody"
HOW133=$(awk '/if \(showWhy\) \{/{b=1} b{print} b && /^    }$/{exit}' "$SETTINGS_KT" 2>/dev/null)
[ -n "$HOW133" ] || missing="$missing 抽不到推荐说明弹层块"
grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$HOW133" || missing="$missing 推荐说明弹层正文没有走 ScrollableDialogBody"
# FileBrowser.kt：下载面板
FD133=$(awk '/^internal fun FileDownloadSheet\(/{b=1} b{print} b && /^}$/{exit}' "$REPO/app/src/main/java/dev/pi/hub/FileBrowser.kt" 2>/dev/null)
[ -n "$FD133" ] || missing="$missing 抽不到 FileBrowser.FileDownloadSheet 函数体"
grep -qE 'ScrollableDialogBody[[:space:]]*[({]' <<< "$FD133" || missing="$missing FileDownloadSheet 正文没有走 ScrollableDialogBody"
# 规范文档 §6
if [ -f "$DLG_CONV133" ]; then
  grep -qF '## 6.' "$DLG_CONV133" || missing="$missing UI-CONVENTIONS 缺 §6 可滚动弹层条款"
  for kw133 in 'ScrollableDialogBody' 'verticalScroll' 'weight(1f, fill = false)' '标题固定'; do
    grep -qF "$kw133" "$DLG_CONV133" || missing="$missing UI-CONVENTIONS §6 缺关键词 $kw133"
  done
else
  missing="$missing 缺 docs/UI-CONVENTIONS.md"
fi
# 单测在册（正控 + 阴控）
n_dlg133=0
if [ -f "$DLG_TEST133" ]; then
  n_dlg133=$(grep -c '@Test' "$DLG_TEST133")
  [ "${n_dlg133:-0}" -ge 7 ] || missing="$missing DialogScrollTest @Test=$n_dlg133<7"
  for t133 in 'dialogBodyMaxHeightDp 屏高百分比并夹在上下限' \
              'dialogBodyMaxHeightDp 极小或坏输入回落下限' \
              '源码锚点：ScrollableDialogBody 限高 + 纵向滚动 + 不用 fillMaxHeight' \
              '阴控 去掉 verticalScroll 或加 fillMaxHeight 必红' \
              '源码锚点：UsageDialog 与长内容弹层统一走 ScrollableDialogBody' \
              '源码锚点：设置与下载面板长内容弹层统一走 ScrollableDialogBody' \
              '规范文档 §6 钉住可滚动弹层条款'; do
    grep -qF "$t133" "$DLG_TEST133" || missing="$missing DialogScrollTest 缺「$t133」用例"
  done
else
  missing="$missing 缺 DialogScrollTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#133 user-todo-20261221-r3 需求 5：长内容弹层正文统一可滚动（DialogScroll.kt#ScrollableDialogBody 限高+verticalScroll+禁 fillMaxHeight + 纯函数 dialogBodyMaxHeightDp；UsageDialog 修复 + 首运引导/服务器状态/分享预览/插件面板/移动分组/分组管理/重启控制台/推荐说明/下载面板统一接入；VersionNoticeDialog 既有等价保留；UI-CONVENTIONS §6 + DialogScrollTest $n_dlg133 条）"
else
  fail "#133 长内容弹层可滚动缺:$missing"
fi

# ---------- #134 user-todo-20261221-r3 需求 6 + 系统通知追加：rewind-entry（过程块与系统通知长按「回到此处」） ----------
#   口径（PLAN §1 android-rewind-entry + X51 + pi 原生 resolveTreeNavigationTarget）：
#   ① 纯逻辑：rewindHereEntryId（缺 entryId ⇒ null，VM 走 rewind.confirmNoEntry 诚实提示，不假入口）；
#      RewindPoints 分类/landing 已覆盖系统通知（【pi:…】注入 user ⇒ system/before）与 custom_message（before）；
#   ② 映射：toolCall 块无独立 entry ⇒ historyAssistantRows 把所属 assistant message entryId 带进 tool 行；
#      独立 toolResult 行用自身 entryId（at）；并回工具卡不覆盖 entryId；
#   ③ UI：思考块 / 工具调用卡 / 独立工具输出行 / 系统通知行（NotifyTagRow）都 combinedClickable 长按弹
#      RewindHereMenu（唯一项冻结键 rewind.menuHere），触控 ≥40dp、semantics contentDescription（新键
#      rewind.menuHereAria zh/en 对称），ProcessItem 透传 onRewindHere、MessageList 接 vm.startRewindHere；
#   ④ VM：startRewindHere 过 rewindHereEntryId + requestRewindConfirm（复用判据/二次确认/流式拦截/rewindToEntry）；
#   ⑤ 单测 RewindHereEntryTest（正控 + 阴控）。
#   阴控（实测见 evidence/android-rewind-negative-controls.log）：
#   a) tool 行丢 entryId = assistant.entryId ⇒ #134 + RewindHereEntryTest 红；
#   b) 系统通知/custom_message landing 改 at（或 toolResult 并回时覆盖 entryId）⇒ #134 + RewindHereEntryTest 红；
#   c) NotifyTagRow/ProcessReasoning/ToolRow 去 combinedClickable 或去 heightIn(min=TOUCH_TARGET_MIN_DP.dp) ⇒ #134 红。
missing=""
RW_PURE134="$REPO/app/src/main/java/dev/pi/hub/RewindPoints.kt"
RW_TEST134="$HUB_TESTS/RewindHereEntryTest.kt"
RW_API134="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
# ① 纯逻辑 + 系统通知/custom_message landing 口径
[ -f "$RW_PURE134" ] || missing="$missing 缺 RewindPoints.kt"
grep -qF 'internal fun rewindHereEntryId(' "$RW_PURE134" || missing="$missing RewindPoints.kt 缺 rewindHereEntryId（缺 entryId 诚实提示的唯一入口）"
RW_CLASSIFY134=$(awk '/^private fun classifyRewind\(/{b=1} b{print} b && /^}$/{exit}' "$RW_PURE134" 2>/dev/null)
[ -n "$RW_CLASSIFY134" ] || missing="$missing 抽不到 RewindPoints.classifyRewind 函数体"
grep -qE '"custom_message" -> return RewindClass\(REWIND_KIND_CUSTOM, REWIND_LANDING_BEFORE\)' <<< "$RW_CLASSIFY134" || \
  missing="$missing custom_message landing 不是 before（应与 pi 原生 resolveTreeNavigationTarget 1:1）"
grep -qE 'if \(notifyTagOf\(entry\.text\) != null\) REWIND_KIND_SYSTEM else REWIND_KIND_USER,' <<< "$RW_CLASSIFY134" || \
  missing="$missing 系统通知（【pi:…】注入 user）未分到 system"
RW_SYSLAND134=$(awk '/REWIND_KIND_SYSTEM else REWIND_KIND_USER,/{getline; print}' "$RW_PURE134" 2>/dev/null)
grep -qF 'REWIND_LANDING_BEFORE,' <<< "$RW_SYSLAND134" || missing="$missing 系统通知 landing 不是 before"
# ② Api.kt：toolCall 块承接所属 assistant entryId；独立 toolResult 行用自身 entryId；并回卡不覆盖
[ -f "$RW_API134" ] || missing="$missing 缺 Api.kt"
RW_HASSIST134=$(awk '/^internal fun historyAssistantRows\(/{b=1} b{print} b && /^}$/{exit}' "$RW_API134" 2>/dev/null)
[ -n "$RW_HASSIST134" ] || missing="$missing 抽不到 Api.historyAssistantRows 函数体"
grep -qF 'entryId = assistant.entryId,' <<< "$RW_HASSIST134" || \
  missing="$missing historyAssistantRows 没把所属 assistant entryId 带进 tool 行（思考/工具调用无锚点）"
RW_TR134=$(awk '/"toolResult" -> if \(text.isNotBlank\(\)\) \{/{b=1} b{print} b && /^            \}$/{exit}' "$RW_API134" 2>/dev/null)
[ -n "$RW_TR134" ] || missing="$missing 抽不到 Api.parseHistoryMessages 的 toolResult 分支"
grep -qF 'entryId = entryId,' <<< "$RW_TR134" || missing="$missing 独立 toolResult 行漏自身 entryId"
RW_MERGE134=$(awk '/out\[idx\] = done\.copy\(/{b=1} b{print} b && /^                    \)$/{exit}' "$RW_API134" 2>/dev/null)
[ -n "$RW_MERGE134" ] || missing="$missing 抽不到 toolResult 并回工具卡的 copy"
grep -qF 'entryId' <<< "$RW_MERGE134" && missing="$missing toolResult 并回工具卡覆盖了所属 assistant entryId"
# ③ UI：长按入口 + 触控 ≥40dp + 无障碍 + 菜单
RW_NOTIFY134=$(awk '/^private fun NotifyTagRow\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$RW_NOTIFY134" ] || missing="$missing 抽不到 Ui.NotifyTagRow 函数体"
for need in 'combinedClickable(' '.heightIn(min = TOUCH_TARGET_MIN_DP.dp)' \
            'semantics { contentDescription = Strings.t("rewind.menuHereAria") }' 'RewindHereMenu('; do
  grep -qF "$need" <<< "$RW_NOTIFY134" || missing="$missing NotifyTagRow 缺 $need"
done
grep -qF 'NotifyTagRow(tag = notifyTag, msgKey = msg.key, onRewindHere = onRewindHere)' "$UI_MAIN" || \
  missing="$missing 系统通知行没接 onRewindHere（【pi:…】注入 user 长按入口缺失）"
for fn134 in 'ProcessReasoning' 'ToolRow' 'ToolResultRow'; do
  body134=$(awk -v sig="private fun ${fn134}(" 'index($0, sig) == 1 {b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
  [ -n "$body134" ] || missing="$missing 抽不到 Ui.$fn134 函数体"
  for need in 'combinedClickable(' '.heightIn(min = TOUCH_TARGET_MIN_DP.dp)' \
              'onRewindHere: (() -> Unit)? = null' 'RewindHereMenu(' 'onRewindHere?.invoke()'; do
    grep -qF "$need" <<< "$body134" || missing="$missing $fn134 缺 $need"
  done
done
RW_PROC134=$(awk '/^private fun ProcessItem\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$RW_PROC134" ] || missing="$missing 抽不到 Ui.ProcessItem 函数体"
grep -qF 'onRewindHere: (ChatMessage) -> Unit = {}' <<< "$RW_PROC134" || missing="$missing ProcessItem 缺 onRewindHere 参数"
[ "$(grep -cF 'onRewindHere(msg)' <<< "$RW_PROC134")" -ge 3 ] || missing="$missing ProcessItem 没把 onRewindHere 传给思考/工具/工具输出三行"
grep -qF 'onRewindHere = { msg -> vm.startRewindHere(msg) }' "$UI_MAIN" || missing="$missing 消息列表没给 ProcessItem 接 vm.startRewindHere"
# ④ VM：startRewindHere 过纯判据 + 统一确认入口
RW_START134=$(awk '/^    fun startRewindHere\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$RW_START134" ] || missing="$missing 抽不到 VM.startRewindHere 函数体"
grep -qF 'rewindHereEntryId(msg.entryId)' <<< "$RW_START134" || missing="$missing startRewindHere 没走 rewindHereEntryId"
grep -qF 'requestRewindConfirm(' <<< "$RW_START134" || missing="$missing startRewindHere 没走 requestRewindConfirm"
# ⑤ i18n 新键双表
for k134 in rewind.menuHereAria; do
  grep -qF "\"$k134\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k134"
  grep -qF "\"$k134\" to " "$STRINGS_EN_KT" || missing="$missing en 缺键 $k134"
done
# ⑥ 单测在册（正控 + 阴控）
if [ -f "$RW_TEST134" ]; then
  n_rw134=$(grep -c '@Test' "$RW_TEST134")
  [ "${n_rw134:-0}" -ge 8 ] || missing="$missing RewindHereEntryTest @Test=$n_rw134<8"
  for t134 in 'rewindHereEntryId 非空 trim 保留' \
               '缺 entryId 走 rewindConfirmPlan 的 confirmNoEntry' \
               'historyAssistantRows 把所属 assistant entryId 映射到 thinking 行与 tool 行' \
               '无 entryId 的模板（旧会话）映射出 null 而不是编造' \
               '源码锚点：parseHistoryMessages 承接 toolCall 与独立 toolResult 的 entryId' \
               '系统通知（【pi 注入 user）与 custom_message 的 landing 为 before' \
               'UI 静态锚点：过程块与系统通知长按入口' \
               'VM 源码锚点：startRewindHere 过 rewindHereEntryId' \
               'i18n 新增 rewind_menuHereAria'; do
    grep -qF "$t134" "$RW_TEST134" || missing="$missing RewindHereEntryTest 缺「$t134」用例"
  done
else
  missing="$missing 缺 RewindHereEntryTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#134 user-todo-20261221-r3 需求 6 + 系统通知：rewind-entry（过程块思考/工具调用/工具输出与已进入对话的系统通知【pi:…】长按「回到此处」；toolCall 块锚定所属 assistant entryId、独立 toolResult 用自身 entryId；系统通知/custom_message landing=before、assistant/中断/toolResult=at 对照 pi 原生；UI combinedClickable+≥40dp+contentDescription+RewindHereMenu；VM startRewindHere 过 rewindHereEntryId+requestRewindConfirm；i18n rewind.menuHereAria 双表；RewindHereEntryTest $n_rw134 条）"
else
  fail "#134 rewind-entry 缺:$missing"
fi

# ---------- #135 user-todo-20261221-r3 需求 2 安卓侧：附件多选意图（B-36） ----------
#   口径（INTENT-ATTACH-MULTI.md 冻结契约 + A14）：
#   ① 纯函数在 AttachmentIntent.kt：planAttachmentAdds / AttachmentCandidate / AttachmentReject / AttachmentPlan
#      + 配额常量；返回 {accepted:[int], rejected:[{index,key}], error:i18n key|null}；
#      分类由入口 isImage（不猜扩展名）；按选择顺序；被拒不计数不连坐；不自动去重；32MB 边界放行；空批次安全。
#   ② Attachments.kt（Compose 渲染层）不再定义同名纯函数，只留平台函数 + attachmentReject(key,name) 本地化适配。
#   ③ Ui.kt 保留 OpenMultipleDocuments() 文档多选 + PickMultipleVisualMedia(maxItems=4) 图片多选；
#      ViewModel.addAttachments 调 planAttachmentAdds，按 accepted 顺序入列，plan.error 经 attachmentReject 翻文案。
#   ④ AttachmentLimitTest 覆盖 7 条 attach-plan 夹具向量（保留 attach-quota B-31）+ ParityFixtureTest 接 attach-plan。
missing=""
ATT_INTENT135="$REPO/app/src/main/java/dev/pi/hub/AttachmentIntent.kt"
ATT135="$REPO/app/src/main/java/dev/pi/hub/Attachments.kt"
ATT_TEST135="$HUB_TESTS/AttachmentLimitTest.kt"
[ -f "$ATT_INTENT135" ] || missing="$missing 缺 AttachmentIntent.kt"
[ -f "$ATT135" ] || missing="$missing 缺 Attachments.kt"
if [ -f "$ATT_INTENT135" ]; then
  for needle135 in 'internal fun planAttachmentAdds(' 'internal data class AttachmentCandidate(' \
                   'internal data class AttachmentReject(' 'internal data class AttachmentPlan(' \
                   'internal const val MAX_ATTACHMENTS' 'internal const val MAX_IMAGE_ATTACHMENTS' \
                   'internal const val MAX_ATTACHMENT_BYTES'; do
    grep -qF "$needle135" "$ATT_INTENT135" || missing="$missing AttachmentIntent.kt 缺 $needle135"
  done
  if grep -qE '^import (androidx\.compose|android\.|androidx\.activity)' "$ATT_INTENT135"; then
    missing="$missing AttachmentIntent.kt 出现 Compose/Android 导入（A14 纯 Kotlin 要求）"
  fi
  PLAN135=$(awk '/^internal fun planAttachmentAdds\(/{b=1} b{print} b && /^}$/{exit}' "$ATT_INTENT135" 2>/dev/null)
  [ -n "$PLAN135" ] || missing="$missing 抽不到 AttachmentIntent.planAttachmentAdds 函数体"
  grep -qF 'attachmentQuota(imageCount, totalCount, candidate.isImage, candidate.size)' <<< "$PLAN135" || \
    missing="$missing planAttachmentAdds 没走 B-31 attachmentQuota 单条判据"
  grep -qF 'rejected += AttachmentReject(index, key)' <<< "$PLAN135" || \
    missing="$missing planAttachmentAdds 没把被拒项收进 rejected（需 index+key）"
  grep -qF 'rejected.firstOrNull()?.key' <<< "$PLAN135" || \
    missing="$missing planAttachmentAdds 的 error 不是首个拒绝 key"
  grep -qF 'accepted += index' <<< "$PLAN135" || missing="$missing planAttachmentAdds 没按选择顺序收下下标"
fi
if [ -f "$ATT135" ]; then
  grep -qF 'fun planAttachmentAdds(' "$ATT135" && \
    missing="$missing Attachments.kt（渲染层）又定义了 planAttachmentAdds（A14 禁同名纯函数）"
  grep -qF 'data class AttachmentCandidate(' "$ATT135" && \
    missing="$missing Attachments.kt 又定义了 AttachmentCandidate"
  grep -qF 'data class AttachmentPlan(' "$ATT135" && \
    missing="$missing Attachments.kt 又定义了 AttachmentPlan"
  grep -qF 'internal fun attachmentReject(key: String, name: String = "")' "$ATT135" || \
    missing="$missing Attachments.kt 缺 attachmentReject(key,name) 本地化适配"
  grep -qF 'fun queryFileMeta(' "$ATT135" || missing="$missing Attachments.kt 缺平台函数 queryFileMeta"
  grep -qF 'suspend fun readBytes(' "$ATT135" || missing="$missing Attachments.kt 缺平台函数 readBytes"
fi
# ② 选择器：文档多选 OpenMultipleDocuments 保留（阴控改 OpenDocument 必红）
grep -qF 'ActivityResultContracts.OpenMultipleDocuments()' "$UI_MAIN" || \
  missing="$missing Ui.kt 文档选择器不是 OpenMultipleDocuments()（多选丢失）"
grep -qF 'vm.addAttachments(uris, false)' "$UI_MAIN" || missing="$missing Ui.kt 文档选择器没接 vm.addAttachments(uris, false)"
grep -qF 'ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)' "$UI_MAIN" || \
  missing="$missing Ui.kt 图片选择器不是 PickMultipleVisualMedia(maxItems=4)"
grep -qF 'vm.addAttachments(uris, true)' "$UI_MAIN" || missing="$missing Ui.kt 图片选择器没接 vm.addAttachments(uris, true)"
# ③ ViewModel：调纯函数 + accepted 顺序入列 + error key 本地化
ADDATT135=$(awk '/^    fun addAttachments\(/{b=1} b{print} b && /^    }$/{exit}' "$VM" 2>/dev/null)
[ -n "$ADDATT135" ] || missing="$missing 抽不到 VM.addAttachments 函数体"
grep -qF 'planAttachmentAdds(' <<< "$ADDATT135" || missing="$missing addAttachments 没调 planAttachmentAdds"
grep -qF 'plan.accepted.map { i ->' <<< "$ADDATT135" || missing="$missing addAttachments 没按 accepted 顺序入列"
grep -qF 'plan.rejected.firstOrNull()?.let { metas[it.index].first }' <<< "$ADDATT135" || \
  missing="$missing addAttachments 没取首个被拒候选 name（fileTooLarge 占位符）"
grep -qF 'attachmentReject(it, firstRejectedName)' <<< "$ADDATT135" || \
  missing="$missing addAttachments 没把 plan.error key 翻成本地化文案"
grep -qF 'copy(error = plan.error)' <<< "$ADDATT135" && \
  missing="$missing addAttachments 直接把 i18n key 塞进 error（未本地化）"
# ④ 单测在册：7 条 attach-plan 夹具向量 + B-31 保留 + ParityFixtureTest 接 attach-plan
if [ -f "$ATT_TEST135" ]; then
  n_att135=$(grep -c '@Test' "$ATT_TEST135")
  [ "${n_att135:-0}" -ge 16 ] || missing="$missing AttachmentLimitTest @Test=$n_att135<16"
  for t135 in 'attach-plan-order-mixed' 'attach-plan-partial-image-limit' 'attach-plan-partial-doc-huge' \
               'attach-plan-all-rejected-first-error' 'attach-plan-boundary-32mb' \
               'attach-plan-duplicates-kept' 'attach-plan-empty' \
               'attach-quota-4-images' 'attach-quota-5-total' 'attach-quota-32mb-boundary' \
               'attach-quota-ok-boundary'; do
    grep -qF "$t135" "$ATT_TEST135" || missing="$missing AttachmentLimitTest 缺夹具『$t135』"
  done
else
  missing="$missing 缺 AttachmentLimitTest.kt"
fi
grep -qF '"attach-plan" ->' "$HUB_TESTS/ParityFixtureTest.kt" || \
  missing="$missing ParityFixtureTest 未接 attach-plan 共享夹具"
if [ -z "$missing" ]; then
  pass "#135 user-todo-20261221-r3 需求 2 安卓侧：附件多选意图（AttachmentIntent.kt#planAttachmentAdds 返回 accepted/rejected[index,key]/error=key；纯 Kotlin 无 Compose/Android 导入过 A14；Attachments.kt 只留平台函数+attachmentReject 本地化适配；Ui.kt 保留 OpenMultipleDocuments()+PickMultipleVisualMedia(maxItems=4)；VM 按 accepted 入列+error 本地化；AttachmentLimitTest $n_att135 条含 attach-plan 7 条夹具向量与 B-31 + ParityFixtureTest 接线）"
else
  fail "#135 附件多选意图缺:$missing"
fi

# #136 user-todo-20261221-r4 R1：安卓分享会话修复（单一真源 Share.kt + 用户正文 + 单标题换行 + 工具摘要）
SHARE_KT136="$REPO/app/src/main/java/dev/pi/hub/Share.kt"
SHARE_TEST136="$HUB_TESTS/ShareTurnTest.kt"
missing=""
if [ -f "$SHARE_KT136" ]; then
  for needle136 in 'internal fun shareHeadingTitle(' 'internal fun shareToolSummary(' \
                   'internal fun shareLineFor(' 'internal fun buildTurnShareMarkdown(' \
                   'msg.toolArgs' 'vm.share.toolLine'; do
    grep -qF "$needle136" "$SHARE_KT136" || missing="$missing Share.kt 缺 $needle136"
  done
  # ① shareLineFor user 分支必须拼正文（去掉 `+ it` 必红）；tool 摘要与回落都要在
  LINE136=$(awk '/^internal fun shareLineFor\(/{b=1} b{print} b && /^}$/{exit}' "$SHARE_KT136" 2>/dev/null)
  [ -n "$LINE136" ] || missing="$missing 抽不到 Share.kt shareLineFor 函数体"
  grep -qF 'Strings.t("vm.share.youPrefix") + it' <<< "$LINE136" || \
    missing="$missing shareLineFor user 分支没拼正文（需 Strings.t(\"vm.share.youPrefix\") + it）"
  grep -qF 'shareToolSummary(msg.toolArgs)' <<< "$LINE136" || \
    missing="$missing shareLineFor tool 分支没走 shareToolSummary(msg.toolArgs)"
  grep -qF 'Strings.t("vm.share.toolLine", "name" to name, "summary" to summary)' <<< "$LINE136" || \
    missing="$missing shareLineFor tool 摘要分支没调 vm.share.toolLine"
  grep -qF 'Strings.t("vm.share.toolPrefix") + name' <<< "$LINE136" || \
    missing="$missing shareLineFor tool 无摘要没回落 toolPrefix+name"
  # ② header 只拼一次 excerptTitle + "\n\n"，标题经 shareHeadingTitle 清理，不再手拼 "# "
  HEAD136=$(awk '/^internal fun buildTurnShareMarkdown\(/{b=1} b{print} b && /^}$/{exit}' "$SHARE_KT136" 2>/dev/null)
  [ -n "$HEAD136" ] || missing="$missing 抽不到 Share.kt buildTurnShareMarkdown 函数体"
  n_ex136=$(grep -cF 'vm.share.excerptTitle' <<< "$HEAD136" || true)
  [ "${n_ex136:-0}" -eq 1 ] || missing="$missing buildTurnShareMarkdown 的 excerptTitle 调用次数=$n_ex136（须恰好 1 次）"
  grep -qF 'Strings.t("vm.share.excerptTitle", "title" to shareHeadingTitle(title))' <<< "$HEAD136" || \
    missing="$missing buildTurnShareMarkdown header 没用 shareHeadingTitle(title) 清理标题"
  grep -qF '.append("\n\n")' <<< "$HEAD136" || \
    missing="$missing buildTurnShareMarkdown header 后缺 \"\\n\\n\" 换行"
  grep -qE 'StringBuilder\("# "\)|append\("# "\)' <<< "$HEAD136" && \
    missing="$missing buildTurnShareMarkdown 又手拼 \"# \" 前缀（标题重复）"
  grep -qF 'buildTurns(messages)' <<< "$HEAD136" || missing="$missing buildTurnShareMarkdown 没按 buildTurns 顺序"
else
  missing="$missing 缺 Share.kt"
fi
# ③ ViewModel 不再重复定义同名函数（调用点走 Share.kt 真源）
grep -qE 'internal fun shareLineFor\(' "$VM" && missing="$missing ViewModel.kt 仍定义 shareLineFor（重复真源）"
grep -qE 'internal fun buildTurnShareMarkdown\(' "$VM" && missing="$missing ViewModel.kt 仍定义 buildTurnShareMarkdown（重复真源）"
# ④ vm.share.toolLine 双表对称
grep -qF '"vm.share.toolLine" to "- 工具: {name} — {summary}"' "$STRINGS_ZH_KT" || \
  missing="$missing StringsZhCn 缺 vm.share.toolLine「- 工具: {name} — {summary}」"
grep -qF '"vm.share.toolLine" to "- Tool: {name} — {summary}"' "$STRINGS_EN_KT" || \
  missing="$missing StringsEn 缺 vm.share.toolLine「- Tool: {name} — {summary}」"
# ⑤ ShareTurnTest 新用例在册（真实路径 shareLineFor/buildTurnShareMarkdown + 两个纯函数）
if [ -f "$SHARE_TEST136" ]; then
  n_share136=$(grep -c '@Test' "$SHARE_TEST136")
  [ "${n_share136:-0}" -ge 13 ] || missing="$missing ShareTurnTest @Test=$n_share136<13"
  for t136 in 'shareLineFor' 'buildTurnShareMarkdown' 'shareHeadingTitle' 'shareToolSummary'; do
    grep -qF "$t136" "$SHARE_TEST136" || missing="$missing ShareTurnTest 缺 $t136 用例"
  done
else
  missing="$missing 缺 ShareTurnTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#136 user-todo-20261221-r4 R1 安卓分享会话修复：Share.kt 纯函数真源（shareHeadingTitle/shareToolSummary/shareLineFor/buildTurnShareMarkdown）；user 分支 youPrefix+it 拼正文；header 单次 excerptTitle+shareHeadingTitle+\"\\n\\n\"；tool 有 toolArgs 走 vm.share.toolLine（zh/en 双表）否则 toolPrefix+name；ViewModel.kt 同名定义已删；ShareTurnTest $n_share136 条覆盖真实路径"
else
  fail "#136 分享会话修复缺:$missing"
fi


# ---------- #137 user-todo-20261221-r4 R2/R3：更新轮询秒数反馈 + 更新成功弹窗/服务端 changelog + 关于页服务端更新段 ----------
missing=""
VM137="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
ADMIN_POLL137="$REPO/app/src/main/java/dev/pi/hub/AdminPoll.kt"
ADMIN_POLL_T137="$HUB_TESTS/AdminPollTest.kt"
UI137="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
SETTINGS137="$SETTINGS_KT"
# ① AdminPoll.kt：elapsedSeconds 纯函数 + 两处 keepPolling 走 sec（不再 attempt 计数），保留 maxAttempts/failed/终态
grep -qF 'internal fun adminPollElapsedSeconds(attempt: Int): Int' "$ADMIN_POLL137" || \
  missing="$missing AdminPoll.kt 缺 adminPollElapsedSeconds(attempt: Int): Int"
ELAPSED137=$(awk '/^internal fun adminPollElapsedSeconds\(/{b=1} b{print} b && /^}$/{exit}' "$ADMIN_POLL137" 2>/dev/null)
[ -n "$ELAPSED137" ] || missing="$missing 抽不到 adminPollElapsedSeconds 函数体"
grep -qF 'ADMIN_POLL_MS' <<< "$ELAPSED137" || missing="$missing adminPollElapsedSeconds 没用 ADMIN_POLL_MS 换算"
grep -qF 'coerceAtLeast(0)' <<< "$ELAPSED137" || missing="$missing adminPollElapsedSeconds 没夹到至少 0"
RESTART137=$(awk '/^internal fun restartPollStep\(/{b=1} b{print} b && /^}$/{exit}' "$ADMIN_POLL137" 2>/dev/null)
UPDATE137=$(awk '/^internal fun updatePollStep\(/{b=1} b{print} b && /^}$/{exit}' "$ADMIN_POLL137" 2>/dev/null)
[ -n "$RESTART137" ] || missing="$missing 抽不到 restartPollStep 函数体"
[ -n "$UPDATE137" ] || missing="$missing 抽不到 updatePollStep 函数体"
grep -qF 'Strings.t("admin.poll.restarting", "sec" to adminPollElapsedSeconds(attempt))' <<< "$RESTART137" || \
  missing="$missing restartPollStep keepPolling 没按已等待秒数（sec）传文案"
grep -qF 'Strings.t("admin.poll.updating", "sec" to adminPollElapsedSeconds(attempt))' <<< "$UPDATE137" || \
  missing="$missing updatePollStep keepPolling 没按已等待秒数（sec）传文案"
grep -qE '"n" to attempt' <<< "$RESTART137" && missing="$missing restartPollStep 仍把 attempt 次数传给文案（回潮第 n 次检查）"
grep -qE '"n" to attempt' <<< "$UPDATE137" && missing="$missing updatePollStep 仍把 attempt 次数传给文案（回潮第 n 次检查）"
grep -qF 'attempt >= maxAttempts -> PollStep(false, Strings.t("admin.poll.restartTimeout"), failed = true)' <<< "$RESTART137" || \
  missing="$missing restartPollStep 超时终态/maxAttempts 语义被改"
grep -qF 'attempt >= maxAttempts -> PollStep(false, Strings.t("admin.poll.updateTimeout"), failed = true)' <<< "$UPDATE137" || \
  missing="$missing updatePollStep 超时终态/maxAttempts 语义被改"
grep -qF 'failed = true' <<< "$RESTART137" || missing="$missing restartPollStep 失败终态丢 failed"
grep -qF 'failed = true' <<< "$UPDATE137" || missing="$missing updatePollStep 失败终态丢 failed"
# ② i18n 双表：新文案（{sec} 占位一致）且旧「第 {n} 次检查」/check {n} 不得回潮
grep -qF '"admin.poll.restarting" to "重启中…（已等待 {sec} 秒）"' "$STRINGS_ZH_KT" || \
  missing="$missing StringsZhCn 缺 admin.poll.restarting「重启中…（已等待 {sec} 秒）」"
grep -qF '"admin.poll.updating" to "更新中…（已等待 {sec} 秒）"' "$STRINGS_ZH_KT" || \
  missing="$missing StringsZhCn 缺 admin.poll.updating「更新中…（已等待 {sec} 秒）」"
grep -qF '"admin.poll.restarting" to "Restarting… ({sec}s elapsed)"' "$STRINGS_EN_KT" || \
  missing="$missing StringsEn 缺 admin.poll.restarting「Restarting… ({sec}s elapsed)」"
grep -qF '"admin.poll.updating" to "Updating… ({sec}s elapsed)"' "$STRINGS_EN_KT" || \
  missing="$missing StringsEn 缺 admin.poll.updating「Updating… ({sec}s elapsed)」"
grep -qF '第 {n} 次检查' "$STRINGS_ZH_KT" && missing="$missing StringsZhCn 仍出现「第 {n} 次检查」"
grep -qF '(check {n})' "$STRINGS_EN_KT" && missing="$missing StringsEn 仍出现 check {n}"
grep -qF '"ui.serverUpdatedTo" to "服务器已更新到 {version}"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 ui.serverUpdatedTo"
grep -qF '"ui.serverUpdatedTo" to "Server updated to {version}"' "$STRINGS_EN_KT" || missing="$missing EN 缺键 ui.serverUpdatedTo"
grep -qF '"ui.serverUpdateDone" to "服务器更新完成"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 ui.serverUpdateDone"
grep -qF '"ui.serverUpdateDone" to "Server update complete"' "$STRINGS_EN_KT" || missing="$missing EN 缺键 ui.serverUpdateDone"
grep -qF '"ui.serverChangelogEmpty" to "新版本说明暂不可用（见服务端更新日志）"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 ui.serverChangelogEmpty"
grep -qF '"ui.serverChangelogEmpty" to "Release notes unavailable (see the server changelog)"' "$STRINGS_EN_KT" || missing="$missing EN 缺键 ui.serverChangelogEmpty"
grep -qF '"settings.changelog.serverVersion" to "服务端更新内容（v{version}）"' "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 settings.changelog.serverVersion"
grep -qF '"settings.changelog.serverVersion" to "Server changes (v{version})"' "$STRINGS_EN_KT" || missing="$missing EN 缺键 settings.changelog.serverVersion"
# ③ ServerUpdateNotice 纯数据 + serverUpdateNoticeFrom（currentNotes 优先 / newer 兜底 / 不编造）
grep -qF 'data class ServerUpdateNotice(' "$ADMIN_POLL137" || missing="$missing 缺 data class ServerUpdateNotice"
grep -qF 'internal fun serverUpdateNoticeFrom(info: UpdateInfo?, fallbackVersion: String? = null): ServerUpdateNotice' "$ADMIN_POLL137" || \
  missing="$missing 缺 serverUpdateNoticeFrom(UpdateInfo?, fallbackVersion)"
NOTICE137=$(awk '/^internal fun serverUpdateNoticeFrom\(/{b=1} b{print} b && /^}$/{exit}' "$ADMIN_POLL137" 2>/dev/null)
[ -n "$NOTICE137" ] || missing="$missing 抽不到 serverUpdateNoticeFrom 函数体"
grep -qF 'info?.server?.currentNotes ?: info?.server?.newer?.firstOrNull()' <<< "$NOTICE137" || \
  missing="$missing serverUpdateNoticeFrom 没按 currentNotes 优先 + newer 首段兜底"
grep -qF 'info?.server?.current ?: notes?.version ?: fallbackVersion' <<< "$NOTICE137" || \
  missing="$missing serverUpdateNoticeFrom version 取值不对（current → notes.version → fallback）"
grep -qF 'notes?.items.orEmpty()' <<< "$NOTICE137" || missing="$missing serverUpdateNoticeFrom items 没取 notes?.items.orEmpty()"
# ④ ViewModel：UiState 字段 + dismiss + updateHubFor 仅在成功终态拉 /v1/update 并写 serverUpdateNotice
grep -qF 'val serverUpdateNotice: ServerUpdateNotice? = null' "$VM137" || missing="$missing UiState 缺 serverUpdateNotice 字段"
grep -qF 'fun dismissServerUpdateNotice()' "$VM137" || missing="$missing ViewModel 缺 dismissServerUpdateNotice()"
grep -qF 'serverUpdateNotice = null' "$VM137" || missing="$missing 清理处没清 serverUpdateNotice（删主机/换主机/开始更新）"
grep -qF 'serverUpdateNotice = if (owned) null else it.serverUpdateNotice' "$VM137" || missing="$missing deleteHost 没按主机清理 serverUpdateNotice"
UPDHUB137=$(awk '/^    fun updateHubFor\(/{b=1} b{print} b && /^    }$/{exit}' "$VM137" 2>/dev/null)
[ -n "$UPDHUB137" ] || missing="$missing 抽不到 updateHubFor 函数体"
grep -qF 'var lastStep: PollStep? = null' <<< "$UPDHUB137" || missing="$missing updateHubFor 没记录最后 PollStep"
grep -qF 'lastStep = step' <<< "$UPDHUB137" || missing="$missing updateHubFor 轮询没存 lastStep"
grep -qF '!it.failed && !it.keepPolling' <<< "$UPDHUB137" || missing="$missing updateHubFor 成功终态判定不对（须 !failed && !keepPolling）"
grep -qF 'withTimeoutOrNull(6000)' <<< "$UPDHUB137" || missing="$missing updateHubFor 拉 /v1/update 没用 withTimeoutOrNull(6000) 超时保护"
grep -qF 'target.update(_state.value.appInfo.versionName.ifBlank { null })' <<< "$UPDHUB137" || \
  missing="$missing updateHubFor 没调 target.update(本机版本)"
grep -qF 'serverUpdateNoticeFrom(info, null)' <<< "$UPDHUB137" || missing="$missing updateHubFor 没经 serverUpdateNoticeFrom(info, null) 构造弹窗数据"
grep -qF 'if (info == null) return@launch' <<< "$UPDHUB137" && missing="$missing updateHubFor 拉取 changelog 失败/超时仍提前返回（更新已成功却不弹成功消息）"
grep -qF '更新已成功：即使 /v1/update 失败/超时也弹成功提示' <<< "$UPDHUB137" || missing="$missing updateHubFor 缺「更新成功但 changelog 失败仍弹成功提示」口径注释/路径"
grep -qF '_state.update { it.copy(serverUpdateNotice = notice) }' <<< "$UPDHUB137" || missing="$missing updateHubFor 成功终态没写 serverUpdateNotice"
grep -qF 'if (_state.value.adminForHost != hostId) return@launch' <<< "$UPDHUB137" || missing="$missing updateHubFor 缺 adminForHost 串台守卫"
grep -qF 'loadAdminStatusFor(hostId)' <<< "$UPDHUB137" || missing="$missing updateHubFor 丢了原有 loadAdminStatusFor(hostId)"
grep -qF 'adminLoading = false' <<< "$UPDHUB137" || missing="$missing updateHubFor 丢了原有 adminLoading = false"
# 顺序断言：成功终态判定必须在拉 /v1/update 之前，再写 serverUpdateNotice；且 serverUpdateNotice 写点全 VM 只有 1 处
l_done137=$(grep -nF 'val done = lastStep?.let { !it.failed && !it.keepPolling } == true' <<< "$UPDHUB137" | head -1 | cut -d: -f1)
l_fetch137=$(grep -nF 'withTimeoutOrNull(6000)' <<< "$UPDHUB137" | head -1 | cut -d: -f1)
l_write137=$(grep -nF '_state.update { it.copy(serverUpdateNotice = notice) }' <<< "$UPDHUB137" | head -1 | cut -d: -f1)
if [ -n "$l_done137" ] && [ -n "$l_fetch137" ] && [ -n "$l_write137" ] && [ "$l_done137" -lt "$l_fetch137" ] && [ "$l_fetch137" -lt "$l_write137" ]; then :; else
  missing="$missing updateHubFor 成功判定→拉 /v1/update→写 serverUpdateNotice 顺序不对"
fi
n_swrite137=$(grep -cF 'serverUpdateNotice = notice' "$VM137" || true)
[ "${n_swrite137:-0}" -eq 1 ] || missing="$missing VM 的 serverUpdateNotice = notice 命中 $n_swrite137 处（只准 updateHubFor 成功终态 1 处）"
# ⑤ Ui.kt：AppRoot 渲染 + ServerUpdateNoticeDialog（标题分版本/无版本、ScrollableDialogBody 限高 420dp、空说明兜底、复用 gotIt）
grep -qF 'st.serverUpdateNotice?.let { notice -> ServerUpdateNoticeDialog(notice) { vm.dismissServerUpdateNotice() } }' "$UI137" || \
  missing="$missing Ui.kt AppRoot 没在 versionNotice 附近渲染 serverUpdateNotice 弹窗"
grep -qF 'private fun ServerUpdateNoticeDialog(notice: ServerUpdateNotice, onDismiss: () -> Unit)' "$UI137" || \
  missing="$missing Ui.kt 缺 ServerUpdateNoticeDialog(notice, onDismiss)"
SDLG137=$(awk '/^private fun ServerUpdateNoticeDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI137" 2>/dev/null)
[ -n "$SDLG137" ] || missing="$missing 抽不到 ServerUpdateNoticeDialog 函数体"
grep -qF 'AlertDialog(' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 不是 AlertDialog"
grep -qF 'ui.serverUpdatedTo' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 标题缺 ui.serverUpdatedTo"
grep -qF 'ui.serverUpdateDone' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 标题缺 ui.serverUpdateDone（无版本兜底）"
grep -qF 'ScrollableDialogBody(maxHeight = 420.dp, spacing = 4.dp)' <<< "$SDLG137" || \
  missing="$missing ServerUpdateNoticeDialog 正文没用 ScrollableDialogBody(maxHeight = 420.dp, spacing = 4.dp)（#133 规范）"
grep -qF 'ui.updateWhatChanged' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 有 items 时没先显示 ui.updateWhatChanged"
grep -qF '"· $item"' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 条目没按「· {item}」渲染"
grep -qF 'ui.serverChangelogEmpty' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 无 items 时缺 ui.serverChangelogEmpty 兜底"
grep -qF 'settings.recommend.gotIt' <<< "$SDLG137" || missing="$missing ServerUpdateNoticeDialog 确认键没复用 settings.recommend.gotIt"
grep -qF 'fillMaxHeight' <<< "$SDLG137" && missing="$missing ServerUpdateNoticeDialog 不得用 fillMaxHeight（#133 禁）"
# ⑥ Settings.kt AboutSettingsPage：服务端更新内容段（currentNotes 可展开，标题走 settings.changelog.serverVersion）
grep -qF 'st.appInfo.result?.server?.currentNotes' "$SETTINGS137" || \
  missing="$missing Settings.kt 没读取 appInfo.result?.server?.currentNotes"
ABOUT137=$(awk '/^private fun AboutSettingsPage\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS137" 2>/dev/null)
[ -n "$ABOUT137" ] || missing="$missing 抽不到 AboutSettingsPage 函数体"
grep -qF 'st.appInfo.result?.server?.currentNotes' <<< "$ABOUT137" || missing="$missing AboutSettingsPage 体内没接服务端更新内容段"
grep -qF 't("settings.changelog.serverVersion", "version" to serverNotes.version)' <<< "$ABOUT137" || \
  missing="$missing AboutSettingsPage 服务端更新内容标题没用 settings.changelog.serverVersion 带 version"
grep -qF 'expanded = serverNotesOpen' <<< "$ABOUT137" || missing="$missing AboutSettingsPage 服务端更新内容段不是可展开 NavRow"
grep -qF 'serverNotes.title?.let' <<< "$ABOUT137" || missing="$missing AboutSettingsPage 服务端更新内容展开没显示 notes.title（若有）"
grep -qF '"· $item"' <<< "$ABOUT137" || missing="$missing AboutSettingsPage 服务端更新内容条目没按「· 」前缀"
# ⑦ AdminPollTest 新用例在册（R3 秒数 + R2 正控/阴控）
[ -f "$ADMIN_POLL_T137" ] || missing="$missing 缺 AdminPollTest.kt"
if [ -f "$ADMIN_POLL_T137" ]; then
  for t137 in 'fun adminPollElapsedSecondsConvertsAttempts' 'fun restartAndUpdatePollingMessagesUseElapsedSeconds' \
              'fun serverUpdateNoticePrefersCurrentNotes' 'fun serverUpdateNoticeFallsBackToFirstNewer' \
              'fun serverUpdateNoticeDoesNotFabricateWithoutInfo'; do
    grep -qF "$t137" "$ADMIN_POLL_T137" || missing="$missing AdminPollTest 缺「$t137」"
  done
  grep -qF 'contains("已等待")' "$ADMIN_POLL_T137" || missing="$missing AdminPollTest 没断言含「已等待」"
  grep -qF 'contains("次检查")' "$ADMIN_POLL_T137" || missing="$missing AdminPollTest 没断言不含「次检查」"
  n_admin137=$(grep -c '@Test' "$ADMIN_POLL_T137")
  [ "${n_admin137:-0}" -ge 20 ] || missing="$missing AdminPollTest @Test=$n_admin137<20"
fi
if [ -z "$missing" ]; then
  pass "#137 user-todo-20261221-r4 R2/R3：更新轮询按已等待秒数（adminPollElapsedSeconds 用 ADMIN_POLL_MS 换算至少 0；restarting/updating 走 {sec} 文案，不再「第 n 次检查」，保留终态/超时/maxAttempts/failed）+ 更新成功弹窗（ServerUpdateNotice/serverUpdateNoticeFrom：currentNotes 优先/newer 兜底/不编造；updateHubFor 仅成功终态 withTimeoutOrNull(6000) 拉 /v1/update 且 adminForHost 守卫后写 serverUpdateNotice；Ui ServerUpdateNoticeDialog 用 ScrollableDialogBody(420dp,4dp)、版本/无版本标题、空说明兜底、复用 gotIt）+ 关于页服务端更新内容段（AboutSettingsPage 读 server.currentNotes 可展开，标题 settings.changelog.serverVersion）+ i18n 双表 7 键 + AdminPollTest $n_admin137 条含正控/阴控"
else
  fail "#137 更新秒数反馈/成功弹窗/服务端 changelog 缺:$missing"
fi

# ---------- #138 user-todo-20261221-r4 R5：user_message 到达即清本地排队状态与附件登记 ----------
missing=""
QUEUE_OPS138="$QUEUE_KT"
QUEUE_OPS_T138="$HUB_TESTS/QueueOpsTest.kt"
VM138="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
# ① QueueOps.kt 纯函数（无 Android/Compose 依赖）
[ -f "$QUEUE_OPS138" ] || missing="$missing 缺 QueueOps.kt"
grep -qF 'data class QueueDeliveryCleanup(' "$QUEUE_OPS138" || missing="$missing QueueOps.kt 缺 data class QueueDeliveryCleanup"
grep -qF 'val steering: List<String>' "$QUEUE_OPS138" || missing="$missing QueueDeliveryCleanup 缺 steering"
grep -qF 'val followUp: List<String>' "$QUEUE_OPS138" || missing="$missing QueueDeliveryCleanup 缺 followUp"
grep -qF 'val items: List<QueueItem>?' "$QUEUE_OPS138" || missing="$missing QueueDeliveryCleanup 缺 items（可空保 legacy）"
grep -qF 'val removedTexts: List<String>' "$QUEUE_OPS138" || missing="$missing QueueDeliveryCleanup 缺 removedTexts"
grep -qF 'fun removeDeliveredQueuedText(' "$QUEUE_OPS138" || missing="$missing QueueOps.kt 缺 removeDeliveredQueuedText"
REMOVE138=$(awk '/^fun removeDeliveredQueuedText\(/{b=1} b{print} b && /^}$/{exit}' "$QUEUE_OPS138" 2>/dev/null)
[ -n "$REMOVE138" ] || missing="$missing 抽不到 removeDeliveredQueuedText 函数体"
grep -qF 'deliveredText: String' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 缺 deliveredText 入参"
grep -qF 'stripQueuedAttachments(' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 没剥附件尾注做正文键匹配"
grep -qF 'QUEUE_KIND_STEERING' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 没按 steering 优先"
grep -qF 'QUEUE_KIND_FOLLOW_UP' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 没按 followUp"
grep -qF 'normalizeQueueItems(' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 移除 items 后没重排 index（normalizeQueueItems）"
# 顺序断言：steering 命中分支必须在 followUp 命中分支之前（steering 优先）
l_st138=$(grep -nF 'val steeringIndex = steering.indexOfFirst(::matches)' <<< "$REMOVE138" | head -1 | cut -d: -f1)
l_fu138=$(grep -nF 'val followUpIndex = followUp.indexOfFirst(::matches)' <<< "$REMOVE138" | head -1 | cut -d: -f1)
if [ -n "$l_st138" ] && [ -n "$l_fu138" ] && [ "$l_st138" -lt "$l_fu138" ]; then :; else
  missing="$missing removeDeliveredQueuedText 的 steering 命中分支不在 followUp 之前"
fi
grep -qF 'removedTexts = listOf(removed)' <<< "$REMOVE138" || missing="$missing removeDeliveredQueuedText 没把被移除原文放进 removedTexts"
grep -qE '^import (android|androidx)' "$QUEUE_OPS138" && missing="$missing QueueOps.kt 混入 Android/Compose 依赖（须纯 Kotlin）"
# ② ViewModel EVENT_USER_MESSAGE 接线（user_message 到达即清，不依赖 queue 帧；命中清队列字段 + 附件登记）
l_um138=$(grep -nF 'ProtocolConst.EVENT_USER_MESSAGE ->' "$VM138" | head -1 | cut -d: -f1)
l_as138=$(grep -nF 'ProtocolConst.EVENT_ASSISTANT_START ->' "$VM138" | head -1 | cut -d: -f1)
l_rm138=$(grep -nF 'removeDeliveredQueuedText(' "$VM138" | head -1 | cut -d: -f1)
if [ -n "$l_um138" ] && [ -n "$l_rm138" ] && [ -n "$l_as138" ] && [ "$l_um138" -lt "$l_rm138" ] && [ "$l_rm138" -lt "$l_as138" ]; then :; else
  missing="$missing ViewModel 的 removeDeliveredQueuedText 调用点不在 EVENT_USER_MESSAGE 分支内（user_message 到达即清）"
fi
n_rm138=$(grep -cF 'removeDeliveredQueuedText(' "$VM138" || true)
[ "${n_rm138:-0}" -eq 1 ] || missing="$missing VM 的 removeDeliveredQueuedText 调用命中 $n_rm138 处（须唯一调用点）"
grep -qF 'val q = _state.value' "$VM138" || missing="$missing VM 清理前没取当前 state 快照"
grep -qF 'removeDeliveredQueuedText(q.queueSteering, q.queueFollowUp, q.queueItems, text)' "$VM138" || \
  missing="$missing VM 没按 user_message 回显文本清理本地队列"
grep -qF 'dropQueuedAttachments(queuedAttachments, id, cleanup.removedTexts)' "$VM138" || \
  missing="$missing VM 命中后没用 cleanup.removedTexts 消费附件登记"
grep -qF 'queueSteering = cleanup.steering' "$VM138" || missing="$missing VM 命中后没更新 queueSteering"
grep -qF 'queueFollowUp = cleanup.followUp' "$VM138" || missing="$missing VM 命中后没更新 queueFollowUp"
grep -qF 'queueItems = cleanup.items' "$VM138" || missing="$missing VM 命中后没更新 queueItems"
grep -qF 'if (!queueMoveInFlight)' "$VM138" || missing="$missing VM user_message 清理没跳过 queueMoveInFlight 在途窗口"
# ③ QueueOpsTest 用例在册（正控 + 阴控 + 坏样本）
[ -f "$QUEUE_OPS_T138" ] || missing="$missing 缺 QueueOpsTest.kt"
if [ -f "$QUEUE_OPS_T138" ]; then
  for t138 in 'R5 removeDeliveredQueuedText：精确匹配 steering 优先、重复文本 FIFO 只删一条' \
              'R5 removeDeliveredQueuedText：items 移除对应 kind 第一行并重排 index（steering 在前）' \
              'R5 removeDeliveredQueuedText：附件尾注剥除后的正文键相等也匹配' \
              'R5 removeDeliveredQueuedText：removedTexts 可直接消费附件登记' \
              'R5 removeDeliveredQueuedText：空文本与未命中一律原样返回' \
              '阴性控制_R5已发出文本仍留在队列必红'; do
    grep -qF "$t138" "$QUEUE_OPS_T138" || missing="$missing QueueOpsTest 缺用例「$t138」"
  done
  n_q138=$(grep -c '@Test' "$QUEUE_OPS_T138")
  [ "${n_q138:-0}" -ge 43 ] || missing="$missing QueueOpsTest @Test=$n_q138<43"
fi
if [ -z "$missing" ]; then
  pass "#138 user-todo-20261221-r4 R5：user_message 到达即清本地排队状态与附件登记（QueueOps.kt#removeDeliveredQueuedText 纯函数：trim 精确或剥 [附件] 尾注正文键匹配、steering 优先再 followUp FIFO 只删一条、items 按对应 kind 第一行移除并 normalize 重排、removedTexts 回原文、未命中/空文本原样返回；ViewModel EVENT_USER_MESSAGE 取当前快照清理 queueSteering/queueFollowUp/queueItems 且 dropQueuedAttachments 消费附件，queueMoveInFlight 保守跳过；QueueOpsTest $n_q138 条含阴控）"
else
  fail "#138 user_message 清理本地排队状态缺:$missing"
fi

# ---------- #139 user-todo-20261222 R6：安卓按主机隔离状态/记忆/联想（统一落点 + 禁裸键 + 切主机重建 + 删主机清干净） ----------
#   设计见 plans/user-todo-20261222/ANDROID-HOST-ISOLATION-RESEARCH.md §3/§5，裁定 D1–D8。
#   ① 统一落点 HostPrefs.kt（ScopedKv/HostScopedPrefs/PREF_SCOPE_TABLE/hostScopedKeysOf/hostCacheDirPaths）；
#   ② Api.kt 的 Prefs 把 recentCwds/activeCwd/pinnedSessions/pinnedWorkspaces/workspaceGroups/collapsedWorkspaces/
#      drafts/readAt/pendingModel/processFolded 全部改走 HostScopedPrefs（键形 <base>.<hostId>，legacy 只迁首主机）；
#   ③ selectHost 统一 rebuildForHost + HOST_SCOPED_RESETS 扩容（recentCwds/activeCwd/pinned*/groups/collapsed/readAt/
#      processFolded/pendingModel/home/pathListing/models/thinkingLevel/commands/plugins/reach*/admin*/sessionEntries/
#      rewind*/marks/share*/downloadJob/fileBrowser*）；不再清全局 prefs.activeCwd/pendingModel；
#   ④ listPathDir 在途作废按 seq + hostEpoch；refreshModels 空表照写；commands/plugins 回包世代校验；
#   ⑤ deleteHost 走 clearHostData（全部 .<id> scoped 键 + 凭据）+ clearHostCacheDirs（history-cache/<id>、hub-images/<id>）；
#   ⑥ HubImageStore 按 hostId 分目录 + 内存键带 hostId + 旧扁平层直接清（D7）；
#   ⑦ draftKeyOf 带 hostId（s@<hostId>:<id> / n@<hostId>:<dir>），legacy 键迁首主机时改写（D5/D6）；
#   ⑧ 单测在册：HostPrefsIsolationTest（双主机交替/改地址/删主机/legacy 迁移/联想）+ HostScopeTableTest（禁裸键门）
#      + HostSwitchTest（扩容后的 HOST_SCOPED_RESETS 阴性控制）+ DraftKeyTest（hostId 键形）。
#   阴性控制（实测见 evidence/host-isolation-*）：把 recentCwds 改回裸键 / 删 rebuildForHost 的 cancel+seq /
#   删 draftKeyOf 的 hostId / 删 clearHostData / 删 selectHost 的复位 ⇒ 本判据或对应单测必红。
missing=""
HOSTPREFS139="$HUB_SRC/HostPrefs.kt"
API139="$HUB_SRC/Api.kt"
VM139="$HUB_SRC/ViewModel.kt"
UI139="$HUB_SRC/Ui.kt"
IMG139="$HUB_SRC/ImageViewer.kt"
DRAFTS139="$HUB_SRC/Drafts.kt"
SWITCH139="$HUB_SRC/HostSwitch.kt"
HUB_T139="$HUB_TESTS/HostPrefsIsolationTest.kt"
HUB_SCOPE_T139="$HUB_TESTS/HostScopeTableTest.kt"
# ① 统一落点
[ -f "$HOSTPREFS139" ] || missing="$missing 缺 HostPrefs.kt"
if [ -f "$HOSTPREFS139" ]; then
  grep -qF 'internal enum class PrefScope' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 PrefScope 归属枚举"
  grep -qF 'internal val PREF_SCOPE_TABLE: Map<String, PrefScope> = mapOf(' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 PREF_SCOPE_TABLE"
  grep -qF 'internal interface ScopedKv' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 ScopedKv 接口"
  grep -qF 'internal class HostScopedPrefs(' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 HostScopedPrefs"
  grep -qF 'fun clearHost(id: String): List<String>' "$HOSTPREFS139" || missing="$missing HostScopedPrefs 缺 clearHost"
  grep -qF 'internal fun hostScopedKeysOf(' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 hostScopedKeysOf"
  grep -qF 'internal fun hostCacheDirPaths(' "$HOSTPREFS139" || missing="$missing HostPrefs.kt 缺 hostCacheDirPaths"
  # 表里必须显式登记：R6 收口的 HOST 键 + D3 的半全局 GLOBAL 键
  for k139 in recentCwds activeCwd pinnedSessions pinnedWorkspaces workspaceGroups collapsedWorkspaces drafts readAt processFolded pendingModel token deviceId addresses; do
    grep -qF "\"$k139\" to PrefScope.HOST," "$HOSTPREFS139" || missing="$missing PREF_SCOPE_TABLE 缺 $k139=HOST（新增/改动键必须登记）"
  done
  for k139 in drawerSortMode autoRead streamingSendMode defaultPort autoAddress unreadClearDays lastUnreadClearAt; do
    grep -qF "\"$k139\" to PrefScope.GLOBAL," "$HOSTPREFS139" || missing="$missing PREF_SCOPE_TABLE 缺 $k139=GLOBAL（D3 保持全局）"
  done
fi
# ② Api.kt Prefs：R6 收口（不再裸读裸写）
if [ -f "$API139" ]; then
  grep -qF 'get() = scoped.lines("recentCwds")' "$API139" || missing="$missing recentCwds 没走 scoped.lines（按主机）"
  grep -qF 'set(v) = scoped.putLines("recentCwds", v.distinct().take(8))' "$API139" || missing="$missing recentCwds 写入没走 scoped.putLines"
  grep -qF 'get() = scoped.raw("activeCwd")?.takeIf { it.isNotBlank() } ?: cwd' "$API139" || missing="$missing activeCwd 没按主机 scoped.raw"
  grep -qF 'set(v) = scoped.putString("activeCwd", v)' "$API139" || missing="$missing activeCwd 写入没走 scoped.putString"
  for b139 in pinnedSessions pinnedWorkspaces workspaceGroups; do
    grep -qF "scoped.string(\"$b139\")" "$API139" || missing="$missing $b139 读没走 scoped.string"
    grep -qF "scoped.putString(\"$b139\"" "$API139" || missing="$missing $b139 写没走 scoped.putString"
  done
  grep -qF 'get() = scoped.pathSet("collapsedWorkspaces")' "$API139" || missing="$missing collapsedWorkspaces 读没走 scoped.pathSet"
  grep -qF 'set(v) = scoped.putPathSet("collapsedWorkspaces", v.toSet())' "$API139" || missing="$missing collapsedWorkspaces 写没走 scoped.putPathSet"
  grep -qF 'migrateDraftKeysForHost(decodeDrafts(legacy), hostId)' "$API139" || missing="$missing drafts legacy 迁移没改写草稿键（D5）"
  grep -qF 'get() = decodeReadAt(scoped.string("readAt"))' "$API139" || missing="$missing readAt 没走 scoped.string"
  grep -qF 'get() = parseProcessFolded(scoped.string(PROCESS_FOLDED_KEY))' "$API139" || missing="$missing processFolded 没走 scoped.string"
  grep -qF 'get() = scoped.string("pendingModel")' "$API139" || missing="$missing pendingModel 没走 scoped.string"
  grep -qF 'fun clearHostData(id: String)' "$API139" || missing="$missing Prefs 缺 clearHostData（删主机清全部按主机数据）"
  grep -qF 'scoped.clearHost(id)' "$API139" || missing="$missing clearHostData 没清 scoped 键（删主机数据会残留）"
  grep -qF 'fun activeHostScopeId(): String' "$API139" || missing="$missing Prefs 缺 activeHostScopeId（图片缓存按主机用）"
  # 裸键反查：R6 收口的键绝不许再出现 p.getString/putString 的裸形态（改回去必红）
  for b139 in recentCwds activeCwd pinnedSessions pinnedWorkspaces workspaceGroups collapsedWorkspaces drafts readAt pendingModel; do
    for bad139 in "p.getString(\"$b139\"" "p.edit().putString(\"$b139\"" "p.getStringSet(\"$b139\"" "p.edit().putStringSet(\"$b139\"" "p.getString(\"$b139\","; do
      grep -qF "$bad139" "$API139" && missing="$missing Api.kt 的 $b139 又改回裸键读写：$bad139"
    done
  done
fi
# ③ selectHost 统一重建 + HOST_SCOPED_RESETS 扩容
SELECT139=$(awk '/fun selectHost\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
[ -n "$SELECT139" ] || missing="$missing 抽不到 selectHost 函数体"
if [ -n "$SELECT139" ]; then
  for need139 in 'val scope = rebuildForHost(id)' 'recentCwds = scope.recentCwds' 'activeCwd = scope.activeCwd' \
                  'pinnedSessions = scope.pinnedSessions' 'pinnedWorkspaces = scope.pinnedWorkspaces' \
                  'workspaceGroups = scope.workspaceGroups' 'collapsedWorkspaces = scope.collapsedWorkspaces' \
                  'readAt = scope.readAt' 'processFoldedSessions = scope.processFoldedSessions' \
                  'pendingModel = scope.pendingModel' 'home = null' 'pathListing = PathListing()' \
                  'models = emptyList()' 'commands = emptyList()' 'plugins = null' 'pluginsError = null' \
                  'reachSuggestions = null' 'adminStatus = null' 'sessionEntries = null' 'marks = emptyList()' \
                  'sharePreview = null' 'downloadJob = null' 'showFileBrowser = false' 'fileList = null'; do
    grep -qF "$need139" <<< "$SELECT139" || missing="$missing selectHost 体内缺「$need139」（R6 主机派生复位/重读）"
  done
  grep -qF '                sessionsLoading = false,' <<< "$SELECT139" || missing="$missing selectHost 没复位 sessionsLoading"
  grep -qF '                activeCwd = "",' <<< "$SELECT139" && missing="$missing selectHost 又清 state.activeCwd 为空（R6 应按主机重读）"
  grep -qF 'prefs.activeCwd = ""' <<< "$SELECT139" && missing="$missing selectHost 又清全局 prefs.activeCwd（按主机分域后切回 A 会丢）"
  grep -qF 'prefs.pendingModel = ""' <<< "$SELECT139" && missing="$missing selectHost 又清全局 prefs.pendingModel（同理会丢）"
  # REVIEW P1：草稿落盘必须先判旧激活主机仍在名单里（否则 deleteHost → selectHost 会用 A 的草稿表覆盖 B）
  grep -qF 'if (shouldFlushDraftsOnHostSwitch(_state.value.activeHostId, prefs.hosts)) {' <<< "$SELECT139" || missing="$missing selectHost 草稿落盘缺 shouldFlushDraftsOnHostSwitch 守卫（REVIEW P1）"
  grep -qE '^        prefs\.drafts = _drafts\.value$' <<< "$SELECT139" && missing="$missing selectHost 还在无条件 flush _drafts（REVIEW P1）"
fi
# HOST_SCOPED_RESETS 必须登记扩容项（源码门 HostSwitchTest 逐条阴性控制）
grep -qF '"recentCwds = scope.recentCwds",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 recentCwds（R6 直接根因）"
grep -qF '"activeCwd = scope.activeCwd",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 activeCwd"
grep -qF '"pathListing = PathListing()",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 pathListing"
grep -qF '"home = null",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 home"
grep -qF '"models = emptyList()",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 models"
grep -qF '"commands = emptyList()",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 commands"
grep -qF '"plugins = null",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 plugins"
grep -qF '"pendingModel = scope.pendingModel",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 pendingModel"
grep -qF '"readAt = scope.readAt",' "$SWITCH139" || missing="$missing HOST_SCOPED_RESETS 没登记 readAt"
# ④ rebuildForHost / listPathDir / 缓存世代
REBUILD139=$(awk '/private fun rebuildForHost\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
[ -n "$REBUILD139" ] || missing="$missing 抽不到 rebuildForHost 函数体"
if [ -n "$REBUILD139" ]; then
  for need139 in 'pathListingJob?.cancel()' 'pathListingSeq += 1' 'searchBackfillJob?.cancel()' 'commandsAt = 0L' \
                  'draftsSaveJob?.cancel()' '_drafts.value = prefs.drafts' 'return HostScopeSnapshot.read(prefs)'; do
    grep -qF "$need139" <<< "$REBUILD139" || missing="$missing rebuildForHost 缺「$need139」"
  done
fi
LISTDIR139=$(awk '/fun listPathDir\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
[ -n "$LISTDIR139" ] || missing="$missing 抽不到 listPathDir 函数体"
if [ -n "$LISTDIR139" ]; then
  grep -qF 'val epoch = hostEpoch' <<< "$LISTDIR139" || missing="$missing listPathDir 没记 hostEpoch（R6：切主机后 A 的在途响应会落进 B）"
  grep -qF 'if (seq != pathListingSeq || epoch != hostEpoch) return@launch' <<< "$LISTDIR139" || missing="$missing listPathDir 回包没按 seq+hostEpoch 双重作废"
fi
RM139=$(awk '/fun refreshModels\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
grep -qF 'if (models.isNotEmpty())' <<< "$RM139" && missing="$missing refreshModels 又只在 non-empty 时覆盖（B 拉空会留 A 的模型表）"
grep -qF '_state.update { it.copy(models = models) }' <<< "$RM139" || missing="$missing refreshModels 成功没照写 models（空表也要写）"
RC139=$(awk '/private fun refreshCommands\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
grep -qF 'if (epoch != hostEpoch) return@launch' <<< "$RC139" || missing="$missing refreshCommands 缺 hostEpoch 校验（A 的 slash 候选会盖到 B）"
RE139=$(awk '/fun refreshExtensions\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
grep -qF 'if (epoch != hostEpoch) return@launch' <<< "$RE139" || missing="$missing refreshExtensions 缺 hostEpoch 校验（A 的插件会画到 B）"
# ⑤ deleteHost 清干净
DEL139=$(awk '/fun deleteHost\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
[ -n "$DEL139" ] || missing="$missing 抽不到 deleteHost 函数体"
if [ -n "$DEL139" ]; then
  grep -qF 'prefs.clearHostData(id)' <<< "$DEL139" || missing="$missing deleteHost 没走 clearHostData（按主机 scoped 键会残留）"
  grep -qF 'clearHostCacheDirs(id)' <<< "$DEL139" || missing="$missing deleteHost 没清按主机缓存目录"
  grep -qF 'prefs.clearHostSecrets(id)' <<< "$DEL139" && missing="$missing deleteHost 还在只清凭据（scoped 记忆键会残留）"
  grep -qF 'prefs.activeCwd = ""' <<< "$DEL139" || missing="$missing deleteHost 零台分支没清 prefs.activeCwd"
  grep -qF 'stopGlobalSse()' <<< "$DEL139" || missing="$missing deleteHost 没断全局事件流"
  # REVIEW P2：删主机后内存草稿/附件里的被删 hostId 键按 s@/n@ 过滤清掉
  grep -qF 'withoutHostDraftKeys(_drafts.value, id)' <<< "$DEL139" || missing="$missing deleteHost 没清内存 _drafts 里的被删主机键（REVIEW P2）"
  grep -qF 'withoutHostDraftKeys(it.attachmentsByKey, id)' <<< "$DEL139" || missing="$missing deleteHost 没清内存 attachmentsByKey 里的被删主机键（REVIEW P2）"
fi
CHCD139=$(awk '/private fun clearHostCacheDirs\(/{b=1} b{print} b && /^    }$/{exit}' "$VM139")
grep -qF 'hostCacheDirPaths(app.filesDir, app.cacheDir, hostId)' <<< "$CHCD139" || missing="$missing clearHostCacheDirs 没用 hostCacheDirPaths（history-cache + hub-images）"
grep -qF 'dir.deleteRecursively()' <<< "$CHCD139" || missing="$missing clearHostCacheDirs 没真删目录"
# ⑥ 图片缓存按主机（D7）
grep -qF 'File(root, hubImageDirName(hostId))' "$IMG139" || missing="$missing HubImageStore 没按 hostId 分目录"
grep -qF 'hubImageMemKey(hostScopeId(app), hubPath, maxPx)' "$IMG139" || missing="$missing HubImageStore 内存键没带 hostId"
grep -qF 'root.listFiles()?.filter { it.isFile }?.forEach { it.delete() }' "$IMG139" || missing="$missing HubImageStore 没清旧扁平缓存（D7）"
grep -qF 'internal fun hubImageDirName(hostId: String): String = cacheHostDirName(hostId)' "$IMG139" || missing="$missing 缺纯函数 hubImageDirName"
# ⑦ 草稿键带 hostId（D5/D6）
grep -qF 'internal fun draftKeyOf(hostId: String?, sessionId: String?, activeCwd: String, cwd: String): String' "$DRAFTS139" || missing="$missing draftKeyOf 没带 hostId 参数（R6 D6）"
grep -qF 'internal fun draftKeyForHost(key: String, hostId: String?): String' "$DRAFTS139" || missing="$missing 缺 draftKeyForHost 纯函数"
grep -qF 'internal fun migrateDraftKeysForHost(' "$DRAFTS139" || missing="$missing 缺 migrateDraftKeysForHost 纯函数"
# REVIEW P1/P2 纯函数
grep -qF 'internal fun shouldFlushDraftsOnHostSwitch(oldHostId: String, hosts: List<HostProfile>): Boolean' "$DRAFTS139" || missing="$missing 缺 shouldFlushDraftsOnHostSwitch 纯函数（REVIEW P1）"
grep -qF 'internal fun <T> withoutHostDraftKeys(map: Map<String, T>, hostId: String): Map<String, T>' "$DRAFTS139" || missing="$missing 缺 withoutHostDraftKeys 纯函数（REVIEW P2）"
grep -qF 'draftKeyOf(st.activeHostId, st.currentId, st.activeCwd, prefs.cwd)' "$VM139" || missing="$missing ViewModel 草稿键没绑激活主机"
grep -qF 'draftKeyOf(st.activeHostId, st.currentId, st.activeCwd, st.cwd)' "$UI139" || missing="$missing Ui.kt 草稿键没绑激活主机"
grep -qF 'draftKeyOf(host, id, "", "")' "$VM139" || missing="$missing 删会话的附件键没带当前主机"
# ⑧ 单测在册
[ -f "$HUB_T139" ] || missing="$missing 缺 HostPrefsIsolationTest.kt"
if [ -f "$HUB_T139" ]; then
  for t139 in '双主机交替：A 写的最近路径与当前目录在 B 上读不到，切回 A 原值仍在' \
              '改主机地址 baseUrl 不换 scope 且 A 的记忆与置顶还在（键只看 hostId）' \
              '单主机时 legacy 全局键迁给首主机且可读，legacy 保留不删' \
              '加第二台主机后 legacy 不回落：B 读不到 A 时代的旧值（多主机不回落）' \
              '删主机清掉该 hostId 的全部 scoped 键，别的台与全局键与 legacy 一条不动' \
              'legacy drafts 迁首主机时键也改写（旧键 s- n- 加 hostId），legacy 原文保留' \
              'B 的本地路径联想不含 A 的最近路径与当前目录' \
              'deleteHost 后 selectHost 状态机：被删主机 A 的草稿表不覆盖幸存主机 B（REVIEW P1）'; do
    grep -qF "$t139" "$HUB_T139" || missing="$missing HostPrefsIsolationTest 缺「$t139」"
  done
  n_hub139=$(grep -c '@Test' "$HUB_T139")
  [ "${n_hub139:-0}" -ge 13 ] || missing="$missing HostPrefsIsolationTest @Test=$n_hub139<13"
fi
[ -f "$HUB_SCOPE_T139" ] || missing="$missing 缺 HostScopeTableTest.kt"
if [ -f "$HUB_SCOPE_T139" ]; then
  for t139 in 'Prefs 里每个裸读写键都必须在 PREF_SCOPE_TABLE 登记' \
              'HOST 键不许被裸读裸写（只能经 HostScopedPrefs）' \
              'listPathDir 的旧响应按 seq 与 hostEpoch 双重作废（A 在途不落 B）' \
              'refreshModels 空表也照写、commands 与 plugins 回包有世代校验' \
              'deleteHost 走 clearHostData 并清按主机的磁盘缓存目录' \
              'draftKeyOf 带 hostId 参数且 ViewModel 传入 activeHostId'; do
    grep -qF "$t139" "$HUB_SCOPE_T139" || missing="$missing HostScopeTableTest 缺「$t139」"
  done
  n_scope139=$(grep -c '@Test' "$HUB_SCOPE_T139")
  [ "${n_scope139:-0}" -ge 10 ] || missing="$missing HostScopeTableTest @Test=$n_scope139<10"
fi
grep -qF 'R6 草稿键带主机维度' "$HUB_TESTS/DraftKeyTest.kt" || missing="$missing DraftKeyTest 缺 R6 hostId 键形用例"
grep -qF 'R6 旧草稿键迁移到首主机且幂等' "$HUB_TESTS/DraftKeyTest.kt" || missing="$missing DraftKeyTest 缺 R6 迁移用例"
if [ -z "$missing" ]; then
  pass "#139 user-todo-20261222 R6 安卓按主机隔离（统一落点 HostPrefs.kt：PREF_SCOPE_TABLE 禁裸键 + HostScopedPrefs 统一分域/legacy 迁首主机/多主机不回落/clearHost；Prefs 把 recentCwds/activeCwd/pinned*/workspaceGroups/collapsedWorkspaces/drafts/readAt/processFolded/pendingModel 全部 scoped；selectHost 走 rebuildForHost + HOST_SCOPED_RESETS 扩容（含 home/pathListing/models/commands/plugins/reach*/admin*/marks/share*/fileBrowser*）且不再清全局 activeCwd/pendingModel；listPathDir 按 seq+hostEpoch 作废；refreshModels 空表照写 + commands/plugins 世代校验；deleteHost 走 clearHostData + clearHostCacheDirs；HubImageStore 按 hostId 分目录+内存键且清旧扁平层；draftKeyOf 带 hostId；HostPrefsIsolationTest $n_hub139 条 / HostScopeTableTest $n_scope139 条 / DraftKeyTest R6 用例在册）"
else
  fail "#139 安卓按主机隔离缺:$missing"
fi

# ---------- #140 B-37 双端摘录图片分享卡片（统一意图/排版） + 安卓内联选择 ----------
missing=""
SC_KT="$REPO/app/src/main/java/dev/pi/hub/ShareCard.kt"
SC_RENDER="$REPO/app/src/main/java/dev/pi/hub/ShareCardRender.kt"
SC_TEST="$HUB_TESTS/ShareCardTest.kt"
[ -f "$SC_KT" ] || missing="$missing 缺 ShareCard.kt"
[ -f "$SC_RENDER" ] || missing="$missing 缺 ShareCardRender.kt"
[ -f "$SC_TEST" ] || missing="$missing 缺 ShareCardTest.kt"
for n140 in 'internal fun shareCardExcerpt(' 'internal fun shareCardModel(' 'internal fun shareCardLayout(' 'SHARE_CARD_MAX_CHARS'; do
  grep -qF "$n140" "$SC_KT" || missing="$missing ShareCard.kt 缺 $n140"
done
for n140r in 'renderShareCardBitmap(' 'shareCardModel(' 'shareCardLayout()' 'StaticLayout.Builder.obtain' 'Intent.ACTION_SEND' 'image/png' 'MediaStore.Images.Media.EXTERNAL_CONTENT_URI' 'shareCard.saveImage' 'shareCard.share' 'shareCard.excerptDate' 'shareCard.disclaimer'; do
  grep -qF "$n140r" "$SC_RENDER" || missing="$missing ShareCardRender.kt 缺 $n140r"
done
for k140 in 'shareCard.title' 'shareCard.copy' 'shareCard.selectAll' 'shareCard.share' 'shareCard.saveImage' 'shareCard.excerptDate' 'shareCard.disclaimer' 'shareCard.saved' 'shareCard.saveFailed' 'shareCard.shareFailed' 'shareCard.barAria'; do
  grep -qF "\"$k140\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k140"
  grep -qF "\"$k140\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k140"
done
[ -f "$HUB_TESTS/../resources/intents-fixtures.json" ] || true
FIX140="$REPO/app/src/test/resources/intents-fixtures.json"
grep -qF '"share-card-basic"' "$FIX140" || missing="$missing intents-fixtures.json 缺 share-card-basic"
grep -qF '"share-card-layout"' "$FIX140" || missing="$missing intents-fixtures.json 缺 share-card-layout"
if [ -f "$SC_TEST" ]; then
  n_sc140=$(grep -c '@Test' "$SC_TEST")
  [ "${n_sc140:-0}" -ge 5 ] || missing="$missing ShareCardTest @Test=$n_sc140<5"
  for t140 in 'shareCardModel' 'shareCardLayout' 'renderShareCardBitmap' 'shareCard.disclaimer'; do
    grep -qF "$t140" "$SC_TEST" || missing="$missing ShareCardTest 缺 $t140 用例"
  done
else
  missing="$missing 缺 ShareCardTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#140 B-37 摘录图片分享卡片（统一意图/排版）：ShareCard.kt 纯模型（shareCardExcerpt/shareCardModel/shareCardLayout 1200 字截断/统一常量）；ShareCardRender.kt Canvas/StaticLayout 深色引用卡片（品牌/引号/正文/摘录日期/AI 声明）+ FileProvider 分享 PNG + MediaStore 保存图片 + 底部预览弹层（分享/保存）；Ui 内联选择态 SelectionContainer + 自定义 TextToolbar 复制/全选/分享，替代旧 SelectableTextDialog；shareCard.* 双表 11 键；夹具 share-card-* + ShareCardTest $n_sc140 条"
else
  fail "#140 摘录图片分享卡片缺:$missing"
fi

# ---------- #141 user-todo-20261222 R5 消息意外终止/错误收尾（空正文 error/aborted 终态行 + 双端展示） ----------
missing=""
API141="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
LFP141="$REPO/app/src/main/java/dev/pi/hub/LiveFramePlan.kt"
VM141="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
UI141="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
grep -qF 'val stopReason: String? = null' "$API141" || missing="$missing ChatMessage 缺 stopReason"
grep -qF 'val errorMessage: String? = null' "$API141" || missing="$missing ChatMessage 缺 errorMessage"
grep -qF 'stopReason = m.optStringOrNull("stopReason")' "$API141" || missing="$missing parseHistoryMessages 没读 stopReason"
grep -qF 'errorMessage = m.optStringOrNull("errorMessage")' "$API141" || missing="$missing parseHistoryMessages 没读 errorMessage"
grep -qF 'rows.none { it.role == "assistant" } && hasTerminationNotice(assistant)' "$API141" || missing="$missing historyAssistantRows 缺空正文终态承接行"
grep -qF 'internal fun hasTerminationNotice(' "$API141" || missing="$missing 缺 hasTerminationNotice 纯函数"
grep -qF 'val stopReason: String? = null' "$LFP141" || missing="$missing LiveFrame 缺 stopReason"
grep -qF 'val errorMessage: String? = null' "$LFP141" || missing="$missing LiveFrame 缺 errorMessage"
grep -qF 'val terminal = isTerminationStop(f.stopReason) || !f.errorMessage.isNullOrBlank()' "$LFP141" || missing="$missing planLiveFrame 空正文终态未新建行"
grep -qF 'msg.role == "assistant" && msg.text.isBlank() && hasTerminationNotice(msg)' "$VM141" || missing="$missing buildDisplayItems 终态空正文未保持 Single"
grep -qF 'internal fun terminationNoticeText(' "$VM141" || missing="$missing 缺 terminationNoticeText 纯函数"
grep -qF 'val termNotice = terminationNoticeText(view)' "$UI141" || missing="$missing Ui assistant 分支没渲染终止条"
for k141 in 'ui.terminationAborted' 'ui.terminationAbortedNoMessage' 'ui.terminationError' 'ui.terminationErrorNoMessage' 'ui.terminationLength' 'ui.terminationLengthDetail'; do
  grep -qF "\"$k141\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k141"
  grep -qF "\"$k141\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k141"
done
for t141 in 'R5 空正文 error 也产出终态行' 'R5 tool-only 末尾追加承接行' 'R5 阴性控制_删掉空正文终态特判必红'; do
  grep -qF "$t141" "$HUB_TESTS/HistoryBlocksTest.kt" || missing="$missing HistoryBlocksTest 缺 $t141"
done
for t141 in 'R5 空正文 error 的 assistant_message 也新建行并带 errorMessage' 'R5 阴性控制_删掉空正文终态特判必红'; do
  grep -qF "$t141" "$HUB_TESTS/LiveFramePlanTest.kt" || missing="$missing LiveFramePlanTest 缺 $t141"
done
for t141 in 'R5 空正文 error assistant 保持 Single 不折进 Process' 'R5 tool-only 轮次 + 终态承接行'; do
  grep -qF "$t141" "$HUB_TESTS/ProcessGroupTest.kt" || missing="$missing ProcessGroupTest 缺 $t141"
done
grep -qF 'R5 终止条文案两表齐全且原文逐字保留' "$HUB_TESTS/StringsTest.kt" || missing="$missing StringsTest 缺 R5 终止条用例"
if [ -z "$missing" ]; then
  pass "#141 user-todo-20261222 R5 消息意外终止/错误收尾：Api.kt ChatMessage stopReason/errorMessage + parseHistoryMessages 读取 + historyAssistantRows 空正文 error/aborted 终态行（tool-only 末尾承接）；LiveFrame/LiveFramePlan/liveFrameOf 透传（空正文终态新建行）；buildDisplayItems 终态空正文保持 Single；Ui.kt 正文条件外 terminationNoticeText；ui.termination* 双表 6 键；HistoryBlocksTest/LiveFramePlanTest/ProcessGroupTest/StringsTest 正控+阴控在册"
else
  fail "#141 意外终止/错误收尾缺:$missing"
fi

# ---------- #142 user-todo-20261222 R7 安卓地址测速按 (hostId,address) 更新最新值 ----------
missing=""
AP142="$REPO/app/src/main/java/dev/pi/hub/AddressPick.kt"
VM142="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
SET142="$REPO/app/src/main/java/dev/pi/hub/Settings.kt"
TEST142="$HUB_TESTS/AddressProbesTest.kt"
for fn142 in 'internal fun probeUrlKey(url: String): String' \
             'internal fun mergeAddressProbes(existing: List<AddressProbe>, fresh: List<AddressProbe>): List<AddressProbe>' \
             'internal fun mergeHostProbes(' \
             'internal fun hostProbes(' \
             'internal fun removeHostAddressProbes('; do
  grep -qF "$fn142" "$AP142" || missing="$missing AddressPick.kt 缺 $fn142"
done
grep -qF 'val probesByHost: Map<String, List<AddressProbe>> = emptyMap(),' "$VM142" || missing="$missing UiState 缺 probesByHost（按 hostId 存结果）"
grep -qF 'probes = hostProbes(_state.value.probesByHost, host.id),' "$VM142" || missing="$missing detailFor 没按 host 读 probesByHost（刷新/重进会读旧值）"
grep -qF 'if (isActive) _state.value.addressProbes else emptyList()' "$VM142" && missing="$missing detailFor 仍只借激活主机 addressProbes（旧值根因）"
PROBE142A=$(awk '/fun probeAllAddresses\(/{b=1} b{print} b && /^    }$/{exit}' "$VM142")
grep -qF 'val byHost = mergeHostProbes(st.probesByHost, st.activeHostId, probes)' <<< "$PROBE142A" || missing="$missing probeAllAddresses 没按 (hostId,address) 合并"
grep -qF 'addressProbes = merged,' <<< "$PROBE142A" || missing="$missing probeAllAddresses 没同步激活主机 addressProbes"
PROBE142D=$(awk '/fun probeDetailAddresses\(/{b=1} b{print} b && /^    }$/{exit}' "$VM142")
grep -qF 'val byHost = mergeHostProbes(st.probesByHost, id, probes)' <<< "$PROBE142D" || missing="$missing probeDetailAddresses 没写回 probesByHost（旧根因：只写 hostDetail.probes）"
grep -qF 'probesByHost = byHost,' <<< "$PROBE142D" || missing="$missing probeDetailAddresses 没写 probesByHost"
grep -qF 'addressProbes = if (id == st.activeHostId) merged else st.addressProbes,' <<< "$PROBE142D" || missing="$missing probeDetailAddresses 没同步激活主机 addressProbes"
grep -qF 'hostDetail = st.hostDetail?.takeIf { d -> d.hostId == id }?.copy(probing = false, probes = merged) ?: st.hostDetail,' <<< "$PROBE142D" || missing="$missing probeDetailAddresses 没按 hostId 写回合并后的 detail.probes"
grep -qF 'addressProbes = hostProbes(it.probesByHost, id),' "$VM142" || missing="$missing selectHost 没按新主机取 probesByHost（切主机读旧/空值）"
grep -qF 'probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(old)),' "$VM142" || missing="$missing 编辑地址没清旧地址键"
grep -qF 'probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(url)),' "$VM142" || missing="$missing 删除地址没清旧地址键"
grep -qF 'probesByHost = if (it.activeHostId.isBlank()) it.probesByHost else it.probesByHost - it.activeHostId,' "$VM142" || missing="$missing setDefaultPort 没清该主机旧测速键"
DEL142=$(awk '/fun deleteHost\(id: String\)/{b=1} b{print} b && /^    }$/{exit}' "$VM142")
grep -qF 'probesByHost = it.probesByHost - id,' <<< "$DEL142" || missing="$missing deleteHost 没清被删主机的 probesByHost"
grep -qF 'probesByHost = emptyMap(),' <<< "$DEL142" || missing="$missing deleteHost 零台分支没清空 probesByHost"
grep -qF 'addressProbes = emptyList(),' <<< "$DEL142" || missing="$missing deleteHost 零台分支没清空 addressProbes"
grep -qF 'detail.probes' "$SET142" || missing="$missing UI 没读 detail.probes"
grep -qF '.firstOrNull { normalizeBaseUrl(it.url) == normalizeBaseUrl(addr) }' "$SET142" || missing="$missing UI 行内测速徽标没按地址取结果"
[ -f "$TEST142" ] || missing="$missing 缺 AddressProbesTest.kt"
if [ -f "$TEST142" ]; then
  for t142 in 'sameHostSequentialProbesKeepEachAddressLatest' \
              'negativeControl_reprobeDoesNotKeepStaleLatency' \
              'normalizedAddressKeyReplacesInsteadOfDuplicating' \
              'hostSwitchAndRefreshReadEachHostOwnLatestOnly' \
              'reProbeSameHostAfterSwitchUpdatesOnlyThatHostAddress' \
              'blankHostIdDoesNotCreateOrphanProbeEntry' \
              'removedAddressProbeDroppedWithoutTouchingOtherAddressOrHost'; do
    grep -qF "$t142" "$TEST142" || missing="$missing AddressProbesTest 缺 $t142"
  done
  n142=$(grep -c '@Test' "$TEST142")
  [ "${n142:-0}" -ge 7 ] || missing="$missing AddressProbesTest @Test=$n142<7"
fi
if [ -z "$missing" ]; then
  pass "#142 user-todo-20261222 R7 地址测速旧值：唯一真源 probesByHost(hostId→规范化地址→最新 AddressProbe)，mergeAddressProbes/mergeHostProbes 按地址覆盖不整体覆盖、normalize 去重；probeAll/probeDetail 合并写回并同步 detail.probes；detailFor/selectHost 按 host 读取；删改地址清旧键；AddressProbesTest $n142 条正控+阴控"
else
  fail "#142 地址测速旧值修复缺:$missing"
fi

# ---------- #143 user-todo-20261222 R8 远程更新同版本幂等（不重装/重启，直接提示） ----------
missing=""
ADMIN143="$REPO/app/src/main/java/dev/pi/hub/AdminPoll.kt"
VM143="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
ADMINTEST143="$HUB_TESTS/AdminPollTest.kt"
grep -qF 'internal enum class ServerUpdateAction { Update, AlreadyCurrent, Downgrade, Unknown }' "$ADMIN143" || missing="$missing AdminPoll.kt 缺 ServerUpdateAction"
grep -qF 'internal fun serverUpdateDecision(current: String?, latest: String?): ServerUpdateAction' "$ADMIN143" || missing="$missing AdminPoll.kt 缺 serverUpdateDecision 纯函数"
grep -qF 'cmp == 0 -> ServerUpdateAction.AlreadyCurrent' "$ADMIN143" || missing="$missing serverUpdateDecision 没把同版本判 AlreadyCurrent"
grep -qF 'cmp < 0 -> ServerUpdateAction.Downgrade' "$ADMIN143" || missing="$missing serverUpdateDecision 没区分降级"
UP143=$(awk '/fun updateHubFor\(/{b=1} b{print} b && /^    }$/{exit}' "$VM143")
[ -n "$UP143" ] || missing="$missing 抽不到 updateHubFor 函数体"
grep -qF 'when (serverUpdateDecision(serverChannel?.current, serverChannel?.latest)) {' <<< "$UP143" || missing="$missing updateHubFor 没做版本闸门（同版本仍会 POST 更新）"
grep -qF 'ServerUpdateAction.AlreadyCurrent ->' <<< "$UP143" || missing="$missing updateHubFor 没处理 AlreadyCurrent 直接返回"
grep -qF 'admin.update.alreadyCurrent' <<< "$UP143" || missing="$missing updateHubFor 同版本没给提示文案键"
grep -qF 'ServerUpdateAction.Downgrade ->' <<< "$UP143" || missing="$missing updateHubFor 没区分降级分支"
grep -qF 'admin.update.downgradeSkipped' <<< "$UP143" || missing="$missing updateHubFor 降级没给提示文案键"
pos143_dec=$(grep -bo 'when (serverUpdateDecision(serverChannel?.current, serverChannel?.latest)) {' <<< "$UP143" | head -1 | cut -d: -f1)
pos143_upd=$(grep -bo 'target.adminUpdate(' <<< "$UP143" | head -1 | cut -d: -f1)
if [ -z "$pos143_dec" ] || [ -z "$pos143_upd" ]; then
  missing="$missing updateHubFor 缺闸门或 adminUpdate 调用点"
elif [ "$pos143_dec" -ge "$pos143_upd" ]; then
  missing="$missing updateHubFor 版本闸门不在 adminUpdate 之前（同版本仍会调用安装/重启）"
fi
for k143 in 'admin.update.alreadyCurrent' 'admin.update.downgradeSkipped'; do
  grep -qF "\"$k143\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k143"
  grep -qF "\"$k143\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k143"
done
for t143 in 'serverUpdateDecisionSameVersionIsAlreadyCurrent' \
            'serverUpdateDecisionDistinguishesUpdateDowngradeAndUnknown' \
            'serverUpdateDecisionTreatsPrereleaseAsDifferentVersion' \
            'adminUpdateAlreadyCurrentNoticeIsBilingualSameKey'; do
  grep -qF "$t143" "$ADMINTEST143" || missing="$missing AdminPollTest 缺 $t143"
done
if [ -z "$missing" ]; then
  pass "#143 user-todo-20261222 R8 远程更新同版本幂等：updateHubFor 先查目标 /v1/update 的 server.current/latest（serverUpdateDecision 纯函数）：同版本→admin.update.alreadyCurrent 提示并 return@launch（不 POST /v1/admin/update、不装/不重启）；降级→distinct 提示跳过；不同/未知→原流程；双表同键 + AdminPollTest 4 用例在册"
else
  fail "#143 远程更新同版本幂等缺:$missing"
fi

# ---------- #144 user-todo-20261222 R9 用户消息进入对话区即注册 entryId（已发送未响应也可编辑/回退，D1） ----------
#   口径（LANE-user-message-rewind-edit D1-D5 + USER-MESSAGE-ENTRY-RESEARCH §4.4/§5/§6）：
#   ① Api.kt：`user_message` 帧 additive `entryId` → confirmUserEcho/mergeUserEcho 可选 entryId 立即写进
#      现有/新 user 行（旧调用默认 null 兼容）；ChatMessage.live 标记实时行；纯函数 needsLiveUserEntryIds /
#      planLiveUserEntryIds（按 trim 正文 + 从后往前把最新 history user 的 entryId 配回 live 无 id 行，
#      不覆盖已有 id / 不给历史或队列伪造）；
#   ② ViewModel.kt：EVENT_USER_MESSAGE 取 `e.optStringOrNull("entryId")` 传给 confirm/merge；settled 收口与
#      点击编辑/回退前按需拉最新一页 history（limit=HISTORY_PAGE）对账（有 id 零请求）；
#      D1：startEditMessage / rewindToEntry / editAndResend 流式中先 abortAndAwaitSettled（abort 端点 → 轮询等
#      非 streaming）再开编辑器 / 发 `/tree`，abort 失败用 rewind.confirmBusy 诚实提示；
#   ③ RewindPoints.kt：RewindConfirmAction 去 BLOCKED（{DISABLED, CONFIRM}）+ RewindConfirmPlan.abortFirst；
#      EditResendMode 去 DISABLED + EditResendPlan.abortFirst（流式不再死拒）；
#   ④ 阴控（已由 UserEntryIdTest 钉住，删传递/删 abort 等待/不配 live/覆盖已有 id/伪造历史 必红）：
#      删 confirm/merge 的 entryId 实参或 applyEvent 不读 entryId、rewindToEntry/editAndResend 去掉
#      abortAndAwaitSettled 或把它挪到 /tree 之后、abortAndAwaitSettled 不打 abort 端点或不轮询 streaming
#      ⇒ UserEntryIdTest 必红；planLiveUserEntryIds 不配 live 行/覆盖已有 id/给 live=false 配
#      ⇒ UserEntryIdTest 必红。
missing=""
API144="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
VM144="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
RWP144="$REPO/app/src/main/java/dev/pi/hub/RewindPoints.kt"
UEI144="$HUB_TESTS/UserEntryIdTest.kt"
# ① Api.kt：entryId additive 写进 user 行 + 降级对账纯函数
for need144 in 'internal fun echoEntryId(' 'internal fun needsLiveUserEntryIds(' 'internal fun planLiveUserEntryIds(' \
               'val live: Boolean = false,' 'entryId = echoEntryId(entryId) ?: msg.entryId' \
               'entryId: String? = null,'; do
  grep -qF "$need144" "$API144" || missing="$missing Api.kt 缺 $need144"
done
# mergeUserEcho 新增行写 entryId 且标 live（旧服务端降级对账只认 live）
MERGE144=$(awk '/^internal fun mergeUserEcho\(/{b=1} b{print} b && /^}$/{exit}' "$API144")
[ -n "$MERGE144" ] || missing="$missing 抽不到 mergeUserEcho 函数体"
grep -qF 'entryId = echoEntryId(entryId),' <<< "$MERGE144" || missing="$missing mergeUserEcho 新增行没写 entryId"
grep -qF 'live = true,' <<< "$MERGE144" || missing="$missing mergeUserEcho 新增行没标 live"
# ② RewindPoints.kt：D1 不再 blocked，改标 abortFirst
for need144 in 'internal enum class RewindConfirmAction { DISABLED, CONFIRM }' \
               'val abortFirst: Boolean = false,' 'abortFirst = streaming && !attachRewind,'; do
  grep -qF "$need144" "$RWP144" || missing="$missing RewindPoints.kt 缺 $need144"
done
# ③ ViewModel.kt：user_message 帧 entryId → confirm/merge；settled/点击前按需对账；D1 abort→settled→/tree
VM_USERMSG144=$(awk '/ProtocolConst.EVENT_USER_MESSAGE ->/{b=1} b{print} b && /ProtocolConst.EVENT_ASSISTANT_START ->/{exit}' "$VM144")
[ -n "$VM_USERMSG144" ] || missing="$missing 抽不到 applyEvent 的 EVENT_USER_MESSAGE 分支"
grep -qF 'val entryId = e.optStringOrNull("entryId")' <<< "$VM_USERMSG144" || missing="$missing EVENT_USER_MESSAGE 没读帧里的 entryId"
grep -qF 'confirmUserEcho(old, text, echo.tsMs, sentAttachments, evAttachments, entryId)' <<< "$VM_USERMSG144" || missing="$missing confirmUserEcho 没收到帧里 entryId"
grep -qF 'mergeUserEcho(before, text, nextKey.incrementAndGet(), sentAttachments, evAttachments, entryId)' <<< "$VM_USERMSG144" || missing="$missing mergeUserEcho 没收到帧里 entryId"
grep -qF 'private suspend fun reconcileLiveUserEntryIds(): Int {' "$VM144" || missing="$missing ViewModel 缺 reconcileLiveUserEntryIds"
REC144=$(awk '/private suspend fun reconcileLiveUserEntryIds\(\): Int \{/{b=1} b{print} b && /^    }$/{exit}' "$VM144")
grep -qF 'if (!needsLiveUserEntryIds(_state.value.messages)) return 0' <<< "$REC144" || missing="$missing 对账没先按 needsLiveUserEntryIds 短路（有 id 仍拉）"
grep -qF 'historyPage(id, limit = HISTORY_PAGE)' <<< "$REC144" || missing="$missing 对账没拉最新一页（limit=HISTORY_PAGE）"
grep -qF 'planLiveUserEntryIds(cur.messages, page.messages)' <<< "$REC144" || missing="$missing 对账没走 planLiveUserEntryIds 纯函数"
for bad144 in 'queueSteering' 'queueFollowUp' 'queueItems' 'queuedAttachments' 'sentAttachments'; do
  grep -qF "$bad144" <<< "$REC144" && missing="$missing 对账动了 $bad144（队列/附件另账）"
done
grep -qF 'if (needsLiveUserEntryIds(_state.value.messages)) {' "$VM144" || missing="$missing settled 收口没按需对账"
grep -qF 'private suspend fun abortAndAwaitSettled(id: String): Boolean {' "$VM144" || missing="$missing ViewModel 缺 abortAndAwaitSettled"
ABRT144=$(awk '/private suspend fun abortAndAwaitSettled\(id: String\): Boolean \{/{b=1} b{print} b && /^    }$/{exit}' "$VM144")
grep -qF 'ensureApi().abort(id)' <<< "$ABRT144" || missing="$missing abortAndAwaitSettled 没打 abort 端点"
grep -qF 'while (_state.value.streaming)' <<< "$ABRT144" || missing="$missing abortAndAwaitSettled 没等非 streaming/settled"
RW144=$(awk '/^    fun rewindToEntry\(/{b=1} b{print} b && /^    }$/{exit}' "$VM144" 2>/dev/null)
pos_abort144=$(grep -bo 'abortAndAwaitSettled(id)' <<< "$RW144" | head -1 | cut -d: -f1)
pos_tree144=$(grep -bo 'runNativeCommand(id, rewindCommandText(target))' <<< "$RW144" | head -1 | cut -d: -f1)
if [ -z "$pos_abort144" ] || [ -z "$pos_tree144" ] || [ "$pos_abort144" -ge "$pos_tree144" ]; then
  missing="$missing rewindToEntry 的 abort 等待不在 /tree 之前（D1）"
fi
ED144=$(vm_fn_body editAndResend)
pos_abort144e=$(grep -bo 'abortAndAwaitSettled(id)' <<< "$ED144" | head -1 | cut -d: -f1)
pos_tree144e=$(grep -bo 'runNativeCommand(id, editRewindCommand(targetEntryId))' <<< "$ED144" | head -1 | cut -d: -f1)
if [ -z "$pos_abort144e" ] || [ -z "$pos_tree144e" ] || [ "$pos_abort144e" -ge "$pos_tree144e" ]; then
  missing="$missing editAndResend 的 abort 等待不在 /tree 之前（D1）"
fi
SE144=$(awk '/^    fun startEditMessage\(msg: ChatMessage\)/{b=1} b{print} b && /^    }$/{exit}' "$VM144" 2>/dev/null)
grep -qF 'abortAndAwaitSettled(' <<< "$SE144" || missing="$missing startEditMessage 流式中没先 abort"
grep -qF 'reconcileLiveUserEntryIds()' <<< "$SE144" || missing="$missing startEditMessage 没按需对账"
grep -qF 'rewind.confirmBusy' <<< "$SE144" || missing="$missing startEditMessage abort 失败没诚实提示"
grep -qF 'internal enum class EditResendMode { REWIND, NOT_SUPPORTED }' "$VM144" || missing="$missing EditResendMode 仍带 DISABLED（流式死拒未去）"
grep -qF 'abortFirst = streaming && !rewound' "$VM144" || missing="$missing editResendPlan 没在流式下标 abortFirst"
# ④ 单测在册（正控 + 阴控）
if [ -f "$UEI144" ]; then
  n_uei144=$(grep -c '@Test' "$UEI144")
  [ "${n_uei144:-0}" -ge 15 ] || missing="$missing UserEntryIdTest @Test=$n_uei144<15"
  for t144 in 'confirmUserEcho 写入事件 entryId' 'mergeUserEcho 新增行与重复帧都写 entryId' \
              'VM 源码锚点：user_message 的 entryId 传进 confirm 与 merge' \
              'planLiveUserEntryIds 按 trim 正文把最新 history user 的 entryId 配回 live 无 id 行' \
              'planLiveUserEntryIds 同文本多条按新配新倒序消费' \
              'planLiveUserEntryIds 不覆盖已有 id、不给非 live 的历史行补' \
              'planLiveUserEntryIds 空文本纯附件不配对且没配上返回原实例' \
              'needsLiveUserEntryIds 只在 live 无 id 的 user 行才请求' \
              '历史尾条没有 assistant 的 user 行保留 entryId' \
              '无响应的 live user 行带 entryId 后可编辑可回退' \
              'D1：流式中回退先 abort 等 settled 再 tree' \
              'D1：流式中开始编辑先 abort 等 settled 再开编辑器' \
              '正常响应队列 attach 不回归'; do
    grep -qF "$t144" "$UEI144" || missing="$missing UserEntryIdTest 缺「$t144」用例"
  done
else
  missing="$missing 缺 UserEntryIdTest.kt"
fi
grep -qF 'rewindConfirmPlan 全部状态与文案键同 web（D1：流式走 abortFirst，不再 blocked）' "$HUB_TESTS/RewindPointsTest.kt" || missing="$missing RewindPointsTest 没把流式拒绝改为 abortFirst"
if [ -z "$missing" ]; then
  pass "#144 user-todo-20261222 R9 用户消息即注册 entryId（已发未响应也可编辑/回退 + D1 abort→settled→/tree）：Api.kt confirmUserEcho/mergeUserEcho 可选 entryId 写进 user 行（旧调用默认 null 兼容）+ ChatMessage.live + needsLiveUserEntryIds/planLiveUserEntryIds 降级对账纯函数（不覆盖已有 id/不伪造历史/不碰队列）；VM EVENT_USER_MESSAGE 读 additive entryId、settled 与点击前按需拉最新一页 history（有 id 零请求）、startEditMessage/rewindToEntry/editAndResend 流式中 abortAndAwaitSettled 后再 /tree（abort 失败 rewind.confirmBusy 诚实提示）；RewindPoints 去 BLOCKED + abortFirst、EditResendMode 去 DISABLED + EditResendPlan.abortFirst；UserEntryIdTest $n_uei144 条正控+阴控"
else
  fail "#144 用户消息 entryId/回退编辑 D1 缺:$missing"
fi

# ---------- #145 2026-12-22 用户补单：别台 home 旧缓存裁剪（R10）+ 安卓远程选文件夹 + 队列按钮文案 ----------
#   ① 用户反馈：同一主机档案换机器/用户名（/home/xuqianhui -> /home/xuqianhui1001）后旧路径仍被联想/工作区带入
#      ⇒ WorkspacePaths.kt 纯函数 homeRootOf/isForeignHomePath/pruneForeignHomePaths/Set/Groups；
#      ViewModel.refreshHome 收到服务端 home 后 pruneForeignHomeCaches（清 workspaces/recentCwds/knownCwds/
#      pinnedWorkspaces/workspaceGroups/hidden/collapsed/foreign cwd/activeCwd）；orderWorkspaces 与 Ui.pathSources
#      双保险过滤别台 home 路径；WorkspacePathsTest 新用例在册（正控 + 不误删 /srv、/tmp、~/、当前 home 路径）；
#   ② 安卓远程浏览服务器主机目录（对齐 web #cwd-picker-modal）：PathField 增加「选择文件夹」按钮 →
#      FolderPickerDialog（复用 vm.listPathDir/st.pathListing，/v1/workspace?path=&list=1；Up/Home/子目录逐级/
#      选择此文件夹/空态/失败/不支持/≥40dp）；GroupDirPicker.folderPickerStartPath 纯函数；双表 5 个 cwdPicker.* 键；
#   ③ 输入栏排队按钮文案「排队」→「队列」（避免与插队/排队模式键重名）：zh-CN queue.label/labelCount；
#      QueueOpsTest 期望同步；StringsTest 的 composer.panel.queue（模式键）仍为「排队」不变。
missing=""
WP145="$REPO/app/src/main/java/dev/pi/hub/WorkspacePaths.kt"
VM145="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
UI145="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
GDP145="$REPO/app/src/main/java/dev/pi/hub/GroupDirPicker.kt"
for fn145 in 'internal fun homeRootOf(' 'internal fun isForeignHomePath(' 'internal fun pruneForeignHomePaths(' \
             'internal fun pruneForeignHomeSet(' 'internal fun pruneForeignHomeGroups('; do
  grep -qF "$fn145" "$WP145" || missing="$missing WorkspacePaths.kt 缺 $fn145"
done
grep -qF 'private fun pruneForeignHomeCaches(home: String)' "$VM145" || missing="$missing ViewModel 缺 pruneForeignHomeCaches"
grep -qF 'pruneForeignHomeCaches(home)' "$VM145" || missing="$missing refreshHome 没调用 pruneForeignHomeCaches"
grep -qF 'isForeignHomePath(path, home)' "$VM145" || missing="$missing orderWorkspaces 没过滤别台 home 路径"
grep -qF 'isForeignHomePath(it, st.home)' "$UI145" || missing="$missing pathSources 没过滤别台 home 路径"
grep -qF 'internal fun folderPickerStartPath(' "$GDP145" || missing="$missing GroupDirPicker 缺 folderPickerStartPath"
grep -qF 'private fun FolderPickerDialog(' "$UI145" || missing="$missing Ui 缺 FolderPickerDialog"
grep -qF 'FolderPickerDialog(' "$UI145" || missing="$missing PathField 没接线 FolderPickerDialog"
for k145 in 'cwdPicker.browse' 'cwdPicker.title' 'cwdPicker.select' 'cwdPicker.empty' 'cwdPicker.loadFailed'; do
  grep -qF "\"$k145\" to" "$STRINGS_ZH_KT" || missing="$missing StringsZhCn 缺 $k145"
  grep -qF "\"$k145\" to" "$STRINGS_EN_KT" || missing="$missing StringsEn 缺 $k145"
done
grep -qF '"cwdPicker.browse" to "选择文件夹"' "$STRINGS_ZH_KT" || missing="$missing zh 选择文件夹键值不符"
grep -qF '"queue.label" to "队列"' "$STRINGS_ZH_KT" || missing="$missing zh queue.label 未改为队列"
grep -qF '"queue.labelCount" to "队列 {n}"' "$STRINGS_ZH_KT" || missing="$missing zh queue.labelCount 未改为队列 {n}"
grep -qF '"composer.panel.queue" to "排队"' "$STRINGS_ZH_KT" || missing="$missing 模式键 composer.panel.queue 不应被改"
grep -qF 'assertEquals("队列 1", queueBadgeText(1))' "$HUB_TESTS/QueueOpsTest.kt" || missing="$missing QueueOpsTest 徽标期望未同步队列"
for t145 in '别台 home 路径识别' '分组与集合同口径裁剪别台 home 路径' '单选文件夹选择器起步路径'; do
  grep -qF "$t145" "$HUB_TESTS/WorkspacePathsTest.kt" || missing="$missing WorkspacePathsTest 缺「$t145」"
done
if [ -z "$missing" ]; then
  pass "#145 2026-12-22 用户补单：别台 home 旧缓存裁剪（WorkspacePaths.kt 纯函数 + refreshHome prune + orderWorkspaces/pathSources 过滤 + WorkspacePathsTest 3 新增用例）+ 安卓远程文件夹选择器（PathField 选择文件夹 → FolderPickerDialog 复用 listPathDir/PathListing，Up/Home/逐级/选择/空态/失败/≥40dp，cwdPicker.* 双表 5 键）+ 排队徽标文案改「队列 / 队列 {n}」（模式键仍「排队」，QueueOpsTest 同步）"
else
  fail "#145 用户补单缺:$missing"
fi

# ---------- #146 2026-12-23 用户补单二：队列 followUp 残留 + 抽屉顶栏抽搐 + 会话缓存/回放旧值 ----------
#   ① 队列 followUp 残留：服务端 queue-shadow.mjs 记录 lastQueueRemoved 守卫（同文本 steer+followUp 时
#      user_message 不误删仍在队列的 followUp）+ deliveryTextMatches 覆盖 pi 带图 hints；recordQueueUserText 记 kind；
#      pi-session #holdUserMessage 不丢旧 hold 的 heldRecs；安卓 QueueOps.kt 同口径 hints 匹配 + resetVersion(epoch)；
#      ViewModel startSse/settled 拉 GET /queue 权威快照 syncQueueSnapshot（epochChanged 时 resetVersion）
#   ② 抽屉顶栏抽搐：DrawerTopBar.kt 可达滚动余量 drawerScrollRoomForwardPx + 余量门槛 + 底部 clamp 排除 +
#      settleDrawerTopBarCollapse + stepDrawerHeaderLevel 分档同门槛；Ui.kt DrawerContent snapshotFlow 接余量与 onSizeChanged；
#      DrawerTopBarCollapseTest 补正控/阴控
#   ③ 会话旧缓存：安卓首连 SSE 回放帧不再整段丢弃（ReplayPlan.kt planReplayFrames + Api.kt replaySink + ViewModel applyReplayFrames）
#      + historyScopeSeq 世代围栏/cacheWriteMutex 串行化 + EVENT_STATUS isStreaming；服务端 historyTreeCache 在飞竞态
#      不回填旧树（fingerprintBefore/unchanged）；ReplayPlanTest/rewind-tree R11e 正控+阴控
missing=""
SERVER146="$REPO/../pi-hub-server"
DBT146="$REPO/app/src/main/java/dev/pi/hub/DrawerTopBar.kt"
QUEUE146="$REPO/app/src/main/java/dev/pi/hub/QueueOps.kt"
RP146="$REPO/app/src/main/java/dev/pi/hub/ReplayPlan.kt"
VM146="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
API146="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
for s146 in 'internal const val DRAWER_COLLAPSE_ROOM_RESERVE_DP = 220' 'internal fun drawerScrollRoomForwardPx(' \
             'internal fun settleDrawerTopBarCollapse(' 'internal fun stepDrawerHeaderLevel(' \
             'if (room == 0 && delta < 0) {'; do
  grep -qF "$s146" "$DBT146" || missing="$missing DrawerTopBar 缺 $s146"
done
for s146 in 'private data class DrawerScrollTick(' 'onSizeChanged { drawerListHeightPx = it.height }' \
             'topBarScroll = stepDrawerTopBarCollapse(topBarScroll, tick.index, tick.offset, tick.room, collapseRoomReservePx)' \
             'headerLevel = stepDrawerHeaderLevel(headerLevel, tick.index, tick.offset, tick.room, collapseRoomReservePx)'; do
  grep -qF "$s146" "$UI145" || missing="$missing Ui 缺 $s146"
done
for s146 in 'internal data class ReplayEvent(' 'internal fun planReplayFrames(' 'private fun replayIdentityKey('; do
  [ -f "$RP146" ] && grep -qF "$s146" "$RP146" || missing="$missing ReplayPlan 缺 $s146"
done
for s146 in 'var replaySink: ((Long, String) -> Unit)? = null' 'replaySink?.invoke(seq, raw)'; do
  grep -qF "$s146" "$API146" || missing="$missing Api 缺 $s146"
done
for s146 in 'val epochChanged = hasEpoch && prevEpoch != null && nextEpoch != prevEpoch' \
             'private fun resetQueueForEpoch(id: String)' \
             'if (!queueMoveInFlight) syncQueueSnapshot(id)' \
             'private fun syncQueueSnapshot(id: String, resetVersion: Boolean = false)' \
             'applyReplayFrames(session, replay)' 'planReplayFrames(_state.value.messages, events)' \
             'historyScopeSeq' 'cacheWriteMutex.withLock'; do
  grep -qF "$s146" "$VM146" || missing="$missing ViewModel 缺 $s146"
done
for s146 in 'resetVersion: Boolean = false' 'deliveredRaw.startsWith("$c\n\n")' 'fun applyQueueSnapshot(' ; do
  grep -qF "$s146" "$QUEUE146" || missing="$missing QueueOps 缺 $s146"
done
for t146 in '滚到底部触发顶栏折叠时不因自身布局变化反向展开' '接近底部余量不足时不折叠 避免折叠自身触发布局反馈' \
             '阴性控制 忽略余量门槛或把底部 clamp 当上滑必红'; do
  grep -qF "$t146" "$HUB_TESTS/DrawerTopBarCollapseTest.kt" || missing="$missing DrawerTopBarCollapseTest 缺「$t146」"
done
[ -f "$HUB_TESTS/ReplayPlanTest.kt" ] || missing="$missing 缺 ReplayPlanTest.kt"
for t146 in '快照漏掉的收尾正文与工具由回放补上' '历史已有的 assistant 增量不重复追加' '解析器 replaySink 收边界前回放帧'; do
  grep -qF "$t146" "$HUB_TESTS/ReplayPlanTest.kt" || missing="$missing ReplayPlanTest 缺「$t146」"
done
for t146 in 'resetVersion 在 epoch 重置时接受更低 version' 'pi 带图 hints 前缀也匹配'; do
  grep -qF "$t146" "$HUB_TESTS/QueueOpsTest.kt" || missing="$missing QueueOpsTest 缺「$t146」"
done
for s146 in 'lastQueueRemoved' 'takeRecentQueueRemoved' 'deliveryTextMatches' 'recordQueueUserText(state, text, kind = null, images = null)'; do
  grep -qF "$s146" "$SERVER146/src/queue-shadow.mjs" || missing="$missing queue-shadow 缺 $s146"
done
grep -qF 'while (this.pendingUserMessage) this.#releaseUserMessage' "$SERVER146/src/pi-session.mjs" || missing="$missing pi-session 缺 hold 释放"
grep -qF 'historyTreeFingerprint(session, { activity = true } = {})' "$SERVER146/src/server.mjs" || missing="$missing server 缺 historyTreeFingerprint activity 开关"
grep -qF 'const unchanged = historyTreeFingerprint(live, { activity: false }) === fingerprintBefore;' "$SERVER146/src/server.mjs" || missing="$missing server 缺 historyTreeCache 在飞竞态守卫"
for t146 in '同文本 steer+followUp' '带图 hints' 'pi-session #holdUserMessage 先释放冲刷旧 hold'; do
  grep -qF "$t146" "$SERVER146/test/queue-move.mjs" || missing="$missing queue-move 缺「$t146」"
done
grep -qF 'get_entries 在飞期间状态变化' "$SERVER146/test/rewind-tree.mjs" || missing="$missing rewind-tree 缺 R11e"
if [ -z "$missing" ]; then
  pass "#146 2026-12-23 用户补单二：队列 followUp 残留（queue-shadow lastQueueRemoved/deliveryTextMatches/kind + hold 冲刷 + QueueOps hints/resetVersion + ViewModel syncQueueSnapshot）+ 抽屉顶栏抽搐（余量门槛/底部 clamp/settle/headerLevel 状态机 + 单测）+ 会话旧缓存（ReplayPlan 首连回放 + historyScopeSeq/cacheWriteMutex + 服务端 historyTreeCache 竞态 + 正/阴控）"
else
  fail "#146 用户补单二缺:$missing"
fi

# ---------- #147 2026-12-23 用户设置页改版：底部仓库地址 + 主机切换上提 + 插件并入主机运维 + 模型网关独立分类 ----------
#   ① 设置首页底部改显示可点 GitHub 仓库地址（PI_HUB_REPO_URL + LocalUriHandler），不再显示版本号；
#   ② 主机切换上提一级：SettingsHomePage 分类行之间插 SettingsHostSwitcher（主机卡片/使用/当前徽标，空态）；
#   ③ 插件栏目合并进主机详情服务端运维：Settings 分类删 plugins、旧 PluginsSettingsPage 删除；
#      HostPluginsSection 按 hostId refreshExtensions + 搜索/确认安装/确认删除 + PluginsBody 三段只读；
#      服务端 plugins-search（npm view/npm search + GitHub ls-remote）/plugins-install/plugins-remove 协议与实现；
#   ④ 模型网关移出主机详情：新增 gateway 分类 + ModelGatewaySettingsPage 复用 PiConfigSection(activeHostId)；
#   ⑤ 双端：web model-settings 分类同步 + plugin-admin 面板消费新端点；SettingsLayoutTest/PluginsTest/SettingsRegistryTest 在册。
missing=""
SERVER147="$REPO/../pi-hub-server"
PROTO147="$REPO/../pi-hub-server/packages/protocol"
WEB147="$REPO/../pi-hub-server/packages/web"
grep -qF 'internal const val PI_HUB_REPO_URL = "https://github.com/xiaquwan1001/pi-hub"' "$SETTINGS_KT" || missing="$missing Settings.kt 缺仓库地址常量"
for s147 in 'LocalUriHandler.current' 'uriHandler.openUri(PI_HUB_REPO_URL)' 'SettingsHostSwitcher(vm, st)' \
             'vm.openHostSettings(host.id)' 'vm.selectHost(host.id)' 'internal const val SETTINGS_SECTION_GATEWAY = "gateway"' \
             'SETTINGS_SECTION_GATEWAY -> ModelGatewaySettingsPage(vm, st)' 'private fun ModelGatewaySettingsPage(' \
             'PiConfigSection(vm, st, hostId = st.activeHostId)' 'HostPluginsSection(vm, st, hostId)' \
             'LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }' 'vm.pluginSearch(hostId, query)' \
             'vm.pluginInstall(hostId, installSource)' 'vm.pluginRemove(hostId, removeSource)' \
             'private fun SettingsHostSwitcher(' 'private fun HostPluginsSection('; do
  grep -qF "$s147" "$SETTINGS_KT" || missing="$missing Settings.kt 缺 $s147"
done
grep -qF 'SETTINGS_SECTION_PLUGINS' "$SETTINGS_KT" && missing="$missing 旧插件分类仍存在"
grep -qF 'private fun PluginsSettingsPage(' "$SETTINGS_KT" && missing="$missing 旧插件二级页仍存在"
for s147 in 'pluginSearch(' 'pluginInstall(' 'pluginRemove(' 'PluginSearchResult' 'source' 'HostPluginEntry'; do
  grep -qF "$s147" "$API146" || missing="$missing Api.kt 缺 $s147"
done
for s147 in 'pluginRemovableSource(' 'pluginErrorKey(' 'pluginSearchResultOf('; do
  grep -qF "$s147" "$REPO/app/src/main/java/dev/pi/hub/Plugins.kt" || missing="$missing Plugins.kt 缺 $s147"
done
for k147 in 'settings.category.gateway' 'settings.category.gateway.subtitle' 'settings.hostDetail.plugins' 'settings.plugins.addTitle' 'settings.plugins.confirmInstallText' 'settings.plugins.confirmRemoveText' 'settings.gateway.noHost'; do
  grep -qF "\"$k147\" to" "$STRINGS_ZH_KT" || missing="$missing zh 缺 $k147"
  grep -qF "\"$k147\" to" "$STRINGS_EN_KT" || missing="$missing en 缺 $k147"
done
for t147 in '设置分类五类顺序为 connection display data gateway about' '仓库地址常量与设置首页底部可点链接' \
             '设置首页在连接与配对行后插入 SettingsHostSwitcher' 'SettingsScreen 路由 gateway 到 ModelGatewaySettingsPage 并复用 PiConfigSection' \
             'HostSettingsPage 接入 HostPluginsSection 且移除 PiConfigSection' 'HostPluginsSection 按主机刷 plugins 并有搜索安装删除接线'; do
  grep -qF "$t147" "$HUB_TESTS/SettingsLayoutTest.kt" || missing="$missing SettingsLayoutTest 缺「$t147」"
done
[ -f "$PROTO147/endpoints.json" ] && for id147 in '"id": "plugins-search"' '"id": "plugins-install"' '"id": "plugins-remove"'; do
  grep -qF "$id147" "$PROTO147/endpoints.json" || missing="$missing protocol 缺 $id147"
done
# unbind-plugin-server（0.87.0）后服务端 per-plugin ops 与 web plugin-admin 已按边界物理退场；
# 协议端点按冻结保留（上面已断言 endpoints.json 三端点仍在），此处断言旧实现确已移除（防悄悄回流）。
[ -e "$SERVER147/src/plugin-boundary/ops.mjs" ] && missing="$missing 已退场的 server plugin-boundary/ops.mjs 又回流"
[ -e "$SERVER147/test/plugin-ops.mjs" ] && missing="$missing 已退场的 server test/plugin-ops.mjs 又回流"
[ -f "$WEB147/plugin-admin.js" ] || missing="$missing 缺 web plugin-admin.js（只读插件清单面板）"
if [ -f "$WEB147/plugin-admin.js" ]; then
  grep -qF 'export async function renderSettingsPlugins()' "$WEB147/plugin-admin.js" ||
    missing="$missing web plugin-admin.js 缺 renderSettingsPlugins 只读入口"
  grep -qF 'endpointPath("plugins")' "$WEB147/plugin-admin.js" ||
    missing="$missing web plugin-admin.js 没走插件清单契约端点"
  grep -qE 'plugins-(search|install|remove)' "$WEB147/plugin-admin.js" &&
    missing="$missing web plugin-admin.js 又出现已退场的插件写端点（搜索/安装/删除应归 pi CLI）"
fi
grep -qF '"gateway"' "$WEB147/model-settings.js" || missing="$missing web model-settings 缺 gateway 分类"
if [ -z "$missing" ]; then
  pass "#147 2026-12-23 用户设置页改版：设置首页底部 GitHub 仓库地址可点 + 主机切换区上提至分类行之间 + 插件管理并入主机详情服务端运维（搜索/确认安装/确认删除，hostId 隔离）+ 模型网关独立分类；协议 plugins-search/install/remove 冻结保留 + 服务端 plugin-ops 与 web plugin-admin 已按 unbind-plugin-server 退场（防回流）+ SettingsLayoutTest 正/阴控"
else
  fail "#147 设置页改版缺:$missing"
fi

# ---------- #148 2026-12-23 过程行改版：思考/工具正文更宽 + 每条显示用时 + 长思考只折叠当前思考 ----------
missing=""
UI148="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
VM148="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
PR148=$(mktemp)
TOOL148=$(mktemp)
PROC148=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$MD_TABLE" "$PROC" "$PR" "$PROC31" "$REA31" "$TOOL31" "$PR148" "$TOOL148" "$PROC148"' EXIT
awk '/private fun ProcessReasoning\(/,/^}/' "$UI148" > "$PR148"
awk '/private fun ToolRow\(/,/^}/' "$UI148" > "$TOOL148"
awk '/private fun ProcessItem\(/,/^\/\*\* 过程组里/' "$UI148" > "$PROC148"
for s148 in '.padding(start = 14.dp, end = 0.dp, top = 2.dp)' 'val took = thinkingDurationLabel(msg.durationMs, liveElapsedMs)'              'Text("· $took"' 'onClick = toggle,'; do
  grep -qF "$s148" "$PR148" || missing="$missing ProcessReasoning 缺 $s148"
done
grep -qF 'start = 28.dp' "$PR148" && missing="$missing ProcessReasoning 仍是旧 28dp 窄距"
for s148 in 'padding(start = 4.dp, end = 0.dp, top = 7.dp, bottom = 5.dp)'              'Column(Modifier.padding(start = 10.dp))' 'modifier = Modifier.padding(start = 10.dp)'              'toolDoneDurationLabel(msg.durationMs, msg.elapsedMs)' 'toolRunningElapsedLabel(msg.elapsedMs, liveElapsedMs)'              't("ui.ranFor"'; do
  grep -qF "$s148" "$TOOL148" || missing="$missing ToolRow 缺 $s148"
done
for s148 in 'val reasoningTopY = remember(st.currentId) { mutableStateMapOf<Long, Float>() }'              'val reasoningHeight = remember(st.currentId) { mutableStateMapOf<Long, Int>() }'              'fun toggleReasoning(key: Long, apply: () -> Unit)'              'snapshotFlow { reasoningHeight[key] }.first { it != null && it != h0 }'              'listState.scrollBy(compensationScrollPx(plan, probed - after))'              'internal fun thinkingDurationLabel(' 'internal fun toolDoneDurationLabel('              'internal fun toolRunningElapsedLabel(' 'private fun rememberLiveElapsedMs('; do
  grep -qF "$s148" "$UI148" || missing="$missing Ui.kt 缺 $s148"
done
grep -qF 'onCollapse' "$PR148" && missing="$missing ProcessReasoning 仍有 onCollapse（整组收起）"
grep -qF 'onCollapse = collapse' "$PROC148" && missing="$missing ProcessItem 仍把思考正文接整组收起"
grep -qE 'expandVertically|shrinkVertically' "$PROC148" && missing="$missing ProcessItem 仍有高度动画"
grep -qF 'toolDone = e.optString("type") == ProtocolConst.EVENT_TOOL_CALL' "$VM148" && missing="$missing ViewModel 工具卡仍按 tool_call 直接标完成"
[ -f "$HUB_TESTS/ProcessRowLayoutTest.kt" ] || missing="$missing 缺 ProcessRowLayoutTest.kt"
for t148 in '思考与工具调用正文左右更宽' '每条思考和工具调用都有用时标签' '点击长思考只折叠当前思考并做行级回锚'; do
  grep -qF "$t148" "$HUB_TESTS/ProcessRowLayoutTest.kt" || missing="$missing ProcessRowLayoutTest 缺「$t148」"
done
if [ -z "$missing" ]; then
  pass "#148 2026-12-23 过程行改版：思考/工具正文左右更宽（组体/行头/正文缩进收紧）+ 每条思考与工具调用显示用时（durationMs/elapsedMs/实时计时；工具同 id 不重复建卡）+ 长思考标签/正文只折叠当前思考并走行级回锚（不再收起整组/跳会话顶）"
else
  fail "#148 过程行改版缺:$missing"
fi

# ---------- #149 rewind-fidelity-r1（A lane）：回退保真（新粒度类型 + includeAll + 12 i18n 键 + 只读保持服务端判定） ----------
#   口径（plans/rewind-fidelity-r1/PLAN.md §2–§4）：
#   ① RewindPoints.kt：默认新增 bashExecution / compaction / branchSummary / systemEntry（landing=at，
#      expectedLeaf=entry.id）；includeAll=true 才列 label / modelChange / thinkingLevelChange / contextEdit /
#      custom / sessionInfo（landing=at）；usage 永不列、未知 type 不列；role:system 归 systemEntry 不再丢弃；
#      预览字段 summary/label/modelId/thinkingLevel/customType/targetId/sessionName/command 入解析器；
#      rewindPointsFromEntries(..., includeAll=false)、RewindPickerState.includeAll、toggleRewindIncludeAll()；
#   ② Ui.kt：RewindPickerDialog 两个复选框（旧分支 + 显示全部条目 rewind.pickerIncludeAll，均 ≥40dp/semantics），
#      接线 onToggleIncludeAll = { vm.toggleRewindIncludeAll() }；
#   ③ 只读保持服务端判定：rewindToEntry 仍 readOnly=false 预拦、attach 409 attached_read_only 映射
#      rewind.confirmReadOnly；不得新增 peeking/attachReadOnly 式客户端预拦；
#   ④ Strings 双表 12 键（PLAN §4 11 键 + 裁定拆分键 rewind.pickerKindCustomMessage，与 web 同值同占位符）；
#   ⑤ RewindPointsTest 扩展正控 + 阴控（漏新类型/all 默认泄漏/usage 泄漏/systemEntry 丢掉/landing 写错/warning）。
#   阴控（实测注入见 evidence/android-mutation.log）：
#   a) 把 classifyRewind 的 `includeAll` 守卫删掉（settings 默认泄漏）⇒ RewindPointsTest + 本块必红；
#   b) 把 usage 分支改回列入 / 把 role:system 改回 null / 把 compaction landing 改 before ⇒ 单测必红；
#   c) 把 toggleRewindIncludeAll 调用点删掉 / 改 rewindToEntry 加 peeking 预拦 ⇒ 本块必红。
missing=""
RW149="$REPO/app/src/main/java/dev/pi/hub/RewindPoints.kt"
RW_TEST149="$HUB_TESTS/RewindPointsTest.kt"
VM149="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
# ① 类型常量与分类
for need in 'internal const val REWIND_KIND_BASH_EXECUTION = "bashExecution"' \
            'internal const val REWIND_KIND_COMPACTION = "compaction"' \
            'internal const val REWIND_KIND_BRANCH_SUMMARY = "branchSummary"' \
            'internal const val REWIND_KIND_SYSTEM_ENTRY = "systemEntry"' \
            'internal const val REWIND_KIND_LABEL = "label"' \
            'internal const val REWIND_KIND_MODEL_CHANGE = "modelChange"' \
            'internal const val REWIND_KIND_THINKING_LEVEL_CHANGE = "thinkingLevelChange"' \
            'internal const val REWIND_KIND_CONTEXT_EDIT = "contextEdit"' \
            'internal const val REWIND_KIND_CUSTOM_ENTRY = "custom"' \
            'internal const val REWIND_KIND_SESSION_INFO = "sessionInfo"'; do
  grep -qF "$need" "$RW149" || missing="$missing RewindPoints.kt 缺 $need"
done
for need in 'private fun classifyRewind(entry: RewindEntry, includeAll: Boolean): RewindClass?' \
            '"compaction" -> return RewindClass(REWIND_KIND_COMPACTION, REWIND_LANDING_AT)' \
            '"branch_summary" -> return RewindClass(REWIND_KIND_BRANCH_SUMMARY, REWIND_LANDING_AT)' \
            '"usage" -> return null' \
            '"bashExecution" -> RewindClass(REWIND_KIND_BASH_EXECUTION, REWIND_LANDING_AT)' \
            '"system" -> RewindClass(REWIND_KIND_SYSTEM_ENTRY, REWIND_LANDING_AT)' \
            '"label" -> RewindClass(REWIND_KIND_LABEL, REWIND_LANDING_AT)' \
            '"model_change" -> RewindClass(REWIND_KIND_MODEL_CHANGE, REWIND_LANDING_AT)' \
            '"thinking_level_change" -> RewindClass(REWIND_KIND_THINKING_LEVEL_CHANGE, REWIND_LANDING_AT)' \
            '"context_edit" -> RewindClass(REWIND_KIND_CONTEXT_EDIT, REWIND_LANDING_AT)' \
            '"custom" -> RewindClass(REWIND_KIND_CUSTOM_ENTRY, REWIND_LANDING_AT)' \
            '"session_info" -> RewindClass(REWIND_KIND_SESSION_INFO, REWIND_LANDING_AT)' \
            'if (!includeAll) return null'; do
  grep -qF "$need" "$RW149" || missing="$missing RewindPoints.kt 缺 $need"
done
# 预览字段解析 + 按 kind 选预览
for need in 'summary = field("summary") ?: ""' 'label = field("label") ?: ""' 'modelId = field("modelId") ?: ""' \
            'thinkingLevel = field("thinkingLevel") ?: ""' 'customType = field("customType") ?: ""' \
            'targetId = field("targetId") ?: ""' 'sessionName = field("name") ?: ""' \
            'command = field("command") ?: ""' \
            'private fun rewindPreviewFor(kind: String, entry: RewindEntry): String' \
            'rewindPreview(entry.summary)' 'rewindPreview(entry.label)' 'rewindPreview(entry.modelId)' \
            'rewindPreview(entry.thinkingLevel)' 'rewindPreview(entry.targetId)' 'rewindPreview(entry.customType)' \
            'rewindPreview(entry.sessionName)' 'rewindPreview(entry.command.ifBlank { entry.text })'; do
  grep -qF "$need" "$RW149" || missing="$missing RewindPoints.kt 缺 $need"
done
for lk in rewind.pickerKindBashExecution rewind.pickerKindCompaction rewind.pickerKindBranchSummary \
          rewind.pickerKindSystemEntry rewind.pickerKindLabel rewind.pickerKindModelChange \
          rewind.pickerKindThinkingLevelChange rewind.pickerKindContextEdit rewind.pickerKindCustom \
          rewind.pickerKindSessionInfo; do
  grep -qF "\"$lk\"" "$RW149" || missing="$missing RewindPoints.kt 缺 labelKey $lk"
done
grep -qF 'REWIND_KIND_CUSTOM -> "rewind.pickerKindCustomMessage"' "$RW149" ||
  missing="$missing customMessage 没用拆分键 rewind.pickerKindCustomMessage"
# 开关：函数参数 / 状态字段 / 现算传参
grep -qF 'includeAll: Boolean = false,' "$RW149" || missing="$missing rewindPointsFromEntries 缺 includeAll 参数"
grep -qF 'val includeAll: Boolean = false' "$RW149" || missing="$missing RewindPickerState 缺 includeAll 字段"
grep -qF 'rewindPointsFromEntries(entries, leafId, includeOffPath, includeAll)' "$RW149" ||
  missing="$missing RewindPickerState.points 没把 includeAll 传进纯函数"
# ② VM：toggle 开关 + 只读保持服务端判定（不得新增 peek 预拦）
grep -qF 'fun toggleRewindIncludeAll()' "$VM149" || missing="$missing ViewModel 缺 toggleRewindIncludeAll"
grep -qF 'view.copy(includeAll = !view.includeAll)' "$VM149" || missing="$missing toggleRewindIncludeAll 没切 includeAll"
RW_TREE149=$(awk '/^    fun rewindToEntry\(/{b=1} b{print} b && /^    }$/{exit}' "$VM149" 2>/dev/null)
[ -n "$RW_TREE149" ] || missing="$missing 抽不到 VM.rewindToEntry 函数体"
grep -qF 'readOnly = false' <<< "$RW_TREE149" || missing="$missing rewindToEntry 只读判据被改了（须保持 readOnly=false 服务端判定）"
grep -qF 'err.errorCode == "attached_read_only"' <<< "$RW_TREE149" ||
  missing="$missing rewindToEntry 丢了 attach 409 attached_read_only 映射"
grep -qF 'Strings.t("rewind.confirmReadOnly")' <<< "$RW_TREE149" ||
  missing="$missing rewindToEntry 丢了 rewind.confirmReadOnly 文案映射"
for bad in 'peeking' 'attachReadOnly' 'viewer'; do
  grep -qF "$bad" <<< "$RW_TREE149" && missing="$missing rewindToEntry 出现 $bad（本轮不新增 peek/attach 客户端预拦）"
done
grep -qF 'peeking' "$RW149" && missing="$missing RewindPoints.kt 出现 peeking（纯点位逻辑不掺只读判据）"
# ③ Ui：显示全部条目复选框 + 接线 + ≥40dp/semantics
grep -qF 'onToggleIncludeAll = { vm.toggleRewindIncludeAll() }' "$UI_MAIN" ||
  missing="$missing MainScreen 没接 onToggleIncludeAll = vm.toggleRewindIncludeAll()"
RW_DLG149=$(awk '/^private fun RewindPickerDialog\(/{b=1} b{print} b && /^}$/{exit}' "$UI_MAIN" 2>/dev/null)
[ -n "$RW_DLG149" ] || missing="$missing 抽不到 RewindPickerDialog"
for need in 'onToggleIncludeAll: () -> Unit' 't("rewind.pickerIncludeAll")' 'value = view.includeAll' \
            'onValueChange = { onToggleIncludeAll() }' 'checked = view.includeAll' \
            'contentDescription = allLabel' \
            'rewindPointsFromEntries(view.entries, view.leafId, view.includeOffPath, view.includeAll)'; do
  grep -qF "$need" <<< "$RW_DLG149" || missing="$missing RewindPickerDialog 缺 $need"
done
[ "$(grep -cF 'TOUCH_TARGET_MIN_DP.dp' <<< "$RW_DLG149")" -ge 2 ] ||
  missing="$missing RewindPickerDialog 两个开关未都走 TOUCH_TARGET_MIN_DP（≥40dp）"
[ "$(grep -cF 'Role.Checkbox' <<< "$RW_DLG149")" -ge 2 ] ||
  missing="$missing RewindPickerDialog 两个开关未都标 Role.Checkbox"
for bad in 'peeking' 'attachReadOnly'; do
  grep -qF "$bad" <<< "$RW_DLG149" && missing="$missing RewindPickerDialog 出现 $bad（不新增客户端只读预拦）"
done
# ④ Strings 双表：12 键（PLAN §4 11 键 + 裁定拆分键 pickerKindCustomMessage）
n_rw149=0
for k in rewind.pickerKindBashExecution rewind.pickerKindCompaction rewind.pickerKindBranchSummary \
         rewind.pickerKindSystemEntry rewind.pickerKindLabel rewind.pickerKindModelChange \
         rewind.pickerKindThinkingLevelChange rewind.pickerKindContextEdit rewind.pickerKindCustom \
         rewind.pickerKindSessionInfo rewind.pickerIncludeAll rewind.pickerKindCustomMessage; do
  n_rw149=$((n_rw149 + 1))
  grep -qF "\"$k\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k"
  grep -qF "\"$k\" to " "$STRINGS_EN_KT" || missing="$missing en 缺键 $k"
done
[ "$n_rw149" -eq 12 ] || missing="$missing 新键计数 $n_rw149 != 12"
grep -qF '"rewind.pickerKindCustom" to "自定义条目"' "$STRINGS_ZH_KT" || missing="$missing zh pickerKindCustom 未改「自定义条目」"
grep -qF '"rewind.pickerKindCustom" to "Custom entry"' "$STRINGS_EN_KT" || missing="$missing en pickerKindCustom 未改 Custom entry"
grep -qF '"rewind.pickerKindCustomMessage" to "注入消息"' "$STRINGS_ZH_KT" || missing="$missing zh 拆分键不是「注入消息」"
grep -qF '"rewind.pickerKindCustomMessage" to "Injected message"' "$STRINGS_EN_KT" || missing="$missing en 拆分键不是 Injected message"
# ⑤ 单测覆盖新类型/all/usage/systemEntry/预览/landing/warning（正控 + 阴控）
if [ -f "$RW_TEST149" ]; then
  n_rw149_tests=$(grep -c '@Test' "$RW_TEST149")
  [ "${n_rw149_tests:-0}" -ge 20 ] || missing="$missing RewindPointsTest @Test=$n_rw149_tests<20"
  for t in '扩展类型默认出现且 preview landing expectedLeaf labelKey 正确' \
           'settings 类型仅 includeAll 列出且 preview landing expectedLeaf labelKey 正确' \
           '阴控 漏新类型或 systemEntry 被丢弃都必红' \
           '阴控 all 默认泄漏 settings 或 usage 泄漏都必红' \
           '阴控 新增类型 landing 写错成 before 或 expectedLeaf 用 parentId 必红' \
           'warning 对新增 at 类型同样生效' \
           'parseRewindEntry 解析 summary label modelId thinkingLevel customType targetId name command 预览字段' \
           'RewindPickerState 现算 points 且空 entries 视为 inactive'; do
    grep -qF "$t" "$RW_TEST149" || missing="$missing RewindPointsTest 缺「$t」用例"
  done
else
  missing="$missing 缺 RewindPointsTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#149 rewind-fidelity-r1 A lane：RewindPoints 新默认类型（bashExecution/compaction/branchSummary/systemEntry）+ includeAll 设置条目（label/modelChange/thinkingLevelChange/contextEdit/custom/sessionInfo）+ usage 永不列 + 预览字段 + 12 i18n 键（含拆分键 pickerKindCustomMessage）+ Ui 显示全部条目复选框（≥40dp/semantics）+ VM toggleRewindIncludeAll + 只读保持服务端判定（无 peek/attach 预拦，attached_read_only 映射不变）+ RewindPointsTest $n_rw149_tests 条（正控+阴控）"
else
  fail "#149 rewind-fidelity-r1 A lane 缺:$missing"
fi

# ---------- #150 2026-12-23 设置首页主机卡片配对徽标回归（v0.64.0）：openSettings 及所有配对态/建档路径刷新 hostPairedAt ----------
#   ea9e84e 把 SettingsHostSwitcher 上提到设置首页后，openSettings 没调 refreshHostsMeta()，
#   UiState.hostPairedAt 初始为空表 ⇒ 所有主机卡片徽标显示「未配对」。判据：逐函数体（去注释后）
#   必须有 refreshHostsMeta() 调用 + 纯函数 hostPairedAtMap + HostPairedBadgeTest 正/阴控在册。
missing=""
VM150="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
HS150="$REPO/app/src/main/java/dev/pi/hub/HostSwitch.kt"
BT150="$HUB_TESTS/HostPairedBadgeTest.kt"
vm150_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?(suspend )?fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM150"
}
for fn150 in openSettings openSettingsSection openHostSettings saveConfig completePairing unpairLocal completePairingFor unpairFor; do
  b150=$(vm150_body "$fn150")
  [ -n "$b150" ] || { missing="$missing 抽不到 $fn150 函数体"; continue; }
  code150=$(sed -E 's://.*$::' <<< "$b150")
  grep -qE '^[[:space:]]*([^/]|/[^*/]).*refreshHostsMeta\(\)' <<< "$code150" \
    || missing="$missing $fn150 体内没有 refreshHostsMeta() 调用（去注释后）"
done
grep -qF 'val pairedAt = hostPairedAtMap(prefs.hosts)' "$VM150" || missing="$missing refreshHostsMeta 没走 hostPairedAtMap 纯函数"
grep -qF 'internal fun hostPairedAtMap(' "$HS150" || missing="$missing HostSwitch.kt 缺 hostPairedAtMap 纯函数"
[ -f "$BT150" ] || missing="$missing 缺 HostPairedBadgeTest.kt"
for t150 in 'hostPairedAtMap 每台主机按自己的 hostId 取 pairedAt' \
            '每次重算都读 prefs 最新值而非沿用旧表' \
            '进设置首页与所有改配对态路径都调用 refreshHostsMeta'; do
  grep -qF "$t150" "$BT150" || missing="$missing HostPairedBadgeTest 缺「$t150」用例"
done
if [ -z "$missing" ]; then
  pass "#150 设置首页主机卡片配对徽标回归（v0.64.0）：openSettings 及配对/解除/建档路径都调 refreshHostsMeta()（去注释后代码行）+ hostPairedAtMap 按 hostId 派生 + HostPairedBadgeTest 正/阴控"
else
  fail "#150 设置首页主机卡片配对徽标回归缺:$missing"
fi

# ---------- #151 attach-rewind clients lane：web/android 消费 session.relay + 跳过前置 abort ----------
#   判据（去注释后逐函数体，坏值必红）：
#   ① Peek.kt：PeekState 增 relayConnected/relayOps/rewindAvailable；peekStateFromPlain 解析
#      detail.session.relay（兼容顶层 relay）——connected 严格 == true、ops filterIsInstance<String>()、
#      rewindAvailable = !live && desktopAttach && relayConnected && "rewind" in relayOps；
#      peekStateFrom 走 jsonPlainOf（Api.kt jsonPlainOf 改 internal）；
#   ② ViewModel.kt：openSessionNow 复位三字段并在 peek 到达后写入 peek.relayConnected/relayOps/rewindAvailable；
#      selectHost 归零三字段；rewindToEntry/editAndResend/requestRewindConfirm 传 attachRewind =
#      _state.value.attachRewindAvailable；startEditMessage 流式 abort 块受 !attachRewindAvailable 守卫；
#      attached_read_only→rewind.confirmReadOnly 映射保留、默认（非 attach/live）abortFirst 路径保留；
#   ③ RewindPoints.kt / ViewModel.kt#editResendPlan：attachRewind 默认 false，abortFirst = streaming && !attachRewind
#      / streaming && !rewound && !attachRewind（默认行为不回退）；
#   ④ HostSwitch.kt 归零清单含 attachRelayConnected/attachRelayOps/attachRewindAvailable；
#   ⑤ 单测在册：PeekTest（parse session.relay 正/阴控）、RewindPointsTest、EditResendPlanTest、
#      AttachRewindClientTest（ViewModel 源码锚点+阴控换坏必红）。
missing=""
PEEK151="$REPO/app/src/main/java/dev/pi/hub/Peek.kt"
API151="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
RW151="$REPO/app/src/main/java/dev/pi/hub/RewindPoints.kt"
VM151="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
HS151="$REPO/app/src/main/java/dev/pi/hub/HostSwitch.kt"
PT151="$HUB_TESTS/PeekTest.kt"
RWT151="$HUB_TESTS/RewindPointsTest.kt"
ERT151="$HUB_TESTS/EditResendPlanTest.kt"
ART151="$HUB_TESTS/AttachRewindClientTest.kt"
strip151() { sed -E 's://.*$::'; }
peek151_code=$(strip151 < "$PEEK151")
for need in 'data class PeekRelay' 'val relayConnected: Boolean = false' 'val relayOps: List<String> = emptyList()' \
            'val rewindAvailable: Boolean = false' 'fun peekStateFromPlain(detail: Any?): PeekState' \
            'fun peekRelayOf(raw: Any?): PeekRelay' 'map["connected"] == true' 'filterIsInstance<String>()' \
            'val nestedRelay = session?.get("relay") as? Map<*, *>' 'val topRelay = map["relay"] as? Map<*, *>' \
            'val rewindAvailable = !live && desktopAttach && relayConnected && "rewind" in relayOps' \
            'fun peekStateFrom(detail: JSONObject?): PeekState = peekStateFromPlain(jsonPlainOf(detail))'; do
  grep -qF "$need" <<< "$peek151_code" || missing="$missing Peek.kt 缺 $need"
done
grep -qF 'internal fun jsonPlainOf(value: Any?): Any? = when (value) {' "$API151" || missing="$missing Api.kt 缺 internal fun jsonPlainOf"
# ② ViewModel 逐函数体（去注释）——attachRewind 门控接线
vm151_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?(suspend )?fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM151"
}
OPEN151=$(strip151 <<< "$(vm151_body openSessionNow)")
[ -n "$OPEN151" ] || missing="$missing 抽不到 openSessionNow 函数体"
for need in 'attachRelayConnected = false' 'attachRelayOps = emptyList()' 'attachRewindAvailable = false' \
            'attachRelayConnected = peek.relayConnected' 'attachRelayOps = peek.relayOps' \
            'attachRewindAvailable = peek.rewindAvailable'; do
  grep -qF "$need" <<< "$OPEN151" || missing="$missing openSessionNow 缺 $need"
done
SEL151=$(strip151 <<< "$(vm150_body selectHost)")
[ -n "$SEL151" ] || missing="$missing 抽不到 selectHost 函数体"
for need in 'attachRelayConnected = false' 'attachRelayOps = emptyList()' 'attachRewindAvailable = false'; do
  grep -qF "$need" <<< "$SEL151" || missing="$missing selectHost 缺归零 $need"
done
REW151=$(strip151 <<< "$(vm151_body rewindToEntry)")
[ -n "$REW151" ] || missing="$missing 抽不到 rewindToEntry 函数体"
for need in 'readOnly = false' 'attachRewind = _state.value.attachRewindAvailable' \
            'if (plan.abortFirst && !abortAndAwaitSettled(id)) {' 'runNativeCommand(id, rewindCommandText(target))' \
            'err.errorCode == "attached_read_only"' 'Strings.t("rewind.confirmReadOnly")'; do
  grep -qF "$need" <<< "$REW151" || missing="$missing rewindToEntry 缺 $need"
done
for bad in 'peeking' 'attachReadOnly' 'viewer'; do
  grep -qF "$bad" <<< "$REW151" && missing="$missing rewindToEntry 出现 $bad（不新增只读预拦）"
done
EDIT151=$(strip151 <<< "$(vm151_body editAndResend)")
[ -n "$EDIT151" ] || missing="$missing 抽不到 editAndResend 函数体"
for need in 'attachRewind = _state.value.attachRewindAvailable' 'if (plan.abortFirst && !abortAndAwaitSettled(id)) {' \
            'runNativeCommand(id, editRewindCommand(targetEntryId))'; do
  grep -qF "$need" <<< "$EDIT151" || missing="$missing editAndResend 缺 $need"
done
START151=$(strip151 <<< "$(vm151_body startEditMessage)")
[ -n "$START151" ] || missing="$missing 抽不到 startEditMessage 函数体"
for need in 'if (_state.value.streaming && !_state.value.attachRewindAvailable) {' \
            'if (id == null || !abortAndAwaitSettled(id)) {' \
            'attachRewind = _state.value.attachRewindAvailable'; do
  grep -qF "$need" <<< "$START151" || missing="$missing startEditMessage 缺 $need"
done
REQ151=$(strip151 <<< "$(vm151_body requestRewindConfirm)")
[ -n "$REQ151" ] || missing="$missing 抽不到 requestRewindConfirm 函数体"
grep -qF 'attachRewind = _state.value.attachRewindAvailable' <<< "$REQ151" || missing="$missing requestRewindConfirm 缺 attachRewind 传参"
# ③ 纯判据默认行为：attachRewind 缺省 false，abortFirst 仍与 D1 一致
RW151_CODE=$(strip151 < "$RW151")
grep -qF 'attachRewind: Boolean = false,' <<< "$RW151_CODE" || missing="$missing RewindPoints.kt rewindConfirmPlan 缺 attachRewind 默认 false"
grep -qF 'abortFirst = streaming && !attachRewind,' <<< "$RW151_CODE" || missing="$missing RewindPoints.kt abortFirst 未按 attachRewind 门控"
VM151_CODE=$(strip151 < "$VM151")
grep -qF 'attachRewind: Boolean = false,' <<< "$VM151_CODE" || missing="$missing ViewModel.kt editResendPlan 缺 attachRewind 默认 false"
grep -qF 'abortFirst = streaming && !rewound && !attachRewind,' <<< "$VM151_CODE" || missing="$missing ViewModel.kt editResendPlan abortFirst 未按 attachRewind 门控"
# ④ HostSwitch 归零清单
HS151_CODE=$(strip151 < "$HS151")
for need in '"attachRelayConnected = false"' '"attachRelayOps = emptyList()"' '"attachRewindAvailable = false"'; do
  grep -qF "$need" <<< "$HS151_CODE" || missing="$missing HostSwitch.kt 缺 $need"
done
# ⑤ 单测在册（正控+阴控）
for t in 'parse session_relay 正控：desktop owner attach + connected + ops rewind' \
         'parse 兼容顶层 relay 且 ops 过滤非字符串' \
         'parse 缺字段与旧服务端稳定降级' \
         'parse 阴控 connected 非 true 或 ops 无 rewind 或坏类型都不放行' \
         'rewindAvailable 只给桌面 owner attach（live_viewer_idle 都不放行）'; do
  grep -qF "$t" "$PT151" || missing="$missing PeekTest 缺「$t」"
done
grep -qF 'rewindConfirmPlan attachRewind 流式不前置 abort（正控+阴控）' "$RWT151" || missing="$missing RewindPointsTest 缺 attachRewind 正阴控"
grep -qF 'attachRewind 时流式中不前置 abort（正控+阴控）' "$ERT151" || missing="$missing EditResendPlanTest 缺 attachRewind 正阴控"
[ -f "$ART151" ] || missing="$missing 缺 AttachRewindClientTest.kt"
if [ -f "$ART151" ]; then
  n_art151=$(grep -c '@Test' "$ART151")
  [ "${n_art151:-0}" -ge 5 ] || missing="$missing AttachRewindClientTest @Test=$n_art151<5"
  for t in 'Peek_kt 解析 session_relay 判据锚点（正控）' \
           'ViewModel openSessionNow 复位并消费 peek 的 relay 状态' \
           'ViewModel 回退与编辑链路把 attachRewindAvailable 传进计划（正控+阴控）' \
           'RewindPoints 与 EditResendPlan 的 attachRewind 纯判据锚点（去注释后）' \
           '切主机归零清单包含 attach relay 三个字段（HostSwitch 锚点）'; do
    grep -qF "$t" "$ART151" || missing="$missing AttachRewindClientTest 缺「$t」"
  done
fi
if [ -z "$missing" ]; then
  pass "#151 attach-rewind clients：Peek.kt 解析 session.relay（严格 connected/ops 过滤字符串/rewindAvailable 仅桌面 owner attach）+ ViewModel openSessionNow/selectHost 复位消费 + rewindToEntry/editAndResend/requestRewindConfirm/startEditMessage 按 attachRewindAvailable 跳过前置 abort（默认/旧端仍 abort；attached_read_only 映射不变）+ PeekTest/RewindPointsTest/EditResendPlanTest/AttachRewindClientTest 正阴控"
else
  fail "#151 attach-rewind clients 缺:$missing"
fi

# ---------- #152 attach-rewind-impl-r1 复核 P1-2/P2-4：android 插件页 npm 直接装包独立只读分组 + 插件数不计 npm + 新建主机即刷新徽标表 ----------
#   口径（对齐 web model-plugins.js#pluginsHostCounts/plugin-admin.js 与 server docs/PROTOCOL.md /v1/plugins）：
#   - npmPackages = 未声明的 npm 直接装包/依赖（只读，不是 pi install 插件，不计入插件数，不可在此删除）；
#   - HostPlugins.pluginTotal = settingsPackages+extensions+localPackages（不含 npmPackages；total 保留四组条目数仅作段非空判定）；
#   - PluginsBody 主机段分三组：pi install 插件（settingsPackages 可删来源带删除按钮 + localPackages 只读）/
#     本地扩展（extensions 目录）/ npm 直接装包（只读，无删除按钮；每行 name + version + 含 pi 清单/普通 npm 库标注）；
#   - ViewModel.upsertHost（addHost 经此）末尾 refreshHostsMeta() 即时同步 hostPairedAt（缺键 → 徽标不滞后）；
#   - 单测：PluginsTest 解析 npmPackages/version/hasPiManifest + pluginTotal 不含 npm + 坏字段降级；npmPackageDetail 正/阴控；
#   - 阴控（变异必红）：把 npm 塞回 (host.extensions + host.npmPackages + host.localPackages) 混合列表、给 npm 组加
#     onRemove/删除按钮/action 槽、或把 npmPackages 加回 pluginTotal ⇒ 本门 + PluginsTest/SettingsLayoutTest 必红。
missing=""
API152="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
PT152="$HUB_TESTS/PluginsTest.kt"
SLT152="$HUB_TESTS/SettingsLayoutTest.kt"
strip152() { sed -E 's://.*$::'; }
API152_CODE=$(strip152 < "$API152")
grep -qF 'val pluginTotal: Int' <<< "$API152_CODE" || missing="$missing HostPlugins 缺 pluginTotal"
grep -qF 'get() = settingsPackages.size + extensions.size + localPackages.size' <<< "$API152_CODE" || missing="$missing pluginTotal 口径未排除 npmPackages"
grep -qF 'val version: String? = null' <<< "$API152_CODE" || missing="$missing HostPluginEntry 缺 version"
grep -qF 'val hasPiManifest: Boolean = false' <<< "$API152_CODE" || missing="$missing HostPluginEntry 缺 hasPiManifest"
grep -qF 'internal fun hostPluginsFromPlain(raw: Any?): HostPlugins' <<< "$API152_CODE" || missing="$missing Api.kt 缺 hostPluginsFromPlain 纯解析"
grep -qF 'hostPluginsFromPlain(jsonPlainOf(obj))' <<< "$API152_CODE" || missing="$missing HubApi.plugins 没走 hostPluginsFromPlain"
grep -qF 'internal fun npmPackageDetail(version: String?, hasPiManifest: Boolean): String' <<< "$API152_CODE" || missing="$missing Api.kt 缺 npmPackageDetail"
PB152=$(awk '/^private fun PluginsBody\(/{b=1} b{print} b && /^}$/{exit}' "$SETTINGS_KT" 2>/dev/null)
PB152_CODE=$(printf '%s\n' "$PB152" | strip152 | grep -v '^[[:space:]]*\*')
[ -n "$PB152_CODE" ] || missing="$missing 抽不到 PluginsBody 函数体"
grep -qF 'host.extensions + host.npmPackages + host.localPackages' <<< "$PB152_CODE" && missing="$missing PluginsBody 仍把 npmPackages 与扩展混在同一列表"
grep -qE '(\+[[:space:]]*host\.npmPackages|host\.npmPackages[[:space:]]*\+)' <<< "$PB152_CODE" && missing="$missing PluginsBody 仍把 npmPackages 与其它分组用 + 混成一列"
for need152 in 't("settings.plugins.installedPlugins")' 't("settings.plugins.localExtensions")' 't("settings.plugins.npmPackages")' 't("settings.plugins.npmNote")' 'host.npmPackages.forEach' 'npmPackageDetail('; do
  grep -qF "$need152" <<< "$PB152_CODE" || missing="$missing PluginsBody 缺 $need152"
done
NPM152=$(printf '%s\n' "$PB152_CODE" | awk '/host\.npmPackages\.isNotEmpty\(\)/{b=1} b{print} /host\.truncated/{exit}')
[ -n "$NPM152" ] || missing="$missing 抽不到 npm 独立分组"
grep -qF 'host.npmPackages.forEach' <<< "$NPM152" || missing="$missing npm 分组没渲染 host.npmPackages"
for bad152 in 'onRemove' 'settings.plugins.remove' 'action ='; do
  grep -qF "$bad152" <<< "$NPM152" && missing="$missing npm 直接装包组出现 $bad152（只读不得有删除按钮）"
done
for k152 in 'settings.plugins.installedPlugins' 'settings.plugins.localExtensions' 'settings.plugins.npmPackages' 'settings.plugins.hasPiManifest' 'settings.plugins.npmLibrary' 'settings.plugins.npmNote'; do
  grep -qF "\"$k152\" to " "$STRINGS_ZH_KT" || missing="$missing zh 缺键 $k152"
  grep -qF "\"$k152\" to " "$STRINGS_EN_KT" || missing="$missing en 缺键 $k152"
done
if [ -f "$PT152" ]; then
  for t152 in 'hostPluginsFromPlain 解析 npmPackages version 与 hasPiManifest 且 pluginTotal 不含 npm' \
              'hostPluginsFromPlain 坏字段降级不抛' \
              'npmPackageDetail 拼接版本与含 pi 清单或普通 npm 库标注'; do
    grep -qF "$t152" "$PT152" || missing="$missing PluginsTest 缺「$t152」用例"
  done
else
  missing="$missing 缺 PluginsTest.kt"
fi
if [ -f "$SLT152" ]; then
  grep -qF 'PluginsBody 把 npm 直接装包拆成独立只读分组且无删除按钮' "$SLT152" || missing="$missing SettingsLayoutTest 缺 npm 分组用例"
else
  missing="$missing 缺 SettingsLayoutTest.kt"
fi
# P2-4：upsertHost（addHost 经此）末尾 refreshHostsMeta()（去注释后函数体）
UPSERT152=$(strip152 <<< "$(vm150_body upsertHost)")
[ -n "$UPSERT152" ] || missing="$missing 抽不到 upsertHost 函数体"
grep -qE '^[[:space:]]*([^/]|/[^*/]).*refreshHostsMeta\(\)' <<< "$UPSERT152" || missing="$missing upsertHost 体内没有 refreshHostsMeta() 调用（去注释后）"
if [ -z "$missing" ]; then
  pass "#152 attach-rewind-impl-r1 复核 P1-2/P2-4：android 插件页按 web 口径分组（pi install 插件/本地扩展/npm 直接装包只读分组，npm 行 name/version+含 pi 清单/普通 npm 库标注、无删除按钮；HostPlugins.pluginTotal 不含 npmPackages；hostPluginsFromPlain 纯解析与坏字段降级）+ upsertHost 末尾 refreshHostsMeta() + PluginsTest/SettingsLayoutTest 正阴控"
else
  fail "#152 attach-rewind-impl-r1 P1-2/P2-4 缺:$missing"
fi

# ---------- #153 web-group-ux-r2（问题 3）：抽屉分组 / 新建入口重设计（Android） ----------
#   口径（用户确认 D1–D9 + DRAFT §3）：
#   ① WorkspaceGroups.kt 新增批量纯函数 moveWorkspacesToGroup(groups, paths, targetGroupId)（幂等/批量剥旧组/去重/空 target=移出），
#      WorkspaceGroupsTest 新用例含阴控；分组菜单动作表加 add-workspaces 且顺序=重命名/上移/下移/添加工作区…/删除；
#   ② WorkspaceMenu.kt 已分组（grouped=true）在 move 后加 ungroup「移出分组」直达项（D5），未分组不出现；WorkspaceMenuTest 正阴控；
#   ③ Ui.kt：选中态自定义组 chip 右侧 ⋯（contentDescription 管理分组「name」，≥40dp，打开同一锚定菜单不切 tab，D3）；
#      新建分组 chip 文案「＋ 新建分组」+ contentDescription（D2）；虚拟 tab/移动弹层未归属目标统一「未分组」（D6）；
#      AddWorkspacesDialog（已有工作区多选，已在目标组置灰标「已在「{name}」」，确认批量 assignWorkspacesToGroup + toast 数量）；
#      GroupManageDialog 两段（名称 + 已有工作区多选 + 目录浏览，提交 = pickedExisting ∪ pickedDirs 去重后 newWorkspaceGroupWithPaths）；
#      MoveGroupDialog 末项「＋ 新建分组并移入…」带入当前工作区并切新组 tab；空分组引导卡 GroupEmptyGuide（按 tab 过滤后集合判空，
#      主按钮走同一多选弹层）；工作区菜单 ungroup 直调到未分组 + toast；
#   ④ ViewModel.assignWorkspacesToGroup(paths, groupId) 单入口 saveWorkspaceGroups；Strings zh-CN/en 新键对称 + D6 值对齐。
#   阴控：忽略已有勾选 / 去掉选中态 ⋯ / 漏 add-workspaces / 空态回落全局 sessions / 批量不剥旧组不幂等 ⇒ 单测或本段必红。
missing=""
WG153="$REPO/app/src/main/java/dev/pi/hub/WorkspaceGroups.kt"
WM153="$REPO/app/src/main/java/dev/pi/hub/WorkspaceMenu.kt"
VM153="$VM_MAIN"
UI153="$UI_MAIN"
WG_TEST153="$HUB_TESTS/WorkspaceGroupsTest.kt"
WM_TEST153="$HUB_TESTS/WorkspaceMenuTest.kt"
PICK_TEST153="$HUB_TESTS/WorkspaceGroupPickerTest.kt"
for need153 in 'fun moveWorkspacesToGroup(' 'const val GROUP_MENU_ADD_WORKSPACES = "add-workspaces"'; do
  grep -qF "$need153" "$WG153" || missing="$missing WorkspaceGroups.kt 缺 $need153"
done
grep -qF 'GROUP_MENU_MOVE_DOWN, inRange && index < total - 1),' "$WG153" || missing="$missing 分组菜单边界下移口径变了"
grep -qF 'WorkspaceGroupMenuAction(GROUP_MENU_ADD_WORKSPACES, true),' "$WG153" || missing="$missing 分组菜单缺添加工作区项"
grep -qF 'if (grouped) add(WorkspaceMenuAction("ungroup", MENU_SLOT_MENU))' "$WM153" || missing="$missing WorkspaceMenu 缺 grouped 时 ungroup 直达项"
grep -qF 'fun assignWorkspacesToGroup(paths: List<String>, groupId: String)' "$VM153" || missing="$missing ViewModel 缺 assignWorkspacesToGroup"
grep -qF 'moveWorkspacesToGroup(_state.value.workspaceGroups, canonical, groupId)' "$VM153" || missing="$missing assignWorkspacesToGroup 没走 moveWorkspacesToGroup"
# Ui 接线锚点
grep -qF 'GROUP_MENU_ADD_WORKSPACES -> SheetAction(t("drawer.groupAddWorkspacesMenu"))' "$UI153" || missing="$missing 分组菜单缺「添加工作区…」动作分派"
grep -qF 'drawer.groupManageNamed' "$UI153" || missing="$missing 选中态分组 chip 缺 ⋯ 管理入口 aria"
grep -qF 'drawer.groupCreateChip' "$UI153" || missing="$missing 新建分组 chip 未用「＋ 新建分组」文案"
grep -qF 'private fun AddWorkspacesDialog(' "$UI153" || missing="$missing 缺 AddWorkspacesDialog"
grep -qF 'private fun ExistingWorkspacesPickerSection(' "$UI153" || missing="$missing 缺 ExistingWorkspacesPickerSection"
grep -qF 'private fun GroupEmptyGuide(' "$UI153" || missing="$missing 缺 GroupEmptyGuide 空组引导卡"
grep -qF 'onAddWorkspaces(selectedCustomGroup.id)' "$UI153" || missing="$missing 空组引导 CTA 没走同一多选弹层"
grep -qF 'val selectedCustomGroup = if (searchQuery.isBlank()) {' "$UI153" || missing="$missing 空态未先定位当前自定义组"
grep -qF 'onCreateNew' "$UI153" || missing="$missing MoveGroupDialog 缺新建分组并移入回调"
grep -qF 'drawer.groupCreateAndMove' "$UI153" || missing="$missing 移动分组弹层缺「新建分组并移入…」项"
grep -qF 'groupCreatePresetPaths = listOf(canonicalWorkspacePath(ws.path, st.home).ifBlank { ws.path })' "$UI153" || missing="$missing 新建分组并移入没带入当前工作区"
grep -qF '"ungroup" -> add(SheetAction(t("drawer.groupRemoveAction")' "$UI153" || missing="$missing 工作区菜单缺移出分组直达项分派"
grep -qF 'vm.assignWorkspacesToGroup(paths, targetGroup.id)' "$UI153" || missing="$missing AddWorkspacesDialog 确认没走批量 assignWorkspacesToGroup"
grep -qF 'cleanGroupPaths(pickedExisting + pickedDirs)' "$UI153" || missing="$missing GroupManageDialog 提交未合并已有勾选与新目录"
grep -qF 'newWorkspaceGroupWithPaths(newName, submitPaths)' "$UI153" || missing="$missing GroupManageDialog 提交没传合并结果"
grep -qF 'ExistingWorkspacesPickerSection(' "$UI153" || missing="$missing GroupManageDialog 缺已有工作区多选段"
grep -qF 'drawer.groupInThisGroup' "$UI153" || missing="$missing 已有工作区多选缺「已在「{name}」」置灰标注"
# i18n 新键 + D6 值
for k153 in drawer.groupCreateChip drawer.groupManageNamed drawer.groupAddWorkspaces drawer.groupAddWorkspacesMenu \
            drawer.groupAddWorkspacesTitle drawer.groupAddWorkspacesHint drawer.groupPickExisting drawer.groupPickFromDisk \
            drawer.groupPickExistingEmpty drawer.groupInThisGroup drawer.groupCurrentGroup drawer.groupAddConfirm \
            drawer.groupCreateConfirm drawer.groupAddedCount drawer.groupEmptyTitle drawer.groupEmptyHint \
            drawer.groupEmptyAdd drawer.groupCreateAndMove drawer.groupRemoveAction drawer.groupRemoveDone; do
  grep -qF "\"$k153\" to " "$STRINGS_ZH_KT" || missing="$missing zh-CN 缺键 $k153"
  grep -qF "\"$k153\" to " "$STRINGS_EN_KT" || missing="$missing EN 缺键 $k153"
done
grep -qF '"drawer.groupAll" to "未分组"' "$STRINGS_ZH_KT" || missing="$missing zh-CN groupAll 未统一为未分组"
grep -qF '"drawer.groupAll" to "Ungrouped"' "$STRINGS_EN_KT" || missing="$missing EN groupAll 未统一为 Ungrouped"
# 单测在册（正控+阴控）
if [ -f "$WG_TEST153" ]; then
  for t153 in 'moveWorkspacesToGroup 批量剥旧组 去重 幂等' 'moveWorkspacesToGroup 空 target 或不存在目标等同移出' \
               '阴性控制 批量移动不剥旧组或组内重复必红'; do
    grep -qF "$t153" "$WG_TEST153" || missing="$missing WorkspaceGroupsTest 缺「$t153」"
  done
else
  missing="$missing 缺 WorkspaceGroupsTest.kt"
fi
grep -qF 'workspace-menu-ungroup：已分组时在 move 后加移出分组直达项 未分组时不出现' "$WM_TEST153" || missing="$missing WorkspaceMenuTest 缺 ungroup 正阴控"
if [ -f "$PICK_TEST153" ]; then
  for t153 in 'Ui AddWorkspacesDialog 复用已有工作区多选 已在目标组置灰 确认走批量移动' \
               'Ui 选中自定义组空态按 tab 过滤后集合判空 引导卡走同一多选弹层' \
               'Ui 移动到分组末项新建分组并移入 带入当前工作区并切新组 tab'; do
    grep -qF "$t153" "$PICK_TEST153" || missing="$missing WorkspaceGroupPickerTest 缺「$t153」"
  done
else
  missing="$missing 缺 WorkspaceGroupPickerTest.kt"
fi
if [ -z "$missing" ]; then
  pass "#153 web-group-ux-r2（问题 3 Android）：moveWorkspacesToGroup 批量纯函数 + 分组菜单 5 项顺序（添加工作区…）+ 选中态 chip ⋯ 可见管理入口 + 新建分组 chip「＋ 新建分组」/aria + 虚拟 tab/弹层统一「未分组」 + AddWorkspacesDialog 已有工作区多选（已在目标组置灰/批量移动/toast）+ GroupManageDialog 两段（已有勾选∪目录）+ MoveGroupDialog 末项新建分组并移入（带入工作区并切新组 tab）+ 空组引导卡（按 tab 过滤后集合判空）+ 工作区菜单群组 ungroup 直达 + 双表新键/D6 值 + 单测正阴控在册"
else
  fail "#153 web-group-ux-r2（问题 3 Android）缺:$missing"
fi

rm -f "$UI_ALL"
echo "fails=$FAIL skips=$SKIP"
[ "$FAIL" -ne 0 ] && exit 1
[ "$SKIP" -ne 0 ] && exit 77
exit 0

# 变更记录（pi-hub-android）

## v2.0.11 — 2027-01-01（versionCode 20011；薄壳无端口 http 地址自动补 6768，修复首次连接超时）

- **修复**：新版薄壳首次配置 `http://100.126.217.90` 这类未写端口的 Host 地址时直接访问 80 端口，15 秒超时进配置页；旧版原生端会自动补默认端口 6768 所以能正常配对。`BaseUrlPolicy.kt#normalizeBaseUrl` 现与旧端 `withDefaultPort` 同口径：无端口的 http 地址补 `:6768`（含路径/查询/片段与 IPv6 字面量），https 不带端口保持 443（Funnel/反代不误加端口）；已写端口原样保留。
- **说明**：服务端静态资源本就在鉴权前下发（`serveStatic` 先于 `authenticate`），未建权也能取得登录页；问题根因是地址缺默认端口而非鉴权拦截，无需在 APK 内嵌 Web 资源。
- **门禁**：`BaseUrlPolicyTest` 覆盖 Tailscale IP/带路径/IPv6/https 等补端口判据；`shell-check.mjs` S11 增加默认端口断言与坏样本自证；`bash shell/scripts/gate.sh --all` PASS。

## v2.0.10 — 2027-01-01（versionCode 20010；连接失败不再无限白屏，可回到配置页恢复）

- **修复**：2.0.9 在已保存主机地址不可达（TCP 黑洞/超时）、TLS 证书校验失败（pin 不匹配或非受信证书）或主框架 HTTP 4xx/5xx 时只停在空白 WebView，既没有网络资源也没有改地址入口。主框架加载新增 15 秒看门狗；超时、HTTP 4xx/5xx、TLS 拒绝统一回原生主机配置页并显示原因与当前地址，可直接改地址重试；TLS pin 不匹配时配置页额外提供「清除该主机 TLS 指纹并重试」显式入口（不放开 fail-closed）。
- **门禁/文档**：`shell-check.mjs` 新增 S14 与两条坏样本自证（TLS 拒绝只 cancel 不回配置页 / 去掉超时看门狗），15 项全 PASS；`bash shell/scripts/gate.sh --all` PASS；P40 Pro 真机验证超时、HTTP 错误与自签 TLS 均回到配置页并有错误文案。协议与 web 不变，正式签名 APK 由 CI 按 tag `v2.0.10` 构建。

## v2.0.9 — 2026-12-31（versionCode 20009；系统栏跟随 Web 生效主题）

- **修复**：显式主题与系统深浅色不一致时，系统栏图标/窗口底色仍按系统 `uiMode` 导致对比度不足；新增 `setWebTheme(dark)` L3 桥（第 18 个），薄壳按 Web 实际生效主题更新状态栏/导航栏 appearance 与窗口底色，跟随系统时仍随系统深浅色，主题切换实时与冷启均正确。
- **桥面/门禁**：L3 桥 17 → 18（`ThemeMode.kt`、`ShellBridge.kt`、`MainActivity.kt`、`shell-check.mjs` 与坏样本、`web-shell-bridge.mjs`、`T7-L3-INVENTORY.md` 同步）；`shell-check` 14/14、`--selftest` 20/20、单测与 debug APK 门通过。
- **说明**：协议不变，需与 Server/Web 0.93.16 配套；正式签名 APK 由 CI 按 tag `v2.0.9` 构建，真机补验系统深+显式浅 / 系统浅+显式深两个场景。

## v2.0.8 — 2026-12-31（versionCode 20008；薄壳内跟随系统深浅色，修复 A2-12）

- **修复**：P40 Pro（Android 10 / WebView 11.1.2.334）系统切深色后，系统栏已变暗但 WebView 的 `prefers-color-scheme` 仍为浅色，页面保持浅色。新增 `systemTheme()` L3 桥（返回 `dark`/`light`）并在 `onConfigurationChanged` 派发 `pihub:system-theme` 通知 Web 重取；Web「跟随系统」在薄壳内优先取原生系统主题，实时切换与冷启均跟随，系统栏图标与页面底色一致，显式浅色/深色仍优先。
- **桥面/门禁**：L3 桥 16 → 17（`T7-L3-INVENTORY.md`、`ShellBridge.kt`、`shell-check.mjs` S1/S12、`web-shell-bridge.mjs` 同步）；`shell-check.mjs` 及 `--selftest` 全 PASS。
- **验证**：本地 debug 薄壳在 P40 Pro 真机实测系统深色实时切换与冷启后页面均切到暗色 token（`data-theme=dark`、`--bg=#0f1115`、截图背景 `rgb(21,25,34)`），恢复浅色后回浅色；正式签名 APK 由 CI 构建（tag `v2.0.8`）。协议不变。

## v2.0.7 — 2026-12-30（versionCode 20007；协议 1.24.0 同步与 A4 验证模块）

- **协议同步**：协议生成物、夹具与 `protocol.lock.json` 对齐 `@pi-hub/protocol` 1.24.0（新增 `SESSION_SEARCH_SCOPES`，`protocolVersion=1` 不变）。
- **A4 模块**：新增 `protocol-verifier`（29 例 JVM 协议夹具测试）与 `legacy-compat`（74 个非 UI 源 + 52 单测，可无 `app/` 离线编译测试；旧 `app/` 仍保留，未切默认读者）两个独立 Gradle 模块；旧 `app/` 对应常量加 `// region protocol-verifier` 标记。
- **薄壳**：`shell/` 代码无功能变化，版本号随仓库同步推进；签名 APK 由 CI 构建。

## v2.0.6 — 2026-12-30（versionCode 20006；薄壳登录态立即保存）

- **修复**：薄壳登录后立即强停时偶发回到登录页。在 Web 写入或清除 Keystore 登录标记前，同步刷新 WebView Cookie 到磁盘，不等生命周期回调；登出清除同样立即生效。
- **门禁**：薄壳静态门新增 S13（刷新须在写标记前、不得读 Cookie 值或转 UI 线程）及遗漏刷新坏样本；全量门 PASS。
- **兼容性**：不新增桥方法（仍 16 个），不改 Keystore 与存储格式；协议和旧原生端不变。

## v2.0.5 — 2026-12-29（versionCode 20005；薄壳启动图标）

- **修复**：v2 薄壳补上蓝底白色 π 自适应图标，支持圆形启动器和 Android 13+ 主题图标。包名和签名链不变，可从 v2 正式版直接升级。
- **验证**：本地薄壳全量门和云端工作流检查实际 APK，缺少图标时阻止发布。
- **说明**：区分 v2 Web 登录与旧原生端的设备配对，修正默认构建入口。
- **兼容性**：旧原生端路径测试补齐会话搜索、新会话默认值写入两个已存在的端点；不改协议。

### v2.0.4（仅标签，未发布 APK）

正式构建缩短资源路径，图标检查误报并阻止了上传。v2.0.5 改为按 APK 实际引用解析图标并验证图层。

## v2.0.3 — 2026-12-28（versionCode 20003；薄壳界面/主题对齐与协议同步）

- **界面/主题对齐**：薄壳首配页、浅色/深色主题与系统栏适配对齐旧原生（`feat/ui-parity-r1`），补充对应资源与静态门 S12；首配失败回配置页可重试。
- **协议同步**：生成物/夹具/协议锁同步会话推理档位字段（`thinkingLevel` additive），`protocolVersion=1` 不变。
- **门禁**：`shell/scripts/gate.sh --all` PASS；旧原生历史静态门 #104/#147 对齐现行搜索两字段与插件写路由退场语义，`scripts/gate.sh --fast` 全绿。
- **版本**：`shell/app/build.gradle.kts` versionCode `20003` / versionName `2.0.3`；原生 versionName 仍 `0.67.0`。

## v2.0.2 — 2026-12-27（versionCode 20002；薄壳首次安装主机地址配置，修复默认 127 连不上）

- **修复**：薄壳首次安装不再回落到硬编码 `http://127.0.0.1:6768`（手机自身，必然连不上主机）；无保存地址时显示原生主机地址配置页，保存后加载同源 web。
- **地址策略**：新增 `BaseUrlPolicy.kt#normalizeBaseUrl`（省略协议补 `http://`、仅 http/https + host、拒绝 userinfo/畸形串），JVM 单测 `BaseUrlPolicyTest` 覆盖；intent extra `shell.baseUrl` 仍优先并校验。
- **失败恢复**：主框架 `onReceivedError` 回到配置页并带错误描述与当前地址，可直接改地址重试；返回键在配置页退出。
- **门禁/文档**：`shell-check.mjs` 新增 S11（主机地址首配 + 禁 `DEFAULT_BASE_URL`，含坏样本自证）；`shell/README.md` 同步。`gate.sh --all` PASS。

## v2.0.1 — 2026-12-27（versionCode 20001；薄壳 protocol.lock 1.22.0 对齐 + T9 S10 承载面收口）

- **协议生成物/夹具/锁同步 1.22.0**：`app/src/main/java/dev/pi/hub/ProtocolGenerated.kt`、`app/src/test/resources/protocol-fixtures.json`、`protocol.lock.json` 对齐 `@pi-hub/protocol` 1.22.0（含 `ui_request` masked/sensitive additive、`plugins_unavailable`）。
- **会话索引复制瘦身**：原生端 resume 命令索引只保留所需字段（title/cwd），删冗余复制与测试夹具（零协议破坏）。
- **薄壳 S10 承载面锁死（T9 收口）**：`shell/scripts/shell-check.mjs` 锁定 web-only `ui_request` masked 渲染路径（薄壳 Kotlin+assets 零 `ui_request`/`session-ui-answer`/密码渲染旁路、不内嵌 web 副本），`shell/README.md` 同步说明。
- **版本**：`shell/app/build.gradle.kts` versionCode `20001` / versionName `2.0.1`；原生 versionName 仍 `0.67.0`（compat 矩阵行不变）。

## v0.67.0 — 2026-12-25（versionCode 105）

- **状态标签语义统一**：会话行/活跃清单 live-idle 统一「空闲」/Idle（原「运行中」合并至此）；「生成中」只用于 active/streaming；保留待唤醒/不活跃；子代理 running 改「进行中」；工具执行中保留动作语境。
- **抽屉分组/新建入口重设计（web-group-ux-r2 D1–D9）**：新建会话单按钮语义（当前上下文直建）；虚拟分组 tab 与移动弹层统一「未分组」/Ungrouped；选中自定义组 chip `⋯` 管理入口（40dp，contentDescription 完整，不切 tab）；新建分组文字 chip「＋ 新建分组」；工作区菜单新增「移出分组」（仅已分组）；无分组不显示额外占位；不做组间拖拽/分组内工作区多选。
- **补齐加入现有分组能力**：`AddWorkspacesDialog` 已有工作区多选（已在目标组置灰标「已在「{name}」」）批量移入；「移动到分组…」首项未分组、末项「＋ 新建分组并移入…」；新建分组弹层两段（已有工作区多选 + 保留目录浏览）；空分组引导卡与按 tab 过滤后的空态判据；分组菜单顺序统一为重命名/上移/下移/添加工作区…/删除。
- **纯函数**：`WorkspaceGroups.kt#moveWorkspacesToGroup(groups, paths, targetGroupId)`（幂等/批量剥旧组/去重/空 target=移出）。
- **测试/门**：`check-i18n --android --strict-zero` PASS（1327 键对称）；`:app:testDebugUnitTest` 1634 tests PASS；`check-ui.sh` fails=0（含新断言块）；跨端夹具 `workspace-menu` 增 ungroup、`workspace-groups` 增批量/tab-indicator 用例。

## v0.66.1 — 2026-12-25（versionCode 104）

- **协议锁同步 1.20.0**：`protocol.lock.json` 同步 `packageVersion` 1.20.0（additive capabilities `attach-relay`/`attach-rewind`；契约 sha 与生成物/夹具快照不变）。
- **文档/路径迁移**：源码/测试注释与 `docs/` 内部计划路径 `.pi/plans/` → `plans/`；`scripts/gate.sh` / `scripts/gen-intent-fixtures.mjs` 路径同步（意图夹具资源 `source` 字段同步，655 夹具逐字节一致）。
- **CI 依赖口径**：客户端协议自足步骤改为 `npm i --no-save pi-hub-protocol@latest`（不再钉 `^1.3.0`）；`docs/PROTOCOL-SYNC.md` / `docs/UI-CONVENTIONS.md` 同步。
- **测试/门**：`bash scripts/gate.sh --fast` FAIL=0 SKIP=0；`gen-intent-fixtures --check` 与 `protocol-check` 通过（无代码行为变更）。

## v0.66.0 — 2026-12-24（versionCode 103）

- **回退保真**：`RewindPoints.kt` 默认新增 `bashExecution`/`compaction`/`branchSummary`/`systemEntry` 点位（landing=at，expectedLeaf=entry.id）；新增 `includeAll`（`RewindPickerState.includeAll` + `toggleRewindIncludeAll`）与选择器「显示全部条目」复选框（≥40dp / Role.Checkbox / semantics），打开后列出 `label`/`modelChange`/`thinkingLevelChange`/`contextEdit`/`custom`/`sessionInfo`；`usage` 与未知类型永不列；补齐 summary/label/modelId/thinkingLevel/targetId/customType/name/command 预览字段。
- **文案与只读**：`Strings` 双表新增 11 键（含拆分键 `rewind.pickerKindCustomMessage`=注入消息，`pickerKindCustom` 改绑 custom 条目），共 46 键与 web 同名同值；只读保持服务端判定（`rewindToEntry` 仍 readOnly=false 预拦、attach 409 `attached_read_only` 映射不变，不新增客户端 peek/attach 预拦）。
- **多端适配 r1**：剪贴板统一 `copyToClipboard`（API 33+ 不自弹 Toast）；无障碍/触控目标 ≥40dp；浅色主题 token 补齐与 CJK 标点双表化；新建工作区弹窗减负（候选限高 320dp）。
- **审计批次语义对齐**：UI 请求状态机 `UiRequestState` + M3 `AlertDialog`；斜杠命令语义对齐 web 并接入子命令补全；子代理语义 `SubagentRuns` 归一；草稿本地持久化编辑恢复；sudo bridge 掩码审批（PasswordVisualTransformation）；路径/格式纯函数对齐 web；目录浏览器 `HostDirBrowser` 单实现 + `PiDialog` 共享壳 + Insets 单出口；`ProtocolClient` 能力协商/重试/幂等/摘要；消费 `health.capabilities` 门控 prompt 幂等键；协议锁/生成物同步 1.19.0。
- **搜索/排序修复**：搜索与抽屉过滤不存在工作区并剥附件尾注；首屏建立排序基线并补齐交互档上一版组序。
- **测试/门**：`RewindPointsTest` 扩到 25 条正控+阴控，`RewindHereEntryTest` 同步；`:app:testDebugUnitTest` 1606 tests / 0 failed；`check-ui.sh` 161 PASS（含 #149）；`check-i18n --android --strict-zero` 与 `--shared` PASS。

## v0.65.1 — 2026-12-23（versionCode 102）

- **思考正文对齐**：`ProcessReasoning` 正文与「全文」按钮起点由 16dp 改为 14dp，与工具行展开内容（4dp 行缩进 + 10dp 内容缩进）同一文字起点；r13 静态门 B6 回归绿。
- **测试/门**：`ProcessRowLayoutTest` 缩进锚点同步 14dp；`check-ui.sh` fails=0；`:app:testDebugUnitTest` 全量绿；`gate.sh --fast` FAIL=0 SKIP=0。


## v0.65.0 — 2026-12-23（versionCode 101）

- **会话索引快捷复制**：会话行长按/⋮ 列表菜单新增「复制会话索引信息」，`SessionIndex.kt` 生成与 Web 同口径的 resume 命令 + 实际 jsonl 路径/消息数/年龄/标题/cwd/model；年龄优先文件 mtime。
- **继承子代理归属门**：消费 `GET /v1/subagents` 的 `steerable`/`ownerSessionId`，交接前旧会话 run 禁用 steer 并提示旧会话不能继续指挥；`409 not_steerable` 映射本地化文案。
- **绿点回归修复**：组头绿点排除当前会话（`currentId`，对齐 Web）；`LiveFrame.applyLivePatchToRow` 仅忙态/收口时接受 `updatedAt`，已读会话移开焦点后不再复亮。
- **测试/门**：`:app:testDebugUnitTest` 全量绿（`SessionIndexTest` 7、`LiveFrameTest` 14、`DrawerStatusIndicatorTest` 8 等）；`check-ui.sh` fails=0；`check-i18n --android --strict-zero` PASS；协议锁升级 `pi-hub-protocol@1.18.0`。

## v0.64.0 — 2026-12-23（versionCode 100）

- **最近活跃排序提交式提升**：新增 `RecentReport.kt`，仅当 `statusBadge == UNREAD` 的绿色正式汇报出现或时间戳更新时才提升会话/工作区；工具调用、流式中间进度、完成但无绿点（已读/error/aborted/非最新/当前会话）不重排。
- **刷新按钮索引与工作区排序更新**：新增 `WorkspaceRefresh.kt` 与刷新对账接线，剔除失效/别台/其它主机索引并按当前排序重算工作区；加服务端工作区表可信守卫（断网/5xx 或旧服务端 `supported:false` 时不裁剪）；搜索补拉/组内翻页/查全部/删会话等 sessions 更新点同步 `commitRecentReports`。
- **设置页主机切换/插件管理/模型网关分类**：设置页主机切换上提、主机内插件搜索/安装/删除面板、模型网关分类配置。
- **过程块与队列修复**：过程行正文加宽、思考与工具显示用时、长思考折叠仅折当前项并回锚；队列 followUp 清理/抽屉顶栏防抽搐/会话缓存回放与前轮补单。
- **测试/门**：`:app:testDebugUnitTest` 1494 tests / 0 failed（`RecentReportTest` 8 条含正/阴控）；`check-ui.sh` fails=0；协议锁升级 `pi-hub-protocol@1.17.0`。

## v0.63.0 — 2026-12-22（versionCode 99）

- **分组交互统一（R2）**：已有分组气泡单击只选中、长按（≥400ms）弹锚定菜单（重命名/上移/下移/删除，首末项边界禁用），重命名改为气泡内联输入（Enter 提交、Esc 取消）；新建分组弹层只保留新建表单（名称 + 多目录选择）。
- **抽屉顶栏随滚收起（R3）**：新增 `DrawerTopBar.kt` 纯函数（下滚 ≥48px 收起、上滑/回顶唤回、抖动阈值不闪烁、搜索与多选态强制显示）；`Ui.kt#DrawerContent` 经 `snapshotFlow` 推进并用 `AnimatedVisibility` 包裹顶栏。
- **测试/门**：`:app:testDebugUnitTest` 全绿；`check-ui.sh` fails=0；`gate.sh --fast` PASS；`check-i18n --android --strict-zero` PASS。

## v0.62.0 — 2026-12-22（versionCode 98）

- **主机详情模型与网关配置面板**：新增 `PiConfig.kt`/`PiConfigPanel.kt`，展示并写回原生 pi 网关 URL/key（脱敏摘要、留空保持/显式清除、支持新建 `custom.*` provider、OAuth 仅信息占位）；状态按 hostId 隔离，key 仅 `remember` 不落盘。
- **新会话顶部标题**：显示当前工作区名（`workspaceName(cwd)`）。
- **测试/门**：`:app:testDebugUnitTest` 1433 tests / 0 failed；`check-ui.sh` fails=0；`check-i18n --android`、`protocol-check`、`platform-layer-check` PASS。


## v0.61.0 — 2026-12-22（versionCode 97）

**按主机隔离 + 测速/更新幂等 + entryId 即时编辑/回退 + 意外终止展示 + B-37 内联选择与摘录图片卡片**

- **按主机隔离（R6）**：新增 `HostPrefs.kt`（`PREF_SCOPE_TABLE`/`HostScopedPrefs`/`clearHost`），recentCwds/activeCwd/pinned*/workspaceGroups/collapsed/drafts/readAt/processFolded/pendingModel 全部按 `<base>.<hostId>`；`selectHost` 统一 `rebuildForHost` + `HOST_SCOPED_RESETS` 归零；`deleteHost` 清 prefs/磁盘缓存/内存草稿与附件；`HubImageStore` 按 host 分目录；新增 `HostPrefsIsolationTest`/`HostScopeTableTest`。
- **测速唯一真源（R7）**：`AddressPick.kt` 纯函数 + `UiState.probesByHost` 按 `(hostId, normalized address)` 合并写回；删改地址/切主机/删主机清对应键（P2 补 `deleteHost` 清 `probesByHost` 与零台分支复位）；`AddressProbesTest` 7 条正/阴控。
- **远程更新幂等（R8）**：`AdminPoll.kt#serverUpdateDecision`（Update/AlreadyCurrent/Downgrade/Unknown）；`updateHubFor` 同版本提示并跳过 `adminUpdate`，降级提示跳过；`AdminPollTest` 覆盖。
- **entryId 即时编辑/回退（R9）**：`Api.kt` confirm/merge 写可选 `entryId` + `planLiveUserEntryIds` 旧服务端对账；流式中编辑/回退 `abortAndAwaitSettled` 后再 `/tree`/重发（`RewindPoints`/`EditResendPlan` abortFirst）；`UserEntryIdTest` 17 条。
- **意外终止/错误收尾（R5）**：`ChatMessage`/`LiveFramePlan`/`Ui`/`ProcessGroup` 透传空正文终态/`errorMessage`，`ui.termination*` 双表；`HistoryBlocksTest`/`LiveFramePlanTest`/`ProcessGroupTest`/`StringsTest` 补正/阴控。
- **B-37 内联选择 + 摘录图片分享卡片**：`SelectableText.kt` 改 `SelectionContainer` + 自定义浮条（复制/全选/分享；分享读选区后恢复原剪贴板，失败不分享旧剪贴板）；`ShareCard.kt`/`ShareCardRender.kt` Canvas+StaticLayout 深色引用卡片 PNG（FileProvider 分享/MediaStore 保存，底部预览弹层）；`shareCard.*` 双表 11 键与 web 同值；`ShareCardTest` 5 条 + 夹具 `share-card-*`。
- **测试/门**：`:app:testDebugUnitTest` 127 suites / 1419 tests / 0 fail；`check-ui.sh` PASS；`check-i18n --android --strict-zero` PASS；`scripts/gate.sh --fast` FAIL=0（白名单补登记 `ShareCardRender.kt`/`DialogScroll.kt`，A6 常量化跨纯文件校验）。


> 一个 tag = 一个可安装版本；`v*` tag 会触发 CI 出**签名 release APK** 并挂到 GitHub Release
> （资产名 `pi-hub-android-<tag>-release.apk`，见 `.github/workflows/ci.yml`）。
> `versionCode` 单调递增、`versionName` 与 tag 同名（去掉 `v`）——两者都在 `app/build.gradle.kts` 里。
> 版本号对不上时以**本文件 + tag** 为准：先改 `versionName/versionCode`，再打 tag。

## v0.60.0 — 2026-12-21（versionCode 96）

**分享会话修复 + 远程更新反馈/服务端 changelog + 排队消息投递即清理 + README 精简**

- **分享会话（ANDROID-SHARE-DESIGN Phase 1）**：以 `Share.kt` 纯函数为真源统一 `shareLineFor`/`buildTurnShareMarkdown`；修 user 正文丢失与标题重复/缺换行；标题取首行去前导 `#`；工具行有 `toolArgs` 时带首行摘要（80 字符+`…`），否则回落 `- 工具: name`；`ShareTurnTest` 13 条 + `check-ui #136`。
- **服务器远程更新反馈**：轮询文案由「第 n 次检查」改为「已等待 {sec} 秒」；更新成功弹窗（版本 + 服务端 changelog，`/v1/update` 6s 超时兜底仍弹成功提示），关于页新增服务端更新内容段；`AdminPollTest` 20 条 + `check-ui #137`。
- **排队消息清理**：`user_message` 到达即按回显文本清理本地 `queueSteering/queueFollowUp/queueItems` 与附件登记（`QueueOps.removeDeliveredQueuedText`）；服务端队列影子同步按 `user_message` 对账广播权威 `queue` 帧；`QueueOpsTest` 43 条 + `check-ui #138`。
- **README 精简**：GitHub README 去旧截图/过期版本与流水账，保留功能分组、下载/构建/6 位码配对/教程入口。
- **测试/门**：`:app:testDebugUnitTest` 1343 tests / 0 fail；`check-ui.sh` 150 PASS；`check-i18n --android --strict-zero` CJK=0。

## v0.59.0 — 2026-12-21（versionCode 95）

**用量统计可滚动弹层规范 + 过程块/系统通知回到此处 + 附件多选意图 B-36 + 单一生成中**

- **长内容弹层可滚动规范（需求 5）**：新增 `DialogScroll.kt#ScrollableDialogBody`（标题固定/正文可滚/按钮区固定），修复 `UsageDialog` 截断并统一接入更新日志等长内容弹层；`docs/UI-CONVENTIONS.md §6` + `check-ui.sh #133` 门禁。
- **回到此处（需求 6）**：`NotifyTagRow`/`ProcessReasoning`/`ToolRow`/`ToolResultRow` 支持长按「回到此处」，系统通知/`custom_message` 对照 pi 原生 landing（before/at），缺 entryId 诚实提示；40dp + 无障碍；`RewindHereEntryTest` 与 `#134`。
- **附件多选意图 B-36（需求 2）**：`planAttachmentAdds`/候选/计划迁入纯 `AttachmentIntent.kt`，`ViewModel.addAttachments` 按 accepted 顺序入列、首错 key 本地化；`OpenMultipleDocuments`/`PickMultipleVisualMedia` 保持；`#135`。
- **生成中文案**：双端统一单态 `ui.generating`（生成中…/Generating…），移除等待首个输出与按 token 分支。
- **测试/门**：`:app:testDebugUnitTest` 1325 tests / 0 fail；`check-ui.sh` 147 PASS；`check-i18n --android --strict-zero` CJK=0；cross-portable spec/parity/behavior 全绿。

## v0.58.0 — 2026-12-21（versionCode 94）

**选择文本弹窗修复 + 附件跨端可见（图片缩略图/全屏查看器）+ 协议锁 1.14.0**

- **选择文本弹窗 UI 重叠修复（android-select-text-overlap-r1）**：`SelectableTextDialog` 从 Compose `Dialog`+`AndroidView(ScrollView)` 改为纯原生 `android.app.Dialog` 纵向分段布局（标题→封顶可滚正文→提示→两行按钮）；根因是嵌入 `AndroidView` 不裁剪且 ScrollView 以 UNSPECIFIED 量全文高度，正文越界盖住标题/提示/按钮。保留系统选择手柄/ActionMode、全选/复制选中/分享选中/系统处理/关闭全部行为与文案；`SelectableTextTest` 6 条正/阴控。
- **附件跨端可见（attachment-cross-client-visibility-r1）**：`Api.kt` 解析 history/SSE `attachments`（纯图空 text 消息不再丢弃，`attachmentsFromEchoTail` 按扩展名判图，回显合并服务端附件不双气泡）；`AttachmentIntent.kt` hub-only 图片 tap 改 `PREVIEW_IMAGE`（与 web 对齐，夹具 177 条同步）；`ImageViewer.kt` 新增 hub 路径图片加载（Bearer 下载 `/v1/files`、内存 LRU + 磁盘缓存、降采样、失败占位），缩略图与全屏查看器均可显示另一端发的图片。
- **协议锁**：`protocol.lock.json` 与生成物同步 `pi-hub-protocol@1.14.0`（attachments additive；protocolVersion 1）。
- **测试/门**：`:app:testDebugUnitTest` 1307 tests / 0 fail；`check-ui.sh` 144 PASS；cross spec 501 断言；`check-behavior-intents` FAIL=0；`check-i18n --android` PASS。

## v0.57.6 — 2026-12-21（versionCode 93）

**修复：排队中消息面板快捷编辑区正文空白；注释编号对齐 X49/X50**

- **Bugfix（排队消息预览）**：`Ui.kt#ComposerQueueRow` 由单 `Row` 改为两行：第 1 行正文（+来源徽标）独占全宽（`maxLines=3`），第 2 行切 kind/↑/↓/编辑/撤回动作右对齐；修复 360dp 屏 5 个固定宽按钮吃满行宽导致正文 `weight(1f)` 被压成 0 宽画成空白、末位「撤回」溢出屏外。回调/disabled/40dp/contentDescription/Tooltip 语义不变；`ComposerPanelTest` 新增源码锚点回归（正控+阴控上限），`check-ui.sh` #70 追加正反控（PASS=144）。
- **P2-1 注释编号**：N4/N5 相关注释与 check-ui #130/#131 标签旧编号 X23/X24 改为现行 X49/X50（10 处 X23 + 7 处 X24，零行为变化）。

## v0.57.5 — 2026-12-21（versionCode 92）

**N6 任意点位回退 + N4 分组多选目录 + N5 动作 icon/长按统一 + 双端对齐 an1/an2；协议锁 1.13.0**

- **N6 回退到任意点位（rewind-any-point-r1 android-rewind-any）**：新增纯 Kotlin `RewindPoints.kt`（分类 user/system/assistant/interrupted/toolResult/customMessage、landing before/at、旧分支、dangling_tool_call warning、过滤/环安全、`rewindConfirmPlan`、`rewindCommandText`）；`ViewModel.rewindToEntry` 同会话 `/tree <entryId>` + 重拉 `/history`（不 fork/不换会话/不自动 send，流式拦）；`RewindPickerDialog`/`RewindConfirmDialog`（当前 leaf/warning/旧分支开关/≥40dp）；入口：会话菜单「回退到任意点位…」+ assistant/工具行长按 sheet「回退到此处」（不改 B-27 表）；Strings 35 键双端同值；`RewindPointsTest` 19 条正/阴控。
- **N4 新建分组多选目录（n4-android）**：`GroupDirPicker.kt` + `GroupManageDialog(createOnly)` 内嵌多选目录浏览器、「添加当前目录」/已选移除/提交校验（`newWorkspaceGroupWithPaths`）；真机取证 `DEVICE-VERIFY.md` N4 节（降级路径实测，成功提交由单测+#130 覆盖）。
- **N5 动作 icon 与编辑语义统一（n5-android）**：回滚/编辑文案改为同会话（旧分支保留，不新建会话），`TURN_ACTION_ICON_KEYS` 5 键同序 + `Share` 端适配排后；user 长按/复制/原地编辑与 web 对齐；真机取证 `DEVICE-VERIFY.md` N5 节（4 项 PASS）。
- **双端对齐 an1/an2（dual-client-align-r2）**：抽屉搜索/首运引导/插件面板/服务器状态/用量行/工作区菜单/消息菜单（`MessageMenu.kt` B-27）/触控目标/草稿等意图对齐，新增 `MessageMenu.kt`、`DrawerSearch.kt`、`Plugins.kt`、`ServerStatus.kt`、`LiveSlot.kt`、`SettingsRegistry.kt`、`TouchTargets.kt`、`WorkspaceMenu.kt` 等纯叶子与对应单测；`intents-fixtures.json` 同步 29 域。
- **协议锁**：`protocol.lock.json` 与生成物同步 `pi-hub-protocol@1.13.0`（bridge 事件/端点契约已入锁；客户端掩码/确认 UI 消费属 Lane3）。
- **测试/门**：`:app:testDebugUnitTest --offline` 1292 tests / 0 fail；`check-ui.sh` 144 PASS / 0 FAIL / 0 SKIP（最大 #132）；`check-i18n --android --strict-zero` 1043 键/CJK=0；`--shared` align=0 exempt=4。

## v0.57.4 — 2026-12-20（versionCode 91）

**排队消息撤回/编辑时已发图片随之消失（user-todo-20261220 lane c，N3）**

- **分支 B 口径**：`queueEdit`/`queueEditAll`/`abort` 回填输入区时只恢复文本与文档，跳过图片附件（`restoredQueuedAttachments` 过滤 `isImage`）；同步 `INTERACTION-SPEC X10` 与 `check-ui.sh` 断言。
- **`sentAttachments` 生命周期收口**：`rememberSentAttachments` 空附件也删旧正文键；撤回/编辑/全部编辑/停止/编辑重发/排队失败清理对应键并落盘（空表同步移除缓存）；避免之后同文本回显/历史/reopen 把已撤回图片重新贴回。
- **测试/门**：`AttachmentInteractionTest`/`UserEchoMergeTest` 补正控+阴控；`:app:testDebugUnitTest` 1092 tests / 0 fail；`check-ui.sh` 139 PASS / fails=0；`bash plans/user-todo-20261220/gate.sh --lane c` rc=0（含 cross-spec / behavior-intents）。

## v0.57.3 — 2026-12-19（versionCode 90）

**排队/插队消息独立底部弹出面板 +「＋」面板点 × 收回后不再重开**

- **排队独立底部弹出面板（android-queue-sheet-r1）**：输入栏「排队 N」徽标点击改为打开独立 `ModalBottomSheet` 底部弹出面板（标题「排队中消息」+ 关闭，内容复用 `ComposerPanelQueue`：插队/排队分组、来源徽标、换 kind、↑↓ 改序、每条编辑/撤回、撤回并编辑（全部）、空态）；「编辑 / 全部编辑」先收起 sheet 再回填输入框；「排队」不再夹在 ＋ 功能面板（`composerPanelItems()` 8→7 项）。i18n 新增 `queue.sheetTitle`。
- **＋ 面板点 × 无法收回修复**：根因 `PopupProperties(focusable=false)` 的 outside-dismiss 在 DOWN 收起、同手势 UP 又命中宿主把 `panelExpanded` 置回 true；改为 `PopupProperties(focusable = true)` 让弹层独占外部触摸（同一次点击不再透传宿主），保留只开/无 toggle 语义与正反断言。
- **测试/门**：`ComposerPanelTest` 18 条、`QueueOpsTest` 32 条，`:app:testDebugUnitTest` 全量 tests=1087 / fail=0（reviewer `--rerun-tasks` 独立重跑）；`check-ui.sh` 138 PASS / fails=0 / skips=0；`check-i18n --android` 1076/1076、硬编码 CJK=0；`bash plans/android-queue-sheet-r1/gate.sh --lane review` rc=0（pass=9 fail=0），reviewer PASS-WITH-NOTES（P1 已关闭，无阻断）。

## v0.57.2 — 2026-12-19（versionCode 89）

**协议锁同步 pi-hub-protocol 1.12.1（无用户可见行为变更；含 v0.57.1 全部修复）**

- `protocol.lock.json` 的 `packageVersion` 1.12.0 → **1.12.1**（契约 sha 不变 a7abd…；契约包 1.12.1 发版同步）。
- 用户可见变更同 v0.57.1：抽屉工作区工具栏三键仅图标 + 1.5s 短暂气泡；「＋」功能键面板点 × 收起后不再立即重开（只开语义 + 5 条回归/阴控单测）。
- 说明：v0.57.1 tag CI 因 npm `pi-hub-protocol` 旧版签名不匹配（旧 1.12.0 契约 sha≠锁）失败；本版随契约包 1.12.1 发布后重打绿 tag。

## v0.57.1 — 2026-12-19（versionCode 88）

**抽屉工作区工具栏统一（仅图标 + 短暂气泡）与「＋」功能键面板点 × 立即重开修复**

- **抽屉工具栏对齐（drawer-toolbar-parity-r1）**：工作区标题行三键统一仅图标（排序键去掉常驻文字「最近活跃」，保留无障碍 contentDescription）；点击/切换弹约 1.5s 短暂悬浮气泡（排序=当前档位、一键已读=「已全部标为已读」、刷新=「正在刷新…」→「已刷新」，失败留既有错误横幅）；一键已读不再写常驻 `uiNotice`。对齐 web 端 `toast` 口径；`INTERACTION-SPEC` X7/X21 已登记，A12 入口基线实测 256/250/15 不变。
- **功能键面板收起修复（composer-panel-toggle-r1）**：根因是 `Popup(focusable=false)` 的 outside-dismiss 在 DOWN 先把 `panelExpanded` 置 false、同一手势 UP 又触发按钮 toggle 写回 true；改为两处 `clickable(enabled = !panelExpanded) { panelExpanded = true }`（只开），收起统一走 Popup dismiss；新增纯函数 `ComposerPanelToggle` 与 5 条回归/阴控单测，`check-ui.sh` 同步正向原子改写+反向断言。
- **单测/门（实跑）**：`DrawerToolbarHintTest` 5 条、`ComposerPanelTest` 15 条；`bash plans/drawer-toolbar-parity-r1/gate.sh --lane a`（pass=8/0/0）、`bash plans/composer-panel-toggle-r1/gate.sh --lane a`（pass=7/0/0）；`:app:testDebugUnitTest` 全量通过；`check-ui.sh` fails=0；`check-i18n --android` 双向相等；`check-behavior-intents` PASS。
- **说明**：`ProtocolPathsTest.kt` 同步契约端点清单 `admin-diagnostics`（修复预存漂移，仅测试清单）。

## v0.57.0 — 2026-12-19（versionCode 87）

**重启控制台（活跃会话全量明细 + 逐会话勾选重建 + 自定义继续提示）**

- **主机详情「服务器运维」→ 重启控制台**：点「重启服务器 / 更新服务器」弹出 `RestartConsoleDialog`，全量列出会被打断的活跃会话（不再只显示前 6 条）：标题、内容摘要、工作区、pid、生成中；每行复选框可独立选择「重启后重建并投继续提示」，可「全选 / 全不选」，可填一条自定义继续提示（留空用默认）；不可重建的行（缺会话文件/空会话/inactive）仍显示但禁用勾选并注明原因。确认时发 `resumeSessions`（全选=省略走服务端全部语义；子集=白名单）与 `resumePrompts`。
- **运维卡结果逐行展示**：上次重启中断的会话全量列出并逐行标注 `已重建并投「继续」/ 已重建 / 未勾选重建 / 跳过：<原因>`（i18n 原因标签），不再 take(5) 截断；live 会话行同时显示可重建数量。
- **Api/ViewModel 接线**：`LiveSessionInfo` 增 `preview/cwd/pid/liveness/inactive/meaningful/resumeEligible/resumeSkipReason`；`InterruptedSession` 增 `continueNotified/resumeSelected/reason/prompt`；`adminRestart` / `adminUpdate` 增 `resumeSessions` / `resumePrompts`（旧服务端缺字段按默认降级）。
- **单测/门（实跑）**：`AdminPollTest` 新增 `adminResumeSelection` / `adminResumePrompts` / `adminSkipReasonLabel` 用例；`:app:assembleDebug :app:testDebugUnitTest` BUILD SUCCESSFUL；`check-i18n --android --strict-zero` PASS（1053 键双向相等）；`check-ui.sh` fails=0；A12 棘轮基线经复审 247→251（新增 4 个入口）。

## v0.56.1 — 2026-12-19（versionCode 86）

**分组切换条收敛 + 路径联想排除自身候选（web-group-ux-r1，X19/X20）**

- **分组切换条（X19）**：不显示「未分组」chip，未归属任何自定义分组的工作区只出现在「全部」，无自定义组时仅「全部」；末按钮改为「新建分组」（只开新建表单 createOnly 弹层，建完自动关层）；完整分组管理（改名/上移下移/删除二次确认）改为再次点击当前已选中的自定义组 chip 进入（与 web 同口径）。
- **路径联想排除当前输入自身（X20）**：`localPathSuggestions` 与 `PathSuggestionList` 的 hostEntries 排除与当前完整路径同值的自身候选，选完/输入完整目录后不再出现同名候选行（与 web `cwd-picker.js` 同口径）；新建工作区弹层保持只输路径，无重复模型选择。
- **单测**：`WorkspaceGroupsTest` / `PathDisplayTest` 更新并新增无未分组、自身候选排除用例；`:app:testDebugUnitTest`（目标用例）BUILD SUCCESSFUL。
- **门（实跑）**：`check-ui.sh` fails=0（#123 更新 + 新增 #124）；`check-i18n --android --strict-zero` PASS；`:app:testDebugUnitTest --tests WorkspaceGroupsTest --tests PathDisplayTest` BUILD SUCCESSFUL。

## v0.56.0 — 2026-12-19（versionCode 85）

**工作区自定义分组 + 固定标记 / 列表菜单精简**

- **工作区自定义分组（workspace-groups-r1，X19）**：新增 `WorkspaceGroups.kt` 纯函数（手写 JSON 解析、零 Android 依赖；坏值归一化、移动剥旧组、分组 CRUD/顺序、tab 过滤口径，与 web `workspace-groups.js` 同形）；抽屉顶部分组切换条（全部 / 自定义组 / 未分组 + 管理分组），点 chip 快速过滤切换，非搜索态先过滤再走排序三档与 `pinnedFirst`，搜索态隐藏并跨全部分组；工作区菜单加「移动到分组」；分组管理弹层支持新建/改名/上移下移/删除二次确认；本地偏好 prefs `workspaceGroups`（不改协议）。
- **固定标记 + 会话列表菜单精简（web-pin-menu-r1 U1/U2）**：工作区组头/会话行显示主题色图钉「已固定」；会话列表长按菜单只留列表级操作（重命名/删除/回收槽位/多选/固定），内容级操作（复制为新分支/导出分享/压缩上下文/压缩前历史）移入会话内 `SessionContentTarget` 菜单（顶栏 MoreHoriz 入口）。
- **单测**：新增 `WorkspaceGroupsTest`（14 条：归一化/往返/移动幂等/CRUD/顺序/tab 过滤/阴控对照）；全量单测通过。
- **门（实跑）**：`check-ui.sh` fails=0（新增 #123）；`check-i18n --android --strict-zero` PASS（zh-CN=en=1013，CJK 0）；`:app:testDebugUnitTest` BUILD SUCCESSFUL。

## v0.55.0 — 2026-12-18（versionCode 84）

**渲染层隐藏 acceptance-report 报告块 + 0.54.0 真机取证落盘**

- **用户视图不暴露 acceptance-report 块**：`Markdown.kt#parseMarkdown` 遇到已闭合的 ```` ```acceptance-report ```` 围栏（lang 大小写不敏感、去空白）整块跳过、不渲染代码卡片；未闭合围栏按普通代码块渲染到文末，不吞后文；与 web `markdown.js` 同口径，原始会话文件不动。
- **单测**：新增 `MarkdownTest`（4 条：普通 `json` 代码块照常渲染 / 小写围栏隐藏 / 大写含空白隐藏 / 未闭合不吞后文）。
- **真机取证落盘**：`plans/mobile-r3/DEVICE-VERIFY.md` 补 v0.54.0 段，`r054-01..12-*.png` 12 张截图入库。

## v0.54.0 — 2026-12-18（versionCode 83）

**平台可移植性门 + 纯函数抽离（A14 存量清零）+ 协议自足默认转绿**

- **A14 存量清零**：`Attachments.kt` 的 `attachmentTapAction`/`pendingAttachmentTap`/`messageAttachmentTap` 抽到 `AttachmentIntent.kt`，`Ui.kt#workspaceHeaderIndicator` 抽到 `WorkspaceHeader.kt`（纯 Kotlin，无平台 import；调用点与单测同步）。
- **多选/菜单纯函数与语义修复**：新增 `Selection.kt`（全选/工具条显隐/行点击/切换 + `sessionSelectionAfterToggle`）与 `MenuPlacement.kt`（触点菜单定位）；取消最后一项自动退出多选态；`Ui.kt`/`ViewModel.kt` 改调用。
- **平台层棘轮 + 平台 API 白名单**：新增 `scripts/platform-layer-check.mjs` + `platform-whitelist.txt`（20 文件带理由；P1 导入棘轮 + P2 纯逻辑占比 ≥19.2%）；协议自足 `protocol-check.mjs` 默认候选补兄弟仓 `../pi-hub-protocol`，本地 `--fast` 由 77 转 0（`--selftest` 11 组）。
- **跨端行为夹具**：新增 `ParityFixtureTest.kt` 读 `intents-fixtures.json`（78 条夹具，跨端 51 条）；`check-subagent-panel.sh` 断言与 i18n/R5 真源同步；`check-ui.sh` 临时文件改 `mktemp` 防并发互踩。
- 回归：`check-ui.sh` rc=0、`gate.sh --fast` rc=0、全量单测 1024/0、`check-i18n --android --strict-zero` CJK=0。

## v0.53.0 — 2026-12-18（versionCode 82）

**i18n 全量清零（硬编码 CJK 923 → 0）+ locale 格式化；协议锁同步 `pi-hub-protocol@1.11.0`**

- **用户可见面硬编码 CJK 全表归零**：`HARDCODE_BASELINE` 31 个源文件全降 0，`Ui.kt`/`Settings.kt`/`ViewModel.kt`/`Tutorial.kt` 等全部改走 `t("键")`
  （组合期读 `LocalStrings`，纯函数/延迟 lambda 读 `Strings.t`）；两表 zh-CN = EN = 995 键（EN 真翻译，仅 4 白名单同值键：语言自称、`[附件]` 冻结前缀、无文字日期模板）；
  `check-i18n --android --strict-zero` + `--selftest` 阴控绿。
- **新增 `LocaleFormat.kt`（与 web `locale-format.js` 同口径）**：`formatDecimal` / `formatNumber` / `formatPercent` / `formatCost` /
  `formatFileSizeLocale`（<10 保留 1 位、其余取整）/ `formatDateParts`（zh-CN `HH:MM`、en `h:mm a`）/ `relativeTimeSlot`（阈值 60_000 / 3_600_000 / 86_400_000 与 web 逐值一致）；
  接线 `formatTimeRelMs` / `FileDownload.formatFileSize` / `TurnActions`；`LocaleFormatTest` 9 条 + `StringsTest` +6 条。
- **双端交互统一（X17/X18）**：`INTERACTION-SPEC` X17（i18n 二期/locale 格式化）收口为「已统一」，X18 悬浮 pill 方向 / 过程中部经 WEB2 同步后改「已统一」；
  本仓 `JumpControls.kt` / `ProcessViewport.kt` / `RunCollapse.kt` 口径未变，`check-ui.sh` 追加 `#121` i18n 段（键表 / 走键 / 冻结键 / LocaleFormat / 注入 CJK 阴控）。
- **解耦/发布形态与文档**：`protocol.lock.json` `packageVersion` 1.10.1 → **1.11.0**（`contractSha256` 不变，契约零变更）；
  `pi-hub-server/scripts/check-compat.mjs`（C7/C8）把本仓锁与 `ProtocolGenerated.VERSION` 纳入单一兼容门；README/docs 校订到 v0.53.0 / `^1.11.0`。

## v0.52.1 — 2026-12-18（versionCode 81）

**同步协议生成物锁到 `pi-hub-protocol@1.10.1`**（`boot_config_invalid` 标 legacy；`contractSha256` `2537e57b…`）
- `protocol.lock.json` `packageVersion` 1.10.0 → 1.10.1；无产品行为/UI 变更。

## v0.52.0 — 2026-12-18（versionCode 80）

**悬浮 pill 方向/中部收口：不再常驻占视野（用户 2026-12-18 反馈）**

- **「↑ 最早 / ↓ 最新」跟最近一次真实滚动方向走**：往上滚（朝更早）只弹 `↑ 最早`，往下滚（朝更新）只弹 `↓ 最新`；贴底/跟随中/未滚动/点击跳转与进度条 seek 后一律收起（`JumpControls.kt` `JumpDirection` 真值表 + 阴性控制单测）。子代理只读正文同样接方向。
- **「收起本轮」只在展开过程组的中部弹出**：新增 `ProcessViewport.kt#viewportInExpandedProcessMiddle` 纯函数，按 `visibleItemsInfo` 几何判定某展开组是否两端都越过视口（组头可点收起、组尾「收起过程」均在视口内时不弹）；`collapseRunVisibility` 增第二入参，MessageList 用 `derivedStateOf` 接布局变化。
- **单测/机检**：`JumpControlsTest` 7 条、`ProcessViewportTest` 4 条、`RunCollapseTest` 9 条、`SubagentPanelTest` 29 条；`check-ui.sh` #120 新增（含旧 #90/#93/#109/#112 锚点同步，fails=0 skips=0）；真机复验记录见 `plans/mobile-r3/DEVICE-VERIFY.md`。

## v0.51.0 — 2026-12-18（versionCode 79）

**automation-boundaries-r1：同步协议生成物与端点表（usage 端点，协议包 1.10.0）**

- **协议生成物/锁同步**：`ProtocolGenerated.kt` 增 `GET /v1/usage` 端点与 `invalid_since` 错误码常量；
  `protocol-fixtures.json` / `protocol.lock.json` 随 `pi-hub-protocol@1.10.0` 更新（`packageVersion` 1.9.1 → 1.10.0）；
- **单测**：`ProtocolPathsTest.kt` 端点表加 `usage`（79 → 80）；无产品逻辑/UI 行为变更。

## v0.50.0 — 2026-12-18（versionCode 78）

**dispatch-r17：重启/更新续接默认开 + parentSessionId null 伪血缘修复 + 交棒提示按观察工作区收口（协议包 1.9.1）**

> 计划与复核：套件根 `plans/dispatch-r17/`（a-cont 实现，独立复核 PASS-WITH-NOTES：0 P0 / 0 P1 / 2 P2）；
> 本仓 lane 报告 `plans/dispatch-r17/LANE-release.md`。本版消费协议包 `pi-hub-protocol@1.9.1`。

- **续接/自更新默认开（用户 2026-12-18 口径 A）**：`Api.kt` 的 `AdminStatus.resumeAfterRestart` 默认值与解析 fallback 改 `true`；
  `adminRestart`/`adminUpdate` 的 `resume` 默认改 `true`；`ViewModel` 的 `restartHubFor`/`updateHubFor` 未知状态 fallback `true`（显式 `resumeAfterRestart=false` 仍压过默认，端到端生效）；
  `Settings.kt` 恢复开关 `checked = status?.resumeAfterRestart ?: true`，说明文案改走 `settings.resumeAfterRestart.*` 键表（新语义：重启/更新重建 idle 会话并主动发「继续」，子代理随重启中断、未完成需重新派发；关闭只提示）；
  zh/en 新增 5 个恢复开关键（未抬硬编码基线）。
- **新建会话的 null 伪血缘修复（用户口径 B①）**：`ViewModel.onSessionAdded` 改用 `optStringOrNull("parentSessionId")` + `Lineage.sessionAddedParentId` 归一（null/缺省/空白/字面量 `"null"` → null），
  不再把 JSON null 变字面量 `"null"`；新建会话不再出现「从 null 交接」伪徽标/伪面包屑，也不再触发 `/v1/sessions/null/*` 404。
- **交棒提示按当前观察工作区收口（用户口径 B②）**：`Lineage.shouldNoticeHandoff`（当前会话 cwd → `activeCwd` → `hostCwd`，统一 `canonicalWorkspacePath`）
  只在事件会话 cwd 与当前观察工作区相等时写 `uiNotice`（文案走 `session.handoffNotice`/`session.handoffParentFallback` 键）；
  跨工作区交棒只静默插行/更新列表，不弹全局横幅；无事件 cwd 一律不弹。
- **协议生成物/锁（s-cont）**：`ProtocolGenerated.kt` / `protocol-fixtures.json` / `protocol.lock.json` 随 `pi-hub-protocol@1.9.1` 端点摘要同步
  （`packageVersion` 1.9.0 → 1.9.1，`contractSha256` `df6ff24855c4…`）。
- **门/测试**：`check-ui.sh` 新增 `#118`（A 续接默认/文案）与 `#119`（B null 血缘/交棒收口，含反向断言），PASS #118/#119、fails=0 skips=0；
  `scripts/check-i18n.mjs --android` PASS（zh 215 / en 215，硬编码 923 ≤ 基准）；
  `:app:testDebugUnitTest` 绿（`SessionAddedTest` 8、`AdminPollTest` 12、`StringsTest` 14，0 失败）。

## v0.49.0 — 2026-12-18（versionCode 77）

**dispatch-r15 + dispatch-r16：i18n 首期 + 子代理只读视图对齐 + 上限口径不限 + 服务器运维终态不卡死（协议包 1.9.0）**

- **i18n 首期（X15）**：新增 `Strings.kt` 基础层（`t`/`tAt`/`tOr`/`resolveLocale`/`normalizeLocaleMode`/`errorText`，回退链「当前 locale 表 → zh-CN 基准表 → key 本身 + missing」，占位符 `{name}`）+ `StringsZhCn.kt` / `StringsEn.kt` 手写键表；三档 `follow`/`zh-CN`/`en`（默认 `follow`），持久化 prefs 全局键 `localeMode`；`Ui.kt` 在 `CompositionLocalProvider` 之前同步 locale，切档清一次性提示；已翻面域 settings/drawer/composer/common/time/error.<code> 与 `UiCopy` 别名；`zh-CN` 基准与已验收中文逐字一致；硬编码 CJK 棘轮只降不升（`SubagentUi.kt` 26 → 0）。
- **子代理只读视图对齐主会话（X16）**：只读不变量保持（零写入口、无新网络调用、2s 轮询 + 世代号）；消息复制长按菜单（`combinedClickable`）、附件 chip clickable 复用 `Attachments.kt` 三条去向、文件 chip `FileChipRow`、贴底跟随与「↓ 最新」、错误横幅保留已有正文 + 404 友好文案、在跑过程组自动展开、可访问性（`semantics selected` / `liveRegion` / 触控 ≥40dp）、`subagent.*` 键补齐。
- **上限口径不限**：设置页「活跃会话」消费 server `maxLive = 0`（不限）。
- **dispatch-r16 服务器运维终态不卡死（用户 2026-12-18 报「更新 fail 两次一直卡死没机会刷新」）**：`AdminPoll.kt` 的 `PollStep` 增 `failed` 标记（failed/error/超时终态 `failed=true`）；`ViewModel.kt` 新增 `applyAdminStep`——**终态必清 `adminProgress`**，结果落 `adminNotice`/`adminNoticeError` 并按主机隔离（`deleteHost`/`loadAdminStatusFor` 同口径），restart/update 轮询调用点统一走它；`Settings.kt` 运维卡终态提示（失败 `HintTone.Danger`）与「刷新服务端状态」按钮（走 `settings.admin.refreshStatus` 键）；`AdminPollTest.kt` 增 `terminalStepsCarryFailedFlag` 正负样本。
- **门/测试**：`check-ui.sh` 129 PASS / fails=0（新增 #111 i18n 基础层、#112/#113 子代理只读反向门、#117 运维终态不卡死 + 旧卡死形状反向断言）；`scripts/check-i18n.mjs --android`（含 `CROSS_CLIENT_ALIAS_KEYS` 白名单 + 5 类 selftest 坏样本）；`:app:testDebugUnitTest` 全绿（`StringsTest`/`SelectableTextTest`/`ReadAtTest`/`DrawerAnchorTest`/`AdminPollTest` 等）；`gen --check` 绿。

## v0.48.0 — 2026-12-17（versionCode 76）

**dispatch-r13/r14：附件交互统一 + 全局 SSE 实时状态 + 过程组 U1/U3 对齐 + 顶栏 I-4 移除/C6 滚动（协议包 1.8.0）**

- **附件交互（U2）**：输入区与编辑框共享 `AttachmentCard` 可点/可移除；撤回编辑 `queuedAttachments` FIFO 回填去重；已发送附件点击查看器/下载面板/失效提示；`AttachmentInteractionTest` 9 条。
- **全局 SSE（U4）**：`Api.globalEvents` + `ViewModel.startGlobalSse` 启动/切主机即连 `/v1/events`；`LiveFrame` 消费 `live_sessions`/`session_live` 与 `inactive`；工作区组头实时蓝转圈；`GlobalLiveSseTest` 7 条。
- **过程组 U1/U3**：`Api.parseHistoryMessages` 按服务端 `blocks` 保序（无 blocks 时先 assistant(text/thinking) 再 toolCalls）；`Ui`/`ProcessExpand` 改按 `group.key` 的 `autoShownGroups` 组级自动展开闩锁 + `planAutoExpand` 用户手动优先；`HistoryBlocksTest` 6 条 + `ProcessGroupTest`/`ProcessExpandTest`/`ProcessFoldTest` 更新。
- **顶栏 I-4 / C6**：移除顶栏 ⋯「收起全部过程/展开全部过程」固定入口（保留 I-5 浮动 pill「收起本轮」），`INTENT.md`/`UI-INTENTS.md` 同步退役；`VersionNoticeDialog` 内容限高 420dp + 纵向滚动可完整翻阅。
- **门/测试**：check-ui.sh 122 PASS（#102/#110 等）；`:app:testDebugUnitTest` 953 tests / 0 fail；`:app:compileDebugKotlin` 绿。

## v0.47.0 — 2026-12-17（versionCode 75）

**dispatch-r12：排队取回/搜索补拉 + 活跃数量控制/会话不活跃 + 判活消费 + 状态展示统一（协议包 1.7.0）**

- **排队取回与搜索补拉**：`QueueOps.kt` 纯函数（`[附件]` 尾注剥离/展示文本/`dequeuePlan` 队列在前 + `\n\n` + 当前草稿）对齐 web；ViewModel `queueEdit/queueEditAll/abort` 统一走它；排队区「撤回并编辑（全部）」+ 展示文本隐藏附件尾注；搜索三字段匹配（name/preview/cwd）+ 250ms 去抖、100/页、5 页/400 行有界补拉（连续两页零新增即停），搜索态刷新合并保留更早窗口。
- **活跃数量控制与会话级不活跃**：`Api.kt` 接 `session-inactive`/`settings-get/set`/`sessions-list?live=1`（走 `ProtocolPaths.path` 契约 id，旧服务端降级）；`LiveFrame.kt` 纯函数消费 `session_live`/`live_sessions` 与三态 `liveness`（active 优先）；设置页新增「活跃会话」段（N/M、maxLive 步进/输入/保存并校验 limits、活跃清单逐行回收槽位）；抽屉长按菜单回收/取消不活跃；打开已标记会话先 `inactive:false` 复活（失败不阻断）。
- **状态展示统一（含 10:1x 追加）**：工作区组头有活跃 → 蓝色转圈（`c.primary`，`workspaceHeaderIndicator` 活跃压过未读）、已完成未读 → 绿色圆点（`c.success`）；会话行**不再前置状态槽位/蓝转圈、标题不缩进**，行内只用文字徽标（绿色「生成中」/待唤醒/不活跃，active 绝不显示待唤醒）；组头随 sessions/readAt/SSE patch 重算。
- **门/测试**：`check-ui.sh` #103–#107（fails=0 skips=0）；gradle `:app:testDebugUnitTest --rerun-tasks` BUILD SUCCESSFUL（含 `QueueOpsTest`/`SearchBackfillTest`/`LiveFrameTest`/`DrawerStatusIndicatorTest`）；`protocol-check --selftest` OK；跨端 spec 两端断言绿。

## v0.46.0 — 2026-12-16（versionCode 74）

**协议端点表消费 + I-4「收起全部过程 / 展开全部过程」**（PLAN protocol-ui-unify-r1 W-A/W-U）

- **协议端点拼装**：`ProtocolGenerated.kt` 增生成物 `ENDPOINT_PATHS`（契约 1.6.0 生成器；77 条 id→path 模板）；新增 `ProtocolPaths.kt#path(id, ...)`（缺参/多参/重复参/未知 id 抛 `IllegalArgumentException`）；`Api.kt` 54 处契约端点路径改走契约 id（查询串/方法/请求体不变）；`scripts/protocol-check.mjs` 增路径字面量残留判据 + selftest 坏样本；`ProtocolPathsTest` 7 条；`protocol.lock.json` packageVersion 1.6.0。
- **I-4 收起全部过程 / 展开全部过程**：新增 `ProcessFold.kt` 纯函数（按会话 prefs `processFolded`、坏值回落、`processFoldLabel`、`processFoldOpenStates`）；`ProcessExpand.kt` 的 `foldedAll` 最高优先级（压过 autoExpandedTurns/单组 expandedGroups，流式新组继承折叠）；顶栏 ⋯ 菜单项（`// intent:I-4`）+ 取消在途补偿 + 既有回锚通道一次 `scrollToItem`；`ProcessFoldTest` 8 条、`check-ui.sh #102`；INTENT.md / UI-INTENTS.md 同步。
- **门**：`check-ui.sh` 断言兼容 `ProtocolPaths.path("id")` 形态；android 单测 896 tests 全过；`gen --check` / `protocol-check` 绿。

## v0.45.0 — 2026-12-16（versionCode 73）

**N4 协议常量去字面量 + 既有去重/删除复核锚点**（PLAN backlog-p2-r1 A1）

- **N4 协议具名常量**：`ViewModel.kt` 的 `applyEvent` 事件分支与错误码分支改引 `ProtocolGenerated.EVENT_*` / `ERROR_*`（35 行 / 40 个协议标签，零行为变更）；`ProtocolGenerated.kt` 加具名常量镜像（值逐条属于生成集合）；新增 `N4ProtocolLiteralTest`（5 条）与 `check-ui.sh #100`。
- **复核锚点**：`android-dup-report` 的 epoch 归零 + `flushPendingDeltas` 占位去重（已在 `a00c4f7` 落地）补 `check-ui.sh #101` 与阴控；14-7 非当前会话 `session_deleted`（已在 dispatch-r10 A1 落地）复核在册。
- **门**：`check-ui.sh` 113 PASS / 最大 #101，修拆仓后 #70 跨仓路径解析（先 `pi-hub-server` 后回落 `pi-hub`）；`mobile-r13/gate.sh` C8 锚点随常量同步；JVM 单测 881 tests 全过。

## v0.44.0 — 2026-12-15（versionCode 72）

**过程组标题统一与流式实时计数**（PLAN process-stats-dividers-r1）

- `ViewModel.kt` / `Ui.kt`：过程组标题统一为 `过程 · 思考 N 轮、调用工具 M 次`（去掉「已折叠/思考中/运行 bash」等旧状态字），流式草稿实时计数。
- 测试：`ProcessGroupTest.kt` / `DisplayKeyTest.kt` 与 `check-ui.sh` 同步断言。

## v0.43.0 — 2026-12-15（versionCode 71）

**子代理页去只读横幅与过程折叠 + 编辑改同会话回滚 + 附件 EXIF/有界读 + 搜索清空与排队徽标不重叠**

- **子代理页去噪**：steer 可用时隐藏「只读：子代理会话」横幅（`subagentChildNote(note, steerAvailable)`；caps 不含仍保留提示）；正文改走 `subagentDisplayItems`，工具/工具结果/仅思考 assistant 收进可折叠过程组（默认折叠、组头复用 processLabel 口径、工具行折叠态只露工具名/状态/耗时/首行摘要，展开才露参数/输出）；首条 Task 折叠预览 4→2 行；`SubagentPanelTest` 13→19 条。
- **编辑并发送改同会话回滚**：`editAndResend` 改调 `runNativeCommand(id, "/tree <entryId>")`（不再 fork/openSession），成功后重载当前会话历史并在同一会话发编辑文本；失败保留草稿回填/提示/不发 prompt；显式分叉不变；`EditResendPlanTest` 10 条 + check-ui #97。
- **附件与工作区口径（R-5/P2）**：`readBytes` 改流式有界读取（`AttachmentPixels.kt#readBounded`，超限即抛）；`loadImagePayload` 用 `android.media.ExifInterface(ByteArrayInputStream)` 读方向并经 `exifOrientationTransform` + Matrix 旋转/翻转后压缩；`Api.workspaces()` 默认 `hide_empty=1` + `limit=2000`（与 web 同口径，显式 limit 仍生效）；`AttachmentPixelsTest` 7 条；check-ui #23 补 `planOlderKeys(` 锚点。
- **搜索一键清空定义**：`UiCopy.clearSearch = "清空搜索"` 用于搜索框 trailing 清空键 `contentDescription`（行为 `onSearchChange("")` 已存在）；check-ui #98。
- **排队徽标不再与功能键重叠**：输入栏「排队 N」从 ＋ 键右上 `TopEnd` 9sp 叠画改为文本框与 ＋ 键之间的行内占位小胶囊（无排队零占位、点击开合 ＋ 面板、contentDescription="排队消息提醒"）；check-ui #99。
- **门**：check-ui 111 PASS、`scripts/gate.sh --fast`、JVM 单测、各 lane 门与独立 reviewer 复核均 PASS（P0/P1=0）。

## v0.42.0 — 2026-12-15（versionCode 70）

**抽屉组内分页 + 一级「加载更早工作区」+ 重复正文防线（epoch 归零 / older 去重 / live 帧身份去重）**（PLAN dispatch-r11 A1 + android-sse-dedup-r1）

- **抽屉组内「加载更早会话」**：走 `sessions(cwd=…, before=…, hide_empty=1)` 增量合并（按 id 去重、幂等、不撞 LazyColumn key），组内三态 LOADING/MORE/DONE；一级横幅改「加载更早工作区（不活跃 N 个）」（复用 `workspaceTier` DORMANT 档，点击展开对应档位），不再接「加载全部会话」。
- **epoch/游标归零（契约 PROTOCOL.md:392/441）**：`SseStreamFrame.Live` 交出 `since`/`epoch`；`onLive` 检测 epoch 变化时 `lastSeq=0` 后续 since=0；`openSession/newChat/切主机` 重置。
- **加载更早去重**：`planOlderPage(existing,page,floor)` 按 entryId 去重（含页内重复），`applyOlderPage` 只负责落地。
- **live 帧身份去重**：新纯文件 `LiveFramePlan.kt`（priority `(turnIndex,messageIndex)`，无身份旧条目才用同正文兜底，不吞有身份的同文回答）；`text_end` 保持覆盖语义；`flushPendingDeltas` 同身份占位收敛进同一次 `_state.update`；`ChatMessage` 增 `turnIndex/messageIndex`。
- **测试**：`EpochResetTest`/`LiveFramePlanTest`/`PagingPrependTest`/`StreamProtocolTest`/`SessionPageMergeTest`/`WorkspaceOrderTest` + check-ui #95/#96；7 组阴性控制均实测变红后复原（单测 859/0/0）。

## v0.41.0 — 2026-12-15（versionCode 69）

**安卓跳转双键真悬浮 + 滚动意图显隐 + 抽屉刷新键 + 子代理预览排版与首次任务折叠**（PLAN android-jump-refresh-r1 + android-subagent-panel-r1）

- **I-1「↑ 最早」真悬浮**：消息区顶部占位整条改为 `TopCenter` 浮动 pill（零高叠层、不 `fillMaxWidth` 拦手势、正文可滚出胶囊）；
  **新增 I-2「↓ 最新」**：消息区底部 `BottomCenter` 浮动 pill，点击重开跟随闸并一次性 `scrollToItem(0,0)`；
  两键显隐由纯函数 `JumpControls.kt#jumpControlsVisibility(hasOlder, following, atBottom)` 裁决（贴底且无更早两键都藏；
  离开跟随/上翻给「↓ 最新」；还有更早给「↑ 最早」），真源 `INTENT.md` / `docs/UI-INTENTS.md` / `check-ui-intents` 同步。
- **抽屉刷新键**：`DrawerContent` 工作区排序行加刷新 `IconButton`（loading 转圈/禁用，不改排序语义），
  `ViewModel.refreshDrawer(force = true)` 同时 `refreshServerWorkspaces(force=true)` + `refreshSessions(force=true)`。
- **子代理只读页排版**：`SubagentChildMessage` 所有角色正文统一走 `MarkdownText`（不再裸露 markdown 符号）；
  子代理首次任务 prompt（主会话派发，含附加文件/文档）**默认折叠**为 ≤4 视觉行有界预览 + 可点「展开/收起」；
  附件渲染为紧凑 chip 行（折叠态有界）；折叠态仅本地 `remember(view.token)`，不写 prefs/不发请求，只读红线不变。
- 判据：`check-ui.sh` **106 PASS**（#89 改写 + #93/#94 新增）；新增 `check-subagent-panel.sh` 8 PASS 并接入
  `scripts/gate.sh --fast`；单测 `:app:testDebugUnitTest` **829 / 0 / 0 / 0**（`JumpControlsTest` 10 条 + `SubagentPanelTest` 13 条）；
  `check-ui-intents` 真实仓与 `--selftest` rc=0；两个 plan gate `--lane all` rc=0；阴性控制逐项必红并复原。

## v0.40.0 — 2026-12-15（versionCode 68）

**工作区「不活跃」标记 + 过程「收起本轮」移到左侧居中**（PLAN mobile-ux-r1 契约 A/B，android lane L-A）

- **契约 A 工作区不活跃**：`Api.kt` 读 `/v1/workspaces` 的 `inactive`（缺省 false，旧服务端缺字段不崩不隐藏），
  新增 `POST /v1/workspaces/inactive`（同鉴权，返回 `ok/inactive/stopped`）；抽屉把 `inactive` 工作区收进
  折叠段「已标记不活跃（N）」（默认收起、本屏态不写 prefs；搜索非空时展开且可搜到），普通分组不再重复出现；
  工作区长按 / ⋮ 菜单加「标记为不活跃」/「取消不活跃标记」；标记后若 `activeCwd` 属于该工作区则回落并走
  `newChat` 回新对话界面，刷新 workspaces + sessions；打开 inactive 工作区已有会话前先 POST `inactive:false`
  （失败/超时不阻断打开）。现有 `hiddenWorkspaces` 语义不动。
- **契约 B 过程侧边收起**：`I-5`「收起本轮」pill 从 `Alignment.BottomStart` 移到 `Alignment.CenterStart`
  （左缘垂直居中 + start 12dp），保留 `// intent:I-5` 标记、无障碍「收起本轮过程」与文案「收起本轮」，
  `collapseRunVisibility` / `collapseRunLanding` 原子三步逻辑不变。
- 判据：`check-ui.sh` **104 PASS**（新 #91 契约 A、#92 契约 B；#90 按契约 B 改写槽位谓词，意图/编号不变）；
  单测 `:app:testDebugUnitTest` **806 / 0 / 0 / 0**（新增 `WorkspaceInactiveTest` 12 条）；
  `scripts/gate.sh --fast` = `FAIL=0 SKIP=0`。阴性控制：I-5 改回 BottomStart ⇒ #90/#92 红；
  Api 路由改坏 ⇒ #91 红；`inactiveWorkspacePathOf` 恒 null ⇒ `WorkspaceInactiveTest` 2 条红（均字节级复原）。协议包提到 **1.3.0**（契约 sha `2e0d0a7e…`，新增 workspaces/inactive 与两个错误码），`protocol.lock.json`/生成物/夹具同步重生，CI 与 `docs/PROTOCOL-SYNC.md` 版本范围改 `^1.3.0`。

## v0.39.1 — 2026-12-14（versionCode 67）

**协议包 1.2.0 + CI 版本范围同步**：v0.39.0 的 master/tag CI 在 `Protocol self-sufficiency (client-side)` 步
正确报红 —— 契约在 v0.49.0 里新增 `fork_anchor_unresolved` 后 sha 变成 `7e57272c…`，而当时 CI 装的是
registry 上的 `pi-hub-protocol@1.1.0`（仍带旧契约）。本版：`protocol.lock.json` 的 `packageVersion` 重生为
**1.2.0**（sha 未变），CI 步骤与 `docs/PROTOCOL-SYNC.md` 的版本范围改 `^1.2.0`。`v0.39.0` 的 tag 保留不动
（历史不重写），其红步原因记在套件台账。

## v0.39.0 — 2026-12-14（versionCode 66）

**分叉锚点修复（fork-anchor-r1）**：用户 15:52 报「编辑按钮不是原地调用 tree 到会话，而是从第一次对话开头直接分叉」。

- 根因：`forkFromMessage` 的 `userIndex` 是在**已载入窗口**里数的（分页截断后 ≠ 会话内全局下标），
  且从不发 `entryId`；服务端据此取到会话第一条提问（web 侧同批修复）。
- 修法：新纯函数 `ForkAnchor.kt#forkAnchorPlan`（`clone` > 非空 `entryId` > **仅完整历史时的** `userIndex` > 拒绝）；
  `ViewModel#forkFromMessage` 改走它：目标之后最近一条 user 消息带 `entryId` ⇒ 只发 `entryId`；
  `historyTruncated` 且无 `entryId` ⇒ **不发请求**并提示「历史未完整加载，无法定位分叉点」。
- 单测 **794/0/0/0**（`ForkAnchorTest` 6 例）；阴对「截断时仍返回 ByUserIndex」实测红后字节级复原。
- 生成物随契约（新增 `fork_anchor_unresolved` 错误码）重生：`ProtocolGenerated.kt` / `protocol-fixtures.json` / `protocol.lock.json`。

## v0.38.0 — 2026-12-14（versionCode 65）

**意图抽象 `I-1`/`I-5` + 客户端协议自足判据**（client-intent-r1；用户 13:5x：「AI 展开工作状态中收起的意图」）

- **`I-1` `↑ 最早` 上提到消息区之上的整条**（原为 `Alignment.BottomStart` 浮动 pill，与过程组尾部「收起过程」同角）：
  `MessageList` 根改 `Column`，顶部一条占位条（`TopCenter` + `fillMaxWidth` + 12dp，不在 `LazyColumn` 里、不压内容）；
  **可见性判据与置灰语义（`historyTruncated` / `oldestOverGateNote`）一字未改**。复核 P2-1：
  `loadingHistory` 的顶中圈退到 `TopEnd`（否则与居中按钮同轴相叠）。
- **`I-5` `收起本轮`（新的意图）**：AI 运行把过程组自动展开后，收起入口只有组头（本轮顶部）与组尾（本轮底部）
  —— 读到中间必须先翻到一端。新增 `bottom × start` 浮动 pill「收起本轮」（与 `I-1` 不同槽，R2 独占），
  可见性由纯函数 `collapseRunVisibility` 裁决（本轮存在展开态过程组；**不看 streaming**）；
  点击动作**原子三步**：取消在途逐组补偿（`expandJob`）→ 本轮**所有**过程组写折叠（`collapsedTurns[turnKey]`
  + `expandedGroups[key]=false`，与 `toggleGroup` 同一张表，后续新工具继承折叠）→ 一次性
  `scrollToItem(collapseRunLanding(...), 0)` **回锚到本轮顶部或底部**（取离视口近的一侧，等距取底部；
  整轮被视口包含取底部；只用 index 口径，不做像素/高度估算 —— 那是 `P2-3` 登记过的精度陷阱）。
- **协议独立（客户端自足）**：新增零依赖 `scripts/protocol-check.mjs`（4 项：lock 自洽 / `ProtocolGenerated.kt` 头
  sha+版本 / 夹具 sha+版本 / 契约在场时三方比对；取数顺序 `--contract` > `$PI_HUB_PROTOCOL_DIR` > `node_modules/pi-hub-protocol`
  > 同级 `../pi-hub/protocol`，并打印 `source=arg|env|package|sibling`；退出码 0/1/77/2，`--require-contract` 时 77 升 1）。
  接入 `scripts/gate.sh`（77 记 SKIP）与 CI（装 `pi-hub-protocol@^1.1.0` + `--require-contract`）；`docs/PROTOCOL-SYNC.md` 记升契约三步。
- 判据：单测 **788 / 0 / 0 / 0**（`RunCollapseTest` 8 条：landing 5 + visibility 2 + 边界）；`check-ui.sh` **102 PASS**
  （新 **#89** `I-1` 顶部整条、**#90** `I-5` 槽位/三步/回锚**实参**）；`protocol-check` 4/4 + `--selftest` 7 条；
  `scripts/gate.sh --all` = `FAIL=0 SKIP=0`（含 assembleDebug）。阴性控制各自实测红：`BottomStart→TopStart` ⇒ #90 红；
  逐组 `toggleGroup` ⇒ #90 红；landing 恒返底部 ⇒ 单测 3 条红；**回锚实参对调 ⇒ #90 红**（复核 P1-2 补的判据）；
  `RunCollapseTest` 变异均字节级复原。复核：独立 reviewer **OK with notes**（P1=2/P2=4 已同轮修完）。

## v0.37.0 — 2026-12-14（versionCode 64）

**工作区 prefs 按主机分域 + 反向校验**（dispatch-r11 lane H1，源自用户 11:30 截图第 4 条「双主机仍显示另一台的工作区」）

- **三个键分域**：`workspaces` / `knownCwds` / `hiddenWorkspaces` 改 `<base>.<hostId>`（`Api.kt#scopedLines`/`scopedPathSet`，
  与身份键同一把尺子 `PrefsKeys.scoped`）；判空用 `SharedPreferences.contains` 而**不是**值是否为空串
  （用户删光工作区写的就是空串，按值判空会把 legacy 那份回落回来，删掉的又复活）。
- **单主机回落 legacy**：`PrefsKeys.shouldReadLegacy` 要求「有主机 + 本机键缺失 + 总共只有一台」才回落（多主机时不回落，防串台）。
- **legacy → 首台主机的一次性迁移**：`PrefsKeys.shouldMigrateLegacy` + 两个读函数里幂等拷贝（本机键不存在 + legacy 键存在才搬，
  legacy 不删）—— 不搬的话，加第二台主机后第一台升级前的老工作区/已隐藏项**永久看不到**（H1 复核 P1）。
- **反向校验**：`HostScope.kt#reverseWorkspaceCheck` 只裁「本机毫无证据」的弱证据行；两道守卫不改口径 ——
  `serverWorkspacesSupported=false`（404/断网/刷新失败）**一律不裁**，本机 session 与 server cwds 都空时也不裁；
  `Workspace.custom == true` 不裁；`activeCwd`/`prefs.cwd` 不参与裁剪。切主机时 `serverWorkspacesSupported` 归零（`HostSwitch.kt`）。
- 判据：`:app:testDebugUnitTest` **776 / 0 / 0 / 0**（`WorkspaceHostScopeTest` 10 条 + `PrefsKeyTest` 迁移判定）；
  `check-ui.sh` **100 PASS**（新 **#88**：预键带 hostId、两道守卫、custom 例外、切主机归零、单测矩阵在册）；
  `scripts/gate.sh --fast` `FAIL=0 SKIP=0`。三条阴性控制各自 check-ui + 单测双红、复原字节一致。
  复核：独立 reviewer **OK with notes**（P1 迁移已补，P2 见 `pi-hub-android/plans/dispatch-r11/H1-REVIEW.md`）。
- 已知代价：单主机→双主机那一瞬间，若升级前存的是「一个会话都没有的手建工作区」，仍需等 `rememberCwds` 或用户重写一次
  （迁移只搬一次，已落盘后不再重复；残留风险见 `pi-hub-android/plans/dispatch-r11/H1.md` §5）。

## v0.36.0 — 2026-12-14（versionCode 63）

**非当前会话的 `session_deleted` 不再被 `currentId` 早退吞掉**（dispatch-r10 lane A1，源自 dispatch-r8 复核 P2-1）

- **缺陷**：`applyEvent` 在 `flushPendingDeltas()` 之后紧接着 `if (_state.value.currentId != id) return`，而
  `session_deleted` 只写在最后的 `when (type)` 里 ⇒ 别的客户端删掉**我没打开**的那条会话时，整帧被早退吞掉，
  `dropDeletedSessionRow`（只摘行那一半）形同死代码，抽屉行只能等 20 s 列表刷新。
- **修复**：`StreamEnd.kt` 新增纯函数 `isGlobalSessionFrame(type)`（`session_added`/`session_deleted`）；`applyEvent`
  在屏障之后、`currentId` 早退之前按它分流到 `onSessionDeleted`。`when (type)` 里的旧分支保留当兵底。
- **不变式**：非当前会话被删 ⇒ 只摘行 + 一次性 INFO（`STREAM_END_TEXT_DELETED`），**不** `stopSse` / `newChat` /
  `startSse`；当前会话被删行为与之前完全一致。摘行计数口径抽成纯函数 `remainingSessionTotal(n)`（下限 0）。
- **判据**：单测 **763 → 766**（`StreamEndTest` +1、`SessionDeletedTest` +2）；`check-ui.sh` **#87** 新编号（awk 抽
  `applyEvent`/`dropDeletedSessionRow` 函数体按行号比较，禁全文件 grep）：全局帧分流在早退之前、在屏障之后、
  `session_added` 特判仍在早退之前、分流块落点限于「分流行→早退行」区间、摘行体内无停流/重连。
- 复核：独立 reviewer **PASS**（P1=0，P2=4 → 父会话已修 3：计数恒真断言、重复用例、#87 假绿区间）。

## v0.35.0 — 2026-12-14（versionCode 62）

**压缩前历史 / 被放弃分支可见（`/v1/sessions/:id/entries`）+ 消费 `session_deleted`**（dispatch-r8 lane A2）

- **接 `/entries`**：`Api.kt#entries(id, since, limit)` → `{entries,leafId,nextSince}`；`409 stale_cursor`
  **只归零重拉一次**（`Entries.kt#staleCursorPlan` + `STALE_CURSOR_MAX_RELOADS = 1`），再失效原样抛给调用方提示；
  非 live 会话服务端诚实回空集（**不 spawn**），客户端也照实置空、不重试。
- **只读入口**（父会话授权的最小 UI 改动，`Ui.kt` +97/-0、3 个 hunk）：会话长按菜单新增「压缩前历史」一项，
  打开一个只读 Dialog（`LazyColumn` 列条目：类型标签 + 摘要/文本，空态与非 live 均有诚实空态）；打开拉一次、
  `nextSince` 允许续页，**无轮询、无写操作**，主聊天窗口/刻度/滚动/输入栏/SSE 一概未动。
- **消费 `session_deleted` 帧**：收到后摘行 + 刷新抽屉；若正打开着它 ⇒ 提示「这个会话已被删除」并回空视图
  （不重连、不弹错误）。
- 判据：`:app:testDebugUnitTest` **763 / 0 / 0 / 0**（`EntriesTest` 9、`SessionDeletedTest` 4）；`check-ui.sh`
  **98 PASS**（新增 #84 `/entries` 接线与 stale 只重拉一次、#85 `session_deleted` 分支、#86 长按菜单 + 只读 Dialog），
  `fails=0 skips=0`；`scripts/gate.sh --fast` `FAIL=0 SKIP=0`。阴性控制三组实测必红（删菜单行 / 删帧分支 /
  `STALE_CURSOR_MAX_RELOADS=2`）。
- 协议：`session-entries.clients` 与事件 `session_deleted.clients` 补 `android`（服务端 v0.45.0 同批）；
  `ProtocolGenerated.kt` 与夹具已重生。
- 已知局限（已记账）：`session_deleted` 帧若不属于当前打开的会话，会被 `applyEvent` 的 `currentId != id` 早退吞掉，
  靠 20 s 列表刷新兜底。

## v0.34.0 — 2026-12-14（versionCode 61）

**流结束语义：`closed` 帧 + `GET /v1/sessions/:id/state` 兜底**（dispatch-r7 lane A1）

用户 2026-12-14 派单：服务端早就 emit `{type:"closed",reason}`，安卓整帧丢掉 ⇒ 分不清「会话被停/删」与「网络断」。

- **`closed` 帧有分支了**：服务端**不关流**（实测：closed 帧 +2.5 s 到达后 `: ping` 仍在 +15 s 到达）⇒
  收到后主动 cancel 该会话的 SSE 读循环；`streaming=false`、停重试、**不**显示「连接断开」。
- **`/state` 兜底**：读循环自己结束（EOF/IOException）时，**每次流结束只打一次**
  `GET /v1/sessions/:id/state`（5 s 超时，非 live 不 spawn）：`live:false` ⇒ 「会话未运行（发送即启动）」不重连；
  `live:true` ⇒ 允许一次重连（沿用现有退避）；请求失败 ⇒ 保留现状。
- **`reason:"deleted"` 先复核再定案**（裁决记录见 `plans/dispatch-r7/PLAN.md §2.2`）：服务端
  `live.stop("deleted")` 在 `delete=1` 判断之前，普通 `stop` 也发这个 reason ⇒ `404 unknown_session` 才算真删
  （摘行 + 「这个会话已被删除」），能读到就按「已结束」处理，保留行、不重连。
- **裁决层抽成纯函数** `StreamEnd.kt`（`closedFrameDecision` / `deletedProbeDecision` / `streamEndProbeDecision`），
  单测 `StreamEndTest` **13 条**。
- 判据：全仓 `:app:testDebugUnitTest` **750 / 0 / 0**（真跑 `--rerun-tasks`）；`check-ui.sh` **95 PASS**
  （新增 #81 `closed` 分支 + 主动 cancel + 不重连、#82 单发 `/state` 与 404=真删分档、#83 纯函数 + 摘行 + 单测在册），
  `fails=0 skips=0`；`scripts/gate.sh --fast` `FAIL=0 SKIP=0`。阴性控制三组实测必红（删 `closed` 分支 /
  cancel 改 `startSse` / 去掉 `/state` 复核）。
- 协议声明：`closed` 与 `session-state` 的 `clients` 补 `android`（服务端 v0.44.0 同批）；`ProtocolGenerated.kt` 已重生。

## v0.33.0 — 2026-12-13（versionCode 60）

**子代理 steer 真接线（服务端 v0.43.0 起可用）**

用户 2026-12-13 18:5x：「为后续 subagent 的 steer 接口接线」。上一版只留了「可见但禁用」的缝，这版接上真端点。

- `GET /v1/subagents` 的 `caps[]` 含 `subagent-steer` ⇒ 子代理页头出现单行输入框 + 「发送」；不含（旧服务端 / attach 父会话 / 主机扩展关闭）⇒ 保持 disabled + 「服务端未接线」。
- 发送 = **只发一次** `POST /v1/subagents/<runId>/steer {session, text}`（`Api.kt#steerSubagent`），
  按五码给行内提示：`202` 已发送并清空输入 / `409 not_alive` 已结束不能插话 / `409 server_no_steer` 退回 disabled / `400 invalid_text` 内容不能为空 / `404 unknown_run` 找不到 run / 其他带状态码。
- 红线不变：子代理页不开 SSE、不切父会话 `currentId`、不写父会话草稿；steer 输入只属于这一层（换行/关层即丢）。
- 判据：`SubagentRunsTest` 41 条（caps 三形状 × 五码文案表 + 端点拼写 + 防连点）；`check-ui.sh` 新增 **#78/#79/#80**（caps 门控 / 调用点 `onSteerSend` 接线 / 真发一次 POST 且不开 SSE）+ 阴性控制；全仓单测 **737 / 0 failures**，`check-ui` 92 PASS。

## v0.32.0 — 2026-12-13（versionCode 59）

**插件语义归位（全局 → 设置→插件）+ 子代理入口一步直达**

用户 2026-12-13 17:58：「这个展开功能里面的插件列出的是主机上安装的插件，后续这里的语义也需要调整。因为他不是会话包含的内容，不应该从这个入口来看，全局主机安装以及生效的插件」。

- **全局插件信息搬到「设置 → 插件」**：主机已安装 / 本机 hub 已加载 / 客户端接入点三段从输入栏「＋」面板弹层搬到设置二级页（文案与空态/旧服务端标注**一字不改**，数据源与刷新时机不变，进页刷一次）。
- **「＋」面板插件行只留本会话可做的事**：插件注入的斜杠命令（`/v1/commands` 里 `source == "extension"`，与旧 `fallbackCommands` 同源）+ 指路句「全局安装/加载的插件在：设置 → 插件」；面板项数仍是 8 项（`composerPanelItems()` 未动）。纯函数 `composerPluginEntryItems()`：有命令 ⇒ `["commands","hint"]`，无 ⇒ `["empty","hint"]`（**永不**含 `host`/`hub`/`clients`）。
- **子代理入口一步直达**：「＋」面板「子代理」以前先开列表面板再多点一次；现纯函数 `subagentEntryPlan(runs)`：有 `childSessionId` 的 run ⇒ 直接进只读视图（优先最新 alive，否则最新一条），一个都没有 ⇒ 列表面板空态。列表覆盖层保留（视图内返回 / 空态都走它）。
- 判据：`HostSettingsTest` 分类数断言 4 → 5（父授权）；`ComposerPanelTest` + `composerPluginEntryItems` 正负样本；`SubagentRunsTest` + `subagentEntryPlan` 6 条；`check-ui.sh` 新增 **#75/#76/#77**（设置有插件页并渲染三段 / 面板弹层正文不得再出现全局段 / `openSubagents` 走视图且不先置 `subagentListOpen`），各配阴性控制；全仓单测 **727 / 0 failures**，`check-ui` 89 PASS / fails=0。
- 复核：独立 reviewer 同一 gate 重跑 + 自造变异（主机段塞回弹层 ⇒ #76 红；`openSubagents` 先置 listOpen ⇒ #77 红）全部必红，verdict PASS。

## v0.31.0 — 2026-12-13（versionCode 58）

**子代理视图内就地切换（a→b 不用先回父）+ steer 预留缝**

用户原话（2026-12-13）：「对于一个会话的子代理，现在已经有只读面板了，但是没有子代理间的切换功能：从subagent a到b，必须先返回父，然后进入b。考虑利用侧边栏会话列表那样的布局，让子代理能列表能选择和切换。并为后续subagent的steer接口接线。」

- 只读视图改为**列表 + 正文同屏**：页头 52dp → 只读提示 → 页头下一行可横滑 `LazyRow`（行 168×44dp，label 13sp + `状态 · agent · N 步` 10sp，选中行 `surfaceVariant` 底 + 3dp 主色竖条，在跑 12dp 转圈，`childSessionId` 缺失置灰并标「子会话未落盘」）→ 正文。全部在同一个 Column 纵流里，**不进覆盖层** ⇒ 不再遮挡标题/AI 工作状态。
- 点另一行 = 就地换正文：先 `stopSubagentPoll()`（全文件只有一个轮询启动点 ⇒ 结构上不可能双轮询），再换世代号（晚到旧回包丢弃），正文滚顶；`currentId`/父会话流与草稿不动。
- steer：只留**可见但禁用**的入口（文案「服务端未接线」）；纯函数 `subagentSteerPlan({capabilities, runId, text})` 无能力位时回 `server_no_steer`，**不发任何请求**。
- 判据：`SubagentRunsTest` 11 → **24 条**（全仓 716 tests / 0 failures）；`check-ui.sh` 新增 **#74**（同屏/不回父/先清旧轮询+换世代/正文滚顶/steer 不发请求），阴性控制：把切换改回 `closeSubagentSession()+openSubagentSession()` ⇒ 红。
- **待真机**：列表横滑 + 切换两态截图。

## v0.30.0 — 2026-12-13（versionCode 57）

**子代理入口从会话顶栏搬进「＋」面板插件区（用户 2026-12-13 17:58 报）**

用户原话：「安卓客户端顶部的子代理会遮挡对话的标题以及 ai 的工作状态。考虑到这是一个插件功能，适配与支持，下一个版本应该把它移动到底部的加号的展开功能里面，放到正确的插件相关的位置。」

- 会话详情顶栏 `ChatTopBar` **移除**子代理徒标（旧位置会盖住标题与 AI 工作状态）；会话行 `SessionRow` 徒标保留（抽屉里不遮挡内容，且是发现性的唯一提示）。
- 「＋」面板新增一行：`composerPanelItems()` = 图片 / 文件 / 用量 / 排队 / 推理强度 / 模型 / **子代理** / 插件
  （紧邻「插件」且插件仍为末项）；行尾 = 现有徒标文案「N 个（在跑 k）」，0 个时不给尾巴，点击复用 `SubagentListOverlay`，面板点完收起。
- 无行为回退：旧服务端无 `agents[]` ⇒ 行仍在、尾巴空、列表空态文案。
- 判据：`ComposerPanelTest` 4 → **6 条**（全仓 703 条 / 0 失败）；`check-ui.sh` **#50（八项）** 与 **#73** 改写（顶栏体内不得出现 `subagentBadge`/`子代理`/`onOpenSubagents`；面板必须有该行且在插件区），每条新锚点配阴性控制（把徒标塞回顶栏 ⇒ 红；删面板项 ⇒ 红）。
- **待真机**：面板行 + 列表弹层截图。

## v0.29.0 — 2026-12-13（versionCode 56）

**子代理可见性：徽标 + 列表 + 只读会话页（dispatch-r2 lane A1）**

服务端从 hub v0.36.0 起就回了 `agents[]` 的 `childSessionId`/`stepCount`，子会话 detail 带 `readOnly:true`，
写路径回 `409 read_only_session`；客户端之前零实现，子代理对手机上完全不可感知。本版补齐：

- **徽标**：`SubagentRuns.kt#subagentBadgeText` ⇒「子代理 N 个（在跑 k）」，k = `alive` 计数（与服务端 `active` 同源）；
  详情页 `ChatTopBar`（可点开列表）与当前会话行 `SessionRow` 都显示；旧服务端没有 `agents[]` ⇒ 徽标隐藏。
- **列表面板**：`SubagentUi.kt#SubagentListOverlay`，每行 `label` + `状态 · agent · N 步`；
  `childSessionId` 为空的行不可点（不是「点了再报错」）。
- **只读会话页**：只发 `GET /v1/sessions/<child>/history?limit=100`，`alive` 才每 2 s 轮询；
  **不** `startSse`、**不**改 `currentId`、**不**写主聊天 `messages`/`marks`（与 web `web/subagent.js` 同口径）；
  结构上没有 `InputBar`/发送/停止/排队，页头常驻「只读：子代理会话」。
- **降级**（全在纯函数里，UI 不做判空）：`stepCount` 缺失/负数/非数字 ⇒ 0；`childSessionId` 缺失/空白 ⇒ 不可点；
  `state` 坏值 ⇒ 「状态未知」；`label` 空 ⇒ `agent` ⇒ 短 runId ⇒ 「子代理」；`readOnly` 缺省 ⇒ 仍按只读。
- **判据**：`SubagentRunsTest` **11 条**（`tests=11 failures=0 errors=0`）；`mobile-r3/check-ui.sh` 新增 **#73**
  （只发 GET history + 2 s 轮询 + 不开 SSE + 无写入口），阴性控制：只读页改开 `startSse` ⇒ 红；只读页里塞 `InputBar` ⇒ 红。
- 同时跟协议生成物（`ProtocolGenerated.kt`/`protocol.lock.json`/`protocol-fixtures.json`）到 hub 0.39.0 的契约。
- **待真机**：徽标/列表/只读页三态截图（本轮设备被占、`adb devices` 为空，未取租约）。

## v0.28.1 — 2026-12-13（versionCode 55）

**抽屉顶栏化简：连接状态点搬出来常驻，⋮ 直接进服务器设置**

用户 2026-12-13 15:53 原话：「化简安卓端的设置标识，直接把那个红点/绿点标识连接状态放到外面，
竖向的三个点直接进入服务器设置，省的一次展开」。旧形状是 ⋮ 弹两项菜单（服务器设置带三色点 + 服务器状态）。

- **三色状态点常驻标题行**：「Pi」右侧、⋮ 左侧固定一颗 10dp 圆点（绿 = 已连接且不在检查 / 黄 = 检查中或未连上但无错 / 红 = 未连上且有错），
  不再藏在菜单里；点它（40dp 热区）仍弹原来的「服务器状态」详情（颜色含义 / token / 最近错误）——能力不丢，只是不用先展开。
- **⋮ 单动作**：`DrawerOverflowMenu` 去掉 `DropdownMenu`/`DropdownMenuItem`，点一下直接 `onSettings()` 进设置页；
  无障碍文案改成「服务器设置」。主机地址本来就在设置页里可见，不再重复一行副标题。
- 门：`mobile-r3/check-ui.sh` 的 #9 改成新谓词（标题行有 `background(statusColor)` + 点击弹详情 + 无障碍文案；⋮ 体内不得再有
  `DropdownMenu(`/`DropdownMenuItem`/「服务器设置」「服务器状态」菜单行，且 `onClick = onSettings`），#72 保持「底部不许有整行服务器入口」；
  阴性控制：把 `Ui.kt` 换回 v0.28.0 版本，#9 立即红（缺 9 条锚点）。


**peek-mode：打开会话不再替你把 pi 拉起来（发送才拉起 / 发送即接管）**

hub v0.38.0 起，细节页多了只增字段 `viewer:{pid,alive,mode}`，`prompt` 成功回 `claimed:true`；
`/events` 仍是 **live-only** 路由（非 live 连上去会让服务端 spawn 一个 pi 并抢 owner）。
客户端因此改成与 web 同口径的「先探再连」：

- **打开会话先取详情**：`GET /v1/sessions/:id`（只读、不 spawn）与历史并行拉；`follow` 才连 SSE。
  `follow` 只有两条来源，且都不 spawn：`live`（hub 自己就在跑）、活 `viewer.mode="owner"`（桌面在写 ⇒ 服务端
  attach 只读跟随）。显式 `mode:"viewer"`（另一处只是打开着）不连（`/events` 回 `404 not_live`）；都没有就只走
  `/history`。旧服务端没有 `viewer`/`live` 就按「不连」降级——宁可不实时，也不为「只看一眼」的会话拉起进程。
- **输入区常驻一行只读提示**（新增 `peekState` 纯函数 + `UiState.peekNote`）三档：
  「未运行 · 发送即启动」/「桌面正在写 · 实时跟随（只读）」/「只读（另一处打开）· 发送即接管」。
  `mode` 缺省按 `owner`（0.5.x 指针只有 pid），只有显式 `viewer` 才算另一处打开；坏入参一律降级不抛。
  「桌面在写」必须连接（attach 零 spawn）：不连就等于看不到桌面在写的内容（复核 P1）。
- **发送即接管**：`prompt` 成功（旧服务端没有 `claimed` 也照此办）⇒ 收掉提示行并接上流
  （已有同一会话的流时不重连）；`POST /thinking` 在非 live 时本就 404，记下失败、认领后补一次，
  免得「发送后才生效的推理档位」被吞。
- **切地址重订阅只在本来就有流时做**：非 live 的 peek 会话不会因为换了条链路就顺手 spawn。
- 纯函数单测：`PeekTest`（live 不挂提示 / 活 viewer 判只读 / 死指针降级 / 老服务端 / 坏入参 / `mode` 只认 `viewer` 字面量）。

## v0.27.3 — 2026-12-13（versionCode 53）

**会话进度滑块设像素上限 / 一键回到最早 / 全量缓存体积门**

用户 2026-12-13 原话：「web端进度滑块在会话轮次少的时候很长，看起来很笨重，应该设置一个最大长度。
另外客户端没有很方便的回到最早会话开头的方式——用户只能不停地点击"加载更早"」。安卓与 web 同源同病，
本轮把三件一起修（web 在另一条 lane）：

- **块高加像素天花板**：新增 `SCROLL_BAR_WINDOW_MAX_PX = 96f` / `SCROLL_BAR_WINDOW_MIN_PX = 6f` /
  `SCROLL_BAR_WINDOW_MAX_PX_TICKS = 12` 与纯函数 `windowHeightPx(ratio, railPx, maxPx, minPx)`（比例优先、
  `railPx<=0` 不抛）。旧口径 `count<=6` 时块高恒为轨道 55%（手机 623px 轨 = 342px 长），现在 1–12 个
  刻度的会话被压到 96px；`windowHeightFor` 与 `SCROLL_BAR_WINDOW_MAX_RATIO=0.55` **一个字没改**，
  ≥13 个刻度仍退回纯比例（保住「块高 ∝ 可见范围」）。上界同时取 `min(96px, 轨道高)`（与 web 的
  `windowBoxPx` 同口径），轨道被挤扁时块不画出轨道外。
- **一键回到最早**：`ViewModel.loadOldest()` 走 `history?limit=0` 全量，**复用 `applyAroundPage` 的合并
  语义**（已有条目 key 不变、不整段替换丢中间段），落地后由 `scrollToOldestTick` 一次性滚到最旧一条。
  入口 = 消息区左下「↑ 最早」（只在 `historyTruncated` 即还有更早时出现）。体积门 `total ≤ 1200` 条 /
  `≤ 4 MiB`，超门不吃全量、保持分页并给一行说明；超门过的会话记入**内存负缓存**（`oldestOverGate`），
  本进程内再点不再重下全量，入口置灰并在按钮上写原因。
  全量页落地时 `sessionRaw` 直接取页面本身（纯函数 `sessionRawAfterAround`）：整页就是完整升序历史，
  再走「现有 + 新条目」的合并会变成 `[尾部, 头部]`（400 条进、76 条出），写盘后重开就是乱序。
- **全量缓存上限 + LRU**：`cacheWritable(bytes, entries)`（4 MiB / 1200 条）超门时**不覆盖**已有缓存
  （那份只有已加载页，够首屏用）；每次写缓存后都按 `planLruEvictions` 把当前主机缓存压回 32 MiB 预算
  （不只是全量写：逐页写累起来同样会超；从最久没打开的删起，刚写的那份不删）。
- 纯函数单测：`windowHeightPx` / `windowMaxPx`（1 刻度 55% ⇒ 96px、比例优先 37.38px、`railPx=0` 不抛、
  块高不超轨道）与 `cacheWritable` / `rawPayloadBytes` / `planLruEvictions`（4 MiB / 1200 边界、
  分页写也能收回）、`sessionRawAfterAround`（全量页保序）、`planOldestRequest`（负缓存命中不发请求）。

## v0.27.2 — 2026-12-13（versionCode 52）

**修回归：切主机后抽屉还挂着上一台的会话列表**

- 用户 2026-12-13 报告：「不同主机的会话列表缓存没有分开？我依然能看到不同主机的内容」。
- 根因：`selectHost()` 清了当前会话（`currentId`/`messages`/`cwd`/草稿附件键），但**漏了抽屉列表本身**
  —— `sessions`、`sessionOrder`、`recentlyAdded`、`sessionsTotal`、`sessionsFull`、`serverWorkspaces`、
  `workspaces` 都还是上一台的值。新主机没配对/连不上时 `refreshSessions()` 早退或失败，旧行就一直可见
  （host-settings-r1 G8 只把**历史缓存**按主机分了目录，列表状态漏了）。
- 修法：`selectHost()` 一并归零上述字段，并把列表轮询节流时间戳清零（新主机不能因为上一台 5 s 内刚
  拉过就跳过首拉）。字段清单抽成纯数据 `HOST_SCOPED_RESETS`（`HostSwitch.kt`），配 `HostSwitchTest`
  用真实 `ViewModel.kt` 做阳性样本、逐条「删掉必红」做阴性控制（否则这条判据是空转）。
- 历史缓存（`SessionCache`）本来就是按 `cacheHostDirName(hostId)` 分目录的，不受影响。

## v0.27.1 — 2026-12-12（versionCode 51）

**修复 CI 偶发假红：`TlsTrustTest` 用 base64 首字符做大小写反例**

- sha256 摘要的 base64 首字符可能是数字（约 16% 概率），`replaceFirstChar` 对数字是空操作
  ⇒ v0.27.0 的 tag CI 实测 `662 tests / 1 failed`（本机 15 连跑全绿，是随机密钥导致的偶发）。
- 改为取**第一个字母位**翻大小写，并断言 `swapped != body`，反例确定；不再偶发。
- 应用代码无改动（同 v0.27.0 的 ui-r18 内容）。

## v0.27.0 — 2026-12-12（versionCode 50）

**ui-r18：＋ 回到输入框右侧且面板悬浮 / 抽屉 ⋮ 收服务器设置 / 工作区排序三档**

- **T1 ＋ 不再占一条固定栏**：用户真机反馈上一版把「扩展面板」做成输入框上方独立一行 = 白吃高度、挤文字。
  现在 32dp 圆形 ＋ 键回到输入框行内**右侧**（文本域与停止/发送列之间，不新增行高），面板改走
  `Popup(alignment = BottomEnd, focusable = false)` 悬浮层（限宽 340dp / 限高 380dp + 滚动）——
  展开不推高输入栏、不压输入文本；排队条数叠在 ＋ 右上角（不再单独一行）。
- **T2 抽屉 ⋮ = 服务器设置**：底部整行「服务器设置 + 连接状态点 + 地址」删除（高度还给会话列表），
  ⋮ 里两项：「服务器设置」（状态点 leading + baseUrl 小字）与「服务器状态」（复用既有详情弹窗）；
  ⋮ 里原来那项「文件」按用户口径移除（文件浏览实现保留、暂无入口）。
- **T3 工作区排序三档**：新纯函数 `WorkspaceSort.kt`（`WorkspaceSortMode` 三档：最近活跃 / 客户端交互 /
  工作区体积；`orderWorkspacePaths`；坏值回落 `interaction`）+ 「工作区」标题行右侧 32dp `SwapVert` 图标键
  （`contentDescription = 排序：<当前档>`，旁边 11sp 显示当前档）。模式持久化在 prefs `drawerSortMode`；
  INTERACTION 档复用既有 `orderWorkspaceGroups`，未分类固定最后。与网页 `web/model.js` 同口径（跨端 X7）。
- **测试**：`WorkspaceSortTest` 13 条；`check-ui.sh` 重写 #9/#64、新增 #71/#72（714 处断言，最大编号 72）；
  单测 662 / 0 失败、assembleDebug 绿。

## v0.26.0 — 2026-12-12（versionCode 49）

**ui-r17 用户四条真机反馈（输入栏重叠 / 用量入口 / 抽屉锚点 / 排队消息撤回编辑）**

- **T1 ＋ 入口离开输入框**：`InputBar` 的「扩展面板」不再用 `offset` 浮在输入框上沿（与发送列上下相接 =
  用户说的「重叠遮挡」），改成输入框**上方独立一行**（左对齐 32dp 圆形带边框、与输入框留 8dp），面板仍从
  这一行向上展开；输入框本体彻底无覆盖层。check-ui #64 谓词按新形状重写（禁 `offset` 压边）。
- **T2 面板「用量」入口**（`ComposerPanel.kt`）：列表 5 项 → 7 项（图片/文件/**用量**/**排队**/推理强度/模型/插件），
  点「用量」直接复用既有 `UsageDialog`（上下文占用 + 计费 / 1M + 轮数与 tokens），不新造弹窗。
- **T3 抽屉不因刷新丢位置**：新增 `DrawerRows.kt` —— 把 LazyColumn 行序列抽成纯数据 `DrawerRow`（与
  `item(key=)` 同一份 key 真源）；关闭抽屉时记首可见行的 **key**（不是 index），打开并等
  `refreshSessions(force)` + `commitSessionOrder()` 落地后 `planDrawerRestore` 找回那一行，行没了才回落原 index
  （且不越界）。`DrawerAnchorTest` 9 条。check-ui #69。
- **T4 排队中消息（查看/撤回/编辑）**：`QueueOps.kt` 纯函数（`queuedMessages`/`queuePanelLabel`/`queueBadgeText`/
  `queueEmptyHint`），面板「排队」项内联展开逐条列出，每条「撤回」（调服务端 `queue/remove`）与「编辑」
  （调 `queue/update` 后把文本回填输入框，用户改完自己发）；输入栏旁显示「排队 N」徽标。客户端这次开始消费
  `queue` 事件（`{steering,followUp}`）。`QueueOpsTest` 5 条。check-ui #70。

**自签 HTTPS 真正连得上：指纹即信任（tls-pinning-r3）**

- 真机实测（v0.25.2，自签 hub `https://127.0.0.1:6794`，指纹已正确保存）配对仍失败
  `CertPathValidatorException: Trust anchor …`。根因：OkHttp 的 `CertificatePinner` 只是链通过后的
  **额外钉扎**，不替代系统信任链 —— 自签证书在链校验阶段就被拒，pin 根本走不到。
- 新增 `TlsTrust.kt`：`buildTrustManager(pins)` 里当叶子证书 SPKI SHA-256 命中已存 pin 时**自己认它**
  （绕过系统信任链），不匹配才回落 `delegate.checkServerTrusted` 走系统默认校验；`socketFactoryFor(pins)`
  用该 trust manager 起 TLS。
- `HubApi` 装配（都在 `tlsPinSpecFor(cfg)?.let` 内）：`sslSocketFactory(...)` + `buildTrustManager(...)`
  = 信任，「指纹已验过 ⇒ 放行主机名不匹配」的 `hostnameVerifier`（自签常配 IP/内网名，pin 强于 hostname），
  `certificatePinner` 保留为第二道钉子。**pins 为空 ⇒ 一行都不挂**（http / 公网反代零回归）。
- `TlsTrustTest` 16 条（现场造自签证书：KeyPairGenerator + 手拼 DER，不依赖 keytool/BouncyCastle）；
  check-ui #68 追加装配锚点。

## v0.25.2 — 2026-12-12（versionCode 48）

**自签 HTTPS 的指纹引导（真机实测暴露的死锁）**

- 真机实测：加 `https://127.0.0.1:6794`（自签）后配对失败 `CertPathValidatorException: Trust anchor …` ——
  该主机还没存指纹 ⇒ claim 不挂 `CertificatePinner`，走系统信任链必拒；而 UI 没有手填指纹的入口 ⇒ 自签 HTTPS 在
  App 上配不上。
- 主机详情新增 ②b「证书指纹（自签 HTTPS 用）」：`PiFieldRow` + 「保存指纹」；`setHostTlsFingerprint` 先过
  `TlsPin.toPin`（非法不落盘、给红字提示），写盘后刷新详情、激活主机立刻重建 api（pin 下一次请求即生效，claim 也带 pin）；
  已存指纹有只读行（未设置 / 已保存…（已生效））。
- 修误导文案：`pairingErrorMessage(err, url)` 改用**本次配对目标地址**（原来拼 `prefs.baseUrl`，从非激活主机配对时
  会说「连不上 <另一台>」）；两条配对路径都传自己的 url。
- `HostSettingsTest` 9 条；check-ui #68（三条锚点阴性对照全红）→ 79 条。

## v0.25.1 — 2026-12-12（versionCode 47）

**attach 会话的用户消息实时可见（桌面 TUI 手敲 / 插件队列消息）**

- 桌面 TUI 是写者、hub 只读跟随时（attach），旧 hub 不发 `user_message` ⇒ 桌面敲的话与
  `【pi:auto:idle】`/`【pi:auto:bg-done】` 这类插件消息在手机上只有重进会话才看得到。
- 新事件带 `source:"attach"`；客户端先按「文本 + 120 s 窗口 + pending」匹配本机的乐观气泡：
  命中 ⇒ 只把那条确认为已发送（不新增气泡），未命中才追加。`ChatMessage` 加 `pending`/`sentAtMs`，
  发送路径置 `pending = true`；`mergeUserEcho` 的附件升级分支复用同一确认函数。
- 单测 `UserEchoPlanTest` 13 条（窗内命中 / 超窗 / 不同文本 / 非 pending 不参与 / 空表 / source 两态）；
  check-ui #67（三条锚点阴性对照全红）→ 78 条。

## v0.25.0 — 2026-12-12（versionCode 46）

**自签 HTTPS 指纹 pinning + 用户口述六条交互修正**

- **TLS pinning（remote-access-r1 T1-App）**：`TlsPin` 纯函数把 `AB:CD:…` / 64 hex / `sha256/<b64>` 归一成 OkHttp pin；
  `HubConfig.tlsFingerprint` 按主机存，`HubApi` 主 client 挂 `CertificatePinner`（http / 无指纹主机不 pin，零回归；
  prompt/download/SSE 由 `newBuilder()` 继承）；两条配对路径都在世代守卫之后落盘指纹；证书不符抛
  `HubTlsPinException`「证书指纹不匹配…可能是中间人」，不被通用「连接失败」吞掉。
- **抽屉徽标（用户 R1/R2）**：`lastStatus=="running"` ⇒ 转圈且**先于**红点（干活中不再被上一轮的 error 画成失败）；
  绿点只给「每个工作区最新那一条已完成会话」，更旧的不追溯；已读判定明确只在客户端（本地 readAt）。
- **设置收口（R3）**：第一层「添加主机」去掉默认工作目录输入（目录归主机详情）；`FLAG_SECURE` 收窄到
  仅主机详情层，选主机列表页可真机截屏。
- **输入栏（R5）**：底部默认一行 —— 左 32dp 模式键、右停止/发送；＋ 提为输入框上沿浮标（32dp 圆形带边框），
  扩展面板仍在上方展开。
- **附件按会话（R6）**：`attachmentsByKey` 为真源、键与草稿同源（`draftKeyOf`），切会话互不串、删会话清理；
  `editAndResend` 不再摘出放回。
- **排序（R4）**：组内只按活跃时间（删掉「当前会话置顶」，保留 streaming 上浮 + 90 s 迟滞）；
  组间按用户交互（activeCwd → recentCwds → 其余），固定工作区仍置顶。
- 门：单测 **604 / 0 失败**；`check-ui.sh` 77 条 0 失败（#62–#66 新增，每条都做过改坏必红的阴性对照）；
  `bash plans/ui-r16/gate.sh --lane all` = PASS、`--selftest` 6 类坏样本必红。

## v0.24.0 — 2026-12-12（versionCode 45）

**首连页不再收集全局「默认工作目录」；协议常量/夹具从生成物取**

- **路径归主机（用户口径）**：首连页（`ConnectScreen`）删掉「默认工作目录」输入与其校验，`onConnect`/`saveConfig`
  改成两参；首次连接建出的主机 `cwd = ""`，目录只在「设置 → 连接与配对 → 主机详情」里按主机配置；空目录提示
  改成指向主机详情或抽屉工作区。`prefs.cwd` 全局写点清零（只保留激活主机镜像与 legacy 迁移读取）。
  `check-ui.sh` 新增 **#61**（逐函数体断言，9 条）。
- **协议消费**：`Api.kt` 的 SSE 边界帧/缺口帧判别改用 `ProtocolGenerated.BOUNDARY_FRAME` / `GAP_FRAME`；
  `/v1/health.protocolVersion` 经 `HubApi.protocolVersion()` 读入，服务端协议高于本机时给一条升级提示横幅。
- **夹具单测**：`FixtureProtocolTest`（纯 JVM，自带最小 JSON 解析器避开 android.jar 的 org.json 桩）读
  `app/src/test/resources/protocol-fixtures.json`（生成快照）：34 条事件 `type` / 94 条错误码 `code` 必须落在生成常量集合里，
  连接样本喂真 `SseStreamParser` 验 `Live` / `Gap` / 注释帧不结算。
- 单测 **569 / 0 失败**；`check-ui.sh` 73 条 0 失败；`assembleDebug` 通过。

## v0.23.0 — 2026-12-12（versionCode 44）

**设置页以「主机」为单位重组：服务器运维并入主机详情，配对/令牌/目录/缓存都按主机**

- **三层设置**：首页只剩四类（连接与配对 / 显示 / 数据与缓存 / 关于与教程）；「连接与配对」= 主机列表，
  点整卡进**主机详情**（第三层）；三层返回键互斥，逐层退（详情→列表→首页→聊天）。
- **服务器运维并入主机详情**：状态卡（版本/运行时长/监听/live 会话）、重启、更新、「重载后恢复中断会话」
  全部作用在**这一台**主机；`loadAdminStatusFor/restartHubFor/updateHubFor/setResumeAfterRestartFor` 带 `hostId`，
  旧的无参形状已删（不留双路径）。非激活主机一律 `HubApi(prefs.configFor(hostId))`，绝不借激活主机的 api。
- **每台主机自带**：名称、地址表（测速/推荐/添加，落 `addresses.<id>`）、默认工作目录、6 位码配对
  （已配对时间 / 设备名 / 重新配对 / 解除配对）、访问令牌（高级/回退，`token.<id>`）。
- **配对/令牌/身份的键名统一**：`saveHostPairing`/`clearHostPairing` 四键改走 `PrefsKeys.scoped`（不再硬编码拼接）。
- **会话缓存按主机（整体切换）**：目录 `filesDir/history-cache/<hostId>/<sessionId>.json`；
  `historyCache` 每次按**激活主机**取用（取消 `by lazy` 单例）；「数据与缓存」的用量与清理只算当前主机。
  legacy 扁平缓存仅在**单主机**时迁进该主机目录（多主机下同名会话归属不可知，宁弃不猜）。
- **令牌保存会重订阅事件流**：改对令牌后走 `applyEffectiveAddress(..., silent = true)`，
  不再「连上了但当前会话的事件流是死的」（401 停订后无法恢复的回归）。
- **修两类串台显示**：非激活主机的运维卡不再显示激活主机的「监听」；配对失败提示只出现在发起那台主机。
- 单测 **566 / 0 失败**（新增 `HostSettingsTest`、`SessionCacheHostTest` 8 条）；`check-ui` **72** 条（新增 #59/#60）。

## v0.22.1 — 2026-12-12（versionCode 43）

**切主机时序不再串台/卡转圈；坏主机档案不再整表丢失**

- **切主机时序（H-1/H-2）**：`openSession` 进函数即记 `hostEpoch`，历史回填的两处异步写入前先校世代，
  不等就**先复位 `loadingHistory` 再丢弃**（旧实现早退跳过复位 ⇒ 永远转圈）；`refreshServerWorkspaces`
  的世代早退同样先复位 `sessionsLoading`。`check-ui` 新增 **#58**（逐函数体断言：3 处 `hostEpoch`、
  2 处 `sessionsLoading` 复位、`selectHost` 复位、`deleteHost` 清 `activeCwd`）。
- **坏主机档案不再整表丢弃（H-5）**：`decodeHosts` 改为逐元素容忍（缺 `{`/缺 `}`/非对象/缺 id·baseUrl
  只丢该元素，其余主机保留），避免「一份坏数据 ⇒ 主机列表清空 + `token.<id>`/`deviceToken.<id>` 变孤儿」；
  重复 id 仍保留先出现的。
- **legacy 地址表孤儿（H-4）**：`migrateLegacyHostAddressesIfNeeded` 除 `init` 外，在 `hosts` 写入路径
  （首连页/配对建出第一台主机）末尾也幂等执行一次；迁移成功才删 legacy、失败下次再试。
  决策抽成纯函数 `planLegacyAddressMigrationFromRaw` + 新 `PrefsMigrationTest`。
- 单测 **550 / 0 失败**（`HostsTest` 35→40、`PrefsMigrationTest` 6）；`check-ui` **70** 条。

## v0.22.0 — 2026-12-12（versionCode 42）

**配对身份与凭据按主机存；不再串台；android 仓有了仓根单入口门**

- **设备身份按主机**（`r13-fixups` R13-1，`Api.kt` + 新 `PrefsKeys.kt`）：`deviceId`/`deviceName`/`pairedAt`
  从全局键改成 `X.<hostId>`，形与 `token.<id>`/`deviceToken.<id>` 一致；写入只落本机键，
  legacy 键**只读回落**且**只在单主机时生效**（多主机下回落会把上一台的 `pairedAt` 显示到未配对主机的
  配对卡上）；删/换主机只清该主机三键，legacy 键保留（回退旧版仍可用）。键名生成为纯函数 + `PrefsKeyTest`。
- **主令牌进 SecretStore**（R13-2）：`token`/`token.<id>` 的值改由 Keystore 加密（键名不变），
  `Api.kt` 不再有明文 prefs 读写；旧安装直存明文由 `SecretStore.read` 的既有「非 `enc:v1:` ⇒ 当明文并改写密文」
  分支自动迁移；解不开就视为需重新输入，不崩不覆盖。
- **仓根单入口**（R13-4b）：新增 `scripts/gate.sh`（`--fast`/`--all`，0/1/77 三态）：
  `--fast` 聚合 `check-ui.sh` + `mobile-r13/gate.sh`；`--all` 再加 `:app:testDebugUnitTest :app:assembleDebug`，
  缺 `JAVA_HOME`/`ANDROID_HOME` 时该步记 SKIP 且整体退 **77**（灰不是绿）。不自己 take slots，由调用方 `slots run` 包。
- `check-ui.sh` 67 → **69** 条（#56 身份按主机含 `hostCount ≤ 1` 回落门槛；#57 主令牌走 SecretStore），
  每条都做过「注入坏值必红」；单测 **539 / 0 失败**（`PrefsKeyTest` 9 条）。

## v0.21.0 — 2026-12-12（versionCode 41）

**SSE 连接层对齐契约：gap 帧 + data `live` 权威边界 + 统一退避**

- **`gap` 帧**（`decouple-r2` C-CONN）：服务端回放窗口已滚掉客户端游标时收到 `{"type":"gap",…}`，
  可能在边界之前；`Api.events` 新增 `onGap` 回调，不受 `boundarySeen` 过滤。收到后把游标置为
  `latestSeq` 并复用 `reloadAllHistory` 全量重拉该会话（不新增端点）。
- **边界**：data `{"type":"live"}` 是权威边界；`: live` 注释帧保留为 legacy 兼容（不再只认注释）。
- **SSE 行解析**抽成纯类 `SseStreamParser`（无 OkHttp/org.json），边界/分帧/`id:` 归属可单测。
- **重连退避**统一为 `2s ×2 封顶 10s`（`live` 后归零），`401/403/404` 停止重连；连续 20 次收口提示不变。
- 新增 `StreamProtocolTest.kt` 11 条纯 JVM 用例（gap 顺序 / 边界两态 / 退避序列 / 判停）。

## v0.20.0 — 2026-12-12（versionCode 40）

**设置六类合成五类「连接与配对」+ 多主机档案 + 没会话也能选模型（r13）**

- **设置合并**：`连接与地址` + `设备与配对` 两页合成一页「连接与配对」，顺序 = ① 主机 ② 地址表/测速/推荐
  ③ 6 位码配对卡 + 访问令牌 + 默认工作目录 ④ 保存连接；改一台机器的连接不再来回切两页。旧路由常量
  `address`/`pairing` 已删（`settingsSection` 不持久化、分类 id 只来自 `SETTINGS_CATEGORIES`，不再保留
  归一映射这层死代码；认不出的 id 落回设置首页）。`SecureWindow` 仍只覆盖这一页（含令牌），其余页可正常截图报障。
- **多主机**：`Hosts.kt` 纯函数维护主机档案（`HostProfile(id,label,baseUrl,cwd)`）：显示名去 scheme/路径、
  同名自动加 ` (2)`、JSON 数组往返（**逐元素容错**：坏条目只丢自己，重复 id 保留先出现的）、legacy 单地址
  **一次性幂等迁移**（决策抽成 `planLegacyHostMigration` 纯函数）、删激活主机回落到后一台/前一台、
  删到 0 台回首次连接页并清掉它的令牌与地址表。凭据按主机分开存（`token.<id>`/`deviceToken.<id>`）；切换主机
  = 断 SSE、清当前会话视图与历史、重拉会话/模型列表（streaming 中只提示不 abort 远端会话），**只由用户显式
  点击触发，绝不静默切换**。切主机同时清 `activeCwd`/`pendingModel`（上一台的工作目录不存在会让建会话 400，
  上一台选的模型也不该复活到新主机首个会话）。6 位码配对成功而还没有主机档案时按保存连接同一口径建第一台。
- **地址表按主机一份**：`addresses.<hostId>`（JSON 数组）取代全局 `hostAddresses`；legacy 全局表一次性迁给
  激活主机（幂等，迁移后删 legacy 键）。测速/自动选最快只在激活主机自己的地址里挑，且写回生效地址前校验
  主机世代号（切主机后回来的旧结果直接丢弃，绝不把 A 的地址写进 B）；删主机一并清 `addresses.<id>`。
  有主机但还没令牌时 `connect()` 落一条 WARN（「这台主机还没有访问令牌：去 设置 → 连接与配对 填入」）。
- **没会话也能选模型**：`currentId == null` 时模型按钮不再弹「先开一个会话」，改为把选择落盘 `pendingModel`
  并给 INFO 横幅「已选 …，开新会话时生效」（不发请求、不弹 WARN）；底栏模型按钮回显待生效值；首次发消息/新建
  会话把 `pendingModel` 作为 `POST /v1/sessions` 的 `body.model` 带上，成功后清空。
- **二轮复核修复**：6 位码配对是异步的 —— claim 在途时切主机，A 的地址/配对令牌会被写进 B 的档案，
  现在 claim 起手记世代 + 目标主机，`completePairing` 写盘前比对，不等则丢弃并提示「主机已切换，配对结果
  未应用」；世代校验扩到 `fetchAllSessions` / `refreshServerWorkspaces` / `openSession` 历史回填；所有
  世代不符的早退都把 `sessionsLoading` 归位、切主机显式重置（抽屉不再永久转圈）；删到 0 台也清
  `prefs.activeCwd`（与切主机同口径）；「启动时还没有主机」留下的 legacy 地址表在首连/配对建主机后补迁移
  （幂等，不再变孤儿）。
- **终验修复**：首连页起手还没有主机时，claim 在途期间点「保存连接」会建同一地址的 default 主机并自增世代 ——
  这不是「切走」，不能把真实成功的配对丢掉（服务端会留孤儿设备）。判定抽成纯函数
  `pairingTargetStillCurrent(targetHostId, activeHostId, activeBaseUrl, pairingBaseUrl)`：有目标主机只认 id，
  首连页空白目标只认同地址；`saveConfig` 首建主机也自增世代（在途旧回调必被作废）。
- 门禁：`bash plans/mobile-r3/check-ui.sh` = 0（67 条；#54/#55 已按复核收紧成「写错也红」：
  无会话分支必须 INFO、建会话实参取自 `state.pendingModel`、成功块位置敏感清盘、refreshExtensions 无无会话早退、
  selectHost 体内真断开/清空/重拉、合并页四段顺序、世代校验落在各函数体内（refreshSessions 成功+失败两条、
  fetchAllSessions、refreshModels、openSession）、F4 配对建档在 deviceToken 之前、P1-1b 配对世代校验、
  `HostsTest` ≥19 个 `@Test` 且真断言调用 ≥2×`@Test`）；
  `assembleDebug` + `testDebugUnitTest` 519 条全绿（`HostsTest` 35/35）。

## v0.19.1 — 2026-12-11（versionCode 39）

**滚动条滑块长度不再随位置/会话变化（scrollbar-r1）**

- 现象（用户真机反馈）：右侧进度条滑块**每跨过一枚检查点就变长/变短**，切会话时还会来回伸缩。
- 根因（只读调查 + 代码锚点）：线上驱动长度的是 `markWindow()` 的 `bottom = (j+1)/N`、`height = bottom-top`
  ——分子是「视口里挤着几枚刻度」，所以每跨一枚刻度就跳 `1/N`；`N` 又随会话变（切会话时 `marks` 先清空、
  降级路径与刻度路径**两套 clamp 区间**互切，叠上高度表按 items 实例清零 ⇒ 一次切换至少两次跳变）。
- 修法：长度改由纯函数 `windowHeightFor(count) = clamp(SCROLL_BAR_VIEWPORT_TICKS / count, 0.06, 0.55)`
  决定 —— **只与检查点个数负相关、与滚动位置无关**；两套路径共用同一个值（不再公式互切）。
  滑块位置（`top`）仍按刻度序号，因此点刻度跳转的对齐关系不变。
- 单测：`ChatScrollBarTest` 新增「负相关 / 单调不增且在钳位区间 / 同一会话任意位置长度不变」三条，
  原有 `markWindow` 断言按新契约改写（同一容器三种位置高度必须相等）。

> 真机复查待下一窗口（设备被其它 lane 占用）：装上后开一个多检查点会话，拖动进度条分别截图量滑块像素长度应一致。

## v0.19.0 — 2026-12-11（versionCode 38）

**固定会话/工作区（含拖拽前置）+ 输入栏仿 DeepSeek 改版（图标化模式键 + ＋面板）**

- **固定会话**：抽屉里长按会话 →「固定会话」，该会话在**所属工作区内置顶**、行尾显示 📌；再点一次「取消固定」。
- **固定工作区**：工作区 ⋮ →「固定工作区」，置顶区排在各时间档之前、组头显示 📌。
  两者都按**有序列表**存本地 Prefs（`pinnedSessions` / `pinnedWorkspaces`，顺序即展示顺序）。
- **拖拽排序前置**（本轮不出手势）：`Pins.kt` 落地 `pinnedFirst` / `movePinned` / `togglePinned` / `parsePinned`
  与 `REORDER_GESTURE_ENABLED = false`；拖拽落定后「`movePinned` → 写 Prefs」是唯一写入口，注释写明接线点。
  23 条单测覆盖越界/同位置/幂等/坏值去重。
- **输入栏按用户真机反馈改版**（v0.18.2 竖排列「有效但小字挤不下、输入框变高」）：
  - 模式键只留 icon（⚡ 插队 / ⏳ 排队），**去掉中文常驻小字**；单击切换后弹 **3 s** 气泡解释
    （「已切到「插队」：这句话马上加进这一轮」/「已切到「排队」：等这一轮说完再发」）。
  - 右侧动作列**只留两格**：`＋`（扩展面板）/ 发送（执行中其上加停止）⇒ 输入框高度 134dp → **74dp（空闲）/ 108dp（执行中）**。
  - 附件（图片/文件）、推理强度、模型、插件全部收进 **＋ 面板**；输入框上方那行常驻 chip（ctx/推理/模型/插件）整行删除，
    **上下文 chip 不再保留**（已由回合结束统计代替）。
- `check-ui.sh` 断言 57 → 64 条：改写 #3（常驻 chip 行已删的反向断言）、#40–#42（新形状），新增 #47–#49（固定）、#50–#52（面板/气泡）。

> 真机：ELS-AN00（`MDX5T20730009849`）验证 —— ＋ 面板五项与推理 chips、模式键 icon + 3 s 气泡、输入框变矮；
> 固定会话（组内置顶 + 📌）、固定工作区（置顶区第一 + 📌）、`shared_prefs` 里两个 pins 键有序落盘，验完已复原为空。
> 截图 `/tmp/pi-hub-ui-r12/r20-*`，台账 `plans/pin-reorder-r1/DEVICE-VERIFY.md`。

## v0.18.2 — 2026-12-11（versionCode 37）

**输入栏动作键竖排 + 插队消息可见 + 首轮不再「空白 · 0 tokens」**

- **输入栏动作键改右侧竖排一列**（用户 2026-12-11 截图：横排把打字区压成瘦长竖缝）：附件 / 发送方式
  （闪电=插队、时钟=排队，9sp 小字）/ 停止（仅执行中）/ 发送，四格 32dp、间距 2dp。改前四个动作横排合计
  ~198dp（「⇥ 插队」长文案 chip 一家就占 ~70dp），改后列宽 32dp，输入框多拿回约 160dp 横向空间。
  顺序抽成纯函数 `inputActionOrder()`（`InputActionOrderTest` 4 条钉住：发送永远最下、停止仅执行中、不重不漏）。
- **插队消息（steer）终于能在对话里看见**：回显追加进列表时 LazyColumn 会锚住旧条目，用户只看到上一轮的
  「过程」卡片。现在回显（`userEchoTick`）走唯一贴底出口 `requestSnapBottom(ExplicitSend)`，插队那句自动进视口。
- **SSE 不再被 `callTimeout(60s)` 定时掐断**：事件流客户端清了 call 超时（读超时 90s 兜底 + 调用方 75s 心跳判死），
  长工具/插队窗口（>60s 的轮次）不会再丢整段增量；断线改为**留日志 + 只有 401/403/404 停订 + 退避重连（封顶 20 次）**，
  不再「一次 4xx 永久停订、其它异常静默吞」。
- **首轮不再「思考中但一片空白 · 0 tokens」**：① 生成中 usage 恒为 0（provider 只在最后一个 chunk 给 usage）
  不再画成「0 tokens」，改成「生成中 · 等待首个输出」；② 模型还没吐第一个 token 时补一个「正在写」占位（点点点），
  避免界面看着像卡死。
- 设置「显示 → 运行中发送」的说明句改口（切换键现在在右侧竖排动作列里）。

> 真机：ELS-AN00（`MDX5T20730009849`）验证 —— 键盘展开/收起、执行中四格、插队横幅 + 插队气泡自动进视口、
> 75 s 长轮全程无断线日志、首 token 前显示「· · · + 生成中 · 等待首个输出」。截图 `/tmp/pi-hub-ui-r12/`，
> 台账 `plans/r12-inputbar-steer/DEVICE-VERIFY.md`。静态验收 `check-ui.sh` 56→57 条，`fails=0 skips=0`。

## v0.18.1 — 2026-12-11（versionCode 36）

**设置「连接与地址」按用户口径简化 + 窄屏(300dp)+系统字号 1.25 的排版修复**

- 页面只剩四个动作：**添加服务器地址 / 一键测速 / 自动换线选最快 / 保存连接**（按钮文案同步改名）。
- **去掉独立「端口」栏**（设置页与首连页都去掉）：端口就是地址的一部分（`192.168.1.5:6768`），
  地址里不写才回落到默认端口 6768，两页各用一句说明提示；`setDefaultPort()` 保留但 UI 不再调用。
- **去掉页底绿色「已连接」**：与「保存连接」语义重复，可连性已由地址行徽标/抽屉状态表达。
- 地址行重排：地址占整行（`maxLines=3`），编辑/删除下沉到第二行右侧。vivo 实测（1440px/密度 768 ⇒ 300dp +
  `font_scale 1.25`）原来地址文本只剩 **101dp**，`https://xuqianhui.tail7a2807.ts.net` 被省略号吃掉尾巴；
  现在 IPv6 字面量 `http://[2001:da8:…]:16770` 三行完整可读。
- **`连接与地址` 不再 `FLAG_SECURE`**（用户反馈：整页被当隐私内容、无法截屏，报障只能靠 uiautomator）：
  地址是「往哪连」不是凭据，只有含 token/deviceId 的「设备与配对」仍进安全窗口。
- 一键测速可见性：进行中每行显示「测速中…」（以前只有按钮变字），测完给汇总
  「已测 N 个地址：X 个可达（最快 M ms），Y 个不可达」。
- 「智能推荐连接地址」旁新增 ⓘ：点开解释推荐原理（服务端网卡/监听 → 手机实测 /v1/health → 难度排序 → 从不静默换线）。
- 教程屏命令更新到当前 CLI（`pi-hub install/restart/status`、`pi-hub token --pair`、`pi-hub web`），
  三步走改成「起服务 → 生成配对码 → 设置页加地址 + 一键测速 + 保存连接 / 设备与配对输码」。

> 真机：vivo `10AF5J0FHQ0039G`（Android 17 / 1440×3168 / 密度 override 768 / font_scale 1.25，走 4G）上验证了
> 地址行重排、一键测速（3 地址并发：127.0.0.1 `9 ms`、公网 IPv6 `106–166 ms`、公网 IPv4 `超时`）、
> 汇总行、ⓘ 弹窗与页面截图；截图见 `plans/vivo-addr-ui/`。**本轮「保存连接/配对」未在真机上复验**（设备已归还用户）。

## v0.18.0 — 2026-12-11（versionCode 35）

**运行中发送默认「插队」（steer），可显式切「排队」**

- 输入栏新增发送模式切换（`⇥ 插队` / `⏳ 排队`，`content-desc="运行中发送方式：插队"`），默认插队。
  agent 正在跑时发送不再一律排队到本轮结束：默认走 `steer`（本轮立即生效），切到「排队」才 `followUp`。
- 持久化 `Settings.streamingSendMode`（`"steer"|"followUp"`，缺省 `steer`）；`Api.kt` 的 send 路径按模式带
  `streamingBehavior`，idle 时不带。服务端零改动（两个入口本来就有）。
- 真机取证（MDX5T20730009849）：插队 ⇒ SSE `user_message` 落在本轮内（assistant 仍在生成）；
  排队 ⇒ 落到本轮 `turn_end` 之后。`check-ui.sh` fails=0，`assembleDebug` 成功。

## v0.17.9 — 2026-12-10（versionCode 34）

**修 vivo 真机取证抓到的两个血缘 UI 缺陷（D1/D2）**

- **D1 徽标被裁到屏外**：抽屉行里同时有 `⑂ 派生自` 与 `⑂ 派生出` 两个徽标时，第二个原来挤在同一行被裁掉
  （真机 uiautomator 给的 bounds 是 `[1229,913][1440,1144]`，可见区右侧空白）。徽标区改为一徽标一行。
- **D2 面包屑三段全截成 `# M…`**：同一批 fork/handoff 的标题前缀相同，三段各分 1/3 宽度后被从头部截断 ⇒
  祖先/父/当前无法区分。新增纯函数 `compactBreadcrumbLabels`（总长超预算时**留尾截头**，短标签一字不改、单段不缩放），
  并接进顶栏面包屑；单测 `LineageTest` 第 13 条（含阴性对照），450 单测全绿。
- 真机取证：vivo `10AF5J0FHQ0039G` 上装本 tag 的签名 release APK（与现有 release 签名一致，可覆盖安装、不丢 token）。

## v0.17.8 — 2026-12-10（versionCode 33）

**会话血缘可见（交棒/分叉的父子关系）+ 插件注入消息可分类**

- 会话列表（抽屉组 + 工作区二级页）显示血缘徽标：`⇄ 交棒自 <父>` / `⑂ 派生自 <父>`（`source=pi` 时标「（TUI）」），
  有派生的显示 `⇄ 交棒给 N` / `⑂ 派生出 N`；点父/子直接切到对应会话。
- 会话页顶栏副行增加父链面包屑 `祖先 › 父 › 当前`（最多 3 段，更多折叠成 `…`），每段可点。
- 服务端新事件 `session_added`：新会话即时插入/置顶（`new` 标识 30s），交棒时给一条 toast；**不自动切会话、不动消息区滚动**。
- 插件注入消息（`【pi:<source>[:<kind>]】` 前缀，语法由 pi-plugins 冻结）渲染成可折叠的系统提示行，不再混进普通用户气泡。
- 单测新增 23 条（`LineageTest` 12 / `SessionAddedTest` 4 / `NotifyTagTest` 7），全量 441/0/0/0；`check-ui.sh` = 0。

## v0.17.7 — 2026-12-10（versionCode 32）

**进度条改「全会话检查点」（按次数均分）+ 懒加载不再抢焦点**

- **刻度覆盖整个会话**：改用服务端新接口 `GET /v1/sessions/:id/marks`（整会话检查点），不再只画「已加载页」里的轮首；
  位置按**序号**均分（`markRatio(k,n)=(k+0.5)/n`），短内容不再把触点挤在一起。窗口块由「首/末可见刻度序号」算。
- **拖到没加载过的检查点也会跳**：目标不在已加载区 ⇒ 先 `GET /v1/sessions/:id/history?around=<entryId>&limit=` 取回邻域再滚过去
  （`404 unknown_entry` 给提示并重拉刻度）；拖动会关跟随闸，避免被阅读锚点/流式增量拽回。
- **上翻加载更早不再跳焦点**：阅读锚点的 Restore 只在「已知成因」帧内发（`anchorAction(following, cause)`），`following==true` 时只做 Rebase，
  不再因为任意高度变化把首条可见消息硬拽回旧偏移。
- **过程组 key 按轮稳定**（`processGroupKey(turnKey, 轮内序号)`）：同轮新消息落地/前置不再换 key，避免整行重建导致展开态丢失与高度突变。
- 单测 418/418；`chat-scroll-r2 --lane android` fails=0、`check-ui.sh` fails=0。真机取证待有 hub 会话的窗口补（`logcat -s PiScrollR2` 的 `PAGE_LAND`）。

## v0.17.6 — 2026-12-10（versionCode 31）

**右侧进度条区分「用户发言」与「AI 正式回答」**

- 以前刻度只标每轮的 user 消息，AI 的正式回答在轨道上没有点位。现在一轮出两个刻度：
  `user` = 该轮提问（8dp 长、主题色），`ai` = 该轮**最后一条定稿且有正文**的回答（4dp、次要色 55%），
  判据与回答末尾操作行的宿主同源（`tickMarks()` 纯函数，同轮多条只取最后一条、空回答与流式中那条都不标）。
- 拖动/按下时的预览气泡两类都参与：命中 `ai` 刻度时显示回答正文首行（≤40 字）。
- 落点算法未变（`dragScrollOffset` 仍只看 content/viewport/rail，不读刻度）。
- 单测 `ChatScrollBarTest` 19 条（新增 6 条，含同轮多回答、流式中不标、空白回答不标）；真机像素读数
  user 26px≈8dp / ai 12px≈4dp。

## v0.17.5 — 2026-12-10（versionCode 30）

**上翻“跨越/退一整轮”三个根因一起修 + 拖进度条不再被阅读锚点拽回**

真机 logcat（`PiScrollR2` TAG）坐实的是三个叠加缺陷，不是一个：

- **H3（主因，退整屏）：阅读锚点回写偏移量口径错**。`LazyListItemInfo.offset` 在 reverseLayout 下是
  **负数**（= `-firstVisibleItemScrollOffset`），旧代码直接拿去 `scrollToItem(idx, off)` ⇒ 每次都把那条
  消息朝“新”的方向推走整个偏移量（真机：`off=6141 → 0`，一次拽回 6141px）。现改为与
  `scrollToItem` 同口径的 `firstVisibleItemScrollOffset`。
- **H2（分页落地漂移）：`following=false` 时直接放弃纠偏**。用户正在读历史时恰恰最需要保持位置，
  旧代码在那里 `return`，每次分页落地留下的 106px 位移无人纠（4 次实测一致）。现改为按**请求帧**
  锚点纠一次（`PREPEND_REANCHOR_MAX_DRIFT_PX=240`），判据不看 `following`。
- **H1（落点算错）：分页锚点存的是展示项 key**。`DisplayItem.Process` 的 key 是 `-组内首条消息 key`，
  新页尾部并进当前组时组 key 就变了 ⇒ 查不到 ⇒ 退回纯下标推算。现存 `anchorKeyOf(item)`（组取组内首条
  消息 key）并用 `resolveAnchorIndex` 按组成员找回。
  判据抽成 `PagingPrepend.kt` + `PagingPrependTest.kt`（7 条）。
- **B3：拖进度条第一下被拽回**。手势按下那一帧就同步置 `barActive`（不再等 `LaunchedEffect` 晚一帧），
  锚点循环按 `scrolling=true` 走 Rebase。真机：旧版 `off=6141→0`（6141px 拽回）⇒ 新版 `i=31/off=615` 全程不动。
- 真机验收：分页落地 106px 漂移 + `PAGE_SKIP` ⇒ `resolved=19 target=19 reposition=true`、0px；
  `chat-scroll-r2 --lane android --device` = 0（10 PASS）、`chat-scroll-r1` = 0、`check-ui.sh` = 0；单测 394/0。
- **已知限制（AD3 复验部分 FAIL，不属本版引入）**：列表停在内容端时折叠/展开大过程组，
  补偿方向被 `canScrollForward=false` 吞掉（探针 `Stuck → rollback`），残留 = 全部生长（874/1653px）；
  屏中部两处展开补偿 `residual=0px`（PASS）。证据在 `plans/chat-scroll-r2/DEVICE-VERIFY.md` §AD3.3。

## v0.17.4 — 2026-12-10（versionCode 29）

**进度条去吸附改线性拖拽（含死区修正）+ 折叠不再被新工具顶开**

- **进度条落点改成线性均匀拖拽**（chat-scroll-r2 A1/A2）：删掉「吸附到最近轮首」的落点入口，
  手指 y 归一 `p` 后直接换算内容位置 `o = (1-p) * maxScroll`（`maxScroll = content - viewport`）。
  旧的 `(1-p)*content - viewport` 会让轨道末尾 `viewport/content` 那段成为**死区**
  （content 2721 / viewport 655 ⇒ 底部 24% 拖了不动），这次一并消掉；`p=0` → 最旧端、`p=1` → 贴底。
- **轮首只做刻度标记**（A3）：`segmentStarts`/`tickRatio` 仍在，按下/拖动时画 2dp 细线，不参与落点、
  跨刻度不停顿；拖动预览气泡仍显示「离手指最近的轮首」正文首行，只作提示。
- **折叠意图按「轮」记**（chat-scroll-r2 B1）：用户手动折叠「过程」后，本轮内新工具换出来的新组 key
  继承折叠态，自动展开每轮最多一次 ⇒ 不再出现「折叠了又自己展开」的抽掽；
  判据抽成纯函数 `resolveGroupExpanded` / `shouldAutoExpand`（`ProcessExpand.kt`）。
- 门禁口径：`chat-scroll-r1/check.sh` 的贴底断言改成 `requestSnapBottom → FollowGate.shouldSnap`（mobile-r15 口径）。
- 验收：单测 387/0；`chat-scroll-r2/check.sh --lane android --device` = 0（10 PASS）；`check-ui.sh` 0 fail。
  真机 P40 Pro：同一 y 重复拖 3 次落点 md5 全同（0px 差）；手指 2/4/6/8px → 31/64/95/127px（偏差 ≤1.9%，
  每 100px 屏高 ≈1580px 内容）；按住态轨道 20px≈6dp、刻度 7.85dp；B1 连拍 10 帧（16s）折叠态恒定。

## v0.17.2 — 2026-12-10（versionCode 27）

**修复：往上翻加载更早一页后点进长会话闪退（LazyColumn `Key "13" was already used`）**

- 根因：更早一页的 key 从 1 往 0 数（`0-size .. -1`），展示层过程组 key 取 `-组内首条消息 key`，
  于是更早页里的过程组 key 变成 `1..n` 正数，直接撞上首屏消息的 key（真机 logcat：`Key "13" was already used`）。
  现在更早页从 `OLDER_KEY_BASE = 1 shl 52` 往下排：消息 key 永远是正数、过程组 key 永远是负数，两个命名空间不重叠。
- 单测补回归：`olderKeysLiveAboveTheFirstPageRange` / `prependingOlderPageKeepsDisplayKeysUnique`
  （预置首屏 13 条 + 更早页 13 条，断言展示层 key 两两不同且正负分区）。
- 真机（P40 Pro）：该会话开→翻到顶→再开三轮，无 FATAL；`check-ui.sh` 0 fail。

## v0.17.3 — 2026-12-09（versionCode 28）

**展开锚定改成单笔定量 + 贴底所有权收敛到 FollowGate**

- 展开组头不再「探针定号 + 最多 4 次 scrollBy」：量一次 Δ、滚一笔、不再修正；`|Δ| > 0.6×视口` 或探针没推动
  组头 ⇒ 回滚到 toggle 前位置并放弃。`expanding` 期间阅读锚点与自动贴底整段跳过（进度条采样同样跳过）。
- 删掉「贴底就放弃补偿」的 bail：贴底与屏中部走同一条单次补偿（不再留组头上移 Δ）。
- 贴底所有权从 `MessageList` 本地闭包提到 `FollowGate`（纯类）+ `MainScreen` 持有：全列表只剩
  `requestSnapBottom(reason)` 一个滚动出口，`atBottom = true` 硬编码与 `snappedFor/token` 去重已删。
- 单测 **382 / 0 失败**（新增 `FollowGateTest` 8 条 + `ExpandAnchorTest` 6 条）；`check-ui.sh` 50 条断言
  fails=0（含新增 #37/#38）。
- **真机已知项（未修，本轮不改）**：`mobile-r15/DEVICE-VERIFY.md` 里 C（超大思考组展开后组头被顶出视口）
  与 D-1（贴底刚滑完未静置就点组头，这一次没补偿）两条仍 FAIL，按「计数口径诚实」保留在报告里。

## v0.17.1 — 2026-12-08（versionCode 26）

**进度条吸附闭环 + 手势级「不拽回底部」+ 真机验收落地**

- 进度条吸附补闭环：`scrollToItem` 后按 `h_i - V` 再滚一次，并用**屏幕实测残余量**迭代修正（最多 3 次），
  段首上边缘真正贴到视口上沿（真机三档点按实测 top=326/326/365px）。
- 「进会话刚上翻被拽回底部」补手势级闩锁：内容还没加载完/列表根本不可滚时，位置快照看不出用户意图，
  现在按垂直拖动（超过 touch slop）直接关掉自动跟随；只是点一下且本来在底部则保持跟随。
- 真机验收（chat-scroll-r1 S1–S5 / session-order-r1 o1–o3）全 PASS：`check.sh --device` 两个都 exit 0；
  抽屉滚动 gfxinfo：351 帧、janky 2.85%、p90 16 ms。
- 单测 362 / 0 失败。

## v0.17.0 — 2026-12-08（versionCode 25）

**会话右侧进度条 / 上翻不再被拽回底部 / 等待首 token 不再渲染成 idle / 会话列表稳定排序 + 滚动卡顿**

- **右侧进度条**：会话内右侧常驻 3dp 细条（按住/拖动变 6dp），可见窗口块随滚动移动；按下显示段首刻度，
  拖动时左侧浮出一行预览（该轮 user 消息首行，>40 字省略）；点/拖**吸附到每段发言的开头**（段 = 一轮），
  在 18dp 竖条内起手才接管手势，不挤占正文。
- **进会话刚上翻不再被拽回底部**：根因是两段式历史落地时的强制贴底 + 两帧延迟窗口 + 32px「贴底」容差；
  改成显式跟随闩锁（上翻即关闭、回到底部/自己发消息/换会话才重开），自动贴底全部走 `shouldAutoSnap`。
- **等首 token 不再显示成 idle**：`streaming` 期间状态文字为空时顶栏兜底「思考中…」（`topBarStatusText`）；
  配合 hub v0.17.7 的收口修复（attach 不再 1.2 s 静默就发 `settled`），上游慢的整段等待都保持“思考中”。
- **会话列表稳定排序**：不再按实时 `updatedAt` 排；改为提交式排序（抽屉打开 / 回前台 / 自己发消息 / 本轮结束
  四个提交点 + 90 s 迟滞），抽屉打开期间不重排；当前会话组内置顶、streaming 会话豁免迟滞；工作区组同一套规则。
- **抽屉滚动卡顿**：`SessionItem.updatedMs` 改惰性解析（不再每次比较都 `Instant.parse`）；`buildWorkspaceGroups`
  每会话只规范化一次 cwd（1000 行档从 ≥2 万次降到 ~N+W）；滚动状态改在协程里读（fling 起手不再整块重组抽屉）；
  搜索态去掉 item 体内的全表扫描；逐行 `readAt` 改 `Long` 参数恢复跳过。

## v0.16.0 — 2026-12-08（versionCode 24）

**阅读焦点 / 过程折叠 / 工作区删除 / 文件上级 / 用量口径 / 搜索去重（mobile-r14）**

- **进会话贴底**：切换会话时丢弃上一会话的阅读锚点并在首帧内容落地后回底；旧版会停在上一会话的 index。
  `ReadAnchor` 增加 `sessionChanged` 分支，`pagingAnchor` 随会话清空；连续切 3 个会话真机均为底部。
- **折叠过程不再抖**：锚点从「展示项 key」改为**消息 key**（过程组取组内首条消息，组内含该消息即可恢复），
  尾部回答并入过程组时不再丢锚；用户手动折叠后组头固定「过程 · 已折叠」，不随工具数/运行态改文案。
  真机折叠后连续两次工具调用前后四个 bounds 逐项相同。
- **整个工作区删除**：工作区菜单新增「删除工作区」+ 二次确认（写明会删该工作区全部会话、不删磁盘目录/文件）；
  先补拉全量会话，逐个 `DELETE /v1/sessions/:id?delete=1`，再清 saved/knownCwds/hidden/recent 四个入口。
- **截断提示可关闭**：`已载入 X / 共 Y…` 行右侧新增 ×（`关闭提示`），关闭后本次隐藏；总数/已载入数变化后重新出现。
- **抽屉 ⋮ 只留「文件」**：自动朗读在顶栏、导出在会话长按菜单，不再三处重复；
  文件浏览修 `parent=""` 被当成 `null` 的 bug —— 一级子目录的「上级」现在能真正回到根。
- **每轮用量口径**：去掉 ⚡/◫/⇢，统一为 `缓存命中 98.2% · 本轮上下文 10.0k/200.0k · 速率 100.0 tok/s`
  （命中率 1 位小数；窗口未知只给已用值；与网页字段名/小数位对齐，分母口径按平台）。
- **搜索去重 / 命中折叠 / 回顶**：`canonicalWorkspacePath` 把 `~/x` 与 `/home/<user>/x` 归并；`home` 晚到时重算工作区
  （修 `~/x` 与绝对路径并存的真根因）；搜索命中工作区时只留顶部工作区结果行、不再重复画组头，并自动滚到结果顶部。
- 单测 322/0（新增 DisplayKeyTest/SessionFilesTest/WorkspaceDeleteTest，ReadAnchor/TurnActions/WorkspaceTier 扩充）；
  `check-ui.sh` 36 条全 PASS。

## v0.15.2 — 2026-12-08（versionCode 23）

**服务器地址编辑不再被右边界截断**

- **编辑/添加地址改成「整行宽 + 允许折行」**：以前编辑行把「保存 / 取消」放在输入框同一行，两个按钮吃掉右侧
  约 120dp，单行输入框只剩一半宽；而单行 `TextField` 的横向滚动只跟着光标走（手指横拖是选区，不是滚动），
  所以 `https://xuqianhui.tail7a2807.ts.net` 这类地址的 `host:port` 尾巴永远够不到（真机反馈「网址在右边界无法滚动」）。
  现在输入框独占整行、最多折 3 行，保存/取消（添加）另起一行右对齐。真机 `uiautomator`：编辑框从 `[66,700][723,886]`
  变为 `[66,700][1134,940]`（50 字符地址折 3 行，整串可见，无需滚动）。
- **地址列表行允许两行**：右侧有「编辑 / 删除」两个图标时，单行会把 `host:port` 省略掉。
- `PiTextField` / `PiFieldRow` 增加 `maxLines`（默认 1 = 旧行为），`PiFieldRow` 去掉同行的 `trailing` 槽位。
- `check-ui.sh` 新增第 36 条静态门（地址编辑必须整行宽+折行、不得有同行按钮），负控（stash 旧代码）实测会红。

## v0.15.1 — 2026-12-08（versionCode 22）

**字号档位常驻 / 抽屉底栏贴底 / 运维卡显示真命令**

- **字号调节可见可用**：以前档位 chips 只在关掉「跟随系统」时才渲染，而默认就是跟随 —— 「显示 → 字号」只剩一个
  switch（真机反馈「字号调节无法使用」）。现在 5 个档位（小/标准/大/特大/特大+）常驻，点任一档位即切到 App 内固定字号
  （自动关掉「跟随系统」），开关下方一行说明当前谁在管字号；实测同一页面 `字号` 文字高度 70px → 119px（HUAWEI ELS-AN00）。
- **抽屉底部「服务器设置」行贴底**：v0.15.0 为绕开无障碍边界硬加了 48dp 底边距，在导航条 inset 正常报数的机器上是
  「底栏悬空」且白吃 48dp 列表高度。改为 `bottomNavInset()`：inset 有值就只留 inset（一次），inset 报 0 的手势导航机型
  才退回 48dp 兜底。真机 `uiautomator dump`：footer 行 `[0,2309][1034,2481]`（v0.15.0 为 `[0,0][0,0]` 被裁），
  「已载入 50 / 共 1188 个会话」行上移 159px（48dp）＝ 列表多出 48dp。
- **服务器运维卡**：新增「更新方式」行，显示服务端真会执行的更新命令（`npm i -g …` 或主机自定义的
  `git -C … pull --ff-only`）；「自更新未开启」的提示改用服务端给的 `updateHint`（按部署方式生成），不再由客户端写死 npm 命令。

## v0.15.0 — 2026-12-08（versionCode 21）

**设置页重排 / 原生命令 / 思考态上移**

- **设置页重排**：统一 20dp 页边距与「标签列 / 控件列 / 全宽」行栅格；输入框与主/次按钮同族；长文案换行不再挤压控件；
  可点行一律 ≥48dp；二级页返回键与标题对齐一致（含特大字号与 360dp 窄屏）。
- **原生斜杠命令**：输入框 `/` 补全里出现 pi builtin（标注「内置」），选中填 `/命令 `；发送走服务端
  `POST /v1/sessions/:id/command`，执行后不产生用户气泡。只能在本机终端用的命令直接 toast 服务端 hint，不再当普通消息发出去。
  `/model` 无参会列出「当前模型 + 可用清单」。
- **思考态提示上移**：`思考中…` 从底栏移到顶栏标题下方（10sp 小字，顶栏仍是 52dp 不增高），底栏彻底不再占那一行。
- **过程块折叠提示合并**：4 处「收起/展开」文字与箭头改为紧邻排列（间距 4dp），不再被 `weight(1f)` 推到两端；整行仍是点击目标。
- **`/help` 与抽屉修复**：多行横幅限高（≤屏高 30%）且内容可滚，不再压住顶栏；抽屉底部「服务器设置」行从被裁到 5.4dp
  恢复为 ≥48dp 可点。

## v0.14.3 — 2026-12-07（versionCode 20）

**附件更好用了（多选 / 看得见 / 不再出现两条一样的消息）**
- 选附件支持**一次多选**：图片最多 4 张、文档可同时挑多个；超出配额只跳过那一张并给提示，不会把已合格的整批丢掉
- 发出去的附件不再只剩文字：图片在气泡里显示缩略图，点一下**全屏可缩放查看**；文档显示成可点的 chip，点开就是原来的文件面板（保存到下载 / 用其他应用打开 / 复制路径）
- 修掉「带附件发一条消息，界面上出现两条」：客户端乐观气泡与服务端回显的附件尾注不同（`📎 文件名` vs `[附件] 路径`），原来按整串去重必失败；现在按剥掉尾注的正文去重，就地升级那一条
- 附件信息跟着会话缓存落盘，切走会话 / 重开 App 回来缩略图与 chip 都还在（相册来源拿不到持久授权时会退化成文件名 chip）

**「过程」组里思考与工具行排版一致了**
- 思考行有专属图标、与工具行同一缩进与字号，正文与工具输出同一文字起点（不再比工具输出左移一格）

## v0.14.2 — 2026-12-07（versionCode 19）

**抽屉能搜工作区了**
- 搜索框占位改成「搜索会话 / 工作区…」：输一个词，除了会话标题/预览/目录，还会命中**工作区名与路径**；
  结果顶部单独一组「工作区」，每行显示会话数与最后使用时间，点一下直接进该工作区的会话列表
- 搜索时所有分档自动全部展开（否则搜到的会话会被折叠挡住）；搜不到时才显示「没有匹配的会话或工作区」

**很久没用的工作区不再堆在顶部**
- 抽屉按最后使用时间分三档：**最近**常显；**7 天未使用**、**30 天未使用**各折成一行
  （「N 个工作区 · 7 天未使用」+ 箭头），点一下展开；折叠状态只在本屏有效，退出即恢复默认收起
- 没有任何时间戳的新建工作区一律算「最近」，不会被藏起来

**新建工作区的候选里多了主机上活跃的工作区**
- 服务端新增工作区汇总后，手机从没打开过、但电脑上一直在用的目录也会出现在抽屉与「新建工作区」候选里
- 老服务端（没有这个接口）自动退化为原来的行为，不会报错

## v0.14.1 — 2026-12-07（versionCode 18）

**聊天里的文件可以点了**
- 回答正文和工具输出里出现的文件路径（`/abs/path.ext`、`file:///abs/path.ext`）下面多出一行小 chip：
  点一下打开下载面板，面板里有文件名、大小、**保存到下载**、**用其他应用打开**、**复制路径**
- 下载中显示进度条，随时可以取消；完成弹「已保存到下载：<文件名>」
- Android 10+ 直接存到「下载/pi-hub」，**不申请任何存储权限**；Android 8–9 走系统的「保存到」选择器
- 同名文件自动加 `(1)`，不会悄悄覆盖你已有的那份

**会话文件浏览**
- 抽屉右上角 ⋮ 新增「文件」：先看当前会话的工作目录，也可以切到「上传目录」看聊天里发过的附件
- 面包屑 + 上级 + 目录逐层展开；点文件即同一个下载面板；`.git` 不显示
- 老服务端（< 0.13.1）没有这个接口时会明说「不支持文件浏览」，不会显示成空目录

**大文件不再整块进内存**
- 导出会话 HTML 与所有下载都改成 8 KB 流式写盘（以前是先整个读进内存，大文件会 OOM）
- 服务端支持 Range/断点续传后，同一个文件不必每次从头取

## v0.14.0 — 2026-12-07（versionCode 17）

**每次更新都能看到改了什么**
- 「设置 → 关于与教程」新增 **本版更新内容（v0.14.0）** 折叠列表：来源是本机 `CHANGELOG.md`（随包内置，离线可看），
  不再需要打开网页翻 release notes
- 客户端版本变化后**弹一次**「已更新到 vX，改了什么」（前 3 条）；同一版本只提示一次（`lastSeenVersion`）
- 服务端 `/v1/update` 的更新内容（当前版 / 新版 / Android release notes）在「关于」页直接展示；
  设置首页的「关于与教程」一行右侧就会显示「发现新版本 vX」，不点进二级页也看得到
- 检查失败也会记住时间（不再每次进设置页都重查一次）

**服务器运维（设置 → 服务器运维）**
- 状态卡：服务端版本 / 运行时长 / 监听地址（含「仅本机回环」警告）/ 重启方式（systemd 或 reexec）/ live 会话数
- **重启服务端**：确认框列出会被打断的 live 会话 + 二次确认；重启后自动轮询新进程（重启中 → 已重启完成 / 失败 / 超时）
- **更新服务端**：服务端没开 `PI_HUB_ALLOW_SELF_UPDATE` 时按钮置灰，并直接显示主机上要执行的命令
- 「重载后恢复中断会话」开关默认**关**：重启只提示「上次中断了 N 个会话」，不自动重建、更不重发任何消息；
  打开后按 idle 重建（不跑工具、不产生消息）
- 旧服务端（没有 `/v1/admin` 路由）在这一页显示「升级 hub」提示，不会崩

**智能推荐连接地址（设置 → 连接与地址）**
- 点「智能推荐连接地址」：拉服务端 `/v1/reach` 的**全部**候选（局域网 / Tailscale / USB / Funnel），再用手机**实测**一遍
- 排序 = 手机实测可达（延迟升序）→ 服务端可用 → 不可用（按难度）；默认推荐项**自动填进**「添加地址」输入框
- 每条候选显示：延迟 / 不可用原因（例如「服务端只监听了本机回环」）/ 可以直接复制的修复命令
- 「填入」只改输入框，「加入并切换」才真的切生效地址 —— **从不静默切换**

**设置按六类整理 + 主题**
- 设置首页改成六类：连接与地址 / 设备与配对 / 显示 / 数据与缓存 / 服务器运维 / 关于与教程，各自二级页，
  不再是一条滑很久的长列表
- 新增**主题三档**：跟随系统 / 浅色 / 深色（真正作用于整个 App，不只是跟随系统）
- 字号仍在「显示」里（跟随系统 + 四档），首连页也能调
- 「先在电脑上运行 node bin/pi-hub.mjs serve」这段入门文案只在首连页出现

**界面去重与竞争收敛（审计 P0/P1 共 12 项）**
- 「生效地址」写入收敛到唯一入口：切地址一定同时重建连接 + 重订阅当前会话，不再出现「列表里是新地址、实际还连旧的」
- **手动选地址 = 用户接管**：点某一行就关掉「自动选最快」，不会再被下一次探活悄悄换回去
- 配对成功之后才落生效地址（输错配对码不再改地址）；采纳推荐只加地址、不顺手测速切换
- 地址测速的自动触发从「每次回到前台」改成「进设置页一次」+ 手动按钮
- 端口输入框、字号区各只有一份实现（设置页与首连页共用）
- 打开缓存会话时列表顶部出现「本地缓存（正在后台刷新）」，不再分不清缓存还是最新
- 扩展 `ui_notify` 的 `setStatus` 不再写一个没人读的状态（未实现就明确忽略）

## v0.13.0 — 2026-12-07（versionCode 16）

**会话列表翻页：接服务端 `total`/`truncated` + `before` 游标**
- `Api.sessions` 返回 `SessionPage{items,total,truncated}`；旧服务端没有这两个字段时按页大小兜底（不清零、不误判「还有更多」）
- `refresh` 用 `truncated` 判「已全量」，不再靠 `list.size` 猜；`fetchAllSessions` 用 `before` 游标连续翻页（单页硬顶 1000、最多 20 页）
- 抽屉底部「已载入 X / 共 Y · 点此加载全部」——截断从「看不见」变成可点的一次性补齐

**工作区路径归一化 + 隐藏工作区可恢复**
- 新增 `WorkspacePaths.normalizeCwd`（POSIX 折叠，纯函数 + 单测）；`Api` 三处 `SessionItem.cwd` 统一归一化，
  `orderWorkspaces` 对 saved/known/hidden/active 同口径——修「同一目录因 `/./`、尾斜杠、`~` 写法不同被拆成多个工作区」
- `UiState.hiddenWorkspaces` + `unhideWorkspace`：设置页「已隐藏的工作区」可逐条取消隐藏（以前hide 了就再也找不回来）
- 设置页 `~` 展开后只落盘**绝对路径**，连接按钮同口径校验，不再存进 `~/xxx` 这种服务端展开不了的写法

**真机复验**：设置页恢复入口 / cwd `~` 展开 / 抽屉截断（`DEVICE-VERIFY.md`，X1 标注 400 ms）

## v0.12.0 — 2026-12-07（versionCode 15）

**对标 DeepSeek App：回答末尾快捷操作行 + 顶栏自动朗读**
- 每轮回答落定后在正文下方**自动挂一行六个图标键**（复制 / 转发 / 单次朗读 / 用量统计 / 分叉会话 / 回滚编辑），
  不再必须长按唤出；历史轮次仍走长按菜单（能力集合不变）。落点由纯函数 `turnTails` 算（只有「轮内最后一条
  有正文、且没在流式」的回答才挂），单测 7 条
- 同一行上方给**本轮**「符号 + 数字」用量：`⚡99%` 缓存命中 · `◫10.0k` 本轮上下文长度 · `⇢74 tok/s` 平均生成速度；
  服务端没给就整行不显示（不拿 0 占位）。纯函数 `turnUsageChips`
- 「回滚编辑」= 弹框预填该轮 user 原文 → 从那条 `entryId` 分叉并重发（原分支保留）；没有 entryId 的老会话走原提示通道
- 顶栏新建对话左边加**全局自动朗读开关**（喇叭两态，配色随状态），不用再进抽屉 ⋯ 菜单

**阅读焦点：没贴底时新内容不许拉动阅读位置 / 切会话回到底部**
- 修「AI 多出一个工具阶段时，正读着的段落被离散地顶走一段」：LazyColumn 只记「第几条可见」，
  下方插入条目会让 index 整体后移。新增 `ReadAnchor`（消息 key + 偏移）锚定循环：位置一变（且不是用户自己在滚）
  就把同一条消息放回原偏移；贴底仍走老的跟随逻辑。纯函数 `anchorAction`，单测 8 条
- 切换会话回到底部；离开 App 期间有新回答（消息条数变了）再回来也拍回底部

**过程区层级改版（子代理审计的主选方案）**
- **思考进组**：正文非空但带思考的回答，思考折进「过程」组（组内末位），正文单独成条 ——
  修「`过程 · 思考 + 15 个工具` 紧跟 `思考过程 301 字` 两个同款折叠头、层级看不出父子」
- 组 key 改负数命名空间（同一个回答同时在组里贡献思考、在组外供正文，正负号保证 LazyColumn 不撞 key）；
  新增 `ProcessGroup.turnKey` 供轮次多选/分享
- 层级三层三种长相：组头（浅底 + 圆角，唯一折叠头）/ 组体（无底色 + 2dp 左侧竖线 + 缩进）/
  思考行（组内子行：11sp 标签 + 更淡的字数，>600 字默认折 3 行 + 「全文」）/ 工具卡（更深缩进 + 卡间淡分隔线）
- 手势唯一化：组头=整组、思考标签行=只这段、思考正文=收起整组、底部「收起过程」=收起整组（三处入口全保留）；
  运行中标题统一 `过程 · 运行 bash…` / `过程 · 思考中…`，结束时不再首字符跳变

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
- 真机验收：`plans/mobile-r10/DEVICE-VERIFY.md`（ELS-AN00，含分页 60→92、离线缓存、表格横滑 613px 位移）

## v0.6.0 — 2026-12-06（versionCode 7）

跨端一致性修复（按 `plans/consistency-audit/AUDIT.md` 的 P0/P1）。对应提交：`0a2c47f`。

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
套件根 `gate.sh --lane all` PASS；真机 `<serial>` release 同签名覆盖安装（配对保留）。

## v0.4.0 — 2026-12-05（versionCode 5）

构建链升级：AGP 9.5.3 + Gradle 9.9.3（built-in Kotlin，移除 `kotlin-android` 插件，只留 compose 编译器插件）；
CI action 升到 node24 major（`f04e315` `6af37f1`）。**无用户可见功能变更**——所以上一版安装到 v0.4.0
的升级里看不到新特性是正常的。

## v0.3.1 / v0.3.0 / v0.2.0 / v0.1.0

历史版本，细节见各 tag 的 commit 与 GitHub Release 说明（`gh release view v0.3.1`）。

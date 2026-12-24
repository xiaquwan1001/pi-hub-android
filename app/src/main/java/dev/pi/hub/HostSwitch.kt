package dev.pi.hub

/**
 * 切主机时必须归零的「主机派生」UiState 字段（host-settings-r1 G8 的遗漏项，v0.27.2 修复）。
 *
 * 为什么要有这个文件：这些字段的归零没法用 JVM 单测直接验证 —— [UiState] 与 `ViewModel` 都
 * import Android，单测跑不起来。于是把「必须归零的字段清单」抽成纯数据，配一个源码断言
 * （[missingHostScopedResets]）：真实 `ViewModel.kt` 是阳性样本，删掉一条归零的副本是阴性样本。
 *
 * 事故：`selectHost` 已清了 `currentId`/`messages`/`cwd`，但**漏了抽屉列表本身**（`sessions` 及其
 * 分页/工作区派生字段）。切到一台没配对、连不上或没有会话的主机时，`refreshSessions` 会早退/失败，
 * 上一台的会话行就一直挂在抽屉里 —— 用户实测「依然能看到不同主机的内容」。
 *
 * 判据口径：**只增不删** —— 以后新增任何「从某台主机拉来/派生」的 UiState 列表字段，先加到本清单。
 */
internal val HOST_SCOPED_RESETS: List<String> = listOf(
    // 抽屉会话列表本体（泄漏的直接来源）
    "sessions = emptyList()",
    // 会话的稳定排序键（id/rank 都来自上一台）
    "sessionOrder = SessionOrderState()",
    // 最近活跃（recent）提交式顺序/工作区 rank 也来自上一台的主机数据
    "recentReport = RecentReportState()",
    // 30 s new 徽标（按 id 记，跨主机会挂在同 id 的别的会话上）
    "recentlyAdded = emptyMap()",
    // 分页账：total / 是否已全量（不清会把新主机误判成「已看全」）
    "sessionsTotal = 0",
    "sessionsFull = false",
    // 服务端工作区汇总与合并后的分组表（组头会话数/live 绿点都是上一台的口径）
    "serverWorkspaces = emptyList()",
    // 反向校验的可信证据面（dispatch-r11 H1）：留着上一台的 true，新主机的弱证据就会被按
    // 「上一台 /v1/workspaces 回过 200」去裁剪
    "serverWorkspacesSupported = false",
    "serverCapabilities = emptySet()",
    "serverCapabilitiesKnown = false",
    "workspaces = emptyList()",
    // 上一台在途的列表请求（P2-a：不清则抽屉永远转圈）
    "sessionsLoading = false",
    // peek-mode-r1：只读提示是「上一台那份会话」的结论（切换主机后 session id 不再同一含义）
    "peekNote = \"\"",
    // attach-relay-rewind：当前会话 relay 快照/rewind 可用态也只在单台主机内有意义
    "attachRelayConnected = false",
    "attachRelayOps = emptyList()",
    "attachRewindAvailable = false",
    // ---- user-todo-20261222 R6：按主机持久化状态（从本机 scoped 键重读，不再沿用上一台） ----
    // 快速开始的最近工作目录（用户 2026-12-22 反馈的直接根因：A 的路径出现在 B 的 chip/联想里）
    "recentCwds = scope.recentCwds",
    // 当前工作目录：每台各自记住，切回来不丢也不串
    "activeCwd = scope.activeCwd",
    // 置顶 / 分组 / 折叠（含主机绝对路径或主机内会话 id）
    "pinnedSessions = scope.pinnedSessions",
    "pinnedWorkspaces = scope.pinnedWorkspaces",
    "workspaceGroups = scope.workspaceGroups",
    "collapsedWorkspaces = scope.collapsedWorkspaces",
    // 已读时间戳 / 过程折叠（按会话 id，跨主机会撞到别的会话上）
    "readAt = scope.readAt",
    "processFoldedSessions = scope.processFoldedSessions",
    // 无会话时选的模型（每台主机自己的）
    "pendingModel = scope.pendingModel",
    // ---- user-todo-20261222 R6：主机派生内存态（R6 补进清单，以前每台都漏） ----
    // 主机 home：A 的 /home/x 会把 B 的 `~` 展开猜错
    "home = null",
    // 目录列举结果/在途联想（A 的 entries 会补全出 B 上不存在的子目录）
    "pathListing = PathListing()",
    // 模型表 / thinking 档（B 拉空/失败时不能留 A 的）
    "models = emptyList()",
    "thinkingLevel = \"medium\"",
    // slash 命令表（5 min 缓存由 rebuildForHost 的 commandsAt=0 一并作废）
    "commands = emptyList()",
    // 插件三段信息（主机已安装 / hub 已加载 / 接入点）
    "plugins = null",
    "pluginsError = null",
    // 插件管理（搜索 / 安装 / 删除）同样归属某台主机：切走不能把 A 的列表与提示留在 B 上
    "pluginsHostId = null",
    "pluginsLoading = false",
    "pluginSearchResults = emptyList()",
    "pluginSearchLoading = false",
    "pluginSearchError = null",
    "pluginActionBusy = false",
    "pluginActionNotice = null",
    "pluginActionError = null",
    // 「智能推荐连接地址」与本机首运引导（都来自某台主机的 /v1/reach）
    "reachSuggestions = null",
    "reachLoading = false",
    "reachError = null",
    "reachNextStep = null",
    "reachListen = null",
    "addressPrefill = \"\"",
    "firstRunReach = null",
    // 服务端运维状态（adminForHost 归属某台；切走不能把 A 的进度画在 B 上）
    "adminStatus = null",
    "adminError = null",
    "adminLoading = false",
    "adminProgress = null",
    "adminNotice = null",
    "adminForHost = null",
    // 模型与网关配置（client-pi-config-r1；归属某台主机，切换后旧主机的摘要/错误/提示不能留在新主机上）
    "piConfigHostId = null",
    "piConfig = null",
    "piConfigLoading = false",
    "piConfigSaving = false",
    "piConfigError = null",
    "piConfigForbidden = false",
    "piConfigNotice = null",
    "piConfigNoticeError = false",
    "piConfigSavedTick = 0",
    // 只读历史 / 回退点位 / 会话刻度（会话 id 只在单台主机内有意义）
    "sessionEntries = null",
    "editDraft = null",
    "rewindEditDraft = null",
    "rewindPicker = null",
    "rewindConfirm = null",
    "marks = emptyList()",
    "marksTruncated = false",
    // 导出/分享产物（上一台会话的）
    "sharePreview = null",
    "sharePreviewPath = null",
    "shareFile = null",
    "exporting = false",
    // 文件浏览/下载面板（列举的是上一台主机的目录）
    "downloadJob = null",
    "showFileBrowser = false",
    "fileList = null",
    "fileListLoading = false",
    "fileListError = null",
    "fileBrowserRoot = null",
    "fileSheet = null",
)

/**
 * 主机列表 / 详情徽标的派生表（hostId → pairedAt）：每台按自己的 hostId 读一次 `pairedAt.<id>`
 * （缺 / 0 = 未配对）。纯函数，单测见 `HostPairedBadgeTest`。
 */
internal fun hostPairedAtMap(
    hosts: List<HostProfile>,
    pairedAtOf: (String) -> Long,
): Map<String, Long> = hosts.associate { it.id to pairedAtOf(it.id) }

/** `fun selectHost(` 的函数体（切到下一个 4 空格缩进的顶层成员为止）；找不到返回 null。 */
internal fun selectHostBody(source: String): String? {
    val start = source.indexOf("fun selectHost(")
    if (start < 0) return null
    val end = source.indexOf("\n    fun ", start + 1)
    return if (end > start) source.substring(start, end) else source.substring(start)
}

/** 清单里哪些归零**没出现**在 `selectHost` 里（空 = 全在；找不到函数 = 整张清单都算缺）。 */
internal fun missingHostScopedResets(
    source: String,
    required: List<String> = HOST_SCOPED_RESETS,
): List<String> {
    val body = selectHostBody(source) ?: return required
    return required.filterNot { body.contains(it) }
}

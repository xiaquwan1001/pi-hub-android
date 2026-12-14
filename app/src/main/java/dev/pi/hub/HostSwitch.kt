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
    "workspaces = emptyList()",
    // 上一台在途的列表请求（P2-a：不清则抽屉永远转圈）
    "sessionsLoading = false",
    // peek-mode-r1：只读提示是「上一台那份会话」的结论（切换主机后 session id 不再同一含义）
    "peekNote = \"\"",
)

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

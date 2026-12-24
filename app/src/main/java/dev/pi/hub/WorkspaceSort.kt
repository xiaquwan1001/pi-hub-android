package dev.pi.hub

/**
 * 工作区（抽屉分组）排序三档（PLAN ui-r18 §1，纯 Kotlin：不引用 Android / Compose，离线单测
 * `WorkspaceSortTest`）。
 *
 * 用户 2026-12-12 口径：「工作区开头这一栏给它加一个排序的按钮图标，用于按最近活跃时间排序、
 * 按客户端最近交互排序以及按工作区体积排序的切换」。判据与网页 `web/model.js` 的
 * `WORKSPACE_SORT_MODES` / `sortWorkspaceGroups` **逐字同口径**（跨端规范 X7）。
 *
 * 排序只作用于**组与组之间**；组内会话顺序仍由 [SessionOrderState]（提交式稳定顺序）决定。
 */

/** 排序模式。[id] 是持久化键（prefs / localStorage），[label] 是按钮与菜单文案的唯一来源。 */
enum class WorkspaceSortMode(val id: String) {
    /** 最近活跃：组 `lastUsedMs` 降序（服务端 `lastUsedAt` / 组内最新会话）。 */
    RECENT("recent"),

    /** 客户端交互：本机交互顺序（`activeCwd` → 最近点开/发消息的 cwd），ui-r16 R4 起的默认。 */
    INTERACTION("interaction"),

    /** 工作区体积：组会话数降序（服务端 `sessions`，拿不到用本地行数）。 */
    SIZE("size"),
    ;

    /** 显示文案（i18n）：按 [id] 查 `workspace.sort.<id>` 键，切语言即变。 */
    val label: String get() = Strings.t("workspace.sort.$id")
}

/** 循环顺序（按钮点一下走一格，PLAN §1 固定）。 */
val WORKSPACE_SORT_CYCLE: List<WorkspaceSortMode> =
    listOf(WorkspaceSortMode.RECENT, WorkspaceSortMode.INTERACTION, WorkspaceSortMode.SIZE)

/** 默认模式 = 客户端交互（保持 ui-r16 R4 的「组序不自己跳」；另两档由用户显式切）。 */
const val DEFAULT_WORKSPACE_SORT = "interaction"

/** prefs 坏值 / 缺失 / 老版本没有这个键 ⇒ 回落默认（绝不抛异常）。 */
fun workspaceSortModeOf(raw: String?): WorkspaceSortMode {
    val id = raw?.trim()?.lowercase()
    return WORKSPACE_SORT_CYCLE.firstOrNull { it.id == id } ?: WorkspaceSortMode.INTERACTION
}

/** 下一档（循环）。 */
fun nextWorkspaceSortMode(mode: WorkspaceSortMode): WorkspaceSortMode {
    val index = WORKSPACE_SORT_CYCLE.indexOf(mode)
    return WORKSPACE_SORT_CYCLE[(index + 1) % WORKSPACE_SORT_CYCLE.size]
}

/** 排序按钮的无障碍文案（单一来源；UI 与 check-ui 都认这一句）。 */
fun workspaceSortLabel(mode: WorkspaceSortMode): String = Strings.t("workspace.sort.label", "mode" to mode.label)

/**
 * 排序所需的最小工作区视图：不引用 `Workspace`/`SessionItem`，单测因此不碰 Android 类型。
 *
 * - [sessionCount]：组会话数（服务端 `sessions`；拿不到给本地行数，绝不给 `sessions + live` 求和）；
 * - [interactionIndex]：在「客户端交互顺序」里的位置（null = 没交互过，排在有交互的组之后）；
 * - [previousIndex]：在上一版组序里的位置（Int.MAX_VALUE = 上一版没有它，新组不插队）。
 */
data class WorkspaceSortInput(
    val path: String,
    val lastUsedMs: Long = 0L,
    val sessionCount: Int = 0,
    val interactionIndex: Int? = null,
    val previousIndex: Int = Int.MAX_VALUE,
)

/**
 * 按模式排组序（PLAN ui-r18 §1，确定性：任何比较都补 `path` 升序兜底）。
 *
 * - 「未分类」组（[path] 为空串）**固定最后**，不参与三档比较；
 * - `RECENT`：`lastUsedMs` 降序 → 上一版相对位置 → path；
 * - `INTERACTION`：`interactionIndex` 升序（null 最后）→ 上一版相对位置 → path；
 * - `SIZE`：`sessionCount` 降序 → `lastUsedMs` 降序 → 上一版相对位置 → path
 *   （B-2 补充：平手补 `previousIndex` 兑底，与 web `compareWorkspaceGroupsBy` 同行）。
 *
 * 固定（pinned）工作区不在这里处理：调用方 `pinnedFirst` 先把它按 pins 顺序提到最前。
 */
fun orderWorkspacePaths(
    mode: WorkspaceSortMode,
    items: List<WorkspaceSortInput>,
): List<String> {
    if (items.isEmpty()) return emptyList()
    val unclassified = items.any { it.path == UNCLASSIFIED_WORKSPACE }
    val rest = items.filter { it.path != UNCLASSIFIED_WORKSPACE }
    if (mode == WorkspaceSortMode.INTERACTION) {
        // 交互档复用既有 orderWorkspaceGroups（交互顺序 → 上一版相对位置 → 字典序），不新造第三套。
        val prev = rest.sortedWith(compareBy<WorkspaceSortInput> { it.previousIndex }.thenBy { it.path }).map { it.path }
        val interaction = rest.filter { it.interactionIndex != null }
            .sortedWith(compareBy<WorkspaceSortInput> { it.interactionIndex }.thenBy { it.path })
            .map { it.path }
        return orderWorkspaceGroups(prev, interaction, items.map { it.path })
    }
    val comparator: Comparator<WorkspaceSortInput> = when (mode) {
        WorkspaceSortMode.RECENT ->
            compareByDescending<WorkspaceSortInput> { it.lastUsedMs }
                .thenBy { it.previousIndex }
                .thenBy { it.path }

        WorkspaceSortMode.SIZE ->
            compareByDescending<WorkspaceSortInput> { it.sessionCount }
                .thenByDescending { it.lastUsedMs }
                .thenBy { it.previousIndex }
                .thenBy { it.path }

        // INTERACTION 已在上方提前返回（这里只为穷尽 when）。
        WorkspaceSortMode.INTERACTION -> compareBy { it.path }
    }
    val out = ArrayList<String>(items.size)
    rest.sortedWith(comparator).forEach { out += it.path }
    if (unclassified) out += UNCLASSIFIED_WORKSPACE
    return out
}

/**
 * 升级后首次加载 / 没有持久交互历史时的初始组序（与网页 `workspaces.js#initialWorkspaceOrder` 同口径）：
 * 组会话数降序 → 最近使用（`lastUsedMs`）降序 → path 升序；未分类固定最后。
 * 复用 SIZE 档比较器并忽略上一版位置（`previousIndex`），避免退化成 path 字典序把零星测试会话/低频工作区
 * （如 `~/.pi/.../pi-2860-*`）顶到高频真实工作区之前。
 */
fun initialWorkspaceOrder(items: List<WorkspaceSortInput>): List<String> =
    orderWorkspacePaths(WorkspaceSortMode.SIZE, items.map { it.copy(previousIndex = Int.MAX_VALUE) })

/**
 * INTERACTION 档的「上一版相对位置」补全：上一版组序里没有的组（升级后无历史 / 新组）按 [initialOrder]
 * 接在后面，已有组的相对位置不变。避免升级/首载时缺项退化成 path 字典序。
 */
fun seedInteractionPrevOrder(prevGroupOrder: List<String>, initialOrder: List<String>): List<String> {
    val out = LinkedHashSet<String>()
    prevGroupOrder.forEach { if (it.isNotBlank()) out += it }
    initialOrder.forEach { if (it.isNotBlank()) out += it }
    return out.toList()
}

/**
 * 本地工作区合并（dual-client-align-r2 B-17 / R2-07；U9=web 补，android 抽同参纯函数对照，仅单测）。
 *
 * 与网页 `pi-hub-web/workspaces.js#mergeWorkspaces` 同值（跨端夹具 `workspace-merge-*`）：
 * 服务端工作区在前、本地新增在后；**按 path 去重**（本地已存在的 path 不重复出行、也**不**覆盖服务端会话数）；
 * active cwd 空则落到首行 path。
 */
internal data class WorkspaceMergeInput(val path: String, val sessions: Int = 0)

/** 合并后的一行：[sessions] 只信服务端（本地行的会话数一律 0，不编数字）。 */
internal data class MergedWorkspaceRow(val path: String, val name: String, val sessions: Int)

/** 合并结果：[rows] 是去重后的工作区行，[activeCwd] 是落的活跃 cwd。 */
internal data class WorkspaceMerge(val rows: List<MergedWorkspaceRow>, val activeCwd: String)

internal fun mergeWorkspaces(
    server: List<WorkspaceMergeInput>,
    local: List<String>,
    activeCwd: String = "",
): WorkspaceMerge {
    val rows = ArrayList<MergedWorkspaceRow>()
    val seen = HashSet<String>()
    for (row in server) {
        val path = row.path.trim()
        if (path.isEmpty() || !seen.add(path)) continue
        rows += MergedWorkspaceRow(path, workspaceNameOf(path), row.sessions)
    }
    for (raw in local) {
        val path = raw.trim()
        if (path.isEmpty() || !seen.add(path)) continue
        rows += MergedWorkspaceRow(path, workspaceNameOf(path), 0)
    }
    val active = activeCwd.trim().ifEmpty { rows.firstOrNull()?.path.orEmpty() }
    return WorkspaceMerge(rows = rows, activeCwd = active)
}

/** 工作区显示名 = 路径末段（尾斜杠先去掉；`/` 这种只剩空串时回退原 path）。 */
private fun workspaceNameOf(path: String): String =
    path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

/**
 * 抽屉工作区标题行三个图标键（排序/一键已读/刷新）的短暂悬浮气泡时长：
 * 对齐 web `pi-hub-web/sessions.js#cycleWorkspaceSortMode` 的 `toast(workspaceSortLabel(next), 1500)`。
 * 只控制本地气泡显隐，不是服务端提示通道（不走 `uiNotice` 常驻横幅）。
 */
const val DRAWER_HINT_MS = 1500L

/** 刷新键点击瞬间的「正在刷新…」气泡文案（loading spinner 与禁用照旧保留）。 */
fun drawerRefreshStartHint(): String = Strings.t("drawer.refresh.doing")

/** 刷新 loading 落回后的结果气泡：只在成功时给「已刷新」；失败返回 null，留给既有错误横幅，不冒充成功。 */
fun drawerRefreshDoneHint(serverOk: Boolean): String? =
    if (serverOk) Strings.t("drawer.refresh.done") else null

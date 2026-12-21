package dev.pi.hub

/**
 * 抽屉搜索状态机（dual-client-align-r2 B-18 / R2-08；R-1 冻结：**收起保词**）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `DrawerSearchTest`；与网页
 * `pi-hub-web/model-search.js#drawerSearchState` 同值（跨端夹具 `drawer-search-*`）。
 * 展开/收起/清空的接线在渲染层（Ui.kt 抽屉工具栏）；清空只走清空键或输入置空。
 */

/**
 * 抽屉搜索状态：[open] = 搜索框展开，[query] = 当前检索词，[clearVisible] = 「一键清空」键是否显示。
 */
internal data class DrawerSearchState(val open: Boolean, val query: String, val clearVisible: Boolean)

/**
 * 抽屉搜索状态推进。
 *
 * - **收起不清词**（R-1）：`open = false` 时 [DrawerSearchState.query] 原样保留，用户再展开不用重打；
 * - [DrawerSearchState.clearVisible] 只看 `query` 是否非空（空串隐藏；与 Ui.kt 的 `searchQuery.isNotEmpty()` 同口径）。
 */
internal fun drawerSearchState(open: Boolean, query: String? = ""): DrawerSearchState {
    val q = query ?: ""
    return DrawerSearchState(open = open, query = q, clearVisible = q.isNotEmpty())
}

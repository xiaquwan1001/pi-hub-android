package dev.pi.hub

/**
 * 首次运行引导判定（dual-client-align-r2 B-23 / R2-25；R-6：android 补首运引导）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `FirstRunTest`；与网页
 * `pi-hub-web/model-firstrun.js#firstRunGuide` 同值（跨端夹具 `first-run-guide-*`）。
 * 数据源复用 `/v1/reach` 的 `firstRun`（无新协议字段）；「已关闭」由调用方（prefs）传进来。
 */

/**
 * 首运引导结论：[show] = 这次要不要弹；[lineCount] = 引导行数（不弹即 0）；
 * [tutorial] = 是否给「看教程」入口（不弹即 false）。
 */
internal data class FirstRunGuide(val show: Boolean, val lineCount: Int, val tutorial: Boolean)

/** 引导行数（地址 / 手机访问 / 远端访问三条）。 */
internal const val FIRST_RUN_GUIDE_LINES = 3

/**
 * 首运引导：`reach.firstRun = true` 且未被关闭（[dismissed] = false）才显示；
 * 否则 `{show=false, lineCount=0, tutorial=false}`（关闭后不再弹）。
 */
internal fun firstRunGuide(reach: ReachInfo?, dismissed: Boolean = false): FirstRunGuide {
    val show = reach?.firstRun == true && !dismissed
    return FirstRunGuide(
        show = show,
        lineCount = if (show) FIRST_RUN_GUIDE_LINES else 0,
        tutorial = show,
    )
}

package dev.pi.hub

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 系统栏 inset 的唯一适配出口（client-audit 20261224 03-platform-adapt L-A6/L-A7/A11）。
 *
 * 之前 inset 策略散在渲染层：`Scaffold(contentWindowInsets = WindowInsets(0,0,0,0))` 关掉默认合同，
 * 各屏各自 `statusBarsPadding()/navigationBarsPadding()`，另有一个 `bottomNavInset()` 兜底写在 Ui.kt。
 * 现在平台 API（`WindowInsets.navigationBars`）与逐屏修饰符都收进本文件，渲染层只调语义化 helper：
 * - 顶栏只让状态栏：[statusBarInset]
 * - 输入栏/底栏只让导航条：[navigationBarInset]
 * - 整屏页面让两条系统栏：[systemBarInsets]
 * - 抽屉底栏贴底（带 inset 报 0 兜底）：[bottomNavInset]
 */

/** 顶部状态栏安全区（顶栏/浮层标题行）。 */
@Composable
internal fun Modifier.statusBarInset(): Modifier = statusBarsPadding()

/** 底部导航条安全区（输入栏/分享卡底部弹层）。 */
@Composable
internal fun Modifier.navigationBarInset(): Modifier = navigationBarsPadding()

/** 整屏页面同时让开状态栏与导航条（首连页/关于页/设置二级页/教程/工作区二级页）。 */
@Composable
internal fun Modifier.systemBarInsets(): Modifier = statusBarsPadding().navigationBarsPadding()

/**
 * 底部安全区：优先用系统给的导航条 inset（一次，不多叠）；inset 报 0 时退回 [fallback]。
 *
 * 两个方向都踩过坑（check-ui #35 锁住本兜底）：
 *   · 只 `navigationBarsPadding()`：HUAWEI ELS-AN00（EMUI 手势导航）把窗口铺到屏幕最底、
 *     nav/system/systemGestures/tappable 三项 inset **实测全 0**，最后一行就压在手势条下面；
 *   · 再叠死 48dp：inset 正常报数的机器（Android 15）上底栏悬空 48dp，列表还白少 48dp 高度。
 * 所以这里读一次系统导航条高度决定是否启用兜底，调用方（抽屉 Column）只写 `bottomNavInset()`。
 */
@Composable
internal fun Modifier.bottomNavInset(fallback: Dp = 48.dp): Modifier {
    val navPx = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    return this.navigationBarsPadding().padding(bottom = if (navPx > 0) 0.dp else fallback)
}

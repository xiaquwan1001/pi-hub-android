package dev.pi.hub

/**
 * 上下文菜单落点的纯几何（`B-7` / D10），口径与 web `model-view.js#menuPlacement` 同源：
 * 从触点长出、下方放不下就上翻、左右/上下越界就夹在窗口内（永不溢出）。
 *
 * 纯函数、无 Android 依赖（单测 `MenuPlacementTest`）；`Ui.kt#TouchMenuPositionProvider` 只做
 * Compose 类型（IntOffset/IntSize）到数值的转换，不在渲染层再写一份几何。
 */

/** 菜单左上角的窗口坐标（px）。 */
internal data class MenuPlacement(val x: Int, val y: Int)

/**
 * 把菜单左上角钉在触点 `pointX/pointY` 上（已是窗口绝对坐标，不看 anchorBounds）：
 * 下方放不下就翻到触点上方；左/上越界贴边、右/下越界夹回；菜单比窗口还大时贴左上角。
 */
internal fun touchMenuPlacement(
    pointX: Int,
    pointY: Int,
    windowWidth: Int,
    windowHeight: Int,
    menuWidth: Int,
    menuHeight: Int,
): MenuPlacement {
    val x = pointX.coerceIn(0, (windowWidth - menuWidth).coerceAtLeast(0))
    val y = if (pointY + menuHeight > windowHeight) pointY - menuHeight else pointY
    return MenuPlacement(x, y.coerceIn(0, (windowHeight - menuHeight).coerceAtLeast(0)))
}

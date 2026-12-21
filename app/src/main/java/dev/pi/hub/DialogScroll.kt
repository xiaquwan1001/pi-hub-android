package dev.pi.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 长内容弹层正文的可滚动容器（user-todo-20261221-r3 需求 5；口径见 docs/UI-CONVENTIONS.md §6）。
 *
 * 背景：Material3 [androidx.compose.material3.AlertDialog] 的 `text` 槽位外层已经带
 * `weight(1f, fill = false)`（按钮区固定、不会被正文顶出），但槽位里的 `Column` 默认不滚动：
 * 行数一多就超出对话框高度被裁剪，用户既看不到底部行也滑不动（用量统计/更新日志都踩过）。
 *
 * 本容器把「填满宽 + 高度封顶 + 纵向滚动 + 固定行距」收成唯一入口：
 * - 标题由 AlertDialog 的 `title` 槽位固定，不在滚动区里；
 * - 正文在这里滚，`heightIn(max = ...)` 再兜一道上限（AlertDialog 的 weight 约束之外保证大屏不拉长）；
 * - 禁止用 `fillMaxHeight()`（会把按钮区挤出屏幕）。
 */
internal const val DIALOG_BODY_MAX_HEIGHT_DP = 460
internal const val DIALOG_BODY_MIN_HEIGHT_DP = 160
internal const val DIALOG_BODY_HEIGHT_PERCENT = 60

/** 正文最大高度（dp）= 屏高 60%，夹在 [160, 460]：小屏/分屏不溢出，大屏不无限拉长。 */
internal fun dialogBodyMaxHeightDp(screenHeightDp: Int): Int {
    val scaled = screenHeightDp * DIALOG_BODY_HEIGHT_PERCENT / 100
    return scaled.coerceIn(DIALOG_BODY_MIN_HEIGHT_DP, DIALOG_BODY_MAX_HEIGHT_DP)
}

/**
 * 可滚动弹层正文。[maxHeight] 为空时按 [dialogBodyMaxHeightDp] 随屏高收敛；
 * 需要与既有固定上限（如更新日志 420dp）对齐时显式传入。
 */
@Composable
internal fun ScrollableDialogBody(
    modifier: Modifier = Modifier,
    maxHeight: Dp? = null,
    spacing: Dp = 7.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cap = maxHeight ?: dialogBodyMaxHeightDp(LocalConfiguration.current.screenHeightDp).dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = cap)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

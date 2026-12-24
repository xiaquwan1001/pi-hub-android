package dev.pi.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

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

/**
 * 手写 `Dialog + Surface` 列表/内容弹层的唯一外壳（client-audit 20261224 02-framework-reuse R5 / A3）：
 * 标题行（标题 + 可选副标题 + 右上关闭键）+ 高度封顶（默认 560dp）+ 可滚动 body 槽（`ColumnScope`）。
 *
 * 为什么保留手写 Dialog 而不换 M3 `ModalBottomSheet`：check-ui #15 锁全仓 `ModalBottomSheet(` ≤ 1
 * （排队面板独占）；`AlertDialog` 的 text 槽又不适合带 `LazyColumn(weight(1f, fill = false))` 的列表，
 * 所以先把同构的列表弹层（`SessionEntriesDialog` / `RewindPickerDialog`）收成这一份壳。
 * 短正文内容仍可用 [ScrollableDialogBody] 放进 [content]。
 */
@Composable
internal fun PiDialog(
    onDismissRequest: () -> Unit,
    title: String,
    subtitle: String? = null,
    /** 弹层级无障碍描述（如 rewind 点位选择器）；null = 不加。 */
    contentDescription: String? = null,
    maxHeight: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalPiColors.current
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .then(
                    if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription }
                    else Modifier,
                ),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.onBackground,
                        )
                        if (subtitle != null) {
                            Text(subtitle, fontSize = 11.sp, color = c.secondary)
                        }
                    }
                    TextButton(onClick = onDismissRequest) { Text(t("common.close"), color = c.primary) }
                }
                content()
            }
        }
    }
}

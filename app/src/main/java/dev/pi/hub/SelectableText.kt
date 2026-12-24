package dev.pi.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.clickable

/**
 * 文本选择（对齐 DeepSeek 手机端）：不再弹「选择文本」独立对话框；消息气泡在会话内进入选择态，
 * 由 Compose [SelectionContainer] 提供系统原生选择手柄/拖动选区，自定义 [TextToolbar] 给
 * 「复制 / 全选 / 分享」浮条。分享把选中文本交给 [ShareCardDialog] 生成排版好的摘录图片。
 *
 * 纯函数 [selectionSlice] 把 selectionStart/End 归一成「选中段，空选区则全文」，单测 `SelectableTextTest`。
 */
internal fun selectionSlice(text: String, start: Int, end: Int): String {
    val len = text.length
    val s = start.coerceIn(0, len)
    val e = end.coerceIn(0, len)
    val lo = minOf(s, e)
    val hi = maxOf(s, e)
    return if (hi > lo) text.substring(lo, hi) else text
}

/** 正文区高度上限（保留给旧单测/兼容参考；内联选择不再用弹窗封顶）。 */
internal fun selectableBodyMaxHeightPx(windowHeightPx: Int, preferredHeightPx: Int): Int =
    minOf(preferredHeightPx, (windowHeightPx * 0.5f).toInt()).coerceAtLeast(1)

private class InlineTextToolbarState(
    val rect: Rect,
    val onCopyRequested: (() -> Unit)?,
    val onSelectAllRequested: (() -> Unit)?,
)

/**
 * 内联选择浮条：接管 Compose [SelectionContainer] 弹出的系统 TextToolbar，改成 DeepSeek 同款
 * 「复制 / 全选 / 分享」。分享需取选中文本：复用 SelectionContainer 的复制回调把选区写进系统剪贴板，
 * 再读取用于生成分享卡片（仅在用户点「分享」时发生，不改选区/不丢内容）。
 */
private class InlineTextToolbar(
    private val context: Context,
    private val clipboard: ClipboardManager?,
) : TextToolbar {
    var onShare: (String) -> Unit = {}
    private var currentStatus = TextToolbarStatus.Hidden
    private var menu by mutableStateOf<InlineTextToolbarState?>(null)

    override val status: TextToolbarStatus get() = currentStatus

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        menu = InlineTextToolbarState(rect, onCopyRequested, onSelectAllRequested)
        currentStatus = TextToolbarStatus.Shown
    }

    override fun hide() {
        menu = null
        currentStatus = TextToolbarStatus.Hidden
    }

    private fun selectedTextViaCopy(state: InlineTextToolbarState): String {
        val cb = clipboard ?: return ""
        val before = runCatching { cb.primaryClip }.getOrNull()
        val copy = state.onCopyRequested ?: return ""
        copy()
        val after = runCatching { cb.primaryClip }.getOrNull() ?: return ""
        // 写入失败/被限流时剪贴板仍是旧对象：绝不把用户旧剪贴板内容当摘录分享（隐私面）。
        if (after === before) return ""
        val text = runCatching {
            after.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        // 分享不该覆盖用户原剪贴板：读完选中文本后恢复旧内容（原来为空则保留本次选区）。
        if (before != null && before !== after) runCatching { cb.setPrimaryClip(before) }
        return text
    }

    private fun copyPlain(text: String) {
        clipboard?.setPrimaryClip(ClipData.newPlainText("pi", text))
    }

    @Composable
    fun Host() {
        val current = menu ?: return
        val provider = remember(current.rect) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset {
                    val centerX = ((current.rect.left + current.rect.right) / 2f - popupContentSize.width / 2f).toInt()
                    val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                    val above = current.rect.top.toInt() - popupContentSize.height - 16
                    val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
                    val y = if (above >= 0) above else (current.rect.bottom.toInt() + 16).coerceAtMost(maxY)
                    return IntOffset(centerX.coerceIn(0, maxX), y)
                }
            }
        }
        Popup(
            popupPositionProvider = provider,
            onDismissRequest = { hide() },
            properties = PopupProperties(focusable = false),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                // A-2：浮条跟主题 token（淡色主题不再是深色块）；原先硬编码 0xFF2B2C33
                color = LocalPiColors.current.surfaceVariant,
                shadowElevation = 6.dp,
            ) {
                Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                    ToolbarAction(Strings.t("shareCard.copy")) {
                        current.onCopyRequested?.invoke()
                        hide()
                    }
                    ToolbarAction(Strings.t("shareCard.selectAll")) {
                        current.onSelectAllRequested?.invoke()
                    }
                    ToolbarAction(Strings.t("shareCard.share")) {
                        val text = selectedTextViaCopy(current)
                        hide()
                        if (text.isNotBlank()) {
                            onShare(text)
                        } else {
                            Toast.makeText(context, Strings.t("message.selectText.copyEmpty"), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ToolbarAction(label: String, onClick: () -> Unit) {
        Text(
            label,
            color = LocalPiColors.current.onBackground,
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            fontSize = 14.sp,
        )
    }
}

/** 为内联选择态提供自定义「复制 / 全选 / 分享」TextToolbar，并包裹 [SelectionContainer]。 */
@Composable
internal fun InlineSelectableText(onShare: (String) -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val toolbar = remember(context) { InlineTextToolbar(context, clipboard) }
    SideEffect { toolbar.onShare = onShare }
    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        SelectionContainer { content() }
        toolbar.Host()
    }
}

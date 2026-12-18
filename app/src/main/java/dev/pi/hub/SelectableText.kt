package dev.pi.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog

/**
 * 文本选择：优先用系统原生的可选 [TextView]（系统选择手柄 + ActionMode + 复制/全选/搜索/翻译等
 * PROCESS_TEXT 意图），再补「分享选中 / 系统处理」两个入口接系统意图；主会话菜单点「选择文本」打开。
 *
 * 纯函数 [selectionSlice] 把selectionStart/End 归一成「选中段，空选区则全文」，单测 `SelectableTextTest`。
 */
internal fun selectionSlice(text: String, start: Int, end: Int): String {
    val len = text.length
    val s = start.coerceIn(0, len)
    val e = end.coerceIn(0, len)
    val lo = minOf(s, e)
    val hi = maxOf(s, e)
    return if (hi > lo) text.substring(lo, hi) else text
}

private const val MENU_ID_SHARE = 0x5101
private const val MENU_ID_PROCESS = 0x5102

private fun selectedText(tv: TextView): String = selectionSlice(tv.text?.toString().orEmpty(), tv.selectionStart, tv.selectionEnd)

private fun copySelected(context: Context, tv: TextView) {
    val value = selectedText(tv)
    if (value.isEmpty()) {
        Toast.makeText(context, Strings.t("message.selectText.copyEmpty"), Toast.LENGTH_SHORT).show()
        return
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("pi", value))
    Toast.makeText(context, Strings.t("common.copied"), Toast.LENGTH_SHORT).show()
}

private fun shareSelected(context: Context, tv: TextView) {
    val value = selectedText(tv)
    if (value.isEmpty()) return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, value)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, Strings.t("message.shareSelection"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, Strings.t("message.selectText.noHandler"), Toast.LENGTH_SHORT).show()
    }
}

private fun processIntent(text: String): Intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_PROCESS_TEXT, text)
    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
}

private fun hasProcessTextHandler(context: Context): Boolean =
    runCatching {
        context.packageManager.queryIntentActivities(processIntent(""), 0).isNotEmpty()
    }.getOrDefault(false)

private fun processSelected(context: Context, tv: TextView) {
    val value = selectedText(tv)
    if (value.isEmpty()) return
    if (!hasProcessTextHandler(context)) {
        Toast.makeText(context, Strings.t("message.selectText.noHandler"), Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(processIntent(value), Strings.t("message.processSelection"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, Strings.t("message.selectText.noHandler"), Toast.LENGTH_SHORT).show()
    }
}

private fun selectionActionModeCallback(context: Context, tv: TextView): ActionMode.Callback =
    object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.add(Menu.NONE, MENU_ID_SHARE, Menu.NONE, Strings.t("message.shareSelection"))
            if (hasProcessTextHandler(context)) {
                menu.add(Menu.NONE, MENU_ID_PROCESS, Menu.NONE, Strings.t("message.processSelection"))
            }
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean = when (item.itemId) {
            MENU_ID_SHARE -> {
                shareSelected(context, tv)
                mode.finish()
                true
            }
            MENU_ID_PROCESS -> {
                processSelected(context, tv)
                mode.finish()
                true
            }
            else -> false
        }

        override fun onDestroyActionMode(mode: ActionMode) {}
    }

private fun createSelectableScrollView(context: Context, text: String, textColor: Int): Pair<ScrollView, TextView> {
    val tv = TextView(context).apply {
        setText(SpannableString(text), TextView.BufferType.SPANNABLE)
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.DEFAULT
        setLineSpacing(0f, 1.25f)
        setPadding(0, 0, 0, 0)
        background = null
        setTextIsSelectable(true)
        setFocusable(true)
        setFocusableInTouchMode(true)
        setCustomSelectionActionModeCallback(selectionActionModeCallback(context, this))
    }
    val scroll = ScrollView(context).apply {
        isFillViewport = false
        addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    return scroll to tv
}

@Composable
internal fun SelectableTextDialog(text: String, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    val textColor = c.onBackground.toArgb()
    val tvRef = remember(text) { arrayOfNulls<TextView>(1) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Strings.t("message.selectText"), fontSize = 16.sp, color = c.onBackground)
                AndroidView(
                    factory = { ctx ->
                        val (scroll, tv) = createSelectableScrollView(ctx, text, textColor)
                        tvRef[0] = tv
                        scroll
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                )
                Text(
                    Strings.t("message.selectText.hint"),
                    fontSize = 11.sp,
                    color = c.secondary,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val tv = tvRef[0]
                        val sp = tv?.text as? Spannable
                        if (sp != null) Selection.setSelection(sp, 0, sp.length)
                    }) {
                        Text(Strings.t("common.selectAll"), fontSize = 13.sp)
                    }
                    TextButton(onClick = { tvRef[0]?.let { copySelected(context, it) } }) {
                        Text(Strings.t("message.copySelection"), fontSize = 13.sp)
                    }
                    TextButton(onClick = { tvRef[0]?.let { shareSelected(context, it) } }) {
                        Text(Strings.t("message.shareSelection"), fontSize = 13.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { tvRef[0]?.let { processSelected(context, it) } }) {
                        Text(Strings.t("message.processSelection"), fontSize = 13.sp)
                    }
                    TextButton(onClick = onDismiss) {
                        Text(Strings.t("common.close"), fontSize = 13.sp, color = c.secondary)
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

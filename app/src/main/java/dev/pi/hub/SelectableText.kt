package dev.pi.hub

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

/**
 * 文本选择：优先用系统原生的可选 [TextView]（系统选择手柄 + ActionMode + 复制/全选/搜索/翻译等
 * PROCESS_TEXT 意图），再补「分享选中 / 系统处理」两个入口接系统意图；主会话菜单点「选择文本」打开。
 *
 * 弹窗是纯原生 [Dialog] + 纵向 [LinearLayout]：标题、可滚动正文（高度封顶）、提示、两行按钮依次占位，
 * 由 Android 原生测量/裁剪排布。不要改回 Compose `Dialog` + `AndroidView`——嵌套的可选 TextView 会被
 * ScrollView 以 UNSPECIFIED 高度量成全文高度，且 `AndroidView` 默认不裁剪、作为真实子 View 盖在
 * Compose 画布之上，正文会压到标题/提示/按钮行（2026-12-21 真机截图）。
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

/** 正文区高度上限：最多 360dp，且不超过窗口高度一半，保证标题/提示/按钮行永远留在屏内。 */
internal fun selectableBodyMaxHeightPx(windowHeightPx: Int, preferredHeightPx: Int): Int =
    minOf(preferredHeightPx, (windowHeightPx * 0.5f).toInt()).coerceAtLeast(1)

private fun dpPx(context: Context, value: Int): Int =
    (value * context.resources.displayMetrics.density).toInt()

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

/**
 * 正文滚动区：把 ScrollView 的高度硬封在 [maxHeightPx]（AT_MOST）。ScrollView 内部仍以 UNSPECIFIED
 * 高度量 TextView（天然可滚全文），但自身被裁剪到封顶高度，不会把兄弟节点顶出/盖住。
 */
private class BodyMaxHeightScrollView(context: Context, private val maxHeightPx: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val capped = View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, capped)
    }
}

private fun createSelectableTextView(context: Context, text: String, textColor: Int): TextView =
    TextView(context).apply {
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

private fun createDialogButton(context: Context, label: String, color: Int, onClick: () -> Unit): TextView =
    TextView(context).apply {
        setText(label)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(color)
        val padH = dpPx(context, 8)
        val padV = dpPx(context, 6)
        setPadding(padH, padV, padH, padV)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

private fun addDialogButton(row: LinearLayout, button: TextView) {
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )
    lp.marginEnd = dpPx(row.context, 4)
    row.addView(button, lp)
}

private fun addSection(root: LinearLayout, child: View) {
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )
    if (root.childCount > 0) lp.topMargin = dpPx(root.context, 8)
    root.addView(child, lp)
}

private fun buildSelectableDialog(context: Context, text: String, c: PiColors, onDismiss: () -> Unit): Dialog {
    val textColor = c.onBackground.toArgb()
    val secondaryColor = c.secondary.toArgb()
    val surfaceColor = c.surface.toArgb()
    val primaryColor = c.primary.toArgb()

    val dialog = Dialog(context)
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    val dismiss = {
        dialog.dismiss()
        onDismiss()
    }
    dialog.setOnCancelListener { onDismiss() }

    val pad = dpPx(context, 16)
    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpPx(context, 16).toFloat()
            setColor(surfaceColor)
        }
        elevation = dpPx(context, 10).toFloat()
    }

    val titleView = TextView(context).apply {
        setText(Strings.t("message.selectText"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(textColor)
    }

    val tv = createSelectableTextView(context, text, textColor)
    val dm = context.resources.displayMetrics
    val bodyMaxHeightPx = selectableBodyMaxHeightPx(dm.heightPixels, dpPx(context, 360))
    val bodyView = BodyMaxHeightScrollView(context, bodyMaxHeightPx).apply {
        clipChildren = true
        isFillViewport = false
        addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    val hintView = TextView(context).apply {
        setText(Strings.t("message.selectText.hint"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(secondaryColor)
    }

    val actionRowView = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addDialogButton(this, createDialogButton(context, Strings.t("common.selectAll"), primaryColor) {
            val sp = tv.text as? Spannable
            if (sp != null) Selection.setSelection(sp, 0, sp.length)
        })
        addDialogButton(this, createDialogButton(context, Strings.t("message.copySelection"), primaryColor) {
            copySelected(context, tv)
        })
        addDialogButton(this, createDialogButton(context, Strings.t("message.shareSelection"), primaryColor) {
            shareSelected(context, tv)
        })
    }

    val closeRowView = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        addDialogButton(this, createDialogButton(context, Strings.t("message.processSelection"), primaryColor) {
            processSelected(context, tv)
        })
        addDialogButton(this, createDialogButton(context, Strings.t("common.close"), secondaryColor) {
            dismiss()
        })
    }

    // 固定占位顺序：标题 / 正文选择区 / 提示 / 操作按钮行 / 系统处理+关闭行；纵向 LinearLayout 顺序布局。
    addSection(root, titleView)
    addSection(root, bodyView)
    addSection(root, hintView)
    addSection(root, actionRowView)
    addSection(root, closeRowView)
    dialog.setContentView(root)

    val width = (dm.widthPixels - dpPx(context, 32)).coerceAtLeast(dpPx(context, 240))
    dialog.setOnShowListener {
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    return dialog
}

@Composable
internal fun SelectableTextDialog(text: String, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(context, text, c) {
        val dialog = buildSelectableDialog(context, text, c) { currentOnDismiss() }
        dialog.show()
        onDispose {
            dialog.setOnCancelListener(null)
            dialog.dismiss()
        }
    }
}

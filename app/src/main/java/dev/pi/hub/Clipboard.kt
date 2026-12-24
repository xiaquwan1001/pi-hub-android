package dev.pi.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast

/**
 * 剪贴板 L3 适配（client-audit 20261224 03-platform-adapt L-A1/L-A5/A14）：
 * 全仓 `getSystemService(CLIPBOARD_SERVICE)` / `setPrimaryClip(` 只允许出现在本文件。
 * 状态层（`ViewModel.kt`）与渲染层（`Ui.kt`/`SelectableText.kt`）只调这里的语义函数。
 */

/**
 * 应用是否该自己弹「已复制」Toast（A-3）：Android 13（API 33）起系统自带剪贴板预览浮层，
 * 应用再弹一次就是重复反馈。纯函数（JVM 单测 `CopyClipboardTest`）。
 */
internal fun shouldShowCopyToast(sdkInt: Int): Boolean = sdkInt < 33

/**
 * 写系统剪贴板（唯一写入口）：空串不写；成功返回 true、失败返回 false。
 * 不弹 Toast——反馈由 [copyToClipboard] 按 [shouldShowCopyToast] 统一决定。
 */
internal fun writeClipboardText(context: Context, text: String): Boolean {
    if (text.isBlank()) return false
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching { cm.setPrimaryClip(ClipData.newPlainText("pi", text)) }.isSuccess
}

/**
 * 复制文本到系统剪贴板（全仓唯一实现，A-3：回答末尾「复制」/长按菜单/代码块/教程/路径/会话索引都走这里）。
 * 返回是否写入成功；`toastMessage` 非空且 [shouldShowCopyToast] 允许时才自弹 Toast。
 */
internal fun copyToClipboard(context: Context, text: String, toastMessage: String? = null): Boolean {
    if (text.isBlank()) return false
    if (!writeClipboardText(context, text)) return false
    if (toastMessage != null && shouldShowCopyToast(Build.VERSION.SDK_INT)) {
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }
    return true
}

/** 读系统剪贴板纯文本（唯一读入口）：空/失败返回空串；调用方按需 trim。 */
internal fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    return runCatching {
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull().orEmpty()
}

/**
 * 内联选择浮条的「取选中文本用于分享」：复用 SelectionContainer 的复制回调把选区写进系统剪贴板，
 * 再读取用于生成分享卡片（仅在用户点「分享」时发生，不改选区），读完恢复用户原剪贴板。
 * 返回空串表示写入失败/被限流（此时绝不把用户旧剪贴板内容当摘录分享，隐私面）。
 */
internal fun readSelectionViaCopy(context: Context, copy: () -> Unit): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val before = runCatching { cm.primaryClip }.getOrNull()
    copy()
    val after = runCatching { cm.primaryClip }.getOrNull() ?: return ""
    // 写入失败/被限流时剪贴板仍是旧对象：绝不把用户旧剪贴板内容当摘录分享（隐私面）。
    if (after === before) return ""
    val text = runCatching {
        after.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
    }.getOrDefault("")
    // 分享不该覆盖用户原剪贴板：读完选中文本后恢复旧内容（原来为空则保留本次选区）。
    if (before != null && before !== after) runCatching { cm.setPrimaryClip(before) }
    return text
}

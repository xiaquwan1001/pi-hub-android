package dev.pi.hub.shell

import java.util.Locale

/**
 * L3-11 WebView `onShowFileChooser` 策略（纯函数，JVM 单测覆盖）：
 * `<input type=file accept=…>` → 系统文档选择器（ACTION_OPEN_DOCUMENT）的 MIME 过滤列表。
 * 只决定 Intent 过滤器，不申请任何存储权限；选择器返回的 Uri 由系统授权读权限。
 */
private val CHOOSER_MIME_RE = Regex("^[a-z0-9][a-z0-9.+-]*/(\\*|[a-z0-9][a-z0-9.+-]*)$")

private val EXTENSION_MIMES: Map<String, String> = mapOf(
    "txt" to "text/plain",
    "md" to "text/markdown",
    "markdown" to "text/markdown",
    "html" to "text/html",
    "htm" to "text/html",
    "json" to "application/json",
    "pdf" to "application/pdf",
    "png" to "image/png",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "webp" to "image/webp",
    "gif" to "image/gif",
)

/**
 * 归一 accept 列表：空/全非法回落任意类型（星号斜杠星号）；出现星号通配也收敛为它；扩展名映射成 MIME；去重保序。
 */
internal fun normalizeChooserAcceptTypes(raw: List<String>?): List<String> {
    val out = LinkedHashSet<String>()
    for (token in raw.orEmpty()) {
        val t = token.trim().lowercase(Locale.ROOT)
        if (t.isEmpty()) continue
        if (t == "*" || t == "*/*") return listOf("*/*")
        if (t.startsWith(".")) {
            EXTENSION_MIMES[t.removePrefix(".")]?.let { out.add(it) }
            continue
        }
        if (CHOOSER_MIME_RE.matches(t)) out.add(t)
    }
    if (out.isEmpty()) return listOf("*/*")
    return out.toList()
}

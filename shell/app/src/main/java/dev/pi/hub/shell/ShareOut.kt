package dev.pi.hub.shell

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.util.Base64
import java.util.Locale

/**
 * L3 分享出口（来源 pi-hub-android/Share.kt / ShareCardRender.kt 的 ACTION_SEND + FileProvider 路径）。
 * 文案/卡片内容由 web 生成；薄壳只负责落盘与唤起系统分享面板。
 */
internal fun sanitizeShareFileName(raw: String, fallback: String = "share.md"): String {
    val base = raw.trim().replace('\\', '/').substringAfterLast('/')
    val cleaned = base.filter { it.isLetterOrDigit() || it in "._-" }.trim('.')
    val safe = cleaned.take(80)
    if (safe.isEmpty() || safe.contains("..")) return fallback
    return safe
}

/** 文本分享（text/plain）+ 可选标题。 */
fun shareTextToSystem(context: Context, text: String, title: String) {
    if (text.isBlank()) return
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
        }
        context.startActivity(
            Intent.createChooser(send, title.ifBlank { null }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** 写分享 markdown 到 cacheDir/share（FileProvider 可读；文件名消毒防目录穿越）。 */
fun writeShareMarkdown(cacheDir: File, filename: String, text: String): File {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val file = File(dir, sanitizeShareFileName(filename, "share.md"))
    file.writeText(text, Charsets.UTF_8)
    return file
}

/** 把生成的分享 markdown 交给其他 App（MIME text/markdown，FileProvider URI）。 */
fun shareMarkdownToSystem(context: Context, file: File, title: String? = null) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/* -------------------- L3-4 文件/PNG 分享桥（shareFile） -------------------- */

/**
 * 分享桥允许的 MIME 显式白名单（web 的画布 PNG 卡片、markdown/文本、HTML 导出、PDF）。
 * 不在表里的 MIME（如 text/javascript、application/x-* 任意注入）一律拒绝，不把 web 传入值直接塞进 Intent.type。
 */
internal val ALLOWED_SHARE_MIMES: Set<String> = setOf(
    "text/plain",
    "text/markdown",
    "text/html",
    "image/png",
    "image/jpeg",
    "image/webp",
    "application/pdf",
)

/** 单文件分享上限（解码后字节数）：分享卡片 PNG 通常 < 1MB，8MB 留足余量同时防 JS 侧 OOM。 */
const val MAX_SHARE_FILE_BYTES: Int = 8 * 1024 * 1024

/** 归一 `MIME`：去参数（`;charset=utf-8`）、trim、小写；不在白名单返回 null。 */
internal fun normalizeShareMime(raw: String?): String? {
    val base = raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (base.isEmpty()) return null
    return if (base in ALLOWED_SHARE_MIMES) base else null
}

/** 文件名为空/仅路径穿越时按 MIME 给安全默认名（避免所有类型落成 `share.md`）。 */
internal fun fallbackShareFileName(mime: String): String = when (mime) {
    "image/png" -> "share.png"
    "image/jpeg" -> "share.jpg"
    "image/webp" -> "share.webp"
    "application/pdf" -> "share.pdf"
    "text/html" -> "share.html"
    "text/plain" -> "share.txt"
    else -> "share.md"
}

/** base64 字符串长度上限（含 2 字节余量换算；先卡长度再解码，防超大字符串进解码器）。 */
internal fun maxShareBase64Length(maxBytes: Int): Int = ((maxBytes + 2) / 3) * 4

/**
 * 严格解码 web 传来的 base64 文件内容：空串 / 非法字符 / data-URI 前缀 / 超限 / 解出 0 字节都返回 null。
 * 纯函数（java.util.Base64，API 26+），JVM 单测覆盖。
 */
internal fun decodeShareFileBase64(raw: String?, maxBytes: Int = MAX_SHARE_FILE_BYTES): ByteArray? {
    if (raw == null || maxBytes <= 0) return null
    val cleaned = raw.filterNot { it.isWhitespace() }
    if (cleaned.isEmpty()) return null
    if (cleaned.length > maxShareBase64Length(maxBytes)) return null
    val decoded = runCatching { Base64.getDecoder().decode(cleaned) }.getOrNull() ?: return null
    if (decoded.isEmpty() || decoded.size > maxBytes) return null
    return decoded
}

/**
 * 把 web 生成的二进制分享文件写到 `cacheDir/share`（FileProvider 唯一暴露目录）。
 * 文件名复用 [sanitizeShareFileName]（剥路径/`..`/非法字符），并再校验落点不逃出 `cache/share`。
 */
fun writeShareFile(cacheDir: File, filename: String, mime: String, bytes: ByteArray): File {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val safeName = sanitizeShareFileName(filename, fallbackShareFileName(mime))
    val file = File(dir, safeName)
    if (file.canonicalFile.parentFile != dir.canonicalFile) {
        throw IllegalArgumentException("share path escapes cache/share")
    }
    file.writeBytes(bytes)
    return file
}

/** 把二进制分享文件交给其他 App（MIME 只允许白名单值，FileProvider URI + 读权限）。 */
fun shareFileToSystem(context: Context, file: File, mime: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, null).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        )
    }.onFailure { Log.w("PiHubShell", "share_file_failed ${it.javaClass.simpleName}: ${it.message}") }
}

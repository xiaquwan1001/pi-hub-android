package dev.pi.hub.shell

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * L3-11 下载策略（纯函数，JVM 单测覆盖）：
 * - 只允许 http/https 下载（file/content/data/javascript/blob 等一律拒绝）；
 * - 文件名从 Content-Disposition / URL 末段取，再经 [sanitizeShareFileName] 消毒防路径穿越；
 * - MIME 只做形状校验（下载类型不限，但不能带换行/超长等注入内容）。
 */
const val DOWNLOAD_SUBDIR: String = "pi-hub"

private val DOWNLOAD_MIME_RE = Regex("^[a-z0-9][a-z0-9.+-]*/[a-z0-9][a-z0-9.+-]*$")

/** http/https 且带 host 才返回原 URL（trim 后）；其他协议/畸形 URL 返回 null。 */
internal fun normalizeDownloadUrl(raw: String?): String? {
    val url = raw?.trim().orEmpty()
    if (url.isEmpty()) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return url
}

/** 取 URL 协议名（只用于日志；畸形/空返回空串）。 */
internal fun schemeOfUrl(raw: String?): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return ""
    return text.substringBefore("://").substringBefore(':').lowercase(Locale.ROOT)
}

/** 归一下载 MIME：去参数、trim、小写、形状校验；非法返回 null。 */
internal fun normalizeDownloadMime(raw: String?): String? {
    val base = raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (base.isEmpty() || base.length > 127) return null
    return if (DOWNLOAD_MIME_RE.matches(base)) base else null
}

/** 解析 `Content-Disposition` 里的文件名（`filename*=UTF-8''…` 优先，其次 `filename="…"`/裸值）。 */
internal fun filenameFromContentDisposition(header: String?): String? {
    val raw = header?.trim().orEmpty()
    if (raw.isEmpty()) return null
    Regex("(?i)filename\\*\\s*=\\s*([^']*)'[^']*'([^;]+)").find(raw)?.let { m ->
        val value = percentDecode(m.groupValues[2].trim().trim('"'))
        if (value.isNotBlank()) return value
    }
    Regex("(?i)filename\\s*=\\s*\"([^\"]+)\"").find(raw)?.let { m ->
        val value = m.groupValues[1].trim()
        if (value.isNotBlank()) return value
    }
    Regex("(?i)filename\\s*=\\s*([^;]+)").find(raw)?.let { m ->
        val value = m.groupValues[1].trim().trim('"')
        if (value.isNotBlank()) return value
    }
    return null
}

/** 下载落盘文件名：Content-Disposition 优先 → URL 末段 → 按 MIME 兜底；统一消毒防穿越。 */
internal fun downloadFileName(url: String, contentDisposition: String?, mime: String?): String {
    val fromHeader = filenameFromContentDisposition(contentDisposition)
    val fromUrl = runCatching { URI(url).path }.getOrNull()
        ?.trimEnd('/')
        ?.substringAfterLast('/')
        ?.takeIf { it.isNotBlank() }
    val rawName = fromHeader?.takeIf { it.isNotBlank() } ?: fromUrl.orEmpty()
    return sanitizeShareFileName(percentDecode(rawName), "download${extensionForMime(mime)}")
}

private fun extensionForMime(mime: String?): String = when (normalizeDownloadMime(mime)) {
    "image/png" -> ".png"
    "image/jpeg" -> ".jpg"
    "text/markdown" -> ".md"
    "text/plain" -> ".txt"
    "text/html" -> ".html"
    "application/pdf" -> ".pdf"
    "application/json" -> ".json"
    else -> ".bin"
}

private fun percentDecode(raw: String): String =
    runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

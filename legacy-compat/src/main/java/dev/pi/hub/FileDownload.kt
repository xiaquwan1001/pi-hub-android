package dev.pi.hub

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/**
 * 下载好的文件往哪落（PLAN file-download-r1 §1.1）：
 * - [MEDIA_STORE]：API 29+ 直存公共「下载/pi-hub」，**不要**任何存储权限；
 * - [SAF]：API 26–28 只能让用户用系统的 `ACTION_CREATE_DOCUMENT` 选位置。
 */
enum class DownloadTarget { MEDIA_STORE, SAF }

/** 纯决策（单测 `FileDownloadTest` 钉住 28/29 这条分界线）。 */
fun downloadDestination(sdkInt: Int): DownloadTarget =
    if (sdkInt >= Build.VERSION_CODES.Q) DownloadTarget.MEDIA_STORE else DownloadTarget.SAF

/** 语义问句（L-A2）：这个 SDK 版本落盘是否必须让用户走 SAF 选位置（纯函数，28/29 分界）。 */
fun destinationRequiresPicker(sdkInt: Int): Boolean =
    downloadDestination(sdkInt) == DownloadTarget.SAF

/** 语义问句（L-A2）：当前设备落盘是否必须拉起 SAF 选择器（状态层只问语义，不读 SDK_INT）。 */
fun needsSafPicker(): Boolean = destinationRequiresPicker(Build.VERSION.SDK_INT)

/**
 * 同名文件已存在时自动加 `(1)`/`(2)`…（扩展名留在最后）：`a.md` → `a(1).md`。
 * [exists] 由调用方给（MediaStore 查重 / cache 目录列目录），本函数不碰文件系统。
 */
fun uniqueName(name: String, exists: (String) -> Boolean): String {
    val base = name.trim().ifEmpty { "download" }
    if (!exists(base)) return base
    val dot = base.lastIndexOf('.')
    val stem = if (dot > 0) base.substring(0, dot) else base
    val ext = if (dot > 0) base.substring(dot) else ""
    var index = 1
    while (true) {
        val candidate = "$stem($index)$ext"
        if (!exists(candidate)) return candidate
        index++
    }
}

/** MIME：走系统表，查不到就 `application/octet-stream`（MediaStore 需要它来给「下载」分类）。 */
fun mimeOf(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext == "md") return "text/markdown"
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.takeIf { it.isNotBlank() }
        ?: "application/octet-stream"
}

/** 落盘目录名（公共「下载」下的子目录）：固定 `pi-hub`，用户一眼能找到。 */
private const val DOWNLOAD_SUBDIR = "pi-hub"

/** 缓存目录（下载后再分发/打开）：`cacheDir/downloads`，已在 file_paths.xml 里登记给 FileProvider。 */
fun downloadCacheDir(context: Context): File =
    File(context.cacheDir, "downloads").apply { mkdirs() }

/**
 * 在这一批里挑一个不撞名的缓存文件。[name] 是服务端给的文件名，撞了就加 `(1)`。
 * cache 目录每次下载都会留下文件（供「用其他应用打开」/SAF 写入），只在这里判重。
 */
fun cacheDownloadFile(context: Context, name: String): File {
    val dir = downloadCacheDir(context)
    val owned = dir.list()?.toSet() ?: emptySet()
    return File(dir, uniqueName(name) { it in owned })
}

/**
 * API 29+：把 [src] 写进公共「下载/pi-hub」（`MediaStore.Downloads`，无需存储权限）。
 * 同名冲突用自己的 [uniqueName] 先查重（MediaStore 自己也会去重，但那样得到的名字不可预测）。
 * 返回新条目的 content:// URI；写失败时把半成品删掉再抛，不留 0 字节残渣。
 */
fun saveDownloadToMediaStore(context: Context, src: File, displayName: String): Uri {
    val resolver = context.contentResolver
    val relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_SUBDIR
    val name = uniqueName(displayName) { candidate -> mediaStoreHas(context, relativePath, candidate) }
    val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, mimeOf(name))
        put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values) ?: throw IOException(Strings.t("download.createFailed"))
    try {
        resolver.openOutputStream(uri)?.use { output ->
            src.inputStream().use { it.copyTo(output) }
        } ?: throw IOException(Strings.t("download.writeFailed"))
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
    } catch (err: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw err
    }
    return uri
}

/** 「下载/pi-hub」里是否已有这个名字（大小写不敏感：部分厂商的存储对大小写不敏感）。 */
private fun mediaStoreHas(context: Context, relativePath: String, displayName: String): Boolean {
    val projection = arrayOf(MediaStore.Downloads._ID)
    val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?"
    val args = arrayOf(displayName, "$relativePath/")
    val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    return runCatching {
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c -> c.count > 0 } ?: false
    }.getOrDefault(false)
}

/** 26–28 的 SAF 写入：`ACTION_CREATE_DOCUMENT` 回来的 URI 由 UI 交到这里。 */
fun writeFileToUri(context: Context, src: File, uri: Uri) {
    context.contentResolver.openOutputStream(uri)?.use { output ->
        src.inputStream().use { it.copyTo(output) }
    } ?: throw IOException(Strings.t("download.writeUriFailed"))
}

/** 「用其他应用打开」：cache 里的文件走 FileProvider，按 MIME 起 `ACTION_VIEW`。 */
fun openFileWithOtherApp(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeOf(file.name))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(view, Strings.t("download.openWith", "name" to file.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * 大小文案（下载面板/浏览列表用）：B/KB/MB/GB，10 以下保留一位小数、其余取整。
 * 口径与网页 `locale-format.js#formatFileSize` 一致，十进制符号按当前 locale（[formatFileSizeLocale]）。
 */
fun formatFileSize(bytes: Long): String = formatFileSizeLocale(bytes)

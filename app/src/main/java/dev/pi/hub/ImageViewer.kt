package dev.pi.hub

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 全屏查看器的解码上限（长边）：原图动辄 4000px，直接整张解码在手机上会 OOM。 */
private const val FULL_SCREEN_MAX_PX = 2048

/** 缩放下限/上限：1x = 适配屏幕，再往上放到 8x 看细节。 */
private const val MIN_SCALE = 1f
private const val MAX_SCALE = 8f

/**
 * 用户气泡里的图片附件点开 → 全屏查看（mobile-r13 #3）。
 *
 * 双指缩放 + 单指平移 + 点空白处关闭（右上角另有关闭键，便于单手操作）。
 * [uri] 为 null / 读不到（跨进程重启后相册授权失效）不崩：给一行「图片已失效」，仍然能关掉。
 * [hubPath] 非空且无本地 uri（服务端 `attachments[]` 下发的 `/v1/files` 图片）时用 Bearer token
 * 下载到 cache 再解码（[HubImageStore]）；403/404/超时同样落「图片已失效」文案，不崩。
 *
 * 保留全屏自绘 Dialog（不进 PiDialog）：它是无标题栏/无 body 槽的全屏图片查看器（双指缩放/点空白关闭），
 * 与列表弹层壳不同构；只把右上关闭键的 inset 收进 `Insets.kt`（`statusBarInset()`）。
 */
@Composable
fun FullScreenImage(
    context: Context,
    uri: String?,
    title: String,
    onDismiss: () -> Unit,
    hubPath: String? = null,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, uri, hubPath) {
        val localUri = uri?.takeIf { it.isNotBlank() }
        val remotePath = hubPath?.takeIf { it.isNotBlank() }
        value = when {
            localUri != null -> withContext(Dispatchers.IO) { decodeFullScreen(context, Uri.parse(localUri)) }
            remotePath != null -> HubImageStore.load(context, remotePath, FULL_SCREEN_MAX_PX)
            else -> null
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
        scale = next
        // 回到 1x 就把平移归零，否则图会飘在屏幕外找不回来
        offset = if (next <= MIN_SCALE) Offset.Zero else offset + panChange
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                // 点空白（非图片、非按钮）关闭：给一层「先消费点击」的底层手势
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        ) {
            val bmp = bitmap
            if (bmp == null) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(t("image.expired"), color = Color.White, fontSize = 15.sp)
                    Text(
                        if (uri.isNullOrBlank() && hubPath.isNullOrBlank()) t("image.noLocalCopy") else title,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                    )
                    TextButton(onClick = onDismiss) { Text(t("common.close"), color = Color.White) }
                }
            } else {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        )
                        .transformable(state = transform)
                        // 图上的点击不穿透到「点空白关闭」：只有真的空白处才关
                        .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarInset(),
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = t("common.close"),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** 按长边上限降采样解码全屏位图；读不到/解不出返回 null（调用方给「已失效」而不是崩）。 */
private fun decodeFullScreen(context: Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > FULL_SCREEN_MAX_PX) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}.getOrNull()

/** 字节 → 按长边上限降采样解码（解不出返回 null，绝不抛到 UI）。 */
private fun decodeImageBytes(bytes: ByteArray, maxPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}.getOrNull()

/** hub 图片缓存根目录名（`cacheDir/hub-images`）：旧扁平层清的就是这一层里的直接子文件。 */
internal const val HUB_IMAGES_DIR = "hub-images"

/**
 * hub-only 图片字节缓存（attachment-cross-client-visibility-r1）：
 * `isImage && uri == null && hubPath != null` 时用当前激活主机的 Bearer token 下载 `GET /v1/files?path=`，
 * 磁盘 `cacheDir/hub-images/<cacheHostDirName(hostId)>` + 内存 LRU；403/404/超时/解不出返 null，
 * 调用方退回占位/「图片已失效」文案，不崩也不阻塞主线程。
 *
 * **按主机分目录 + 内存键带 hostId**（user-todo-20261222 R6 D7）：`hubPath` 只有主机内含义，两台主机
 * 同路径的图原来是同一个缓存文件/同一个内存键 —— A 的图片字节会直接给 B 用。旧的扁平层
 * `hub-images/<hash>` 不带主机维度 ⇒ 首次用到就整层清掉（缓存可再生，不迁移）。
 */
private object HubImageStore {
    private const val MAX_BYTES = 32L * 1024 * 1024
    private const val MEM_CACHE_MAX = 16
    private val mem = object : LinkedHashMap<String, Bitmap>(MEM_CACHE_MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > MEM_CACHE_MAX
    }
    /** 旧的扁平缓存只清一次/进程（D7）。 */
    private var legacyFlatCleaned = false

    /** 当前激活主机的 scope id（空串 = 无主机 ⇒ `_no-host` 子目录，与缓存目录同一口径）。 */
    private fun hostScopeId(context: Context): String = Prefs(context).activeHostScopeId()

    private fun bytesOf(context: Context, hubPath: String): ByteArray? {
        val app = context.applicationContext ?: context
        val root = File(app.cacheDir, HUB_IMAGES_DIR)
        val hostId = hostScopeId(app)
        val dir = File(root, hubImageDirName(hostId))
        synchronized(mem) {
            if (!legacyFlatCleaned) {
                legacyFlatCleaned = true
                runCatching { root.listFiles()?.filter { it.isFile }?.forEach { it.delete() } }
            }
        }
        val file = File(dir, hubImageCacheName(hubPath))
        runCatching { if (file.isFile && file.length() > 0L) return file.readBytes() }
        return runCatching {
            val cfg = Prefs(app).config()
            if (cfg.baseUrl.isBlank() || cfg.token.isBlank()) return@runCatching null
            val bytes = HubApi(cfg).readFileBytes(hubPath, MAX_BYTES)
            if (bytes.isNotEmpty()) runCatching {
                dir.mkdirs()
                val tmp = File(dir, file.name + ".tmp")
                tmp.writeBytes(bytes)
                if (file.exists()) file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
            }
            bytes
        }.getOrNull()
    }

    suspend fun load(context: Context, hubPath: String, maxPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val app = context.applicationContext ?: context
        val key = hubImageMemKey(hostScopeId(app), hubPath, maxPx)
        synchronized(mem) { mem[key] }?.let { return@withContext it }
        val bytes = bytesOf(context, hubPath) ?: return@withContext null
        val bmp = decodeImageBytes(bytes, maxPx) ?: return@withContext null
        synchronized(mem) { mem[key] = bmp }
        bmp
    }
}

/* ---------- hub 图片缓存的键（R6 D7：按主机分目录 + 内存键带 hostId；纯函数，单测 HostImageCacheTest） ---------- */

/** hub 图片的主机子目录名：与 `history-cache` 同一拼法（[cacheHostDirName]，单层、无穿越）。 */
internal fun hubImageDirName(hostId: String): String = cacheHostDirName(hostId)

/** hub 图片的磁盘文件名：hubPath 的 SHA-256 前 32 位（坏输入退回 hashCode 的十六进制）。 */
internal fun hubImageCacheName(hubPath: String): String = runCatching {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    digest.update(hubPath.toByteArray(Charsets.UTF_8))
    digest.digest().joinToString("") { "%02x".format(it) }.take(32)
}.getOrElse { Integer.toHexString(hubPath.hashCode()) }

/** hub 图片内存 LRU 的键：主机子目录名 + hubPath + 解码上限（两台主机同 hubPath 不共用一张位图）。 */
internal fun hubImageMemKey(hostId: String, hubPath: String, maxPx: Int): String =
    "${hubImageDirName(hostId)}#$hubPath#$maxPx"

/* ---------------- 用户气泡里的已发附件（mobile-r13 #3） ---------------- */

/**
 * 文档附件 → 聊天里的文件 chip（[FileChipRow]）：hub 路径优先（点开走现有下载/打开链路），
 * 没有路径（本地缓存被清/关掉、或上传前失败）就用本地 uri 兜底。
 */
internal fun MessageAttachment.asFileRef(): FileRef =
    FileRef(raw = hubPath ?: uri ?: name, path = hubPath ?: uri ?: name, name = name)

/**
 * 用系统「打开方式」打开本地 uri 的附件；返回 false = 打不开（调用方要提示，不静默失败）。
 * 相册来源的 uri 在进程重启后可能已失效 ⇒ 这里返回 false 而不是崩。
 */
internal fun openLocalAttachment(context: Context, uriString: String): Boolean = runCatching {
    val uri = Uri.parse(uriString)
    val type = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "*/*"
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
    true
}.getOrDefault(false)

/**
 * 已发送图片的缩略图：形态与输入区的 [AttachmentThumb] 一致（圆角块 + Crop），点了全屏看。
 * 本地图读不到时退化成「文件名 chip」——点了给「已失效」提示，**不崩**。
 */
@Composable
internal fun UserAttachmentThumb(attachment: MessageAttachment, size: Int, onOpen: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalPiColors.current
    val hubPath = attachment.hubPath
    val bitmap by produceState<Bitmap?>(initialValue = null, attachment.uri, hubPath, attachment.isImage) {
        value = when {
            !attachment.uri.isNullOrBlank() -> loadThumbnail(context, Uri.parse(attachment.uri), px = 240)
            attachment.isImage && !hubPath.isNullOrBlank() -> HubImageStore.load(context, hubPath, maxPx = 240)
            else -> null
        }
    }
    val shape = RoundedCornerShape(10.dp)
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = attachment.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size.dp).clip(shape).clickable { onOpen() },
        )
    } else {
        Row(
            Modifier
                .clip(shape)
                .background(colors.surfaceVariant)
                .clickable { onOpen() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Image,
                contentDescription = null,
                tint = colors.secondary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                attachment.name,
                fontSize = 12.sp,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }
    }
}

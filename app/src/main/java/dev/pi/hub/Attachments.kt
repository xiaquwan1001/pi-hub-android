package dev.pi.hub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

data class PendingAttachment(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isImage: Boolean,
    val size: Long,
)

data class ImagePayload(val base64: String, val mimeType: String)

fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
    var size = 0L
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
    }
    return name to size
}

suspend fun readBytes(context: Context, uri: Uri, max: Long = 32L * 1024 * 1024): ByteArray =
    withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("无法读取文件")
        if (bytes.size > max) throw IOException("文件超过 32 MB")
        bytes
    }

/** 相册图片：长边压到 1568px、JPEG 82，再转 base64（pi 的 ImageContent 形状）。 */
suspend fun loadImagePayload(context: Context, uri: Uri): ImagePayload = withContext(Dispatchers.IO) {
    // 先整块读进内存再解码：部分厂商的 ContentProvider（华为相册）对同一 URI
    // 重复 openInputStream 会返回 null，而且 decodeStream 无法 seek。
    val raw = readBytes(context, uri, 64L * 1024 * 1024)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法读取图片")
    var sample = 1
    val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxSide / sample > 1568) sample *= 2

    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
        ?: throw IOException("无法解码图片")
    val longSide = maxOf(bitmap.width, bitmap.height)
    if (longSide > 1568) {
        val scale = 1568f / longSide
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        bitmap = scaled
    }
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
    bitmap.recycle()
    ImagePayload(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), "image/jpeg")
}

suspend fun loadThumbnail(context: Context, uri: Uri, px: Int = 180): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > px) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}

@Composable
fun AttachmentThumb(context: Context, attachment: PendingAttachment, size: Int = 56) {
    val bitmap by produceState<Bitmap?>(initialValue = null, attachment.uri) {
        value = if (attachment.isImage) loadThumbnail(context, attachment.uri) else null
    }
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color(0xFFEDEFF3)),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size.dp),
            )
        } else {
            Icon(
                Icons.Outlined.Description,
                contentDescription = attachment.name,
                modifier = Modifier.size(22.dp),
                tint = androidx.compose.ui.graphics.Color(0xFF6B7280),
            )
        }
    }
}

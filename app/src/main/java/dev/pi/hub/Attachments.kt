package dev.pi.hub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

data class PendingAttachment(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isImage: Boolean,
    val size: Long,
)

/**
 * 附件配额：一次最多 5 个附件、其中图片最多 4 张、文档单文件 ≤32 MB。
 * 「一次」= 当前草稿键那一条列表（[planAttachmentAdds] 的既有计数按它算，各会话互不挤占）。
 */
internal const val MAX_ATTACHMENTS = 5
internal const val MAX_IMAGE_ATTACHMENTS = 4
internal const val MAX_ATTACHMENT_BYTES = 32L * 1024 * 1024

/**
 * 批量入列的单条候选：已经用 [queryFileMeta] 从 Uri 读出的元数据。
 * 单独成纯值是为了让配额判定能在 JVM 单测里跑（`PendingAttachment` 持有 Android `Uri`）。
 */
internal data class AttachmentCandidate(val isImage: Boolean, val size: Long, val name: String)

/** [planAttachmentAdds] 的结果：[accepted] 是候选下标（保持系统返回顺序），[error] 是首个拒绝原因。 */
internal data class AttachmentPlan(val accepted: List<Int>, val error: String?)

/**
 * 单条附件配额判定：返回要显示给用户的错误文案，null = 可以收。
 * 纯函数，ViewModel 与批量入列共用同一份口径。
 */
internal fun attachmentReject(
    imageCount: Int,
    totalCount: Int,
    isImage: Boolean,
    size: Long,
    name: String,
): String? = when {
    isImage && imageCount >= MAX_IMAGE_ATTACHMENTS -> "最多一次发送 4 张图片"
    !isImage && size > MAX_ATTACHMENT_BYTES -> "文件超过 32 MB：$name"
    totalCount >= MAX_ATTACHMENTS -> "一次最多 5 个附件"
    else -> null
}

/**
 * 多选批量入列决策：按系统返回顺序逐条判定，超限的只跳过该条、不连坐整批已合格的；
 * 首个拒绝原因作为提示返回（不静默丢）。
 */
internal fun planAttachmentAdds(
    existingImageCount: Int,
    existingTotalCount: Int,
    candidates: List<AttachmentCandidate>,
): AttachmentPlan {
    val accepted = ArrayList<Int>(candidates.size)
    var imageCount = existingImageCount
    var totalCount = existingTotalCount
    var error: String? = null
    candidates.forEachIndexed { index, candidate ->
        val reject = attachmentReject(imageCount, totalCount, candidate.isImage, candidate.size, candidate.name)
        if (reject != null) {
            if (error == null) error = reject
        } else {
            accepted += index
            totalCount++
            if (candidate.isImage) imageCount++
        }
    }
    return AttachmentPlan(accepted, error)
}

/* -------------------- 附件按草稿键隔离（ui-r16 R6） -------------------- */

/**
 * 附件表读取：`attachmentsByKey` 是唯一真源，键与草稿同源（[draftKeyOf]，见 `Drafts.kt`）。
 *
 * 泛型只为一件事：[PendingAttachment] 持有 Android `Uri`，JVM 单测里造不出来；泛型让这套表
 * 操作能用 `List<String>` 在本地单测跑（生产只以 `PendingAttachment` 实例化）。
 */
internal fun <T> attachmentsFor(map: Map<String, List<T>>, key: String): List<T> = map[key].orEmpty()

/** 写一个键的附件：空列表即删键（与草稿 `setDraft("")` 同口径），不留空条目；不改入参。 */
internal fun <T> withAttachments(
    map: Map<String, List<T>>,
    key: String,
    list: List<T>,
): Map<String, List<T>> = if (list.isEmpty()) map - key else map + (key to list)

/** 删一个键的附件（删会话 / 清空该会话输入区）；别的键原样保留。 */
internal fun <T> dropAttachmentsKey(map: Map<String, List<T>>, key: String): Map<String, List<T>> = map - key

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
        context.contentResolver.openInputStream(uri)?.use { readBounded(it, max) }
            ?: throw IOException("无法读取文件")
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
    // EXIF 方向（R-5b）：相册里竖拍照片常把像素按横躺存，只靠方向 tag 还原；
    // 用已读入内存的 raw 建流读 tag（部分 ContentProvider 同一 URI 第二次 open 会回 null），
    // 读失败/未知方向按不变换诚实回落。
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(raw))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    bitmap = applyExifOrientation(bitmap, exifOrientationTransform(orientation))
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

/** 按 [ExifOrientationTransform] 旋转/翻转到新 Bitmap；中间位图及时 recycle。 */
private fun applyExifOrientation(bitmap: Bitmap, transform: ExifOrientationTransform): Bitmap {
    if (transform.isIdentity) return bitmap
    val matrix = Matrix()
    if (transform.flipHorizontal) matrix.postScale(-1f, 1f)
    if (transform.flipVertical) matrix.postScale(1f, -1f)
    if (transform.rotationDegrees != 0) matrix.postRotate(transform.rotationDegrees.toFloat())
    val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (oriented !== bitmap) bitmap.recycle()
    return oriented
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

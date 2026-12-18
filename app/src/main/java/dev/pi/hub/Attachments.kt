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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    /** 文档上传后的 hub 路径（撤回编辑/回滚编辑重挂时复用，避免重新上传；空 = 本地新选）。 */
    val hubPath: String? = null,
)

/* ---------- dispatch-r13 A-ATT：附件卡片点击去向（输入区 / 已发送 / 编辑框共用口径） ---------- */

/** 点一张附件卡片的去向：页内看图片 / 走文件下载面板 / 系统打开本地文件 / 已失效提示（绝不无反应）。 */
internal enum class AttachmentTapAction { PREVIEW_IMAGE, DOWNLOAD_SHEET, OPEN_LOCAL, EXPIRED }

/**
 * 卡片点击去向的唯一判据（纯函数，单测 [AttachmentInteractionTest] 钉住全部真值表）：
 * 图片有本地 uri ⇒ 全屏预览；有 hub 路径 ⇒ 下载/保存面板；本地 uri ⇒ 用其他应用打开/预览；都没有 ⇒ 明确提示已失效。
 */
internal fun attachmentTapAction(isImage: Boolean, uri: String?, hubPath: String?): AttachmentTapAction = when {
    isImage && !uri.isNullOrBlank() -> AttachmentTapAction.PREVIEW_IMAGE
    !hubPath.isNullOrBlank() -> AttachmentTapAction.DOWNLOAD_SHEET
    !uri.isNullOrBlank() -> AttachmentTapAction.OPEN_LOCAL
    else -> AttachmentTapAction.EXPIRED
}

internal fun pendingAttachmentTap(att: PendingAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri.toString(), att.hubPath)

internal fun messageAttachmentTap(att: MessageAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri, att.hubPath)

/* ---------- dispatch-r13 A-ATT：队列取回/回滚编辑的附件重挂（R12-1 补齐） ---------- */

internal fun PendingAttachment.toQueuedEntry(): QueuedAttachmentEntry =
    QueuedAttachmentEntry(id, uri.toString(), name, isImage, size, hubPath)

internal fun QueuedAttachmentEntry.toPendingAttachment(): PendingAttachment =
    PendingAttachment(
        id = id,
        uri = uri.takeIf { it.isNotBlank() }?.let { Uri.parse(it) } ?: Uri.EMPTY,
        name = name,
        isImage = isImage && uri.isNotBlank(),
        size = size,
        hubPath = hubPath?.takeIf { it.isNotBlank() },
    )

/** 已发送消息的附件 → 可重挂的待发件；没有 uri 也没有 hub 路径的旧附件无法重发，返回 null 跳过。 */
internal fun messageAttachmentToPending(att: MessageAttachment, id: Long): PendingAttachment? {
    val uriText = att.uri?.takeIf { it.isNotBlank() }
    val hub = att.hubPath?.takeIf { it.isNotBlank() }
    if (uriText == null && hub == null) return null
    return PendingAttachment(
        id = id,
        uri = uriText?.let { Uri.parse(it) } ?: Uri.EMPTY,
        name = att.name,
        isImage = att.isImage && uriText != null,
        size = att.size,
        hubPath = hub,
    )
}

internal fun pendingAttachmentsOf(attachments: List<MessageAttachment>): List<PendingAttachment> {
    val base = System.currentTimeMillis() % 100000
    return attachments.mapIndexedNotNull { index, att ->
        messageAttachmentToPending(att, id = base + index + 1)
    }
}

/** 取回计划里登记/尾注的附件 → 输入区待发件（id 从 [idBase] 起递增，避免与现有附件撞号）。 */
internal fun restoredPendingAttachments(
    plan: DequeuePlan,
    idBase: Long = System.currentTimeMillis() % 100000,
): List<PendingAttachment> =
    restoredQueuedAttachments(plan).mapIndexed { index, entry ->
        entry.copy(id = idBase + index + 1).toPendingAttachment()
    }

/** 合并回填附件：restored 排在当前附件之前，同 hub 路径/同本地 uri 的不重复堆两张。 */
internal fun mergePendingAttachments(
    current: List<PendingAttachment>,
    restored: List<PendingAttachment>,
): List<PendingAttachment> {
    if (restored.isEmpty()) return current
    fun keyOf(att: PendingAttachment): String =
        att.hubPath?.takeIf { it.isNotBlank() }?.let { "p:$it" } ?: "u:${att.uri}:${att.name}:${att.isImage}"
    val seen = current.map(::keyOf).toMutableSet()
    val extra = restored.filter { seen.add(keyOf(it)) }
    return extra + current
}

/** 把文档上传后的 hub 路径按顺序插回附件（非图片逐条对应 `paths`；已有 hubPath 的原样保留）。 */
internal fun attachPendingHubPaths(
    atts: List<PendingAttachment>,
    paths: List<String>,
): List<PendingAttachment> {
    if (paths.isEmpty()) return atts
    var docIndex = 0
    return atts.map { att ->
        if (att.isImage) att else {
            val hub = paths.getOrNull(docIndex)?.takeIf { it.isNotBlank() } ?: att.hubPath
            docIndex++
            if (hub.isNullOrBlank() || hub == att.hubPath) att else att.copy(hubPath = hub)
        }
    }
}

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
    isImage && imageCount >= MAX_IMAGE_ATTACHMENTS -> Strings.t("attach.reject.imageLimit")
    !isImage && size > MAX_ATTACHMENT_BYTES -> Strings.t("attach.reject.fileTooLarge", "name" to name)
    totalCount >= MAX_ATTACHMENTS -> Strings.t("attach.reject.totalLimit")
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
            ?: throw IOException(Strings.t("attach.read.unreadable"))
    }

/** 相册图片：长边压到 1568px、JPEG 82，再转 base64（pi 的 ImageContent 形状）。 */
suspend fun loadImagePayload(context: Context, uri: Uri): ImagePayload = withContext(Dispatchers.IO) {
    // 先整块读进内存再解码：部分厂商的 ContentProvider（华为相册）对同一 URI
    // 重复 openInputStream 会返回 null，而且 decodeStream 无法 seek。
    val raw = readBytes(context, uri, 64L * 1024 * 1024)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException(Strings.t("attach.read.unreadableImage"))
    var sample = 1
    val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxSide / sample > 1568) sample *= 2

    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
        ?: throw IOException(Strings.t("attach.read.undecodableImage"))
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

/**
 * 输入区 / 编辑框共用的附件卡片：缩略图（图片）或文件图标 + 文件名 + 可选移除键，整卡片可点。
 * 维持旧版输入区卡片形态（圆角块 + 名字 + 移除），但补上点击预览/下载入口。
 */
@Composable
fun AttachmentCard(
    name: String,
    uri: String?,
    isImage: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    thumbSize: Int = 40,
) {
    val context = LocalContext.current
    val colors = LocalPiColors.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri, isImage) {
        value = if (isImage && !uri.isNullOrBlank()) {
            loadThumbnail(context, Uri.parse(uri), px = maxOf(180, thumbSize * 3))
        } else null
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant)
            .clickable { onClick() }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(thumbSize.dp).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color(0xFFEDEFF3)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(thumbSize.dp),
                )
            } else {
                Icon(
                    Icons.Outlined.Description,
                    contentDescription = name,
                    modifier = Modifier.size(22.dp),
                    tint = androidx.compose.ui.graphics.Color(0xFF6B7280),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            name,
            fontSize = 11.sp,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 96.dp),
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(22.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = t("attach.remove"), tint = colors.secondary, modifier = Modifier.size(13.dp))
            }
        }
    }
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

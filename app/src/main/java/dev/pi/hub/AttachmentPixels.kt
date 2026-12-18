package dev.pi.hub

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * 附件像素处理的**纯函数**（不碰 Android / Uri / ContentResolver）：有界流式读 + EXIF 方向映射，
 * 单测见 `AttachmentPixelsTest`。
 *
 * Android 侧（`Attachments.kt`）用 `ContentResolver.openInputStream` 拿流、用 `android.media.ExifInterface`
 * 读方向 tag，再把本文件的判定结果应用到 `Bitmap` / `Matrix`；这样判定本身能在 JVM 单测里覆盖。
 */

/** 流式读取的块大小：每次最多读这么多字节，命中上限立刻抛错，绝不把整份文件先读进内存。 */
internal const val BOUNDED_READ_CHUNK_BYTES = 64 * 1024

/**
 * 从 [input] 分块读取最多 [max] 字节。超过上限立刻抛 [IOException]（文案「文件超过 …」），
 * 不先读完再判。恰好 [max] 字节算合法；EOF 提前到达按实际长度返回。
 */
internal fun readBounded(input: InputStream, max: Long): ByteArray {
    if (max < 0) throw IllegalArgumentException(Strings.t("attach.read.maxNegative", "max" to max))
    val out = ByteArrayOutputStream()
    val buf = ByteArray(BOUNDED_READ_CHUNK_BYTES)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        if (n == 0) continue
        total += n
        if (total > max) throw IOException(Strings.t("attach.read.tooLarge", "limit" to boundedLimitLabel(max)))
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun boundedLimitLabel(max: Long): String {
    val mb = 1024L * 1024
    return if (max > 0 && max % mb == 0L) "${max / mb} MB" else Strings.t("attach.read.bytes", "n" to max)
}

/**
 * EXIF 方向 [android.media.ExifInterface.TAG_ORIENTATION] 对应的位图变换。
 * 语义固定为：先按 [flipHorizontal]/[flipVertical] 对源图镜像，再顺时针旋转 [rotationDegrees] 度
 * （与 Android `Matrix.postScale` 后 `Matrix.postRotate` 的拼接顺序一致）。
 */
internal data class ExifOrientationTransform(
    val rotationDegrees: Int,
    val flipHorizontal: Boolean,
    val flipVertical: Boolean,
) {
    val isIdentity: Boolean
        get() = rotationDegrees == 0 && !flipHorizontal && !flipVertical
}

/**
 * EXIF 方向值（1..8）→ 变换；未知/异常值/1 一律不变换（诚实回落，不猜方向）。
 *
 * 5 = 转置（镜像后转 270°）、7 = 反转置（镜像后转 90°），按 EXIF 定义覆盖旋转与翻转组合。
 */
internal fun exifOrientationTransform(orientation: Int): ExifOrientationTransform = when (orientation) {
    2 -> ExifOrientationTransform(0, flipHorizontal = true, flipVertical = false)
    3 -> ExifOrientationTransform(180, flipHorizontal = false, flipVertical = false)
    4 -> ExifOrientationTransform(0, flipHorizontal = false, flipVertical = true)
    5 -> ExifOrientationTransform(270, flipHorizontal = true, flipVertical = false)
    6 -> ExifOrientationTransform(90, flipHorizontal = false, flipVertical = false)
    7 -> ExifOrientationTransform(90, flipHorizontal = true, flipVertical = false)
    8 -> ExifOrientationTransform(270, flipHorizontal = false, flipVertical = false)
    else -> ExifOrientationTransform(0, flipHorizontal = false, flipVertical = false)
}

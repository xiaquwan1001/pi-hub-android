package dev.pi.hub

/**
 * 分享摘录图片卡片的纯模型 + 统一排版规范（B-37，与网页 `pi-hub-web/model-share-card.js` 同源）。
 *
 * 意图：选中/摘录文本 → 归一化摘录 → 深色引用卡片（品牌、引号、正文、摘录日期、AI 仅供参考）
 * → 客户端按同一套排版常量生成 PNG 预览图并分享/保存。不依赖 Android / Compose，离线单测
 * `ShareCardTest`，共享夹具 `share-card-*`。
 */

internal const val SHARE_CARD_MAX_CHARS = 1200

internal data class ShareCardModel(
    val text: String,
    val date: String,
    val truncated: Boolean,
)

internal data class ShareCardLayout(
    val width: Int = 340,
    val outerPadding: Int = 12,
    val padding: Int = 24,
    val radius: Int = 18,
    val logoHeight: Int = 22,
    val quoteSize: Int = 72,
    val bodyFontSize: Int = 16,
    val bodyLineHeight: Int = 26,
    val dateFontSize: Int = 13,
    val disclaimerFontSize: Int = 11,
    val sectionGap: Int = 18,
    val dividerGap: Int = 14,
    val maxTextChars: Int = SHARE_CARD_MAX_CHARS,
    val scale: Int = 3,
    val background: String = "#101116",
    val cardBackground: String = "#1c1d23",
    val fg: String = "#f2f3f6",
    val fgDim: String = "#9a9ba3",
    val accent: String = "#4d6cff",
    val brand: String = "π pi-hub",
)

/** 摘录归一：统一换行、去行尾空白、整体 trim；空/纯空白返回 null；超长截断加 `…`。 */
internal fun shareCardExcerpt(raw: String, maxChars: Int = SHARE_CARD_MAX_CHARS): Pair<String, Boolean>? {
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        .lineSequence().joinToString("\n") { it.trimEnd() }.trim()
    if (normalized.isBlank()) return null
    val limit = if (maxChars > 0) maxChars else SHARE_CARD_MAX_CHARS
    if (normalized.length <= limit) return normalized to false
    return (normalized.take(limit).trimEnd() + "…") to true
}

/** 分享图片卡片模型；空摘录返回 null（调用方不打开预览）。 */
internal fun shareCardModel(rawText: String, dateText: String, maxChars: Int = SHARE_CARD_MAX_CHARS): ShareCardModel? {
    val excerpt = shareCardExcerpt(rawText, maxChars) ?: return null
    return ShareCardModel(
        text = excerpt.first,
        date = dateText.trim(),
        truncated = excerpt.second,
    )
}

/** 统一排版规范（Android dp 与网页 CSS px 同值；渲染器不得各自另写一套常量）。 */
internal fun shareCardLayout(): ShareCardLayout = ShareCardLayout()

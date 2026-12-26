package dev.pi.hub.shell

/**
 * TTS 文本分块（L3 纯函数，来源 pi-hub-android/Tts.kt#chunk，避开单条 4000 字符上限）。
 * 语义与旧端一致：优先在句末/换行/分号切，其次空格，再兜底硬切；空文本返回空列表。
 */
internal fun chunkTtsText(text: String, max: Int = 3200): List<String> {
    val clean = text.trim()
    if (clean.isEmpty()) return emptyList()
    val out = ArrayList<String>()
    var rest = clean
    while (rest.length > max) {
        var cut = rest.lastIndexOfAny(charArrayOf('。', '！', '？', '\n', '；', '!', '?', ';', '.'), max)
        if (cut < max / 3) cut = rest.lastIndexOf(' ', max)
        if (cut < max / 3) cut = max
        out += rest.substring(0, cut + 1).trim()
        rest = rest.substring(cut + 1)
    }
    if (rest.isNotBlank()) out += rest.trim()
    return out.filter { it.isNotEmpty() }
}

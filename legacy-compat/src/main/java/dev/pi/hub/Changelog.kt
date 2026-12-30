package dev.pi.hub

/**
 * 本机 `CHANGELOG.md` 的解析（PLAN update-settings-r1 §2.7）。
 *
 * 「关于 → 本版更新内容」必须**离线**可用，所以真源是随包打进 assets 的同一份
 * `CHANGELOG.md`（gradle 任务 `copyChangelog` 从仓根复制，生成物不进 git）。
 * 全是纯函数：不碰 Android/Compose，可在 JVM 单测里跑（[ChangelogTest]）。
 */
data class ChangelogEntry(
    val version: String,
    val date: String?,
    val title: String?,
    val items: List<String>,
)

/** 二级标题（`## v0.14.0 — 2026-12-07（versionCode 17）`）：一个版本一段。 */
private val ENTRY_HEADER = Regex("""^##\s+(.+)$""")

/** 标题行里的版本号（`v0.14.0` → `0.14.0`）；段号可以缺（`v0.2`）。 */
private val VERSION_TOKEN = Regex("""[vV]?(\d+\.\d+(?:\.\d+)?)""")

/** 标题行里的日期（`2026-12-07`）。 */
private val DATE_TOKEN = Regex("""\d{4}-\d{2}-\d{2}""")

/** 链接 `[文字](url)` → `文字`；其它 markdown 标记直接删掉（列表里是纯文本）。 */
private val MARKDOWN_LINK = Regex("""\[([^\]]*)\]\(([^)]*)\)""")

private const val MAX_NOTES_TITLE = 200
private const val MAX_NOTES_ITEMS = 12
private const val MAX_NOTES_ITEM_CHARS = 300

/**
 * 解析 `CHANGELOG.md` → 版本段（文件里的顺序，新 → 旧）。
 *
 * 段内容口径（与 PLAN §2.1 的 `items` 一致）：
 * - `- ` / `* ` 开头的行 = 一条 bullet；去掉 markdown 强调/代码标记，单条 ≤300 字符，最多 12 条；
 * - 段内第一个非 bullet 的非空行 = 标题（≤200 字符）；
 * - 段前的 `>` 说明、空行、其它标题都忽略。
 */
fun parseChangelog(text: String): List<ChangelogEntry> {
    val out = ArrayList<ChangelogEntry>()
    var version: String? = null
    var date: String? = null
    var title: String? = null
    var items = ArrayList<String>()

    fun flush() {
        val v = version ?: return
        out += ChangelogEntry(v, date, title, items.toList())
    }

    for (line in text.lineSequence()) {
        val header = ENTRY_HEADER.matchEntire(line.trimEnd())
        if (header != null) {
            flush()
            val head = header.groupValues[1].trim()
            version = VERSION_TOKEN.find(head)?.groupValues?.getOrNull(1)
            date = DATE_TOKEN.find(head)?.value
            title = null
            items = ArrayList()
            continue
        }
        if (version == null) continue
        val body = line.trim()
        if (body.isEmpty()) continue
        when {
            body.startsWith("- ") || body.startsWith("* ") -> {
                val text2 = stripMarkdownInline(body.substring(2))
                if (text2.isNotEmpty() && items.size < MAX_NOTES_ITEMS) items += text2.take(MAX_NOTES_ITEM_CHARS)
            }
            title == null -> {
                val text2 = stripMarkdownInline(body.removePrefix(">").trim())
                if (text2.isNotEmpty()) title = text2.take(MAX_NOTES_TITLE)
            }
            // 续行 = **缩进**的普通行（CHANGELOG 里长条目折两行时缩进两个空格）：拼回上一条，
            // 否则列表里会出现半句话（末尾还挂着「，」）。行首顶格的 `**小标题**` 是段内分组标题，
            // 不能拼进上一条 bullet（会把「服务器运维」粘到「检查失败也会记住时间」后面）。
            items.isNotEmpty() && line.firstOrNull()?.isWhitespace() == true -> {
                val extra = stripMarkdownInline(body)
                if (extra.isNotEmpty()) {
                    val merged = (items.last() + " " + extra).take(MAX_NOTES_ITEM_CHARS).trim()
                    items[items.size - 1] = merged
                }
            }
        }
    }
    flush()
    return out
}

/** 取某个版本的段（`v` 前缀与大小写都容忍）；找不到返回 null（不编造内容）。 */
fun notesForVersion(entries: List<ChangelogEntry>, version: String): ChangelogEntry? {
    val want = normalizeVersion(version)
    if (want.isEmpty()) return null
    return entries.firstOrNull { normalizeVersion(it.version) == want }
}

/** `v0.14.0` / `0.14.0` / ` 0.14.0 ` 视作同一版本。 */
fun normalizeVersion(raw: String): String = raw.trim().removePrefix("v").removePrefix("V").trim()

/** 去掉 markdown 强调/代码/链接标记，压成单行纯文本。 */
internal fun stripMarkdownInline(raw: String): String {
    var s = MARKDOWN_LINK.replace(raw) { it.groupValues[1] }
    s = s.replace("**", "").replace("__", "").replace("~~", "")
    s = s.replace("`", "")
    return s.replace(Regex("""\s+"""), " ").trim()
}

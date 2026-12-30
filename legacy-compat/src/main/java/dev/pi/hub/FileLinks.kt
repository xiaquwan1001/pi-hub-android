package dev.pi.hub

/**
 * 聊天文本里认出来的一个服务端文件引用（PLAN file-download-r1 §2.3）：路径 → 可点的下载 chip。
 *
 * [raw] 是原文里那一段（`file://` 前缀也算，复制路径时给用户看到的是 [path]）；
 * [path] 发给 `GET /v1/files?path=`；[name] 是末段文件名（chip 文案 + 落盘名）。
 */
data class FileRef(val raw: String, val path: String, val name: String)

/** 认得出的扩展名白名单：只有这些后缀才当文件引用，避免把 URL / 正则 / 版本号误判成路径。 */
private val FILE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "webp", "gif", "pdf", "md", "txt", "json", "csv", "log", "zip", "tar", "gz",
    "apk", "html", "css", "js", "ts", "py", "kt", "kts", "sh", "mp3", "mp4", "docx", "xlsx", "pptx",
)

/** 路径长度上限：真路径不会这么长，超了基本都是把整段代码/正则当成了路径。 */
private const val MAX_REF_LENGTH = 256

/** 文件名上限（服务端 file name 都远短于它）。 */
private const val MAX_NAME_LENGTH = 128

/**
 * 候选 token：`/abs/path.ext` 或 `file:///abs/path.ext`。
 *
 * 字符类只收路径真会出现的字符 + 非 ASCII 字母（中文目录名）：中文标点 `，。、；：（）` 与
 * `*?()[]{}` 这些正则/URL 元字符天然落在类外，于是「句子里的句号」「正则片段」都不会被吃进路径。
 * **`~/` 故意不在里面**（见 [findFileRefs]）。
 */
private val FILE_TOKEN = Regex("""(?:file://)?/[\w./+~%@\p{L}\p{N}-]+""")

/** token 末尾可能粘着的 ASCII 标点（句子标点、逗号、括号）。 */
private const val TRAILING_JUNK = ".,;:!?=#"

/**
 * 从一段聊天文本里找出可下载的文件引用（纯函数，单测 `FileLinksTest` 钉住全部判据）。
 *
 * 只认三种写法里的两种：绝对路径 `/abs/x.ext` 与 `file:///abs/x.ext`。
 * **不认 `~/x.ext`**（PLAN §2.3 给的两个选项里选的第二个）：服务端 `resolveDownloadRoot`
 * 不展开 `~`（`~/x` 会被拼成 `<cwd>/~/x`），认出来只会得到一个点了必失败的 chip，不如不认。
 * [cwd] 因此不参与判定 —— 它留在签名里是契约形状（PLAN §2.3），也提醒调用方：相对路径的解析
 * 在服务端（`session=<id>` 的 cwd），客户端手里拿到的必须是可以原样发给服务端的路径。
 *
 * 判据：去尾标点 → 非 `//` 开头 → 不含 `://` → 末段有白名单扩展名 → 按出现顺序去重。
 */
fun findFileRefs(text: String, cwd: String?): List<FileRef> {
    if (text.isBlank()) return emptyList()
    val out = ArrayList<FileRef>()
    val seen = HashSet<String>()
    for (match in FILE_TOKEN.findAll(text)) {
        // 紧贴在前面的字符说明这个词属于更长的 token：URL（`http://host/a.png` 的 `:`）、
        // 相对路径（`./a.png`、`../a.png` 的 `.`）、`~/a.png` 的 `~`、正则（`/a\.png` 的 `\`）。
        val before = text.getOrNull(match.range.first - 1)
        if (before != null && (before.isLetterOrDigit() || before in "_-./:%+~\\")) continue
        val raw = match.value.trimEnd { it in TRAILING_JUNK }
        val path = raw.removePrefix("file://")
        if (path.isEmpty() || path.startsWith("//") || path.contains("://")) continue
        if (path.length > MAX_REF_LENGTH) continue
        val name = path.substringAfterLast('/')
        if (name.isEmpty() || name.length > MAX_NAME_LENGTH) continue
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in FILE_EXTENSIONS) continue
        if (!seen.add(path)) continue
        out += FileRef(raw = raw, path = path, name = name)
    }
    return out
}

/**
 * 文件类型 → UI 图标档位（纯函数）：`image` / `text` / `archive` / `media` / `other`。
 * 认不出的扩展名一律 `other`（PDF/APK/Office 都归这里，图标用通用文件图标）。
 */
fun fileKindOf(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "webp", "gif" -> "image"
        "md", "txt", "json", "csv", "log", "html", "css", "js", "ts", "py", "kt", "kts", "sh" -> "text"
        "zip", "tar", "gz" -> "archive"
        "mp3", "mp4" -> "media"
        else -> "other"
    }
}

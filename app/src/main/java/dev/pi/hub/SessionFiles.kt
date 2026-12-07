package dev.pi.hub

/*
 * 「会话文件」域模型（PLAN file-download-r1 §2.2）：`GET /v1/files/list` 的一层列举结果。
 * 放在单独文件里而不是 Api.kt：浏览面板（FileBrowser.kt）与下载面板（FileDownload.kt/FileLinks.kt）
 * 共用这两个类型，Api.kt 只负责把 JSON 翻成它们。
 */

/** `GET /v1/files/list` 的一行（只列一层）：[rel] 相对列举根，点开文件时拼回绝对路径用。 */
data class FileEntry(
    val name: String,
    val rel: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: String?,
)

/**
 * `GET /v1/files/list` 的响应（PLAN file-download-r1 §2.2）。[root] 是绝对根（会话 cwd 或上传目录），
 * [dir] 是当前相对目录（空串 = 根），[parent] 是上一级相对路径（根处为 null），[truncated] 表示
 * 这个目录被 `limit` 截断了（服务端默认 200 条）。
 */
data class FileList(
    val root: String,
    val dir: String,
    val parent: String?,
    val entries: List<FileEntry>,
    val truncated: Boolean,
)

/**
 * 行内文件在服务端的绝对路径：`root + "/" + rel`。
 * 上传目录根没有会话可依（服务端只按会话 cwd 解析相对路径）⇒ 下载必须发绝对路径。
 */
fun FileList.absolutePathOf(entry: FileEntry): String =
    if (root.isBlank()) entry.rel else root.trimEnd('/') + "/" + entry.rel.trimStart('/')

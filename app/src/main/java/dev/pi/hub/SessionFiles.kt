package dev.pi.hub

import java.net.URLEncoder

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

/**
 * 「上级」按钮能不能点（mobile-r14 #6）：[FileList.parent] 非 null 就能回到上一级。
 * **根上才是 null**；一级子目录的 `parent` 是空串（上一级 = 根），旧代码把空串当 null
 * ⇒ 按钮永远置灰，用户回不到根。
 */
fun FileList.canGoUp(): Boolean = parent != null

/**
 * 「上级」打开哪一层（mobile-r14 #6）：直接把 [parent] 传给列举接口；空串/ null 都是根
 * （`/v1/files/list` 的 `dir` 留空 = 根）。
 */
fun FileList.upDir(): String? = parent

/**
 * `GET /v1/files/list` 的查询串（纯函数，单测 `SessionFilesTest`）：
 * [root] 非空列上传目录，否则用 [sessionId] 的会话 cwd；[dir] 空白（含空串 = 根）时不发 `dir`
 * —— 这就是「上级回根」能落地的前提。
 */
internal fun fileListQuery(
    sessionId: String?,
    root: String?,
    dir: String?,
    includeHidden: Boolean = false,
): String {
    val query = ArrayList<String>()
    if (!root.isNullOrBlank()) query += "root=" + URLEncoder.encode(root, "UTF-8")
    else if (!sessionId.isNullOrBlank()) query += "session=" + URLEncoder.encode(sessionId, "UTF-8")
    if (!dir.isNullOrBlank()) query += "dir=" + URLEncoder.encode(dir, "UTF-8")
    if (includeHidden) query += "includeHidden=1"
    return query.joinToString("&")
}

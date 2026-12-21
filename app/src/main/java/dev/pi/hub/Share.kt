package dev.pi.hub

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * 单轮分享 markdown（dual-client-align-r2 B-26 / R2-29；U12=A；跨端夹具 `share-turn-*`）。
 *
 * 与多选轮次分享（`ViewModel.kt#shareLineFor`）**逐字同格式**：`**你**: …` / `**pi**: …` / `- 工具: …`；
 * 正文空/纯空白不算内容 → 空串（不导出空轮）；其它角色跳过。
 * 与网页 `pi-hub-web/selection-model.js#shareTurnMarkdown` 同值；出口（ACTION_SEND / 下载）在渲染层。
 */
internal fun shareTurnMarkdown(role: String, text: String, toolName: String? = null): String = when (role) {
    "user" -> text.trim().takeIf { it.isNotBlank() }?.let { Strings.t("vm.share.youPrefix") + it }.orEmpty()
    "assistant" -> text.trim().takeIf { it.isNotBlank() }?.let { "**pi**: $it" }.orEmpty()
    "tool" -> Strings.t("vm.share.toolPrefix") + (toolName?.takeIf { it.isNotBlank() } ?: "tool")
    else -> ""
}

/**
 * 把导出的会话 HTML 交给其他 app 分享。
 * 文件落在 cacheDir/exports（见 res/xml/file_paths.xml），必须走 FileProvider 才能给出可读 URI。
 */
fun shareExportedHtml(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/html"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, Strings.t("share.session")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * 把生成的分享 markdown（cacheDir/share 下的 .md）交给其他 app。
 * 与 HTML 导出同一套 FileProvider，只是 MIME 换成 text/markdown。
 */
fun shareMarkdown(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, Strings.t("share.session")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

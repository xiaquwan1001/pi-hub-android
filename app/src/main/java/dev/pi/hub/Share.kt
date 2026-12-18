package dev.pi.hub

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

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

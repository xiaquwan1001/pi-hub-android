package dev.pi.hub

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * 分享文本生成的单一纯函数真源（user-todo-20261221-r4 R1；ANDROID-SHARE-DESIGN Phase 1）。
 *
 * 单轮分享、多选轮次分享、会话级分享、跨端夹具全部走这里：`**你**: …` / `**pi**: …` / `- 工具: …`；
 * 正文空/纯空白不算内容 → 跳过；其它角色跳过；工具行有 `toolArgs` 时带首行摘要，空则回落名字占位。
 */

/** 分享标题：trim、取首行、去前导 `#` 及空白；空白返回空串由调用方回落。 */
internal fun shareHeadingTitle(raw: String): String =
    raw.trim().lineSequence().firstOrNull().orEmpty().trimStart('#', ' ', '\t').trim()

/** 工具参数摘要：第一个非空行、空白折叠为单空格、超长截断加 `…`；空/空白返回 null。 */
internal fun shareToolSummary(toolArgs: String?, maxChars: Int = 80): String? {
    val line = toolArgs?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: return null
    val collapsed = line.replace(Regex("\\s+"), " ")
    if (collapsed.isBlank()) return null
    return if (collapsed.length <= maxChars) collapsed else collapsed.take(maxChars).trimEnd() + "…"
}

/** 分享内容里单条消息对应的 markdown 行；工具调用折叠成一行，其他角色跳过。 */
internal fun shareLineFor(msg: ChatMessage): String? = when (msg.role) {
    "user" -> msg.text.trim().takeIf { it.isNotBlank() }?.let { Strings.t("vm.share.youPrefix") + it }
    "assistant" -> msg.text.trim().takeIf { it.isNotBlank() }?.let { "**pi**: $it" }
    "tool" -> {
        val name = msg.toolName?.trim()?.takeIf { it.isNotBlank() } ?: "tool"
        val summary = shareToolSummary(msg.toolArgs)
        if (summary != null) {
            Strings.t("vm.share.toolLine", "name" to name, "summary" to summary)
        } else {
            Strings.t("vm.share.toolPrefix") + name
        }
    }
    else -> null
}

/** 轮次级分享：`# <标题> 摘录` + 按 `buildTurns` 顺序输出选中轮的原文。 */
internal fun buildTurnShareMarkdown(
    title: String,
    messages: List<ChatMessage>,
    selectedTurns: Set<Long>,
): String {
    val sb = StringBuilder(
        Strings.t("vm.share.excerptTitle", "title" to shareHeadingTitle(title))
    ).append("\n\n")
    buildTurns(messages).forEach { (turnKey, msgs) ->
        if (turnKey in selectedTurns) {
            msgs.mapNotNull { shareLineFor(it) }.forEach { sb.append(it).append("\n\n") }
        }
    }
    return sb.toString()
}

/**
 * 单轮分享 markdown（dual-client-align-r2 B-26 / R2-29；U12=A；跨端夹具 `share-turn-*`）。
 *
 * 委托 [shareLineFor]：`**你**: …` / `**pi**: …` / `- 工具: …`；正文空/纯空白不算内容 → 空串。
 * 与网页 `pi-hub-web/selection-model.js#shareTurnMarkdown` 同值；出口（ACTION_SEND / 下载）在渲染层。
 */
internal fun shareTurnMarkdown(role: String, text: String, toolName: String? = null): String =
    shareLineFor(ChatMessage(key = 0L, role = role, text = text, toolName = toolName)).orEmpty()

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

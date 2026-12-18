package dev.pi.hub

/**
 * pi 内置斜杠命令（`/model`、`/compact`…）在安卓端的解析层。
 *
 * 命令表由服务端 `GET /v1/commands` 合并下发（`source == "builtin"`），命令本身走
 * `POST /v1/sessions/:id/command` 执行 —— **不是**发给模型的普通消息。
 * 纯函数，无 Android / 网络依赖（单测 `NativeSlashTest`），与网页 `web/model.js` 的
 * `parseNativeSlash` / `slashCandidates` / `nativeHelpText` 同口径。
 */
data class NativeSlash(val name: String, val args: String, val cmd: SlashCommand)

internal const val NATIVE_SOURCE = "builtin"

/** 去空白后以 `/` 开头、首 token 命中 builtin 的 name/alias → [NativeSlash]；否则 null（走原 prompt）。 */
fun parseNativeSlash(text: String, commands: List<SlashCommand>): NativeSlash? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("/")) return null
    val tokens = trimmed.split(WHITESPACE)
    val name = tokens.first().removePrefix("/").lowercase()
    if (name.isEmpty()) return null
    val cmd = commands.firstOrNull { c ->
        c.source == NATIVE_SOURCE &&
            (c.name.lowercase() == name || c.aliases.any { it.lowercase() == name })
    } ?: return null
    return NativeSlash(name = cmd.name, args = tokens.drop(1).joinToString(" "), cmd = cmd)
}

/** 输入框候选：只列可执行的命令（`supported == false` 的 builtin 不占候选位）。 */
fun slashCandidates(commands: List<SlashCommand>, query: String?, limit: Int = 8): List<SlashCommand> {
    if (query == null) return emptyList()
    return commands
        .filter { it.supported }
        .filter { it.name.startsWith(query, ignoreCase = true) }
        .take(limit)
}

/** 候选右侧来源角标：builtin → 「内置」，其余沿用服务端 source。 */
fun nativeSourceLabel(source: String?): String = if (source == NATIVE_SOURCE) Strings.t("slash.source.builtin") else (source ?: "")

/** `/help` 的本地渲染（命令表来自缓存，不发请求）。 */
fun nativeHelpText(commands: List<SlashCommand>): String {
    val rows = commands.filter { it.source == NATIVE_SOURCE && it.supported }
    if (rows.isEmpty()) return Strings.t("slash.noBuiltinTable")
    val lines = rows.map { cmd -> "${cmd.usage ?: "/${cmd.name}"} — ${cmd.description.orEmpty()}".trim() }
    return (listOf(Strings.t("slash.builtinHeader")) + lines).joinToString("\n")
}

/**
 * `/model` 无参的返回 → 一条可读摘要：`当前模型 X；可用 8 个：a、b、c、d…`。
 * [message] 是服务端写好的「当前模型 X」，这里只补清单（不改措辞）；清单按 [maxItems] 截断
 * （横幅一行放不下 8 个模型别名），末尾 `…` 表示还有。网页 `nativeModelListText` 同口径。
 */
fun nativeModelListText(message: String?, models: List<String>, maxItems: Int = 4): String {
    val head = message?.trim().orEmpty().ifEmpty { Strings.t("slash.noModelSelected") }
    val items = models.map { it.trim() }.filter { it.isNotEmpty() }
    if (items.isEmpty()) return head
    val cap = if (maxItems > 0) maxItems else items.size
    val shown = items.take(cap).joinToString("、")
    val more = if (items.size > cap) "…" else ""
    return Strings.t("slash.modelList", "head" to head, "n" to items.size, "items" to shown, "more" to more)
}

private val WHITESPACE = Regex("\\s+")

package dev.pi.hub

/**
 * pi 内置命令（`/model`、`/compact`…）与插件命令（`source == "extension"`，如 `/auto on`）在安卓端的解析层。
 *
 * 命令表由服务端 `GET /v1/commands` 合并下发（builtin 在前，extension 在后），命令本身走
 * `POST /v1/sessions/:id/command` 执行 —— **不是**发给模型的普通消息。
 * 纯函数，无 Android / 网络依赖（单测 `NativeSlashTest`），与网页 `pi-hub-web/model-update.js` 的
 * `slashCommandName` / `slashNameMatches` / `parseNativeSlash` / `nativeSlashRoute` / `slashCandidates` /
 * `slashArgumentCandidates` / `slashCompletionAt` 同口径（web 侧为 canonical 规则源）。
 */
data class NativeSlash(val name: String, val args: String, val cmd: SlashCommand)

internal const val NATIVE_SOURCE = "builtin"
internal const val EXTENSION_SOURCE = "extension"

/** 命令名归一（canonical 同 web `slashCommandName`）：去前导 `/`（可多个）并小写。 */
internal fun slashCommandName(cmd: SlashCommand?): String =
    cmd?.name.orEmpty().replace(Regex("^/+"), "").lowercase()

/** 名字命中判据（canonical 同 web `slashNameMatches`）：归一后命令名相等，或 aliases 中任一项小写相等。 */
internal fun slashNameMatches(cmd: SlashCommand?, name: String): Boolean {
    if (slashCommandName(cmd) == name) return true
    return cmd?.aliases?.any { it.lowercase() == name } == true
}

/** 去空白后以 `/` 开头、首 token 命中 builtin 或 extension 的 name/alias → [NativeSlash]；否则 null（走原 prompt）。 */
fun parseNativeSlash(text: String, commands: List<SlashCommand>): NativeSlash? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("/")) return null
    val tokens = trimmed.split(WHITESPACE)
    if (tokens.isEmpty()) return null
    val name = tokens.first().substring(1).lowercase()
    if (name.isEmpty()) return null
    // builtin 优先于 extension（同 web parseNativeSlash：先 find builtin 再 find extension）。
    val find: (String) -> SlashCommand? = { source ->
        commands.firstOrNull { c -> c.source == source && slashNameMatches(c, name) }
    }
    val cmd = find(NATIVE_SOURCE) ?: find(EXTENSION_SOURCE) ?: return null
    return NativeSlash(name = slashCommandName(cmd), args = tokens.drop(1).joinToString(" "), cmd = cmd)
}

enum class NativeSlashRouteKind { COMMAND, UNSUPPORTED }

data class NativeSlashRoute(val kind: NativeSlashRouteKind, val parsed: NativeSlash)

/** 路由决策（同 web `nativeSlashRoute`）：null = 走原 `/prompt`；否则 kind 区分可执行/仅终端可执行。 */
fun nativeSlashRoute(text: String, commands: List<SlashCommand>): NativeSlashRoute? {
    val parsed = parseNativeSlash(text, commands) ?: return null
    return NativeSlashRoute(
        kind = if (parsed.cmd.supported == false) NativeSlashRouteKind.UNSUPPORTED else NativeSlashRouteKind.COMMAND,
        parsed = parsed,
    )
}

/**
 * 输入框候选（同 web `slashCandidates`）：子串匹配（非仅前缀）、`supported !== false`（缺省视为可用）、
 * 保持服务端顺序并按 [limit] 截断。`query == null` 同 web 视作空串（全部候选）。
 */
fun slashCandidates(commands: List<SlashCommand>, query: String?, limit: Int = 8): List<SlashCommand> {
    val q = (query ?: "").lowercase()
    return commands
        .filter { it.supported != false }
        .filter { slashCommandName(it).contains(q) }
        .take(limit)
}

data class SlashArgumentCandidate(
    val command: String,
    val value: String,
    val description: String = "",
    val source: String? = null,
)

/**
 * 参数/子命令候选（同 web `slashArgumentCandidates`）：消费 `/v1/commands` 的 `subcommands` 字段。
 * 前缀匹配、大小写不敏感、去重；缺字段 / 非数组 / 坏条目（空白、含空白、值空）跳过，不抛错。
 */
fun slashArgumentCandidates(cmd: SlashCommand?, prefix: String = "", limit: Int = 8): List<SlashArgumentCandidate> {
    val q = prefix.lowercase()
    val cap = if (limit > 0) limit else 8
    val raw = cmd?.subcommands ?: return emptyList()
    val out = ArrayList<SlashArgumentCandidate>()
    val seen = HashSet<String>()
    for (item in raw) {
        val clean = item.value.trim()
        if (clean.isEmpty() || clean.any { it.isWhitespace() }) continue
        val key = clean.lowercase()
        if (q.isNotEmpty() && !key.startsWith(q)) continue
        if (!seen.add(key)) continue
        out += SlashArgumentCandidate(
            command = slashCommandName(cmd),
            value = clean,
            description = item.description,
            source = cmd.source,
        )
        if (out.size >= cap) break
    }
    return out
}

sealed class SlashCompletion {
    abstract val from: Int
    abstract val to: Int
    data class Command(val needle: String, override val from: Int, override val to: Int) : SlashCompletion()
    data class Argument(
        val command: String,
        val cmd: SlashCommand,
        val prefix: String,
        override val from: Int,
        override val to: Int,
    ) : SlashCompletion()
}

private val SLASH_COMMAND_RE = Regex("(^|\\s)/([A-Za-z0-9_:.-]*)$")
private val SLASH_ARGUMENT_RE = Regex("(^|\\s)/([A-Za-z0-9_:.-]+)[ \\t]+([^\\s]*)$")

/**
 * 光标前的补全上下文（同 web `slashCompletionAt`）：命令名只认行首或空白后的 `/`；
 * 参数上下文只认「命令名 + 空白 + 第一个参数前缀」，已进入后续参数（`/auto on more`）不再弹。
 */
fun slashCompletionAt(text: String, caret: Int, commands: List<SlashCommand>): SlashCompletion? {
    val pos = caret.coerceIn(0, text.length)
    val head = text.substring(0, pos)
    SLASH_COMMAND_RE.find(head)?.let { m ->
        val needle = m.groupValues[2]
        return SlashCompletion.Command(needle = needle, from = pos - needle.length - 1, to = pos)
    }
    val argMatch = SLASH_ARGUMENT_RE.find(head) ?: return null
    val name = argMatch.groupValues[2].lowercase()
    val cmd = commands.firstOrNull { c ->
        (c.source == NATIVE_SOURCE || c.source == EXTENSION_SOURCE) && slashNameMatches(c, name)
    } ?: return null
    val prefix = argMatch.groupValues[3]
    return SlashCompletion.Argument(
        command = slashCommandName(cmd),
        cmd = cmd,
        prefix = prefix,
        from = pos - prefix.length,
        to = pos,
    )
}

/** 候选右侧来源角标：builtin → 「内置」，其余沿用服务端 source。 */
fun nativeSourceLabel(source: String?): String = if (source == NATIVE_SOURCE) Strings.t("slash.source.builtin") else (source ?: "")

/** `/help` 的本地渲染（命令表来自缓存，不发请求）。 */
fun nativeHelpText(commands: List<SlashCommand>): String {
    val rows = commands.filter { it.source == NATIVE_SOURCE && it.supported != false }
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

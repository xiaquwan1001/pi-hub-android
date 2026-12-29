package dev.pi.hub

data class SessionStats(
    val turns: Int = 0,
    val llmCalls: Int = 0,
    val input: Long = 0,
    val output: Long = 0,
    val cacheRead: Long = 0,
    val cacheWrite: Long = 0,
    val totalTokens: Long = 0,
    val costUsd: Double = 0.0,
    val cacheHitRate: Double = 0.0,
    val avgTokensPerSecond: Double = 0.0,
    val avgOutputPerTurn: Double = 0.0,
    val model: ModelInfo? = null,
    val provider: String? = null,
) {
    val hasData: Boolean get() = llmCalls > 0
}

fun computeStats(messages: List<ChatMessage>, models: List<ModelInfo>): SessionStats {
    val assistants = messages.filter { it.role == "assistant" && it.usage != null }
    if (assistants.isEmpty()) {
        return SessionStats(turns = messages.count { it.role == "user" })
    }
    var input = 0L
    var output = 0L
    var cacheRead = 0L
    var cacheWrite = 0L
    var total = 0L
    var cost = 0.0
    var duration = 0L
    var calls = 0
    assistants.forEach { msg ->
        val u = msg.usage ?: return@forEach
        input += u.input
        output += u.output
        cacheRead += u.cacheRead
        cacheWrite += u.cacheWrite
        total += if (u.totalTokens > 0) u.totalTokens else u.input + u.output + u.cacheRead + u.cacheWrite
        cost += u.costUsd
        val d = msg.durationMs ?: 0L
        if (d > 0 && u.output > 0) {
            duration += d
            calls += 1
        }
    }
    val lastModelId = assistants.lastOrNull { it.model != null }?.model
    val model = models.firstOrNull { lastModelId != null && it.id == lastModelId }
    val pricing = model?.cost
    if (cost <= 0.0 && pricing != null) {
        cost = input * pricing.input / 1e6 +
            output * pricing.output / 1e6 +
            cacheRead * pricing.cacheRead / 1e6 +
            cacheWrite * pricing.cacheWrite / 1e6
    }
    val denom = input + cacheRead + cacheWrite
    val turns = messages.count { it.role == "user" }.coerceAtLeast(1)
    return SessionStats(
        turns = turns,
        llmCalls = assistants.size,
        input = input,
        output = output,
        cacheRead = cacheRead,
        cacheWrite = cacheWrite,
        totalTokens = total,
        costUsd = cost,
        cacheHitRate = if (denom <= 0) 0.0 else cacheRead.toDouble() / denom,
        avgTokensPerSecond = if (duration <= 0) 0.0 else output * 1000.0 / duration,
        avgOutputPerTurn = output.toDouble() / turns,
        model = model,
        provider = model?.provider ?: assistants.lastOrNull()?.provider,
    )
}

/** token 数 → `1.60M` / `160.0k` / `980`。
 *
 * dual-client-align-r2 B-24 / U11=A：`k` 阈值统一成 web 的 1000（旧安卓是 10_000 ⇒ 同一数字两端不一样）。
 * M 保留两位（`1.00M`），与 web `model-format.js#formatTokens` 逐值一致（夹具 `format-tokens-*`）。
 */
fun formatTokens(n: Long): String = when {
    n >= 1_000_000 -> String.format("%.2fM", n / 1_000_000.0)
    n >= 1_000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}

/**
 * 上下文窗口档位 → `1M` / `200k` / `980`（每轮用量行 `216.2k/1M` 的分母）。
 *
 * 与 [formatTokens] 的 `1.00M` 不同：窗口是**档位**不是测量值（B-24 / U11=A，与 web
 * `model-format.js#formatContextWindow` 同值；夹具 `format-context-window-1m`）。非正值 → 空串。
 */
internal fun formatContextWindow(n: Long): String {
    if (n <= 0L) return ""
    if (n >= 1_000_000L) {
        return if (n % 1_000_000L == 0L) "${n / 1_000_000L}M" else formatDecimal(n / 1_000_000.0, 1) + "M"
    }
    if (n >= 1000L) {
        return if (n % 1000L == 0L) "${n / 1000L}k" else formatDecimal(n / 1000.0, 1) + "k"
    }
    return n.toString()
}

/**
 * 每轮用量行里的耗时：一律秒（`3.7s`；>=60s 走 `1m05s`）。
 *
 * 与 web `model-format.js#formatTurnSeconds` 同口径：null / 负数 → 空串（不编造 `0.0s`）。
 */
internal fun formatTurnSeconds(ms: Long?): String {
    if (ms == null || ms < 0L) return ""
    if (ms < 60_000L) return formatDecimal(ms / 1000.0, 1) + "s"
    val seconds = Math.round((ms % 60_000L) / 1000.0)
    return "${ms / 60_000L}m${seconds.toString().padStart(2, '0')}s"
}

/** 统一字段表的一行（B-24 每轮用量行 / B-33 用量统计弹层共用形状：`field` + `value`）。 */
internal data class MetricRow(val field: String, val value: String)

/** 用量统计字段表的输入（跨端夹具 `usage-stat-rows-*` 的输入形状；可缺字段：null = 这一段不画）。 */
internal data class UsageStatInput(
    val contextUsage: UsageContextInput? = null,
    val model: String? = null,
    val tokens: UsageTokenCounts = UsageTokenCounts(),
    val totalMessages: Int? = null,
    val toolCalls: Int? = null,
    val thinkingBlocks: Int? = null,
    val userMessages: Int? = null,
    val cost: Double? = null,
    val tokensPerSecond: Double? = null,
    val cacheHitRate: Double? = null,
)

/** 用量统计的上下文段（`percent` 是 0–100，与 `/v1/sessions/:id/stats` 同单位）。 */
internal data class UsageContextInput(
    val percent: Double? = null,
    val tokens: Long? = null,
    val contextWindow: Long? = null,
)

/** 用量统计的 token 段（服务端缺一段时该字段为 null，行就不出现）。 */
internal data class UsageTokenCounts(
    val input: Long? = null,
    val cacheRead: Long? = null,
    val output: Long? = null,
    val total: Long? = null,
)

/** 服务端 `/stats` → [UsageStatInput]（模型名不在 /stats 里，由调用方传）。
 *
 * `RemoteStats` 的非空字段（`totalMessages` / `costUsd` 缺省 0）在这里转成「0 即不画行」：
 * 与 web 在字段缺席时不画行同一个可观测结果。
 */
internal fun RemoteStats.toUsageStatInput(model: String? = null): UsageStatInput {
    val t = tokens
    return UsageStatInput(
        contextUsage = contextUsage?.let {
            UsageContextInput(percent = it.percent, tokens = it.tokens, contextWindow = it.contextWindow)
        },
        model = model,
        tokens = if (t == null) {
            UsageTokenCounts()
        } else {
            UsageTokenCounts(input = t.input, cacheRead = t.cacheRead, output = t.output, total = t.totalTokens)
        },
        totalMessages = totalMessages.takeIf { it > 0 },
        toolCalls = toolCalls.takeIf { it > 0 },
        thinkingBlocks = thinkingBlocks.takeIf { it > 0 },
        userMessages = userMessages.takeIf { it > 0 },
        cost = costUsd.takeIf { it > 0.0 },
        tokensPerSecond = tokensPerSecond,
        cacheHitRate = cacheHitRate,
    )
}

/**
 * 用量统计弹层字段表（dual-client-align-r2 B-33 / R2-42；R-6）。
 *
 * 顺序：`context → model → tokensInput → tokensCacheRead → tokensOutput → tokensTotal → messages →
 * toolThinking → userMessages → cost → speed → cacheHit`，缺数据的字段不出现。
 * 上下文合并为一行（已用 tokens/上下文窗口总量）；`toolThinking` = toolCalls + thinkingBlocks。
 * 数字口径与 B-24 同源（[formatTokens] / [formatContextWindow] / [formatPercent] / [formatCost]），
 * 与 web `model-format.js#usageStatRows` 同值（夹具 `usage-stat-rows-*`）。
 */
internal fun usageStatRows(stats: UsageStatInput?): List<MetricRow> {
    if (stats == null) return emptyList()
    val rows = ArrayList<MetricRow>(12)
    val ctx = stats.contextUsage
    val ctxTokens = ctx?.tokens ?: stats.tokens.total
    val win = ctx?.contextWindow?.let { formatContextWindow(it) } ?: ""
    when {
        ctxTokens != null && win.isNotEmpty() -> rows += MetricRow("context", "${formatTokens(ctxTokens)}/$win")
        ctxTokens != null -> rows += MetricRow("context", formatTokens(ctxTokens))
        win.isNotEmpty() -> rows += MetricRow("context", win)
    }
    stats.model?.trim()?.takeIf { it.isNotEmpty() }?.let { rows += MetricRow("model", it) }
    stats.tokens.input?.let { rows += MetricRow("tokensInput", formatTokens(it)) }
    stats.tokens.cacheRead?.let { rows += MetricRow("tokensCacheRead", formatTokens(it)) }
    stats.tokens.output?.let { rows += MetricRow("tokensOutput", formatTokens(it)) }
    stats.tokens.total?.let { rows += MetricRow("tokensTotal", formatTokens(it)) }
    stats.totalMessages?.let { rows += MetricRow("messages", it.toString()) }
    if (stats.toolCalls != null || stats.thinkingBlocks != null) {
        rows += MetricRow("toolThinking", ((stats.toolCalls ?: 0) + (stats.thinkingBlocks ?: 0)).toString())
    }
    stats.userMessages?.let { rows += MetricRow("userMessages", it.toString()) }
    stats.cost?.takeIf { it > 0.0 }?.let { rows += MetricRow("cost", formatCost(it, 3)) }
    stats.tokensPerSecond?.takeIf { it > 0.0 }?.let { rows += MetricRow("speed", formatDecimal(it, 1) + " tok/s") }
    stats.cacheHitRate?.takeIf { it >= 0.0 }?.let { rows += MetricRow("cacheHit", formatPercent(it, 1)) }
    return rows
}

/** 用量统计弹层的动作去向（B-33 / R2-43）：点每轮用量 = 打开统计弹层并定位本轮（与 web 同值）。 */
internal data class UsageActionTarget(val open: String, val focus: String)

internal fun usageActionTarget(): UsageActionTarget = UsageActionTarget("usage-dialog", "current-turn")

fun formatUsd(v: Double): String = when {
    v <= 0.0 -> "$0.00"
    v < 0.01 -> String.format("\$%.4f", v)
    else -> String.format("\$%.3f", v)
}

fun formatPrice(v: Double): String = when {
    v <= 0.0 -> "0"
    v < 0.1 -> String.format("%.2f", v)
    else -> String.format("%.1f", v)
}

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

fun formatTokens(n: Long): String = when {
    n >= 1_000_000 -> String.format("%.2fM", n / 1_000_000.0)
    n >= 10_000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}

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

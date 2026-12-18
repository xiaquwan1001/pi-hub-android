package dev.pi.hub

/**
 * 「回答末尾的快捷操作行」（PLAN mobile-r12 F1，对标 DeepSeek App）：不再等长按，每轮回答落定后
 * 在正文下方自动挂一行图标键（复制 / 转发 / 朗读 / 用量 / 分叉 / 回滚编辑）。
 *
 * 落点由纯函数 [turnTails] 算：**一轮最后一条有正文的 assistant** 才是宿主，正在流式的那条不挂
 * （回答还没落定，按键会点到一个半成品上）。
 */
internal data class TurnTail(
    /** 宿主回答（操作行挂在它下面）。 */
    val reply: ChatMessage,
    /** 该轮的 user 消息（「回滚编辑」的目标；没有就是这一轮是会话首条 assistant）。 */
    val userMsg: ChatMessage?,
) {
    /** 回滚编辑只能落在带 `entryId` 的 user 消息上（服务端按 entryId 分叉）。 */
    val rollbackEntryId: String?
        get() = userMsg?.entryId?.trim()?.takeIf { it.isNotEmpty() }
}

/** 回答 key → 该轮尾部信息（只有「轮内最后一条有正文的回答，且没在流式」才进表）。 */
internal fun turnTails(messages: List<ChatMessage>, streaming: Boolean): Map<Long, TurnTail> {
    val out = LinkedHashMap<Long, TurnTail>()
    val lastKey = messages.lastOrNull()?.key
    buildTurns(messages).forEach { (_, msgs) ->
        val user = msgs.firstOrNull { it.role == "user" }
        val reply = msgs.lastOrNull { it.role == "assistant" && it.text.isNotBlank() } ?: return@forEach
        // 正在写的这条（会话尾部）不挂操作行：正文还会变长，按键没有稳定落点。
        if (streaming && reply.key == lastKey) return@forEach
        out[reply.key] = TurnTail(reply = reply, userMsg = user)
    }
    return out
}

/**
 * 回答末尾那行用量标识（本轮口径，不是会话累计，mobile-r14 #7）：
 * `缓存命中 98.2% · 本轮上下文 10.0k/200.0k · 速率 100.0 tok/s`。
 *
 * 与网页 `turnUsageText` 的字段名/小数位一致：命中率 1 位小数（用户口径：以前取整到 100% 不等于
 * 全命中）、窗口已知时给 `prompt/window`、否则只给 `prompt`。缺数据（老服务器没给 usage / 没有耗时）
 * 对应字段不出现，UI 不显示也不报错。
 */
internal data class TurnUsageChips(
    val cacheHit: String? = null,
    val context: String? = null,
    val speed: String? = null,
) {
    val isEmpty: Boolean get() = cacheHit == null && context == null && speed == null
    val label: String get() = listOfNotNull(cacheHit, context, speed).joinToString(" · ")
}

internal fun turnUsageChips(usage: UsageInfo?, durationMs: Long?, contextWindow: Long = 0L): TurnUsageChips {
    if (usage == null) return TurnUsageChips()
    // 本轮喂进去的上下文 = 新输入 + 缓存读 + 缓存写（与 UsageInfo.cacheHitRate 的分母同源）。
    val prompt = usage.input + usage.cacheRead + usage.cacheWrite
    val cacheHit = if (prompt > 0) {
        Strings.t("turn.cacheHit") + formatPercent(usage.cacheHitRate, 1)
    } else {
        null
    }
    val context = when {
        prompt <= 0 -> null
        contextWindow > 0 -> Strings.t("turn.context") + formatTokens(prompt) + "/" + formatTokens(contextWindow)
        else -> Strings.t("turn.context") + formatTokens(prompt)
    }
    val ms = durationMs ?: 0L
    val speed = if (ms > 0 && usage.output > 0) {
        Strings.t("turn.speed") + formatDecimal(usage.output * 1000.0 / ms, 1) + " tok/s"
    } else {
        null
    }
    return TurnUsageChips(cacheHit = cacheHit, context = context, speed = speed)
}

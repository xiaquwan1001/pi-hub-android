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
    /** 回滚编辑只能落在带 `entryId` 的 user 消息上（同会话 `/tree <entryId>` 换叶，旧分支保留）。 */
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
 * 回答末尾快捷行的共享 icon 表（user-todo-20261220-r2 N5 / X24）：`act → icon 语义名`，固定 5 项
 * （copy → content-copy、speak → volume-up、usage → query-stats、fork → call-split、rewind → edit）。
 *
 * 与网页 `pi-hub-web/message-icons.js#TURN_ACTION_ICONS` 同序同值；android 端的 `forward`（share）
 * 是端适配额外键（D-N5-1），不进共享表。UI 接线见 `Ui.kt#ReplyQuickActions`。
 */
internal const val TURN_ACTION_ICON_KEYS: String =
    "copy=content-copy,speak=volume-up,usage=query-stats,fork=call-split,rewind=edit"

/** 共享 5 键的 icon 语义名表（顺序固定；双端测试钉住同序同值）。 */
internal fun turnActionIconKeys(): List<Pair<String, String>> =
    TURN_ACTION_ICON_KEYS.split(",").map { entry ->
        val (act, icon) = entry.split("=")
        act to icon
    }

/**
 * 回答末尾那行用量标识（本轮口径，不是会话累计，mobile-r14 #7）：
 * `缓存命中 98.2% · 本轮上下文 10.0k/200.0k · 速率 100.0 tok/s`。
 *
 * 与网页 `turnUsageText` 的字段名/小数位一致：命中率 1 位小数（用户口径：以前取整到 100% 不等于
 * 全命中）、窗口已知时给 `prompt/window`（B-24 / U11=A：窗口走 [formatContextWindow] 档位 `200k`/`1M`，
 * 不是测量值 `200.0k`）、否则只给 `prompt`。缺数据（老服务器没给 usage / 没有耗时）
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
        contextWindow > 0 -> Strings.t("turn.context") + formatTokens(prompt) + "/" + formatContextWindow(contextWindow)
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

/**
 * 生成中状态文案的判定结果（dual-client-align-r2 B-25 / R2-27；R-6）。
 *
 * `key` 是 i18n 键（`ui.generatingTokens` 带 `tokens` / `ui.generatingWaiting`），**不是本地化串**：
 * 两端夹具按 key 对账，渲染层自己 `Strings.t(key, "tokens" to tokens)`。
 */
internal data class GeneratingLabel(val key: String, val tokens: String? = null)

/** 生成中状态文案的输入（跨端夹具 `generating-label-*` 的输入形状 `{totalTokens}`）。 */
internal data class GeneratingLabelInput(val totalTokens: Long? = null)

/**
 * 「生成中」那一行的文案键（r12 U-3：**含 0 不画 0**）。
 *
 * `totalTokens > 0` ⇒ `ui.generatingTokens`（`tokens = formatTokens(n)`）；0 / null ⇒ `ui.generatingWaiting`。
 * 与网页 `pi-hub-web/model-view.js#generatingLabel` 同值。
 *
 * 为何把参数包成 [GeneratingLabelInput]：`Ui.kt` 旧定义 `generatingLabel(usageTotal: Long?): String`
 * 在同一个包里，同名同参会在 Kotlin 里 conflicting overloads（本轮 an1 不改 Ui.kt）⇒ 参数类型错开，
 * 旧定义由 an2 删掉并改调本函数（见 `.pi/plans/dual-client-align-r2/LANE-an1.md` 待接清单）。
 */
internal fun generatingLabel(input: GeneratingLabelInput): GeneratingLabel {
    val n = input.totalTokens ?: 0L
    return if (n > 0L) GeneratingLabel("ui.generatingTokens", formatTokens(n)) else GeneratingLabel("ui.generatingWaiting")
}

/**
 * 每轮用量行的统一字段表（dual-client-align-r2 B-24 / R2-26；U11=A）。
 *
 * 顺序：`model → duration → cacheHit → context → speed → cost`，**缺数据的字段不出现**（不编数字）。
 * 与网页 `pi-hub-web/model-format.js#turnUsageLine` 同一套算式/四舍五入口径，只是不拼本地化标签
 * （两端逐值对账用；跨端夹具 `turn-usage-line-*`）。
 *
 * - `cacheHit`/`context` 只在 `prompt = input + cacheRead + cacheWrite > 0` 时才出现；
 * - `speed` 要 `output > 0` 且时长 `> 0`；`cost` 要 `usage.costUsd > 0`（0 = 没拿到费用，不画 `$0.000`）。
 */
internal fun turnUsageLine(
    model: String? = null,
    usage: UsageInfo? = null,
    durationMs: Long? = null,
    contextWindow: Long? = null,
): List<MetricRow> {
    val rows = ArrayList<MetricRow>(6)
    fun push(field: String, value: String?) {
        if (!value.isNullOrEmpty()) rows += MetricRow(field, value)
    }
    push("model", model?.trim())
    push("duration", formatTurnSeconds(durationMs))
    if (usage != null) {
        val prompt = usage.input + usage.cacheRead + usage.cacheWrite
        if (prompt > 0) {
            push("cacheHit", formatPercent(usage.cacheRead.toDouble() / prompt, 1))
            val win = formatContextWindow(contextWindow ?: 0L)
            push("context", formatTokens(prompt) + if (win.isEmpty()) "" else "/$win")
        }
        val ms = durationMs ?: 0L
        if (usage.output > 0 && ms > 0) {
            push("speed", formatDecimal(usage.output * 1000.0 / ms, 1) + " tok/s")
        }
        if (usage.costUsd > 0.0) push("cost", formatCost(usage.costUsd, 3))
    }
    return rows
}

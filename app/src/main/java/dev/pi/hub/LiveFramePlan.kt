package dev.pi.hub

/*
 * SSE 文本类实时帧落进 `messages` 的**纯 reducer**（P1；单测 `LiveFramePlanTest`，无 Android 依赖）。
 *
 * 为什么要有它：`applyEvent` 以前对文本三帧（`text_delta`/`text_end`/`assistant_message`）一律走
 * `messages.indexOfLast { it.role == "assistant" }` / `lastOrNull { ... && streaming }`，**完全不看身份**：
 * - hub 重启 / 会话对象重建后旧游标回放（R1）或 attach 侧文件重读重发（R2）来的 `assistant_start`
 *   在「最后一条不是 streaming assistant」时**无条件新建**一条 item，随后 `text_end` +
 *   `assistant_message` 把同一段正文填进新 item ⇒ 界面上同一段正文出现两遍；
 * - `assistant_message` 的追加分支只在「列表里一条 assistant 都没有」时触发，一旦触发就没有任何去重。
 *
 * 口径（PLAN android-sse-dedup-r1 §1 P1 冻结）：
 * - 去重键优先 `(turnIndex, messageIndex)`：服务端 live（`pi-session.mjs` / `attached-session.mjs`）与
 *   历史（`sessions-index.mjs`）发的是同一把 key，客户端历史解析也回填进 [ChatMessage]；
 * - 帧没有完整身份键（老服务端）才退到「最后一条 assistant」（保持老行为，老服务端不乱套）；
 * - `text_end`/`thinking_end` 是**覆盖**（整块文本）语义，不是 append：多文本块消息就靠最后一次覆盖收口，
 *   改成 append 会把块拼成两遍（截断变成重复）；
 * - 「同正文」只当**身份补不上**时的兜底（见 [liveTargetIndex] / [absorbBlankPlaceholder]），而且只认
 *   **没有身份字段**的旧条目 —— 有身份的条目正文相同也不合并，真·重复回答不会被吞。
 */

/** 文本类实时帧的类型（线上 `type` 字段；其余帧不走本 reducer）。 */
internal enum class LiveFrameType(val wire: String) {
    AssistantStart("assistant_start"),
    TextDelta("text_delta"),
    ThinkingDelta("thinking_delta"),
    TextEnd("text_end"),
    ThinkingEnd("thinking_end"),
    AssistantMessage("assistant_message"),
}

/** 线上帧类型名 → [LiveFrameType]；与文本无关的帧 ⇒ null（调用方走别的分支）。 */
internal fun liveFrameTypeOf(wire: String): LiveFrameType? =
    LiveFrameType.entries.firstOrNull { it.wire == wire }

/**
 * 一帧文本类实时帧（纯数据，JSONObject 解析留在调用方：JVM 单测里 org.json 是桩）。
 *
 * [streaming] = 这一帧应用后目标消息应处的流式状态：`assistant_message` 传 false（定稿），其余 true。
 */
internal data class LiveFrame(
    val type: LiveFrameType,
    val turnIndex: Int? = null,
    val messageIndex: Int? = null,
    val entryId: String? = null,
    /** 块正文（`text_end`/`thinking_end`，`thinking_end` 的思考正文与线上同形走这个字段）/ `assistant_message` 正文。 */
    val text: String = "",
    val delta: String = "",
    /** `assistant_message.thinking`（思考正文）。 */
    val thinking: String = "",
    val usage: UsageInfo? = null,
    val model: String? = null,
    val provider: String? = null,
    val durationMs: Long? = null,
    /** `assistant_message.stopReason`（R5）：收尾状态；null = 旧服务端/未知。 */
    val stopReason: String? = null,
    /** `assistant_message.errorMessage`（R5 additive）：上游错误原文；null = 无/旧服务端。 */
    val errorMessage: String? = null,
    val streaming: Boolean = true,
)

/** 一帧落了什么：新增一条 / 就地更新 / 整段覆盖（`text_end`/`thinking_end`）/ 没动。 */
internal enum class LiveOutcome { Added, Updated, Replaced, Unchanged }

/**
 * [planLiveFrame] 的结果：[messages] 是应用后的完整列表（`===` 入参 = 一字节没动，调用方不必落状态），
 * [targetKey] 是这一帧落到的 assistant 消息 key（null = 既没命中也没新建）。
 */
internal data class LivePlan(
    val messages: List<ChatMessage>,
    val outcome: LiveOutcome,
    val targetKey: Long?,
)

/**
 * 把一帧文本类实时帧应用到 [messages]（纯函数；[nextKey] 只在确实要新建一条时才叫）。
 *
 * `assistant_start` 命中已存在的那条 ⇒ **不新建**（这就是 R1/R2「同正文两条」的收口点）；
 * 帧没有身份键时保持老口径（只认「最后一条还在流式的 assistant」）。
 */
internal fun planLiveFrame(
    messages: List<ChatMessage>,
    f: LiveFrame,
    nextKey: () -> Long,
): LivePlan {
    // 本次流刚建的空白占位撞上「没有身份的同正文旧条目」⇒ 认旧那条是同一条（见 absorbBlankPlaceholder）
    val absorbed = absorbBlankPlaceholder(messages, f)
    val base = absorbed?.first ?: messages
    val idx = absorbed?.second ?: liveTargetIndex(base, f)
    when (f.type) {
        LiveFrameType.AssistantStart -> {
            if (idx >= 0 && (hasIdentity(f) || base[idx].streaming)) {
                val old = base[idx]
                val updated = old.copy(
                    turnIndex = old.turnIndex ?: f.turnIndex,
                    messageIndex = old.messageIndex ?: f.messageIndex,
                )
                return if (updated == old) LivePlan(messages, LiveOutcome.Unchanged, old.key)
                else LivePlan(replacedAt(base, idx, updated), LiveOutcome.Updated, updated.key)
            }
            val created = ChatMessage(
                key = nextKey(),
                role = "assistant",
                turnIndex = f.turnIndex,
                messageIndex = f.messageIndex,
                entryId = f.entryId,
                streaming = f.streaming,
            )
            return LivePlan(base + created, LiveOutcome.Added, created.key)
        }

        LiveFrameType.TextDelta, LiveFrameType.ThinkingDelta -> {
            val textSide = f.type == LiveFrameType.TextDelta
            if (idx >= 0) {
                if (f.delta.isEmpty()) return LivePlan(messages, LiveOutcome.Unchanged, base[idx].key)
                val old = base[idx]
                val updated = if (textSide) old.copy(text = old.text + f.delta)
                else old.copy(reasoning = old.reasoning + f.delta)
                return LivePlan(replacedAt(base, idx, updated), LiveOutcome.Updated, updated.key)
            }
            if (f.delta.isEmpty()) return LivePlan(messages, LiveOutcome.Unchanged, null)
            val created = ChatMessage(
                key = nextKey(),
                role = "assistant",
                text = if (textSide) f.delta else "",
                reasoning = if (textSide) "" else f.delta,
                turnIndex = f.turnIndex,
                messageIndex = f.messageIndex,
                entryId = f.entryId,
                streaming = f.streaming,
            )
            return LivePlan(base + created, LiveOutcome.Added, created.key)
        }

        LiveFrameType.TextEnd, LiveFrameType.ThinkingEnd -> {
            val textSide = f.type == LiveFrameType.TextEnd
            if (idx < 0 || f.text.isBlank()) return LivePlan(messages, LiveOutcome.Unchanged, base.getOrNull(idx)?.key)
            val old = base[idx]
            // 覆盖语义：整块正文换掉旧值，不是追加
            val replaced = if (textSide) old.copy(text = f.text) else old.copy(reasoning = f.text)
            val updated = replaced.copy(
                turnIndex = replaced.turnIndex ?: f.turnIndex,
                messageIndex = replaced.messageIndex ?: f.messageIndex,
            )
            return when {
                updated != old -> LivePlan(replacedAt(base, idx, updated), LiveOutcome.Replaced, updated.key)
                // 正文本来一样（重放）：但可能因「吸收了空白占位」而列表变了
                base !== messages -> LivePlan(base, LiveOutcome.Updated, old.key)
                else -> LivePlan(messages, LiveOutcome.Unchanged, old.key)
            }
        }

        LiveFrameType.AssistantMessage -> {
            if (idx >= 0) {
                val old = base[idx]
                val updated = old.copy(
                    text = f.text.ifBlank { old.text },
                    reasoning = f.thinking.ifBlank { old.reasoning },
                    usage = f.usage ?: old.usage,
                    model = f.model ?: old.model,
                    provider = f.provider ?: old.provider,
                    durationMs = f.durationMs ?: old.durationMs,
                    stopReason = f.stopReason ?: old.stopReason,
                    errorMessage = f.errorMessage ?: old.errorMessage,
                    // 旧条目缺身份时由这一帧补上：下一帧同身份就能直接命中
                    turnIndex = old.turnIndex ?: f.turnIndex,
                    messageIndex = old.messageIndex ?: f.messageIndex,
                    streaming = f.streaming,
                )
                return if (updated == old) LivePlan(messages, LiveOutcome.Unchanged, old.key)
                else LivePlan(replacedAt(base, idx, updated), LiveOutcome.Updated, updated.key)
            }
            // R5：空正文的终态事件（error/aborted/length）也要新建行，不能静默丢弃（否则整条错误消失）。
            val terminal = isTerminationStop(f.stopReason) || !f.errorMessage.isNullOrBlank()
            if (f.text.isBlank() && f.thinking.isBlank() && !terminal) return LivePlan(messages, LiveOutcome.Unchanged, null)
            val created = ChatMessage(
                key = nextKey(),
                role = "assistant",
                text = f.text,
                reasoning = f.thinking,
                turnIndex = f.turnIndex,
                messageIndex = f.messageIndex,
                entryId = f.entryId,
                usage = f.usage,
                model = f.model,
                provider = f.provider,
                durationMs = f.durationMs,
                stopReason = f.stopReason,
                errorMessage = f.errorMessage,
                streaming = f.streaming,
            )
            return LivePlan(base + created, LiveOutcome.Added, created.key)
        }
    }
}

/**
 * 这一帧要落到的 assistant 下标；-1 = 没命中。
 *
 * 1. 帧带完整 `(turnIndex, messageIndex)` ⇒ **只**按这把身份键找；命中不了就是「新消息」，
 *    不能再退到「最后一条 assistant」（那正是重复正文的来源）。
 *    命中不了时只有**没有身份字段**的同正文旧条目才允许认作同一条（旧命名空间/老数据兜底）。
 * 2. 帧没有任何可用身份（老服务端）⇒ 按 `entryId`、再退「最后一条 assistant」（与老行为一致）。
 */
private fun liveTargetIndex(messages: List<ChatMessage>, f: LiveFrame): Int {
    val turn = f.turnIndex
    val msg = f.messageIndex
    if (turn != null && msg != null) {
        val hit = messages.indexOfLast {
            it.role == "assistant" && it.turnIndex == turn && it.messageIndex == msg
        }
        if (hit >= 0) return hit
        f.entryId?.let { id ->
            val byEntry = messages.indexOfLast { it.role == "assistant" && it.entryId == id }
            if (byEntry >= 0) return byEntry
        }
        if (f.text.isNotBlank()) {
            val legacy = messages.indexOfLast {
                it.role == "assistant" && it.text == f.text && it.turnIndex == null && it.messageIndex == null
            }
            if (legacy >= 0) return legacy
        }
        return -1
    }
    f.entryId?.let { id ->
        val hit = messages.indexOfLast { it.role == "assistant" && it.entryId == id }
        if (hit >= 0) return hit
    }
    return messages.indexOfLast { it.role == "assistant" }
}

/**
 * 「本次流刚建的空白占位」与「没有身份字段的同正文旧条目」的收口（旧命名空间的最小复现里，
 * 旧那条是历史/老版本留下的、没有 `turnIndex/messageIndex`）。
 *
 * 只在三者同时成立时生效，避免误吞真·重复回答：① 帧带完整身份键；② 该身份命中的是**还没正文的
 * streaming 占位**；③ 列表里另有一条**没有身份字段**的同正文 assistant。命中 ⇒ 旧那条接管（补上身份），
 * 空占位丢掉 —— 否则占位被 `text_end` 填成同正文，界面上就是两条一样的。
 *
 * 返回（去掉占位后的列表, 旧条目新下标）；不命中 ⇒ null（走 [liveTargetIndex] 的正常路径）。
 */
private fun absorbBlankPlaceholder(messages: List<ChatMessage>, f: LiveFrame): Pair<List<ChatMessage>, Int>? {
    if (f.text.isBlank()) return null
    val turn = f.turnIndex ?: return null
    val msg = f.messageIndex ?: return null
    val placeholder = messages.indexOfLast {
        it.role == "assistant" && it.turnIndex == turn && it.messageIndex == msg &&
            it.streaming && it.text.isBlank() && it.reasoning.isBlank()
    }
    if (placeholder < 0) return null
    val legacy = messages.indexOfLast {
        it.role == "assistant" && it.text == f.text && it.turnIndex == null && it.messageIndex == null
    }
    if (legacy < 0) return null
    val trimmed = messages.toMutableList().also { it.removeAt(placeholder) }
    return trimmed to (if (placeholder < legacy) legacy - 1 else legacy)
}

/** 帧带完整 `(turnIndex, messageIndex)` 或 `entryId` ⇒ 身份可用（老口径的「最后一条 assistant」不再兜底）。 */
private fun hasIdentity(f: LiveFrame): Boolean =
    (f.turnIndex != null && f.messageIndex != null) || f.entryId != null

private fun replacedAt(messages: List<ChatMessage>, index: Int, updated: ChatMessage): List<ChatMessage> =
    messages.toMutableList().also { it[index] = updated }

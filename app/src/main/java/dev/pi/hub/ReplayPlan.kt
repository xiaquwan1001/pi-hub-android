package dev.pi.hub

/**
 * 首连 SSE 回放帧（`live` 边界之前服务端按 `since=0` 重放的环形缓冲）的去重/筛选纯逻辑
 * （单测见 `ReplayPlanTest`）。
 *
 * 为什么要消费回放而不是整段丢弃：`/history` 的快照与 SSE 订阅之间存在时间差，正在流式的那条
 * assistant 在 `message_end` 前还没落盘，这一轮的思考/工具/收尾正文只存在于回放里；整段丢弃会让
 * 它们永远不出现（退出重进才靠下一次 `/history` 追上）。web 端 `consumeReplayFrames` 解决的是
 * 同一个问题，这里按安卓现有身份键（`turnIndex/messageIndex`、`entryId`、正文签名）做同口径筛选：
 *
 * - 历史里已有的 user 消息（按正文出现次数配对）⇒ 跳过，不重复气泡；
 * - 身份命中的 assistant 消息：只保留覆盖语义的终态帧（`assistant_message` / `text_end` /
 *   `thinking_end`），丢掉 `assistant_start` 与增量（增量追加到历史完整正文上会变成两遍）；
 * - 身份没命中的已完成 assistant：若历史里已有同正文/思考的已完成消息（进程重启后计数漂移），
 *   按签名计数配对跳过；否则整组保留（这正是「快照漏掉、回放补上」的收尾正文/思考/工具）；
 * - 工具帧一律保留，由 `applyEvent(replay = true)` 按 `toolId` 就地更新去重（不重复建卡片）；
 * - 状态类帧只保留会改变本地状态的 `settled` / `turn_end` / `queue` / `thinking_level` /
 *   `session_renamed`；`status` / `usage` 等由边界后的权威快照接管。
 */

/** 一帧首连回放事件里参与筛选的字段（JSONObject 解析留在调用方，JVM 单测不依赖 org.json）。 */
internal data class ReplayEvent(
    val type: String,
    val text: String = "",
    val delta: String = "",
    val thinking: String = "",
    val turnIndex: Int? = null,
    val messageIndex: Int? = null,
    val entryId: String? = null,
)

private val ASSISTANT_REPLAY_TYPES = setOf(
    ProtocolConst.EVENT_ASSISTANT_START,
    ProtocolConst.EVENT_TEXT_DELTA,
    ProtocolConst.EVENT_TEXT_END,
    ProtocolConst.EVENT_THINKING_DELTA,
    ProtocolConst.EVENT_THINKING_END,
    ProtocolConst.EVENT_ASSISTANT_MESSAGE,
)

private val TOOL_REPLAY_TYPES = setOf(
    ProtocolConst.EVENT_TOOL_CALL,
    ProtocolConst.EVENT_TOOL_START,
    ProtocolConst.EVENT_TOOL_PROGRESS,
    ProtocolConst.EVENT_TOOL_END,
)

private val PASS_REPLAY_TYPES = setOf(
    ProtocolConst.EVENT_SETTLED,
    ProtocolConst.EVENT_TURN_END,
    ProtocolConst.EVENT_QUEUE,
    ProtocolConst.EVENT_THINKING_LEVEL,
    ProtocolConst.EVENT_SESSION_RENAMED,
)

/**
 * 从 [frames] 里挑出应当交给 `applyEvent` 的下标（升序）。
 *
 * [messages] 是当前已上屏的历史（缓存 + `/history` 最新页合并后的结果），用于去重配对。
 * 返回空表 = 整段回放都已被当前历史覆盖。
 */
internal fun planReplayFrames(messages: List<ChatMessage>, frames: List<ReplayEvent>): List<Int> {
    if (frames.isEmpty()) return emptyList()
    val keep = BooleanArray(frames.size)

    // user 消息：按正文出现次数与历史配对（同文重复发言逐次消费，不误删真·新消息）。
    val userCounts = HashMap<String, Int>()
    for (m in messages) {
        if (m.role != "user") continue
        val key = m.text.trim()
        if (key.isNotEmpty()) userCounts[key] = (userCounts[key] ?: 0) + 1
    }

    // 已完成 assistant 的（正文,思考）签名计数：身份对不上时兜底识别「历史已有同一条」。
    val assistantSigs = HashMap<String, Int>()
    for (m in messages) {
        if (m.role != "assistant" || m.streaming) continue
        val sig = assistantSignature(m.text, m.reasoning)
        if (sig.isNotEmpty()) assistantSigs[sig] = (assistantSigs[sig] ?: 0) + 1
    }

    // 按身份分组的 assistant 内容帧。
    val groups = LinkedHashMap<String, MutableList<Int>>()
    val order = ArrayList<String>()
    val standalone = ArrayList<Int>()
    for ((i, f) in frames.withIndex()) {
        when {
            f.type == ProtocolConst.EVENT_USER_MESSAGE -> {
                val key = f.text.trim()
                val left = if (key.isEmpty()) 0 else (userCounts[key] ?: 0)
                if (left > 0) userCounts[key] = left - 1 else keep[i] = true
            }
            f.type in ASSISTANT_REPLAY_TYPES -> {
                val key = replayIdentityKey(f)
                if (key == null) standalone += i
                else {
                    if (!groups.containsKey(key)) order += key
                    groups.getOrPut(key) { ArrayList() }.add(i)
                }
            }
            f.type in TOOL_REPLAY_TYPES -> keep[i] = true
            f.type in PASS_REPLAY_TYPES -> keep[i] = true
            else -> Unit // status/usage/heartbeat/ui_* 等：边界后的快照/实时帧接管
        }
    }
    for (i in standalone) keep[i] = true

    for (key in order) {
        val idxs = groups.getValue(key)
        val existing = messages.indexOfFirst { m ->
            m.role == "assistant" && replayIdentityMatches(key, m)
        }
        if (existing >= 0) {
            // 身份命中历史：只保留覆盖语义的终态帧；增量/start 丢掉（否则会把历史正文再追加一遍）。
            val lastMsg = idxs.lastOrNull { frames[it].type == ProtocolConst.EVENT_ASSISTANT_MESSAGE }
            if (lastMsg != null) {
                keep[lastMsg] = true
            } else {
                var anyEnd = false
                for (i in idxs) {
                    if (frames[i].type == ProtocolConst.EVENT_TEXT_END ||
                        frames[i].type == ProtocolConst.EVENT_THINKING_END
                    ) {
                        keep[i] = true
                        anyEnd = true
                    }
                }
                // 只有增量/start、没有任何终态帧 ⇒ 历史已经覆盖，整组不落地。
                if (!anyEnd) Unit
            }
            continue
        }
        // 身份没命中：已完成消息先按签名与历史配对（防止不同 seq 命名空间/重启后同正文重复）；
        // 在飞消息（没有 assistant_message）没有签名可比，整组保留以续接流式气泡。
        val lastMsg = idxs.lastOrNull { frames[it].type == ProtocolConst.EVENT_ASSISTANT_MESSAGE }
        if (lastMsg != null) {
            val f = frames[lastMsg]
            val sig = assistantSignature(f.text, f.thinking)
            val left = if (sig.isEmpty()) 0 else (assistantSigs[sig] ?: 0)
            if (left > 0) {
                assistantSigs[sig] = left - 1
                continue
            }
        }
        // 保留「终态帧 + 之前构建气泡所需的帧」：若组里有 assistant_message，只需保留它之前的
        // start/增量？不需要——直接保留整组最稳：LiveFramePlan 按同一身份就地更新，不会翻倍；
        // 但 delta 与 assistant_message 同组按顺序落，最终 assistant_message 用全文覆盖。
        for (i in idxs) keep[i] = true
    }
    return keep.indices.filter { keep[it] }
}

private fun replayIdentityKey(f: ReplayEvent): String? {
    val t = f.turnIndex
    val m = f.messageIndex
    if (t != null && m != null) return "L$t:$m"
    val id = f.entryId?.takeIf { it.isNotBlank() } ?: return null
    return "E$id"
}

private fun replayIdentityMatches(key: String, m: ChatMessage): Boolean = when {
    key.startsWith("L") -> {
        val parts = key.substring(1).split(':')
        val t = parts.getOrNull(0)?.toIntOrNull() ?: return false
        val mi = parts.getOrNull(1)?.toIntOrNull() ?: return false
        m.turnIndex == t && m.messageIndex == mi
    }
    key.startsWith("E") -> m.entryId == key.substring(1)
    else -> false
}

private fun assistantSignature(text: String, thinking: String): String {
    val t = text.trim()
    val k = thinking.trim()
    if (t.isEmpty() && k.isEmpty()) return ""
    return "$t\u0000$k"
}

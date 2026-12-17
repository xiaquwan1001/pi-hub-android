package dev.pi.hub

/**
 * 排队中消息的展示纯函数（ui-r17 T4）。
 *
 * 出处：用户 2026-12-14 真机反馈——「客户端的功能按钮还需要添加一个看排队中消息/撤回/编辑的功能」。
 * 服务端新增 `POST /v1/sessions/:id/queue/remove` / `/queue/update`（pi RPC 只有 overall `clear_queue`，
 * hub 侧用「clear → 改一项 → 按原顺序重投」实现，见 pi-hub/src/queue-ops.mjs），
 * `queue` 事件（`{steering:[], followUp:[]}`）本来就在 SSE 里，客户端这次开始消费。
 *
 * 「编辑」= 从队列移除 + 文本回填输入框（用户改完再自己发）——不直接改服务端那条，
 * 避免把还在排队的文本改成一份用户没确认过的内容。
 */

/** `queue` 事件里两种队列的 kind 字符串（与服务端/契约逐字一致）。 */
const val QUEUE_KIND_STEERING = "steering"
const val QUEUE_KIND_FOLLOW_UP = "followUp"

/** 排队消息的文档附件尾注前缀（`composePrompt` 拼进正文、`Api.kt` 剥的是同一个）。 */
const val QUEUE_ATTACH_PREFIX = "[附件]"

/** 排队面板里的一条：kind + 它在**该队列内**的下标（撤回/编辑按这个下标调服务端）。 */
data class QueuedMessage(val kind: String, val index: Int, val text: String) {
    /** 稳定 key（面板列表用）：同一 kind 内下标唯一。 */
    val key: String get() = "$kind:$index"
}

/** 把两个队列摊成面板顺序：插队（本轮马上生效）在前，排队（说完再发）在后。 */
fun queuedMessages(steering: List<String>, followUp: List<String>): List<QueuedMessage> =
    steering.mapIndexed { i, text -> QueuedMessage(QUEUE_KIND_STEERING, i, text) } +
        followUp.mapIndexed { i, text -> QueuedMessage(QUEUE_KIND_FOLLOW_UP, i, text) }

/** 面板项标题：无排队就是「排队」，有就带计数（用户一眼知道还有几条没发出去）。 */
fun queuePanelLabel(count: Int): String = if (count > 0) "排队 $count" else "排队"

/** 输入栏旁的小徽标文案；0 条返回 null（不占位置）。 */
fun queueBadgeText(count: Int): String? = if (count > 0) "排队 $count" else null

/** 一个队列项的双动作是否可用（空列表 ⇒ 不可点，灰掉）。 */
fun queueActionsEnabled(count: Int): Boolean = count > 0

/** 面板里的空态文案。 */
fun queueEmptyHint(): String = "排队中无消息"

/**
 * 本地撤回后的列表（服务端返回前先画）：下标越界时原样返回（不许崩）。
 * 服务端成功后会用返回的新队列覆盖，所以这里只是即时反馈。
 */
fun queueWithout(list: List<String>, index: Int): List<String> =
    if (index !in list.indices) list else list.toMutableList().also { it.removeAt(index) }

/* ---------- queue-parity-r1：`[附件]` 尾注剥离 + dequeuePlan（对齐 web state.js） ---------- */

/** [stripQueuedAttachments] 的结果：[text] 剥掉尾注后的正文，[paths] 是还原出来的文档路径（保持原顺序）。 */
data class StrippedQueueText(val text: String, val paths: List<String>)

/**
 * 队列项文本 → `{text, paths}`：剥掉**尾部**连续的 `[附件] <path>` 行（连同其前面的空行），
 * 与 web `state.js#stripQueuedAttachments` 同一口径（正文中间的同样文案不动）。
 * 手机端排队项里不再显示这段机器文案，取回编辑时也不会被当成用户正文。
 */
fun stripQueuedAttachments(text: String): StrippedQueueText {
    val lines = text.lines()
    val paths = ArrayList<String>()
    var end = lines.size
    var stripped = false
    while (end > 0) {
        val line = lines[end - 1].trim()
        if (line == QUEUE_ATTACH_PREFIX || line.startsWith("$QUEUE_ATTACH_PREFIX ")) {
            val path = line.removePrefix(QUEUE_ATTACH_PREFIX).trim()
            if (path.isNotEmpty()) paths.add(0, path)
            end -= 1
            stripped = true
            continue
        }
        if (stripped && line.isEmpty()) {
            end -= 1
            continue
        }
        break
    }
    return StrippedQueueText(lines.subList(0, end).joinToString("\n"), paths)
}

/** 排队面板里的展示文本 = 剥掉 `[附件]` 尾注的正文（列表里不再画机器文案）。 */
fun queueDisplayText(text: String): String = stripQueuedAttachments(text).text

/**
 * 取回文本并进当前草稿（**唯一**一份口径，逐字对齐 web `state.js#dequeuePlan`）：
 * 队列在前、当前草稿在后，以空行（`\n\n`）连接；空白段不产生多余空行（= web 的 `filter(part => part.trim())`）。
 */
fun mergeDequeueText(queuedText: String, currentText: String): String =
    listOf(queuedText, currentText).filter { it.isNotBlank() }.joinToString("\n\n")

/**
 * 排队取回的回填计划（`[撤回并编辑（全部）]` / 停止取回 / 单条编辑共用）：
 * [count] = 取回的条数，[text] = 回填输入框的文本（队列在前 + 当前草稿），
 * [rows] = 每条已剥掉 `[附件]` 尾注的队列项（顺序 = steering 在前、followUp 在后，与 [queuedMessages] 同序）。
 * 0 条时 [text] 原样返回当前草稿（不碰输入框）。
 */
data class DequeuePlan(val count: Int, val text: String, val rows: List<QueuedMessage>)

/**
 * 「撤回并编辑（全部）」/ 停止时取回队列的纯函数计划。
 * 顺序与分隔符是跨端冻结口径（INTERACTION-SPEC X8）：`[steering..., followUp...]` 以 `\n\n` 连接，
 * 排在当前草稿之前；每条先剥掉尾部 `[附件] <path>` 行。
 */
fun dequeuePlan(steering: List<String>, followUp: List<String>, currentText: String = ""): DequeuePlan {
    val raw = queuedMessages(steering, followUp)
    if (raw.isEmpty()) return DequeuePlan(0, currentText, emptyList())
    val rows = raw.map { it.copy(text = stripQueuedAttachments(it.text).text) }
    val queued = rows.joinToString("\n\n") { it.text }
    return DequeuePlan(raw.size, mergeDequeueText(queued, currentText), rows)
}

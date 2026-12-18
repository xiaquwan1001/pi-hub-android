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

/**
 * 排队消息的文档附件尾注前缀（`composePrompt` 拼进正文、`Api.kt` 剥的是同一个）。
 * **协议冻结**：两表同值（`protocol.attachmentPrefix`），绝不随 locale 翻译。
 */
val QUEUE_ATTACH_PREFIX: String get() = Strings.t("protocol.attachmentPrefix")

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
fun queuePanelLabel(count: Int): String = if (count > 0) Strings.t("queue.labelCount", "n" to count) else Strings.t("queue.label")

/** 输入栏旁的小徽标文案；0 条返回 null（不占位置）。 */
fun queueBadgeText(count: Int): String? = if (count > 0) Strings.t("queue.labelCount", "n" to count) else null

/** 一个队列项的双动作是否可用（空列表 ⇒ 不可点，灰掉）。 */
fun queueActionsEnabled(count: Int): Boolean = count > 0

/** 面板里的空态文案。 */
fun queueEmptyHint(): String = Strings.t("queue.empty")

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

/* ---------- dispatch-r13 A-ATT：排队消息附件登记（R12-1 对齐 web state.js#queuedAttachments） ---------- */

/**
 * 一条随排队消息带走的附件（纯值，JVM 单测可造）：
 * 登记时从 `PendingAttachment` 投影（uri 存字符串），取回时再还原成输入区附件。
 * 文档上传后的 hub 路径记在 [hubPath]，撤回/回滚重挂时直接复用，不必重新上传。
 */
data class QueuedAttachmentEntry(
    val id: Long = 0L,
    val uri: String = "",
    val name: String,
    val isImage: Boolean = false,
    val size: Long = 0L,
    val hubPath: String? = null,
)

/** 一条排队项的附件登记：`text` = 队列项原文（含 `[附件]` 尾注，按它 FIFO 匹配队列行）。 */
data class QueuedAttachmentRecord(
    val text: String,
    val attachments: List<QueuedAttachmentEntry>,
)

/** 登记一条排队消息的附件（没有附件不占位；不改入参）。 */
fun recordQueuedAttachments(
    map: Map<String, List<QueuedAttachmentRecord>>,
    sessionId: String,
    text: String,
    attachments: List<QueuedAttachmentEntry>,
): Map<String, List<QueuedAttachmentRecord>> {
    if (sessionId.isBlank() || attachments.isEmpty()) return map
    val record = QueuedAttachmentRecord(text, attachments.toList())
    return map + (sessionId to (map[sessionId].orEmpty() + record))
}

/** 编辑前拍一份登记副本（避免 await 期间 SSE `queue` 帧把记录消费掉）。 */
fun queuedAttachmentSnapshot(
    map: Map<String, List<QueuedAttachmentRecord>>,
    sessionId: String,
): List<QueuedAttachmentRecord> =
    map[sessionId].orEmpty().map { it.copy(attachments = it.attachments.toList()) }

/** 按同文本 FIFO 消费登记（纯撤回 / 编辑成功 / SSE 队列帧消失；空表删键）。 */
fun dropQueuedAttachments(
    map: Map<String, List<QueuedAttachmentRecord>>,
    sessionId: String,
    texts: List<String>,
): Map<String, List<QueuedAttachmentRecord>> {
    val list = map[sessionId]?.toMutableList() ?: return map
    for (text in texts) {
        val index = list.indexOfFirst { it.text == text }
        if (index >= 0) list.removeAt(index)
    }
    return if (list.isEmpty()) map - sessionId else map + (sessionId to list)
}

/** 旧队列 → 新队列里被撤掉的那些文本（按出现次数；对齐 web `removedQueueTexts`）。 */
fun removedQueueTexts(
    prevSteering: List<String>,
    prevFollowUp: List<String>,
    nextSteering: List<String>,
    nextFollowUp: List<String>,
): List<String> {
    val oldCounts = queuedMessages(prevSteering, prevFollowUp).groupingBy { it.text }.eachCount()
    val newCounts = queuedMessages(nextSteering, nextFollowUp).groupingBy { it.text }.eachCount()
    val out = ArrayList<String>()
    for ((text, oldN) in oldCounts) {
        repeat(oldN - (newCounts[text] ?: 0)) { out += text }
    }
    return out
}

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
 * [attachments] = 登记表里原样带回来的附件（按队列项顺序），[tailPaths] = 尾注还原的文档路径（去重保序）。
 * 0 条时 [text] 原样返回当前草稿（不碰输入框）。
 */
data class DequeuePlan(
    val count: Int,
    val text: String,
    val rows: List<QueuedMessage>,
    val attachments: List<QueuedAttachmentEntry> = emptyList(),
    val tailPaths: List<String> = emptyList(),
)

/**
 * 「撤回并编辑（全部）」/ 停止时取回队列的纯函数计划。
 * 顺序与分隔符是跨端冻结口径（INTERACTION-SPEC X8）：`[steering..., followUp...]` 以 `\n\n` 连接，
 * 排在当前草稿之前；每条先剥掉尾部 `[附件] <path>` 行，并按同文本 FIFO 把登记附件带回（R12-1）。
 */
fun dequeuePlan(
    steering: List<String>,
    followUp: List<String>,
    currentText: String = "",
    records: List<QueuedAttachmentRecord> = emptyList(),
): DequeuePlan {
    val raw = queuedMessages(steering, followUp)
    if (raw.isEmpty()) return DequeuePlan(0, currentText, emptyList())
    val pool = records.map { it.copy(attachments = it.attachments.toList()) }.toMutableList()
    val attachments = ArrayList<QueuedAttachmentEntry>()
    val tailPaths = ArrayList<String>()
    val rows = raw.map { row ->
        val index = pool.indexOfFirst { it.text == row.text }
        if (index >= 0) attachments += pool.removeAt(index).attachments
        val stripped = stripQueuedAttachments(row.text)
        for (path in stripped.paths) if (path !in tailPaths) tailPaths += path
        row.copy(text = stripped.text)
    }
    val queued = rows.joinToString("\n\n") { it.text }
    return DequeuePlan(
        count = raw.size,
        text = mergeDequeueText(queued, currentText),
        rows = rows,
        attachments = attachments,
        tailPaths = tailPaths,
    )
}

/**
 * 取回时真正回填输入区的附件清单（纯值）：登记原件在前，尾注路径补漏。
 * 去重口径：登记文档按 hub 路径、本地附件按 uri，尾注路径与已登记的 hub 路径/同名文档不重复。
 */
fun restoredQueuedAttachments(plan: DequeuePlan): List<QueuedAttachmentEntry> {
    val out = ArrayList<QueuedAttachmentEntry>()
    val seenPath = HashSet<String>()
    val seenUri = HashSet<String>()
    for (att in plan.attachments) {
        val hub = att.hubPath?.takeIf { it.isNotBlank() }
        val uri = att.uri.takeIf { it.isNotBlank() }
        if (hub != null && !seenPath.add(hub)) continue
        if (hub == null && uri != null && !seenUri.add(uri)) continue
        out += att
    }
    for (path in plan.tailPaths) {
        if (path in seenPath) continue
        val name = path.substringAfterLast('/').ifBlank { path }
        if (out.any { !it.isImage && it.hubPath == path }) continue
        if (out.any { !it.isImage && it.hubPath == null && it.name == name }) continue
        seenPath += path
        out += QueuedAttachmentEntry(name = name, hubPath = path)
    }
    return out
}

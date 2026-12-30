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
 * 排队独立底部弹出面板的标题（android-queue-sheet-r1）：固定「排队中消息」/「Queued messages」，
 * 0 条也显示标题（空列表由 [queueEmptyHint] 说明）；负数条数是调用方错误，直接拒绝。
 */
fun queueSheetTitle(count: Int): String {
    require(count >= 0) { "queueSheetTitle: count must be >= 0" }
    return Strings.t("queue.sheetTitle")
}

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

/**
 * 一条排队项的附件登记：`text` = 队列项原文（含 `[附件]` 尾注）；[id] = 服务端队列项 id
 * （queue-reorder-r1 Stage 3：新帧有 items 时按 id 优先对账，旧服务端/尚未绑定时为 null ⇒ 退回文本 FIFO）。
 */
data class QueuedAttachmentRecord(
    val text: String,
    val attachments: List<QueuedAttachmentEntry>,
    val id: String? = null,
)

/** 登记一条排队消息的附件（没有附件不占位；不改入参）。[itemId] 为服务端队列项 id（可缺省）。 */
fun recordQueuedAttachments(
    map: Map<String, List<QueuedAttachmentRecord>>,
    sessionId: String,
    text: String,
    attachments: List<QueuedAttachmentEntry>,
    itemId: String? = null,
): Map<String, List<QueuedAttachmentRecord>> {
    if (sessionId.isBlank() || attachments.isEmpty()) return map
    val record = QueuedAttachmentRecord(text, attachments.toList(), itemId)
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
 * N3 分支 B（2026-12-20）：已发图片随撤回消失，**图片不回填输入区**（`isImage` 跳过）；只回填文档附件。
 * 去重口径：登记文档按 hub 路径、本地附件按 uri，尾注路径与已登记的 hub 路径/同名文档不重复。
 */
fun restoredQueuedAttachments(plan: DequeuePlan): List<QueuedAttachmentEntry> {
    val out = ArrayList<QueuedAttachmentEntry>()
    val seenPath = HashSet<String>()
    val seenUri = HashSet<String>()
    for (att in plan.attachments) {
        if (att.isImage) continue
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

/* ---------- dual-client-align-r2 B-35（R2-28，修 X8 假绿）：停止发送取回计划 ---------- */

/** 停止发送的三个步骤顺序（跨端冻结：先清队列 → 取回入草稿 → 再真 abort）。 */
internal const val ABORT_STEP_CLEAR = "clear"
internal const val ABORT_STEP_DEQUEUE = "dequeue"
internal const val ABORT_STEP_ABORT = "abort"

/**
 * 停止发送的取回计划（B-35；跨端夹具 `abort-plan-*`）：
 * [order] 恒为 `clear → dequeue → abort`；[degraded] = `POST /queue/clear` 失败（仍继续 abort，不把 abort 搭进去）；
 * [count]/[text] 与 B-4 [dequeuePlan] 逐字同源（队列文本在前、当前草稿在后，以 `\n\n` 连接）。
 */
internal data class AbortPlan(
    val order: List<String>,
    val degraded: Boolean,
    val count: Int,
    val text: String,
    val dequeue: DequeuePlan,
)

/**
 * 停止发送的取回计划（与网页 `pi-hub-web/model-queue.js#abortPlan` 同值）：
 * 取回文本/条数全部复用 [dequeuePlan]（不另写一份拼接）；`clearOk = false` 时只置 `degraded = true`。
 */
internal fun abortPlan(
    steering: List<String>,
    followUp: List<String>,
    currentText: String = "",
    clearOk: Boolean = true,
    records: List<QueuedAttachmentRecord> = emptyList(),
): AbortPlan {
    val plan = dequeuePlan(steering, followUp, currentText, records)
    return AbortPlan(
        order = listOf(ABORT_STEP_CLEAR, ABORT_STEP_DEQUEUE, ABORT_STEP_ABORT),
        degraded = !clearOk,
        count = plan.count,
        text = plan.text,
        dequeue = plan,
    )
}

/* ---------- queue-reorder-r1 Stage 3：改序/切 kind/来源/快照合并（纯函数，对齐 web model-queue.js） ---------- */

/** 队列项来源三值（契约 `items[].source` 冻结枚举；不产出 plugin）。 */
const val QUEUE_SOURCE_USER = "user"
const val QUEUE_SOURCE_SYSTEM = "system"
const val QUEUE_SOURCE_UNKNOWN = "unknown"

/** `items[].sourceTag`：`【pi:<source>[:<kind>]】` 的解析结果（仅 system 有）。 */
data class QueueSourceTag(val source: String, val kind: String? = null)

/**
 * 队列统一行（新服务端 `items[]` 或旧帧 `steering/followUp` 合成）：
 * [index] 永远是**该 kind 内下标**（契约冻结口径），[legacy]=true 表示来自旧服务端无 items 帧
 * （UI 按它隐藏排序/切 kind 控件、不弹丢失面警告）。
 */
data class QueueItem(
    val id: String? = null,
    val kind: String,
    val index: Int,
    val text: String,
    val source: String = QUEUE_SOURCE_UNKNOWN,
    val sourceTag: QueueSourceTag? = null,
    val locked: Boolean = false,
    val legacy: Boolean = false,
)

/** 切 kind 的目标 kind + 下标（`min(fromIndex, targetLen)`，两端与服务端同一公式）。 */
data class QueueKindTarget(val kind: String, val index: Int)

/** 改序/切 kind 计划（`omitIndex=true` 表示请求省略 `to.index`，由服务端按钳制规则算）。 */
data class QueueMovePlan(
    val id: String,
    val fromKind: String,
    val fromIndex: Int,
    val toKind: String,
    val toIndex: Int,
    val omitIndex: Boolean,
    val noop: Boolean,
    val next: List<QueueItem>,
)

/** `/queue/move` 请求体（纯值；Api.kt 序列化成 JSON，切 kind 时不写 `to.index`）。 */
data class QueueMoveRequest(
    val itemId: String,
    val fromKind: String,
    val fromIndex: Int,
    val toKind: String,
    val toIndex: Int?,
    val omitIndex: Boolean,
    val expectedVersion: Int?,
    val opId: String?,
)

/** 权威快照合并结果：[stale]=true 表示丢弃该帧（更旧 version / in-flight 期间同或旧 version）。 */
data class QueueSnapshotMerge(val snapshot: QueueSnapshot, val stale: Boolean)

/// 行数据按 steering 在前、followUp 在后重排，并把 index 归一成该 kind 内下标（契约冻结口径）。
private fun normalizeQueueItems(rows: List<QueueItem>): List<QueueItem> {
    val steering = rows.filter { it.kind == QUEUE_KIND_STEERING }.mapIndexed { i, item -> item.copy(index = i) }
    val followUp = rows.filter { it.kind == QUEUE_KIND_FOLLOW_UP }.mapIndexed { i, item -> item.copy(index = i) }
    return steering + followUp
}

/**
 * `queue` 帧/回包 → 统一行数据。新服务端带 `items`（顺序 `[steering..., followUp...]`，index 归一成
 * kind 内下标）；旧服务端没有 `items`（null）或 items 为空 ⇒ 从 `steering/followUp` 合成无 id 行并标
 * `legacy:true`（UI 隐藏排序/切 kind 控件、不弹警告，走旧行为）。
 */
fun queueItemsOf(steering: List<String>, followUp: List<String>, items: List<QueueItem>?): List<QueueItem> {
    if (items != null && items.isNotEmpty()) {
        val rows = ArrayList<QueueItem>(items.size)
        for (item in items) {
            val kind = item.kind
            if (kind != QUEUE_KIND_STEERING && kind != QUEUE_KIND_FOLLOW_UP) continue
            val source = when (item.source) {
                QUEUE_SOURCE_SYSTEM, QUEUE_SOURCE_USER, QUEUE_SOURCE_UNKNOWN -> item.source
                else -> QUEUE_SOURCE_UNKNOWN
            }
            val tag = item.sourceTag?.let { QueueSourceTag(it.source, it.kind?.takeIf { k -> k.isNotBlank() }) }
            rows += item.copy(
                id = item.id?.takeIf { it.isNotBlank() },
                index = if (item.index >= 0) item.index else 0,
                source = source,
                sourceTag = tag,
                locked = item.locked,
                legacy = false,
            )
        }
        if (rows.isNotEmpty()) return normalizeQueueItems(rows)
    }
    return queuedMessages(steering, followUp).map { row ->
        QueueItem(
            id = null,
            kind = row.kind,
            index = row.index,
            text = row.text,
            source = QUEUE_SOURCE_UNKNOWN,
            sourceTag = null,
            locked = false,
            legacy = true,
        )
    }
}

/** 是否支持新控件（排序/切 kind/丢失面警告）：帧带 items 且每行都有 id；旧服务端帧一律 false。 */
fun queueSupportsReorder(items: List<QueueItem>?): Boolean =
    items != null && items.isNotEmpty() && items.all { !it.legacy && !it.id.isNullOrBlank() }

/** 把源项挪到目标 kind 的目标下标（splice 语义：先摘源项再按目标下标插入），再归一各 kind 的 index。 */
private fun moveQueueRows(rows: List<QueueItem>, fromPos: Int, item: QueueItem, toKind: String, toIndex: Int): List<QueueItem> {
    val rest = rows.toMutableList().also { it.removeAt(fromPos) }
    val target = rest.filter { it.kind == toKind }
    val others = rest.filter { it.kind != toKind }
    val inserted = target.take(toIndex) + item.copy(kind = toKind) + target.drop(toIndex)
    return normalizeQueueItems(others + inserted)
}

/**
 * 同 kind 改序 / 跨 kind 显式落点的计划（对齐 web `movePlan`）：找不到项/坏参数返回 null。
 * 同 kind 必须给整数 `toIndex`；`to.index === 删除前长度` 规范化为末尾（`len-1`）；等价目标判 `noop`。
 * 跨 kind 省略 `toIndex` 按 §4.3 钳制 `min(fromIndex, targetLen)`；显式下标越界返回 null。
 */
fun movePlan(rows: List<QueueItem>, id: String, toKind: String, toIndex: Int?): QueueMovePlan? {
    if (toKind != QUEUE_KIND_STEERING && toKind != QUEUE_KIND_FOLLOW_UP) return null
    val fromPos = rows.indexOfFirst { !it.id.isNullOrEmpty() && it.id == id }
    if (fromPos < 0) return null
    val item = rows[fromPos]
    val targetLen = rows.count { it.kind == toKind }
    if (toKind == item.kind) {
        if (toIndex == null) return null
        val lastIndex = maxOf(0, targetLen - 1)
        val normalized = if (toIndex == targetLen) lastIndex else toIndex
        if (normalized < 0 || normalized > lastIndex) return null
        val next = moveQueueRows(rows, fromPos, item, toKind, normalized)
        return QueueMovePlan(
            id = id,
            fromKind = item.kind,
            fromIndex = item.index,
            toKind = toKind,
            toIndex = normalized,
            omitIndex = false,
            noop = normalized == item.index,
            next = next,
        )
    }
    val index = toIndex ?: minOf(item.index, targetLen)
    if (index < 0 || index > targetLen) return null
    return QueueMovePlan(
        id = id,
        fromKind = item.kind,
        fromIndex = item.index,
        toKind = toKind,
        toIndex = index,
        omitIndex = false,
        noop = false,
        next = moveQueueRows(rows, fromPos, item, toKind, index),
    )
}

/** 切 kind 的目标位置（两端/服务端同一公式）：`min(fromIndex, 目标组当前长度)`，保持原相对位置。 */
fun toggleKindTarget(item: QueueItem, snapshot: List<QueueItem>): QueueKindTarget {
    val kind = if (item.kind == QUEUE_KIND_STEERING) QUEUE_KIND_FOLLOW_UP else QUEUE_KIND_STEERING
    val targetLen = snapshot.count { it.kind == kind }
    val fromIndex = if (item.index >= 0) item.index else 0
    return QueueKindTarget(kind, minOf(fromIndex, targetLen))
}

/** 切 kind 计划：请求省略 `to.index`（`omitIndex: true`，服务端按同一公式钳制）；本地乐观预演用 [QueueMovePlan.next]。 */
fun toggleKindPlan(rows: List<QueueItem>, id: String): QueueMovePlan? {
    val fromPos = rows.indexOfFirst { !it.id.isNullOrEmpty() && it.id == id }
    if (fromPos < 0) return null
    val item = rows[fromPos]
    val to = toggleKindTarget(item, rows)
    return QueueMovePlan(
        id = id,
        fromKind = item.kind,
        fromIndex = item.index,
        toKind = to.kind,
        toIndex = to.index,
        omitIndex = true,
        noop = false,
        next = moveQueueRows(rows, fromPos, item, to.kind, to.index),
    )
}

/** 来源徽标文案（system → 带 tag；unknown → 外部；user 无徽标；旧帧 legacy 不显示）。 */
fun sourceBadgeOf(item: QueueItem): String? {
    if (item.legacy) return null
    if (item.source == QUEUE_SOURCE_SYSTEM) {
        val tag = item.sourceTag?.source?.takeIf { it.isNotBlank() }?.let { source ->
            val kind = item.sourceTag.kind?.takeIf { it.isNotBlank() }
            if (kind != null) "$source:$kind" else source
        }
        return if (tag.isNullOrBlank()) Strings.t("queue.sourceSystemPlain")
        else Strings.t("queue.sourceSystem", "tag" to tag)
    }
    if (item.source == QUEUE_SOURCE_UNKNOWN) return Strings.t("queue.sourceUnknown")
    return null
}

/** 上移/下移按钮是否可用：首项不可上移、末项不可下移、locked 扩展位与 in-flight 单飞禁用。 */
fun queueMoveEnabled(item: QueueItem, delta: Int, kindCount: Int, inFlight: Boolean): Boolean {
    if (item.locked || inFlight) return false
    return if (delta < 0) item.index > 0 else item.index < kindCount - 1
}

/** kind 切换 chip 是否可用：locked 扩展位与 in-flight 单飞禁用（本轮服务端 locked 恒 false，不锁系统项）。 */
fun queueKindToggleEnabled(item: QueueItem, inFlight: Boolean): Boolean = !item.locked && !inFlight

/** kind 文案（插队/排队）。 */
fun queueKindLabel(kind: String): String =
    if (kind == QUEUE_KIND_STEERING) Strings.t("queue.kindSteering") else Strings.t("queue.kindQueue")

/** kind 切换 chip 文案：`排队→插队` / `插队→排队`。 */
fun queueKindToggleLabel(item: QueueItem): String {
    val target = if (item.kind == QUEUE_KIND_STEERING) QUEUE_KIND_FOLLOW_UP else QUEUE_KIND_STEERING
    return Strings.t("queue.kindSwitchLabel", "from" to queueKindLabel(item.kind), "to" to queueKindLabel(target))
}

/** kind 切换 chip 的无障碍文案。 */
fun queueKindToggleDescription(item: QueueItem): String {
    val target = if (item.kind == QUEUE_KIND_STEERING) QUEUE_KIND_FOLLOW_UP else QUEUE_KIND_STEERING
    return Strings.t("queue.kindSwitchDesc", "kind" to queueKindLabel(target), "text" to queueDisplayText(item.text))
}

/** 把行数组套回队列快照（乐观更新用；保留 version 等既有字段）。 */
fun queueWithRows(prev: QueueSnapshot, rows: List<QueueItem>): QueueSnapshot {
    val normalized = normalizeQueueItems(rows)
    return QueueSnapshot(
        steering = normalized.filter { it.kind == QUEUE_KIND_STEERING }.map { it.text },
        followUp = normalized.filter { it.kind == QUEUE_KIND_FOLLOW_UP }.map { it.text },
        items = normalized,
        version = prev.version,
        versionKnown = prev.versionKnown,
        known = prev.known,
    )
}

/**
 * 权威队列快照合并（version 单调，对齐 web `applyQueueSnapshot`）：
 *  - 帧带更旧 version → 丢弃（stale=true，保持当前快照）；
 *  - [inFlight]（本端有乐观操作在飞）且帧 version 不高于当前 → 丢弃（中间/旧帧不闪回）；
 *  - [resetVersion]（epoch 变化/hub 重启 ⇒ shadow version 重置）：忽略 prev version，直接接受帧；
 *  - 旧服务端帧（无 items）保留 `items = null`（UI 隐藏新控件、走旧文本差口径）。
 */
fun applyQueueSnapshot(
    prev: QueueSnapshot?,
    frame: QueueSnapshot,
    inFlight: Boolean = false,
    resetVersion: Boolean = false,
): QueueSnapshotMerge {
    val prevVersion = prev?.version?.takeIf { prev.versionKnown }
    val frameVersion = frame.version.takeIf { frame.versionKnown }
    if (!resetVersion && prev != null && prevVersion != null && frameVersion != null) {
        if (frameVersion < prevVersion) return QueueSnapshotMerge(prev, true)
        if (inFlight && frameVersion <= prevVersion) return QueueSnapshotMerge(prev, true)
    }
    val hasItems = frame.items != null
    val rows = queueItemsOf(frame.steering, frame.followUp, frame.items)
    val version = if (resetVersion) frameVersion ?: 0 else frameVersion ?: prevVersion ?: 0
    val versionKnown = if (resetVersion) frameVersion != null else frameVersion != null || prevVersion != null
    val next = QueueSnapshot(
        steering = frame.steering,
        followUp = frame.followUp,
        items = if (hasItems) rows else null,
        version = version,
        versionKnown = versionKnown,
        known = frame.known,
    )
    return QueueSnapshotMerge(next, false)
}

/**
 * 附件登记按队列项 id 对账/重排（对齐 web `reconcileQueuedAttachments`）：id 优先（改序/切 kind 后附件
 * 跟着项走），但 id 命中还须文本一致（hub 重启/影子重建后 id 会复用，只认 id 会把附件串到别项）；
 * 文本不符或无 id 的记录按文本 FIFO 认领当前行并回写 id；未被任何当前行认领的记录丢弃。
 */
fun reconcileQueuedAttachments(records: List<QueuedAttachmentRecord>, nextRows: List<QueueItem>): List<QueuedAttachmentRecord> {
    if (records.isEmpty() || nextRows.isEmpty()) return emptyList()
    val idToRow = HashMap<String, Int>()
    nextRows.forEachIndexed { i, row ->
        val rid = row.id
        if (!rid.isNullOrEmpty()) idToRow.putIfAbsent(rid, i)
    }
    val taken = HashMap<Int, QueuedAttachmentRecord>()
    val claimed = HashSet<Int>()
    records.forEachIndexed { ri, record ->
        val rid = record.id
        if (rid.isNullOrEmpty()) return@forEachIndexed
        val rowIndex = idToRow[rid] ?: return@forEachIndexed
        if (!taken.containsKey(rowIndex) && nextRows[rowIndex].text == record.text) {
            taken[rowIndex] = record
            claimed += ri
        }
    }
    records.forEachIndexed { ri, record ->
        if (ri in claimed) return@forEachIndexed
        val found = nextRows.indices.firstOrNull { i -> !taken.containsKey(i) && nextRows[i].text == record.text } ?: return@forEachIndexed
        taken[found] = record
    }
    val out = ArrayList<QueuedAttachmentRecord>(taken.size)
    nextRows.forEachIndexed { i, row ->
        val record = taken[i] ?: return@forEachIndexed
        val rid = row.id
        out += if (!rid.isNullOrEmpty()) record.copy(id = rid) else record
    }
    return out
}

/** 按当前会话把附件登记按 id 重排/回收（空表删键，不改入参）。 */
fun reconcileQueuedAttachmentsInMap(
    map: Map<String, List<QueuedAttachmentRecord>>,
    sessionId: String,
    nextRows: List<QueueItem>,
): Map<String, List<QueuedAttachmentRecord>> {
    val before = map[sessionId].orEmpty()
    val next = reconcileQueuedAttachments(before, nextRows)
    return if (next.isNotEmpty()) map + (sessionId to next) else map - sessionId
}

/** `/queue/move` 请求体构造：同 kind 带 `to.index`；切 kind 省略 `to.index`；`expectedVersion`/`opId` 可选。 */
fun queueMoveRequestBody(plan: QueueMovePlan, expectedVersion: Int?, opId: String?): QueueMoveRequest =
    QueueMoveRequest(
        itemId = plan.id,
        fromKind = plan.fromKind,
        fromIndex = plan.fromIndex,
        toKind = plan.toKind,
        toIndex = if (plan.omitIndex) null else plan.toIndex,
        omitIndex = plan.omitIndex,
        expectedVersion = expectedVersion,
        opId = opId?.takeIf { it.isNotBlank() },
    )

/**
 * 拖动计划：同组内走 [movePlan]；跨组分支第一阶段不接线（Stage 4 放开）——返回 null，不产生 move 请求。
 */
fun dragPlan(rows: List<QueueItem>, id: String, toKind: String, toIndex: Int?): QueueMovePlan? {
    val item = rows.firstOrNull { !it.id.isNullOrEmpty() && it.id == id } ?: return null
    if (toKind != item.kind) return null // 第一阶段不接线（Stage 4 放开）：跨组拖动不产生 move 请求
    return movePlan(rows, id, toKind, toIndex)
}


/* ---------- R5：user_message 到达即清本地排队状态（排队消息已发出仍留在暂存区） ---------- */

/**
 * [removeDeliveredQueuedText] 的结果：清理后的两份文本队列、`items`（旧服务端 null 保持 null）
 * 与被移除的原文（消费附件登记用；未命中为空列表）。
 */
data class QueueDeliveryCleanup(
    val steering: List<String>,
    val followUp: List<String>,
    val items: List<QueueItem>?,
    val removedTexts: List<String>,
)

/**
 * 文本匹配：trim 后精确相等，或 delivered 以「candidate + `\n\n`」开头（pi 带图时在正文后追加
 * `\n\n<尺寸提示>`，agent-session.js:819-828），或剥掉 `[附件]` 尾注后的正文键相等（空文本/空正文不匹配）。
 */
private fun queueDeliveryMatches(candidate: String, deliveredRaw: String, deliveredBody: String): Boolean {
    val c = candidate.trim()
    if (c.isEmpty()) return false
    if (c == deliveredRaw) return true
    if (deliveredRaw.startsWith("$c\n\n")) return true
    if (deliveredBody.isEmpty()) return false
    return stripQueuedAttachments(c).text.trim() == deliveredBody
}

/**
 * 「user_message 已到达」⇒ 按回显文本把对应排队项从本地状态移除（R5，不依赖 queue 帧）：
 * 匹配按 steering 优先、再 followUp FIFO 只移除一条；`items` 非 null 时移除对应 kind 第一行同文本项，
 * 并把 index 重排为「steering 在前、followUp 在后」的 kind 内下标；未命中原样返回（不制造改动）；
 * `removedTexts` 返回被移除原文（供 [dropQueuedAttachments] 按同文本消费附件登记）。
 */
fun removeDeliveredQueuedText(
    steering: List<String>,
    followUp: List<String>,
    items: List<QueueItem>?,
    deliveredText: String,
): QueueDeliveryCleanup {
    val deliveredRaw = deliveredText.trim()
    val unchanged = QueueDeliveryCleanup(steering = steering, followUp = followUp, items = items, removedTexts = emptyList())
    if (deliveredRaw.isEmpty()) return unchanged
    val deliveredBody = stripQueuedAttachments(deliveredRaw).text.trim()
    fun matches(text: String): Boolean = queueDeliveryMatches(text, deliveredRaw, deliveredBody)
    fun removeItem(kind: String, rows: List<QueueItem>): List<QueueItem> {
        val hit = rows.indexOfFirst { it.kind == kind && matches(it.text) }
        val rest = rows.toMutableList()
        if (hit >= 0) rest.removeAt(hit)
        return normalizeQueueItems(rest)
    }
    val steeringIndex = steering.indexOfFirst(::matches)
    if (steeringIndex >= 0) {
        val removed = steering[steeringIndex]
        return QueueDeliveryCleanup(
            steering = steering.toMutableList().also { it.removeAt(steeringIndex) },
            followUp = followUp,
            items = items?.let { removeItem(QUEUE_KIND_STEERING, it) },
            removedTexts = listOf(removed),
        )
    }
    val followUpIndex = followUp.indexOfFirst(::matches)
    if (followUpIndex >= 0) {
        val removed = followUp[followUpIndex]
        return QueueDeliveryCleanup(
            steering = steering,
            followUp = followUp.toMutableList().also { it.removeAt(followUpIndex) },
            items = items?.let { removeItem(QUEUE_KIND_FOLLOW_UP, it) },
            removedTexts = listOf(removed),
        )
    }
    return unchanged
}

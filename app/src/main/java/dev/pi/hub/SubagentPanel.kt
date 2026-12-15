package dev.pi.hub

/**
 * 子代理只读页的排版判据（android-subagent-panel-r1 P2 + android-subagent-ui-r1 P4）：折叠/展开、
 * 有界预览、附件紧凑行、横幅判据、过程组分组与工具摘要。
 *
 * 只放**纯函数**（无 Android 依赖，单测 [SubagentPanelTest] 直接跑）：谁可折叠、首条任务默认折起、
 * 用户显式点击后的展开/收起态、折叠预览截断、附件 chip 列表、steer 可用时的横幅、过程组与工具摘要。
 * 状态归属与副作用在 `SubagentUi.kt#SubagentChildScreen`（按 `view.token` 的本地 remember，不写 prefs、不发请求）。
 */

/** 折叠态预览最多显示几行（有界预览，避免首次任务把整页占满；android-subagent-ui-r1 收紧 4→2）。 */
const val SUBAGENT_PREVIEW_MAX_LINES = 2

/** 折叠态预览最多显示多少字符（单行超长 `x`.repeat(4000) 的兜底上界）。 */
const val SUBAGENT_PREVIEW_MAX_CHARS = 96

/** 非首条 user 消息「长到值得给折叠控件」的字符阈值。 */
const val SUBAGENT_COLLAPSE_TEXT_THRESHOLD = 160

/** 折叠态最多露几行附件 chip（其余收进「共 N 个」摘要行）。 */
const val SUBAGENT_COLLAPSED_ATTACHMENT_ROWS = 2

/** 展开/收起控件的唯一文案拼写（纯函数给出，UI 只负责画与点）。 */
const val SUBAGENT_EXPAND_TEXT = "展开"
const val SUBAGENT_COLLAPSE_TEXT = "收起"

/** 无障碍文案（`contentDescription`）：首条 user 消息 = 子代理任务派发，其余 = 普通消息。 */
const val SUBAGENT_EXPAND_TASK_DESC = "展开子代理任务"
const val SUBAGENT_COLLAPSE_TASK_DESC = "收起子代理任务"
const val SUBAGENT_EXPAND_MESSAGE_DESC = "展开这条消息"
const val SUBAGENT_COLLAPSE_MESSAGE_DESC = "收起这条消息"

/** 一条消息的折叠呈现（[collapsible] 为 false 时其余字段为空串/false，UI 不挂控件）。 */
data class SubagentMessageFold(
    val collapsible: Boolean,
    val collapsed: Boolean,
    /** 折叠态给有界预览，展开态给全文。 */
    val preview: String,
    val toggleLabel: String,
    val toggleDescription: String,
)

/** 附件一行 chip 的紧凑文案（只给种类 + 文件名，不铺开文档正文）。 */
data class SubagentAttachmentChip(
    val label: String,
    val kind: String,
    val isImage: Boolean,
)

/** 首条 user 消息的下标（子代理任务派发）；没有 user 消息 = -1。 */
fun subagentFirstUserIndex(messages: List<ChatMessage>): Int =
    messages.indexOfFirst { it.role == "user" }

/** 非首条 user 消息是否长到值得给折叠控件（超过阈值行数或字符数）。 */
fun subagentUserLongText(text: String): Boolean {
    val norm = text.replace("\r\n", "\n").trim()
    if (norm.isEmpty()) return false
    if (norm.split("\n").size > SUBAGENT_PREVIEW_MAX_LINES) return true
    return norm.length > SUBAGENT_COLLAPSE_TEXT_THRESHOLD
}

/**
 * 用户显式点击后的展开/收起态；`userExpanded = null` = 还没点过 ⇒ 走默认：
 * 首条 user（子代理任务派发）默认**折叠**，其余默认展开。
 */
fun subagentUserCollapsed(isFirstUser: Boolean, userExpanded: Boolean?): Boolean =
    when (userExpanded) {
        null -> isFirstUser
        true -> false
        false -> true
    }

/**
 * 折叠态有界预览：最多 [maxLines] 行、最多 [maxChars] 字符，被截断时末尾补「…」；
 * 空文本返回空串。展开态不调用它（展开态返回全文）。
 */
fun subagentFoldPreview(
    text: String,
    maxLines: Int = SUBAGENT_PREVIEW_MAX_LINES,
    maxChars: Int = SUBAGENT_PREVIEW_MAX_CHARS,
): String {
    val norm = text.replace("\r\n", "\n").trim()
    if (norm.isEmpty()) return ""
    val lines = norm.split("\n")
    val headLines = lines.take(maxLines.coerceAtLeast(1))
    var out = headLines.joinToString("\n")
    val truncatedLines = lines.size > headLines.size
    val truncatedChars = out.length > maxChars
    if (truncatedChars) out = out.take(maxChars.coerceAtLeast(0))
    if (truncatedLines || truncatedChars) out += "…"
    return out
}

/**
 * 一条 user 消息的折叠呈现：可折叠 = 首条 user（任务派发）或长文本或带附件；
 * 否则不折叠（返回 [SubagentMessageFold.collapsible] = false）。
 */
fun subagentUserFold(
    role: String,
    text: String,
    hasAttachments: Boolean,
    isFirstUser: Boolean,
    userExpanded: Boolean? = null,
): SubagentMessageFold {
    if (role != "user") return SubagentMessageFold(false, false, "", "", "")
    val normalized = text.replace("\r\n", "\n").trim()
    val foldedPreview = subagentFoldPreview(text)
    // 首条 user 只有「折叠后确实会少显示内容」才给控件：短 prompt 预览 == 全文 ⇒
    // 画一个点了正文不变的「展开/收起」只是骗点击（独立复核 P2-2）。
    val firstUserHidesText = foldedPreview != normalized
    val collapsible = hasAttachments || subagentUserLongText(text) || (isFirstUser && firstUserHidesText)
    if (!collapsible) return SubagentMessageFold(false, false, "", "", "")
    val collapsed = subagentUserCollapsed(isFirstUser, userExpanded)
    return SubagentMessageFold(
        collapsible = true,
        collapsed = collapsed,
        preview = if (collapsed) foldedPreview else text,
        toggleLabel = if (collapsed) SUBAGENT_EXPAND_TEXT else SUBAGENT_COLLAPSE_TEXT,
        toggleDescription = when {
            collapsed && isFirstUser -> SUBAGENT_EXPAND_TASK_DESC
            collapsed -> SUBAGENT_EXPAND_MESSAGE_DESC
            isFirstUser -> SUBAGENT_COLLAPSE_TASK_DESC
            else -> SUBAGENT_COLLAPSE_MESSAGE_DESC
        },
    )
}

/** 从正文清单取第 [index] 条的折叠呈现（越界返回不可折叠，不抛）；[userExpanded] 来自本地 remember。 */
fun subagentMessageFold(
    messages: List<ChatMessage>,
    index: Int,
    userExpanded: Boolean? = null,
): SubagentMessageFold {
    val msg = messages.getOrNull(index) ?: return SubagentMessageFold(false, false, "", "", "")
    return subagentUserFold(
        role = msg.role,
        text = msg.text,
        hasAttachments = msg.attachments.isNotEmpty(),
        isFirstUser = index == subagentFirstUserIndex(messages),
        userExpanded = userExpanded,
    )
}

/** 附件 → 紧凑 chip（种类「图片/文档」+ 文件名；空名兜底「附件」）。 */
fun subagentAttachmentChips(attachments: List<MessageAttachment>): List<SubagentAttachmentChip> =
    attachments.map { att ->
        SubagentAttachmentChip(
            label = att.name.trim().ifEmpty { "附件" },
            kind = if (att.isImage) "图片" else "文档",
            isImage = att.isImage,
        )
    }

/** 折叠态下实际露出的附件行（有界 = [SUBAGENT_COLLAPSED_ATTACHMENT_ROWS]；展开态全给）。 */
fun subagentVisibleAttachments(
    attachments: List<MessageAttachment>,
    collapsed: Boolean,
): List<SubagentAttachmentChip> {
    val chips = subagentAttachmentChips(attachments)
    return if (collapsed) chips.take(SUBAGENT_COLLAPSED_ATTACHMENT_ROWS) else chips
}

/** 附件摘要行：`附件 3 个 · 图片 1 · 文档 2`（空表 = 空串，UI 据此不挂摘要行）。 */
fun subagentAttachmentSummary(attachments: List<MessageAttachment>): String {
    if (attachments.isEmpty()) return ""
    val images = attachments.count { it.isImage }
    val docs = attachments.size - images
    return buildString {
        append("附件 ").append(attachments.size).append(" 个")
        if (images > 0) append(" · 图片 ").append(images)
        if (docs > 0) append(" · 文档 ").append(docs)
    }
}

/**
 * 只读横幅文案（android-subagent-ui-r1）：steer 可用时**不挂**「只读：子代理会话」横幅
 * （服务端子会话恒 `readOnly:true`，「能否插话」只由 caps 里有没有 `subagent-steer` 决定）；
 * caps 不含能力位（旧 hub / 409 server_no_steer 之后）仍保留原提示。
 * 原 [subagentReadOnlyNote] 判据与常量 [SUBAGENT_READ_ONLY_NOTE] 保留（check-ui #73 锚点）。
 */
fun subagentChildNote(note: String, steerAvailable: Boolean): String =
    if (steerAvailable) "" else note

/**
 * 子代理正文的展示条目（显式入口，委托主展示层 [buildDisplayItems]）：
 * user / 正文非空 assistant / error 独立成条；tool / toolResult / 仅思考 assistant 折进过程组。
 */
internal fun subagentDisplayItems(
    messages: List<ChatMessage>,
    streaming: Boolean = false,
): List<DisplayItem> = buildDisplayItems(messages, streaming)

/** 过程组默认折叠：`userExpanded = null`（还没点过）⇒ 折叠，用户显式点开后才展开。 */
fun subagentProcessCollapsed(userExpanded: Boolean?): Boolean = userExpanded != true

/** 工具行折叠态的纯数据摘要（工具名 / 完成失败 / 耗时 / 首行摘要）；排版与点击展开在 UI。 */
data class SubagentToolSummary(
    val name: String,
    val state: String,
    val duration: String,
    val detail: String,
    val isError: Boolean,
)

/**
 * 工具消息摘要：工具名缺失兜底 `tool`；未完成 = 执行中…；完成/失败按 `isError`；
 * 耗时复用 [formatDurationLabel]（空/负值不给，不编造）；首行摘要取输出第一条非空行。
 */
fun subagentToolSummary(msg: ChatMessage): SubagentToolSummary {
    val name = msg.toolName?.trim()?.takeIf { it.isNotEmpty() } ?: "tool"
    val state = when {
        !msg.toolDone -> "执行中…"
        msg.isError -> "失败"
        else -> "完成"
    }
    val duration = if (msg.toolDone) formatDurationLabel(msg.durationMs) else ""
    val detail = msg.text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: ""
    return SubagentToolSummary(name, state, duration, detail, msg.isError)
}

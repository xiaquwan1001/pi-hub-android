package dev.pi.hub

/**
 * rewind-any-point-r1（N6）：「回退到任意点位」的**纯逻辑**（无 Android / 无 Compose / 无 org.json，
 * 离线单测 `RewindPointsTest`）。
 *
 * 数据源是 `GET /v1/sessions/:id/entries` 的原始条目树（append-only：`{id,parentId,type,message|content}`）。
 * 这里把它算成可回退点列表 + 二次确认判据，口径与网页 `pi-hub-web/rewind-points.js` 一致
 * （PLAN §1 S2/S3、§3 键表）：
 *
 * - 过滤（rewind-fidelity-r1 PLAN §3）：默认列 `message` / `custom_message` 标量类型条目 + 默认新增
 *   `bashExecution`（message role）/ `compaction` / `branch_summary` / `systemEntry`（message role `system`）；
 *   `includeAll=true` 时再列记账/设置条目 `label` / `model_change` / `thinking_level_change` / `context_edit` /
 *   `custom` / `session_info`；`usage` 永远不列、未知 type 不列；排队中的消息没有 entry id，天然不进这条入口；
 * - 落点（对齐 pi `resolveTreeNavigationTarget`）：user / custom_message ⇒ `landing:"before"`
 *   （leaf 移到其 `parentId`）；其它（assistant / 中断 / toolResult / 新增类型）⇒ `landing:"at"`（leaf = 该条目）；
 * - 分类：`user` / `system`（【pi:…】注入的 user 条目，判据复用 [notifyTagOf]）/ `assistant` /
 *   `interrupted`（assistant 且 `stopReason=="aborted"`）/ `toolResult` / `customMessage` /
 *   `bashExecution` / `compaction` / `branchSummary` / `systemEntry`（+ includeAll 的 settings 类型）；
 * - 活动路径：从 `leafId` 沿 `parentId` 回溯（环/缺父安全）；`includeOffPath` 时其余条目按 append 顺序
 *   追加（`onActivePath=false`）；
 * - `warning="dangling_tool_call"`：目标路径（root→该点）上 assistant 的 toolCall id 没有被路径上
 *   toolResult 的 `toolCallId` 全覆盖（与 server §S1 warnings 同口径）。
 *
 * 动作仍走既有 `POST /v1/sessions/:id/command {text:"/tree <entryId>"}`（[rewindCommandText] 委托
 * [editRewindCommand]）；**不** fork、不换会话、不自动发送。这里不发起任何请求。
 */

internal const val REWIND_KIND_USER = "user"
internal const val REWIND_KIND_SYSTEM = "system"
internal const val REWIND_KIND_ASSISTANT = "assistant"
internal const val REWIND_KIND_INTERRUPTED = "interrupted"
internal const val REWIND_KIND_TOOL_RESULT = "toolResult"
internal const val REWIND_KIND_CUSTOM = "customMessage"
internal const val REWIND_KIND_BASH_EXECUTION = "bashExecution"
internal const val REWIND_KIND_COMPACTION = "compaction"
internal const val REWIND_KIND_BRANCH_SUMMARY = "branchSummary"
internal const val REWIND_KIND_SYSTEM_ENTRY = "systemEntry"
internal const val REWIND_KIND_LABEL = "label"
internal const val REWIND_KIND_MODEL_CHANGE = "modelChange"
internal const val REWIND_KIND_THINKING_LEVEL_CHANGE = "thinkingLevelChange"
internal const val REWIND_KIND_CONTEXT_EDIT = "contextEdit"
internal const val REWIND_KIND_CUSTOM_ENTRY = "custom"
internal const val REWIND_KIND_SESSION_INFO = "sessionInfo"

internal const val REWIND_LANDING_BEFORE = "before"
internal const val REWIND_LANDING_AT = "at"

internal const val REWIND_WARN_DANGLING_TOOL_CALL = "dangling_tool_call"

/** 预览单行上限（与 `Api.kt#ENTRY_PREVIEW_MAX` 同口径；单行放得下）。 */
internal const val REWIND_PREVIEW_MAX = 60

/** 一条 `entries` 原始条目的纯数据投影（字段取自 pi `get_entries` 的 entry 形状）。 */
data class RewindEntry(
    val id: String,
    val parentId: String? = null,
    val type: String,
    val role: String? = null,
    val text: String = "",
    val stopReason: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val isError: Boolean = false,
    /** assistant content 里 `type:"toolCall"` 块的 id 列表（toolCall 没有独立 entry id，锚点落在 assistant 条目）。 */
    val toolCallIds: List<String> = emptyList(),
    /** 与 [toolCallIds] 同序的 toolCall 名称（`pickerKindToolCall` 的 `{name}`）。 */
    val toolCallNames: List<String> = emptyList(),
    /** `compaction` / `branch_summary` 条目的摘要预览。 */
    val summary: String = "",
    /** `label` 条目的标签文本预览。 */
    val label: String = "",
    /** `model_change` 条目的模型 id 预览。 */
    val modelId: String = "",
    /** `thinking_level_change` 条目的档位预览。 */
    val thinkingLevel: String = "",
    /** `custom` 条目的自定义类型预览。 */
    val customType: String = "",
    /** `context_edit` 条目的目标 entry id 预览。 */
    val targetId: String = "",
    /** `session_info` 条目的会话名预览。 */
    val sessionName: String = "",
    /** `bashExecution` 条目的命令预览（缺失时退回正文 text）。 */
    val command: String = "",
)

/** 一个可回退点。 */
data class RewindPoint(
    val entryId: String,
    val kind: String,
    val landing: String,
    /** `rewind.pickerKind*` 文案键（按 kind/工具调用节点选定，占位符见 [toolName]）。 */
    val labelKey: String,
    val toolName: String? = null,
    val preview: String = "",
    val onActivePath: Boolean = true,
    val warning: String? = null,
    /** `/tree <entryId>` 之后 leaf 应落在哪（before ⇒ parentId，at ⇒ entryId）；测试可对账。 */
    val expectedLeaf: String? = null,
)

/** 确认判据（R9 D1 起流式中不再死拒：`CONFIRM` + `abortFirst`，客户端先 abort 等 settled 再 `/tree`）。 */
internal enum class RewindConfirmAction { DISABLED, CONFIRM }

internal data class RewindConfirmPlan(
    val action: RewindConfirmAction,
    /** 只有 `action == CONFIRM` 时为 true（有 dangling toolCall 警告，确认文案要拼接 `confirmWarnBody`）。 */
    val warn: Boolean = false,
    /** disabled 时的提示键（`rewind.confirmReadOnly` / `rewind.confirmNoEntry`）。 */
    val messageKey: String? = null,
    /**
     * D1（2026-12-22 父会话裁定）：流式中点击回退时先 abort 当前 run、等至非 streaming/settled 后
     * 立即执行 `/tree`（不再用 `rewind.confirmBusy` 死拒；abort 失败才给诚实提示）。
     * attach relay rewind 可用（`attachRewind=true`）时为 false：`/tree` 由 owner handler 自己
     * abort+waitIdle，客户端不得先打会 409 的 `/abort`。
     */
    val abortFirst: Boolean = false,
)

/**
 * 「能不能回退」判据（纯函数）：
 * 只读 ⇒ disabled（`rewind.confirmReadOnly`）；没有可定位 entry ⇒ disabled（`rewind.confirmNoEntry`）；
 * 其余 ⇒ confirm（有 warning 时 `warn=true`）——**流式中也给 confirm**，只是默认 `abortFirst=true`（D1）；
 * `attachRewind=true` 时不标 `abortFirst`（owner handler 自己 abort+waitIdle）。
 * user 选择器点也统一 confirm（气泡 ✎ 仍走既有行内编辑，不进本函数）。
 */
internal fun rewindConfirmPlan(
    streaming: Boolean,
    readOnly: Boolean,
    hasEntry: Boolean,
    warning: String? = null,
    attachRewind: Boolean = false,
): RewindConfirmPlan =
    when {
        readOnly -> RewindConfirmPlan(RewindConfirmAction.DISABLED, messageKey = "rewind.confirmReadOnly")
        !hasEntry -> RewindConfirmPlan(RewindConfirmAction.DISABLED, messageKey = "rewind.confirmNoEntry")
        else -> RewindConfirmPlan(
            RewindConfirmAction.CONFIRM,
            warn = !warning.isNullOrBlank(),
            abortFirst = streaming && !attachRewind,
        )
    }

/**
 * 「回退到该 entry」发给 hub 的同会话换叶命令（零协议变更：复用内置 `/tree <entryId>`）。
 * 与 [editRewindCommand] 同口径（后者是既有「编辑并发送」的构造器，已由 #97 钉住）；
 * 这里委托它，避免两处字面量漂移。
 */
internal fun rewindCommandText(entryId: String): String = editRewindCommand(entryId)

/**
 * 聊天行「回到此处」可用的 entry id（纯函数，rewind-entry 入口统一走它）：
 * 有非空 entryId 就用它（trim 后），空/空白/缺失 ⇒ null。
 *
 * - 思考块：所属 assistant message 的 entryId（assistant 行自带）；
 * - 工具调用块：同样锚定所属 assistant message 的 entryId（`historyAssistantRows` 映射，toolCall 无独立 entry）；
 * - 已进入对话的系统通知（`【pi:…】` 注入 user 行）：user 条目自身 entryId；
 * - `custom_message` 条目不进聊天行（`/history` 不投影），只能从选择器入口进入，本函数不猜它的锚点。
 *
 * 返回 null 时调用方必须走 `rewind.confirmNoEntry` 诚实提示（旧会话缺 entryId / 流式中尚未落盘的 live 行），
 * **不**编造 entry id。落点（before/at）由 pi 原生 `resolveTreeNavigationTarget` 在服务端 `/tree` 决定：
 * user / 系统通知 / custom_message ⇒ `before`（leaf=parentId），assistant / 中断 / toolResult ⇒ `at`（leaf=entry）。
 */
internal fun rewindHereEntryId(entryId: String?): String? =
    entryId?.trim()?.takeIf { it.isNotEmpty() }

/** 「回退到任意点位」选择器状态（`UiState.rewindPicker`）：非 null = 弹层开着。 */
data class RewindPickerState(
    val sessionId: String,
    val entries: List<RewindEntry> = emptyList(),
    val leafId: String? = null,
    val includeOffPath: Boolean = false,
    val includeAll: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
) {
    /** 原始条目为空（非 live 诚实空集 / 新会话）⇒ 界面显示 `rewind.pickerInactive`，不假装有点位。 */
    val inactive: Boolean get() = entries.isEmpty() && !loading && error == null

    /** 当前开关下的可回退点（纯函数现算，不缓存第二份真源）。 */
    val points: List<RewindPoint> get() = rewindPointsFromEntries(entries, leafId, includeOffPath, includeAll)
}

/** 二次确认弹层状态（`UiState.rewindConfirm`）：非 null 就弹 `RewindConfirmDialog`。 */
data class RewindConfirmState(val entryId: String, val warn: Boolean = false)

/* --------------------------- 解析：entries 原始 JSON → RewindEntry --------------------------- */

/**
 * 解析 `/entries` 的每条原始条目 JSON 文本（`SessionEntry.raw`）：坏行跳过、不崩。
 * 只认需要的字段，不依赖 `org.json`（纯 Kotlin，JVM 单测可直调）。
 */
internal fun parseRewindEntries(rawEntries: List<String>): List<RewindEntry> =
    rawEntries.mapNotNull { raw -> parseRewindEntry(raw) }

internal fun parseRewindEntry(raw: String): RewindEntry? {
    val obj = runCatching { RewindJson.parse(raw) }.getOrNull() as? Map<*, *> ?: return null
    val id = (obj["id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val type = (obj["type"] as? String)?.takeIf { it.isNotBlank() } ?: "entry"
    val parentId = (obj["parentId"] as? String)?.takeIf { it.isNotBlank() }
    val msg = obj["message"] as? Map<*, *>
    val content = msg?.get("content") ?: obj["content"]
    val calls = toolCallsOf(content)
    fun field(key: String): String? =
        (msg?.get(key) as? String)?.takeIf { it.isNotBlank() }
            ?: (obj[key] as? String)?.takeIf { it.isNotBlank() }
    return RewindEntry(
        id = id,
        parentId = parentId,
        type = type,
        role = (msg?.get("role") as? String)?.takeIf { it.isNotBlank() },
        text = textOfContent(content),
        stopReason = field("stopReason"),
        toolCallId = field("toolCallId"),
        toolName = field("toolName"),
        isError = (msg?.get("isError") as? Boolean) ?: (obj["isError"] as? Boolean) ?: false,
        toolCallIds = calls.ids,
        toolCallNames = calls.names,
        summary = field("summary") ?: "",
        label = field("label") ?: "",
        modelId = field("modelId") ?: "",
        thinkingLevel = field("thinkingLevel") ?: "",
        customType = field("customType") ?: "",
        targetId = field("targetId") ?: "",
        sessionName = field("name") ?: "",
        command = field("command") ?: "",
    )
}

private class ToolCallSummary(val ids: List<String>, val names: List<String>)

/** assistant content 里的 `{"type":"toolCall","id":…,"name":…}` 块（其它块跳过）。 */
private fun toolCallsOf(content: Any?): ToolCallSummary {
    val blocks = content as? List<*> ?: return ToolCallSummary(emptyList(), emptyList())
    val ids = ArrayList<String>()
    val names = ArrayList<String>()
    for (b in blocks) {
        val m = b as? Map<*, *> ?: continue
        if ((m["type"] as? String) != "toolCall") continue
        val id = (m["id"] as? String)?.takeIf { it.isNotBlank() }
        val name = ((m["name"] as? String) ?: (m["toolName"] as? String))?.takeIf { it.isNotBlank() }
        if (id != null) {
            ids += id
            names += name ?: ""
        } else if (name != null) {
            // 没有 id 的坏 toolCall 块没法和 toolResult 配对，但名字仍可给「工具调用」文案。
            names += name
        }
    }
    return ToolCallSummary(ids, names)
}

/** message/custom_message 的 content（字符串或 `[{type:"text",text}]` 块数组）→ 纯文本。 */
private fun textOfContent(content: Any?): String =
    when (content) {
        is String -> content
        is List<*> -> content.mapNotNull { b ->
            val m = b as? Map<*, *> ?: return@mapNotNull null
            if ((m["type"] as? String) != "text") return@mapNotNull null
            (m["text"] as? String)?.takeIf { it.isNotBlank() }
        }.joinToString(" ")
        else -> ""
    }

/* --------------------------- 可回退点计算 --------------------------- */

/**
 * 原始条目树 → 可回退点（纯函数）。活动路径按 root→leaf 顺序在前；`includeOffPath` 时把不在活动
 * 路径上的可列条目按 entries 原顺序追加在后（`onActivePath=false`）。`includeAll` 只放开 settings 类型
 * 过滤（label/model_change/thinking_level_change/context_edit/custom/session_info），不放开 `usage`。
 */
internal fun rewindPointsFromEntries(
    entries: List<RewindEntry>,
    leafId: String?,
    includeOffPath: Boolean = false,
    includeAll: Boolean = false,
): List<RewindPoint> {
    if (entries.isEmpty()) return emptyList()
    val byId = LinkedHashMap<String, RewindEntry>(entries.size)
    for (e in entries) if (!byId.containsKey(e.id)) byId[e.id] = e
    val activePath = rewindActivePath(byId, leafId)
    val activeIds = activePath.mapTo(HashSet()) { it.id }
    val out = ArrayList<RewindPoint>()
    val seen = HashSet<String>()

    fun add(entry: RewindEntry, onActive: Boolean) {
        if (!seen.add(entry.id)) return
        val cls = classifyRewind(entry, includeAll) ?: return
        val path = pathToRoot(byId, entry)
        val warning = if (cls.landing == REWIND_LANDING_AT && hasDanglingToolCall(path)) {
            REWIND_WARN_DANGLING_TOOL_CALL
        } else {
            null
        }
        val toolCallOnly = cls.kind == REWIND_KIND_ASSISTANT && entry.text.isBlank() && entry.toolCallIds.isNotEmpty()
        val labelKey = when (cls.kind) {
            REWIND_KIND_USER -> "rewind.pickerKindUser"
            REWIND_KIND_SYSTEM -> "rewind.pickerKindSystem"
            REWIND_KIND_INTERRUPTED -> "rewind.pickerKindInterrupted"
            REWIND_KIND_TOOL_RESULT -> "rewind.pickerKindToolResult"
            REWIND_KIND_CUSTOM -> "rewind.pickerKindCustomMessage"
            REWIND_KIND_BASH_EXECUTION -> "rewind.pickerKindBashExecution"
            REWIND_KIND_COMPACTION -> "rewind.pickerKindCompaction"
            REWIND_KIND_BRANCH_SUMMARY -> "rewind.pickerKindBranchSummary"
            REWIND_KIND_SYSTEM_ENTRY -> "rewind.pickerKindSystemEntry"
            REWIND_KIND_LABEL -> "rewind.pickerKindLabel"
            REWIND_KIND_MODEL_CHANGE -> "rewind.pickerKindModelChange"
            REWIND_KIND_THINKING_LEVEL_CHANGE -> "rewind.pickerKindThinkingLevelChange"
            REWIND_KIND_CONTEXT_EDIT -> "rewind.pickerKindContextEdit"
            REWIND_KIND_CUSTOM_ENTRY -> "rewind.pickerKindCustom"
            REWIND_KIND_SESSION_INFO -> "rewind.pickerKindSessionInfo"
            REWIND_KIND_ASSISTANT -> if (toolCallOnly) "rewind.pickerKindToolCall" else "rewind.pickerKindAssistant"
            else -> "rewind.pickerKindAssistant"
        }
        val toolName = when {
            cls.kind == REWIND_KIND_TOOL_RESULT ->
                entry.toolName ?: toolNameForCallOnPath(path, entry.toolCallId)
            toolCallOnly -> entry.toolCallNames.filter { it.isNotBlank() }.distinct().joinToString(", ")
                .takeIf { it.isNotBlank() }
            else -> null
        }
        out += RewindPoint(
            entryId = entry.id,
            kind = cls.kind,
            landing = cls.landing,
            labelKey = labelKey,
            toolName = toolName,
            preview = rewindPreviewFor(cls.kind, entry),
            onActivePath = onActive,
            warning = warning,
            expectedLeaf = if (cls.landing == REWIND_LANDING_BEFORE) entry.parentId else entry.id,
        )
    }

    for (e in activePath) add(e, true)
    if (includeOffPath) {
        for (e in entries) if (e.id !in activeIds) add(e, false)
    }
    return out
}

private data class RewindClass(val kind: String, val landing: String)

/**
 * 过滤 + 分类（rewind-fidelity-r1 PLAN §3）：默认列 message/custom_message + 新默认类型
 * （bashExecution/compaction/branchSummary/systemEntry）；`includeAll` 再列 settings 类型
 * （label/modelChange/thinkingLevelChange/contextEdit/custom/sessionInfo）；`usage` 永不列、未知不列。
 */
private fun classifyRewind(entry: RewindEntry, includeAll: Boolean): RewindClass? {
    when (entry.type) {
        "custom_message" -> return RewindClass(REWIND_KIND_CUSTOM, REWIND_LANDING_BEFORE)
        "compaction" -> return RewindClass(REWIND_KIND_COMPACTION, REWIND_LANDING_AT)
        "branch_summary" -> return RewindClass(REWIND_KIND_BRANCH_SUMMARY, REWIND_LANDING_AT)
        "usage" -> return null
        "message" -> return when (entry.role) {
            "user" -> RewindClass(
                if (notifyTagOf(entry.text) != null) REWIND_KIND_SYSTEM else REWIND_KIND_USER,
                REWIND_LANDING_BEFORE,
            )
            "assistant" -> RewindClass(
                if (entry.stopReason == "aborted") REWIND_KIND_INTERRUPTED else REWIND_KIND_ASSISTANT,
                REWIND_LANDING_AT,
            )
            "toolResult" -> RewindClass(REWIND_KIND_TOOL_RESULT, REWIND_LANDING_AT)
            "bashExecution" -> RewindClass(REWIND_KIND_BASH_EXECUTION, REWIND_LANDING_AT)
            "system" -> RewindClass(REWIND_KIND_SYSTEM_ENTRY, REWIND_LANDING_AT)
            else -> null
        }
    }
    if (!includeAll) return null
    return when (entry.type) {
        "label" -> RewindClass(REWIND_KIND_LABEL, REWIND_LANDING_AT)
        "model_change" -> RewindClass(REWIND_KIND_MODEL_CHANGE, REWIND_LANDING_AT)
        "thinking_level_change" -> RewindClass(REWIND_KIND_THINKING_LEVEL_CHANGE, REWIND_LANDING_AT)
        "context_edit" -> RewindClass(REWIND_KIND_CONTEXT_EDIT, REWIND_LANDING_AT)
        "custom" -> RewindClass(REWIND_KIND_CUSTOM_ENTRY, REWIND_LANDING_AT)
        "session_info" -> RewindClass(REWIND_KIND_SESSION_INFO, REWIND_LANDING_AT)
        else -> null
    }
}

/** 活动路径（root→leaf）：从 leaf 沿 parentId 回溯，环（seen）与缺父安全终止。 */
private fun rewindActivePath(byId: Map<String, RewindEntry>, leafId: String?): List<RewindEntry> {
    if (leafId.isNullOrBlank()) return emptyList()
    val out = ArrayList<RewindEntry>()
    val seen = HashSet<String>()
    var cur: RewindEntry? = byId[leafId]
    while (cur != null && seen.add(cur.id)) {
        out += cur
        cur = cur.parentId?.let { byId[it] }
    }
    out.reverse()
    return out
}

/** 从任一 entry 沿 parentId 到 root 的路径（root→该点），环安全。 */
private fun pathToRoot(byId: Map<String, RewindEntry>, start: RewindEntry): List<RewindEntry> {
    val out = ArrayList<RewindEntry>()
    val seen = HashSet<String>()
    var cur: RewindEntry? = start
    while (cur != null && seen.add(cur.id)) {
        out += cur
        cur = cur.parentId?.let { byId[it] }
    }
    out.reverse()
    return out
}

/** 路径上 assistant 的 toolCall id 是否全被路径上 toolResult 的 toolCallId 覆盖（不为空且未全覆盖 ⇒ dangling）。 */
private fun hasDanglingToolCall(path: List<RewindEntry>): Boolean {
    val calls = LinkedHashSet<String>()
    for (e in path) {
        if (e.type == "message" && e.role == "assistant") calls += e.toolCallIds
    }
    if (calls.isEmpty()) return false
    val results = HashSet<String>()
    for (e in path) {
        if (e.type == "message" && e.role == "toolResult") {
            e.toolCallId?.let { results += it }
        }
    }
    return calls.any { it !in results }
}

/** 按 toolCallId 在路径上找对应的 toolCall 名（toolResult 自身没带 toolName 时兜底）。 */
private fun toolNameForCallOnPath(path: List<RewindEntry>, toolCallId: String?): String? {
    if (toolCallId.isNullOrBlank()) return null
    for (e in path) {
        if (e.type != "message" || e.role != "assistant") continue
        val idx = e.toolCallIds.indexOf(toolCallId)
        if (idx >= 0) return e.toolCallNames.getOrNull(idx)?.takeIf { it.isNotBlank() }
    }
    return null
}

/** 按 kind 选预览字段（PLAN §3）：settings/压缩条取各自字段，bashExecution 取 command 缺则正文。 */
private fun rewindPreviewFor(kind: String, entry: RewindEntry): String = when (kind) {
    REWIND_KIND_COMPACTION, REWIND_KIND_BRANCH_SUMMARY -> rewindPreview(entry.summary)
    REWIND_KIND_LABEL -> rewindPreview(entry.label)
    REWIND_KIND_MODEL_CHANGE -> rewindPreview(entry.modelId)
    REWIND_KIND_THINKING_LEVEL_CHANGE -> rewindPreview(entry.thinkingLevel)
    REWIND_KIND_CONTEXT_EDIT -> rewindPreview(entry.targetId)
    REWIND_KIND_CUSTOM_ENTRY -> rewindPreview(entry.customType)
    REWIND_KIND_SESSION_INFO -> rewindPreview(entry.sessionName)
    REWIND_KIND_BASH_EXECUTION -> rewindPreview(entry.command.ifBlank { entry.text })
    REWIND_KIND_SYSTEM_ENTRY -> rewindPreview(entry.text)
    else -> rewindPreview(entry.text)
}

/** 预览：正文首个非空行，超 [REWIND_PREVIEW_MAX] 截断加 `…`。 */
internal fun rewindPreview(text: String): String {
    val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
    return if (line.length > REWIND_PREVIEW_MAX) line.take(REWIND_PREVIEW_MAX) + "…" else line
}

/* --------------------------- 轻量 JSON 解析（无 org.json） --------------------------- */

/**
 * 最小 JSON 解析器：只产出 `Map<String, Any?>` / `List<Any?>` / String / Double / Boolean / null。
 * 输入是 `org.json` 序列化出来的合法 JSON；坏输入抛 [IllegalArgumentException]，调用方用
 * `runCatching` 兜住（坏行跳过、不崩）。
 */
private object RewindJson {
    fun parse(text: String): Any? = RewindJsonParser(text).parse()
}

private class RewindJsonParser(private val src: String) {
    private var pos = 0

    fun parse(): Any? {
        skipWs()
        val v = readValue()
        skipWs()
        if (pos != src.length) fail("trailing")
        return v
    }

    private fun fail(msg: String): Nothing = throw IllegalArgumentException(msg)

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun readValue(): Any? {
        if (pos >= src.length) fail("eof")
        return when (src[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> {
                expect("true")
                true
            }
            'f' -> {
                expect("false")
                false
            }
            'n' -> {
                expect("null")
                null
            }
            else -> if (src[pos] == '-' || src[pos].isDigit()) readNumber() else fail("unexpected")
        }
    }

    private fun expect(word: String) {
        if (!src.startsWith(word, pos)) fail("expected $word")
        pos += word.length
    }

    private fun readObject(): Map<String, Any?> {
        pos++
        skipWs()
        val out = LinkedHashMap<String, Any?>()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return out
        }
        while (true) {
            skipWs()
            if (pos >= src.length || src[pos] != '"') fail("key")
            val key = readString()
            skipWs()
            if (pos >= src.length || src[pos] != ':') fail("colon")
            pos++
            skipWs()
            out[key] = readValue()
            skipWs()
            if (pos >= src.length) fail("eof object")
            when (src[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return out
                }
                else -> fail("object sep")
            }
        }
    }

    private fun readArray(): List<Any?> {
        pos++
        skipWs()
        val out = ArrayList<Any?>()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return out
        }
        while (true) {
            skipWs()
            out += readValue()
            skipWs()
            if (pos >= src.length) fail("eof array")
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return out
                }
                else -> fail("array sep")
            }
        }
    }

    private fun readString(): String {
        pos++
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) fail("escape eof")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) fail("unicode")
                            val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: fail("unicode hex")
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> fail("escape")
                    }
                }
                else -> sb.append(ch)
            }
        }
        fail("unterminated string")
    }

    private fun readNumber(): Double {
        val start = pos
        if (pos < src.length && src[pos] == '-') pos++
        while (pos < src.length && (src[pos].isDigit() || src[pos] in ".eE+-")) pos++
        return src.substring(start, pos).toDoubleOrNull() ?: fail("number")
    }
}

package dev.pi.hub

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 跨端行为夹具安卓侧 runner（A8）：读 classpath 资源 `intents-fixtures.json`
 * （由 `scripts/gen-intent-fixtures.mjs` 从 `.pi/plans/cross-platform/fixtures/intents/` 各 `.json` 文件
 * 逐字节合并生成），逐条喂给安卓真实纯函数并比对 `expected`。
 *
 * 口径：
 * - 按 `domain` 分派（= 真源文件名去 `.json`）：`run-visibility` → [collapseRunVisibility]、
 *   `run-landing` → [collapseRunLanding]、`jump-controls` → [jumpControlsVisibility]、
 *   `process-viewport` → [viewportInExpandedProcessMiddle]、`fold-open` → [resolveGroupExpanded]、
 *   `workspace-sort` → [orderWorkspacePaths]、`group-indicator` → [workspaceGroupIndicator]、
 *   `dequeue-plan` → [dequeuePlan]、`attachment-tap` → [attachmentTapAction]、`all-read-at` → [withAllReadAt]；
 *   `jump-direction` 是 web 独有（安卓方向判定内联在 `Ui.kt`，见真源 `sides:["web"]`）⇒ 本端显式 skip；
 *   `selection` / `menu-placement` 的条目按 `sides` 分侧（各自只有本端纯函数能对同一输入求值）；
 *   `selection` 跨端条目的共同交集是「全选当前组」：输入 `rows` 全部属当前组，安卓侧只把 `rows` 的 id
 *   按形状喂给 [selectAllTargets]（cwd 过滤/空 id/去重差异仍由单端夹具覆盖）。
 * - 计数行：`PARITY-ANDROID cases=<本端适用数> pass=<通过> fail=<失败> skip=<单端他家数>`；
 *   parity-check 读这行与 web runner 对账。
 * - 禁 `org.json`（JVM 单测里 android.jar 的 org.json 是桩，调方法即抛）：照
 *   `FixtureProtocolTest.kt` 自带一个最小递归下降解析器（对象/数组/字符串/数字/真/假/空）。
 */
class ParityFixtureTest {

    // ---------- 最小 JSON 解析（只为读夹具资源；与 FixtureProtocolTest 同一模式，不依赖 org.json） ----------
    private class Json(private val text: String) {
        private var i = 0

        fun parse(): Any? = value().also { skipWs(); require(i == text.length) { "尾部有多余字符 @$i" } }

        private fun skipWs() {
            while (i < text.length && text[i].isWhitespace()) i++
        }

        private fun value(): Any? {
            skipWs()
            require(i < text.length) { "意外结束" }
            return when (val c = text[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> {
                    require(c == '-' || c.isDigit()) { "未知字符 '$c' @$i" }
                    num()
                }
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            require(text.startsWith(word, i)) { "期望 $word @$i" }
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++ // {
            skipWs()
            if (text[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                val key = str()
                skipWs()
                require(text[i] == ':') { "期望 : @$i" }
                i++
                out[key] = value()
                skipWs()
                when (text[i]) {
                    ',' -> i++
                    '}' -> { i++; return out }
                    else -> throw IllegalArgumentException("期望 , 或 } @$i")
                }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++ // [
            skipWs()
            if (text[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                skipWs()
                when (text[i]) {
                    ',' -> i++
                    ']' -> { i++; return out }
                    else -> throw IllegalArgumentException("期望 , 或 ] @$i")
                }
            }
        }

        private fun str(): String {
            require(text[i] == '"') { "期望字符串 @$i" }
            i++
            val sb = StringBuilder()
            while (true) {
                val c = text[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = text[i++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000c')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            sb.append(text.substring(i, i + 4).toInt(16).toChar())
                            i += 4
                        }
                        else -> throw IllegalArgumentException("非法转义 \\$e")
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Double {
            val start = i
            if (text[i] == '-') i++
            while (i < text.length && (text[i].isDigit() || text[i] in ".eE+-")) i++
            return text.substring(start, i).toDouble()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun fixtures(): List<Map<String, Any?>> {
        val stream = javaClass.classLoader!!.getResourceAsStream("intents-fixtures.json")
            ?: error("缺 app/src/test/resources/intents-fixtures.json（跑 node pi-hub-android/scripts/gen-intent-fixtures.mjs --write）")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = Json(text).parse() as Map<String, Any?>
        return (root["fixtures"] as List<Any?>).map { it as Map<String, Any?> }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObj(): Map<String, Any?> = (this as? Map<String, Any?>) ?: emptyMap()

    private fun Map<String, Any?>.obj(key: String): Map<String, Any?> = this[key].asObj()

    private fun Map<String, Any?>.int(key: String): Int = (this[key] as Number).toInt()

    private fun Map<String, Any?>.long(key: String): Long = (this[key] as Number).toLong()

    private fun Map<String, Any?>.longOrNull(key: String): Long? = (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.doubleOrNull(key: String): Double? = (this[key] as? Number)?.toDouble()

    private fun Map<String, Any?>.intOrNull(key: String): Int? = (this[key] as? Number)?.toInt()

    private fun Map<String, Any?>.bool(key: String): Boolean = this[key] as Boolean

    private fun Map<String, Any?>.str(key: String): String = this[key] as String

    private fun Map<String, Any?>.strList(key: String): List<String> =
        (this[key] as? List<*>)?.map { it as String } ?: emptyList()

    /** 毫秒 → ISO-8601 UTC 串（[SessionItem.updatedAt] 与 web `new Date(ms).toISOString()` 同形）。 */
    private fun isoOf(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    private fun directionOf(raw: String): JumpDirection = when (raw) {
        "older" -> JumpDirection.TowardOlder
        "newer" -> JumpDirection.TowardNewer
        "none" -> JumpDirection.None
        else -> throw IllegalArgumentException("未知方向 $raw")
    }

    /** fixture 的 commands[] 行 → [SlashCommand]（缺省 supported=true；subcommands 非数组 ⇒ null）。 */
    private fun slashCommandOf(m: Map<String, Any?>): SlashCommand {
        val aliases = (m["aliases"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val subcommands = when (val raw = m["subcommands"]) {
            is List<*> -> raw.map { item ->
                when (item) {
                    is String -> SlashSubcommand(item)
                    is Map<*, *> -> SlashSubcommand(
                        value = item["value"] as? String ?: "",
                        description = item["description"] as? String ?: "",
                    )
                    else -> SlashSubcommand("")
                }
            }
            else -> null
        }
        return SlashCommand(
            name = m["name"] as String,
            description = m["description"] as? String,
            source = m["source"] as? String ?: "extension",
            aliases = aliases,
            supported = m["supported"] as? Boolean ?: true,
            hint = m["hint"] as? String,
            usage = m["usage"] as? String,
            subcommands = subcommands,
        )
    }

    private fun evalAndroid(domain: String, input: Map<String, Any?>): Any? = when (domain) {
        "run-visibility" -> collapseRunVisibility(
            turnHasExpandedGroup = input.bool("turnHasExpandedGroup"),
            viewportInProcessMiddle = input.bool("viewportInProcessMiddle"),
        )
        "run-landing" -> collapseRunLanding(
            turnFirstIndex = input.int("turnFirstIndex"),
            turnLastIndex = input.int("turnLastIndex"),
            firstVisibleIndex = input.int("firstVisibleIndex"),
            visibleItemCount = input.int("visibleItemCount"),
        )
        "jump-controls" -> {
            val vis = jumpControlsVisibility(
                following = input.bool("following"),
                atBottom = input.bool("atBottom"),
                direction = directionOf(input.str("direction")),
            )
            mapOf("showOldest" to vis.showOldest, "showLatest" to vis.showLatest)
        }
        "process-viewport" -> {
            val keys = (input["expandedKeys"] as? List<*>)?.map { (it as Number).toLong() }?.toSet() ?: emptySet()
            val visible = (input["visible"] as? List<*>)?.mapNotNull { raw ->
                val span = raw.asObj()
                if (span.isEmpty()) null
                else VisibleItemSpan(
                    key = (span["key"] as Number).toLong(),
                    offsetPx = span.int("offsetPx"),
                    sizePx = span.int("sizePx"),
                )
            } ?: emptyList()
            viewportInExpandedProcessMiddle(
                expandedKeys = keys,
                visible = visible,
                viewportStartOffset = input.int("viewportStartOffset"),
                viewportEndOffset = input.int("viewportEndOffset"),
            )
        }
        // B-1：fixture 的 `runCollapsed`/`auto` 与安卓 `turnCollapsed`/`active` 同义；
        // web 侧对应 `resolveFoldOpen(..., touched=false)` 且安卓 `override = null`（只覆盖无用户显式覆盖的那一段）。
        "fold-open" -> resolveGroupExpanded(
            override = null,
            turnCollapsed = input.bool("runCollapsed"),
            active = input.bool("auto"),
            foldedAll = input.bool("foldedAll"),
        )
        // B-2：fixture items 是两端共同最小视图；interactionIndex/previousIndex 由此处的顺序表定位（缺省 = null / MAX_VALUE）。
        "workspace-sort" -> {
            val mode = when (input.str("mode")) {
                "recent" -> WorkspaceSortMode.RECENT
                "interaction" -> WorkspaceSortMode.INTERACTION
                "size" -> WorkspaceSortMode.SIZE
                else -> throw IllegalArgumentException("未知排序模式 ${input["mode"]}")
            }
            val order = input.strList("interactionOrder")
            val prev = input.strList("previousOrder")
            val items = (input["items"] as List<*>).map { raw ->
                val m = raw.asObj()
                val path = m.str("path")
                val interactionIdx = order.indexOf(path).takeIf { it >= 0 }
                val previousIdx = prev.indexOf(path).let { if (it >= 0) it else Int.MAX_VALUE }
                WorkspaceSortInput(
                    path = path,
                    lastUsedMs = (m["lastUsedAtMs"] as Number).toLong(),
                    sessionCount = m.int("sessionCount"),
                    interactionIndex = interactionIdx,
                    previousIndex = previousIdx,
                )
            }
            orderWorkspacePaths(mode, items)
        }
        // B-3：fixture sessions → SessionItem（updatedAtMs → ISO）；三态枚举映射回 web 的字符串口径。
        "group-indicator" -> {
            val cwd = input.str("cwd")
            val readAt = (input["readAt"] as? Map<*, *>)?.entries?.associate { (k, v) ->
                (k as String) to (v as Number).toLong()
            } ?: emptyMap()
            val sessions = (input["sessions"] as List<*>).map { raw ->
                val m = raw.asObj()
                SessionItem(
                    id = m.str("id"),
                    name = null,
                    preview = null,
                    cwd = cwd,
                    model = null,
                    updatedAt = isoOf((m["updatedAtMs"] as Number).toLong()),
                    createdAt = null,
                    live = m.bool("live"),
                    status = m["status"] as? String,
                    lastStatus = m["lastStatus"] as? String,
                )
            }
            val newest = newestIdsByWorkspace(sessions, null)
            when (workspaceGroupIndicator(sessions, readAt, newest)) {
                WorkspaceHeaderIndicator.SPINNER -> "streaming"
                WorkspaceHeaderIndicator.UNREAD -> "unread"
                WorkspaceHeaderIndicator.NONE -> "none"
            }
        }
        // B-4：安卓 DequeuePlan 只有 count/text/rows 与 web 同形（attachments/tailPaths 形状不同，不进共同期望）。
        "dequeue-plan" -> {
            val plan = dequeuePlan(
                steering = input.strList("steering"),
                followUp = input.strList("followUp"),
                currentText = input["currentText"] as? String ?: "",
            )
            mapOf(
                "count" to plan.count,
                "text" to plan.text,
                "rows" to plan.rows.map { mapOf("kind" to it.kind, "index" to it.index, "text" to it.text) },
            )
        }
        // B-5：枚举映射到 web `ATTACHMENT_TAP_ACTIONS` 字符串口径（DOWNLOAD_SHEET ↔ preview-panel 同一语义）。
        "attachment-tap" -> when (
            attachmentTapAction(
                isImage = input.bool("isImage"),
                uri = input["uri"] as? String,
                hubPath = input["hubPath"] as? String,
            )
        ) {
            AttachmentTapAction.PREVIEW_IMAGE -> "preview-image"
            AttachmentTapAction.DOWNLOAD_SHEET -> "preview-panel"
            AttachmentTapAction.OPEN_LOCAL -> "open-local"
            AttachmentTapAction.EXPIRED -> "expired"
        }
        // B-6：按 input.op 分派到 Selection.kt 的纯函数（跨端共同交集只剩 select-all-targets；其余单端）。
        "selection" -> when (input.str("op")) {
            "toolbar-visible" -> selectionToolbarVisible(
                sessionSelection = input.bool("sessionSelection"),
                selectedCount = input.int("selectedCount"),
            )
            "session-row-tap" -> when (sessionRowTap(input.bool("sessionSelection"))) {
                SessionRowTap.TOGGLE -> "toggle"
                SessionRowTap.OPEN -> "open"
            }
            "select-all-targets" -> {
                val groupIds = if (input.containsKey("groupIds")) input.strList("groupIds") else
                    (input["rows"] as? List<*> ?: emptyList<Any?>()).map { it.asObj().str("id") }
                selectAllTargets(groupIds).toList()
            }
            "toggled-selection" -> toggledSelection(input.str("id"), input.strList("selected").toSet()).toList()
            else -> throw IllegalArgumentException("安卓 selection 无 op ${input["op"]}")
        }
        // B-7：单端夹具（几何口径与 web menuPlacement 不同源），按 input.op 分派。
        "menu-placement" -> when (input.str("op")) {
            "touch" -> {
                val placed = touchMenuPlacement(
                    pointX = input.int("pointX"),
                    pointY = input.int("pointY"),
                    windowWidth = input.int("windowWidth"),
                    windowHeight = input.int("windowHeight"),
                    menuWidth = input.int("menuWidth"),
                    menuHeight = input.int("menuHeight"),
                )
                mapOf("x" to placed.x, "y" to placed.y)
            }
            else -> throw IllegalArgumentException("安卓 menu-placement 无 op ${input["op"]}")
        }
        // B-9：一键已读（web allReadAt ↔ 安卓 withAllReadAt）：时间戳取 max(now, updatedMs, 旧值)。
        "all-read-at" -> {
            val readAt = (input["readAt"] as? Map<*, *>)?.entries?.associate { (k, v) ->
                (k as String) to (v as Number).toLong()
            } ?: emptyMap()
            val sessions = (input["sessions"] as? List<*> ?: emptyList<Any?>()).map { raw ->
                val m = raw.asObj()
                m.str("id") to ((m["updatedAtMs"] as? Number)?.toLong() ?: 0L)
            }
            withAllReadAt(readAt, sessions, (input["nowMs"] as Number).toLong())
        }
        // ---------- dual-client-align-r2 B-10..B-35（阶段 2 晋升的共享夹具）----------
        "session-actions" -> sessionActionIds(input.bool("hasSession"))
        "composer-panel" -> {
            val ids = input["ids"] as? List<*>
            if (ids != null) ids.map { composerPanelLabelKey(it as String) } else composerPanelItems()
        }
        "send-mode-hint" -> mapOf(
            "text" to sendModeHint(input.bool("steer")),
            "hintMs" to MODE_HINT_MS,
        )
        "tts-plain" -> ttsPlainText(input.str("markdown"))
        "auto-read" -> shouldAutoRead(input["pref"])
        "live-slot" -> {
            val view = liveSlotView(input.int("count"), input.int("cap"))
            mapOf("text" to view.text, "full" to view.full, "over" to view.over)
        }
        "settings-sections" -> when (input["op"] as? String) {
            "items" -> settingsItemRegistry().map { mapOf("id" to it.id, "web" to it.web, "android" to it.android) }
            "titles" -> settingsSections(input.str("locale")).map { it.title }
            else -> settingsSections(input["locale"] as? String ?: "zh-CN").map { it.id }
        }
        "plugins-view" -> {
            val host = input.obj("host")
            val hub = input.obj("hub")
            val hostEntries = (host["total"] as? Number)?.toInt() ?: 0
            val exts = (hub["extensions"] as? List<*>)?.mapIndexed { i, raw ->
                val m = raw.asObj()
                HubExtension(path = "/ext/${m["name"] ?: "e$i"}", ok = m["ok"] as? Boolean ?: true, error = null)
            } ?: emptyList()
            val clients = (input["clientIntegrationPoints"] as? List<*>)?.mapIndexed { i, raw ->
                val m = raw.asObj()
                ClientIntegrationPoint(id = m["name"] as? String ?: "c$i", name = m["name"] as? String ?: "c$i", source = m["source"] as? String ?: "builtin")
            } ?: emptyList()
            val info = PluginsInfo(
                host = HostPlugins(settingsPackages = List(hostEntries) { HostPluginEntry(name = "p$it", kind = "settings") }),
                hub = ExtensionsInfo(extensions = exts, extras = emptyList(), source = "builtin"),
                clientIntegrationPoints = clients,
                legacy = input["legacy"] as? Boolean ?: false,
            )
            val view = pluginsView(info)
            mapOf(
                "legacy" to view.legacy,
                "warningKey" to view.warningKey,
                "sections" to view.sections.map {
                    mapOf("id" to it.id, "titleKey" to it.titleKey, "empty" to it.empty, "oldServerUnknown" to it.oldServerUnknown)
                },
            )
        }
        "workspace-merge" -> {
            val server = (input["server"] as? List<*> ?: emptyList<Any?>()).map { raw ->
                val m = raw.asObj()
                WorkspaceMergeInput(path = m.str("path"), sessions = m.intOrNull("sessions") ?: 0)
            }
            val local = (input["local"] as? List<*> ?: emptyList<Any?>()).map { raw -> raw.asObj().str("path") }
            val merged = mergeWorkspaces(server, local, input["activeCwd"] as? String ?: "")
            mapOf(
                "rows" to merged.rows.map { mapOf("path" to it.path, "name" to it.name, "sessions" to it.sessions) },
                "activeCwd" to merged.activeCwd,
            )
        }
        "drawer-search" -> {
            val s = drawerSearchState(input.bool("open"), input["query"] as? String ?: "")
            mapOf("open" to s.open, "query" to s.query, "clearVisible" to s.clearVisible)
        }
        "workspace-menu" -> workspaceMenuActions(
            path = input.str("path"),
            pinned = input["pinned"] as? Boolean ?: false,
            inactive = input["inactive"] as? Boolean ?: false,
            custom = input["custom"] as? Boolean ?: false,
            grouped = input["grouped"] as? Boolean ?: false,
        ).map { mapOf("id" to it.id, "slot" to it.slot) }
        "row-menu-trigger" -> rowMenuTrigger(input.long("pressedMs"), input.long("thresholdMs"))
        "update-decision" -> mapOf(
            "due" to updateDecision(
                now = input.long("now"),
                lastCheckedAt = input.long("lastCheckedAt"),
                intervalMs = input.long("intervalMs"),
                off = input["off"] as? Boolean ?: false,
            ).due,
        )
        "server-status" -> {
            val v = serverStatusView(
                serverOk = input["serverOk"] as? Boolean ?: false,
                checking = input["checking"] as? Boolean ?: false,
                error = input["error"] as? String,
                token = input["token"] as? String,
                baseUrl = input["baseUrl"] as? String,
            )
            mapOf("status" to v.status, "token" to v.token, "baseUrl" to v.baseUrl, "error" to v.error)
        }
        "first-run-guide" -> {
            val reach = input.obj("reach")
            val guide = firstRunGuide(
                ReachInfo(
                    port = reach.intOrNull("port"),
                    firstRun = reach["firstRun"] as? Boolean ?: false,
                    candidates = emptyList(),
                ),
                dismissed = reach["dismissed"] as? Boolean ?: false,
            )
            mapOf("show" to guide.show, "lineCount" to guide.lineCount, "tutorial" to guide.tutorial)
        }
        "turn-usage-line" -> {
            val usageMap = input["usage"] as? Map<*, *>
            val usage = usageMap?.let {
                val costObj = it["cost"] as? Map<*, *>
                val costUsd = (costObj?.get("total") as? Number)?.toDouble() ?: (it["cost"] as? Number)?.toDouble() ?: 0.0
                UsageInfo(
                    input = (it["input"] as? Number)?.toLong() ?: 0L,
                    output = (it["output"] as? Number)?.toLong() ?: 0L,
                    cacheRead = (it["cacheRead"] as? Number)?.toLong() ?: 0L,
                    cacheWrite = (it["cacheWrite"] as? Number)?.toLong() ?: 0L,
                    totalTokens = (it["totalTokens"] as? Number)?.toLong() ?: 0L,
                    costUsd = costUsd,
                )
            }
            turnUsageLine(
                model = input["model"] as? String,
                usage = usage,
                durationMs = input.longOrNull("durationMs"),
                contextWindow = input.longOrNull("contextWindow"),
            ).map { mapOf("field" to it.field, "value" to it.value) }
        }
        "format-tokens" -> formatTokens(input.long("n"))
        "format-context-window" -> formatContextWindow(input.long("n"))
        "generating-label" -> {
            val label = generatingLabel(GeneratingLabelInput(input.longOrNull("totalTokens")))
            mapOf("key" to label.key)
        }
        "share-turn" -> {
            val item = input.obj("item")
            shareTurnMarkdown(item.str("role"), item["text"] as? String ?: "")
        }
        "message-menu" -> messageMenuActions(
            role = input.str("role"),
            hasText = input["hasText"] as? Boolean ?: false,
            hasUsage = input["hasUsage"] as? Boolean ?: false,
            canFork = input["canFork"] as? Boolean ?: false,
            canShare = input["canShare"] as? Boolean ?: false,
            canEditResend = input["canEditResend"] as? Boolean ?: false,
            canSelectTurn = input["canSelectTurn"] as? Boolean ?: false,
        )
        "user-bubble" -> userBubbleCollapsed(
            key = input.str("key"),
            collapsed = input.strList("collapsed").toSet(),
            multiselect = input["multiselect"] as? Boolean ?: false,
            longText = input["longText"] as? Boolean ?: true,
        )
        "file-refs" -> findFileRefs(input.str("text"), input["cwd"] as? String).map {
            mapOf("raw" to it.raw, "path" to it.path, "name" to it.name)
        }
        "code-block-copy" -> codeBlockCopy(input["lang"] as? String ?: "", input["code"] as? String ?: "")
        "attach-quota" -> attachmentQuota(
            imageCount = input.int("imageCount"),
            totalCount = input.int("totalCount"),
            isImage = input.bool("isImage"),
            size = input.long("size"),
        )
        "drafts" -> {
            val entries = input["entries"] as List<*>
            val map = LinkedHashMap<String, String>()
            for (raw in entries) {
                val pair = raw as List<*>
                map[pair[0] as String] = pair[1] as String
            }
            if (input["op"] == "encoded") encodeDrafts(map) else decodeDrafts(encodeDrafts(map)).keys.toList()
        }
        "usage-stats" -> {
            if (input["op"] == "action-target") {
                val target = usageActionTarget()
                mapOf("open" to target.open, "focus" to target.focus)
            } else {
                val stats = input.obj("stats")
                val ctx = (stats["contextUsage"] as? Map<*, *>)?.let {
                    UsageContextInput(
                        percent = (it["percent"] as? Number)?.toDouble(),
                        tokens = (it["tokens"] as? Number)?.toLong(),
                        contextWindow = (it["contextWindow"] as? Number)?.toLong(),
                    )
                }
                val tok = stats["tokens"] as? Map<*, *>
                val tokens = if (tok == null) UsageTokenCounts() else UsageTokenCounts(
                    input = (tok["input"] as? Number)?.toLong(),
                    cacheRead = (tok["cacheRead"] as? Number)?.toLong(),
                    output = (tok["output"] as? Number)?.toLong(),
                    total = (tok["total"] as? Number)?.toLong(),
                )
                usageStatRows(
                    UsageStatInput(
                        contextUsage = ctx,
                        model = stats["model"] as? String,
                        tokens = tokens,
                        totalMessages = stats.intOrNull("totalMessages"),
                        cost = stats.doubleOrNull("cost"),
                        tokensPerSecond = stats.doubleOrNull("tokensPerSecond"),
                        cacheHitRate = stats.doubleOrNull("cacheHitRate"),
                    ),
                ).map { mapOf("field" to it.field, "value" to it.value) }
            }
        }
        "touch-target" -> {
            val v = touchTargetMin(input["surface"] as? String)
            mapOf("minPx" to v.minPx, "minDp" to v.minDp)
        }
        "abort-plan" -> {
            val plan = abortPlan(
                steering = input.strList("steering"),
                followUp = input.strList("followUp"),
                currentText = input["currentText"] as? String ?: "",
                clearOk = input["clearOk"] as? Boolean ?: true,
            )
            mapOf(
                "order" to plan.order,
                "degraded" to plan.degraded,
                "count" to plan.count,
                "text" to plan.text,
            )
        }
        // B-36：附件多选入列计划（共享夹具 `attach-plan.json`，同输入同 `{accepted,rejected,error}`）。
        // B-37：摘录图片分享卡片（同一模型/排版常量；op=layout 验排版规范，其余验摘录归一/截断）。
        "share-card" -> {
            if (input["op"] == "layout") {
                val l = shareCardLayout()
                linkedMapOf(
                    "width" to l.width,
                    "outerPadding" to l.outerPadding,
                    "padding" to l.padding,
                    "radius" to l.radius,
                    "logoHeight" to l.logoHeight,
                    "quoteSize" to l.quoteSize,
                    "bodyFontSize" to l.bodyFontSize,
                    "bodyLineHeight" to l.bodyLineHeight,
                    "dateFontSize" to l.dateFontSize,
                    "disclaimerFontSize" to l.disclaimerFontSize,
                    "sectionGap" to l.sectionGap,
                    "dividerGap" to l.dividerGap,
                    "maxTextChars" to l.maxTextChars,
                    "scale" to l.scale,
                    "background" to l.background,
                    "cardBackground" to l.cardBackground,
                    "fg" to l.fg,
                    "fgDim" to l.fgDim,
                    "accent" to l.accent,
                    "brand" to l.brand,
                )
            } else {
                val maxChars = input.intOrNull("maxChars") ?: SHARE_CARD_MAX_CHARS
                val model = shareCardModel(input.str("text"), input["date"] as? String ?: "", maxChars)
                model?.let { linkedMapOf("text" to it.text, "date" to it.date, "truncated" to it.truncated) }
            }
        }
        "attach-plan" -> {
            val candidates = (input["candidates"] as? List<*> ?: emptyList<Any?>()).map { raw ->
                val m = raw.asObj()
                AttachmentCandidate(
                    isImage = m.bool("isImage"),
                    size = m.long("size"),
                    name = m.str("name"),
                )
            }
            val plan = planAttachmentAdds(
                existingImageCount = input.int("existingImageCount"),
                existingTotalCount = input.int("existingTotalCount"),
                candidates = candidates,
            )
            mapOf(
                "accepted" to plan.accepted,
                "rejected" to plan.rejected.map { mapOf("index" to it.index, "key" to it.key) },
                "error" to plan.error,
            )
        }
        // B-38：原生 pi 模型/网关配置（同 web `pi-config`：op=summary 验脱敏摘要，op=request 验网关请求校验）。
        "pi-config" -> {
            val op = (input["op"] as? String) ?: "summary"
            when (op) {
                "summary" -> piConfigSummary(input["payload"]).toMap()
                "request" -> buildGatewayRequest(input["payload"]).toMap()
                else -> throw IllegalArgumentException("安卓 pi-config 无 op $op")
            }
        }
        // B-39：斜杠命令语义统一（client-audit P0-2）——与 web `model-update.js` 同一输入同一结果。
        "slash" -> {
            val commands = (input["commands"] as? List<*>)
                ?.mapNotNull { (it as? Map<String, Any?>)?.let(::slashCommandOf) }
                ?: emptyList()
            when (input["op"] as? String) {
                "parse" -> parseNativeSlash(input["text"] as? String ?: "", commands)?.let {
                    mapOf("name" to it.name, "args" to it.args, "source" to it.cmd.source)
                }
                "route" -> nativeSlashRoute(input["text"] as? String ?: "", commands)?.let {
                    mapOf(
                        "kind" to if (it.kind == NativeSlashRouteKind.UNSUPPORTED) "unsupported" else "command",
                        "name" to it.parsed.name,
                        "args" to it.parsed.args,
                    )
                }
                "candidates" -> slashCandidates(
                    commands,
                    input["query"] as? String ?: "",
                    input.intOrNull("limit") ?: 8,
                ).map { it.name.replace(Regex("^/+"), "") }
                "argCandidates" -> {
                    val cmd = (input["command"] as? Map<String, Any?>)?.let(::slashCommandOf)
                    slashArgumentCandidates(cmd, input["prefix"] as? String ?: "", input.intOrNull("limit") ?: 8).map {
                        mapOf(
                            "command" to it.command,
                            "value" to it.value,
                            "description" to it.description,
                            "source" to it.source,
                        )
                    }
                }
                "completion" -> {
                    val text = input["text"] as? String ?: ""
                    val caret = input.intOrNull("caret") ?: text.length
                    when (val ctx = slashCompletionAt(text, caret, commands)) {
                        is SlashCompletion.Command ->
                            mapOf("kind" to "command", "needle" to ctx.needle, "from" to ctx.from, "to" to ctx.to)
                        is SlashCompletion.Argument -> mapOf(
                            "kind" to "argument",
                            "command" to ctx.command,
                            "prefix" to ctx.prefix,
                            "from" to ctx.from,
                            "to" to ctx.to,
                        )
                        null -> null
                    }
                }
                else -> throw IllegalArgumentException("安卓 slash 无 op ${input["op"]}")
            }
        }
        // B-40：扩展 UI 请求状态机与载荷语义（client-audit P1-1）——与 web `model-ui-request.js` 同一输入同一结果。
        "ui-request" -> {
            val op = input["op"] as? String ?: ""
            when (op) {
                "enqueue", "answer", "cancel", "expire" -> {
                    val next = uiRequestApply(
                        queue = input.strList("queue"),
                        answered = input.strList("answered"),
                        op = op,
                        uiId = input["uiId"] as? String ?: "",
                    )
                    mapOf("queue" to next.queue, "answered" to next.answered, "head" to next.queue.firstOrNull())
                }
                "payload" -> uiRequestPayload(
                    method = input.str("method"),
                    action = input.str("action"),
                    value = input["value"] as? String,
                )
                "countdown" -> mapOf(
                    "remainingMs" to uiRequestRemainingMs(
                        input.long("receivedAt"),
                        input.longOrNull("timeoutMs"),
                        input.long("nowMs"),
                    ),
                    "expired" to uiRequestExpired(
                        input.long("receivedAt"),
                        input.longOrNull("timeoutMs"),
                        input.long("nowMs"),
                    ),
                )
                "errorKey" -> uiRequestErrorKey(input.int("status"), input["errorCode"] as? String)
                else -> throw IllegalArgumentException("安卓 ui-request 无 op $op")
            }
        }
        // B-41：子代理 steer 计划与回执（client-audit P1-2）——与 web `subagent.js` 同顺序/同 reason 词表/同回复键表。
        "subagent-steer" -> {
            val op = input["op"] as? String ?: "plan"
            when (op) {
                "plan" -> {
                    val caps = if (input.containsKey("capabilities")) {
                        (input["capabilities"] as? List<*>)?.mapNotNull { it as? String }
                    } else null
                    val plan = subagentSteerPlan(
                        capabilities = caps,
                        runId = input["runId"] as? String,
                        sessionId = input["session"] as? String,
                        text = input["text"] as? String,
                        steerable = input["steerable"] as? Boolean,
                    )
                    if (!plan.ok) mapOf("ok" to false, "reason" to plan.reason)
                    else mapOf("ok" to true, "method" to plan.method, "path" to plan.path, "body" to plan.body)
                }
                "reply" -> {
                    val reply = subagentSteerReply(input.int("status"), input["code"] as? String)
                    mapOf(
                        "ok" to reply.ok,
                        "clear" to reply.clearInput,
                        "disable" to reply.dropCapability,
                        "code" to reply.code,
                        "key" to reply.key,
                    )
                }
                else -> throw IllegalArgumentException("安卓 subagent-steer 无 op $op")
            }
        }
        // B-43：内容编辑草稿（draftEdits / message-edit + rewind-edit）——与 web `model-drafts.js` 同规则。
        "draft-records" -> {
            val op = input["op"] as? String ?: ""
            when (op) {
                "key-cases" -> (input["cases"] as List<*>).map { rawCase ->
                    val c = rawCase.asObj()
                    draftRecordKey(
                        sessionKey = c["sessionKey"] as? String,
                        kind = c["kind"] as? String,
                        targetRef = c["targetRef"] as? String,
                    )
                }
                "payload" -> (input["cases"] as List<*>).map { rawCase ->
                    val c = rawCase.asObj()
                    val key = c["recordKey"] as? String ?: "k"
                    val rec = draftEditRecordOf(c.obj("record"))
                    val encoded = encodeDrafts(mapOf(key to encodeDraftEditRecord(rec)))
                    val back = decodeDrafts(encoded)[key] ?: ""
                    draftEditRecordToMap(parseDraftEditRecord(back))
                }
                "hash" -> input.strList("texts").map { draftSourceHash(it) }
                "status" -> {
                    val src = (input["source"] as? Map<*, *>)?.let { raw ->
                        val m = raw.asObj()
                        DraftEditSource(
                            exists = m["exists"] as? Boolean ?: false,
                            text = m["text"] as? String ?: "",
                            onActivePath = m["onActivePath"] as? Boolean ?: false,
                        )
                    }
                    val st = draftStatus(
                        record = draftEditRecordOf(input.obj("record")),
                        source = src,
                        now = input.long("now"),
                    )
                    mapOf(
                        "status" to st.status,
                        "reopen" to st.reopen,
                        "offer" to st.offer,
                        "keepText" to st.keepText,
                    )
                }
                "cap" -> (input["batches"] as List<*>).map { rawBatch ->
                    val keys = (rawBatch as List<*>).map { it as String }
                    val cap = capDraftEditKeys(keys)
                    mapOf("kept" to cap.kept, "dropped" to cap.dropped)
                }
                "retention" -> {
                    val records = (input["records"] as List<*>).map { rawRow ->
                        val row = rawRow.asObj()
                        DraftRetentionRow(
                            key = row["key"] as? String ?: "",
                            sessionKey = row["sessionKey"] as? String ?: "",
                            savedAt = (row["savedAt"] as? Number)?.toLong() ?: 0L,
                            state = row["state"] as? String ?: "fresh",
                        )
                    }
                    val plan = draftRetentionPlan(
                        records = records,
                        now = input.long("now"),
                        max = input.intOrNull("max") ?: DRAFT_EDIT_MAX_ENTRIES,
                        deletedSessions = input.strList("deletedSessions"),
                    )
                    mapOf("kept" to plan.kept, "dropped" to plan.dropped)
                }
                else -> throw IllegalArgumentException("安卓 draft-records 无 op $op")
            }
        }
        // B-42：子代理切换计划（client-audit P1-3）——与 web `subagentSwitchPlan` 同 reason 枚举 + 世代号。
        "subagent-switch" -> {
            val op = input["op"] as? String ?: "switch"
            when (op) {
                "generation" -> mapOf("token" to nextSubagentToken(input.long("previousToken")))
                "switch" -> {
                    val agents = (input["agents"] as? List<*>) ?: emptyList<Any?>()
                    val runs = agents.map { raw ->
                        val m = raw.asObj()
                        subagentRowOf(
                            runId = m["runId"] as? String,
                            label = m["label"] as? String,
                            agent = m["agent"] as? String,
                            state = m["state"] as? String,
                            stepCount = m.intOrNull("stepCount"),
                            childSessionId = m["childSessionId"] as? String,
                            alive = m["alive"] as? Boolean,
                        )
                    }
                    val plan = subagentChildSwitchPlan(
                        runs = runs,
                        runId = input["runId"] as? String,
                        selectedRunId = input["currentRunId"] as? String,
                        previousToken = 0L,
                    )
                    if (!plan.ok) mapOf("ok" to false, "reason" to plan.reason)
                    else mapOf(
                        "ok" to true,
                        "childRunId" to plan.childRunId,
                        "childSessionId" to plan.childSessionId,
                        "cancelPoll" to plan.cancelPoll,
                        "bumpGeneration" to plan.bumpGeneration,
                        "scrollTop" to plan.scrollTop,
                        "keepParentSession" to plan.keepParentSession,
                    )
                }
                else -> throw IllegalArgumentException("安卓 subagent-switch 无 op $op")
            }
        }
        else -> throw IllegalArgumentException("安卓无域 $domain 的对应纯函数")
    }

    private fun matches(actual: Any?, expected: Any?): Boolean {
        return when {
            expected == null -> actual == null
            expected is Boolean -> actual == expected
            expected is String -> actual == expected
            expected is Number -> actual is Number && actual.toDouble() == expected.toDouble()
            expected is List<*> ->
                actual is List<*> && actual.size == expected.size &&
                    expected.indices.all { matches(actual[it], expected[it]) }
            expected is Map<*, *> -> {
                if (actual !is Map<*, *> || actual.size != expected.size) return false
                var ok = true
                for ((k, v) in expected) {
                    if (!actual.containsKey(k) || !matches(actual[k], v)) {
                        ok = false
                        break
                    }
                }
                ok
            }
            else -> actual == expected
        }
    }

    @Test
    fun `共享行为夹具与安卓实现一致`() {
        val rows = fixtures()
        var cases = 0
        var pass = 0
        var fail = 0
        var skip = 0
        val failures = ArrayList<String>()
        for (row in rows) {
            val id = row["id"] as String
            val sides = (row["sides"] as? List<*>)?.map { it as String } ?: listOf("web", "android")
            if ("android" !in sides) {
                skip += 1
                continue
            }
            cases += 1
            val domain = row["domain"] as String
            val expected = row["expected"]
            try {
                val actual = evalAndroid(domain, row.obj("input"))
                if (matches(actual, expected)) {
                    pass += 1
                } else {
                    fail += 1
                    failures.add("$id: expected=$expected actual=$actual")
                }
            } catch (err: Throwable) {
                fail += 1
                failures.add("$id: 抛异常 ${err.message}")
            }
        }
        println("PARITY-ANDROID cases=$cases pass=$pass fail=$fail skip=$skip")
        assertEquals("行为夹具不匹配：$failures", emptyList<String>(), failures)
        assertEquals("安卓侧适用夹具数不能为 0", true, cases > 0)
    }
    private fun draftEditRecordOf(m: Map<String, Any?>): DraftEditRecord {
        val attachments = (m["attachments"] as? List<*>)?.map { raw ->
            val a = raw.asObj()
            DraftEditAttachment(
                name = a["name"] as? String ?: "",
                path = a["path"] as? String ?: "",
            )
        } ?: emptyList()
        return DraftEditRecord(
            v = (m["v"] as? Number)?.toInt() ?: 1,
            kind = m["kind"] as? String ?: "",
            sessionId = m["sessionId"] as? String ?: "",
            targetId = m["targetId"] as? String ?: "",
            text = m["text"] as? String ?: "",
            attachments = attachments,
            sourceHash = m["sourceHash"] as? String ?: "",
            onPathAtSave = m["onPathAtSave"] as? Boolean ?: true,
            savedAt = (m["savedAt"] as? Number)?.toLong() ?: 0L,
            seq = (m["seq"] as? Number)?.toLong() ?: 0L,
        )
    }

    private fun draftEditRecordToMap(record: DraftEditRecord?): Map<String, Any?>? {
        val r = record ?: return null
        val out = LinkedHashMap<String, Any?>()
        out["v"] = r.v
        out["kind"] = r.kind
        out["sessionId"] = r.sessionId
        out["targetId"] = r.targetId
        out["text"] = r.text
        if (r.attachments.isNotEmpty()) {
            out["attachments"] = r.attachments.map {
                linkedMapOf("name" to it.name, "path" to it.path)
            }
        }
        out["sourceHash"] = r.sourceHash
        out["onPathAtSave"] = r.onPathAtSave
        out["savedAt"] = r.savedAt
        out["seq"] = r.seq
        return out
    }
}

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
}

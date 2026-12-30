package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * backlog-p2-r1 lane A1 / N4：`ViewModel.kt` 的协议事件/错误码 `when` 分支改用 [ProtocolGenerated]
 * 具名常量，且**不再有裸字面量分支**（纯源码扫描，不碰网络/UI，无 Android 依赖）。
 *
 * 为什么要有它：`ProtocolConst.EVENT_TYPES` / `ERROR_CODES` 自 decouple-r3 起就在仓里，但
 * 零消费点——`ViewModel.kt` 的错误码与事件面仍是手抄字面量（A-DECOUPLE §2 第 14 条读数：
 * `grep -cE '^\s*"[a-z_]+" ->' ViewModel.kt` = 47）。手抄字面量对契约改名不敏感：服务端把
 * `invalid_code` 改了，客户端编译照过、行为静默退化。这张断言把两头钉死：
 * ① 具名常量的值必须逐字落在生成集合里；② `ViewModel.kt` 的分支标签里不许再出现协议取值。
 *
 * 另外把那批**不是**协议取值的分支标签（内置命令名 / `ui_notify` method / status 值 / 消息角色）
 * 固定成白名单：新增一处协议裸字面量 ⇒ 红；把非协议标签也算进协议常量 ⇒ 白名单对不上 ⇒ 红。
 */
class N4ProtocolLiteralTest {

    private fun compatDir(): File {
        System.getProperty("compat.module")?.takeIf { it.isNotBlank() }?.let { return File(it).absoluteFile }
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            val candidate = File(d, "legacy-compat/build.gradle.kts")
            if (candidate.isFile) return candidate.parentFile!!
            dir = d.parentFile
        }
        error("找不到 legacy-compat 模块目录（工作目录=${File("").absolutePath}）")
    }

    private fun repoFile(rel: String): File {
        val module = compatDir()
        val name = rel.substringAfter("app/src/main/java/dev/pi/hub/")
        val f = if (name == "ProtocolGenerated.kt") {
            File(module, "../protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt")
        } else {
            File(module, "src/main/java/dev/pi/hub/$name")
        }
        if (!f.isFile) error("找不到 $rel（C 模块落点=${f.absolutePath}）")
        return f
    }

    private fun vmSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()

    private fun generatedSource(): String =
        repoFile("app/src/main/java/dev/pi/hub/ProtocolGenerated.kt").readText()

    private fun constSource(): String =
        repoFile("app/src/main/java/dev/pi/hub/ProtocolConst.kt").readText()

    /** `ProtocolGenerated.kt` 里生成集合 `setOf(...)` 的取值（逐字）。 */
    private fun generatedSet(src: String, name: String): Set<String> {
        val start = src.indexOf("val $name: Set<String> = setOf(")
        require(start >= 0) { "找不到 $name 生成集合" }
        val end = src.indexOf(")", start)
        return Regex("\"([a-z_]+)\"").findAll(src.substring(start, end)).map { it.groupValues[1] }.toSet()
    }

    private fun eventTypes(): Set<String> = generatedSet(generatedSource(), "EVENT_TYPES")

    private fun errorCodes(): Set<String> = generatedSet(generatedSource(), "ERROR_CODES")

    /** `ProtocolConst.kt` 里 `const val EVENT_*` / `ERROR_*` 的值（具名常量镜像）。 */
    private fun namedConstants(src: String, prefix: String): Map<String, String> =
        Regex("const val (${prefix}[A-Z0-9_]+) = \"([a-z_]+)\"").findAll(src)
            .associate { it.groupValues[1] to it.groupValues[2] }

    /**
     * `when` 分支标签行：行首（缩进后）就是字面量、逗号或 `->` 收尾。
     * 例：`"invalid_code" -> …` / `"invalid_name", "invalid_platform" -> …`。
     */
    private data class LiteralLabel(val line: Int, val tokens: List<String>, val body: String)

    private fun literalLabels(vm: String): List<LiteralLabel> {
        val out = ArrayList<LiteralLabel>()
        vm.split("\n").forEachIndexed { i, raw ->
            val line = raw.trim()
            if (!line.startsWith("\"")) return@forEachIndexed
            val arrow = line.indexOf("->")
            if (arrow < 0) return@forEachIndexed
            val head = line.substring(0, arrow)
            val tokens = Regex("\"([a-z_]+)\"").findAll(head).map { it.groupValues[1] }.toList()
            // 只为「纯字面量标签」记账：标签段里不许混表达式（否则是别的 when 的普通分支）。
            val rest = head.replace(Regex("\"([a-z_]+)\""), "").replace(",", "").trim()
            if (tokens.isNotEmpty() && rest.isEmpty()) out += LiteralLabel(i + 1, tokens, line)
        }
        return out
    }

    private fun fnBody(vm: String, signature: String): String {
        val start = vm.indexOf(signature)
        require(start >= 0) { "找不到 $signature" }
        val end = vm.indexOf("\n    private fun ", start + 1).let { if (it < 0) vm.length else it }
        return vm.substring(start, end)
    }

    /** 行号（1-based）→ 它所在函数的函数名（向上找最近的 `fun <name>(`）；扫不到 ⇒ "?"。 */
    private fun enclosingFun(vm: String, line: Int): String {
        val lines = vm.split("\n")
        for (i in (line - 1).coerceAtMost(lines.size - 1) downTo 0) {
            Regex("\\bfun\\s+([A-Za-z0-9_]+)\\s*\\(").find(lines[i])?.let { return it.groupValues[1] }
        }
        return "?"
    }

    /** 1. 具名常量是生成取值域的镜像：值拼错 / 契约改名 ⇒ 这里红（不是编译期碰运气）。 */
    @Test
    fun `协议具名常量的值全部落在生成取值域里`() {
        val consts = constSource()
        val events = namedConstants(consts, "EVENT_")
        val codes = namedConstants(consts, "ERROR_")
        assertTrue("EVENT_ 具名常量少于 31 条（事件面被删）: ${events.size}", events.size >= 31)
        assertTrue("ERROR_ 具名常量少于 9 条（错误码面被删）: ${codes.size}", codes.size >= 9)
        val badEvents = events.filterValues { it !in eventTypes() }
        val badCodes = codes.filterValues { it !in errorCodes() }
        assertEquals("EVENT_ 常量值不在 ProtocolConst.EVENT_TYPES 里：$badEvents", emptyMap<String, String>(), badEvents)
        assertEquals("ERROR_ 常量值不在 ProtocolConst.ERROR_CODES 里：$badCodes", emptyMap<String, String>(), badCodes)
    }

    /**
     * 2. ViewModel 的 `when` 分支标签里零协议裸字面量。
     *
     * 唯一的合法撞名：`bannerLevel` 的 banner 级别字面量 `"error"`（它恰好也是事件名）——
     * 固定成白名单（只许这一个函数里的 `error`/`danger`）；别处再出现协议字样就是没改干净。
     */
    @Test
    fun `ViewModel 分支标签零协议裸字面量`() {
        val vm = vmSource()
        val protocol = eventTypes() + errorCodes()
        val bad = literalLabels(vm).flatMap { l ->
            val funName = enclosingFun(vm, l.line)
            l.tokens.filter { it in protocol && funName != "bannerLevel" }
                .map { "行 ${l.line} (${funName}): \"$it\" | ${l.body}" }
        }
        assertEquals("ViewModel.kt 还有协议字面量分支标签（应改用 ProtocolGenerated 常量）：$bad", emptyList<String>(), bad)
        // 白名单那一处仍是 banner 级别（不是把事件分支误当 banner 级别放行）
        val banner = literalLabels(vm).filter { enclosingFun(vm, it.line) == "bannerLevel" }
        assertEquals("bannerLevel 里的字面量分支标签应有 2 条（error/danger 与 warning/warn）", 2, banner.size)
        assertEquals(
            "bannerLevel 的标签被改了",
            listOf(listOf("error", "danger"), listOf("warning", "warn")),
            banner.map { it.tokens },
        )
    }

    /**
     * 3. 剩下的字面量分支标签**恰好**是那批非协议取值：内置命令名（`model`/`thinking`/`name`/`session`）、
     * `ui_notify` method（`notify`）、banner level（`error`/`danger`/`warning`/`warn`）、`status` 事件值
     * （`running`/`thinking`/`compacting`）；子代理计划原因 `empty_text` 已随 P1-2 迁到常量，不再计入白名单。
     * 消息角色（`user`/`assistant`/`tool`）已随分享生成真源迁到 `Share.kt`（user-todo-20261221-r4 R1），
     * ViewModel 不再有这三处标签。多一个 ⇒ 又有裸字面量混进来；少一个 ⇒ 白名单过期（顺手把断言收紧）。
     */
    @Test
    fun `剩下的字面量分支标签只有非协议取值`() {
        val expected = setOf(
            "model", "thinking", "name", "session",
            "notify",
            "error", "danger", "warning", "warn",
            "running", "compacting",
        )
        val actual = literalLabels(vmSource()).flatMap { it.tokens }.toSet()
        assertEquals("ViewModel.kt 的字面量分支标签集合变了", expected, actual)
    }

    /** 4. 事件面：`applyEvent` 的 `when (type)` 分支逐个走 `ProtocolConst.EVENT_*` 常量。 */
    @Test
    fun `applyEvent 的事件分支全部走 ProtocolGenerated 常量`() {
        val names = namedConstants(constSource(), "EVENT_").keys
        val body = fnBody(vmSource(), "private fun applyEvent(session: SseSession, e: JSONObject) {")
        val missing = names.filter { "ProtocolConst.$it" !in body }
        assertEquals("applyEvent 缺这些 EVENT_ 常量引用：$missing", emptyList<String>(), missing)
        // 分支标签行都以常量开头（`ProtocolConst.EVENT_X ->`）；29 行 + tool_call/tool_start 并列
        // 那一行的第二个标签 = 30 个事件分支（再加上非分支位置的 session_added/text_delta/thinking_delta）。
        val labelLines = body.lines().count { it.trimStart().startsWith("ProtocolConst.EVENT_") }
        assertTrue("applyEvent 里读到的事件分支标签行只有 $labelLines 条（应 ≥ 29）", labelLines >= 29)
        assertTrue(
            "applyEvent 的 tool_call/tool_start 并列分支没走常量",
            "ProtocolConst.EVENT_TOOL_CALL, ProtocolConst.EVENT_TOOL_START ->" in body,
        )
    }

    /** 5. 错误码面：配对/鉴权两张人话表的 `when (errorCode)` 分支也走 `ProtocolConst.ERROR_*`。 */
    @Test
    fun `错误码分支全部走 ProtocolGenerated 常量`() {
        val vm = vmSource()
        val pairing = fnBody(vm, "private fun pairingErrorMessage(err: Throwable, url: String): String")
        for (n in listOf(
            "ERROR_INVALID_CODE", "ERROR_CODE_USED", "ERROR_CODE_EXPIRED",
            "ERROR_CODE_LOCKED", "ERROR_RATE_LIMITED",
        )) {
            assertTrue("pairingErrorMessage 缺 ProtocolConst.$n", "ProtocolConst.$n" in pairing)
        }
        assertTrue(
            "pairingErrorMessage 的 invalid_name/invalid_platform 没走常量",
            "ProtocolConst.ERROR_INVALID_NAME, ProtocolConst.ERROR_INVALID_PLATFORM ->" in pairing,
        )
        val auth = fnBody(vm, "private fun deviceAuthHint(err: Throwable): String?")
        assertTrue("deviceAuthHint 缺 ProtocolConst.ERROR_DEVICE_REVOKED", "ProtocolConst.ERROR_DEVICE_REVOKED ->" in auth)
        assertTrue("deviceAuthHint 缺 ProtocolConst.ERROR_BAD_SIGNATURE", "ProtocolConst.ERROR_BAD_SIGNATURE ->" in auth)
    }
}

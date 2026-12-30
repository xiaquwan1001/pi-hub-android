package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 共享协议夹具的安卓侧消费测试（批次 `decouple-r3` lane A2；夹具由 `pi-hub/scripts/gen-protocol.mjs`
 * 从 `pi-hub-server/packages/protocol/fixtures/` 下全部样本合并生成 `protocol-verifier/src/test/resources/protocol-fixtures.json`）。
 *
 * 为什么需要：夹具是契约的**样本层**（P 在服务端侧验证覆盖与归属），但如果安卓解析器从没吃过这些
 * 样本，「客户端真的认这些帧」就只是散文。这里把同一批样本喂给真解析器 [SseStreamParser]，并核对
 * 帧里的 `type`/`code` 都在生成常量 [ProtocolGenerated] 的集合里。
 *
 * 不碰 org.json（JVM 单测里 android.jar 的 org.json 是桩，调方法即抛）：本文件自带一个只够用的
 * 递归下降 JSON 解析器（对象/数组/字符串/数字/真/假/空），夹具形状是生成器写的，稳定可控。
 */
class FixtureProtocolTest {

    // ---------- 最小 JSON 解析（只为读夹具资源；不是通用实现） ----------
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

    private fun fixtures(): List<Map<String, Any?>> {
        val stream = javaClass.classLoader!!.getResourceAsStream("protocol-fixtures.json")
            ?: error("缺 protocol-verifier/src/test/resources/protocol-fixtures.json（跑 pi-hub: node scripts/gen-protocol.mjs --write）")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        @Suppress("UNCHECKED_CAST")
        val root = Json(text).parse() as Map<String, Any?>
        assertEquals(
            "夹具快照的协议版本必须等于生成常量（gen-protocol --check 会先钉字节同步）",
            ProtocolGenerated.VERSION,
            (root["protocolVersion"] as Number).toInt(),
        )
        @Suppress("UNCHECKED_CAST")
        return (root["fixtures"] as List<Any?>).map { it as Map<String, Any?> }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.obj(key: String): Map<String, Any?>? = get(key) as? Map<String, Any?>

    private fun String.after(slash: String) = substringAfter(slash, "")

    @Test
    fun `sse 夹具的 data-type 都在生成常量里`() {
        val rows = fixtures().filter { (it["path"] as String).startsWith("sse/") }
        assertTrue("sse 夹具不能是空的", rows.isNotEmpty())
        val bad = rows.mapNotNull { row ->
            val type = row.obj("data")?.get("type") as? String
            if (type == null || type !in ProtocolGenerated.EVENT_TYPES) "${row["path"]}: type=$type" else null
        }
        assertEquals("有 sse 夹具的 type 不在 ProtocolGenerated.EVENT_TYPES：$bad", emptyList<String>(), bad)
    }

    @Test
    fun `错误码夹具的 body-code 都在生成常量里`() {
        val rows = fixtures().filter { (it["path"] as String).startsWith("errors/") }
        assertTrue("errors 夹具不能是空的", rows.isNotEmpty())
        val bad = rows.mapNotNull { row ->
            val code = row.obj("body")?.get("code") as? String
            if (code == null || code !in ProtocolGenerated.ERROR_CODES) "${row["path"]}: code=$code" else null
        }
        assertEquals("有错误码夹具不在 ProtocolGenerated.ERROR_CODES：$bad", emptyList<String>(), bad)
    }

    @Test
    fun `连接夹具喂解析器后帧类型正确`() {
        val rows = fixtures().filter { (it["path"] as String).startsWith("connection/") }
        assertEquals("连接夹具应为 live / gap / comment-ping 三条", 3, rows.size)
        val byName = rows.associateBy { (it["path"] as String).after("connection/") }
        val liveRow = byName.getValue("live.json")
        assertTrue("live 夹具的 data.type 必须是 live", liveRow.obj("data")?.get("type") == ProtocolGenerated.BOUNDARY_FRAME)
        val liveFrame = feed(SseStreamParser(firstConnect = true), frameJson(liveRow))
        assertTrue("live 夹具应结算成 Live，实际 $liveFrame", liveFrame is SseStreamFrame.Live)

        val gapRow = byName.getValue("gap.json")
        assertTrue("gap 夹具的 data.type 必须是 gap", gapRow.obj("data")?.get("type") == ProtocolGenerated.GAP_FRAME)
        val gapFrame = feed(SseStreamParser(firstConnect = true), frameJson(gapRow))
        assertTrue("gap 夹具在边界前也要交付 Gap，实际 $gapFrame", gapFrame is SseStreamFrame.Gap)

        assertTrue("comment-ping 夹具没有 data（注释帧不给 EventSource 交付）", byName.getValue("comment-ping.json")["data"] == null)

        // 注释帧 `: ping`：不算 data 帧，不建边界、不结算任何事件
        val pingParser = SseStreamParser(firstConnect = true)
        assertEquals(null, pingParser.line(": ping"))
        assertEquals(null, pingParser.line(""))
    }

    /** 由夹具的 `data` 拼回一行 JSON（解析器只扫顶层 `type`，字段顺序无所谓）。 */
    private fun frameJson(row: Map<String, Any?>): String {
        val data = row.obj("data") ?: return ""
        // 夹具的 data 是 JSON 对象；这里按「契约发得出来的最小形状」拼回一行（顺序无所谓，解析器只扫 type）。
        return data.entries.joinToString(",", "{", "}") { (k, v) ->
            val value = when (v) {
                is String -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
                null -> "null"
                else -> v.toString()
            }
            "\"$k\":$value"
        }
    }

    /** 喂一行 `data:` + 空行，返回该帧结算结果。 */
    private fun feed(parser: SseStreamParser, data: String): SseStreamFrame? {
        if (data.isNotEmpty()) parser.line("data: $data")
        return parser.line("")
    }
}

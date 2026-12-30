package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 协议客户端语义单测（client-audit 04 E4/E7/E8/E9）：
 * - 能力协商（capabilities 解析 + protocolVersion 版本门，含缺失/不匹配阴控）；
 * - 错误重试（GET/HEAD retryable 重试一次；POST 等非幂等不重试；retryAfterMs/Retry-After 优先序）；
 * - 幂等键（clientRequestId/clientMessageId 的生成/失败重试复用/清除）；
 * - 全局流摘要对账（sessionsDigest 变化或重连后重拉；live 帧解析出 sessionsDigest）；
 * - 源码接线锚点（Api.execute 重试 + createSession/prompt 幂等键 + ViewModel 全局摘要重拉）。
 */
class ProtocolClientTest {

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

    // ---------- E7 版本门 + 能力协商 ----------

    @Test
    fun `版本门 同版本 ok 服务端更新 newer 服务端更旧 older 缺失 unknown`() {
        assertEquals(ProtocolNegotiationStatus.OK, negotiateProtocol(1, 1).status)
        assertTrue(negotiateProtocol(1, 1).compatible)
        val newer = negotiateProtocol(2, 1)
        assertEquals(ProtocolNegotiationStatus.SERVER_NEWER, newer.status)
        assertFalse(newer.compatible)
        val older = negotiateProtocol(0, 1)
        assertEquals(ProtocolNegotiationStatus.SERVER_OLDER, older.status)
        assertFalse(older.compatible)
        val unknown = negotiateProtocol(null, 1)
        assertEquals(ProtocolNegotiationStatus.UNKNOWN, unknown.status)
        assertTrue("旧服务端缺字段不提示（兼容）", unknown.compatible)
        assertNull(unknown.serverVersion)
    }

    @Test
    fun `阴控 缺失版本不误判成 ok 或 newer`() {
        val n = negotiateProtocol(null, ProtocolGenerated.VERSION)
        assertTrue(n.status == ProtocolNegotiationStatus.UNKNOWN)
        assertTrue(n.compatible)
    }

    @Test
    fun `capabilities 归一 缺字段 false 数组去空白去重`() {
        val missing = capabilitiesOf(null)
        assertFalse(missing.supported)
        assertTrue(missing.values.isEmpty())
        assertFalse(missing.has("global-sse"))
        val parsed = capabilitiesOf(listOf(" global-sse ", "", "prompt-idempotency", "global-sse"))
        assertTrue(parsed.supported)
        assertEquals(setOf("global-sse", "prompt-idempotency"), parsed.values)
        assertTrue(parsed.has("global-sse"))
        assertFalse(parsed.has("handoff"))
    }

    @Test
    fun `能力门三态 已知缺能力不发字段 含能力或未知保持发送`() {
        assertFalse(
            "已声明且不含 prompt-idempotency ⇒ 不发 clientMessageId",
            capabilityGateAllows(known = true, values = emptySet(), name = PROTOCOL_CAP_PROMPT_IDEMPOTENCY),
        )
        assertFalse(
            "已声明只有别项 ⇒ 也不发",
            capabilityGateAllows(known = true, values = setOf("global-sse"), name = PROTOCOL_CAP_PROMPT_IDEMPOTENCY),
        )
        assertTrue(
            "已声明且含 prompt-idempotency ⇒ 发送",
            capabilityGateAllows(known = true, values = setOf(PROTOCOL_CAP_PROMPT_IDEMPOTENCY), name = PROTOCOL_CAP_PROMPT_IDEMPOTENCY),
        )
        assertTrue(
            "未知（旧服务端缺 capabilities / 未握手）⇒ 保持发送",
            capabilityGateAllows(known = false, values = emptySet(), name = PROTOCOL_CAP_PROMPT_IDEMPOTENCY),
        )
    }

    @Test
    fun `sseStringArrayField 只认顶层字符串数组 缺失与坏形状回 null`() {
        val raw = """{"ok":true,"protocolVersion":1,"capabilities":["global-sse","prompt-idempotency"],"nested":{"capabilities":["x"]}}"""
        assertEquals(listOf("global-sse", "prompt-idempotency"), sseStringArrayField(raw, "capabilities"))
        assertNull("缺字段 ⇒ null", sseStringArrayField("""{"protocolVersion":1}""", "capabilities"))
        assertNull("非数组 ⇒ null", sseStringArrayField("""{"capabilities":"global-sse"}""", "capabilities"))
        assertNull("嵌套同名键不误命中", sseStringArrayField("""{"nested":{"capabilities":["x"]}}""", "capabilities"))
        assertEquals(
            "数组内非字符串元素跳过",
            listOf("a", "b"),
            sseStringArrayField("""{"capabilities":["a",42,null,"b"]}""", "capabilities"),
        )
    }

    // ---------- E8 错误重试 ----------

    @Test
    fun `GET 429 retryable 重试一次并按 retryAfterMs 等待`() {
        val d = planHttpRetry(method = "GET", status = 429, retryable = true, retryAfterMs = 1200L)
        assertTrue(d.retry)
        assertEquals(1200L, d.delayMs)
        val again = planHttpRetry(method = "GET", status = 429, retryable = true, retryAfterMs = 1200L, attempt = 1)
        assertFalse("最多重试一次", again.retry)
        assertEquals(0L, again.delayMs)
    }

    @Test
    fun `阴控 POST prompt 等非幂等写绝不重试`() {
        for (method in listOf("POST", "PUT", "DELETE", "PATCH")) {
            val d = planHttpRetry(method = method, status = 429, retryable = true, retryAfterMs = 100L)
            assertFalse("$method 不重试", d.retry)
        }
        assertFalse(planHttpRetry("GET", 400, retryable = false).retry)
        assertTrue("HEAD 是安全方法", planHttpRetry("HEAD", 503, retryable = true).retry)
    }

    @Test
    fun `旧服务端缺 retryable 按 429 与 5xx 兜底`() {
        assertFalse(planHttpRetry("GET", 400, retryable = null).retry)
        val d = planHttpRetry("GET", 502, retryable = null)
        assertTrue(d.retry)
        assertEquals(DEFAULT_RETRY_AFTER_MS, d.delayMs)
    }

    @Test
    fun `retryAfterMs 优先于 Retry-After 头 都缺用默认 5000`() {
        val header = planHttpRetry("GET", 429, retryable = true, retryAfterMs = null, retryAfterHeader = "3")
        assertTrue(header.retry)
        assertEquals(3000L, header.delayMs)
        val bodyWins = planHttpRetry("GET", 429, retryable = true, retryAfterMs = 1500L, retryAfterHeader = "9")
        assertEquals(1500L, bodyWins.delayMs)
        val fallback = planHttpRetry("GET", 500, retryable = true)
        assertEquals(5000L, fallback.delayMs)
    }

    @Test
    fun `Retry-After 解析与 429 等待秒数`() {
        assertEquals(5000L, parseRetryAfterHeaderMs("5"))
        assertEquals(1200L, parseRetryAfterHeaderMs("1.2"))
        assertEquals(2000L, parseRetryAfterHeaderMs(" 2 "))
        assertNull(parseRetryAfterHeaderMs("-1"))
        assertNull(parseRetryAfterHeaderMs("soon"))
        assertNull(parseRetryAfterHeaderMs(null))
        assertEquals(2L, retryAfterSeconds(1200L))
        assertEquals(5L, retryAfterSeconds(5000L))
        assertEquals(1L, retryAfterSeconds(0L))
        assertEquals(5L, retryAfterSeconds(null))
    }

    // ---------- E9 幂等键 ----------

    @Test
    fun `幂等键 首次生成 失败重试复用 清除后重新生成`() {
        var seq = 0
        val gen = { "k-${++seq}" }
        val first = resolveIdempotencyAttempt(null, "s1\nhello\n", gen)
        assertEquals("k-1", first.key)
        val retry = resolveIdempotencyAttempt(first, "s1\nhello\n", gen)
        assertEquals("k-1", retry.key)
        assertEquals("同 signature 不重新生成", 1, seq)
        val changed = resolveIdempotencyAttempt(first, "s1\nother\n", gen)
        assertEquals("k-2", changed.key)
        assertNull("成功清除匹配 key", clearIdempotencyAttempt(first, first.key))
        assertEquals("阴控 迟到回包不清别的 key", first, clearIdempotencyAttempt(first, "k-other"))
        val fresh = resolveIdempotencyAttempt(clearIdempotencyAttempt(first, first.key), "s1\nhello\n", gen)
        assertEquals("k-3", fresh.key)
    }

    @Test
    fun `newClientId 带前缀非空且两次不同`() {
        val a = newClientId("android-msg")
        val b = newClientId("android-msg")
        assertTrue(a.startsWith("android-msg-"))
        assertTrue(a.isNotBlank())
        assertTrue(a != b)
    }

    // ---------- E4 全局流摘要 ----------

    @Test
    fun `全局摘要 首次只记基线 变化或重连重拉 旧服务端缺摘要不丢基线`() {
        val first = planGlobalLiveSync(null, "d1")
        assertFalse(first.reload)
        assertEquals("d1", first.nextDigest)
        assertFalse(planGlobalLiveSync("d1", "d1").reload)
        val changed = planGlobalLiveSync("d1", "d2")
        assertTrue(changed.reload)
        assertEquals("d2", changed.nextDigest)
        val reconnected = planGlobalLiveSync("d1", "d1", reconnect = true)
        assertTrue(reconnected.reload)
        val legacy = planGlobalLiveSync("d1", null)
        assertFalse("阴控 缺摘要不误重拉", legacy.reload)
        assertEquals("d1", legacy.nextDigest)
        assertTrue(planGlobalLiveSync(null, null, reconnect = true).reload)
    }

    @Test
    fun `live 边界帧解析出 sessionsDigest 注释帧与缺字段为 null`() {
        val parser = SseStreamParser(firstConnect = true)
        val comment = parser.line(": live") as SseStreamFrame.Live
        assertEquals(null, comment.sessionsDigest)
        parser.line("""data: {"type":"live","epoch":null,"sessionsDigest":"abc123"}""")
        val boundary = parser.line("") as SseStreamFrame.Live
        assertEquals("abc123", boundary.sessionsDigest)
        assertNull(boundary.since)
        parser.line("""data: {"type":"live","epoch":"e1"}""")
        val plain = parser.line("") as SseStreamFrame.Live
        assertNull("缺 sessionsDigest 不编造", plain.sessionsDigest)
        assertEquals("e1", plain.epoch)
    }

    // ---------- 源码接线锚点 ----------

    @Test
    fun `源码锚点 Api execute 走 planHttpRetry 且 createSession prompt 带幂等键`() {
        val api = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        assertTrue("execute 缺 planHttpRetry 调用", api.contains("planHttpRetry("))
        assertTrue("execute 缺重试前等待", api.contains("Thread.sleep(plan.delayMs)"))
        assertTrue("httpError 缺 retryable 读取", api.contains("err.optBoolean(\"retryable\")"))
        assertTrue("httpError 缺 Retry-After 头读取", api.contains("parseRetryAfterHeaderMs(retryAfterHeader)"))
        assertTrue("createSession 缺 clientRequestId", api.contains("body.put(\"clientRequestId\", clientRequestId)"))
        assertTrue("prompt 缺 clientMessageId", api.contains("body.put(\"clientMessageId\", clientMessageId)"))
        assertTrue("healthCapabilities 缺解析", api.contains("sseStringArrayField(health.toString(), PROTOCOL_CAPABILITIES_FIELD)"))
        assertTrue("healthCapabilitiesInfo 缺 supported/values 归一", api.contains("internal fun healthCapabilitiesInfo(health: JSONObject): HealthCapabilities"))
    }

    @Test
    fun `源码锚点 ViewModel 幂等键与全局摘要重拉接线`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        assertTrue(vm.contains("apiNow.createSession(cwd, pending, clientRequestId = createAttempt.key)"))
        assertTrue("发送路径 clientMessageId 需过能力门", vm.contains("apiNow.prompt(id, composed.text, composed.images, clientMessageId = promptClientMessageId(promptAttempt.key))"))
        assertTrue("排队路径 clientMessageId 需过能力门", vm.contains("clientMessageId = promptClientMessageId(promptAttempt.key),"))
        assertTrue("能力门读 serverCapabilitiesKnown/serverCapabilities", vm.contains("capabilityGateAllows(st.serverCapabilitiesKnown, st.serverCapabilities, PROTOCOL_CAP_PROMPT_IDEMPOTENCY)"))
        assertTrue(vm.contains("planGlobalLiveSync(globalSessionsDigest, digest, reconnect = globalBoundarySeen)"))
        assertTrue(vm.contains("if (plan.reload) refreshSessions(quiet = true)"))
        assertTrue(vm.contains("val caps = a.healthCapabilitiesInfo(health)"))
        assertTrue(vm.contains("capabilities = caps.values,"))
        assertTrue(vm.contains("capabilitiesKnown = caps.supported,"))
        assertTrue(vm.contains("serverCapabilities = data.capabilities"))
        assertTrue(vm.contains("serverCapabilitiesKnown = data.capabilitiesKnown"))
    }
}

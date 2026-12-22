package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** client-pi-config-r1：PiConfig.kt 纯函数（摘要脱敏 / 网关请求校验）+ 主机作用域接线断言。 */
class PiConfigTest {

    private fun summaryReadyInput(): Map<String, Any?> = mapOf(
        "ok" to true,
        "rev" to "sha256:abc",
        "defaults" to mapOf("provider" to " custom.ustc-pool ", "model" to " ustc-dsf "),
        "providers" to listOf(
            mapOf(
                "id" to "custom.ustc-pool",
                "name" to "ustc pool",
                "kind" to "custom",
                "baseUrl" to "http://127.0.0.1:4000",
                "api" to "openai-completions",
                "modelsCount" to 5,
                "key" to mapOf("configured" to true, "source" to "auth", "key" to "sk-secret-plaintext"),
                "auth" to mapOf("kind" to "api_key", "ready" to true),
                "writable" to true,
            ),
            mapOf(
                "id" to "openai",
                "name" to "OpenAI",
                "kind" to "builtin",
                "baseUrl" to "https://api.openai.com",
                "api" to "openai-responses",
                "modelsCount" to 3,
                "key" to mapOf("configured" to false, "source" to "none"),
                "auth" to mapOf("kind" to "none", "ready" to false),
                "writable" to true,
            ),
        ),
        "warnings" to listOf("warn one", "", 42),
    )

    @Test
    fun `piConfigSummary ready 保留顺序字段规范且绝不输出 key 明文`() {
        val s = piConfigSummary(summaryReadyInput())
        assertTrue(s.available)
        assertNull(s.errorKey)
        assertEquals("custom.ustc-pool", s.defaults.provider)
        assertEquals("ustc-dsf", s.defaults.model)
        assertEquals(listOf("warn one"), s.warnings)
        assertEquals(listOf("custom.ustc-pool", "openai"), s.rows.map { it.id })
        val first = s.rows[0]
        assertEquals("ustc pool", first.name)
        assertEquals("custom", first.kind)
        assertEquals("http://127.0.0.1:4000", first.baseUrl)
        assertEquals("openai-completions", first.api)
        assertEquals(5, first.modelsCount)
        assertEquals("configured", first.keyState)
        assertEquals("auth", first.keySource)
        assertEquals("piConfig.keyConfigured", first.keyLabelKey)
        assertEquals("api_key", first.authKind)
        assertTrue(first.authReady)
        assertTrue(first.writable)
        val second = s.rows[1]
        assertEquals("missing", second.keyState)
        assertEquals("piConfig.keyMissing", second.keyLabelKey)
        assertEquals("builtin", second.kind)
        // 阴性控制：即便输入夹带 key 明文，规范输出 / Map 序列化里也不能出现。
        val dumped = s.toMap().toString()
        assertFalse("摘要输出泄露了 key 明文: $dumped", dumped.contains("sk-secret-plaintext"))
        assertFalse("摘要对象泄露了 key 明文: $s", s.toString().contains("sk-secret-plaintext"))
        assertFalse("规范 Map 不应出现 apiKey 字段", dumped.contains("apiKey"))
    }

    @Test
    fun `piConfigSummary 坏输入统一不可用态`() {
        val badInputs = listOf<Any?>(
            null,
            "not-an-object",
            listOf(1, 2),
            mapOf("ok" to false, "providers" to emptyList<Any?>()),
            mapOf("ok" to "true", "providers" to emptyList<Any?>()),
            mapOf("providers" to emptyList<Any?>()),
            mapOf("ok" to true, "providers" to "not-an-array"),
        )
        for (input in badInputs) {
            val s = piConfigSummary(input)
            assertFalse("输入应判不可用: $input", s.available)
            assertEquals(PI_CONFIG_UNAVAILABLE_KEY, s.errorKey)
            assertEquals(emptyList<PiConfigRow>(), s.rows)
            assertEquals(emptyList<String>(), s.warnings)
            assertEquals("", s.defaults.provider)
            assertEquals("", s.defaults.model)
        }
    }

    @Test
    fun `piConfigSummary 跳过无效 provider 并归一坏字段`() {
        val input = mapOf(
            "ok" to true,
            "defaults" to mapOf("provider" to 123, "model" to null),
            "providers" to listOf(
                "not-a-map",
                mapOf("name" to "missing id"),
                mapOf("id" to "bad id!", "name" to "bad"),
                mapOf(
                    "id" to "custom.a",
                    "name" to "",
                    "kind" to "weird",
                    "baseUrl" to null,
                    "api" to 55,
                    "modelsCount" to -2,
                    "key" to mapOf("configured" to "yes", "source" to "bogus"),
                    "auth" to mapOf("kind" to "weird", "ready" to "yes"),
                    "writable" to "true",
                ),
                mapOf(
                    "id" to "custom.b",
                    "name" to " B ",
                    "kind" to "custom",
                    "baseUrl" to "https://b.example",
                    "api" to "openai-completions",
                    "modelsCount" to "3",
                    "key" to mapOf("configured" to false, "source" to "env"),
                    "auth" to mapOf("kind" to "oauth", "ready" to true),
                    "writable" to false,
                ),
                mapOf("id" to "openai", "kind" to "builtin", "baseUrl" to "https://api.openai.com"),
            ),
        )
        val s = piConfigSummary(input)
        assertTrue(s.available)
        assertEquals("", s.defaults.provider)
        assertEquals("", s.defaults.model)
        assertEquals(listOf("custom.a", "custom.b", "openai"), s.rows.map { it.id })
        val a = s.rows[0]
        assertEquals("custom.a", a.name)
        assertEquals("custom", a.kind)
        assertEquals("", a.baseUrl)
        assertEquals("", a.api)
        assertEquals(0, a.modelsCount)
        assertEquals("unknown", a.keyState)
        assertEquals("none", a.keySource)
        assertEquals("piConfig.keyUnknown", a.keyLabelKey)
        assertEquals("none", a.authKind)
        assertFalse(a.authReady)
        assertFalse(a.writable)
        val b = s.rows[1]
        assertEquals("B", b.name)
        assertEquals(3, b.modelsCount)
        assertEquals("missing", b.keyState)
        assertEquals("env", b.keySource)
        assertEquals("oauth", b.authKind)
        assertTrue(b.authReady)
        assertFalse(b.writable)
        assertEquals("builtin", s.rows[2].kind)
    }

    @Test
    fun `buildGatewayRequest 留空 key 保持原值且省略可选字段`() {
        val form = mapOf(
            "rev" to " rev1 ",
            "provider" to " custom.ustc-pool ",
            "baseUrl" to " http://127.0.0.1:4000 ",
            "apiKey" to "",
            "clearKey" to false,
            "api" to "",
            "models" to null,
        )
        val plan = buildGatewayRequest(form)
        assertTrue(plan.ok)
        assertEquals(emptyList<String>(), plan.errors)
        assertEquals(
            mapOf(
                "rev" to "rev1",
                "provider" to "custom.ustc-pool",
                "baseUrl" to "http://127.0.0.1:4000",
            ),
            plan.request,
        )
        assertFalse(plan.request!!.containsKey("apiKey"))
        assertFalse(plan.request!!.containsKey("clearKey"))
        assertFalse(plan.request!!.containsKey("api"))
        assertFalse(plan.request!!.containsKey("models"))
        // apiKey 键缺失（undefined）同样视为保持。
        val withoutKey = form.toMutableMap().also { it.remove("apiKey") }
        assertTrue(buildGatewayRequest(withoutKey).ok)
    }

    @Test
    fun `buildGatewayRequest 显式清 key 只带 clearKey true`() {
        val form = mapOf(
            "rev" to "rev1",
            "provider" to "custom.a",
            "baseUrl" to "https://gw.example",
            "clearKey" to true,
        )
        val plan = buildGatewayRequest(form)
        assertTrue(plan.ok)
        assertEquals(true, plan.request?.get("clearKey"))
        assertFalse(plan.request!!.containsKey("apiKey"))
    }

    @Test
    fun `buildGatewayRequest key 与 clearKey 冲突拒绝`() {
        val form = mapOf(
            "rev" to "rev1",
            "provider" to "custom.a",
            "baseUrl" to "https://gw.example",
            "apiKey" to "sk-test",
            "clearKey" to true,
        )
        val plan = buildGatewayRequest(form)
        assertFalse(plan.ok)
        assertNull(plan.request)
        assertEquals(listOf("piConfig.errKeyClearConflict"), plan.errors)
        // 空白 key 与 clearKey 同时给：先 errKey 再冲突（顺序固定）。
        val whitespace = buildGatewayRequest(form + ("apiKey" to "   "))
        assertEquals(listOf("piConfig.errKey", "piConfig.errKeyClearConflict"), whitespace.errors)
    }

    @Test
    fun `buildGatewayRequest 拒绝非 http(s) 与内嵌凭据 URL`() {
        val badUrls = listOf(
            "ftp://example.com",
            "http://user:pass@example.com",
            "https://user@example.com",
            "http://",
            "http://example.com/bad path",
            "https://example.com/" + "a".repeat(2048),
        )
        for (url in badUrls) {
            val plan = buildGatewayRequest(
                mapOf("rev" to "r", "provider" to "custom.a", "baseUrl" to url),
            )
            assertFalse("应拒绝 URL: $url", plan.ok)
            assertTrue("应报 errUrl: $url -> ${plan.errors}", plan.errors.contains("piConfig.errUrl"))
        }
        val ok = buildGatewayRequest(
            mapOf("rev" to "r", "provider" to "custom.a", "baseUrl" to "https://gw.example:8443/v1"),
        )
        assertTrue(ok.ok)
        assertEquals("https://gw.example:8443/v1", ok.request?.get("baseUrl"))
    }

    @Test
    fun `buildGatewayRequest provider id 校验`() {
        val badProviders = listOf("", "bad id", "a/b", "a:b", "a".repeat(65))
        for (provider in badProviders) {
            val plan = buildGatewayRequest(
                mapOf("rev" to "r", "provider" to provider, "baseUrl" to "https://gw.example"),
            )
            assertFalse("应拒绝 provider: $provider", plan.ok)
            assertEquals(listOf("piConfig.errProvider"), plan.errors)
        }
        val ok = buildGatewayRequest(
            mapOf("rev" to "r", "provider" to "custom.a_b-c.1", "baseUrl" to "https://gw.example"),
        )
        assertTrue(ok.ok)
    }

    @Test
    fun `buildGatewayRequest key 空白 非字符串 超长 NUL 拒绝 8192 边界放行`() {
        val badKeys = listOf<Any?>("   ", 123, true, "a".repeat(8193), "sk\u0000x")
        for (key in badKeys) {
            val plan = buildGatewayRequest(
                mapOf("rev" to "r", "provider" to "custom.a", "baseUrl" to "https://gw.example", "apiKey" to key),
            )
            assertFalse("应拒绝 key: $key", plan.ok)
            assertEquals(listOf("piConfig.errKey"), plan.errors)
        }
        val boundary = "k".repeat(8192)
        val plan = buildGatewayRequest(
            mapOf("rev" to "r", "provider" to "custom.a", "baseUrl" to "https://gw.example", "apiKey" to boundary),
        )
        assertTrue(plan.ok)
        assertEquals(boundary, plan.request?.get("apiKey"))
    }

    @Test
    fun `buildGatewayRequest api 与 models 校验及归一`() {
        val base = mapOf("rev" to "r", "provider" to "custom.a", "baseUrl" to "https://gw.example")
        assertEquals(listOf("piConfig.errApi"), buildGatewayRequest(base + ("api" to 123)).errors)
        assertEquals(
            listOf("piConfig.errModels"),
            buildGatewayRequest(base + ("models" to emptyList<Any?>())).errors,
        )
        assertEquals(
            listOf("piConfig.errModels"),
            buildGatewayRequest(base + ("models" to "x")).errors,
        )
        assertEquals(
            listOf("piConfig.errModels"),
            buildGatewayRequest(base + ("models" to listOf(mapOf("id" to " "), mapOf("id" to "b")))).errors,
        )
        assertEquals(
            listOf("piConfig.errModels"),
            buildGatewayRequest(base + ("models" to listOf(mapOf("name" to "no-id")))).errors,
        )
        val plan = buildGatewayRequest(
            base + mapOf(
                "api" to "  openai-completions  ",
                "models" to listOf(
                    mapOf("id" to " a ", "contextWindow" to 128000),
                    mapOf("id" to "b"),
                ),
            ),
        )
        assertTrue(plan.ok)
        assertEquals("openai-completions", plan.request?.get("api"))
        assertEquals(
            listOf(mapOf("id" to "a"), mapOf("id" to "b")),
            plan.request?.get("models"),
        )
        val blankApi = buildGatewayRequest(base + ("api" to "   "))
        assertFalse(blankApi.ok)
        assertNull(blankApi.request)
        assertEquals(listOf("piConfig.errApi"), blankApi.errors)
    }

    @Test
    fun `buildGatewayRequest 全部坏字段错误键顺序固定`() {
        val plan = buildGatewayRequest(
            mapOf(
                "rev" to "",
                "provider" to "",
                "baseUrl" to "ftp://example.com",
                "apiKey" to "   ",
                "clearKey" to true,
                "api" to 1,
                "models" to emptyList<Any?>(),
            ),
        )
        assertFalse(plan.ok)
        assertNull(plan.request)
        assertEquals(
            listOf(
                "piConfig.errRev",
                "piConfig.errProvider",
                "piConfig.errUrl",
                "piConfig.errKey",
                "piConfig.errKeyClearConflict",
                "piConfig.errApi",
                "piConfig.errModels",
            ),
            plan.errors,
        )
        assertNull(buildGatewayRequest(null).request)
        assertEquals(
            listOf("piConfig.errRev", "piConfig.errProvider", "piConfig.errUrl"),
            buildGatewayRequest(null).errors,
        )
    }

    @Test
    fun `piConfigViewOf 解析 rev 与不可用兜底`() {
        val view = piConfigViewOf(mapOf("ok" to true, "rev" to " r1 ", "providers" to emptyList<Any?>()))
        assertEquals("r1", view.rev)
        assertTrue(view.summary.available)
        assertFalse(piConfigViewOf(mapOf("ok" to false, "rev" to "r1")).summary.available)
        val ok = piConfigViewOf(mapOf("ok" to true, "rev" to "r2", "providers" to emptyList<Any?>()))
        assertEquals("r2", ok.rev)
        assertTrue(ok.summary.available)
        assertEquals("", piConfigViewOf("bad").rev)
        assertFalse(piConfigViewOf("bad").summary.available)
    }

    @Test
    fun `piConfigErrorText 403 与冲突映射到 piConfig 键文案`() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertEquals(
            Strings.t("piConfig.error.forbidden"),
            piConfigErrorText(HubHttpException(403, "operator required", "operator_required")),
        )
        assertEquals(
            Strings.t("piConfig.error.conflict"),
            piConfigErrorText(HubHttpException(409, "rev mismatch", "pi_config_conflict")),
        )
        assertEquals(
            Strings.t("piConfig.error.corrupt"),
            piConfigErrorText(HubHttpException(409, "bad json", "pi_config_corrupt")),
        )
        assertTrue(piConfigErrorText(java.io.IOException("boom")) == "boom")
    }

    private fun viewModelSource(): String {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (rel in listOf(
                "app/src/main/java/dev/pi/hub/ViewModel.kt",
                "src/main/java/dev/pi/hub/ViewModel.kt",
            )) {
                val f = File(d, rel)
                if (f.isFile) return f.readText()
            }
            dir = d.parentFile
        }
        error("找不到 ViewModel.kt（工作目录=${File("").absolutePath}）")
    }

    @Test
    fun `Viewmodel 模型配置按 hostId 调用且回包守卫 hostEpoch 与 piConfigHostId`() {
        val vm = viewModelSource()
        assertTrue("load 未按 hostId 调 piModelConfig", vm.contains("apiFor(hostId).piModelConfig()"))
        assertTrue("save 未按 hostId 调 piGatewayPut", vm.contains("target.piGatewayPut(body)"))
        val start = vm.indexOf("fun loadPiConfigFor(")
        assertTrue("找不到 loadPiConfigFor", start >= 0)
        val end = vm.indexOf("fun savePiGatewayFor(", start)
        val body = vm.substring(start, if (end > start) end else vm.length)
        assertTrue(body.contains("if (epoch != hostEpoch) return@launch"))
        assertTrue(body.contains("if (_state.value.piConfigHostId != hostId) return@launch"))
    }
}

package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * sudo-bridge-r1 Lane3：安卓侧 sudo bridge 请求（confirm + 掩码 password）纯函数与静态锚点。
 *
 * 判据：
 * - `bridgeRequestPayload`：confirm 允许/拒绝、password 提交（空串拒绝）、两类取消 `{cancelled:true}`；
 * - `bridgeRequestTimeoutMs`：缺省/坏值回落 120s；
 * - `bridgeRequestErrorKey`：409/404/400/403 专用键，未知 null；
 * - 静态正控：ViewModel 消费 `EVENT_BRIDGE_REQUEST` / `EVENT_BRIDGE_RESOLVED` 且 bridge 队列独立；
 *   `Api.answerBridge` 走契约 id；`Ui.kt#BridgeRequestDialog` 用 `PasswordVisualTransformation()` +
 *   `KeyboardType.Password` + `autoCorrect=false` 且不用 `rememberSaveable`；
 *   双表有 bridge.* 与 error.* 键；
 * - 静态阴控：上述任一被改坏（删掩码/改 rememberSaveable/删事件分支/手写路径）同一判据必红。
 */
class BridgeRequestTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun src(rel: String): String = repoFile(rel).readText()

    private fun dialogBody(ui: String): String {
        val start = ui.indexOf("private fun BridgeRequestDialog(")
        if (start < 0) return ""
        val end = ui.indexOf("/* -------------------------------- Main", start)
        return if (end > start) ui.substring(start, end) else ui.substring(start)
    }

    private fun stripLineComments(text: String): String =
        text.split("\n").joinToString("\n") { line -> line.substringBefore("//") }

    // ---------- 纯函数正控 ----------

    @Test
    fun `bridgeRequestPayload confirm 允许与拒绝`() {
        assertEquals(mapOf("confirmed" to true), bridgeRequestPayload("confirm", "allow"))
        assertEquals(mapOf("confirmed" to false), bridgeRequestPayload("confirm", "reject"))
        assertNull("password 不接 allow", bridgeRequestPayload("password", "allow"))
        assertNull("password 不接 reject", bridgeRequestPayload("password", "reject"))
    }

    @Test
    fun `bridgeRequestPayload password 提交与空串拒绝`() {
        assertEquals(mapOf("password" to "s3cret"), bridgeRequestPayload("password", "submit", "s3cret"))
        assertNull("空串禁止提交", bridgeRequestPayload("password", "submit", ""))
        assertNull("null 禁止提交", bridgeRequestPayload("password", "submit", null))
        assertNull("confirm 不接 submit", bridgeRequestPayload("confirm", "submit", "x"))
    }

    @Test
    fun `bridgeRequestPayload 取消两类都给 cancelled=true`() {
        assertEquals(mapOf("cancelled" to true), bridgeRequestPayload("confirm", "cancel"))
        assertEquals(mapOf("cancelled" to true), bridgeRequestPayload("password", "cancel"))
        assertNull(bridgeRequestPayload("confirm", "unknown"))
    }

    @Test
    fun `bridgeRequestTimeoutMs 缺省或坏值回落 120s`() {
        assertEquals(120_000L, BRIDGE_DEFAULT_TIMEOUT_MS)
        assertEquals(120_000L, bridgeRequestTimeoutMs(null))
        assertEquals(120_000L, bridgeRequestTimeoutMs(0L))
        assertEquals(120_000L, bridgeRequestTimeoutMs(-5L))
        assertEquals(5_000L, bridgeRequestTimeoutMs(5_000L))
    }

    @Test
    fun `bridgeRequestErrorKey 409 404 400 403 专用键 其余 null`() {
        assertEquals("error.unknown_bridge_request", bridgeRequestErrorKey(409, "unknown_bridge_request"))
        assertEquals("error.unknown_bridge_request", bridgeRequestErrorKey(404, "not_live"))
        assertEquals("error.unknown_bridge_request", bridgeRequestErrorKey(409, null))
        assertEquals("error.invalid_bridge_answer", bridgeRequestErrorKey(400, "invalid_bridge_answer"))
        assertEquals("error.insecure_bridge_transport", bridgeRequestErrorKey(403, "insecure_bridge_transport"))
        assertNull(bridgeRequestErrorKey(500, null))
        assertNull(bridgeRequestErrorKey(0, null))
    }

    // ---------- 静态锚点（正控 + 阴控） ----------

    private fun staticAnchors(
        vm: String = src("app/src/main/java/dev/pi/hub/ViewModel.kt"),
        ui: String = src("app/src/main/java/dev/pi/hub/Ui.kt"),
        api: String = src("app/src/main/java/dev/pi/hub/Api.kt"),
        protocolConst: String = src("app/src/main/java/dev/pi/hub/ProtocolConst.kt"),
    ): Map<String, Boolean> {
        val dialog = dialogBody(ui)
        val dialogCode = stripLineComments(dialog)
        return mapOf(
            "vm_consumes_events" to
                (stripLineComments(vm).contains("ProtocolConst.EVENT_BRIDGE_REQUEST -> enqueueBridgeRequest(e)") &&
                    stripLineComments(vm).contains("ProtocolConst.EVENT_BRIDGE_RESOLVED -> resolveBridgeRequest(e)")),
            "vm_bridge_queue_separate" to
                (stripLineComments(vm).contains("val bridgeRequests: List<BridgeRequest> = emptyList()") &&
                    stripLineComments(vm).contains("val uiRequests: List<UiRequest> = emptyList()") &&
                    stripLineComments(vm).contains("answeredBridge") &&
                    !stripLineComments(vm).contains("UiRequestOverlay(req")),
            "api_answer_bridge" to
                (api.contains("fun answerBridge(id: String, reqId: String, payload: JSONObject)") &&
                    api.contains("ProtocolPaths.path(\"session-bridge-answer\", \"id\" to id, \"reqId\" to reqId)")),
            "const_bridge_events" to
                (protocolConst.contains("const val EVENT_BRIDGE_REQUEST = \"bridge_request\"") &&
                    protocolConst.contains("const val EVENT_BRIDGE_RESOLVED = \"bridge_resolved\"")),
            "ui_masked_password" to
                (dialog.contains("PasswordVisualTransformation()") &&
                    dialog.contains("keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false)") &&
                    !dialogCode.contains("VisualTransformation.None")),
            "ui_password_not_saveable" to
                (dialog.isNotEmpty() &&
                    !dialogCode.contains("rememberSaveable") &&
                    dialog.contains("onDispose { password = \"\" }") &&
                    dialog.contains("password = \"\"")),
            "strings_keys" to
                (listOf(
                    "bridge.confirmTitle", "bridge.passwordTitle", "bridge.commandLabel", "bridge.reasonLabel",
                    "bridge.passwordPlaceholder", "bridge.allow", "bridge.reject", "bridge.submit", "bridge.cancel",
                    "bridge.queued", "bridge.expired", "bridge.answerFailed",
                    "error.unknown_bridge_request", "error.invalid_bridge_answer", "error.insecure_bridge_transport",
                ).all { k -> ZH_CN.containsKey(k) && EN.containsKey(k) }),
        )
    }

    @Test
    fun `静态正控_两端落点与掩码输入齐全`() {
        val got = staticAnchors()
        for ((name, ok) in got) assertTrue("静态正控失败: $name", ok)
    }

    @Test
    fun `静态阴控_改坏任一锚点同一判据必红`() {
        val ui = src("app/src/main/java/dev/pi/hub/Ui.kt")
        val vm = src("app/src/main/java/dev/pi/hub/ViewModel.kt")
        val api = src("app/src/main/java/dev/pi/hub/Api.kt")
        assertFalse(
            "去掉 PasswordVisualTransformation 必须红",
            staticAnchors(ui = ui.replace("visualTransformation = PasswordVisualTransformation(),", "")).getValue("ui_masked_password"),
        )
        assertFalse(
            "改成 rememberSaveable 必须红",
            staticAnchors(ui = ui.replace("var password by remember(req.reqId)", "var password by rememberSaveable(req.reqId)")).getValue("ui_password_not_saveable"),
        )
        assertFalse(
            "去掉 EVENT_BRIDGE_REQUEST 分支必须红",
            staticAnchors(vm = vm.replace("ProtocolConst.EVENT_BRIDGE_REQUEST -> enqueueBridgeRequest(e)", "")).getValue("vm_consumes_events"),
        )
        assertFalse(
            "answerBridge 改手写路径必须红",
            staticAnchors(api = api.replace("ProtocolPaths.path(\"session-bridge-answer\", \"id\" to id, \"reqId\" to reqId)", "manualPath")).getValue("api_answer_bridge"),
        )
    }
}

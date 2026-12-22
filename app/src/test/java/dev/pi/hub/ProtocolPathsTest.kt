package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 契约端点路径拼装（PLAN protocol-ui-unify-r1 C-A1）：`ProtocolPaths.path` 吃生成物
 * [ProtocolGenerated.ENDPOINT_PATHS]，把 `:name` 占位符替换成 URL 编码后的实参。
 *
 * 坏的 id / 缺参 / 多余参数必须抛 [IllegalArgumentException]（消息带 id/参数名）：
 * 拼错或漏参不能静默发出一个 404 路径。纯 JVM，不碰网络/Android。
 */
class ProtocolPathsTest {

    @Test
    fun `占位符替换并做 URL 编码`() {
        assertEquals(
            "/v1/sessions/a+b%2Fc%2Bd/history",
            ProtocolPaths.path("session-history", "id" to "a b/c+d"),
        )
        assertEquals(
            "/v1/sessions/s+1/ui/u%2F2",
            ProtocolPaths.path("session-ui-answer", "id" to "s 1", "uiId" to "u/2"),
        )
        assertEquals(
            "/v1/admin/restart/r%3A1",
            ProtocolPaths.path("admin-restart-state", "id" to "r:1"),
        )
        assertEquals(
            "/v1/subagents/run-9/steer",
            ProtocolPaths.path("subagent-steer", "runId" to "run-9"),
        )
    }

    @Test
    fun `无占位符模板原样返回且不接受参数`() {
        assertEquals("/v1/health", ProtocolPaths.path("health"))
        assertEquals("/v1/models", ProtocolPaths.path("models"))
        assertEquals("/v1/workspaces", ProtocolPaths.path("workspaces"))
        // dispatch-r13 S-LIVE/A-LIVE：全局事件流（不依附会话，无占位符）
        assertEquals("/v1/events", ProtocolPaths.path("global-events"))
    }

    @Test
    fun `未知 id 抛错且消息带 id`() {
        val err = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("not-a-real-endpoint")
        }
        assertTrue(
            "错误消息应带未知 id，实际：${err.message}",
            err.message!!.contains("not-a-real-endpoint"),
        )
    }

    @Test
    fun `缺参抛错且消息带参数名`() {
        val one = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("session-detail")
        }
        assertTrue("错误消息应带 :id，实际：${one.message}", one.message!!.contains(":id"))
        assertTrue("错误消息应带端点 id，实际：${one.message}", one.message!!.contains("session-detail"))

        val two = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("session-ui-answer", "id" to "s1")
        }
        assertTrue("错误消息应带 :uiId，实际：${two.message}", two.message!!.contains(":uiId"))
    }

    @Test
    fun `多余参数抛错且消息带参数名`() {
        val err = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("health", "id" to "x")
        }
        assertTrue("错误消息应带 :id，实际：${err.message}", err.message!!.contains(":id"))
        assertTrue("错误消息应带端点 id，实际：${err.message}", err.message!!.contains("health"))

        val extra = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("session-detail", "id" to "s1", "extra" to "x")
        }
        assertTrue("错误消息应带 :extra，实际：${extra.message}", extra.message!!.contains(":extra"))
    }

    @Test
    fun `重复参数名按非法参数拒绝`() {
        val err = assertThrows(IllegalArgumentException::class.java) {
            ProtocolPaths.path("session-detail", "id" to "a", "id" to "b")
        }
        assertTrue("错误消息应带 :id，实际：${err.message}", err.message!!.contains(":id"))
    }

    @Test
    fun `ENDPOINT_PATHS 覆盖契约全部端点 id 且模板可拼装`() {
        // 契约 endpoints[].id 全量（82 条，按契约顺序；契约增删端点时生成物与这里同步更新；
        // dispatch-r13 新增 global-events；78→79；automation-boundaries-r1 新增 usage；79→80；
        // queue-reorder-r1 新增 session-queue-get / session-queue-move；80→82；
        // session-ops-panel-r1 Phase 1 新增 admin-diagnostics；82→83（drawer-toolbar-parity-r1 实测补齐）；
        // user-todo-20261222 boot-gui-hub 新增 ops-boot-list-get/put 与 workspaces-boot-inbox-get/put；
        // client-pi-config-r1 新增 pi-model-config-get / pi-model-config-gateway-put。
        // android-settings-plugins-r1 新增 plugins-search / plugins-install / plugins-remove。
        val contractIds = listOf(
            "health",
            "web-login",
            "web-session",
            "web-csrf",
            "web-logout",
            "web-sessions-list",
            "web-sessions-revoke",
            "web-otp-create",
            "web-otp-redeem",
            "pair-code",
            "pair-claim",
            "pair-request",
            "pair-status",
            "pair-pending",
            "pair-approve",
            "pair-deny",
            "devices-list",
            "devices-revoke",
            "settings-get",
            "settings-set",
            "reach",
            "update-check",
            "models",
            "extensions",
            "plugins",
            "plugins-search",
            "plugins-install",
            "plugins-remove",
            "sessions-list",
            "sessions-create",
            "workspaces",
            "workspaces-inactive",
            "ops-boot-list-get",
            "ops-boot-list-put",
            "workspaces-boot-inbox-get",
            "workspaces-boot-inbox-put",
            "pi-model-config-get",
            "pi-model-config-gateway-put",
            "usage",
            "session-inactive",
            "subagents",
            "subagent-steer",
            "handoff-capability",
            "handoff",
            "commands",
            "upload",
            "thinking-defaults",
            "files",
            "files-head",
            "files-list",
            "workspace",
            "doctor",
            "session-detail",
            "session-delete",
            "session-history",
            "session-marks",
            "session-stats",
            "session-entries",
            "session-state",
            "session-thinking-get",
            "session-events",
            "global-events",
            "session-prompt",
            "session-follow-up",
            "session-steer",
            "session-abort",
            "session-model",
            "session-thinking-set",
            "session-name",
            "session-compact",
            "session-command",
            "session-lease",
            "session-auto-compaction",
            "session-auto-retry",
            "session-steering-mode",
            "session-follow-up-mode",
            "session-ui-answer",
            "session-bridge-answer",
            "session-queue-clear",
            "session-queue-get",
            "session-queue-move",
            "session-queue-remove",
            "session-queue-update",
            "session-retry-abort",
            "session-export",
            "session-fork",
            "admin-status",
            "admin-settings",
            "admin-restart",
            "admin-restart-state",
            "admin-update",
            "admin-update-state",
            "admin-diagnostics",
        )
        val generated = ProtocolGenerated.ENDPOINT_PATHS
        assertEquals("ENDPOINT_PATHS 的契约端点 id 集合应与契约一致", contractIds.toSet(), generated.keys)
        assertEquals("ENDPOINT_PATHS 条数应等于契约端点条数", contractIds.size, generated.size)
        assertEquals("/v1/health", generated["health"])
        assertEquals("/v1/sessions/:id/history", generated["session-history"])
        assertEquals("/v1/sessions/:id/ui/:uiId", generated["session-ui-answer"])
        assertEquals("/v1/admin/update/:id", generated["admin-update-state"])
        assertEquals("/v1/sessions/:id/queue", generated["session-queue-get"])
        assertEquals("/v1/sessions/:id/queue/move", generated["session-queue-move"])

        val placeholder = Regex(":([A-Za-z][A-Za-z0-9_]*)")
        for ((id, template) in generated) {
            assertTrue("$id 的模板不是 /v1/ 开头：$template", template.startsWith("/v1/"))
            val names = placeholder.findAll(template).map { it.groupValues[1] }.toList()
            val args = names.map { it to "a b" }.toTypedArray()
            val resolved = ProtocolPaths.path(id, *args)
            assertTrue("$id 拼装后仍残留占位符：$resolved", placeholder.find(resolved) == null)
            assertEquals("$id 的静态段应保留在路径里", template.split("/").filter { !it.startsWith(":") },
                resolved.split("/").filter { it != "a+b" })
        }
    }
}

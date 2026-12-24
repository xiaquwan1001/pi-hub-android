package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * peek-mode-r1（hub v0.38.0 契约）：`GET /v1/sessions/:id` → 「能不能连 `/events`」。
 *
 * 服务端行为（非 live 不 spawn、`viewer` 只增字段、`claimed:true`）由 `pi-hub/test/peek-mode.mjs`
 * 钉住；这里只管客户端判定：坏入参稳定降级、提示文案只在「真的不实时」时出现。
 * （纯函数不收 `JSONObject`：本仓单测没开 `isReturnDefaultValues`，org.json 是真桩会抛。）
 */
class PeekTest {

    @Test
    fun `live 会话：连流、不挂提示`() {
        val peek = peekState(live = true, viewer = null)
        assertTrue(peek.live && peek.follow)
        assertFalse(peek.readOnly)
        assertEquals("", peek.note)
        assertNull(peek.viewer)
    }

    @Test
    fun `非 live + 活 viewer 指针：只读（另一处打开）`() {
        val peek = peekState(live = false, viewer = peekViewerOf(pid = 4242, alive = true, mode = "viewer"))
        assertFalse(peek.live)
        assertFalse(peek.follow)
        assertTrue(peek.readOnly)
        assertEquals(PEEK_NOTE_VIEWER, peek.note)
        assertEquals(4242L, peek.viewer?.pid)
        assertEquals("viewer", peek.viewer?.mode)
        assertTrue(peek.viewer?.alive == true)
    }

    @Test
    fun `非 live + 活指针但 mode 缺省：按 owner ⇒ attach 跟随（0_5_x 指针只有 pid）`() {
        // 桌面在写（老指针没有 mode）⇒ 必须连流（attach 零 spawn），否则看不到桌面在写的内容
        val peek = peekState(live = false, viewer = peekViewerOf(pid = 7, alive = true, mode = null))
        assertEquals("owner", peek.viewer?.mode)
        assertTrue(peek.follow)
        assertEquals(PEEK_NOTE_DESKTOP, peek.note)
    }

    @Test
    fun `非 live + 活桌面写者（mode owner）：跟随但不冒充接管`() {
        val peek = peekState(live = false, viewer = peekViewerOf(pid = 11, alive = true, mode = "owner"))
        assertTrue(peek.follow)
        assertTrue(peek.readOnly)
        assertEquals(PEEK_NOTE_DESKTOP, peek.note)
        assertTrue(!peek.note.contains("接管"))
    }

    @Test
    fun `非 live + 死指针：降级未运行，不冒充接管`() {
        val peek = peekState(live = false, viewer = peekViewerOf(pid = 9, alive = false, mode = "viewer"))
        assertFalse(peek.follow)
        assertEquals(PEEK_NOTE_IDLE, peek.note)
    }

    @Test
    fun `老服务端（没有 viewer 或 live）：不连流，提示未运行`() {
        val peek = peekState(live = false, viewer = null)
        assertFalse(peek.live)
        assertFalse(peek.follow)
        assertEquals(PEEK_NOTE_IDLE, peek.note)
        assertNull(peek.viewer)
    }

    @Test
    fun `坏入参不抛`() {
        assertEquals(PEEK_NOTE_IDLE, peekState(live = false, viewer = null).note)
        // pid 坏值 ⇒ pid=null，其余照常（解析层只透传，不校验）
        val peek = peekState(live = false, viewer = peekViewerOf(pid = null, alive = true, mode = "viewer"))
        assertNull(peek.viewer?.pid)
        assertEquals(PEEK_NOTE_VIEWER, peek.note)
        assertFalse(peek.follow)
    }

    @Test
    fun `parse session_relay 正控：desktop owner attach + connected + ops rewind`() {
        val peek = peekStateFromPlain(
            mapOf(
                "live" to false,
                "viewer" to mapOf("pid" to 4242, "alive" to true, "mode" to "owner"),
                "session" to mapOf(
                    "id" to "s1",
                    "relay" to mapOf("connected" to true, "ops" to listOf("rewind", "other")),
                ),
            ),
        )
        assertFalse(peek.live)
        assertTrue(peek.follow)
        assertTrue("旧 readOnly 语义保留", peek.readOnly)
        assertEquals(PEEK_NOTE_DESKTOP, peek.note)
        assertTrue(peek.relayConnected)
        assertEquals(listOf("rewind", "other"), peek.relayOps)
        assertTrue(peek.rewindAvailable)
    }

    @Test
    fun `parse 兼容顶层 relay 且 ops 过滤非字符串`() {
        val top = peekStateFromPlain(
            mapOf(
                "live" to false,
                "viewer" to mapOf("pid" to 1, "alive" to true, "mode" to "owner"),
                "relay" to mapOf("connected" to true, "ops" to listOf(1, null, "rewind", true, "x")),
            ),
        )
        assertTrue(top.relayConnected)
        assertEquals(listOf("rewind", "x"), top.relayOps)
        assertTrue(top.rewindAvailable)
        // session.relay 坏类型时降级（不拿坏值硬转）
        val fallback = peekStateFromPlain(
            mapOf(
                "live" to false,
                "viewer" to mapOf("pid" to 1, "alive" to true, "mode" to "owner"),
                "session" to mapOf("relay" to "rewind"),
                "relay" to mapOf("connected" to true, "ops" to listOf("rewind")),
            ),
        )
        assertTrue(fallback.rewindAvailable)
    }

    @Test
    fun `parse 缺字段与旧服务端稳定降级`() {
        val old = peekStateFromPlain(
            mapOf("live" to false, "viewer" to mapOf("pid" to 9, "alive" to true, "mode" to "owner")),
        )
        assertFalse(old.relayConnected)
        assertTrue(old.relayOps.isEmpty())
        assertFalse(old.rewindAvailable)
        assertEquals(PEEK_NOTE_DESKTOP, old.note)
        val nullDetail = peekStateFromPlain(null)
        assertFalse(nullDetail.relayConnected)
        assertTrue(nullDetail.relayOps.isEmpty())
        assertFalse(nullDetail.rewindAvailable)
        for (bad in listOf<Any?>("nope", 7, emptyList<Any?>(), mapOf("session" to "x"))) {
            val s = peekStateFromPlain(bad)
            assertFalse(s.live)
            assertFalse(s.relayConnected)
            assertTrue(s.relayOps.isEmpty())
            assertFalse(s.rewindAvailable)
        }
    }

    @Test
    fun `parse 阴控 connected 非 true 或 ops 无 rewind 或坏类型都不放行`() {
        fun ownerDetail(relay: Any?) = mapOf(
            "live" to false,
            "viewer" to mapOf("pid" to 9, "alive" to true, "mode" to "owner"),
            "session" to mapOf("relay" to relay),
        )
        val cases = listOf(
            "connected=false" to mapOf("connected" to false, "ops" to listOf("rewind")),
            "ops=[]" to mapOf("connected" to true, "ops" to emptyList<String>()),
            "ops=[other]" to mapOf("connected" to true, "ops" to listOf("other")),
            "connected 字符串 true" to mapOf("connected" to "true", "ops" to listOf("rewind")),
            "ops 字符串 rewind" to mapOf("connected" to true, "ops" to "rewind"),
            "relay 字符串" to "rewind",
            "relay 数组" to listOf("rewind"),
        )
        for ((label, relay) in cases) {
            val s = peekStateFromPlain(ownerDetail(relay))
            assertFalse("阴控 $label rewindAvailable 不应为 true", s.rewindAvailable)
        }
        assertFalse(peekStateFromPlain(ownerDetail(mapOf("connected" to "true", "ops" to listOf("rewind")))).relayConnected)
        assertFalse(peekStateFromPlain(ownerDetail("rewind")).relayConnected)
        assertFalse(peekStateFromPlain(ownerDetail(listOf("rewind"))).relayConnected)
        val nonStringOps = peekStateFromPlain(ownerDetail(mapOf("connected" to true, "ops" to listOf(1, null, true))))
        assertTrue(nonStringOps.relayConnected)
        assertTrue(nonStringOps.relayOps.isEmpty())
        assertFalse(nonStringOps.rewindAvailable)
    }

    @Test
    fun `rewindAvailable 只给桌面 owner attach（live_viewer_idle 都不放行）`() {
        val relay = mapOf("connected" to true, "ops" to listOf("rewind"))
        val live = peekStateFromPlain(
            mapOf(
                "live" to true,
                "viewer" to mapOf("pid" to 1, "alive" to true, "mode" to "owner"),
                "session" to mapOf("relay" to relay),
            ),
        )
        assertFalse("live 会话行为不变", live.rewindAvailable)

        val viewer = peekStateFromPlain(
            mapOf(
                "live" to false,
                "viewer" to mapOf("pid" to 2, "alive" to true, "mode" to "viewer"),
                "session" to mapOf("relay" to relay),
            ),
        )
        assertFalse("非 owner viewer 不放行", viewer.rewindAvailable)

        val idle = peekStateFromPlain(mapOf("live" to false, "session" to mapOf("relay" to relay)))
        assertFalse("无活指针（idle）不放行", idle.rewindAvailable)

        val dead = peekStateFromPlain(
            mapOf(
                "live" to false,
                "viewer" to mapOf("pid" to 3, "alive" to false, "mode" to "owner"),
                "session" to mapOf("relay" to relay),
            ),
        )
        assertFalse("死指针不放行", dead.rewindAvailable)
    }

    @Test
    fun `mode 只认 viewer 字面量`() {
        // 服务端只应发 owner/viewer；大小写写错、未知值一律按 owner（活跃指针但非 viewer ⇒ 仍是另一处打开）
        assertEquals("owner", peekViewerOf(pid = 1, alive = true, mode = "OWNER").mode)
        assertEquals("owner", peekViewerOf(pid = 1, alive = true, mode = "").mode)
        assertEquals("viewer", peekViewerOf(pid = 1, alive = true, mode = "viewer").mode)
    }
}

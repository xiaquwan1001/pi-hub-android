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
    fun `mode 只认 viewer 字面量`() {
        // 服务端只应发 owner/viewer；大小写写错、未知值一律按 owner（活跃指针但非 viewer ⇒ 仍是另一处打开）
        assertEquals("owner", peekViewerOf(pid = 1, alive = true, mode = "OWNER").mode)
        assertEquals("owner", peekViewerOf(pid = 1, alive = true, mode = "").mode)
        assertEquals("viewer", peekViewerOf(pid = 1, alive = true, mode = "viewer").mode)
    }
}

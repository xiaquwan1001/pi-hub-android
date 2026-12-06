package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/** r11 E1: user 气泡折叠键 = `entryId ?: 消息 key`（重新拉历史后 key 会变，entryId 不变）。 */
class UserCollapseTest {

    @Test
    fun `有 entryId 时用 entryId`() {
        val msg = ChatMessage(key = 7L, role = "user", text = "hi", entryId = "e-42")
        assertEquals("e-42", collapseKeyOf(msg))
    }

    @Test
    fun `没有 entryId 的老会话退回消息 key`() {
        assertEquals("7", collapseKeyOf(ChatMessage(key = 7L, role = "user", text = "hi")))
        assertEquals("8", collapseKeyOf(ChatMessage(
            key = 8L, role = "user", text = "hi", entryId = "  ",
        )))
    }

    @Test
    fun `同一 entryId 的两条（重新拉历史后 key 不同）折叠键一致`() {
        val before = ChatMessage(key = 3L, role = "user", text = "hi", entryId = "e-1")
        val after = ChatMessage(key = 99L, role = "user", text = "hi", entryId = "e-1")
        assertEquals(collapseKeyOf(before), collapseKeyOf(after))
    }
}

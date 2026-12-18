package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/** 「选择文本」纯函数：选区归一（选中段优先，空选区/倒序选区正确回落）。 */
class SelectableTextTest {

    @Test
    fun `选中段原样返回且支持反向拖动选区`() {
        val text = "hello world"
        assertEquals("world", selectionSlice(text, 6, 11))
        assertEquals("world", selectionSlice(text, 11, 6))
        assertEquals(" ", selectionSlice(text, 5, 6))
    }

    @Test
    fun `空选区或负值选区返回全文`() {
        val text = "abc"
        assertEquals(text, selectionSlice(text, -1, -1))
        assertEquals(text, selectionSlice(text, 2, 2))
        assertEquals(text, selectionSlice(text, 0, 0))
        assertEquals("", selectionSlice("", -1, -1))
    }

    @Test
    fun `越界选区被钳到文本范围内`() {
        val text = "abcdef"
        assertEquals("ef", selectionSlice(text, 4, 99))
        assertEquals("abc", selectionSlice(text, -99, 3))
        assertEquals(text, selectionSlice(text, -99, 99))
    }
}

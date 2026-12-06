package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * r11 F2：往上翻加载更早一页时，reverseLayout 列表里的可见条目索引会整体后移插入条数。
 * 锚点跟着后移同样的数量，滚动偏移不变，屏幕第一行内容才不变。
 */
class PagingAnchorTest {

    @Test
    fun `没插入任何条目时锚点索引不变`() {
        assertEquals(0, anchorAfterPrepend(0, 0))
        assertEquals(7, anchorAfterPrepend(7, 0))
    }

    @Test
    fun `插入 60 条后锚点后移 60`() {
        assertEquals(60, anchorAfterPrepend(0, 60))
        assertEquals(72, anchorAfterPrepend(12, 60))
    }

    @Test
    fun `插入条数按 display 条目算（不等于消息数）`() {
        assertEquals(5, anchorAfterPrepend(3, 2))
    }

    @Test
    fun `负数插入（全量重拉后变少）不会算出非法索引`() {
        assertEquals(0, anchorAfterPrepend(0, -5))
        assertEquals(3, anchorAfterPrepend(8, -5))
    }
}

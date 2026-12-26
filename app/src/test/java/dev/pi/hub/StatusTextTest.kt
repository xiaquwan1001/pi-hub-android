package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * slow-upstream-r1：顶栏状态兜底 —— `streaming` 期间不能渲染成空（用户看到的「idle」）。
 * 真机与根因见 `docs/archive/slow-upstream-r1/ROOT-CAUSE.md`。
 */
class StatusTextTest {

    @Test
    fun `显式状态优先`() {
        assertEquals("正在连接…", topBarStatusText("正在连接…", streaming = true))
        assertEquals("思考中…", topBarStatusText("思考中…", streaming = true))
        assertEquals("正在回答…", topBarStatusText("正在回答…", streaming = true))
    }

    @Test
    fun `streaming 但状态为空 或 空白 时兜底思考中`() {
        assertEquals("思考中…", topBarStatusText(null, streaming = true))
        assertEquals("思考中…", topBarStatusText("", streaming = true))
        assertEquals("思考中…", topBarStatusText("   ", streaming = true))
    }

    @Test
    fun `不 streaming 时不兜底（空闲顶栏只有标题）`() {
        assertNull(topBarStatusText(null, streaming = false))
        assertNull(topBarStatusText("", streaming = false))
    }

    @Test
    fun `不 streaming 但仍有显式状态（如正在导出）照常显示`() {
        assertEquals("正在下载导出…", topBarStatusText("正在下载导出…", streaming = false))
    }
}

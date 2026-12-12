package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ui-r17 T4：排队中消息的展示纯函数（面板列表 / 徽标 / 空态 / 本地撤回）。
 *
 * 服务端单项操作（clear → 改一项 → 重投）由 `pi-hub/test/queue-ops.mjs` 钉住；
 * 这里只管客户端「怎么把两条队列摊成面板」以及按钮可用态。
 */
class QueueOpsTest {

    @Test
    fun `插队在前排队在后，下标按各自队列计`() {
        val items = queuedMessages(listOf("A", "B"), listOf("C"))
        assertEquals(
            listOf(
                QueuedMessage(QUEUE_KIND_STEERING, 0, "A"),
                QueuedMessage(QUEUE_KIND_STEERING, 1, "B"),
                QueuedMessage(QUEUE_KIND_FOLLOW_UP, 0, "C"),
            ),
            items,
        )
        // 撤回/编辑要带**该队列内**的下标（服务端按 kind+index 定位），不能是合并后的序号
        assertEquals(listOf("steering:0", "steering:1", "followUp:0"), items.map { it.key })
    }

    @Test
    fun `空队列摊平为空列表且动作不可用`() {
        assertTrue(queuedMessages(emptyList(), emptyList()).isEmpty())
        assertFalse(queueActionsEnabled(0))
        assertTrue(queueActionsEnabled(1))
        assertNull("0 条不该占输入栏位置", queueBadgeText(0))
    }

    @Test
    fun `面板标题与徽标带计数`() {
        assertEquals("排队", queuePanelLabel(0))
        assertEquals("排队 2", queuePanelLabel(2))
        assertEquals("排队 1", queueBadgeText(1))
    }

    @Test
    fun `空态文案`() {
        assertEquals("排队中无消息", queueEmptyHint())
    }

    @Test
    fun `本地撤回不越界且不动原表`() {
        val before = listOf("A", "B", "C")
        assertEquals(listOf("A", "C"), queueWithout(before, 1))
        assertEquals(before, queueWithout(before, 9))
        assertEquals(before, queueWithout(before, -1))
        assertEquals("原表不变（服务端返回前只是即时反馈）", listOf("A", "B", "C"), before)
    }
}

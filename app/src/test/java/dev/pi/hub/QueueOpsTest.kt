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

    @Test
    fun `尾注剥离：只剥尾部连续的附件行并还原路径`() {
        val stripped = stripQueuedAttachments("看这个\n\n[附件] /tmp/a.pdf\n[附件] /tmp/b.png")
        assertEquals("看这个", stripped.text)
        assertEquals(listOf("/tmp/a.pdf", "/tmp/b.png"), stripped.paths)
    }

    @Test
    fun `只剥尾部：正文中间的附件同样文案不动`() {
        val stripped = stripQueuedAttachments("看 [附件] /tmp/a\n中间\n[附件] /tmp/x")
        assertEquals("看 [附件] /tmp/a\n中间", stripped.text)
        assertEquals(listOf("/tmp/x"), stripped.paths)
        assertEquals("没有尾注", stripQueuedAttachments("没有尾注").text)
    }

    @Test
    fun `队列展示文本隐藏附件尾注（列表不再画机器文案）`() {
        assertEquals("看这个", queueDisplayText("看这个\n\n[附件] /tmp/a.pdf"))
        assertEquals("纯正文", queueDisplayText("纯正文"))
    }

    @Test
    fun `dequeuePlan：steering 在前 followUp 在后、空行分隔、排在当前草稿之前`() {
        val plan = dequeuePlan(
            steering = listOf("A\n\n[附件] /p/a"),
            followUp = listOf("B"),
            currentText = "草稿",
        )
        assertEquals(2, plan.count)
        assertEquals("A\n\nB\n\n草稿", plan.text)
        assertEquals(listOf("A", "B"), plan.rows.map { it.text })
    }

    @Test
    fun `dequeuePlan：当前草稿空白不产生尾随空行，0 条时原样返回草稿`() {
        val plan = dequeuePlan(listOf("A"), listOf("B"), "   ")
        assertEquals("A\n\nB", plan.text)
        val empty = dequeuePlan(emptyList(), emptyList(), "保留")
        assertEquals(0, empty.count)
        assertEquals("保留", empty.text)
        assertTrue(empty.rows.isEmpty())
    }

    @Test
    fun `dequeuePlan：每条先剥掉附件尾注（附件项正文为空也不抛）`() {
        val plan = dequeuePlan(emptyList(), listOf("[附件] /tmp/only.png"), "草稿")
        assertEquals(1, plan.count)
        assertEquals("草稿", plan.text)
        assertEquals(listOf(""), plan.rows.map { it.text })
    }
}

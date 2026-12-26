package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r12 U-3：模型还没吐第一个 token 时，界面不能是一片空白。
 *
 * 现场：用户 2026-12-11 16:32 截图 —— 顶栏「思考中…」，消息区只有自己那句，下面是空的；
 * 过一阵才「突然」冒出工具卡。链路口径见 `docs/archive/r12-inputbar-steer/R-FIRSTTURN-STREAM.md`
 * （live 模式逐字流存在，但首 token 前本来就没有内容；attach 模式整条消息一次到齐）。
 * 这里钉住「尾条是 user 且仍在跑 ⇒ 补一个正在写的占位」。
 */
class PendingAssistantTest {

    private val user = ChatMessage(key = 2L, role = "user", text = "跑个长任务")
    private val assistant = ChatMessage(key = 3L, role = "assistant", text = "好", streaming = true)

    @Test
    fun `尾条是 user 且在跑时补占位`() {
        val items = buildDisplayItems(listOf(user), streaming = true)
        val tail = items.last()
        assertTrue("尾条应为 Single，实际 $tail", tail is DisplayItem.Single)
        val msg = (tail as DisplayItem.Single).msg
        assertEquals("assistant", msg.role)
        assertTrue(msg.streaming)
        assertEquals(PENDING_ASSISTANT_KEY, msg.key)
    }

    @Test
    fun `跑完了就不补占位`() {
        val items = buildDisplayItems(listOf(user), streaming = false)
        assertEquals(1, items.size)
        assertEquals(2L, (items[0] as DisplayItem.Single).msg.key)
    }

    @Test
    fun `已经有 assistant 在写时不重复补`() {
        val items = buildDisplayItems(listOf(user, assistant), streaming = true)
        assertEquals(2, items.size)
        assertNull(items.filterIsInstance<DisplayItem.Single>().firstOrNull { it.msg.key == PENDING_ASSISTANT_KEY })
        assertEquals(assistant.key, (items.last() as DisplayItem.Single).msg.key)
    }

    @Test
    fun `占位 key 不与过程组 key 撞`() {
        // 过程组 key = -((turnKey shl 10) or ordinal)：用一个典型大轮 key 直接对撞一遍
        val groupKey = processGroupKey(1_000_000L, 3)
        assertTrue(groupKey != PENDING_ASSISTANT_KEY)
        assertTrue(groupKey > PENDING_ASSISTANT_KEY)
    }
}

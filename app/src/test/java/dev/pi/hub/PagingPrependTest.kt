package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更早一页落地后的重新落位（chat-scroll-r2 B2）。真机取证与前后对比见
 * `.pi/plans/chat-scroll-r2/DEVICE-VERIFY.md` 的 B2 小节。
 *
 * 三条口径各一组用例：
 * ① 锚点存**消息 key** ⇒ 「新页尾部并进过程组、组 key 变了」也能回到同一条（H1）；
 * ② 一次 prepend 413 条时锚点下标跟着后移 413（不能靠 guess 下标）;
 * ③ 纠偏判据**不看 `following`**（H2）：位置没动就纠、用户滑走就不拽回。
 */
class PagingPrependTest {

    private var key = 0L

    private fun msg(
        role: String,
        text: String = "",
        toolName: String? = null,
        streaming: Boolean = false,
    ) = ChatMessage(
        key = ++key,
        role = role,
        text = text,
        toolName = toolName,
        streaming = streaming,
    )

    @Test
    fun `组 key 变了也要按消息 key 找回同一条（H1）`() {
        // 页边界把一轮拆成两半（真机就是这样：**当前页**以工具行开头，**更早页**尾部带同一轮的工具行）。
        val u12 = msg("user", "本轮问题")            // key 1（构造顺序见下：工具先建，故不是 1）
        val t10 = msg("tool", toolName = "bash")
        val t11 = msg("tool", toolName = "bash")
        val before = buildDisplayItems(listOf(t10, t11, u12), streaming = false)
        // 当前页：过程组以 t10 开头（组 key = -t10.key）
        val groupBefore = before.first()
        val messageKey = anchorKeyOf(groupBefore)
        assertEquals(t10.key, messageKey)

        // 更早一页落地：同一轮在更旧的一端多出工具行 ⇒ 组内首条变了 ⇒ 展示 key 变了
        val uOld = msg("user", "更早的一轮")
        val older = (1..6).map { msg("tool", toolName = "bash") }
        val after = buildDisplayItems(listOf(uOld) + older + listOf(t10, t11, u12), streaming = false)
        assertNotEquals(
            "组的展示 key 必须已经变了（否则这条用例不成立）",
            groupBefore.key,
            after[1].key,
        )
        assertEquals("旧口径按展示 key 查不到（这就是 H1）", -1, after.indexOfFirst { it.key == groupBefore.key })
        // 旧回退（按下标推）：before.lastIndex=1 + 新增展示项 1 = 2 → 落到 u12 那条（整轮漂移）
        assertEquals(2, anchorAfterPrepend(before.lastIndex, after.size - before.size))
        // 新口径按消息 key：命中同一个组，屏幕第一行内容不变
        assertEquals(1, resolvePrependAnchorIndex(after, messageKey))
    }

    @Test
    fun `一次 prepend 413 条：锚点按消息 key 落到新页之后`() {
        val head = (1..8).map { msg("user", "第 ${it} 轮") }
        val anchorMsg = msg("assistant", "我正在读的这条")
        val before = buildDisplayItems(head + anchorMsg, streaming = false)
        val anchorKey = anchorKeyOf(before.last())
        assertEquals(9, before.size)

        // 更早一页：413 条更旧的消息整块插到前面（真机 DEVICE-VERIFY 的 prepend 量级）
        val older = (1..413).map { msg("user", "更早第 ${it} 轮") }
        val after = buildDisplayItems(older + head + anchorMsg, streaming = false)
        assertEquals(before.size + 413, after.size)

        val resolved = resolvePrependAnchorIndex(after, anchorKey)
        assertEquals(before.lastIndex + 413, resolved)
        assertEquals(resolved, anchorAfterPrepend(before.lastIndex, after.size - before.size))
    }

    @Test
    fun `位置没动就纠偏——following=false 也要纠（H2）`() {
        // 真机读数：请求帧 i=23/off=3038，落地帧 i=23/off=2932（尾部占位行换高挤了 106px）。
        assertTrue(shouldRepositionAfterPrepend(resolvedIndex = 23, currentIndex = 23, currentOffsetPx = 2932, anchorOffsetPx = 3038))
        // 偏移一模一样（没被挤）也照样走一次：纠偏是幂等的，不该因为「看起来没动」就跳过。
        assertTrue(shouldRepositionAfterPrepend(resolvedIndex = 23, currentIndex = 23, currentOffsetPx = 3038, anchorOffsetPx = 3038))
    }

    @Test
    fun `被挤到邻位也纠一次`() {
        // 真机 logcat：请求帧 i=2/off=85，落地前被挤成 i=1/off=166（同一段内容换了首项）。
        assertTrue(shouldRepositionAfterPrepend(resolvedIndex = 2, currentIndex = 1, currentOffsetPx = 166, anchorOffsetPx = 85))
        assertTrue(shouldRepositionAfterPrepend(resolvedIndex = 2, currentIndex = 3, currentOffsetPx = 12, anchorOffsetPx = 85))
    }

    @Test
    fun `用户已经自己滑走就不拽回`() {
        assertFalse(shouldRepositionAfterPrepend(resolvedIndex = 23, currentIndex = 30, currentOffsetPx = 100, anchorOffsetPx = 3038))
        assertFalse(shouldRepositionAfterPrepend(resolvedIndex = 23, currentIndex = 16, currentOffsetPx = 0, anchorOffsetPx = 3038))
    }

    @Test
    fun `锚点找不到就认当前落点`() {
        assertFalse(shouldRepositionAfterPrepend(resolvedIndex = -1, currentIndex = 23, currentOffsetPx = 2932, anchorOffsetPx = 3038))
    }

    @Test
    fun `非数字锚点（加载更早占位行）按展示 key 找`() {
        val user = msg("user", "第一轮")
        val items = buildDisplayItems(listOf(user), streaming = false)
        assertEquals(0, resolvePrependAnchorIndex(items, user.key))
        assertEquals(-1, resolvePrependAnchorIndex(items, "more-history"))
    }
}

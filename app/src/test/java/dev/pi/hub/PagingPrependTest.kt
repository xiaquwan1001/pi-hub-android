package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更早一页落地后的重新落位（chat-scroll-r2 B2）。真机取证与前后对比见
 * `docs/archive/chat-scroll-r2/DEVICE-VERIFY.md` 的 B2 小节。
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
        entryId = "e$key",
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

    // ---------- r5：进度条跳到未加载刻度 ⇒ history?around 一页并进来（PLAN §0.1） ----------

    @Test
    fun `around 页与已加载区不相交且在更旧一侧 ⇒ 整段前置、已有 key 一个不变`() {
        val u1 = msg("user", "现在这轮的提问")
        val a1 = msg("assistant", "现在的回答")
        val existing = listOf(u1, a1)
        val older = listOf(msg("user", "很久以前"), msg("assistant", "很久以前的回答"))
        var next = 1_000L
        val plan = planAroundMerge(existing, older, placeOlder = true, nextKey = { next++ })
        assertEquals(2, plan.added)
        assertTrue(plan.extendsOlder)
        assertTrue("中间缺着没加载的消息要如实标出", plan.gap)
        // 新条目拿到 nextKey 现场分配的 key（1_000 / 1_001），已加载条目原样
        assertEquals(listOf(1_000L, 1_001L, u1.key, a1.key), plan.messages.map { it.key })
        // 已加载条目的 key 必须原样保留（否则 LazyColumn 重建那一行 = 焦点跳变）
        assertEquals(listOf(u1.key, a1.key), plan.messages.takeLast(2).map { it.key })
    }

    @Test
    fun `around 页与已加载区有交集 ⇒ 新条目按页内顺序插进中间，不重复`() {
        val u1 = msg("user", "问")
        val a1 = msg("assistant", "答")
        val u2 = msg("user", "再问")
        val a2 = msg("assistant", "再答")
        val existing = listOf(u1, a1, u2, a2)
        // 服务端以某条为中心返回的一页：首尾各带一条已加载区没有的消息（真机就是这样）
        val gapUser = msg("user", "更早的提问")
        val gapMid = msg("assistant", "中间这条没加载过")
        val page = listOf(gapUser, u1, a1, gapMid, u2, a2)
        var next = 2_000L
        val plan = planAroundMerge(existing, page, placeOlder = true, nextKey = { next++ })
        assertEquals(2, plan.added)
        assertTrue(!plan.gap)
        assertEquals(
            listOf(2_000L, u1.key, a1.key, 2_001L, u2.key, a2.key),
            plan.messages.map { it.key },
        )
        // 已有条目一个不重建（key 原样），新条目拿到新 key
        assertEquals(setOf(u1.key, a1.key, u2.key, a2.key), plan.messages.map { it.key }.filter { it < 2_000L }.toSet())
        assertEquals(2_000L, plan.messages[0].key)
    }

    @Test
    fun `around 页整页都是重复内容 ⇒ added=0，列表不动`() {
        val u1 = msg("user", "问")
        val a1 = msg("assistant", "答")
        val existing = listOf(u1, a1)
        val plan = planAroundMerge(existing, listOf(u1, a1), placeOlder = false, nextKey = { 9_999L })
        assertEquals(0, plan.added)
        assertEquals(listOf(u1.key, a1.key), plan.messages.map { it.key })
    }

    @Test
    fun `mergeRawAround 按 entryId 去重：重复的一次都不加，新的整段前置或后置`() {
        val existing = listOf("e3", "e4")
        // 单测里 org.json 是桩（JVM 不可用），所以显式给 idOf：线上默认值就是 `::rawEntryId`。
        val id = { raw: String -> raw }
        assertEquals(listOf("e1", "e2", "e3", "e4"),
            mergeRawAround(existing, listOf("e1", "e2"), placeOlder = true, idOf = id))
        assertEquals(existing, mergeRawAround(existing, listOf("e3", "e4"), placeOlder = true, idOf = id))
        assertEquals(listOf("e3", "e4", "e5"),
            mergeRawAround(existing, listOf("e5"), placeOlder = false, idOf = id))
    }

    // ---------- P3：「加载更早一页」按 entryId 去重（applyOlderPage 以前是 older + messages 直接拼） ----------

    /** 带着指定 entryId 的未落地页消息（key 由纯函数分配，入参一律 0）。 */
    private fun pageMsg(entryId: String?, role: String = "user", text: String = "") =
        ChatMessage(key = 0L, role = role, text = text, entryId = entryId)

    @Test
    fun `planOlderPage 页与已加载区完全重叠 ⇒ added=0，列表与 key 一字节不变`() {
        // 「两条 history 请求同时在飞」：全量那份先落地，随后在飞的更早一页回来 —— 页把已加载区
        // 整个盖了一遍（服务端 before 是排他的，不该重叠；但缺了游标就重叠了）。
        val existing = listOf(
            pageMsg("e1", "user", "问 1").copy(key = 1L),
            pageMsg("e2", "assistant", "答 1").copy(key = 2L),
        )
        val page = listOf(pageMsg("e1", "user", "问 1"), pageMsg("e2", "assistant", "答 1"))
        val plan = planOlderPage(existing, page, floor = 4_000L)
        assertEquals("重复的 entryId 一条都不插", 0, plan.added)
        assertEquals(existing, plan.messages)
        assertEquals("没新增条目就不消耗 key 空间", 4_000L, plan.floor)
    }

    @Test
    fun `planOlderPage 部分重叠 ⇒ 只插缺的，顺序保持且已有 key 不变`() {
        val existing = listOf(
            pageMsg("e3", "user", "问 2").copy(key = 1L),
            pageMsg("e4", "assistant", "答 2").copy(key = 2L),
        )
        // 页尾的 e3 与已加载区首条重叠（也就是把 before 当包含时会出现的那一帧）
        val page = listOf(
            pageMsg("e1", "user", "问 1"),
            pageMsg("e2", "assistant", "答 1"),
            pageMsg("e3", "user", "问 2"),
        )
        val plan = planOlderPage(existing, page, floor = 4_000L)
        assertEquals(2, plan.added)
        assertEquals("e1,e2 插在前面，e3 不重复插", listOf("e1", "e2", "e3", "e4"), plan.messages.map { it.entryId })
        // 新条目拿到 floor 之下的 key（正数命名空间里），已有条目的 key 原样
        assertEquals(listOf(3_998L, 3_999L, 1L, 2L), plan.messages.map { it.key })
        assertEquals(3_998L, plan.floor)
    }

    @Test
    fun `planOlderPage 页内重复 entryId 也只插一条`() {
        val existing = listOf(pageMsg("e5", "user", "现在").copy(key = 1L))
        val page = listOf(
            pageMsg("e1", "user", "更早 1"),
            pageMsg("e1", "user", "更早 1 重复帧"),
            pageMsg("e2", "assistant", "更早 2"),
        )
        val plan = planOlderPage(existing, page, floor = 4_000L)
        assertEquals(2, plan.added)
        assertEquals(listOf("e1", "e2", "e5"), plan.messages.map { it.entryId })
    }

    @Test
    fun `planOlderPage 没 entryId 的老会话条目保留（宁多一条也不丢历史）`() {
        val existing = listOf(pageMsg("e2", "user", "现在").copy(key = 1L))
        val page = listOf(pageMsg(null, "user", "更早（无 id）"))
        val plan = planOlderPage(existing, page, floor = 4_000L)
        assertEquals(1, plan.added)
        assertEquals(listOf("更早（无 id）", "现在"), plan.messages.map { it.text })
        assertEquals(3_999L, plan.floor)
    }

    @Test
    fun `planOlderPage 空页不动列表`() {
        val existing = listOf(pageMsg("e1").copy(key = 1L))
        val plan = planOlderPage(existing, emptyList(), floor = 4_000L)
        assertEquals(0, plan.added)
        assertEquals(existing, plan.messages)
        assertEquals(4_000L, plan.floor)
    }

    @Test
    fun `planPrependLanding 汇总落点：还在锚点附近才纠一次，滑走了就不拽回`() {
        val head = (1..3).map { msg("user", "第 $it 轮") }
        val anchorMsg = msg("assistant", "正在读的这条")
        val before = buildDisplayItems(head + anchorMsg, streaming = false)
        val anchor = PagingAnchor(
            anchorKey = anchorKeyOf(before.last()),
            index = before.lastIndex,
            offsetPx = 120,
            size = before.size,
            sessionId = "s1",
            pagesLoaded = 1,
        )
        val older = (1..4).map { msg("user", "更早第 $it 轮") }
        val after = buildDisplayItems(older + head + anchorMsg, streaming = false)

        // 位置没动（下标跟着新页后移 4 格）：按消息 key 找回同一条、目标下标也随之 + 4、偏移沿用锚点
        val kept = planPrependLanding(after, anchor, firstVisibleItemIndex = 7, firstVisibleItemScrollOffset = 150)
        assertEquals(before.lastIndex + 4, kept.resolved)
        assertEquals(kept.resolved, kept.target)
        assertTrue(kept.reposition)
        assertEquals(120, kept.offsetPx)

        // 用户已经自己滑走（下标差 > 1）：不纠，但把四个读数照样给出（PAGE_LAND 要它们）
        val slid = planPrependLanding(after, anchor, firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0)
        assertFalse(slid.reposition)
        assertEquals(kept.target, slid.target)
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * chat-scroll-r1 S1–S4：右侧进度条的几何/映射纯函数（不依赖 Android 运行时）。
 * 口径见 `.pi/plans/chat-scroll-r1/PLAN.md` §1.2：reverseLayout，位置一律从底部量。
 */
class ChatScrollBarTest {

    private var key = 0L
    private fun msg(role: String, text: String = "") = ChatMessage(key = ++key, role = role, text = text)

    @Test
    fun `segmentStarts 只认 user 消息的段首，升序=从新到旧`() {
        val msgs = listOf(msg("user", "第一问"), msg("assistant", "答案一"), msg("user", "第二问"), msg("assistant", "答案二"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        assertEquals(listOf(1, 3), segmentStarts(reversed))
    }

    @Test
    fun `过程组不是段首（组 key 为负数）`() {
        val msgs = listOf(msg("user", "查一下"), msg("tool"), msg("assistant", "汇报"))
        val items = buildDisplayItems(msgs, streaming = false)
        val reversed = items.asReversed()
        assertEquals(1, items.count { it is DisplayItem.Process })
        assertEquals(listOf(2), segmentStarts(reversed))
    }

    @Test
    fun `layoutScrollSegments 用累计高度给出段首距底部的位置`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "答"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val heights = reversed.associate { it.key to 100f }
        val layout = layoutScrollSegments(reversed, heights)
        assertEquals(200f, layout.contentPx)
        assertEquals(listOf(100f, 100f), layout.rowHeights.map { it })
        assertEquals(listOf(200f), layout.segments.map { it.startPxFromBottom })
        assertEquals(1, layout.segments.single().index)
    }

    @Test
    fun `未测得的条目用已测得项的中位数估`() {
        val msgs = listOf(msg("user", "一"), msg("assistant", "二"), msg("user", "三"), msg("assistant", "四"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val first = reversed[0].key
        val second = reversed[1].key
        val heights = mapOf(first to 100f, second to 300f)
        val layout = layoutScrollSegments(reversed, heights)
        assertEquals(listOf(100f, 300f, 300f, 300f), layout.rowHeights)
        assertEquals(1000f, layout.contentPx)
        // 段首（user 轮首）在逆序下标 1 与 3：Σ_{j<=1}=400，Σ_{j<=3}=1000。
        assertEquals(listOf(400f, 1000f), layout.segments.map { it.startPxFromBottom })
    }

    @Test
    fun `没有任何测得项时用 200px 估值`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "答"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val layout = layoutScrollSegments(reversed, emptyMap())
        assertEquals(listOf(200f, 200f), layout.rowHeights)
        assertEquals(400f, layout.contentPx)
    }

    @Test
    fun `nearestSegmentIndex 吸附最近的段首`() {
        val segments = listOf(
            ScrollSegment(index = 1, startPxFromBottom = 100f, preview = "新"),
            ScrollSegment(index = 3, startPxFromBottom = 200f, preview = "中"),
            ScrollSegment(index = 7, startPxFromBottom = 400f, preview = "旧"),
        )
        assertEquals(1, nearestSegmentIndex(segments, 90f))
        assertEquals(3, nearestSegmentIndex(segments, 210f))
        assertEquals(3, nearestSegmentIndex(segments, 260f))
        assertEquals(7, nearestSegmentIndex(segments, 5_000f))
        assertEquals(-1, nearestSegmentIndex(emptyList(), 123f))
    }

    @Test
    fun `手指 y 映射到距底部的目标位置（0=最旧，轨道底部=最新）`() {
        assertEquals(800f, targetFromBottomPx(fingerY = 0f, railHeightPx = 100f, contentPx = 1000f, viewportPx = 200f))
        assertEquals(-200f, targetFromBottomPx(fingerY = 100f, railHeightPx = 100f, contentPx = 1000f, viewportPx = 200f))
        // 越界钳位：轨道外的手指按端点算。
        assertEquals(800f, targetFromBottomPx(-40f, 100f, 1000f, 200f))
        assertEquals(0f, targetFromBottomPx(fingerY = 50f, railHeightPx = 0f, contentPx = 1000f, viewportPx = 200f))
    }

    @Test
    fun `segmentIndexForFinger 拖到顶吸最旧段首、拖到底吸最新段首`() {
        val msgs = listOf(msg("user", "第一问"), msg("assistant", "答一"), msg("user", "第二问"), msg("assistant", "答二"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val layout = layoutScrollSegments(reversed, reversed.associate { it.key to 100f })
        // content 400，viewport 50：轨道顶部 → target = 350，吸 Σ<=3=400 那段（最旧）；底部 → -50，吸 200 那段（最新）。
        assertEquals(3, segmentIndexForFinger(layout, fingerY = 0f, railHeightPx = 100f, viewportPx = 50f))
        assertEquals(1, segmentIndexForFinger(layout, fingerY = 100f, railHeightPx = 100f, viewportPx = 50f))
    }

    @Test
    fun `visibleWindow 贴底时块顶在底部、块高受 0_06 下限钳位`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "答"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val layout = layoutScrollSegments(reversed, reversed.associate { it.key to 500f })
        val bottom = visibleWindow(layout, firstVisibleIndex = 0, firstVisibleOffsetPx = 0, viewportPx = 200f)
        assertEquals(0.8f, bottom.topRatio, 0.0001f)
        assertEquals(0.2f, bottom.heightRatio, 0.0001f)
        val tiny = visibleWindow(layout, firstVisibleIndex = 0, firstVisibleOffsetPx = 0, viewportPx = 20f)
        assertEquals(0.06f, tiny.heightRatio, 0.0001f)
        // 用户上翻到第 1 项：块顶整体上移一个项高（500/1000）。
        val scrolled = visibleWindow(layout, firstVisibleIndex = 1, firstVisibleOffsetPx = 0, viewportPx = 200f)
        assertEquals(0.3f, scrolled.topRatio, 0.0001f)
    }

    @Test
    fun `tickRatio 段首画在该项上边缘`() {
        assertEquals(0.8f, tickRatio(ScrollSegment(1, 200f, "问"), contentPx = 1000f), 0.0001f)
        assertEquals(0f, tickRatio(ScrollSegment(1, 200f, "问"), contentPx = 0f), 0.0001f)
    }

    @Test
    fun `previewOf 取正文首行、40 字截断、无正文给附件`() {
        val long = msg("user", "一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十")
        assertEquals(41, previewOf(DisplayItem.Single(long)).length)
        assertTrue(previewOf(DisplayItem.Single(long)).endsWith("…"))
        assertEquals("（附件）", previewOf(DisplayItem.Single(msg("user", ""))))
        val multi = msg("user", "\n  第二行是正文  \n第三行")
        assertEquals("第二行是正文", previewOf(DisplayItem.Single(multi)))
    }

    // seek 补偿距离（S2 真机修复的纯函数部分）：短消息为负、超长消息为正、等高为 0。
    @Test
    fun `seekDeltaPx 短消息为负（往新的方向回退视口高-气泡高）`() {
        assertEquals(200f - 1900f, seekDeltaPx(200f, 1900f), 0.001f)
    }

    @Test
    fun `seekDeltaPx 超长消息为正（再往旧的方向推）`() {
        assertEquals(3000f - 1900f, seekDeltaPx(3000f, 1900f), 0.001f)
    }

    @Test
    fun `seekDeltaPx 与视口等高为 0`() {
        assertEquals(0f, seekDeltaPx(1900f, 1900f), 0.001f)
    }
}

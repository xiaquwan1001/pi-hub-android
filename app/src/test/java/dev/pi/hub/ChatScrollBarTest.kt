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
    fun `layoutScrollSegments 用累计高度给出刻度距底部的位置（user 与回答各一个）`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "答"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val heights = reversed.associate { it.key to 100f }
        val layout = layoutScrollSegments(reversed, heights)
        assertEquals(200f, layout.contentPx)
        assertEquals(listOf(100f, 100f), layout.rowHeights.map { it })
        // 逆序：0 = 回答（距底 100）、1 = 轮首 user（距底 200）——r4 lane T 起一轮两个刻度。
        assertEquals(listOf(100f, 200f), layout.segments.map { it.startPxFromBottom })
        assertEquals(listOf(0, 1), layout.segments.map { it.index })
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
        // 逆序：0 = 回答二、1 = 轮首 user（第二问）、2 = 回答一、3 = 轮首 user（第一问）
        // ⇒ 两类刻度共四个：Σ_{j<=0..3} = 100 / 400 / 700 / 1000。
        assertEquals(listOf(100f, 400f, 700f, 1_000f), layout.segments.map { it.startPxFromBottom })
        assertEquals(listOf(TickKind.AI, TickKind.USER, TickKind.AI, TickKind.USER), layout.segments.map { it.kind })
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
    fun `nearestSegmentIndex 只给预览挑最近的轮首（不参与落点）`() {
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

    // ---------- r4 lane T：user 发言 / ai 回答 两种刻度（PLAN r4-web-update §6.1） ----------

    private fun marksOf(msgs: List<ChatMessage>): List<TickMark> =
        tickMarks(buildDisplayItems(msgs, streaming = false).asReversed())

    @Test
    fun `tickMarks 每轮出两个刻度：user 轮首 与 ai 回答（同一轮都有）`() {
        val msgs = listOf(msg("user", "第一问"), msg("assistant", "回答一"), msg("user", "第二问"), msg("assistant", "回答二"))
        // 逆序：0=回答二 1=第二问 2=回答一 3=第一问（升序 = 从新到旧，别搞反）
        val marks = marksOf(msgs)
        assertEquals(listOf(TickKind.AI, TickKind.USER, TickKind.AI, TickKind.USER), marks.map { it.kind })
        assertEquals(listOf(0, 1, 2, 3), marks.map { it.index })
        // 预览用各自的正文：ai 拿回答正文，不是提问。
        assertEquals("回答二", marks[0].preview)
        assertEquals("第二问", marks[1].preview)
        assertEquals("回答一", marks[2].preview)
        assertEquals("第一问", marks[3].preview)
    }

    @Test
    fun `tickMarks 同轮多条回答只标最后一条`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "初稿"), msg("assistant", "终稿"))
        // 逆序：0=终稿 1=初稿 2=问 ⇒ 只标 0 那条回答。
        val marks = marksOf(msgs)
        assertEquals(listOf(TickKind.AI, TickKind.USER), marks.map { it.kind })
        assertEquals(listOf(0, 2), marks.map { it.index })
        assertEquals("终稿", marks[0].preview)
    }

    @Test
    fun `tickMarks 流式中的回答不标（刻度不跟着文本长）`() {
        val streamingReply = ChatMessage(key = 4L, role = "assistant", text = "还在写", streaming = true)
        val msgs = listOf(msg("user", "第一问"), msg("assistant", "老回答"), msg("user", "第二问"), streamingReply)
        // 逆序：0=流式那条 1=第二问 2=老回答 3=第一问
        val marks = marksOf(msgs)
        assertTrue(marks.none { it.index == 0 })
        assertEquals(listOf(1, 2, 3), marks.map { it.index })
        assertEquals(listOf(TickKind.USER, TickKind.AI, TickKind.USER), marks.map { it.kind })
    }

    @Test
    fun `tickMarks 空白回答不标，只有附件式空正文也不出 ai 刻度`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", ""), msg("user", "再问"), msg("tool", "输出"))
        val marks = marksOf(msgs)
        assertTrue(marks.none { it.kind == TickKind.AI })
        assertEquals(listOf(TickKind.USER, TickKind.USER), marks.map { it.kind })
    }

    @Test
    fun `layoutScrollSegments 的刻度带 kind，回答刻度位置同样算得出`() {
        val msgs = listOf(msg("user", "问"), msg("assistant", "回答"))
        val reversed = buildDisplayItems(msgs, streaming = false).asReversed()
        val layout = layoutScrollSegments(reversed, reversed.associate { it.key to 100f })
        // 逆序：0=回答（距底 100）1=问（距底 200）
        assertEquals(listOf(100f, 200f), layout.segments.map { it.startPxFromBottom })
        assertEquals(listOf(TickKind.AI, TickKind.USER), layout.segments.map { it.kind })
        assertEquals("回答", layout.segments.first().preview)
    }

    @Test
    fun `tickRatio 对 ai 回答刻度同样可用`() {
        val ai = ScrollSegment(index = 0, startPxFromBottom = 300f, preview = "回答", kind = TickKind.AI)
        assertEquals(0.7f, tickRatio(ai, contentPx = 1_000f), 0.0001f)
        assertEquals(0f, tickRatio(ai, contentPx = 0f), 0.0001f)
    }

    // ---------- chat-scroll-r2：去吸附，手指位移线性映射到内容位移 ----------

    private fun linearLayout(segments: List<ScrollSegment> = emptyList()): ScrollLayout {
        val rows = List(10) { 300f }
        return ScrollLayout(segments, rows, rows.sum())
    }

    @Test
    fun `dragScrollOffset 线性映射：fingerY 等差 ⇒ 目标偏移等差（误差小于 1px）`() {
        val layout = linearLayout() // content = 3000
        val rail = 1_000f
        val viewport = 600f
        val maxScroll = 2_400f // content - viewport
        // p = y/rail，o = (1-p)*maxScroll ⇒ 每 100px 手指 = 240px 内容偏移。
        val o20 = dragScrollOffset(layout, 200f, rail, viewport)
        val o30 = dragScrollOffset(layout, 300f, rail, viewport)
        val o40 = dragScrollOffset(layout, 400f, rail, viewport)
        assertEquals(0.8f * maxScroll, o20, 0.01f)
        assertEquals(240f, o20 - o30, 1f)
        assertEquals(240f, o30 - o40, 1f)
        listOf(150f, 350f, 550f, 750f).forEachIndexed { i, y ->
            assertEquals((1f - y / rail) * maxScroll, dragScrollOffset(layout, y, rail, viewport), 0.01f)
            if (i > 0) {
                val prevY = listOf(150f, 350f, 550f, 750f)[i - 1]
                val step = (y - prevY) / rail * maxScroll
                assertEquals(
                    step,
                    dragScrollOffset(layout, prevY, rail, viewport) - dragScrollOffset(layout, y, rail, viewport),
                    0.01f,
                )
            }
        }
    }

    @Test
    fun `dragScrollOffset 无死区：轨道末段（视口占比）也按比例，只在端点钳位`() {
        // r1 公式的死区样本：content 2721 / viewport 655 ⇒ 底部 655/2721 = 24% 轨道拖了不动。
        val layout = ScrollLayout(emptyList(), List(3) { 907f }, 2_721f)
        val rail = 1_000f
        val viewport = 655f
        val maxScroll = 2_721f - 655f // 2066
        assertEquals(0.5f * maxScroll, dragScrollOffset(layout, 500f, rail, viewport), 0.01f)
        assertEquals(0.25f * maxScroll, dragScrollOffset(layout, 750f, rail, viewport), 0.01f)
        assertEquals(0f, dragScrollOffset(layout, 1_000f, rail, viewport), 0.01f)
        // 死区已消：p=0.8 / 0.99 仍然有位移（旧公式在这里恒为 0）。
        assertEquals(0.2f * maxScroll, dragScrollOffset(layout, 800f, rail, viewport), 0.01f)
        assertTrue(dragScrollOffset(layout, 990f, rail, viewport) > 20f)
    }

    @Test
    fun `dragScrollOffset 与段集合无关：换另一组 segments 或空列表，同一 fingerY 结果不变`() {
        val withSegments = linearLayout(
            listOf(
                ScrollSegment(index = 1, startPxFromBottom = 500f, preview = "甲"),
                ScrollSegment(index = 5, startPxFromBottom = 1_800f, preview = "乙"),
            ),
        )
        val otherSegments = linearLayout(
            listOf(ScrollSegment(index = 3, startPxFromBottom = 2_400f, preview = "丙")),
        )
        val noSegments = linearLayout(emptyList())
        listOf(0f, 137f, 412f, 800f, 1_000f).forEach { y ->
            val expected = dragScrollOffset(withSegments, y, 1_000f, 600f)
            assertEquals(expected, dragScrollOffset(otherSegments, y, 1_000f, 600f), 0.0001f)
            assertEquals(expected, dragScrollOffset(noSegments, y, 1_000f, 600f), 0.0001f)
        }
    }

    @Test
    fun `dragScrollOffset 端部钳位：p≤0 到最旧、p≥1 到底、越界不抛`() {
        val layout = linearLayout()
        val viewport = 600f
        val oldest = layout.contentPx - viewport // 2400 = 最旧端（maxScroll）
        assertEquals(oldest, dragScrollOffset(layout, -500f, 1_000f, viewport), 0.01f)
        assertEquals(oldest, dragScrollOffset(layout, 0f, 1_000f, viewport), 0.01f)
        assertEquals(0f, dragScrollOffset(layout, 5_000f, 1_000f, viewport), 0.01f)
        assertEquals(0f, dragScrollOffset(layout, 1_000f, 1_000f, viewport), 0.01f)
        // 轨道高 0 / 内容空 / 视口比内容还高：都给 0，不抛（coerceIn 的 min > max 也要挡住）。
        assertEquals(0f, dragScrollOffset(layout, 500f, 0f, viewport), 0.01f)
        assertEquals(0f, dragScrollOffset(ScrollLayout(emptyList(), emptyList(), 0f), 500f, 1_000f, viewport), 0.01f)
        assertEquals(0f, dragScrollOffset(layout, 0f, 1_000f, 5_000f), 0.01f)
    }
}

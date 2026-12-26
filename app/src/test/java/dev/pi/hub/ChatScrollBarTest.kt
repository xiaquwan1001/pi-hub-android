package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * chat-scroll-r1 S1–S4：右侧进度条的几何/映射纯函数（不依赖 Android 运行时）。
 * 口径见 `docs/archive/chat-scroll-r1/PLAN.md` §1.2：reverseLayout，位置一律从底部量。
 */
class ChatScrollBarTest {

    private var key = 0L
    private fun msg(role: String, text: String = "") =
        ChatMessage(key = ++key, role = role, text = text, entryId = "e$key")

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

    // ---------- r5 全局刻度（PLAN r5-paging-focus §0.1）：按次数均分 + 服务端 marks ----------

    private fun mark(entryId: String, kind: TickKind = TickKind.USER, preview: String = "") =
        ChatMark(entryId = entryId, kind = kind, preview = preview)

    @Test
    fun `markRatio 按序号均分：(k + 0_5) div N，端点不贴 0 和 1`() {
        assertEquals(0.125f, markRatio(0, 4), 0.0001f)
        assertEquals(0.375f, markRatio(1, 4), 0.0001f)
        assertEquals(0.875f, markRatio(3, 4), 0.0001f)
        // N = 1 落在轨道正中；没有刻度给 0（调用方本来也不画）
        assertEquals(0.5f, markRatio(0, 1), 0.0001f)
        assertEquals(0f, markRatio(0, 0), 0.0001f)
        // 短内容/长内容不影响刻度：同一 N 下相邻刻度间距只跟 N 有关（用户报的「触点挤在一起」）
        assertEquals(0.1f, markRatio(2, 10) - markRatio(1, 10), 0.0001f)
    }

    @Test
    fun `dragMarkIndex 手指位置只决定序号：floor(p * N) 且端部钳位`() {
        // 轨道 1000px、4 个刻度：p = y / rail，k = clamp(floor(p * 4), 0, 3)
        assertEquals(0, dragMarkIndex(0f, 1_000f, 4))
        assertEquals(0, dragMarkIndex(200f, 1_000f, 4))
        assertEquals(1, dragMarkIndex(250f, 1_000f, 4))
        assertEquals(2, dragMarkIndex(500f, 1_000f, 4))
        assertEquals(3, dragMarkIndex(999f, 1_000f, 4))
        // 越界钳位、不抛
        assertEquals(0, dragMarkIndex(-500f, 1_000f, 4))
        assertEquals(3, dragMarkIndex(5_000f, 1_000f, 4))
        // 没有刻度 / 轨道高 0 ⇒ -1（调用方退回降级路径）
        assertEquals(-1, dragMarkIndex(100f, 1_000f, 0))
        assertEquals(-1, dragMarkIndex(100f, 0f, 4))
    }

    @Test
    fun `markDisplayIndex 已加载命中单条或过程组，未加载返回 -1`() {
        val u1 = msg("user", "一")
        val a1 = msg("assistant", "答一")
        val u2 = msg("user", "二")
        key = key + 1
        val call = ChatMessage(key = key, role = "tool", toolName = "bash", entryId = "call")
        val items = buildDisplayItems(listOf(u1, a1, u2, call), streaming = false)
        val reversed = items.asReversed()
        // 逆序：[call 组, u2, a1, u1] ⇒ 0..3
        assertEquals(3, markDisplayIndex(reversed, u1.entryId!!))
        assertEquals(2, markDisplayIndex(reversed, a1.entryId!!))
        // 过程组里的成员 entryId 也能解析到组那一行
        assertEquals(0, markDisplayIndex(reversed, call.entryId!!))
        // entryId 是唯一真源：没加载 / 空 entryId 一律 -1（不许按位置猜）
        assertEquals(-1, markDisplayIndex(reversed, ""))
        assertEquals(-1, markDisplayIndex(reversed, "not-loaded-entry"))
        assertEquals(listOf(3, 2, -1), markDisplayIndices(reversed, listOf(mark(u1.entryId!!), mark(a1.entryId!!, TickKind.AI), mark("x"))))
    }

    @Test
    fun `markWindow 只出位置：块顶按首个可见刻度序号，高度恒定`() {
        // 4 条刻度全部已加载：displayIndices[k] = 该刻度在逆序列表里的下标（升序 = 从新到旧）。
        val indices = listOf(7, 6, 5, 4)
        // 视口里一个刻度都没有（超长单条）：位置按离视口最近的刻度推。
        val none = markWindow(indices, firstVisibleIndex = 0, lastVisibleIndex = 3, count = 4)
        assertEquals(0.75f, none.topRatio, 0.0001f)
        // 视口盖住最旧的三个刻度：top = 0 / 4
        val top = markWindow(indices, firstVisibleIndex = 5, lastVisibleIndex = 7, count = 4)
        assertEquals(0f, top.topRatio, 0.0001f)
        // 视口只有一个刻度（k = 2）：top = 2 / 4
        val one = markWindow(indices, firstVisibleIndex = 5, lastVisibleIndex = 5, count = 4)
        assertEquals(0.5f, one.topRatio, 0.0001f)
        // scrollbar-r1：三种位置下高度必须一模一样（旧实现分别是 0.06 / 0.75 / 0.25 ⇒ 每跨一枚刻度就跳）
        assertEquals(windowHeightFor(4), none.heightRatio, 0.0001f)
        assertEquals(windowHeightFor(4), top.heightRatio, 0.0001f)
        assertEquals(windowHeightFor(4), one.heightRatio, 0.0001f)
    }

    // ---------- scrollbar-r1：滑块长度只由检查点个数决定 ----------

    @Test
    fun `windowHeightFor 与检查点个数负相关`() {
        val few = windowHeightFor(8)
        val mid = windowHeightFor(30)
        val many = windowHeightFor(400)
        assertTrue("$few > $mid", few > mid)
        assertTrue("$mid > $many", mid > many)
        // 上下限：极少刻度夹到上限、极多刻度夹到下限
        assertEquals(SCROLL_BAR_WINDOW_MAX_RATIO, few, 0.0001f)
        assertEquals(SCROLL_BAR_WINDOW_MIN_RATIO, many, 0.0001f)
        // 0 / 负值不崩，退化到下限
        assertEquals(SCROLL_BAR_WINDOW_MIN_RATIO, windowHeightFor(0), 0.0001f)
        assertEquals(SCROLL_BAR_WINDOW_MIN_RATIO, windowHeightFor(-3), 0.0001f)
    }

    @Test
    fun `windowHeightFor 单调不增且落在钳位区间内`() {
        var prev = 1f
        for (n in 1..600) {
            val h = windowHeightFor(n)
            assertTrue("n=$n h=$h 应 <= 上一档 $prev", h <= prev + 1e-6f)
            assertTrue("n=$n h=$h 低于下限", h >= SCROLL_BAR_WINDOW_MIN_RATIO - 1e-6f)
            assertTrue("n=$n h=$h 高于上限", h <= SCROLL_BAR_WINDOW_MAX_RATIO + 1e-6f)
            prev = h
        }
    }

    @Test
    fun `同一会话内任意滚动位置长度不变（跨刻度不跳档）`() {
        val count = 12
        val indices = (0 until count).map { 11 - it }
        val heights = (0 until count).map { k ->
            markWindow(indices, firstVisibleIndex = k, lastVisibleIndex = k, count = count).heightRatio
        }
        assertEquals(1, heights.distinct().size)
        assertEquals(windowHeightFor(count), heights.first(), 0.0001f)
    }

    // ---------- history-reach-r1 A1：块高的像素上限（比例优先） ----------

    @Test
    fun `windowHeightPx 少量刻度时被 96px 天花板压住`() {
        // 1 条刻度 ⇒ 比例 0.55（轨 623px 时原样是 342.65px）；像素闸把它压到 96px。
        assertEquals(96f, windowHeightPx(0.55f, 623f), 0.0001f)
        // 1 轮的 50% 退化档同样被削（web 的 windowBoxPx 同口径）。
        assertEquals(96f, windowHeightPx(0.5f, 623f), 0.0001f)
        // 桌面轨 577px 也一样：小刻度数不因轨高变长而“又长又笨重”。
        assertEquals(96f, windowHeightPx(0.55f, 577f), 0.0001f)
    }

    @Test
    fun `windowHeightPx 比例优先且遵守像素下限`() {
        // 长会话的比例下限 0.06 × 623 = 37.38 ⇒ 不被 96 反压（比例优先）。
        assertEquals(37.38f, windowHeightPx(0.06f, 623f), 0.01f)
        assertEquals(50f, windowHeightPx(0.5f, 100f), 0.0001f)
        // 极小比例夹到 6px，不是 0（块必须看得见）。
        assertEquals(SCROLL_BAR_WINDOW_MIN_PX, windowHeightPx(0.001f, 623f), 0.0001f)
    }

    @Test
    fun `windowHeightPx 轨道未测得高度时不抛`() {
        assertEquals(0f, windowHeightPx(0.55f, 0f), 0.0001f)
        assertEquals(0f, windowHeightPx(0.55f, -12f), 0.0001f)
    }

    @Test
    fun `windowHeightPx 块高不超轨道本身`() {
        // P2a：上界 = min(maxPx, railPx)（与 web 的 windowBoxPx 同口径）。
        // 轨道被挤到 5px 时，旧口径只夹 96px ⇒ 算出 5.5px 的块（比轨道还长）；现在必须 ≤ 5px。
        assertTrue(windowHeightPx(0.55f, 5f) <= 5f)
        assertEquals(5f, windowHeightPx(0.55f, 5f), 0.0001f)
        assertEquals(5f, windowHeightPx(1f, 5f), 0.0001f)
        // 轨道恰好小于 96 但大于下限：比例优先，不顶到轨道顶
        assertEquals(36f, windowHeightPx(0.9f, 40f), 0.0001f)
        // 下限不反超上界（coerceIn 要求 min <= max）：4px 轨道上 0.01 比例 ⇒ 4px 而不是抛异常
        assertEquals(4f, windowHeightPx(0.01f, 4f), 0.0001f)
    }

    @Test
    fun `windowMaxPx 在 12 刻度以内启用、超过则退回纯比例`() {
        assertEquals(SCROLL_BAR_WINDOW_MAX_PX, windowMaxPx(1), 0.0001f)
        assertEquals(SCROLL_BAR_WINDOW_MAX_PX, windowMaxPx(SCROLL_BAR_WINDOW_MAX_PX_TICKS), 0.0001f)
        // ≥13 个刻度：上限不生效（+∞）⇒ 块高回到比例（0.55 × 623）
        assertEquals(
            0.55f * 623f,
            windowHeightPx(0.55f, 623f, maxPx = windowMaxPx(SCROLL_BAR_WINDOW_MAX_PX_TICKS + 1)),
            0.0001f,
        )
    }

    @Test
    fun `landingForMark 目标条目上边缘贴视口顶部`() {
        val rows = List(10) { 100f }
        // 一屏 300px、目标第 7 项 ⇒ 首可见 = 5、偏移 0（5/6/7 刚好盖住一屏，7 在顶部）
        assertEquals(ScrollLanding(5, 0), landingForMark(rows, 7, 300f))
        // 一屏 250px ⇒ 首可见 5、偏移 50（第 7 项上边缘正好在视口顶）
        assertEquals(ScrollLanding(5, 50), landingForMark(rows, 7, 250f))
        // 不够一屏（目标靠近最新端）⇒ 贴底，偏移 0
        assertEquals(ScrollLanding(0, 0), landingForMark(rows, 2, 300f))
        // 空高度表 / 视口 0：夹具直落目标，不抛
        assertEquals(ScrollLanding(3, 0), landingForMark(emptyList(), 3, 300f))
        assertEquals(ScrollLanding(3, 0), landingForMark(rows, 3, 0f))
        // 越界下标钳位
        assertEquals(ScrollLanding(0, 0), landingForMark(rows, -5, 300f))
    }

    @Test
    fun `markSeekTarget 已加载给下标、未加载给 entryId、越界给 None`() {
        val u1 = msg("user", "一")
        val a1 = msg("assistant", "答一")
        key = key + 1
        val call = ChatMessage(key = key, role = "tool", toolName = "bash", entryId = "call")
        val reversed = buildDisplayItems(listOf(u1, a1, call), streaming = false).asReversed()
        val marks = listOf(
            mark(u1.entryId!!, preview = "一"),
            mark("call", TickKind.AI, preview = "答一"),
            mark("unloaded-entry", preview = "还没加载"),
        )
        assertEquals(MarkSeek.Loaded(2), markSeekTarget(reversed, marks, 0))
        assertEquals(MarkSeek.Loaded(0), markSeekTarget(reversed, marks, 1))
        // 未加载的刻度必须交回调用方去拉 around（否则拖到轨道顶「点了没反应」）
        assertEquals(MarkSeek.Unloaded("unloaded-entry"), markSeekTarget(reversed, marks, 2))
        assertEquals(MarkSeek.None, markSeekTarget(reversed, marks, 3))
        assertEquals(MarkSeek.None, markSeekTarget(reversed, emptyList(), 0))
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSE 连接层对齐单测（批次 `decouple-r2` LANE A；契约 `decouple-r2` PLAN §1 C-CONN §2/§4/§5）。
 *
 * 只测纯逻辑：[SseStreamParser] 吃 SSE 行文本、[sseFrameType] 取一帧 data 的顶层 `type`、
 * [sseBackoffMs] / [shouldGiveUp] 是重连判据。**不碰 org.json**（JVM 单测里 android.jar 的
 * org.json 是桩，调方法即抛），也不启动 hub、不开 MockWebServer。
 *
 * 覆盖口径：
 * - `gap` 帧在边界**之前**也要交付（顺序 gap → live → 实时事件），否则客户端静默丢一段；
 * - 边界以 data `live` 为准，`: live` 注释只作 legacy 兼容（两个用例各自证明能建边界）；
 * - 退避序列 2/4/8/10/10s 与封顶；401/403/404 判停、其余码/无码继续重连。
 */
class StreamProtocolTest {

    private fun frames(vararg lines: String, firstConnect: Boolean = true): List<SseStreamFrame> {
        val parser = SseStreamParser(firstConnect)
        return lines.mapNotNull { parser.line(it) }
    }

    private fun eventSeq(f: SseStreamFrame): Long = (f as SseStreamFrame.Event).seq

    private fun raw(f: SseStreamFrame): String = when (f) {
        is SseStreamFrame.Gap -> f.raw
        is SseStreamFrame.Event -> f.raw
        is SseStreamFrame.Live -> ""
    }

    private fun live(f: SseStreamFrame): SseStreamFrame.Live = f as SseStreamFrame.Live

    @Test
    fun `gap 在边界前交付且顺序是 gap → live → 实时事件`() {
        val got = frames(
            ": ping",
            "",
            """data: {"type":"gap","epoch":"e1","since":41,"oldestSeq":50,"latestSeq":90,"ts":1}""",
            "",
            """data: {"type":"live","since":90,"epoch":"e1","ts":2}""",
            "",
            """data: {"type":"heartbeat"}""",
            "",
            "id: 91",
            """data: {"type":"text_delta","delta":"你"}""",
            "",
        )

        assertEquals(4, got.size)
        assertTrue("首帧必须是 gap（边界前不能被过滤掉）", got[0] is SseStreamFrame.Gap)
        assertEquals("gap", sseFrameType(raw(got[0])))
        assertEquals(SseStreamFrame.Live(since = 90, epoch = "e1"), got[1])
        // 心跳帧无 id：边界的“静默判死”口径不变，但仍作为事件交付（seq = -1）
        assertEquals(-1L, eventSeq(got[2]))
        assertEquals("heartbeat", sseFrameType(raw(got[2])))
        assertEquals(91L, eventSeq(got[3]))
        assertTrue(raw(got[3]).contains("text_delta"))

        // 显式断言顺序：gap 的下标在 live 之前（onGap 先于 onLive 回调）
        assertTrue(got.indexOfFirst { it is SseStreamFrame.Gap } < got.indexOfFirst { it is SseStreamFrame.Live })
    }

    @Test
    fun `只有 data live 也能建边界（不依赖 live 注释）`() {
        val got = frames(
            """data: {"type":"user_message","text":"历史回放"}""",
            "",
            """data: {"type":"live","since":12,"epoch":"e1","ts":1}""",
            "",
            """data: {"type":"text_delta","delta":"实时"}""",
            "",
        )

        assertEquals(2, got.size)
        assertEquals(SseStreamFrame.Live(since = 12, epoch = "e1"), got[0])
        // 边界前的回放帧丢弃；边界后的实时帧带 id=-1（服务端实时帧必带 id，这里只证明不丢）
        assertTrue(got[1] is SseStreamFrame.Event)
        assertEquals(-1L, eventSeq(got[1]))
    }

    @Test
    fun `legacy live 注释仍能建边界（兼容老服务端）`() {
        val got = frames(
            """data: {"type":"text_delta","delta":"回放"}""",
            "",
            ": live",
            "id: 5",
            """data: {"type":"text_delta","delta":"实时"}""",
            "",
        )

        assertEquals(2, got.size)
        // legacy 注释帧没有 data 正文：since/epoch 都缺失 ⇒ 诚实 null（不编造）
        assertEquals(SseStreamFrame.Live(since = null, epoch = null), got[0])
        assertEquals(5L, eventSeq(got[1]))
    }

    @Test
    fun `实时段里的 gap 也交付（不只首连）`() {
        val got = frames(
            """data: {"type":"live","since":1,"epoch":"e1","ts":1}""",
            "",
            "id: 3",
            """data: {"type":"text_delta","delta":"x"}""",
            "",
            """data: {"type":"gap","epoch":"e1","since":3,"oldestSeq":40,"latestSeq":80,"ts":2}""",
            "",
            """data: {"type":"live","since":80,"epoch":"e1","ts":3}""",
            "",
        )

        assertEquals(4, got.size)
        assertEquals(SseStreamFrame.Live(since = 1, epoch = "e1"), got[0])
        assertEquals(3L, eventSeq(got[1]))
        assertTrue("已过边界后也会收到 gap", got[2] is SseStreamFrame.Gap)
        assertEquals(SseStreamFrame.Live(since = 80, epoch = "e1"), got[3])
    }

    @Test
    fun `firstConnect false 时回放帧不丢（历史已由 history 渲染，边界从一开始就是开的）`() {
        val got = frames(
            "id: 2",
            """data: {"type":"text_delta","delta":"回放"}""",
            "",
            firstConnect = false,
        )

        assertEquals(1, got.size)
        assertEquals(2L, eventSeq(got[0]))
    }

    @Test
    fun `id 只对它后面那一帧有效，且 gap live 帧不吃 id`() {
        val got = frames(
            "id: 40",
            """data: {"type":"gap","since":1,"oldestSeq":50,"latestSeq":90}""",
            "",
            """data: {"type":"live","since":90}""",
            "",
            "id: 7",
            """data: {"type":"text_delta","delta":"a"}""",
            "",
            """data: {"type":"text_delta","delta":"b"}""",
            "",
        )

        assertEquals(4, got.size)
        assertTrue(got[0] is SseStreamFrame.Gap)
        assertEquals(SseStreamFrame.Live(since = 90, epoch = null), got[1])
        assertEquals(7L, eventSeq(got[2]))
        assertEquals(-1L, eventSeq(got[3]))
    }

    @Test
    fun `无法解析的 data 帧被忽略而不是抛异常`() {
        val got = frames(
            """data: not-json""",
            "",
            """data: {"type":"live"}""",
            "",
        )

        assertEquals(1, got.size)
        assertEquals(SseStreamFrame.Live(since = null, epoch = null), got[0])
        assertNull(sseFrameType("not-json"))
        assertNull(sseFrameType(""))
        assertNull(sseFrameType("[]"))
    }

    @Test
    fun `live 帧的 since 与 epoch 透传出来（缺失则诚实 null）`() {
        // 契约 C-CONN §2 的命名空间字段：解析层必须交出来，onLive 才能比 epoch 归零游标（P2）
        val got = frames(
            """data: {"type":"live","since":200,"epoch":"B","ts":1}""",
            "",
            """data: {"type":"live","since":90}""",
            "",
            """data: {"type":"live","epoch":"C"}""",
            "",
            """data: {"type":"live","since":"200","epoch":""}""",
            "",
        )
        assertEquals(SseStreamFrame.Live(since = 200L, epoch = "B"), live(got[0]))
        assertEquals(200L, live(got[0]).since)
        assertEquals("B", live(got[0]).epoch)
        // 只给 since：epoch 不编造
        assertEquals(SseStreamFrame.Live(since = 90L, epoch = null), live(got[1]))
        assertEquals(SseStreamFrame.Live(since = null, epoch = "C"), live(got[2]))
        // since 是字符串 / epoch 是空串 ⇒ 都不是合法值，当缺失
        assertEquals(SseStreamFrame.Live(since = null, epoch = null), live(got[3]))
    }

    @Test
    fun `sseLongField 与 sseStringField 只认顶层字段（嵌套同名键不误命中）`() {
        val raw = """{"x":{"since":7,"epoch":"nested"},"since":41,"epoch":"e1"}"""
        assertEquals(41L, sseLongField(raw, "since"))
        assertEquals("e1", sseStringField(raw, "epoch"))
        // 字符串值里的 "since": 字样不误命中；类型不对也不算
        assertNull(sseLongField("""{"text":"\"since\":9"}""", "since"))
        assertNull(sseLongField("""{"since":"41"}""", "since"))
        assertNull(sseStringField("""{"epoch":12}""", "epoch"))
        assertNull(sseLongField("""{"type":"live"}""", "since"))
    }

    @Test
    fun `sseFrameType 只认顶层 type，嵌套同名键与字符串值不误命中`() {
        assertEquals("gap", sseFrameType("""{"type":"gap"}"""))
        assertEquals("live", sseFrameType("""{ "ts" : 1 , "type" : "live" }"""))
        assertEquals("heartbeat", sseFrameType("""{"type":"heartbeat","ts":1}"""))
        // 嵌套对象的 type 不是顶层 ⇒ 不命中，回落到后面的顶层 type
        assertEquals("live", sseFrameType("""{"x":{"type":"gap"},"type":"live"}"""))
        // 只有嵌套 type：没有顶层 type ⇒ null（当普通事件帧处理）
        assertNull(sseFrameType("""{"x":{"type":"gap"}}"""))
        // 字符串值里出现 "type": 字样不误命中
        assertNull(sseFrameType("""{"text":"\"type\":\"gap\""}"""))
        assertNull(sseFrameType("""{"type":123}"""))
    }

    @Test
    fun `退避序列 2 4 8 10 10 10 秒且封顶不溢出`() {
        assertEquals(
            listOf(2_000L, 4_000L, 8_000L, 10_000L, 10_000L, 10_000L),
            (1..6).map { sseBackoffMs(it) },
        )
        // 非正数/超大值都退化成「立刻 base」与封顶，不出现 0 等待或负数/溢出
        assertEquals(RECONNECT_BASE_MS, sseBackoffMs(0))
        assertEquals(RECONNECT_BASE_MS, sseBackoffMs(-3))
        assertEquals(RECONNECT_MAX_MS, sseBackoffMs(50))
        assertEquals(10_000L, RECONNECT_MAX_MS)
        assertEquals(2_000L, RECONNECT_BASE_MS)
    }

    @Test
    fun `401 403 404 判停，其余码与网络异常继续重连`() {
        assertTrue(shouldGiveUp(401))
        assertTrue(shouldGiveUp(403))
        assertTrue(shouldGiveUp(404))
        // 「凭据/会话真会丢」以外的码都是暂时的：409 锁冲突曾是「永久停订」的老 bug
        assertFalse(shouldGiveUp(400))
        assertFalse(shouldGiveUp(409))
        assertFalse(shouldGiveUp(429))
        assertFalse(shouldGiveUp(500))
        assertFalse(shouldGiveUp(null))
    }

    @Test
    fun `连续失败上限沿用 20 次收口`() {
        assertEquals(20, SSE_MAX_FAILS)
        assertTrue(sseBackoffMs(SSE_MAX_FAILS - 1) <= RECONNECT_MAX_MS)
    }
}

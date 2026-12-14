package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r7 lane A1：安卓「流结束」裁决（PLAN §2.2 裁决表 + 父会话裁决 B）。
 *
 * 判据来自实测（读数见 `.pi/plans/dispatch-r7/A1.md`）：
 *   - 服务端 `closed` 帧**不关流**（closed 之后 `: ping` 照发）⇒ 客户端必须自己 cancel；
 *   - `closed.reason` 只有 `"deleted"`（`server.mjs:2395` 的 `live.stop("deleted")` 在 `delete=1` 判断之前
 *     ⇒ **普通 stop 也发它**），所以 reason 不能直接当「真删」用，必须 `/state` 复核一次。
 *
 * 纯函数，无 Android / 无 org.json。
 */
class StreamEndTest {

    /** 1. `closed`+reason=deleted 只能先「待复核」：直接摘行会对 stop 说假话（阴性控制锚点）。 */
    @Test
    fun `closed deleted 先复核再定案`() {
        val action = closedFrameDecision("deleted")
        assertEquals(StreamEndAction.VerifyDeleted, action)
        assertNotEquals(StreamEndAction.Deleted, action)
        assertNotEquals(StreamEndAction.Reconnect, action)
    }

    /** 2. 其它 reason（停/回收/关机/桌面侧 owner 消失）一律「已结束」，且**不**重连。 */
    @Test
    fun `closed 其它 reason 均已结束且不重连`() {
        for (reason in listOf("stop", "idle", "evicted", "shutdown", "owner_gone", "")) {
            val action = closedFrameDecision(reason)
            assertEquals("reason=$reason", StreamEndAction.Ended, action)
            assertNotEquals("reason=$reason", StreamEndAction.Reconnect, action)
        }
    }

    /** 3. reason=deleted + `/state` 404 = 真删：摘行，不重连。 */
    @Test
    fun `复核 404 判真删且不重连`() {
        val action = deletedProbeDecision(SessionStateProbe.Missing)
        assertEquals(StreamEndAction.Deleted, action)
        assertNotEquals(StreamEndAction.Reconnect, action)
    }

    /**
     * 4. reason=deleted + `200 {live:false}` = 只是被 stop（会话文件还在、能续）：按「已结束」处理，
     *    **不许**摘行。（阴性控制：把复核去掉、deleted 直接当删除 ⇒ 本用例红。）
     */
    @Test
    fun `复核 live false 只当 stop 不摘行`() {
        val action = deletedProbeDecision(SessionStateProbe.Idle)
        assertEquals(StreamEndAction.Ended, action)
        assertNotEquals(StreamEndAction.Deleted, action)
        assertNotEquals(StreamEndAction.Reconnect, action)
    }

    /** 5. 复核请求失败/超时：宁可少摘行，不许误摘 ⇒ 已结束。 */
    @Test
    fun `复核失败按已结束`() {
        assertEquals(StreamEndAction.Ended, deletedProbeDecision(SessionStateProbe.Failed))
    }

    /** 6. 复核回 live:true（另一端刚把会话重新拉起）：与 EOF 的同一格同口径，允许一次重连。 */
    @Test
    fun `复核 live true 允许一次重连`() {
        assertEquals(StreamEndAction.Reconnect, deletedProbeDecision(SessionStateProbe.Live))
    }

    /** 7. EOF + `live:false`：会话没在跑（发送即启动），**不**重连。 */
    @Test
    fun `EOF live false 不重连`() {
        val action = streamEndProbeDecision(SessionStateProbe.Idle)
        assertEquals(StreamEndAction.Idle, action)
        assertNotEquals(StreamEndAction.Reconnect, action)
    }

    /** 8. EOF + `live:true`：允许一次重连（退避上限照旧由 startSse 管）。 */
    @Test
    fun `EOF live true 允许一次重连`() {
        assertEquals(StreamEndAction.Reconnect, streamEndProbeDecision(SessionStateProbe.Live))
    }

    /** 9. EOF + 404：会话已被删掉，与 closed 路径同一结论。 */
    @Test
    fun `EOF 404 判真删`() {
        assertEquals(StreamEndAction.Deleted, streamEndProbeDecision(SessionStateProbe.Missing))
    }

    /** 10. EOF + 请求失败：保留现状（现有退避重连），不拿不可信读数改 UI。 */
    @Test
    fun `EOF 请求失败保留现状`() {
        assertEquals(StreamEndAction.Unknown, streamEndProbeDecision(SessionStateProbe.Failed))
    }

    /** 11. 摘行：命中就真去掉那一行。 */
    @Test
    fun `摘行命中删除该行`() {
        val sessions = listOf(row("a"), row("b"), row("c"))
        assertEquals(listOf("a", "c"), removeSessionRow(sessions, "b").map { it.id })
    }

    /** 12. 摘行：不命中逐字返回同一实例（调用方据此跳过状态更新）。 */
    @Test
    fun `摘行不命中返回同一实例`() {
        val sessions = listOf(row("a"))
        assertSame(sessions, removeSessionRow(sessions, "nope"))
        assertTrue(removeSessionRow(emptyList(), "nope").isEmpty())
    }

    /** 13. 文案只用一份常量（「这个会话已被删除」不是错误横幅；「已结束」进顶栏状态）。 */
    @Test
    fun `文案常量固定`() {
        assertEquals("这个会话已被删除", STREAM_END_TEXT_DELETED)
        assertEquals("已结束", STREAM_END_TEXT_ENDED)
        assertEquals("deleted", CLOSED_REASON_DELETED)
    }

    /**
     * 14. 全局会话帧只有两类：`session_added` / `session_deleted`（PLAN dispatch-r10 §2 A1）。
     *
     * 这是 `applyEvent` 那个「当前会话早退之前先分流」的判据本身：把 `session_deleted` 从 true 集合里
     * 删掉，本用例与 check-ui #87 同时红（阴性控制 a，读数见 `.pi/plans/dispatch-r10/A1.md`）。
     * 其余帧（本会话的文本/思考增量、`user_message`、`closed`）都是**本会话**事件，必须留在早退之后。
     */
    @Test
    fun `全局会话帧只有新增与删除两类`() {
        assertTrue(isGlobalSessionFrame("session_added"))
        assertTrue(isGlobalSessionFrame("session_deleted"))
        for (local in listOf(
            "text_delta", "thinking_delta", "text_end", "user_message", "closed",
            "heartbeat", "tool_start", "tool_end", "ui_request", "ui_notify", "", "SESSION_DELETED",
        )) {
            assertTrue("type=$local", !isGlobalSessionFrame(local))
        }
    }

    private fun row(id: String) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = "/w",
        model = null,
        updatedAt = null,
        createdAt = null,
        live = true,
        status = null,
    )
}

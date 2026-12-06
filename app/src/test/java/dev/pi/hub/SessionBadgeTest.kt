package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * r11 E2：抽屉会话行尾三态图标（`statusBadge`）的优先级。
 * 用户口径：进行中=转圈、异常退出=红点、完成未读=绿点。
 */
class SessionBadgeTest {

    @Test
    fun `live 且 running-思考-压缩 ⇒ 转圈`() {
        for (s in listOf("running", "thinking", "compacting")) {
            assertEquals(
                "status=$s",
                SessionBadge.SPINNER,
                statusBadge(live = true, status = s, lastStatus = "error", updatedMs = 10L, readAtMs = 0L),
            )
        }
    }

    @Test
    fun `live 但已 idle（终态）⇒ 按 lastStatus 走红点`() {
        assertEquals(
            SessionBadge.ERROR,
            statusBadge(live = true, status = "idle", lastStatus = "error", updatedMs = 10L, readAtMs = 0L),
        )
    }

    @Test
    fun `非 live 且 lastStatus 是 error-aborted ⇒ 红点（且压过未读）`() {
        for (s in listOf("error", "aborted", "ERROR", " Aborted ")) {
            assertEquals(
                "lastStatus=$s",
                SessionBadge.ERROR,
                statusBadge(live = false, status = null, lastStatus = s, updatedMs = 10L, readAtMs = 0L),
            )
        }
    }

    @Test
    fun `完成且有更新未读 ⇒ 绿点`() {
        assertEquals(
            SessionBadge.UNREAD,
            statusBadge(live = false, status = null, lastStatus = "done", updatedMs = 200L, readAtMs = 100L),
        )
    }

    @Test
    fun `updatedMs 等于或早于已读时间 ⇒ 不显示`() {
        assertEquals(
            SessionBadge.NONE,
            statusBadge(live = false, status = null, lastStatus = "done", updatedMs = 100L, readAtMs = 100L),
        )
        assertEquals(
            SessionBadge.NONE,
            statusBadge(live = false, status = null, lastStatus = "done", updatedMs = 50L, readAtMs = 100L),
        )
    }

    @Test
    fun `老服务端没有 lastStatus（null）按 done 处理，不画红点`() {
        assertEquals(
            SessionBadge.UNREAD,
            statusBadge(live = false, status = null, lastStatus = null, updatedMs = 200L, readAtMs = 100L),
        )
        assertEquals(
            SessionBadge.NONE,
            statusBadge(live = false, status = null, lastStatus = null, updatedMs = 100L, readAtMs = 100L),
        )
    }

    @Test
    fun `live 行的 status 大小写与空白不影响转圈判定`() {
        assertEquals(
            SessionBadge.SPINNER,
            statusBadge(live = true, status = " Running ", lastStatus = "done", updatedMs = 0L, readAtMs = 0L),
        )
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-10（U1=B）：会话动作入口清单。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/session-actions.json`
 * （`session-actions-with-session` / `session-actions-no-session` / `session-actions-order`）；
 * 坏样本：`pending/bad-samples.json#bad-session-actions-missing-compact`。
 */
class SessionActionsTest {

    @Test
    fun `session-actions-with-session：有会话给六项入口`() {
        assertEquals(
            listOf("fork", "export", "share", "compact", "entries", "usage"),
            sessionActionIds(true),
        )
    }

    @Test
    fun `session-actions-no-session：无会话不给入口`() {
        assertTrue(sessionActionIds(false).isEmpty())
    }

    @Test
    fun `session-actions-order：项表顺序唯一且与常量同表`() {
        assertEquals(listOf("fork", "export", "share", "compact", "entries", "usage"), SESSION_ACTION_IDS)
        assertEquals(SESSION_ACTION_IDS, sessionActionIds(true))
    }

    @Test
    fun `坏样本 bad-session-actions-missing-compact：缺 compact 的清单不算对`() {
        val bad = listOf("fork", "export", "share", "entries", "usage")
        assertFalse(bad == sessionActionIds(true))
        assertTrue("compact 必须在清单里", "compact" in sessionActionIds(true))
    }

    @Test
    fun `坏样本：无会话仍返入口必须红（空表）`() {
        assertFalse(
            "无会话返回入口是坏行为",
            sessionActionIds(false).isNotEmpty(),
        )
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 服务端运维轮询的判停逻辑（PLAN update-settings-r1 §2.3）。
 * 只测纯函数：真机复验在 `DEVICE-VERIFY.md` 的 update-settings-r1 一节。
 */
class AdminPollTest {

    @Test
    fun restartKeepsPollingWhileScheduled() {
        val step = restartPollStep(1, "scheduled")
        assertTrue(step.keepPolling)
        assertTrue(step.message.contains("重启中"))
    }

    @Test
    fun restartStopsWhenReady() {
        val step = restartPollStep(2, "ready")
        assertFalse(step.keepPolling)
        assertTrue(step.message.contains("已重启完成"))
    }

    @Test
    fun restartStopsOnFailedWithServerError() {
        val step = restartPollStep(3, "failed", error = "spawn systemctl ENOENT")
        assertFalse(step.keepPolling)
        assertTrue(step.message.contains("spawn systemctl ENOENT"))
    }

    @Test
    fun restartGivesUpAfterMaxAttempts() {
        val step = restartPollStep(ADMIN_RESTART_MAX_ATTEMPTS, null)
        assertFalse(step.keepPolling)
        assertTrue(step.message.contains("超时"))
        // 差一次还得继续
        assertTrue(restartPollStep(ADMIN_RESTART_MAX_ATTEMPTS - 1, null).keepPolling)
    }

    @Test
    fun restartTreatsNullStateAsStillPending() {
        assertTrue(restartPollStep(5, null).keepPolling)
        assertTrue(restartPollStep(5, "  ").keepPolling)
    }

    @Test
    fun updateStopsOnOkAndFailed() {
        assertFalse(updatePollStep(1, "ok").keepPolling)
        assertTrue(updatePollStep(1, "running").keepPolling)
        assertFalse(updatePollStep(2, "failed", error = "npm exit 1").keepPolling)
    }

    @Test
    fun updateGivesUpAfterMaxAttempts() {
        val step = updatePollStep(ADMIN_UPDATE_MAX_ATTEMPTS, "running")
        assertFalse(step.keepPolling)
        assertTrue(step.failed)
        assertTrue(updatePollStep(ADMIN_UPDATE_MAX_ATTEMPTS - 1, "running").keepPolling)
    }

    @Test
    fun terminalStepsCarryFailedFlag() {
        // 成功终态不是失败；failed/error/超时都是失败（UI 据此清转圈并选提示语气）。
        assertFalse(restartPollStep(2, "ready").failed)
        assertTrue(restartPollStep(2, "failed").failed)
        assertTrue(restartPollStep(ADMIN_RESTART_MAX_ATTEMPTS, null).failed)
        assertFalse(updatePollStep(1, "ok").failed)
        assertTrue(updatePollStep(1, "failed").failed)
        assertTrue(updatePollStep(1, "error").failed)
        assertTrue(updatePollStep(ADMIN_UPDATE_MAX_ATTEMPTS, "running").failed)
        // 还在轮询的步骤不能被当成失败终态
        assertFalse(updatePollStep(1, "running").failed)
    }

    @Test
    fun adminErrorTextExplainsOldServer() {
        val text = adminErrorText(HubHttpException(404, "not found"))
        assertTrue(text.contains("0.13.0"))
    }

    @Test
    fun adminErrorTextCarriesServerHint() {
        val text = adminErrorText(
            HubHttpException(
                code = 403,
                message = "self update disabled",
                errorCode = "self_update_disabled",
                hint = "在主机上执行：npm i -g pi-hub-server@latest && pi-hub restart",
            ),
        )
        assertTrue(text.contains("self update disabled"))
        assertTrue(text.contains("npm i -g pi-hub-server@latest"))
    }

    @Test
    fun adminErrorTextMapsBusy() {
        assertTrue(adminErrorText(HubHttpException(409, "busy")).contains("已有重启/更新"))
        assertEquals("boom", adminErrorText(java.io.IOException("boom")))
    }

    /** dispatch-r17 A：续接开关默认开（协商缺省/本地默认都是 true）；显式 false 仍保留。 */
    @Test
    fun adminStatusResumeAfterRestartDefaultsTrue() {
        assertTrue(AdminStatus().resumeAfterRestart)
        assertTrue(AdminStatus(resumeAfterRestart = true).resumeAfterRestart)
        assertFalse(AdminStatus(resumeAfterRestart = false).resumeAfterRestart)
        // canUpdate 仍以服务端返回为准（本地默认不冒充能力）
        assertFalse(AdminStatus().canUpdate)
    }

    /** 重启控制台选择：全选 ⇒ null（服务端“全部”语义）；子集 ⇒ 只发勾选；开关关 ⇒ null。 */
    @Test
    fun adminResumeSelectionReturnsWhitelistOnlyWhenSubset() {
        val live = listOf(
            LiveSessionInfo(id = "a"),
            LiveSessionInfo(id = "b"),
            LiveSessionInfo(id = "c"),
            LiveSessionInfo(id = "x", resumeEligible = false, resumeSkipReason = "no_session_file"),
        )
        assertEquals(null, adminResumeSelection(live, setOf("a", "b", "c"), resumeEnabled = true))
        assertEquals(listOf("a", "c"), adminResumeSelection(live, setOf("a", "c"), resumeEnabled = true))
        assertEquals(emptyList<String>(), adminResumeSelection(live, emptySet(), resumeEnabled = true))
        assertEquals(null, adminResumeSelection(live, emptySet(), resumeEnabled = false))
    }

    @Test
    fun adminResumePromptsOnlyForSelectedAndBlankMeansNull() {
        assertEquals(null, adminResumePrompts(listOf("a"), "   "))
        assertEquals(null, adminResumePrompts(emptyList(), "继续"))
        assertEquals(mapOf("a" to "继续", "b" to "继续"), adminResumePrompts(listOf("a", "b"), " 继续 "))
    }

    @Test
    fun adminSkipReasonLabelFallsBackToRawCode() {
        assertTrue(adminSkipReasonLabel("no_session_file").contains("会话文件"))
        assertEquals("weird_code", adminSkipReasonLabel("weird_code"))
        assertEquals("", adminSkipReasonLabel(null))
    }
}

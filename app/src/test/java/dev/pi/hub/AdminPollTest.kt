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
        assertFalse(updatePollStep(ADMIN_UPDATE_MAX_ATTEMPTS, "running").keepPolling)
        assertTrue(updatePollStep(ADMIN_UPDATE_MAX_ATTEMPTS - 1, "running").keepPolling)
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
}

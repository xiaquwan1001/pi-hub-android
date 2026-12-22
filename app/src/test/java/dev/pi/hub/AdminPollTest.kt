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
        // R3：按已等待秒数显示（1 × 1.5 s 向下取整 = 1 秒），不再出现「第 n 次检查」。
        assertTrue("应显示已等待秒数: ${step.message}", step.message.contains("已等待"))
        assertTrue("应带秒数: ${step.message}", step.message.contains("秒"))
        assertFalse("不得再显示第 n 次: ${step.message}", step.message.contains("第"))
        assertFalse("不得再显示次检查: ${step.message}", step.message.contains("次检查"))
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

    /** R3：轮询反馈按时间秒数（ADMIN_POLL_MS 换算，至少 0），不再显示「第 {n} 次检查」。 */
    @Test
    fun adminPollElapsedSecondsConvertsAttempts() {
        assertEquals(0, adminPollElapsedSeconds(0))
        assertEquals(0, adminPollElapsedSeconds(-3))
        assertEquals(1, adminPollElapsedSeconds(1))
        assertEquals(3, adminPollElapsedSeconds(2))
        assertEquals(6, adminPollElapsedSeconds(4))
        assertEquals(60, adminPollElapsedSeconds(ADMIN_RESTART_MAX_ATTEMPTS))
    }

    @Test
    fun restartAndUpdatePollingMessagesUseElapsedSeconds() {
        val restart = restartPollStep(4, "scheduled")
        assertTrue(restart.keepPolling)
        assertTrue("4 次 × 1.5s = 6 秒: ${restart.message}", restart.message.contains("已等待 6 秒"))
        assertFalse(restart.message.contains("第"))
        assertFalse(restart.message.contains("次检查"))
        val update = updatePollStep(4, "running")
        assertTrue(update.keepPolling)
        assertTrue("4 次 × 1.5s = 6 秒: ${update.message}", update.message.contains("已等待 6 秒"))
        assertFalse(update.message.contains("第"))
        assertFalse(update.message.contains("次检查"))
        // 英文档同样按秒（不是 check {n}）
        val en = Strings.tAt(LOCALE_MODE_EN, "admin.poll.updating", "sec" to adminPollElapsedSeconds(4))
        assertEquals("Updating… (6s elapsed)", en)
        assertFalse(en.contains("check "))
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

    /* ------------------------- R2：服务端更新成功弹窗数据 ------------------------- */

    @Test
    fun serverUpdateNoticePrefersCurrentNotes() {
        val info = UpdateInfo(
            server = UpdateChannel(
                current = "0.73.0",
                latest = "0.73.0",
                url = null,
                currentNotes = ReleaseNotes(version = "0.73.0", items = listOf("修复 A", "优化 B")),
                newer = listOf(ReleaseNotes(version = "0.74.0", items = listOf("未来条目"))),
            ),
        )
        val notice = serverUpdateNoticeFrom(info)
        assertEquals("0.73.0", notice.version)
        assertEquals(listOf("修复 A", "优化 B"), notice.items)
        // 阴控：若误取 newer 而不是 currentNotes，items/version 都会跑偏（0.74.0/未来条目）。
        assertFalse(notice.items.contains("未来条目"))
        assertFalse(notice.version == "0.74.0")
    }

    @Test
    fun serverUpdateNoticeFallsBackToFirstNewer() {
        val info = UpdateInfo(
            server = UpdateChannel(
                current = null,
                latest = null,
                url = null,
                currentNotes = null,
                newer = listOf(
                    ReleaseNotes(version = "0.74.0", items = listOf("新条目")),
                    ReleaseNotes(version = "0.73.0", items = listOf("旧条目")),
                ),
            ),
        )
        val notice = serverUpdateNoticeFrom(info)
        assertEquals("0.74.0", notice.version)
        assertEquals(listOf("新条目"), notice.items)
    }

    /* ------------------------- R8：远程更新同版本幂等闸门 ------------------------- */

    @Test
    fun serverUpdateDecisionSameVersionIsAlreadyCurrent() {
        // 同版本：目标 == 当前 ⇒ 直接返回提示，不触发安装/重启（不得落 Update）。
        assertEquals(ServerUpdateAction.AlreadyCurrent, serverUpdateDecision("0.73.0", "0.73.0"))
        assertEquals(ServerUpdateAction.AlreadyCurrent, serverUpdateDecision("v0.73.0", "0.73.0"))
        assertFalse(serverUpdateDecision("0.73.0", "0.73.0") == ServerUpdateAction.Update)
    }

    @Test
    fun serverUpdateDecisionDistinguishesUpdateDowngradeAndUnknown() {
        assertEquals(ServerUpdateAction.Update, serverUpdateDecision("0.73.0", "0.74.0"))
        // 降级（当前比远端最新还新）不叫「已是当前版本」：单独一类，不触发降级安装。
        assertEquals(ServerUpdateAction.Downgrade, serverUpdateDecision("0.74.0", "0.73.0"))
        // 缺 current/latest（旧服务端或上游失败）：不冒充同版本，交回既有流程/失败处理。
        assertEquals(ServerUpdateAction.Unknown, serverUpdateDecision(null, "0.74.0"))
        assertEquals(ServerUpdateAction.Unknown, serverUpdateDecision("0.73.0", null))
        assertEquals(ServerUpdateAction.Unknown, serverUpdateDecision("  ", ""))
    }

    @Test
    fun serverUpdateDecisionTreatsPrereleaseAsDifferentVersion() {
        assertEquals(ServerUpdateAction.Update, serverUpdateDecision("0.73.0-rc1", "0.73.0"))
        assertEquals(ServerUpdateAction.Downgrade, serverUpdateDecision("0.73.0", "0.73.0-rc1"))
        assertEquals(ServerUpdateAction.AlreadyCurrent, serverUpdateDecision("0.73.0-rc1", "0.73.0-rc1"))
    }

    @Test
    fun adminUpdateAlreadyCurrentNoticeIsBilingualSameKey() {
        val zh = Strings.t("admin.update.alreadyCurrent", "version" to "0.73.0")
        assertTrue("中文应明确已是当前版本/无需更新: $zh", zh.contains("已是当前版本") && zh.contains("无需更新") && zh.contains("0.73.0"))
        val en = Strings.tAt(LOCALE_MODE_EN, "admin.update.alreadyCurrent", "version" to "0.73.0")
        assertTrue("英文同键应有明确提示: $en", en.contains("Already on the current version") && en.contains("no update needed"))
        assertFalse("英文档不得漏中文: $en", en.contains("已是当前版本"))
        // 降级提示与同版本提示必须区分（不同 key + 不同文案）。
        val zhDown = Strings.t("admin.update.downgradeSkipped", "current" to "0.74.0", "latest" to "0.73.0")
        assertTrue(zhDown.contains("已跳过更新") && zhDown != zh)
        val enDown = Strings.tAt(LOCALE_MODE_EN, "admin.update.downgradeSkipped", "current" to "0.74.0", "latest" to "0.73.0")
        assertTrue(enDown.contains("update skipped") && enDown != en)
    }

    @Test
    fun serverUpdateNoticeDoesNotFabricateWithoutInfo() {
        // 阴控：无 info / 无 notes 时不编造版本、不编造条目。
        val empty = serverUpdateNoticeFrom(null)
        assertEquals(null, empty.version)
        assertTrue(empty.items.isEmpty())
        val fallback = serverUpdateNoticeFrom(null, fallbackVersion = "9.9.9")
        assertEquals("9.9.9", fallback.version)
        assertTrue(fallback.items.isEmpty())
        // 有 current 但没 notes ⇒ 版本保留、items 空表（不拿别的字段凑）
        val noNotes = UpdateInfo(server = UpdateChannel(current = "0.75.0", latest = null, url = null))
        val notice = serverUpdateNoticeFrom(noNotes)
        assertEquals("0.75.0", notice.version)
        assertTrue(notice.items.isEmpty())
    }
}

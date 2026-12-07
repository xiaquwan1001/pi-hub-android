package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 24 * 60 * 60 * 1000L
private const val NOW = 1_800_000_000_000L

class UpdateTest {

    /* ---------------------------- compareVersions ---------------------------- */

    @Test
    fun compareVersionsNumericPerSegment() {
        // 逐段比数字：0.10.0 必须大于 0.9.0（字符串比较会反过来）
        assertEquals(1, compareVersions("0.10.0", "0.9.0"))
        assertEquals(-1, compareVersions("0.9.0", "0.10.0"))
        assertEquals(0, compareVersions("0.2.0", "0.2.0"))
    }

    @Test
    fun compareVersionsPadsMissingSegments() {
        assertEquals(0, compareVersions("0.2", "0.2.0"))
        assertEquals(1, compareVersions("1.0.0", "0.99.99"))
        assertEquals(-1, compareVersions("0.3", "0.3.1"))
    }

    @Test
    fun compareVersionsPrereleaseIsLowerThanRelease() {
        assertEquals(-1, compareVersions("0.3.0-rc1", "0.3.0"))
        assertEquals(1, compareVersions("0.3.0", "0.3.0-rc1"))
    }

    @Test
    fun compareVersionsComparesPrereleaseTags() {
        assertEquals(0, compareVersions("0.3.0-rc1", "0.3.0-rc1"))
        assertEquals(-1, compareVersions("0.3.0-rc1", "0.3.0-rc2"))
    }

    @Test
    fun compareVersionsIgnoresPrefixAndPadding() {
        assertEquals(0, compareVersions("v0.3.0", "0.3.0"))
        assertEquals(0, compareVersions("  0.3.0 ", "0.3"))
    }

    @Test
    fun compareVersionsHandlesGarbage() {
        // 服务端字段缺失 / 乱写：解析不出来的段按 0，绝不让比较抛异常
        assertEquals(0, compareVersions("", ""))
        assertEquals(-1, compareVersions("", "0.0.1"))
        assertEquals(1, compareVersions("0.2.0", "not-a-version"))
    }

    /* ------------------------------ isUpdateDue ------------------------------ */

    @Test
    fun updateDueWhenNeverChecked() {
        assertTrue(isUpdateDue(0L, UpdateInterval.DAILY, NOW))
    }

    @Test
    fun updateNotDueBeforeInterval() {
        assertFalse(isUpdateDue(NOW - DAY / 2, UpdateInterval.DAILY, NOW))
        assertFalse(isUpdateDue(NOW - 6 * DAY, UpdateInterval.WEEKLY, NOW))
    }

    @Test
    fun updateDueRightAtInterval() {
        assertTrue(isUpdateDue(NOW - DAY, UpdateInterval.DAILY, NOW))
        assertTrue(isUpdateDue(NOW - 7 * DAY, UpdateInterval.WEEKLY, NOW))
    }

    @Test
    fun updateOffNeverDue() {
        assertFalse(isUpdateDue(0L, UpdateInterval.OFF, NOW))
        assertFalse(isUpdateDue(NOW - 30 * DAY, UpdateInterval.OFF, NOW))
    }

    @Test
    fun updateDueOnClockRollback() {
        // 系统时间被往回调：再过一天就「永远差一天」，按该查处理
        assertTrue(isUpdateDue(NOW + DAY, UpdateInterval.DAILY, NOW))
    }

    @Test
    fun launchIntervalChecksOncePerProcess() {
        assertTrue(isUpdateDue(NOW - 1000, UpdateInterval.LAUNCH, NOW, launchAtMs = NOW - 500))
        assertFalse(isUpdateDue(NOW - 1000, UpdateInterval.LAUNCH, NOW, launchAtMs = NOW - 5000))
        assertTrue(isUpdateDue(0L, UpdateInterval.LAUNCH, NOW, launchAtMs = NOW))
    }

    @Test
    fun intervalIdsRoundTrip() {
        UpdateInterval.entries.forEach { assertEquals(it, UpdateInterval.fromId(it.id)) }
        assertEquals(UpdateInterval.DAILY, UpdateInterval.fromId(null))
        assertEquals(UpdateInterval.DAILY, UpdateInterval.fromId("bogus"))
        assertEquals(DEFAULT_UPDATE_INTERVAL, UpdateInterval.DAILY)
        assertTrue(DEFAULT_AUTO_UPDATE)
    }

    /* ------------------- 设置首页更新提示（§2.7 P1-6） ------------------- */

    @Test
    fun homeHintShowsNewVersionWithoutOpeningAbout() {
        val info = UpdateInfo(android = UpdateChannel(current = "0.13.0", latest = "0.14.0", url = null))
        assertEquals("发现新版本 v0.14.0", updateHomeHint(info, "0.13.0", error = null, checking = false))
    }

    @Test
    fun homeHintSaysUpToDateWhenSameVersion() {
        val info = UpdateInfo(android = UpdateChannel(current = "0.14.0", latest = "0.14.0", url = null))
        assertEquals("已是最新", updateHomeHint(info, "0.14.0", error = null, checking = false))
        assertNull(updateHomeHint(null, "0.14.0", error = null, checking = false))
    }

    @Test
    fun homeHintDistinguishesFailureFromUnknown() {
        assertEquals("检查失败", updateHomeHint(null, "0.14.0", error = "断网", checking = false))
        assertEquals("检查中…", updateHomeHint(null, "0.14.0", error = null, checking = true))
        val upstreamDown = UpdateInfo(error = "github 超时")
        assertEquals("无法确认最新版本", updateHomeHint(upstreamDown, "0.14.0", error = null, checking = false))
    }

    @Test
    fun offIntervalIsStillNotDue() {
        // P1-5：`UpdateInterval.OFF -> false` 那一支不可达（前面已提前返回），行为由这里钉住
        assertFalse(isUpdateDue(0L, UpdateInterval.OFF, NOW))
        assertFalse(isUpdateDue(NOW - 30 * DAY, UpdateInterval.OFF, NOW))
    }
}

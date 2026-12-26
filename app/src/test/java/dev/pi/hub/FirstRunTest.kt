package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * dual-client-align-r2 B-23（R-6：android 补首运引导）：首次运行引导判定。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/first-run-guide.json`
 * （`first-run-guide-true` / `-false` / `-dismissed`）；
 * 坏样本：`pending/bad-samples.json#bad-first-run-guide-still-shows`。
 */
class FirstRunTest {

    private fun reach(firstRun: Boolean, port: Int? = 6768) =
        ReachInfo(port = port, firstRun = firstRun, candidates = emptyList())

    @Test
    fun `first-run-guide-true：首次运行给三条引导 + 教程入口`() {
        assertEquals(FirstRunGuide(show = true, lineCount = 3, tutorial = true), firstRunGuide(reach(true)))
    }

    @Test
    fun `first-run-guide-false：非首次运行不弹`() {
        assertEquals(FirstRunGuide(show = false, lineCount = 0, tutorial = false), firstRunGuide(reach(false)))
    }

    @Test
    fun `first-run-guide-dismissed：关闭后不再弹（dismissed=true ⇒ null 语义）`() {
        assertEquals(
            FirstRunGuide(show = false, lineCount = 0, tutorial = false),
            firstRunGuide(reach(true), dismissed = true),
        )
    }

    @Test
    fun `坏样本 bad-first-run-guide-still-shows：firstRun=false 仍弹必须红`() {
        assertFalse(firstRunGuide(reach(false)).show)
        assertFalse(firstRunGuide(reach(false)).tutorial)
    }

    @Test
    fun `reach 缺席不弹（不崩）`() {
        assertEquals(FirstRunGuide(show = false, lineCount = 0, tutorial = false), firstRunGuide(null))
    }
}

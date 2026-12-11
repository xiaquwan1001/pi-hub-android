package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * r12 U-3：生成中不该出现「0 tokens」。
 *
 * 现场：用户截图 2026-12-11 16:32（ELS-AN00）首轮气泡下方写着「生成中 · 0 tokens」，看着像卡死。
 * 根因是计数口径——生成期间 provider 只在最后一个 chunk 给 usage，hub 原样透传，
 * 客户端连续收到 `totalTokens = 0` 的帧（`.pi/plans/r12-inputbar-steer/R-FIRSTTURN-STREAM.md` §3 根因②）。
 * 这里钉住「0/未知 ⇒ 等待首个输出，>0 ⇒ 真数字」。
 */
class GeneratingLabelTest {

    @Test
    fun `零用量不再画 0 tokens`() {
        assertEquals("生成中 · 等待首个输出", generatingLabel(0L))
        assertEquals("生成中 · 等待首个输出", generatingLabel(null))
    }

    @Test
    fun `有真用量才画计数`() {
        assertEquals("生成中 · 75.6k tokens", generatingLabel(75_643L))
        assertEquals("生成中 · 1234 tokens", generatingLabel(1_234L))
    }

    @Test
    fun `任何状态下都不出现 0 tokens 字样`() {
        listOf(null, 0L, 1L, 999L).forEach { n ->
            assertFalse("n=$n", generatingLabel(n).contains("0 tokens"))
        }
    }
}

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
 *
 * dual-client-align-r2 B-25（R-6）：判定已抽到纯文件 `TurnActions.kt#generatingLabel`（返回文案键 +
 * `formatTokens` 计数），文案由渲染层 `Strings.t(key, "tokens" to tokens)` 拼 —— 这里按同一路径拼回
 * 渲染串，保证用户看到的字面不变。
 */
class GeneratingLabelTest {

    /** 与渲染层同一路径：键 + 计数 → 屏幕上的文案。 */
    private fun rendered(totalTokens: Long?): String {
        val label = generatingLabel(GeneratingLabelInput(totalTokens))
        return if (label.tokens != null) Strings.t(label.key, "tokens" to label.tokens) else Strings.t(label.key)
    }

    @Test
    fun `零用量不再画 0 tokens`() {
        assertEquals("生成中 · 等待首个输出", rendered(0L))
        assertEquals("生成中 · 等待首个输出", rendered(null))
        assertEquals("ui.generatingWaiting", generatingLabel(GeneratingLabelInput(0L)).key)
        assertEquals("ui.generatingWaiting", generatingLabel(GeneratingLabelInput(null)).key)
    }

    @Test
    fun `有真用量才画计数`() {
        assertEquals("生成中 · 75.6k tokens", rendered(75_643L))
        assertEquals("生成中 · 1.2k tokens", rendered(1_234L))
        assertEquals("生成中 · 999 tokens", rendered(999L))
        assertEquals(
            GeneratingLabel("ui.generatingTokens", "75.6k"),
            generatingLabel(GeneratingLabelInput(75_643L)),
        )
    }

    @Test
    fun `任何状态下都不出现 0 tokens 字样`() {
        listOf(null, 0L, 1L, 999L).forEach { n ->
            assertFalse("n=$n", rendered(n).contains("0 tokens"))
        }
    }
}

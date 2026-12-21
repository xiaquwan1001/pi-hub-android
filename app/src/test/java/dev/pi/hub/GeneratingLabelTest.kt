package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * B-25（user-todo-20261221-r3 generating-label-simplify）：生成中只保留一个统一状态。
 *
 * 无论是否已收到首个输出 / totalTokens 为 0、null、小值或大值，`TurnActions.kt#generatingLabel`
 * 都恒定返回文案键 `ui.generating`（zh-CN「生成中…」/ en「Generating…」），不再输出等待态键，
 * 不再按 token 数分支，也不画「0 tokens」之类的计数。
 */
class GeneratingLabelTest {

    /** 与渲染层同一路径：单一文案键 → 屏幕上的文案。 */
    private fun rendered(totalTokens: Long?): String {
        val label = generatingLabel(GeneratingLabelInput(totalTokens))
        return Strings.t(label.key)
    }

    @Test
    fun `生成中恒为单一文案不区分首次输出`() {
        assertEquals("生成中…", rendered(0L))
        assertEquals("生成中…", rendered(null))
        assertEquals("生成中…", rendered(999L))
        assertEquals("生成中…", rendered(75_643L))
        assertEquals("ui.generating", generatingLabel(GeneratingLabelInput(0L)).key)
        assertEquals("ui.generating", generatingLabel(GeneratingLabelInput(null)).key)
        assertEquals("ui.generating", generatingLabel(GeneratingLabelInput(999L)).key)
        assertEquals("ui.generating", generatingLabel(GeneratingLabelInput(75_643L)).key)
        assertEquals(GeneratingLabel("ui.generating"), generatingLabel(GeneratingLabelInput(75_643L)))
    }

    @Test
    fun `生成中文案不出现 tokens 与等待字样`() {
        listOf(null, 0L, 1L, 999L, 75_643L).forEach { n ->
            val text = rendered(n)
            assertFalse("n=$n: $text", text.contains("tokens"))
            assertFalse("n=$n: $text", text.contains("等待"))
            assertFalse("n=$n: $text", text.contains("首个"))
            assertEquals("n=$n", "生成中…", text)
        }
        assertNull(generatingLabel(GeneratingLabelInput(0L)).tokens)
        assertNull(generatingLabel(GeneratingLabelInput(75_643L)).tokens)
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-30（U6=A）：代码块复制内容（只给代码原文）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/code-block-copy.json`
 * （`code-block-copy-lang` / `code-block-copy-no-lang`）；
 * 坏样本：`pending/bad-samples.json#bad-code-block-copy-includes-lang`。
 */
class CodeBlockCopyTest {

    @Test
    fun `code-block-copy-lang：带语言标签的块也只复制代码原文`() {
        assertEquals(
            "const a = 1;\nconsole.log(a);",
            codeBlockCopy(lang = "js", code = "const a = 1;\nconsole.log(a);"),
        )
    }

    @Test
    fun `code-block-copy-no-lang：无语言标签同样逐字相等`() {
        assertEquals("plain text", codeBlockCopy(lang = "", code = "plain text"))
    }

    @Test
    fun `坏样本 bad-code-block-copy-includes-lang：含围栏或语言标签必须红`() {
        val copied = codeBlockCopy(lang = "js", code = "const a = 1;")
        assertFalse("不得含 ``` 围栏", copied.contains("```"))
        assertFalse("不得含语言标签", copied.startsWith("js"))
        assertFalse(copied == "```js\nconst a = 1;")
        assertFalse("不得拼行号", copied.contains("1\t"))
    }

    @Test
    fun `空代码块复制空串（不崩不出乱码）`() {
        assertEquals("", codeBlockCopy(lang = "js", code = ""))
        assertEquals("", codeBlockCopy())
    }

    @Test
    fun `复制成功提示 1500ms（与 web 同值）`() {
        assertEquals(1500L, CODE_COPY_HINT_MS)
        assertTrue(CODE_COPY_HINT_MS > 0L)
    }
}

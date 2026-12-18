package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `parseMarkdown` 的 acceptance-report 隐藏规则（与 web `markdown.js` 同口径）：
 * 子代理 acceptance 模式的 ```acceptance-report 报告块是流水线元数据，不得暴露给用户；
 * 普通代码块照常渲染；未闭合围栏不得吞掉后文。
 */
class MarkdownTest {

    private val payload = """{"acceptanceReport":{"passed":true,"note":"secret-json-payload"}}"""

    private fun textOf(blocks: List<MdBlock>): String = blocks.joinToString("\n") { block ->
        when (block) {
            is MdBlock.Code -> "CODE:${block.lang}:${block.code}"
            is MdBlock.Para -> "PARA:${block.text}"
            is MdBlock.Heading -> "H:${block.text}"
            is MdBlock.Bullet -> "B:${block.text}"
            is MdBlock.Quote -> "Q:${block.text}"
            is MdBlock.Table -> "T:${block.header.joinToString("|")}"
            MdBlock.Rule -> "RULE"
        }
    }

    @Test
    fun plainJsonCodeBlockIsStillRendered() {
        val blocks = parseMarkdown(listOf("```json", payload, "```").joinToString("\n"))
        val code = blocks.single() as MdBlock.Code
        assertTrue(code.lang == "json")
        assertTrue(code.code.contains("secret-json-payload"))
    }

    @Test
    fun lowercaseAcceptanceReportBlockIsHidden() {
        val blocks = parseMarkdown(
            listOf("验收完成，正文保留。", "", "```acceptance-report", payload, "```", "", "后文保留").joinToString("\n")
        )
        val text = textOf(blocks)
        assertTrue(text.contains("PARA:验收完成，正文保留。"))
        assertTrue(text.contains("PARA:后文保留"))
        assertFalse(text.contains("CODE:"))
        assertFalse(text.contains("acceptance-report"))
        assertFalse(text.contains("secret-json-payload"))
    }

    @Test
    fun uppercaseAndWhitespaceInfoStringIsHidden() {
        val blocks = parseMarkdown(listOf("```  ACCEPTANCE-REPORT  ", payload, "```").joinToString("\n"))
        val text = textOf(blocks)
        assertFalse(text.contains("CODE:"))
        assertFalse(text.contains("ACCEPTANCE-REPORT"))
        assertFalse(text.contains("secret-json-payload"))
    }

    @Test
    fun unclosedAcceptanceReportFenceDoesNotSwallowFollowingText() {
        val blocks = parseMarkdown(listOf("```acceptance-report", payload, "", "后文不被吞").joinToString("\n"))
        val text = textOf(blocks)
        assertTrue(text.contains("后文不被吞"))
        assertTrue(text.contains("CODE:"))
    }
}

package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** TTS 分块纯函数（与旧端 Tts.kt#chunk 同口径），覆盖句末切分/超长兜底/空文本。 */
class TtsChunkTest {

    @Test
    fun `短文本单块且 trim`() {
        assertEquals(listOf("你好。"), chunkTtsText("  你好。 "))
        assertEquals(emptyList<String>(), chunkTtsText("   \n\t "))
    }

    @Test
    fun `超长文本按句末切分且每块不超上限`() {
        val text = "甲".repeat(20) + "。" + "乙".repeat(20) + "。"
        val chunks = chunkTtsText(text, max = 25)
        assertEquals(2, chunks.size)
        assertTrue(chunks.all { it.length <= 25 })
        assertEquals(text, chunks.joinToString(""))
    }

    @Test
    fun `无标点时按空格切，仍无则硬切（沿用旧端 cut+1 上限）`() {
        val wordy = "one two three four five".repeat(4)
        val chunks = chunkTtsText(wordy, max = 15)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 15 })
        val hard = "x".repeat(50)
        val hardChunks = chunkTtsText(hard, max = 10)
        assertEquals(5, hardChunks.size)
        assertTrue(hardChunks.all { it.length <= 11 })
        assertEquals(hard, hardChunks.joinToString(""))
    }
}

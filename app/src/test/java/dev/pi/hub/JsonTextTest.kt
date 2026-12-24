package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 审计 02 §4.2 A4 去重：行式键值转义与 JSON 字符串字面量转义收敛到 `JsonText.kt`。
 * 每格都带阴性控制：旧实现漏转义字符的坏样本必须与好样本分道。
 */
class JsonTextTest {

    @Test
    fun `行式字段转义换行制表回车反斜杠且可逆`() {
        val raw = "a\\b\nc\td\re"
        val escaped = escapeLineField(raw)
        assertEquals("a\\\\b\\nc\\td\\re", escaped)
        assertEquals(raw, unescapeLineField(escaped))
    }

    @Test
    fun `行式字段未知转义退化为去掉反斜杠`() {
        assertEquals("x", unescapeLineField("\\x"))
        assertEquals("a\\", unescapeLineField("a\\"))
        assertEquals("", unescapeLineField(""))
    }

    @Test
    fun `阴性控制_行式字段漏转义换行会破坏单行编码`() {
        val raw = "line1\nline2"
        val good = escapeLineField(raw)
        val bad = raw // 坏样本：不转义直接拼进行式编码
        assertTrue("好样本必须不含裸换行", !good.contains('\n'))
        assertNotEquals("坏样本必须与好样本分道", good, bad)
    }

    @Test
    fun `JSON 字符串字面量含引号且控制字符写成 uXXXX`() {
        assertEquals("\"a\\\"b\\\\c\\n\\r\\td\"", jsonString("a\"b\\c\n\r\td"))
        assertEquals("\"\\u0001\\u001f\"", jsonString("\u0001\u001f"))
        assertEquals("\"\"", jsonString(""))
    }

    @Test
    fun `阴性控制_JSON 字符串漏转义引号会破坏数组元素`() {
        val raw = "say \"hi\""
        val good = jsonString(raw)
        val bad = "\"$raw\"" // 坏样本：只包引号不转义内部引号
        assertTrue("好样本应把内部引号转义", good.contains("\\\""))
        assertNotEquals("坏样本必须与好样本分道", good, bad)
    }

    @Test
    fun `序列化入口复用同一份转义`() {
        assertEquals("[\"a\\\"b\"]", serializePinned(listOf("a\"b")))
        assertTrue(serializeWorkspaceGroups(listOf(WorkspaceGroupEntry("g", "n\"1", listOf("p\\q")))).contains("\"n\\\"1\""))
        assertTrue(serializeWorkspaceGroups(listOf(WorkspaceGroupEntry("g", "n", listOf("p\\q")))).contains("\"p\\\\q\""))
    }
}

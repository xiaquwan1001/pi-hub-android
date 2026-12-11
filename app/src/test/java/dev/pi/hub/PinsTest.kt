package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * pin-reorder-r1 的纯函数矩阵（`Pins.kt`）：固定置顶 / 有序移动 / 幂等开关 / Prefs JSON 解析。
 * 不碰 Android（org.json 在 JVM 单测里是桩，所以 Pins.kt 自带最小扫描器）。
 */
class PinsTest {

    // ---------- movePinned ----------

    @Test
    fun `move 0 到 n 挪到末尾`() {
        assertEquals(listOf("b", "c", "a"), movePinned(listOf("a", "b", "c"), 0, 2))
    }

    @Test
    fun `move n 到 0 挪到开头`() {
        assertEquals(listOf("c", "a", "b"), movePinned(listOf("a", "b", "c"), 2, 0))
    }

    @Test
    fun `move 同位置原样返回`() {
        val list = listOf("a", "b", "c")
        assertEquals(list, movePinned(list, 1, 1))
    }

    @Test
    fun `move 越界原样返回`() {
        val list = listOf("a", "b", "c")
        assertEquals(list, movePinned(list, 3, 0))
        assertEquals(list, movePinned(list, 0, 3))
        assertEquals(list, movePinned(list, -1, 0))
        assertEquals(list, movePinned(list, 0, -1))
    }

    @Test
    fun `move 不存在 id 原样返回`() {
        // 拖拽侧拿到的是 id；id 不在 pins 里时 indexOf = -1，必须原样返回（不崩、不吞第一项）。
        val list = listOf("a", "b")
        assertEquals(list, movePinned(list, list.indexOf("zzz"), 0))
    }

    @Test
    fun `move 空表原样返回`() {
        assertEquals(emptyList<String>(), movePinned(emptyList(), 0, 0))
        assertEquals(emptyList<String>(), movePinned(emptyList(), 0, 5))
    }

    @Test
    fun `move 不改入参`() {
        val list = listOf("a", "b", "c")
        movePinned(list, 0, 2)
        assertEquals(listOf("a", "b", "c"), list)
    }

    // ---------- pinnedFirst ----------

    @Test
    fun `pinnedFirst 按 pins 顺序置顶`() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(
            listOf("c", "a", "b", "d"),
            pinnedFirst(items, listOf("c", "a")) { it },
        )
    }

    @Test
    fun `pinnedFirst 未固定保持输入顺序`() {
        val items = listOf("x", "y", "z")
        assertEquals(items, pinnedFirst(items, listOf("a", "b")) { it })
    }

    @Test
    fun `pinnedFirst 空 pins 原样返回`() {
        val items = listOf("a", "b")
        assertEquals(items, pinnedFirst(items, emptyList()) { it })
        assertEquals(items, pinnedFirst(items, listOf("", " ")) { it })
    }

    @Test
    fun `pinnedFirst 已有顺序稳定不重排`() {
        val items = listOf("a", "b", "c")
        assertEquals(items, pinnedFirst(items, listOf("a", "b", "c")) { it })
    }

    @Test
    fun `pinnedFirst 不丢不重条目`() {
        val items = listOf("a", "b", "c", "d", "e")
        val out = pinnedFirst(items, listOf("e", "zzz", "b")) { it }
        assertEquals(items.size, out.size)
        assertEquals(items.toSet(), out.toSet())
        assertEquals(listOf("e", "b"), out.take(2))
    }

    // ---------- togglePinned ----------

    @Test
    fun `togglePinned 新固定追加到末尾`() {
        assertEquals(listOf("a", "b"), togglePinned(listOf("a"), "b"))
        assertEquals(listOf("b"), togglePinned(emptyList(), "b"))
    }

    @Test
    fun `togglePinned 再点一次取消`() {
        assertEquals(listOf("a", "c"), togglePinned(listOf("a", "b", "c"), "b"))
    }

    @Test
    fun `togglePinned 幂等往返`() {
        val once = togglePinned(emptyList(), "x")
        val twice = togglePinned(once, "x")
        assertEquals(listOf("x"), once)
        assertEquals(emptyList<String>(), twice)
        assertEquals(once, togglePinned(twice, "x"))
    }

    @Test
    fun `togglePinned 空 id 不改表`() {
        val list = listOf("a")
        assertEquals(list, togglePinned(list, ""))
        assertEquals(list, togglePinned(list, "  "))
    }

    // ---------- parsePinned ----------

    @Test
    fun `parsePinned 正常 JSON 数组保序`() {
        assertEquals(listOf("a", "b", "c"), parsePinned("""["a","b","c"]"""))
        assertEquals(listOf("a", "b"), parsePinned(""" [ "a" , "b" ] """))
        assertEquals(emptyList<String>(), parsePinned("[]"))
        assertEquals(emptyList<String>(), parsePinned(" [ ] "))
    }

    @Test
    fun `parsePinned 坏值返回空表`() {
        assertEquals(emptyList<String>(), parsePinned(null))
        assertEquals(emptyList<String>(), parsePinned(""))
        assertEquals(emptyList<String>(), parsePinned("   "))
        assertEquals(emptyList<String>(), parsePinned("null"))
        assertEquals(emptyList<String>(), parsePinned("a,b"))
        assertEquals(emptyList<String>(), parsePinned("""{"a":1}"""))
        assertEquals(emptyList<String>(), parsePinned("""[1,2]"""))
        assertEquals(emptyList<String>(), parsePinned("[\"a\",\"b")) // 缺 ]
        assertEquals(emptyList<String>(), parsePinned("[\"a\",]"))   // 尾随逗号
    }

    @Test
    fun `parsePinned 去重保首次出现顺序`() {
        assertEquals(listOf("b", "a"), parsePinned("""["b","a","b","a"]"""))
    }

    @Test
    fun `parsePinned 转义还原`() {
        assertEquals(listOf("""a"b"""), parsePinned("""["a\"b"]"""))
        assertEquals(listOf("""a\b"""), parsePinned("""["a\\b"]"""))
        assertEquals(listOf("a\nb"), parsePinned("""["a\nb"]"""))
        assertEquals(listOf("a/b"), parsePinned("""["a\/b"]"""))
        assertEquals(listOf("\u4f60"), parsePinned("""["\u4f60"]"""))
    }

    // ---------- serializePinned（写回 Prefs 的唯一出口） ----------

    @Test
    fun `serializePinned 与 parsePinned 往返一致`() {
        val list = listOf("a", "b/c", """d"e""", "f\\g")
        assertEquals(list, parsePinned(serializePinned(list)))
        assertEquals("[]", serializePinned(emptyList()))
    }

    @Test
    fun `serializePinned 去重保序`() {
        assertEquals("""["a","b"]""", serializePinned(listOf("a", "b", "a")))
    }

    // ---------- REORDER_GESTURE_ENABLED（P-3③：本轮不出拖拽手势） ----------

    @Test
    fun `拖拽手势开关本轮关闭`() {
        assertFalse(REORDER_GESTURE_ENABLED)
        // 前置已就位：顺序即展示顺序，移动只走 movePinned。
        assertTrue(movePinned(listOf("a", "b", "c"), 2, 0).first() == "c")
    }
}

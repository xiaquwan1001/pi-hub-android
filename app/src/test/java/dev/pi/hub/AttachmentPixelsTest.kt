package dev.pi.hub

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * L-A（suite-followup-r1）：`AttachmentPixels.kt` 纯函数单测。
 * - [readBounded]：小于/等于上限通过，超限立刻抛 IOException 且不把整份流读完；
 * - [exifOrientationTransform]：覆盖 EXIF 方向 1..8 与未知值。
 */
class AttachmentPixelsTest {

    private class TrackingInputStream(data: ByteArray) : InputStream() {
        private val inner = ByteArrayInputStream(data)
        var bytesRead = 0L
            private set

        override fun read(): Int {
            val b = inner.read()
            if (b >= 0) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = inner.read(b, off, len)
            if (n > 0) bytesRead += n
            return n
        }
    }

    @Test
    fun `readBounded 小于上限原样返回`() {
        val data = ByteArray(100) { it.toByte() }
        assertArrayEquals(data, readBounded(ByteArrayInputStream(data), max = 101L))
    }

    @Test
    fun `readBounded 恰好等于上限通过`() {
        val data = ByteArray(100) { (it * 3).toByte() }
        assertArrayEquals(data, readBounded(ByteArrayInputStream(data), max = 100L))
    }

    @Test
    fun `readBounded 超限立刻抛 IOException 且文案以「文件超过」开头`() {
        val bytes = ByteArray(101)
        val err = assertThrows(IOException::class.java) {
            readBounded(ByteArrayInputStream(bytes), max = 100L)
        }
        assertTrue("超限错误应说文件超过：${err.message}", err.message.orEmpty().startsWith("文件超过"))
    }

    @Test
    fun `readBounded 超限不把整份流先读进内存`() {
        // 1 MB 的流 + 上限 16 字节：流式实现读满第一块（64 KB）判超即停；
        // 先全读再判的实现在这里会把 1 MB 全吃掉 ⇒ 断言红（阴性控制）。
        val data = ByteArray(1024 * 1024)
        val stream = TrackingInputStream(data)
        assertThrows(IOException::class.java) {
            readBounded(stream, max = 16L)
        }
        assertTrue(
            "超限后实际读取 ${stream.bytesRead} 字节（> 一块 ${BOUNDED_READ_CHUNK_BYTES}，像先全读再判）",
            stream.bytesRead <= BOUNDED_READ_CHUNK_BYTES,
        )
        assertTrue("绝不能读完整份流", stream.bytesRead < data.size)
    }

    @Test
    fun `readBounded 空流返回空数组`() {
        assertArrayEquals(ByteArray(0), readBounded(ByteArrayInputStream(ByteArray(0)), max = 0L))
    }

    @Test
    fun `exifOrientationTransform 覆盖 1 到 8`() {
        // 1 = 正常（不变换）
        assertEquals(ExifOrientationTransform(0, false, false), exifOrientationTransform(1))
        // 2 = 水平镜像
        assertEquals(ExifOrientationTransform(0, true, false), exifOrientationTransform(2))
        // 3 = 旋转 180°
        assertEquals(ExifOrientationTransform(180, false, false), exifOrientationTransform(3))
        // 4 = 垂直镜像
        assertEquals(ExifOrientationTransform(0, false, true), exifOrientationTransform(4))
        // 5 = 转置：水平镜像后顺时针 270°
        assertEquals(ExifOrientationTransform(270, true, false), exifOrientationTransform(5))
        // 6 = 顺时针 90°
        assertEquals(ExifOrientationTransform(90, false, false), exifOrientationTransform(6))
        // 7 = 反转置：水平镜像后顺时针 90°
        assertEquals(ExifOrientationTransform(90, true, false), exifOrientationTransform(7))
        // 8 = 顺时针 270°
        assertEquals(ExifOrientationTransform(270, false, false), exifOrientationTransform(8))
    }

    @Test
    fun `exifOrientationTransform 未知方向回落不变换`() {
        val identity = ExifOrientationTransform(0, false, false)
        assertTrue(identity.isIdentity)
        assertEquals(identity, exifOrientationTransform(0))
        assertEquals(identity, exifOrientationTransform(9))
        assertEquals(identity, exifOrientationTransform(-1))
        assertEquals(identity, exifOrientationTransform(999))
        assertFalse(exifOrientationTransform(6).isIdentity)
    }
}

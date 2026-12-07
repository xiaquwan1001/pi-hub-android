package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/** cwd 归一化（F-1）：同一目录的不同写法必须落成同一个分组 key。 */
class WorkspacePathsTest {

    @Test
    fun `尾斜杠与重复斜杠合并`() {
        assertEquals("/work/a", normalizeCwd("/work/a/"))
        assertEquals("/work/a", normalizeCwd("//work//a"))
        assertEquals("/work/a", normalizeCwd("  /work/a  "))
    }

    @Test
    fun `点与点点按 POSIX 折叠`() {
        assertEquals("/work/a", normalizeCwd("/work/./a"))
        assertEquals("/work/a", normalizeCwd("/work/b/../a"))
        assertEquals("/a", normalizeCwd("/../a"))
        assertEquals("/", normalizeCwd("/"))
        assertEquals("/", normalizeCwd("/.."))
    }

    @Test
    fun `空与空白返回空串（不编造工作区）`() {
        assertEquals("", normalizeCwd(null))
        assertEquals("", normalizeCwd(""))
        assertEquals("", normalizeCwd("   "))
    }

    @Test
    fun `不展开波浪号（那是 resolveHomePath 的职责）`() {
        assertEquals("~/work", normalizeCwd("~/work/"))
    }

    @Test
    fun `相对路径折叠但保持相对`() {
        assertEquals("a/b", normalizeCwd("a//b/"))
        assertEquals(".", normalizeCwd("./"))
        assertEquals("a", normalizeCwd("a/b/.."))
    }

    @Test
    fun `幂等`() {
        val once = normalizeCwd("/work/x/../y/")
        assertEquals(once, normalizeCwd(once))
    }
}

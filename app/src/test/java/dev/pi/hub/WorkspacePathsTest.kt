package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** cwd 归一化（F-1）：同一目录的不同写法必须落成同一个分组 key。 */
class WorkspacePathsTest {

    @Test
    fun `尾斜杠与重复斜杠合并`() {
        assertEquals("/work/a", normalizeCwd("/work/a/"))
        assertEquals("/work/a", normalizeCwd("//work//a"))
        // 与 web `normalizeWorkspacePath` / 服务端 `src/workspaces.mjs` 同口径：不做 trim（夹具 search-path-*）
        assertEquals("  /work/a  ", normalizeCwd("  /work/a  "))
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
    fun `空串返回空串（空白按相对段保留，与 web server 同口径）`() {
        assertEquals("", normalizeCwd(null))
        assertEquals("", normalizeCwd(""))
        assertEquals("   ", normalizeCwd("   "))
    }

    @Test
    fun `不展开波浪号（那是 resolveHomePath 的职责）`() {
        assertEquals("~/work", normalizeCwd("~/work/"))
    }

    @Test
    fun `相对路径折叠但保持相对（前导点点保留，单点斜杠折成空串）`() {
        assertEquals("a/b", normalizeCwd("a//b/"))
        assertEquals("", normalizeCwd("./"))
        assertEquals("w", normalizeCwd("./w"))
        assertEquals("a", normalizeCwd("a/b/.."))
        assertEquals("../w", normalizeCwd("../w"))
        assertEquals("../b", normalizeCwd("a/../../b"))
        assertEquals("/w", normalizeCwd("/../w"))
    }

    @Test
    fun `幂等`() {
        val once = normalizeCwd("/work/x/../y/")
        assertEquals(once, normalizeCwd(once))
    }

    @Test
    fun `别台 home 路径识别：换机器或用户名变化后的缓存不再当成当前工作区`() {
        val home = "/home/xuqianhui1001"
        assertTrue(isForeignHomePath("/home/xuqianhui/Median", home))
        assertTrue(isForeignHomePath("/Users/olduser/proj", home))
        assertFalse(isForeignHomePath("/home/xuqianhui1001/Median", home))
        assertFalse(isForeignHomePath("/srv/data", home))
        assertFalse(isForeignHomePath("~/Median", home))
        assertFalse(isForeignHomePath("/home/xuqianhui/Median", null))
        assertEquals(
            listOf("/home/xuqianhui1001/Median", "/srv/data", "~/keep"),
            pruneForeignHomePaths(
                listOf("/home/xuqianhui/Median", "/home/xuqianhui1001/Median", "/srv/data", "~/keep"),
                home,
            ),
        )
    }

    @Test
    fun `分组与集合同口径裁剪别台 home 路径，空组保留`() {
        val home = "/home/new"
        val groups = pruneForeignHomeGroups(
            listOf(
                WorkspaceGroupEntry("g1", "旧机器", listOf("/home/old/a")),
                WorkspaceGroupEntry("g2", "混合", listOf("/home/old/b", "/home/new/b")),
            ),
            home,
        )
        assertEquals(listOf(WorkspaceGroupEntry("g1", "旧机器", emptyList()), WorkspaceGroupEntry("g2", "混合", listOf("/home/new/b"))), groups)
        assertEquals(setOf("/home/new/a"), pruneForeignHomeSet(setOf("/home/old/a", "/home/new/a"), home))
    }

    @Test
    fun `单选文件夹选择器起步路径：绝对路径优先，空或相对回落 home`() {
        val home = "/home/xuqianhui1001"
        assertEquals("/home/xuqianhui1001/项目", folderPickerStartPath("/home/xuqianhui1001/项目", home))
        assertEquals("/home/xuqianhui1001", folderPickerStartPath("", home))
        assertEquals("/home/xuqianhui1001/项目", folderPickerStartPath("~/项目", home))
        assertEquals("/", folderPickerStartPath("", null))
    }
}

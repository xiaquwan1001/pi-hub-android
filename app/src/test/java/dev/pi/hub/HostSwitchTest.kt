package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 切主机时「主机派生字段必须归零」的源码门（v0.27.2 回归：切主机后抽屉还挂着上一台的会话行）。
 *
 * 阳性样本 = 仓库里真实的 `ViewModel.kt#selectHost`；阴性样本 = 删掉一条归零的同一个文件。
 * 这里刻意读源码而不是跑 ViewModel：前者能在 JVM 单测里跑，后者要 Android 运行时。
 */
class HostSwitchTest {
    /** 从 Gradle 单测的工作目录（模块目录 `app/` 或仓库根）往上找到 `ViewModel.kt`。 */
    private fun viewModelSource(): String {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (rel in listOf(
                "app/src/main/java/dev/pi/hub/ViewModel.kt",
                "src/main/java/dev/pi/hub/ViewModel.kt",
            )) {
                val f = File(d, rel)
                if (f.isFile) return f.readText()
            }
            dir = d.parentFile
        }
        error("找不到 ViewModel.kt（工作目录=${File("").absolutePath}）")
    }

    @Test
    fun `selectHost 归零全部主机派生字段`() {
        val missing = missingHostScopedResets(viewModelSource())
        assertEquals("selectHost 漏了这些归零：$missing", emptyList<String>(), missing)
    }

    @Test
    fun `阴性控制：删掉一条归零必须报出来`() {
        // 逐个字段做一次「删掉就必红」，证明清单不是空转（不是只看函数在不在）。
        HOST_SCOPED_RESETS.forEach { entry ->
            val broken = viewModelSource().replace(entry, "")
            val missing = missingHostScopedResets(broken)
            assertTrue(
                "删掉 `$entry` 后没有判红（missing=$missing），说明这条判据没有判别力",
                missing.contains(entry),
            )
        }
    }

    @Test
    fun `找不到 selectHost 时整张清单都算缺`() {
        assertEquals("整张清单都算缺", HOST_SCOPED_RESETS, missingHostScopedResets("// 没有 selectHost 的文件"))
        assertNull("找不到函数必须返回 null", selectHostBody("// 没有 selectHost 的文件"))
    }

    @Test
    fun `函数体切片只覆盖 selectHost（邻函数里的归零不算数）`() {
        val source = viewModelSource()
        val body = selectHostBody(source) ?: error("selectHost 切片失败")
        assertTrue("切片起点不对", body.contains("fun selectHost("))
        // 右侧边界：切片里不能包含下一个顶层成员（紧邻的是 refreshModels）。
        assertFalse("切片越界吃到了 refreshModels", body.contains("fun refreshModels("))
    }
}

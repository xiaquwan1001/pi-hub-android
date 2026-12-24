package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置首页主机卡片「已配对 / 未配对」回归门（2026-12-23 v0.64.0 回归）：
 * - 纯函数 [hostPairedAtMap]：每台主机按自己的 hostId 取 `pairedAt.<id>`（多主机不串台、0 = 未配对）；
 * - `ViewModel.openSettings` 进设置首页、以及所有会改配对态/建档路径都必须调用 `refreshHostsMeta()`，
 *   否则 `UiState.hostPairedAt` 保持空表 ⇒ `SettingsHostSwitcher` 全员显示「未配对」。
 * 判据只认去掉注释后的代码调用：删掉调用或只留注释都必红。
 */
class HostPairedBadgeTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun mainSource(name: String): String =
        repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    /** 取类内 4 空格缩进的 `fun <name>(` 方法体（到同缩进的 `}` 行，与 check-ui.sh 的 awk 口径一致）。 */
    private fun methodBody(source: String, name: String): String {
        val lines = source.lines()
        val start = lines.indexOfFirst {
            Regex("""^    (private |internal |public )?(suspend )?fun $name\(""").containsMatchIn(it)
        }
        require(start >= 0) { "找不到方法 $name" }
        val end = (start + 1 until lines.size).firstOrNull { lines[it] == "    }" }
            ?: error("$name 方法体未闭合")
        return lines.subList(start, end + 1).joinToString("\n")
    }

    /** 去注释（行注释 + 块注释）后是否还有真正的 `refreshHostsMeta()` 调用。 */
    private fun callsRefreshHostsMeta(body: String): Boolean {
        val code = body
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { it.substringBefore("//") }
        return Regex("""\brefreshHostsMeta\(\)""").containsMatchIn(code)
    }

    @Test
    fun `hostPairedAtMap 每台主机按自己的 hostId 取 pairedAt`() {
        val hosts = listOf(
            HostProfile("pc", "pc", "http://pc:6768"),
            HostProfile("elden", "elden", "http://elden:6768"),
        )
        val stored = mapOf("pc" to 0L, "elden" to 1735_000_000_000L)
        val table = hostPairedAtMap(hosts) { id -> stored[id] ?: 0L }
        assertEquals(setOf("pc", "elden"), table.keys)
        assertEquals(0L, table["pc"])
        assertEquals(1735_000_000_000L, table["elden"])
        // 阴控：把激活主机（elden）的 pairedAt 盖章给所有主机（或只存单值）必被检出。
        val flattened = hosts.associate { it.id to stored.getValue("elden") }
        assertNotEquals(table, flattened)
    }

    @Test
    fun `hostPairedAtMap 每次重算都读 prefs 最新值而非沿用旧表`() {
        val hosts = listOf(HostProfile("default", "default", "http://x:6768"))
        var stored = 0L
        assertEquals(0L, hostPairedAtMap(hosts) { stored }["default"])
        stored = 555L
        assertEquals(555L, hostPairedAtMap(hosts) { stored }["default"])
    }

    @Test
    fun `进设置首页与所有改配对态路径都调用 refreshHostsMeta`() {
        val vm = mainSource("ViewModel.kt")
        val required = listOf(
            "openSettings",
            "openSettingsSection",
            "openHostSettings",
            "saveConfig",
            "completePairing",
            "unpairLocal",
            "completePairingFor",
            "unpairFor",
            "upsertHost",
        )
        for (name in required) {
            val body = methodBody(vm, name)
            assertTrue(
                "$name 没有调用 refreshHostsMeta()（设置页主机卡片会显示陈旧/未配对）",
                callsRefreshHostsMeta(body),
            )
            // 阴控 1：删掉调用后谓词必红（证明判据真在检查调用点）
            val removed = body.replace("refreshHostsMeta()", "")
            assertFalse("$name 删掉 refreshHostsMeta() 后仍判过（门假绿）", callsRefreshHostsMeta(removed))
            // 阴控 2：注释掉调用不算（不能只被注释满足）
            val commented = body.replace("refreshHostsMeta()", "/* refreshHostsMeta() */")
            assertFalse("$name 注释掉 refreshHostsMeta() 后仍判过（门假绿）", callsRefreshHostsMeta(commented))
        }
    }
}

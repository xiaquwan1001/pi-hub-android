package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r11 lane H1：工作区的「本机归属」（双主机串台）。
 *
 * 覆盖两件结构性修复 + 一层兜底：
 * 1. prefs 的 `workspaces` / `knownCwds` / `hiddenWorkspaces` 按主机分域（`.<hostId>`，单主机回落 legacy）；
 * 2. `orderWorkspaces` 的反向校验（[reverseWorkspaceCheck]）只在「本机有可信证据面」时裁弱证据；
 * 3. 反向校验本身是纯函数，矩阵见下。
 *
 * 阴性控制（实测见 `.pi/plans/dispatch-r11/H1.md`）：
 * a) 去掉 `reverseWorkspaceCheck` 的可信证据面守卫（serverOk=false 也裁）⇒ `serverOk=false` 用例红；
 * b) 把 custom 一起裁 ⇒ `custom` 用例红；
 * c) prefs 键改回全局（`p.getString("workspaces")`）⇒ 源码断言红。
 */
class WorkspaceHostScopeTest {

    private fun session(cwd: String, updatedAt: String) = SessionItem(
        id = "s-$cwd-$updatedAt",
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = updatedAt,
        createdAt = updatedAt,
        live = false,
        status = null,
    )

    private fun paths(list: List<Workspace>) = list.map { it.path }

    // ---------- ①② 反向校验的可信证据面守卫 ----------

    @Test
    fun `serverOk=false 时别机的弱证据一律不裁（老服务端 404 与真没有工作区长得一样）`() {
        val order = orderWorkspaces(
            sessions = listOf(session("/host-b/work", "2026-12-14T10:00:00Z")),
            saved = emptyList(),
            // 上一台主机（A）写进的 knownCwds 残留：本机（B）既没这个会话，也没这个工作区
            knownCwds = listOf("/host-a/old"),
            active = "/host-b/work",
            hidden = emptySet(),
            serverWorkspacesSupported = false,
        )
        assertEquals(listOf("/host-b/work", "/host-a/old"), paths(order))
    }

    @Test
    fun `serverOk=true 且本机有证据时裁掉别机的弱证据`() {
        val order = orderWorkspaces(
            sessions = listOf(session("/host-b/work", "2026-12-14T10:00:00Z")),
            saved = emptyList(),
            knownCwds = listOf("/host-a/old"),
            active = "/host-b/work",
            hidden = emptySet(),
            serverWorkspacesSupported = true,
        )
        assertEquals(listOf("/host-b/work"), paths(order))
    }

    @Test
    fun `serverOk=true 但本机没有可信证据面时不裁`() {
        // 刚切过去、列表还没回来（sessions 空）+ 服务端工作区为空：证据面不可信 ⇒ 宁可多显示。
        val order = orderWorkspaces(
            sessions = emptyList(),
            saved = emptyList(),
            knownCwds = listOf("/host-a/old"),
            active = "",
            hidden = emptySet(),
            serverWorkspacesSupported = true,
        )
        assertEquals(listOf("/host-a/old"), paths(order))
    }

    @Test
    fun `服务端工作区本身就是可信证据面（没有本机会话也能裁）`() {
        val order = orderWorkspaces(
            sessions = emptyList(),
            saved = emptyList(),
            knownCwds = listOf("/host-a/old"),
            active = "",
            hidden = emptySet(),
            serverCwds = listOf("/host-b/remote"),
            serverWorkspacesSupported = true,
        )
        assertEquals(listOf("/host-b/remote"), paths(order))
    }

    @Test
    fun `serverOk=true 时 activeCwd 不参与裁剪`() {
        // activeCwd 已按主机分域（Api.activeCwd），永远保留：它是「当前正在用的目录」。
        val order = orderWorkspaces(
            sessions = listOf(session("/host-b/work", "2026-12-14T10:00:00Z")),
            saved = emptyList(),
            knownCwds = listOf("/host-a/old"),
            active = "/host-b/active-only",
            hidden = emptySet(),
            serverWorkspacesSupported = true,
        )
        assertEquals(listOf("/host-b/work", "/host-b/active-only"), paths(order))
    }

    // ---------- ③ custom 一律不裁 ----------

    @Test
    fun `custom 保存项没有会话也不裁（用户手建、还没来得及聊）`() {
        val order = orderWorkspaces(
            sessions = listOf(session("/host-b/work", "2026-12-14T10:00:00Z")),
            saved = listOf("/host-b/fresh"),
            knownCwds = listOf("/host-a/old"),
            active = "/host-b/work",
            hidden = emptySet(),
            serverWorkspacesSupported = true,
        )
        assertEquals(listOf("/host-b/work", "/host-b/fresh"), paths(order))
        assertTrue("保存项必须是 custom", order.first { it.path == "/host-b/fresh" }.custom)
    }

    // ---------- ④ prefs 键分域 + legacy 回落口径 ----------

    @Test
    fun `shouldReadLegacy 只在单主机且本机键缺失时回落`() {
        assertTrue("单主机 + 本机键缺失 ⇒ 回落 legacy", PrefsKeys.shouldReadLegacy("host-b", true, 1))
        assertFalse("双主机 ⇒ 不回落（legacy 属于旧单主机时代那台）", PrefsKeys.shouldReadLegacy("host-b", true, 2))
        assertFalse("本机键存在（哪怕是空值）⇒ 不回落", PrefsKeys.shouldReadLegacy("host-b", false, 1))
        assertFalse("没有主机 ⇒ scoped 键就是 legacy 键，不需要回落", PrefsKeys.shouldReadLegacy(null, true, 0))
    }

    @Test
    fun `三个工作区键都带 hostId 后缀`() {
        for (base in listOf("workspaces", "knownCwds", "hiddenWorkspaces")) {
            assertEquals("$base.host-b", PrefsKeys.scoped(base, "host-b"))
        }
        // 没有主机时仍是 legacy 键本身（单机升级/首装不产生第二份键）
        assertEquals("workspaces", PrefsKeys.scoped("workspaces", null))
    }

    // ---------- ⑤ 源码断言：prefs 读写点走分域 helper ----------

    private fun apiSource(): String = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
    private fun viewModelSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
    private fun hostPrefsSource(): String = repoFile("app/src/main/java/dev/pi/hub/HostPrefs.kt").readText()

    /** 从 Gradle 单测的工作目录（模块目录 `app/` 或仓库根）往上找仓库内文件（同 HostSwitchTest 的做法）。 */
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

    @Test
    fun `三个 setter 只落 hostId 分域键，getter 走带 legacy 回落的 helper`() {
        val source = apiSource()
        for (base in listOf("workspaces", "knownCwds", "hiddenWorkspaces")) {
            assertTrue(
                "Api.kt 的 $base setter 没有走 identityKey(\"$base\")（键改回全局 ⇒ 双主机继续串台）",
                source.contains("identityKey(\"$base\")"),
            )
            assertFalse(
                "Api.kt 里还有 $base 的全局写点（putString/putStringSet 直写 legacy 键）",
                source.contains("putString(\"$base\"") || source.contains("putStringSet(\"$base\""),
            )
            assertFalse(
                "Api.kt 里还有 $base 的全局读点（p.getString/p.getStringSet 直读 legacy 键）",
                source.contains("p.getString(\"$base\"") || source.contains("p.getStringSet(\"$base\""),
            )
        }
        // 读侧 helper 委托到统一落点 HostPrefs.kt（user-todo-20261222 R6 收口）：Api.kt 里只剩薄委托。
        assertTrue(
            "scopedLines 没委托给 HostScopedPrefs（按主机分域的唯一落点丢了）",
            source.contains("private fun scopedLines(base: String): List<String> = scoped.lines(base)"),
        )
        assertTrue(
            "scopedPathSet 没委托给 HostScopedPrefs",
            source.contains("private fun scopedPathSet(base: String): Set<String> = scoped.pathSet(base)"),
        )
        // 统一落点的读侧：raw / pathSet 都必须带 shouldReadLegacy + 键存在性判定（contains 而不是空串）。
        val hostPrefs = hostPrefsSource()
        for ((helper, until) in listOf("raw" to "string", "pathSet" to "putPathSet")) {
            val body = functionBody(hostPrefs, helper, until)
            assertTrue("HostScopedPrefs.$helper 抽不到（prefs 分域读侧丢了）", body.isNotBlank())
            assertTrue("HostScopedPrefs.$helper 缺 shouldReadLegacy 回落判定", body.contains("PrefsKeys.shouldReadLegacy("))
            assertTrue(
                "HostScopedPrefs.$helper 的判空要用键存在性（删光工作区不许回落 legacy）",
                body.contains("kv.contains("),
            )
        }
        // getter 接线：属性 getter 必须调用 helper，不能直读 prefs。
        assertTrue(source.contains("get() = scopedLines(\"workspaces\")"))
        assertTrue(source.contains("get() = scopedPathSet(\"hiddenWorkspaces\")"))
        assertTrue(source.contains("get() = scopedLines(\"knownCwds\")"))
    }

    @Test
    fun `orderWorkspaces 体内调用反向校验纯函数并传可信证据面标志`() {
        val body = functionBody(viewModelSource(), "orderWorkspaces", until = "workspaceSessionIds")
        assertTrue("抽不到 orderWorkspaces 函数体", body.isNotBlank())
        assertTrue("orderWorkspaces 没有调用 reverseWorkspaceCheck(", body.contains("reverseWorkspaceCheck("))
        assertTrue(
            "orderWorkspaces 没有把 serverWorkspacesSupported 传给反向校验（守卫失效）",
            body.contains("serverWorkspacesSupported = serverWorkspacesSupported"),
        )
    }

    /** 抽 `fun <name>(` 到下一个函数 `fun <until>(` 之前（邻函数与局部函数的代码不算数）。 */
    private fun functionBody(source: String, name: String, until: String): String {
        val start = source.indexOf("fun $name(")
        if (start < 0) return ""
        val end = source.indexOf("fun $until(", start + 1)
        return source.substring(start, if (end > start) end else source.length)
    }
}

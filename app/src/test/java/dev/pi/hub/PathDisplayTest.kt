package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 路径展示/联想的纯函数单测（PLAN mobile-r6 §2 的 1a/1b/1c/1d）。
 * 不依赖 Android 运行时与 Compose，直接跑 `gradlew :app:testDebugUnitTest`。
 */
class PathDisplayTest {

    private val home = "/home/xuqianhui"

    // ---------- 1a：`~` 缩写 ----------

    @Test
    fun shortenPathReplacesHomePrefix() {
        assertEquals("~/a/b", shortenPath("/home/xuqianhui/a/b", home))
        assertEquals("~", shortenPath("/home/xuqianhui", home))
        // home 末尾带斜杠也要认
        assertEquals("~/a", shortenPath("/home/xuqianhui/a", "/home/xuqianhui/"))
    }

    @Test
    fun shortenPathKeepsPathWhenHomeUnknown() {
        val p = "/home/xuqianhui/a/b"
        assertEquals(p, shortenPath(p, null))
        // 只是前缀相同的前缀目录不算 home
        assertEquals("/home/other/a", shortenPath("/home/other/a", home))
        assertEquals("", shortenPath("", home))
    }

    // ---------- 1b：末两段 + 中间省略 ----------

    @Test
    fun pathDisplayLabelKeepsLastTwoSegments() {
        assertEquals("~/…/foo/bar", pathDisplayLabel("/home/xuqianhui/a/foo/bar", home))
        assertEquals("/…/foo/bar", pathDisplayLabel("/srv/a/foo/bar", home))
        assertTrue(pathDisplayLabel("/home/xuqianhui/a/foo/bar", home).endsWith("foo/bar"))
    }

    @Test
    fun pathDisplayLabelKeepsTwoSegmentsIntact() {
        assertEquals("~/a/b", pathDisplayLabel("/home/xuqianhui/a/b", home))
        assertEquals("/a/b", pathDisplayLabel("/a/b", home))
        assertEquals("~", pathDisplayLabel(home, home))
    }

    @Test
    fun leafAndParentAreAbsolute() {
        assertEquals("bar", pathLeaf("/home/xuqianhui/a/bar"))
        assertEquals("/home/xuqianhui/a", pathParent("/home/xuqianhui/a/bar"))
        assertEquals("/", pathLeaf("/"))
        assertEquals("", pathParent("/a"))
    }

    // ---------- 1d：`~` 提交前解析 ----------

    @Test
    fun resolveHomePathExpandsTilde() {
        assertEquals("/home/xuqianhui/foo", resolveHomePath("~/foo", home))
        assertEquals("/home/xuqianhui", resolveHomePath("~", home))
        assertEquals("/abs/path", resolveHomePath(" /abs/path ", home))
    }

    @Test
    fun resolveHomePathLeavesInputWhenHomeUnknown() {
        assertEquals("~/foo", resolveHomePath("~/foo", null))
    }

    // ---------- home 猜测（服务端没给 home 时的 1a 退化路径） ----------

    @Test
    fun guessHomePrefersServerValueThenPattern() {
        assertEquals("/home/someone", guessHome(listOf("/srv/x"), "/home/someone"))
        assertEquals(home, guessHome(listOf("/tmp", "/home/xuqianhui/pi-hub-suite"), null))
        assertEquals("/Users/me", guessHome(listOf("/Users/me/work"), null))
        assertNull(guessHome(listOf("/tmp", "relative/path"), null))
    }

    // ---------- 1c：输入拆成「列哪个目录 + 段前缀」 ----------

    @Test
    fun pathInputDirSplitsPartialInput() {
        assertEquals(home to "pi-hu", pathInputDir("~/pi-hu", home))
        assertEquals("$home/pi-hub-suite" to "", pathInputDir("$home/pi-hub-suite/", home))
        assertEquals(home to "pi-hub-suite", pathInputDir("$home/pi-hub-suite", home))
        assertEquals("/" to "usr", pathInputDir("/usr", home))
    }

    @Test
    fun pathInputDirHandlesBareFragmentAndEmpty() {
        // 只输片段：按 home 下一级名理解，不用敲 `/`
        assertEquals(home to "remake", pathInputDir("remake", home))
        assertEquals(home to "", pathInputDir("", home))
        // home 未知：目录空（调用方退化为本地候选）
        assertEquals("" to "remake", pathInputDir("remake", null))
    }

    // ---------- 1c/1d：本地联想 ----------

    @Test
    fun localSuggestionsFilterByAbsolutePrefix() {
        val sources = listOf("$home/pi-hub-suite/pi-hub", "$home/lobcorp-remake-rs")
        val got = localPathSuggestions("$home/pi", sources, home)
        assertTrue(got.contains("$home/pi-hub-suite/pi-hub"))
        assertTrue(got.none { it == "$home/lobcorp-remake-rs" })
    }

    @Test
    fun localSuggestionsAcceptTildeAndLeafFragment() {
        val sources = listOf("$home/pi-hub-suite/pi-hub", "$home/lobcorp-remake-rs")
        assertTrue(localPathSuggestions("~/pi", sources, home).contains("$home/pi-hub-suite/pi-hub"))
        // 只输片段：不必敲 / 和 _ 也能命中
        assertTrue(localPathSuggestions("remake", sources, home).contains("$home/lobcorp-remake-rs"))
    }

    @Test
    fun localSuggestionsExcludeSelfExactMatchAndRespectLimit() {
        val sources = listOf("$home/pi-hub-suite/pi-hub", "$home/pi-hub-suite/pi-hub-backup")
        val got = localPathSuggestions("$home/pi-hub-suite/pi-hub", sources, home)
        // 当前输入完整目录后，不再把同值自身当候选（web-group-ux-r1，与 web cwd-picker.js 同口径）；兄弟目录仍可补全。
        assertFalse(got.contains("$home/pi-hub-suite/pi-hub"))
        assertTrue(got.contains("$home/pi-hub-suite/pi-hub-backup"))
        assertFalse(localPathSuggestions("$home/pi-hub-suite/pi-hub/", sources, home).contains("$home/pi-hub-suite/pi-hub"))
        assertTrue(localPathSuggestions("", sources, home, limit = 1).size == 1)
    }

    @Test
    fun completeDirPathAppendsTrailingSlash() {
        assertEquals("/a/b/", completeDirPath("/a/b"))
        assertEquals("/a/b/", completeDirPath("/a/b/"))
        assertEquals("/", completeDirPath("/"))
    }

    @Test
    fun pathSourcesMergeRecentSessionAndWorkspaces() {
        val st = UiState(
            cwd = "/home/x/cwd",
            activeCwd = "/home/x/active",
            recentCwds = listOf("/home/x/active", "/home/x/recent"),
            workspaces = listOf(Workspace("/home/x/ws", "ws")),
            sessions = listOf(
                SessionItem("1", null, null, "/home/x/session", null, null, null, false, null),
                SessionItem("2", null, null, null, null, null, null, false, null),
            ),
        )
        assertEquals(
            listOf("/home/x/active", "/home/x/cwd", "/home/x/recent", "/home/x/ws", "/home/x/session"),
            pathSources(st),
        )
    }
}

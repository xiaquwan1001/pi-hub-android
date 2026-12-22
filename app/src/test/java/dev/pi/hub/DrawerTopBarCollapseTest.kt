package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-drawer-header R3（user-todo-20261222-r2）：
 * ① `DrawerTopBar.kt` 纯函数真值表：下滚收起 / 上滑唤回 / 回顶显示 / 抖动阈值不闪烁 /
 *    搜索态与多选态保持显示；
 * ② `DrawerTopBar.kt` 与 `Ui.kt#DrawerContent` 源码锚点正控：顶栏（π 圆标 / Pi / 状态点 / ⋮ 设置）
 *    包在 `AnimatedVisibility(visible = topBarVisible)` 里，snapshotFlow 只推进纯判据；
 * ③ 阴控：把顶栏改回常驻 / 删掉上滑唤回 / 忽略抖动阈值 ⇒ 谓词必红。
 */
class DrawerTopBarCollapseTest {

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

    /** 从 [needle] 起找到第一个 `{`，按配对花括号切出整块（含 needle 与收尾 `}`）。 */
    private fun blockFrom(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        // 函数签名默认参数里可能有 lambda (`onMarkAllRead: () -> Unit = {}`)：先跳到签名收尾的 `\n) {`
        // 或本行末尾的 `) {`，再找块首 `{`，避免把参数默认 lambda 当成函数体。
        var braceHint = start
        if (needle.contains("fun ")) {
            val sigEnd = source.indexOf("\n) {", start)
            if (sigEnd >= 0) braceHint = sigEnd + 1
        }
        var i = source.indexOf('{', braceHint)
        require(i >= 0) { "$needle 后没有 `{`" }
        val from = i
        var depth = 0
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, i + 1)
                }
            }
            i++
        }
        error("$needle 的块没闭合（from=$from）")
    }

    // ---------- 纯函数：真值表 ----------

    @Test
    fun `下滚超过阈值收起顶栏 跨一行也判下滚`() {
        // 位移恰好等于阈值 48px ⇒ 收起，定锚点移到 (0,48)
        val collapsed = stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 0, 48)
        assertTrue(collapsed.collapsed)
        assertEquals(0, collapsed.anchorIndex)
        assertEquals(48, collapsed.anchorOffset)
        // 首可见行 index 增大（跨过一行，offset 归零）同样算下滚
        assertTrue(stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 1, 0).collapsed)
        assertTrue(stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 3, 12).collapsed)
        // 阈值 47px 还不到 ⇒ 保持展开
        assertFalse(stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 0, 47).collapsed)
    }

    @Test
    fun `上滑唤回顶栏 跨行上滑与回到顶部都重新显示`() {
        val collapsed = DrawerTopBarCollapse(collapsed = true, anchorIndex = 0, anchorOffset = 100)
        // 上滑 48px ⇒ 唤回
        val up = stepDrawerTopBarCollapse(collapsed, 0, 52)
        assertFalse(up.collapsed)
        assertEquals(0, up.anchorIndex)
        assertEquals(52, up.anchorOffset)
        // 首可见行 index 减小（往上一行滑回）⇒ 唤回
        val upRow = stepDrawerTopBarCollapse(
            DrawerTopBarCollapse(collapsed = true, anchorIndex = 2, anchorOffset = 40),
            1,
            80,
        )
        assertFalse(upRow.collapsed)
        // 回到顶部（index 0 且 offset ≤ 24）⇒ 无论之前多重都显示且定锚点回零
        val top = stepDrawerTopBarCollapse(
            DrawerTopBarCollapse(collapsed = true, anchorIndex = 4, anchorOffset = 200),
            0,
            24,
        )
        assertEquals(DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0), top)
        // 上滑不足阈值（100→60 是 40px < 48）⇒ 还保持收起，不误唤回
        assertTrue(stepDrawerTopBarCollapse(collapsed, 0, 60).collapsed)
    }

    @Test
    fun `抖动阈值内不闪烁 不累计也不改写定锚点`() {
        val collapsed = stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 0, 100)
        assertTrue(collapsed.collapsed)
        // 往下小抖 +20（100→120）、往上小抖 -20（100→80）、-10（→90）：状态与定锚点都原样
        assertEquals(collapsed, stepDrawerTopBarCollapse(collapsed, 0, 120))
        assertEquals(collapsed, stepDrawerTopBarCollapse(collapsed, 0, 80))
        assertEquals(collapsed, stepDrawerTopBarCollapse(collapsed, 0, 90))
        // 展开态同样：从锚点 (0,0) 挪 40px（< 48）不收起
        val expanded = DrawerTopBarCollapse()
        assertEquals(expanded, stepDrawerTopBarCollapse(expanded, 0, 40))
        // 越过阈值才动：100→51 是上滑 49px ⇒ 唤回
        assertFalse(stepDrawerTopBarCollapse(collapsed, 0, 51).collapsed)
    }

    @Test
    fun `搜索态与多选态顶栏保持显示 空态或非法输入不崩`() {
        val collapsed = DrawerTopBarCollapse(collapsed = true, anchorIndex = 2, anchorOffset = 30)
        assertFalse(drawerTopBarVisible(collapsed, searchActive = false, selecting = false))
        assertTrue("搜索态必须保持顶栏可达（⋮ 设置/状态点）", drawerTopBarVisible(collapsed, searchActive = true, selecting = false))
        assertTrue("多选工具条期间必须保持顶栏可达", drawerTopBarVisible(collapsed, searchActive = false, selecting = true))
        assertTrue(drawerTopBarVisible(DrawerTopBarCollapse(), searchActive = false, selecting = false))
        // 非法负输入按 0 处理（在顶部 ⇒ 显示）
        val negative = stepDrawerTopBarCollapse(collapsed, -3, -8)
        assertEquals(DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0), negative)
        assertTrue(drawerTopBarVisible(negative, searchActive = false, selecting = false))
    }

    // ---------- 纯函数：阴控 ----------

    @Test
    fun `阴性控制 顶栏改回常驻或忽略阈值必红`() {
        val collapsed = stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 0, 48)
        // a) 顶栏改回常驻 = drawerTopBarVisible 恒 true ⇒ 与「折叠且非搜索/多选应隐藏」的判据不符
        val alwaysVisible = { _: DrawerTopBarCollapse, _: Boolean, _: Boolean -> true }
        assertFalse(alwaysVisible(collapsed, false, false) == drawerTopBarVisible(collapsed, false, false))
        // b) 忽略阈值（位移 1px 就收起）⇒ 与真值表的阈值内保持不等
        val ignoreThreshold = { state: DrawerTopBarCollapse, index: Int, offset: Int ->
            state.copy(collapsed = offset > state.anchorOffset, anchorIndex = index, anchorOffset = offset)
        }
        val good = stepDrawerTopBarCollapse(DrawerTopBarCollapse(), 0, 20)
        val bad = ignoreThreshold(DrawerTopBarCollapse(), 0, 20)
        assertFalse("阈值内位移必须保持展开", good.collapsed)
        assertTrue("忽略阈值的坏实现会误收起（应被抓红）", bad.collapsed)
        assertFalse(good == bad)
        // c) 删掉上滑唤回（只收不放：delta 负也判收起）⇒ 与真值表的上滑唤回不等
        val noRevert = { state: DrawerTopBarCollapse, index: Int, offset: Int ->
            if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) state.copy(collapsed = false)
            else state.copy(collapsed = true, anchorIndex = index, anchorOffset = offset)
        }
        val upState = stepDrawerTopBarCollapse(
            DrawerTopBarCollapse(collapsed = true, anchorIndex = 2, anchorOffset = 0),
            1,
            0,
        )
        val badUp = noRevert(DrawerTopBarCollapse(collapsed = true, anchorIndex = 2, anchorOffset = 0), 1, 0)
        assertFalse("上滑必须唤回", upState.collapsed)
        assertTrue("删掉上滑唤回的坏实现仍收起（应被抓红）", badUp.collapsed)
    }

    // ---------- 源码锚点 + 阴控 ----------

    /** DrawerTopBar.kt 纯判据四件：回顶显示 / 下滚收起 / 上滑唤回 / 阈值内保持 + 可见性判据。 */
    private fun drawerTopBarLogicAnchored(src: String): Boolean =
        src.contains("internal const val DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX = 48") &&
            src.contains("internal const val DRAWER_TOP_BAR_TOP_OFFSET_PX = 24") &&
            src.contains("internal fun stepDrawerTopBarCollapse(") &&
            src.contains("if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) {") &&
            src.contains("return DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0)") &&
            src.contains("delta >= DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->") &&
            src.contains("state.copy(collapsed = true, anchorIndex = index, anchorOffset = offset)") &&
            src.contains("delta <= -DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->") &&
            src.contains("state.copy(collapsed = false, anchorIndex = index, anchorOffset = offset)") &&
            src.contains("else -> state") &&
            src.contains("internal fun drawerTopBarVisible(") &&
            src.contains("): Boolean = !state.collapsed || searchActive || selecting")

    /** Ui.kt#DrawerContent 接线：顶栏包在 AnimatedVisibility 里 + 纯判据推进 + 搜索/多选强制显示。 */
    private fun uiWiresTopBarCollapse(drawer: String): Boolean {
        // 负控会把 `visible = topBarVisible` 改回常驻 `visible = true`：块锚点只认
        // `AnimatedVisibility(visible = `（drawer 内第一处即顶栏），是否接 topBarVisible 由下面谓词断。
        val header = runCatching { blockFrom(drawer, "AnimatedVisibility(visible = ") }.getOrNull() ?: return false
        return drawer.contains("AnimatedVisibility(visible = topBarVisible)") &&
            drawer.contains("var topBarScroll by remember { mutableStateOf(DrawerTopBarCollapse()) }") &&
            drawer.contains("stepDrawerTopBarCollapse(topBarScroll, index, offset)") &&
            drawer.contains("listState.firstVisibleItemIndex") &&
            drawer.contains("listState.firstVisibleItemScrollOffset") &&
            drawer.contains("val selectionBarVisible = selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)") &&
            drawer.contains("val topBarVisible = drawerTopBarVisible(") &&
            drawer.contains("searchActive = searchState.open || searching,") &&
            drawer.contains("selecting = selectionBarVisible,") &&
            // 顶栏（π 圆标 / Pi / 状态点 / ⋮ 设置）全在这个 AnimatedVisibility 块内
            header.contains("Text(\"π\"") &&
            header.contains("Text(\"Pi\", fontSize = 17.sp") &&
            header.contains("clickable { showServerStatus = true }") &&
            header.contains("DrawerOverflowMenu(onSettings = onSettings)") &&
            // 既有 headerLevel 逐级收起仍在（没被弱化/删掉）
            drawer.contains("AnimatedVisibility(visible = headerLevel < 2)") &&
            drawer.contains("AnimatedVisibility(visible = headerLevel < 1)") &&
            // 打开抽屉按锚点恢复后重新定锚：恢复位置不算下滚（顶栏不吞）
            drawer.contains("topBarScroll = DrawerTopBarCollapse()") &&
            drawer.contains("topBarScroll = DrawerTopBarCollapse(\n            collapsed = false,") &&
            // DrawerAnchor / rows key 真源一字未动
            drawer.contains("planDrawerRestore(rowsNow.value.map { it.key }, saved.key, saved.index)") &&
            drawer.contains("item(key = row.key)")
    }

    @Test
    fun `DrawerTopBar 源码锚点 回顶显示+下滚收起+上滑唤回+阈值内保持`() {
        assertTrue(drawerTopBarLogicAnchored(mainSource("DrawerTopBar.kt")))
    }

    @Test
    fun `Ui 源码锚点 顶栏随滚动收起且保留 headerLevel 与锚点恢复`() {
        val ui = mainSource("Ui.kt")
        val drawer = blockFrom(ui, "private fun DrawerContent(")
        assertTrue(uiWiresTopBarCollapse(drawer))
    }

    @Test
    fun `阴性控制 顶栏改回常驻或删上滑唤回或忽略阈值源码谓词必红`() {
        val logic = mainSource("DrawerTopBar.kt")
        val ui = mainSource("Ui.kt")
        val drawer = blockFrom(ui, "private fun DrawerContent(")
        assertTrue(drawerTopBarLogicAnchored(logic))
        assertTrue(uiWiresTopBarCollapse(drawer))
        // a) Ui 顶栏改回常驻（visible = true，永远显示）⇒ 谓词红
        assertFalse(uiWiresTopBarCollapse(drawer.replace("AnimatedVisibility(visible = topBarVisible)", "AnimatedVisibility(visible = true)")))
        // b) Ui 去掉 AnimatedVisibility 包层（顶栏回到 Column 直连常驻）⇒ 块切不出来 / 谓词红
        assertFalse(
            runCatching {
                uiWiresTopBarCollapse(
                    drawer.replace("AnimatedVisibility(visible = topBarVisible) {", "if (true) {")
                        .replace("AnimatedVisibility(visible = topBarVisible)", "Row"),
                )
            }.getOrDefault(false),
        )
        // c) Ui 不接纯判据（组合期直接常驻）⇒ 谓词红
        assertFalse(uiWiresTopBarCollapse(drawer.replace("stepDrawerTopBarCollapse(topBarScroll, index, offset)", "topBarScroll")))
        // d) Ui 去掉搜索/多选强制显示 ⇒ 谓词红
        assertFalse(uiWiresTopBarCollapse(drawer.replace("searchActive = searchState.open || searching,", "searchActive = false,")))
        assertFalse(uiWiresTopBarCollapse(drawer.replace("selecting = selectionBarVisible,", "selecting = false,")))
        // e) Ui 弄丢既有 headerLevel 逐级收起 ⇒ 谓词红
        assertFalse(uiWiresTopBarCollapse(drawer.replace("AnimatedVisibility(visible = headerLevel < 1)", "Row")))
        // f) 纯判据删掉上滑唤回分支（上滑也收起）⇒ 谓词红
        assertFalse(
            drawerTopBarLogicAnchored(
                logic.replace(
                    "state.copy(collapsed = false, anchorIndex = index, anchorOffset = offset)",
                    "state.copy(collapsed = true, anchorIndex = index, anchorOffset = offset)",
                ),
            ),
        )
        // g) 纯判据忽略阈值（else 分支也改折叠态）⇒ 谓词红
        assertFalse(
            drawerTopBarLogicAnchored(
                logic.replace("else -> state", "else -> DrawerTopBarCollapse(collapsed = delta > 0, anchorIndex = index, anchorOffset = offset)"),
            ),
        )
        // h) 纯判据删掉「回顶必显示」⇒ 谓词红
        assertFalse(
            drawerTopBarLogicAnchored(
                logic.replace("if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) {", "if (false) {"),
            ),
        )
        // i) 顶栏可见性改回「折叠也常显」（恒 true）⇒ 谓词红
        assertFalse(
            drawerTopBarLogicAnchored(
                logic.replace("): Boolean = !state.collapsed || searchActive || selecting", "): Boolean = true"),
            ),
        )
    }
}

package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * protocol-ui-unify-r1 C-U1（意图 I-4）：`ProcessFold.kt` 纯函数真值表 + 两条阴性控制（变异断言）。
 *
 * 真值表覆盖：`foldedAll` 最高优先级（压过 autoShownGroups / 单组 expandedGroups）、自动展开被压、
 * 流式新组继承折叠、切换后标签/状态、坏 prefs 值回落。
 * 阴性控制以**源码变异断言**体现：把关键优先级/接线删掉时对应的判定谓词必红（不依赖真机/真 Compose）。
 */
class ProcessFoldTest {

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

    private fun mainSource(name: String): String = repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    /** 截出 `needle` 起的声明片段（直到空行/文件尾；给表达式体纯函数用，它们没有 `{`）。 */
    private fun declOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        val end = source.indexOf("\n\n", start + needle.length)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    /** 截出 `needle` 起第一个 `{` 到配对 `}` 的源码块（只给本测试的源码变异断言用）。 */
    private fun blockOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        val open = source.indexOf('{', start)
        require(open >= 0) { "$needle 后没有 `{`" }
        var depth = 0
        var i = open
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
        error("$needle 的块没闭合")
    }

    // ---------- ① foldedAll 最高优先级（压过自动展开与单组 expandedGroups） ----------

    @Test
    fun `foldedAll 最高优先级：压过自动展开与单组 expandedGroups`() {
        // 会话级「收起全部过程」时，即使单组 override=true / 本轮 active=true 也一律折叠。
        assertFalse(resolveGroupExpanded(override = null, turnCollapsed = false, active = true, foldedAll = true))
        assertFalse(resolveGroupExpanded(override = true, turnCollapsed = false, active = true, foldedAll = true))
        assertFalse(resolveGroupExpanded(override = true, turnCollapsed = false, active = false, foldedAll = true))
        // 自动展开也被压住（不会写 override=true 把组顶开）。
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = true, foldedAll = true))
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = true, active = true, foldedAll = true))
        // 阴性兜底：foldedAll=false 时同一组仍按原优先级展开（I-3/B1 既有语义不变）。
        assertTrue(resolveGroupExpanded(override = true, turnCollapsed = false, active = false, foldedAll = false))
        assertTrue(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = true, foldedAll = false))
    }

    // ---------- ② 流式新组继承折叠 ----------

    @Test
    fun `流式新组继承折叠：active=true 的新组在 foldedAll 下仍然关且不自动展开`() {
        // 新组没有覆盖态（override=null）、也不在 collapsedTurns：只靠 foldedAll 继承折叠。
        assertFalse(resolveGroupExpanded(override = null, turnCollapsed = false, active = true, foldedAll = true))
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = true, foldedAll = true))
        // 展开全部过程后（foldedAll=false）同一类流式新组回到默认自动展开。
        assertTrue(resolveGroupExpanded(override = null, turnCollapsed = false, active = true, foldedAll = false))
    }

    // ---------- ③ 切换后标签 / 状态（按 sessionId 记） ----------

    @Test
    fun `切换后标签与偏好状态`() {
        assertEquals("收起全部过程", processFoldLabel(folded = false))
        assertEquals("展开全部过程", processFoldLabel(folded = true))

        val initial = emptySet<String>()
        val folded = withProcessFolded(initial, "ses_1", true)
        assertTrue(processFoldedFor(folded, "ses_1"))
        assertFalse(processFoldedFor(folded, "ses_2")) // 按会话 id 记，不串台
        assertEquals("展开全部过程", processFoldLabel(processFoldedFor(folded, "ses_1")))

        val unfolded = withProcessFolded(folded, "ses_1", false)
        assertFalse(processFoldedFor(unfolded, "ses_1"))
        assertFalse(processFoldedFor(folded, "   ")) // 空 sessionId 永远不算收起
        assertEquals(folded, withProcessFolded(folded, "ses_1", true)) // 幂等
        assertEquals(folded, withProcessFolded(folded, "  ", false)) // 空会话不改表
    }

    // ---------- ④ 切换后全部过程组展开态重算 ----------

    @Test
    fun `切换后全部过程组展开态重算`() {
        val g1 = ProcessGroup(key = 10L, messages = emptyList(), toolCount = 0, reasoningCount = 0, active = true, turnKey = 1L)
        val g2 = ProcessGroup(key = 20L, messages = emptyList(), toolCount = 0, reasoningCount = 0, active = false, turnKey = 2L)
        val groups = listOf(g1, g2)
        val overrides = mapOf<Long, Boolean>(10L to true, 20L to true)

        // 收起全部过程：两个组一律关（压过单组 override=true 与自动展开）。
        assertEquals(
            mapOf(10L to false, 20L to false),
            processFoldOpenStates(groups, overrides, emptyMap(), foldedAll = true),
        )
        // 展开全部过程：回到各组自己的口径（override/本轮折叠优先于 active）。
        assertEquals(
            mapOf(10L to true, 20L to true),
            processFoldOpenStates(groups, overrides, emptyMap(), foldedAll = false),
        )
        assertEquals(
            mapOf(10L to true, 20L to false),
            processFoldOpenStates(groups, mapOf(10L to true), mapOf(2L to true), foldedAll = false),
        )
    }

    // ---------- ⑤ 坏 prefs 值回落 ----------

    @Test
    fun `坏 prefs 值回落为没有收起过`() {
        assertEquals(emptySet<String>(), parseProcessFolded(null))
        assertEquals(emptySet<String>(), parseProcessFolded(""))
        assertEquals(emptySet<String>(), parseProcessFolded("   \n \n  "))
        // 重复/空白行被吃掉；含控制字符的脏行整行丢弃。
        assertEquals(setOf("ses_1", "ses_2"), parseProcessFolded("ses_1\nses_2\nses_1\n\n"))
        assertEquals(setOf("ses_1"), parseProcessFolded("ses_1\nbad\u0001line\n"))
        assertEquals("", encodeProcessFolded(emptySet()))
        assertEquals(setOf("ses_1", "ses_2"), parseProcessFolded(encodeProcessFolded(setOf("ses_1", "ses_2"))))
        assertEquals(emptySet<String>(), parseProcessFolded(encodeProcessFolded(setOf("  ", "bad\u0000"))))
    }

    // ---------- ⑥ 阴性控制 1：删掉 foldedAll 最高优先级必红（源码变异 + 真值表双证） ----------

    private fun foldedAllPriorityPresent(processExpandSource: String): Boolean {
        val resolve = declOf(processExpandSource, "internal fun resolveGroupExpanded(")
        val auto = declOf(processExpandSource, "internal fun shouldAutoExpand(")
        return resolve.contains("foldedAll") &&
            (resolve.contains("if (foldedAll)") || resolve.contains("foldedAll ->")) &&
            auto.contains("!foldedAll")
    }

    @Test
    fun `阴性控制_删掉 foldedAll 最高优先级必红`() {
        val source = mainSource("ProcessExpand.kt")
        assertTrue("ProcessExpand.kt 应以 foldedAll 最高优先级裁决", foldedAllPriorityPresent(source))

        // 变异 a：resolveGroupExpanded 删掉 foldedAll 分支 ⇒ 源码谓词必红。
        val mutatedResolve = source.replace("if (foldedAll) false else (", "(")
        assertFalse("删掉 foldedAll 最高优先级后谓词应失败", foldedAllPriorityPresent(mutatedResolve))
        // 变异 b：shouldAutoExpand 删掉 !foldedAll ⇒ 源码谓词必红。
        val mutatedAuto = source.replace("!foldedAll && active", "active")
        assertFalse("自动展开不再被 foldedAll 压住时谓词应失败", foldedAllPriorityPresent(mutatedAuto))

        // 同一组输入在真值表里也是硬约束：若 foldedAll 不优先，下面两条就会是 true（必红）。
        assertFalse(resolveGroupExpanded(override = true, turnCollapsed = false, active = true, foldedAll = true))
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = true, foldedAll = true))
    }

    // ---------- ⑦ 阴性控制 2：切换后不接线 processFoldLabel / 回锚 必红（源码变异） ----------

    private fun foldAllWiringPresent(uiSource: String): Boolean {
        val topBar = blockOf(uiSource, "private fun ChatTopBar(")
        val applyBody = blockOf(uiSource, "fun applyProcessFold(")
        val listBody = blockOf(uiSource, "private fun MessageList(")
        // dispatch-r14：顶栏固定入口（⋯ / processFoldLabel / onToggleProcessFold）已移除；本轮收起只走 I-5 浮动 pill。
        return !topBar.contains("MoreVert") &&
            !topBar.contains("DropdownMenu(") &&
            !topBar.contains("processFoldLabel(") &&
            !topBar.contains("onToggleProcessFold") &&
            !uiSource.contains("onToggleProcessFold = { vm.toggleProcessFold() }") &&
            applyBody.contains("expandJob.value?.cancel()") &&
            applyBody.contains("processFoldOpenStates(") &&
            applyBody.contains("listState.scrollToItem(restore.index, restore.offsetPx)") &&
            listBody.contains("foldedAll = processFolded") &&
            listBody.contains("LaunchedEffect(st.processFoldTick)")
    }

    @Test
    fun `阴性控制_删掉顶栏文案或回锚接线必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("Ui.kt 顶栏已移除 I-4 固定入口且内部回锚接线仍完整", foldAllWiringPresent(source))

        // 变异 a：顶栏重新加回 ⋯ 菜单/收起全部过程入口 ⇒ 必红（用户要求固定键不回来）。
        val mutatedMenu = source.replace(
            "Icon(Icons.Outlined.Add, contentDescription = t(\"ui.newChat\"), tint = c.onBackground)",
            "Icon(Icons.Outlined.Add, contentDescription = \"新对话\", tint = c.onBackground)\n            Icon(Icons.Outlined.MoreVert, contentDescription = \"更多\", tint = c.onBackground)",
        )
        assertFalse("顶栏重新出现 ⋯ 入口时谓词应失败", foldAllWiringPresent(mutatedMenu))
        // 变异 b：applyProcessFold 不做一次性回锚（去掉 scrollToItem）⇒ 必红（R4：落点交给列表自己决定）。
        val mutatedAnchor = source.replace(
            "runCatching { listState.scrollToItem(restore.index, restore.offsetPx) }",
            "Unit",
        )
        assertFalse("删掉回锚 scrollToItem 后谓词应失败", foldAllWiringPresent(mutatedAnchor))
    }

    // ---------- ⑧ 阴性控制 3：ViewModel 不落盘/不递增 tick 必红（源码变异） ----------

    private fun foldAllStateWiringPresent(vmSource: String): Boolean {
        val toggle = blockOf(vmSource, "fun toggleProcessFold()")
        return toggle.contains("withProcessFolded(") &&
            toggle.contains("foldPrefs.edit().putString(PROCESS_FOLDED_KEY, encodeProcessFolded(next))") &&
            toggle.contains("processFoldTick = it.processFoldTick + 1")
    }

    @Test
    fun `阴性控制_切换不落盘或不触发重算必红`() {
        val source = mainSource("ViewModel.kt")
        assertTrue("ViewModel 的 toggleProcessFold 应落盘并递增 tick", foldAllStateWiringPresent(source))
        val mutatedPersist = source.replace(
            "foldPrefs.edit().putString(PROCESS_FOLDED_KEY, encodeProcessFolded(next)).apply()",
            "Unit",
        )
        assertFalse("不落盘时谓词应失败", foldAllStateWiringPresent(mutatedPersist))
        val mutatedTick = source.replace(
            "processFoldTick = it.processFoldTick + 1",
            "processFoldTick = it.processFoldTick",
        )
        assertFalse("不递增 tick 时谓词应失败", foldAllStateWiringPresent(mutatedTick))
    }

    // ---------- ⑩ 阴性控制 4：自动展开退回轮级闩锁或丢掉用户优先必红（dispatch-r14 A-PROCESS U3） ----------

    private fun groupAutoShowWiringPresent(uiSource: String): Boolean {
        val listBody = blockOf(uiSource, "private fun MessageList(")
        return listBody.contains("autoShownGroups") &&
            !uiSource.contains("autoExpandedTurns") &&
            listBody.contains("autoShownGroups[groupKey] == true") &&
            listBody.contains("autoShownGroups[groupKey] = true") &&
            listBody.contains("override = expandedGroups[groupKey]") &&
            listBody.contains("planAutoExpand(")
    }

    @Test
    fun `阴性控制_自动展开退回轮级闩锁或丢掉用户优先必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("Ui.kt 应按 group.key 组级闩锁且用户覆盖优先", groupAutoShowWiringPresent(source))
        // 变异 a：把 autoShownGroups 改回按 turnKey 记（轮级闩锁）⇒ 必红。
        val mutatedTurn = source.replace(
            "autoShownGroups[groupKey] == true",
            "autoShownGroups[turnKey] == true",
        )
        assertFalse("按轮记自动展开闩锁时谓词应失败", groupAutoShowWiringPresent(mutatedTurn))
        // 变异 b：把轮级变量 autoExpandedTurns 加回来 ⇒ 必红。
        val mutatedOld = source.replace(
            "val autoShownGroups = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }",
            "val autoShownGroups = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }\n" +
                "    val autoExpandedTurns = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }",
        )
        assertFalse("轮级 autoExpandedTurns 残留时谓词应失败", groupAutoShowWiringPresent(mutatedOld))
        // 变异 c：不传 override（用户手动覆盖不优先）⇒ 必红。
        val mutatedOverride = source.replace("override = expandedGroups[groupKey],", "override = null,")
        assertFalse("丢掉 override 时谓词应失败", groupAutoShowWiringPresent(mutatedOverride))
        // 真值表负向：旧轮级语义下第二段（autoShown 以轮记）不得自动展开；组级口径应放行第二段。
        assertFalse(planAutoExpand(override = null, autoShown = true, turnCollapsed = false, active = true))
        assertTrue(planAutoExpand(override = null, autoShown = false, turnCollapsed = false, active = true))
    }
}

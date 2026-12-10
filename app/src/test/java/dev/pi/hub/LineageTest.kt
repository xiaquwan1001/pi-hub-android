package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话血缘的展示口径（PLAN r6-compat §3）：徽标文案、父/子跳转目标、面包屑折叠。
 * 全部走纯函数（`Lineage.kt`，无 Android 依赖）。
 */
class LineageTest {

    private fun session(id: String, lineage: SessionLineage? = null, title: String? = null) = SessionItem(
        id = id,
        name = title,
        preview = null,
        cwd = "/w",
        model = null,
        updatedAt = null,
        createdAt = null,
        live = false,
        status = null,
        lineage = lineage,
    )

    private fun parentLineage(relation: String?, source: String? = "hub") =
        SessionLineage(parentId = "parent-session-id", relation = relation, source = source, depth = 1)

    /** 1. hub 的交接：`⇄ 交棒自 <父>`。 */
    @Test
    fun handoffParentBadge() {
        val l = parentLineage("handoff")
        assertEquals("⇄ 交棒自", lineageParentLabel(l))
        assertEquals("⇄ 交棒自 例会整理", lineageParentText(l, "例会整理"))
    }

    /** 2. fork 关系：`⑂ 派生自`。 */
    @Test
    fun forkParentBadge() {
        val l = parentLineage("fork")
        assertEquals("⑂ 派生自", lineageParentLabel(l))
        assertEquals("⑂ 派生自 0142abcd", lineageParentText(l, shortSessionId("0142abcd-1111")))
    }

    /** 3. `source:"pi"`（TUI/原生派生）补「（TUI）」后缀。 */
    @Test
    fun piSourceAddsTuiSuffix() {
        assertEquals("⑂ 派生自（TUI）", lineageParentLabel(parentLineage("fork", source = "pi")))
        assertEquals("⇄ 交棒自（TUI）", lineageParentLabel(parentLineage("handoff", source = "pi")))
        assertEquals("⇄ 交棒自", lineageParentLabel(parentLineage("handoff", source = "hub")))
    }

    /** 4. 没有父的会话不画源侧徽标（反假绿：徽标恒显示这条必红）。 */
    @Test
    fun noParentNoParentBadge() {
        assertNull(lineageParentLabel(SessionLineage()))
        assertNull(lineageParentLabel(SessionLineage(childIds = listOf("a"))))
    }

    /** 5. 子会话个数：单个给标题，多个给数量。 */
    @Test
    fun childBadgeCounts() {
        val one = SessionLineage(childIds = listOf("c1"), relation = "handoff")
        assertEquals("⇄ 交棒给", lineageChildLabel(one))
        assertEquals("⇄ 交棒给 新整理", lineageChildText(one, "新整理"))
        val two = SessionLineage(childIds = listOf("c1", "c2"), relation = "fork")
        assertEquals("⑂ 派生出", lineageChildLabel(two))
        assertEquals("⑂ 派生出 2", lineageChildText(two, "c1"))
        assertNull(lineageChildLabel(SessionLineage(parentId = "p")))
    }

    /** 6. 一行两个徽标：源侧在前、目标侧在后；没有血缘的行一个都不画。 */
    @Test
    fun chipsOrderAndEmptyCase() {
        val both = SessionLineage(parentId = "p1", childIds = listOf("c1"), relation = "handoff", source = "hub")
        val chips = lineageChips(session("me", both)) { id -> if (id == "p1") "父会话" else "子会话" }
        assertEquals(listOf("⇄ 交棒自 父会话", "⇄ 交棒给 子会话"), chips.map { it.text })
        assertEquals(listOf("p1", "c1"), chips.map { it.targetId })
        assertTrue(lineageChips(session("me", null)) { null }.isEmpty())
        assertTrue(lineageChips(session("me", SessionLineage())) { null }.isEmpty())
    }

    /** 7. 父/子不在已载入列表里 ⇒ 退化成短 id（uuid 前 8 位），跳转目标仍是那个 id。 */
    @Test
    fun chipsFallbackToShortId() {
        val l = SessionLineage(parentId = "01a0e7c1-4ec7-77dc-93bf-bf25a944a54a", relation = "fork", source = "pi")
        val chips = lineageChips(session("me", l)) { null }
        assertEquals("⑂ 派生自（TUI） 01a0e7c1", chips.single().text)
        assertEquals("01a0e7c1-4ec7-77dc-93bf-bf25a944a54a", chips.single().targetId)
    }

    /** 8. 面包屑 ≤3 段原样保留。 */
    @Test
    fun breadcrumbKeepsShortChain() {
        val chain = listOf(
            BreadcrumbSegment("g", "祖", true),
            BreadcrumbSegment("p", "父", true),
            BreadcrumbSegment("me", "当前", false),
        )
        assertEquals(chain, breadcrumbSegments(chain))
        assertEquals(chain.takeLast(2), breadcrumbSegments(chain.takeLast(2)))
    }

    /** 9. 更深的父链折叠成 `… › 父 › 当前`（总段数不超过 3）。 */
    @Test
    fun breadcrumbFoldsDeepChain() {
        val chain = listOf(
            BreadcrumbSegment("gg", "太爷", true),
            BreadcrumbSegment("g", "祖", true),
            BreadcrumbSegment("p", "父", true),
            BreadcrumbSegment("me", "当前", false),
        )
        val folded = breadcrumbSegments(chain)
        assertEquals(3, folded.size)
        assertEquals("…", folded[0].label)
        assertNull(folded[0].id)
        assertEquals(listOf("p", "me"), folded.drop(1).map { it.id })
        assertEquals(false, folded[0].clickable)
    }

    /** 10. 从已载入行拼父链：祖先 → 父 → 当前，当前段不可点。 */
    @Test
    fun chainWalkFromLoadedRows() {
        val lineages = mapOf(
            "me" to SessionLineage(parentId = "p", relation = "handoff", depth = 2),
            "p" to SessionLineage(parentId = "g", relation = "fork", depth = 1),
            "g" to SessionLineage(),
        )
        val chain = lineageChainOf(
            currentId = "me",
            currentTitle = "当前",
            lineageOf = { id -> lineages[id] },
            titleOf = { id -> when (id) { "p" -> "父会话"; "g" -> "祖会话"; else -> null } },
        )
        assertEquals(listOf("祖会话", "父会话", "当前"), chain.map { it.label })
        assertEquals(listOf("g", "p", "me"), chain.map { it.id })
        assertEquals(listOf(true, true, false), chain.map { it.clickable })
    }

    /** 11. 祖先被翻出窗口（不在列表里）：只标到已知的父，但 depth 说明还有更上层 ⇒ 补 `…`。 */
    @Test
    fun chainMarksMissingAncestors() {
        val lineages = mapOf(
            "me" to SessionLineage(parentId = "01a0e7c1-4ec7-77dc-93bf-bf25a944a54a", relation = "fork", depth = 3),
        )
        val chain = lineageChainOf(
            currentId = "me",
            currentTitle = "当前",
            lineageOf = { id -> lineages[id] },
            titleOf = { null },
        )
        assertEquals(listOf("…", "01a0e7c1", "当前"), chain.map { it.label })
        assertNull(chain.first().id)
    }

    /** 12. 没有父 ⇒ 只有当前段（不画面包屑）；自环也不会无限上溯。 */
    @Test
    fun chainWithoutParentAndCycleGuard() {
        val empty = lineageChainOf("me", "当前", { null }, { null })
        assertEquals(1, empty.size)
        assertEquals(false, empty.single().clickable)

        val cycle = mapOf("a" to SessionLineage(parentId = "b", depth = 5), "b" to SessionLineage(parentId = "a", depth = 5))
        val chain = lineageChainOf("a", "A", { id -> cycle[id] }, { id -> id })
        assertEquals(3, chain.size) // "…" + b + a，环被 seen 截断
        assertTrue(chain.mapNotNull { it.id }.toSet() == setOf("a", "b"))
    }

    /**
     * 13（vivo 真机 D2）：同前缀标题的面包屑不能退化成三条一样的 `# M…`。
     * 总长不超预算 ⇒ 原样；超了 ⇒ 留尾截头（尾巴才区分得出是哪一个会话）。
     */
    @Test
    fun compactBreadcrumbLabelsKeepsDistinguishingTails() {
        val same = listOf(
            "# Median 浏览器 r6 收尾：重派批 3",
            "# Median 浏览器 r6 收尾：重派批 4",
            "# Median 浏览器 r6 收尾：重派批 5",
        )
        val out = compactBreadcrumbLabels(same)
        assertEquals(3, out.size)
        assertTrue("每段至少 ${BREADCRUMB_MIN_CHARS} 字：$out", out.all { it.length >= BREADCRUMB_MIN_CHARS })
        assertTrue("超预算的段必须留尾截头：$out", out.all { it.startsWith("…") })
        assertEquals("尾巴必须区分得开，不能三段一样：$out", 3, out.toSet().size)

        // 阴性对照：总额没超预算 ⇒ 一字不改（不许无脑截）
        val short = listOf("A", "B", "C")
        assertEquals(short, compactBreadcrumbLabels(short))
        // 单段不参与缩放（当前会话标题自己会 ellipsis）
        val longOne = "很长很长很长很长很长很长很长很长"
        assertEquals(listOf(longOne), compactBreadcrumbLabels(listOf(longOne)))
    }
}

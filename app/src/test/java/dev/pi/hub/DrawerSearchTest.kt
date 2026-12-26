package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-18（R-1：收起保词）：抽屉搜索状态机。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/drawer-search.json`
 * （`drawer-search-open-query` / `drawer-search-collapse-keeps-query` / `drawer-search-clear-hidden-empty`）；
 * 坏样本：`pending/bad-samples.json#bad-drawer-search-collapse-clears-query`。
 */
class DrawerSearchTest {

    @Test
    fun `drawer-search-open-query：展开且有词时清空键可见`() {
        assertEquals(
            DrawerSearchState(open = true, query = "abc", clearVisible = true),
            drawerSearchState(open = true, query = "abc"),
        )
    }

    @Test
    fun `drawer-search-collapse-keeps-query：收起保词（R-1）`() {
        val state = drawerSearchState(open = false, query = "x")
        assertEquals(false, state.open)
        assertEquals("收起不清检索词", "x", state.query)
        assertEquals("有词就仍显示清空键", true, state.clearVisible)
    }

    @Test
    fun `drawer-search-clear-hidden-empty：空词隐藏清空键`() {
        assertEquals(
            DrawerSearchState(open = true, query = "", clearVisible = false),
            drawerSearchState(open = true, query = ""),
        )
    }

    @Test
    fun `坏样本 bad-drawer-search-collapse-clears-query：收起清词必须红`() {
        // 阴控：收起时 query 不得被清空
        assertFalse(drawerSearchState(open = false, query = "x").query.isEmpty())
    }

    @Test
    fun `坏样本：空 query 仍显示清空键必须红`() {
        assertFalse(drawerSearchState(open = true, query = "").clearVisible)
        assertTrue(drawerSearchState(open = true, query = " ").clearVisible)
    }

    @Test
    fun `null query 按空串处理（不崩、不显示清空键）`() {
        assertEquals(DrawerSearchState(open = false, query = "", clearVisible = false), drawerSearchState(open = false, query = null))
    }
}

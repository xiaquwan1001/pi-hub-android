package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 抽屉工作区工具栏短暂气泡（drawer-toolbar-parity-r1）：三键仅图标、点击/切档弹 1.5 s 气泡。
 *
 * 纯函数口径：时长对齐 web `toast(workspaceSortLabel(next), 1500)`；刷新文案区分动作/结果，
 * 失败不冒充成功（留给既有错误横幅）。
 */
class DrawerToolbarHintTest {

    /** 1. 气泡时长固定 1.5 s（与 web 排序切档 toast 同值）。 */
    @Test
    fun hintDurationMatchesWebToast() {
        assertEquals(1500L, DRAWER_HINT_MS)
    }

    /** 2. 刷新点击文案走 i18n 键（zh-CN 基准）。 */
    @Test
    fun refreshStartHintUsesI18nKey() {
        assertEquals("正在刷新…", drawerRefreshStartHint())
    }

    /** 3. 刷新结果：成功给「已刷新」，失败返回 null（不冒充成功、不盖住错误横幅）。 */
    @Test
    fun refreshDoneHintOnlyOnSuccess() {
        assertEquals("已刷新", drawerRefreshDoneHint(serverOk = true))
        assertNull(drawerRefreshDoneHint(serverOk = false))
    }

    /** 4. 排序气泡显示当前档位文案（复用 workspaceSortLabel 单一来源，与无障碍文案同源）。 */
    @Test
    fun sortHintMatchesCurrentLabel() {
        assertEquals(workspaceSortLabel(WorkspaceSortMode.RECENT), "排序：最近活跃")
        assertEquals(workspaceSortLabel(WorkspaceSortMode.INTERACTION), "排序：客户端交互")
        assertEquals(workspaceSortLabel(WorkspaceSortMode.SIZE), "排序：工作区体积")
    }

    /** 5. 一键已读气泡文案沿用既有键（不新增常驻 uiNotice 文案）。 */
    @Test
    fun markAllReadHintUsesExistingDoneKey() {
        assertEquals("已全部标为已读", Strings.t("drawer.markAllRead.done"))
    }
}

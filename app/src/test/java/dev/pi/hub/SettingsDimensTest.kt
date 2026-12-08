package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 设置页布局刻度（crossalign-r1 A1 §1.4）：这几个值本身就是验收口径
 * （审计 `SETTINGS-AUDIT.md` §1.4 的第 1/3/4/7 条），改数字等于改契约，所以钉一条测试。
 */
class SettingsDimensTest {

    @Test
    fun 页边距是A1规定的20dp() {
        assertEquals(20f, SettingsDimens.PageMargin.value, 0.01f)
    }

    @Test
    fun 卡内内边距是14dp_决定第二条内容线34dp() {
        assertEquals(14f, SettingsDimens.CardPadding.value, 0.01f)
        assertEquals(
            34f,
            SettingsDimens.PageMargin.value + SettingsDimens.CardPadding.value,
            0.01f,
        )
    }

    @Test
    fun 可点行最小高达到48dp点按区() {
        assertEquals(48f, SettingsDimens.RowMinHeight.value, 0.01f)
    }

    @Test
    fun 图标槽等于16dp图标加8dp间隔() {
        assertEquals(24f, SettingsDimens.IconSlot.value, 0.01f)
    }

    @Test
    fun 间距刻度只有48162432() {
        val gaps = listOf(
            SettingsDimens.GapInner,
            SettingsDimens.GapRow,
            SettingsDimens.GapSection,
            SettingsDimens.GapPage,
            SettingsDimens.GapBottom,
        ).map { it.value }
        assertEquals(listOf(4f, 8f, 16f, 24f, 32f), gaps)
    }
}

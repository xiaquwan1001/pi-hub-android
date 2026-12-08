package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 横幅限高（thinking-status-r1 T4）：多行 `/help` 只能占屏高 30%，单行短消息按内容高度不受影响。
 * 数字本身是验收口径（不遮顶栏），所以钉成测试。
 */
class BannerHeightTest {

    @Test
    fun 真机362x797dp下横幅上限约四分之一屏() {
        // 362x797dp（1200x2640 @ 530dpi）实测：239dp ≈ 10 行 12sp，足够读完 /help 前几条
        assertEquals(239, bannerMaxHeightDp(797))
    }

    @Test
    fun 上限始终不超过屏高三分之一() {
        for (h in listOf(400, 640, 800, 1000, 1440)) {
            assertTrue("screen=$h", bannerMaxHeightDp(h) <= h / 3)
        }
    }

    @Test
    fun 小屏分屏也不低于72dp下限() {
        assertEquals(72, bannerMaxHeightDp(200))
        assertEquals(72, bannerMaxHeightDp(240))
    }
}

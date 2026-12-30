package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 跨端共享常量（client-audit 02 R2 §6）：`endpoints.json#shared` 生成到 [ProtocolGenerated.Shared]，
 * 业务别名（附件配额 / 图片压缩 / 搜索补拉 / 工作区档位）必须全部指向生成物而不是各自写死数字。
 */
class SharedConstantsTest {

    @Test
    fun `生成物 Shared 冻结口径值（图片 1568-82、附件 5-4-32MB、搜索补拉、工作区 7-30 天）`() {
        assertEquals(1568, ProtocolGenerated.Shared.IMAGE_MAX_EDGE)
        assertEquals(82, ProtocolGenerated.Shared.IMAGE_QUALITY)
        assertEquals(5, ProtocolGenerated.Shared.ATTACHMENTS_MAX)
        assertEquals(4, ProtocolGenerated.Shared.ATTACHMENTS_MAX_IMAGES)
        assertEquals(32L * 1024 * 1024, ProtocolGenerated.Shared.ATTACHMENTS_MAX_BYTES)
        assertEquals(5, ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_PAGES)
        assertEquals(400, ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_ROWS)
        assertEquals(2, ProtocolGenerated.Shared.SEARCH_BACKFILL_ZERO_STREAK)
        assertEquals(100, ProtocolGenerated.Shared.SEARCH_BACKFILL_PAGE_SIZE)
        assertEquals(250L, ProtocolGenerated.Shared.SEARCH_BACKFILL_DEBOUNCE_MS)
        assertEquals(listOf(7, 30), ProtocolGenerated.Shared.WORKSPACE_TIER_DAYS)
        assertEquals(7, ProtocolGenerated.Shared.WORKSPACE_TIER_WARM_DAYS)
        assertEquals(30, ProtocolGenerated.Shared.WORKSPACE_TIER_COLD_DAYS)
    }

    @Test
    fun `业务别名与生成物一致（附件配额、搜索补拉、工作区档位）`() {
        assertEquals(ProtocolGenerated.Shared.ATTACHMENTS_MAX, MAX_ATTACHMENTS)
        assertEquals(ProtocolGenerated.Shared.ATTACHMENTS_MAX_IMAGES, MAX_IMAGE_ATTACHMENTS)
        assertEquals(ProtocolGenerated.Shared.ATTACHMENTS_MAX_BYTES, MAX_ATTACHMENT_BYTES)
        assertEquals(ProtocolGenerated.Shared.SEARCH_BACKFILL_DEBOUNCE_MS, SEARCH_BACKFILL_DEBOUNCE_MS)
        assertEquals(ProtocolGenerated.Shared.SEARCH_BACKFILL_PAGE_SIZE, SEARCH_BACKFILL_PAGE_SIZE)
        assertEquals(ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_PAGES, SEARCH_BACKFILL_MAX_PAGES)
        assertEquals(ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_ROWS, SEARCH_BACKFILL_MAX_ROWS)
        assertEquals(ProtocolGenerated.Shared.SEARCH_BACKFILL_ZERO_STREAK, SEARCH_BACKFILL_ZERO_STREAK_STOP)
        assertEquals(ProtocolGenerated.Shared.WORKSPACE_TIER_WARM_DAYS, TIER_WARM_DAYS)
        assertEquals(ProtocolGenerated.Shared.WORKSPACE_TIER_COLD_DAYS, TIER_COLD_DAYS)
    }
}

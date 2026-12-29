package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-24 / B-33（U11=A / R-6）：token 与窗口格式、耗时、用量统计字段表。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/format-tokens.json`、
 * `pending/format-context-window.json`、`pending/usage-stats.json`；
 * 坏样本：`pending/bad-samples.json#bad-turn-usage-format-tokens-9999-mismatch`、`#bad-usage-stats-missing-model`。
 */
class StatsTest {

    /* ---------- B-24 formatTokens / formatContextWindow / formatTurnSeconds ---------- */

    @Test
    fun `format-tokens-9999：k 阈值统一 1000（旧安卓 10_000 会吐 9999）`() {
        assertEquals("10.0k", formatTokens(9_999))
    }

    @Test
    fun `format-tokens-10000 与 1m`() {
        assertEquals("10.0k", formatTokens(10_000))
        assertEquals("1.00M", formatTokens(1_000_000))
        assertEquals("1.0k", formatTokens(1_000))
        assertEquals("0", formatTokens(0))
        assertEquals("980", formatTokens(980))
    }

    @Test
    fun `坏样本 bad-turn-usage-format-tokens-9999-mismatch：9999 不得原样吐出`() {
        assertFalse("9999 必须折算成 k", formatTokens(9_999) == "9999")
        assertTrue(formatTokens(9_999).endsWith("k"))
    }

    @Test
    fun `format-context-window-1m：窗口是档位（1M 与 200k），不是测量值`() {
        assertEquals("1M", formatContextWindow(1_000_000))
        assertEquals("200k", formatContextWindow(200_000))
        assertEquals("8k", formatContextWindow(8_000))
        assertEquals("980", formatContextWindow(980))
        assertEquals("", formatContextWindow(0))
    }

    @Test
    fun `坏样本：窗口写成 1_00M 必须红（档位不带两位小数）`() {
        assertFalse(formatContextWindow(1_000_000) == "1.00M")
        assertEquals("1.5M", formatContextWindow(1_500_000))
        assertEquals("1.5k", formatContextWindow(1_500))
    }

    @Test
    fun `formatTurnSeconds：秒口径、缺数据不出字`() {
        assertEquals("3.7s", formatTurnSeconds(3_700))
        assertEquals("", formatTurnSeconds(null))
        assertEquals("", formatTurnSeconds(-1))
        assertEquals("1m05s", formatTurnSeconds(65_000))
    }

    /* ---------- B-33 usageStatRows / usageActionTarget ---------- */

    private val fullStats = UsageStatInput(
        contextUsage = UsageContextInput(percent = 16.0, tokens = 160_000, contextWindow = 1_000_000),
        model = "claude-sonnet",
        tokens = UsageTokenCounts(input = 1000, cacheRead = 4000, output = 2000, total = 7000),
        totalMessages = 8,
        toolCalls = 3,
        thinkingBlocks = 2,
        userMessages = 4,
        cost = 1.235,
        tokensPerSecond = 100.24,
        cacheHitRate = 0.8,
    )

    @Test
    fun `usage-stat-rows-full：字段表逐值逐序`() {
        assertEquals(
            listOf(
                MetricRow("context", "160.0k/1M"),
                MetricRow("model", "claude-sonnet"),
                MetricRow("tokensInput", "1.0k"),
                MetricRow("tokensCacheRead", "4.0k"),
                MetricRow("tokensOutput", "2.0k"),
                MetricRow("tokensTotal", "7.0k"),
                MetricRow("messages", "8"),
                MetricRow("toolThinking", "5"),
                MetricRow("userMessages", "4"),
                MetricRow("cost", "\$1.235"),
                MetricRow("speed", "100.2 tok/s"),
                MetricRow("cacheHit", "80.0%"),
            ),
            usageStatRows(fullStats),
        )
    }

    @Test
    fun `usage-stat-rows-no-model：缺字段就不出行（不编数字）`() {
        val stats = UsageStatInput(
            contextUsage = UsageContextInput(percent = 0.0, tokens = 0, contextWindow = 200_000),
            cost = 0.5,
        )
        assertEquals(
            listOf(
                MetricRow("context", "0/200k"),
                MetricRow("cost", "\$0.500"),
            ),
            usageStatRows(stats),
        )
    }

    @Test
    fun `坏样本 bad-usage-stats-missing-model：缺字段行或格式不同源必须红`() {
        val rows = usageStatRows(fullStats)
        assertFalse("model 行必须出现", rows.none { it.field == "model" })
        assertTrue("字段集必须齐全", rows.size == 12)
        // 同源：context 合并行走 formatTokens/formatContextWindow（160.0k/1M，不是 1.00M）
        assertEquals("160.0k/1M", rows.first { it.field == "context" }.value)
        assertEquals("5", rows.first { it.field == "toolThinking" }.value)
    }

    @Test
    fun `usage-action-target：点每轮用量统一去打开弹层并定位本轮`() {
        assertEquals(UsageActionTarget(open = "usage-dialog", focus = "current-turn"), usageActionTarget())
    }

    @Test
    fun `stats 缺席返回空表（不崩）`() {
        assertTrue(usageStatRows(null).isEmpty())
    }

    @Test
    fun `RemoteStats 适配器：服务端 stats 字段进同一张表`() {
        val remote = RemoteStats(
            totalMessages = 8,
            toolCalls = 3,
            thinkingBlocks = 2,
            userMessages = 4,
            tokens = UsageInfo(input = 1000, output = 2000, cacheRead = 4000, totalTokens = 7000),
            costUsd = 1.235,
            contextUsage = ContextUsage(tokens = 160_000, contextWindow = 1_000_000, percent = 16.0),
            tokensPerSecond = 100.24,
            cacheHitRate = 0.8,
        )
        assertEquals(usageStatRows(fullStats), usageStatRows(remote.toUsageStatInput("claude-sonnet")))
    }
}

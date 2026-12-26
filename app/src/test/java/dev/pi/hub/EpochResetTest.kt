package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * P2：契约 C-CONN §2（`docs/PROTOCOL.md`「命名空间」）的**游标归零矩阵**（纯函数 [planEpochReset]）。
 *
 * 背景（`docs/archive/android-dup-report/RESEARCH.md` §1 面 2 / §2 R1）：`live.epoch` 变了表示服务端换了
 * seq 命名空间（hub 重启 / 会话对象重建），契约要求客户端把游标归零；安卓解析层以前把 epoch 丢了，
 * 重连拿着旧游标去撞新命名空间 ⇒ 服务端 `gapFrom` 两条判据都不命中 ⇒ 不发 gap、直接回放新帧 ⇒
 * 同一段正文再建一条 item。
 *
 * 这张矩阵钉死三件事：
 * ① epoch 变（含首次拿到非空）⇒ 归零到 0；② 同 epoch ⇒ 游标原样（正常重连不能反复要窗口）；
 * ③ 缺字段/空串（老服务端、legacy 注释帧）⇒ 游标原样（不能拿一个缺失字段乱归零）。
 */
class EpochResetTest {

    @Test
    fun `epoch 变了就归零（含首次拿到非空）`() {
        // hub 重启 / 会话对象重建：旧命名空间的 200 对新对象毫无意义 ⇒ 0
        assertEquals(0L, planEpochReset(prevEpoch = "A", nextEpoch = "B", lastSeq = 200L))
        // 首次拿到非空 epoch 也要归零（上次没记录）——这里也是「重连后第一次确认真实命名空间」
        assertEquals(0L, planEpochReset(prevEpoch = null, nextEpoch = "B", lastSeq = 200L))
        // 空串当「没有记录」
        assertEquals(0L, planEpochReset(prevEpoch = "", nextEpoch = "B", lastSeq = 200L))
        // 游标本来就 0：归零后仍是 0
        assertEquals(0L, planEpochReset(prevEpoch = "A", nextEpoch = "B", lastSeq = 0L))
    }

    @Test
    fun `同 epoch 保持游标不动（正常重连不能重放窗口）`() {
        assertEquals(200L, planEpochReset(prevEpoch = "B", nextEpoch = "B", lastSeq = 200L))
        assertEquals(41L, planEpochReset(prevEpoch = "e1", nextEpoch = "e1", lastSeq = 41L))
        // 未收到任何事件（lastSeq 还是 0）：保持 0
        assertEquals(0L, planEpochReset(prevEpoch = "B", nextEpoch = "B", lastSeq = 0L))
    }

    @Test
    fun `缺 epoch 或空串时保持游标不动（老服务端不能乱归零）`() {
        // 老服务端 / legacy 注释帧不给 epoch：解析层交回 null，这里必须原样返回
        assertEquals(200L, planEpochReset(prevEpoch = "B", nextEpoch = null, lastSeq = 200L))
        assertEquals(200L, planEpochReset(prevEpoch = null, nextEpoch = null, lastSeq = 200L))
        // 空串/空白同样当缺失
        assertEquals(200L, planEpochReset(prevEpoch = "B", nextEpoch = "", lastSeq = 200L))
        assertEquals(200L, planEpochReset(prevEpoch = null, nextEpoch = "   ", lastSeq = 200L))
    }

    @Test
    fun `归零后的游标是 0 而不是旧值的最小值`() {
        // 不能写成 minOf(lastSeq, …) 之类的「保守」取值：契约说的是归零，后续重连必须带 since=0
        assertEquals(0L, planEpochReset(prevEpoch = "A", nextEpoch = "B", lastSeq = 1L))
        assertEquals(0L, planEpochReset(prevEpoch = "A", nextEpoch = "B", lastSeq = 999_999L))
    }
}

package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * attach-echo-r1 lane A §3：`user_message` 回显与本机乐观气泡的去重（纯函数护栏）。
 *
 * 桌面 TUI 是会话写者时 hub 只跟随，桌面手敲 / 插件注入 / 排队那句都靠补发的 `user_message` 实时上屏；
 * 但本机刚发出去的那条界面上已经有乐观气泡，回显只能**确认**它（`pending` 落下），不许再开第二条。
 * 判据 = 最近 [USER_ECHO_SCAN_MAX] 条、[USER_ECHO_WINDOW_MS] 毫秒内的 `role==user && pending`
 * 且正文键相同（带附件时乐观气泡与回显的尾注写法不同，见 r13 #4）。
 */
class UserEchoPlanTest {

    private val now = 1_000_000L

    private fun user(
        key: Long,
        text: String,
        pending: Boolean = false,
        sentAtMs: Long = 0L,
    ) = ChatMessage(key = key, role = "user", text = text, pending = pending, sentAtMs = sentAtMs)

    private fun assistant(key: Long, text: String = "好") =
        ChatMessage(key = key, role = "assistant", text = text)

    // ------------------------- 命中 ⇒ 确认，不新增 -------------------------

    @Test
    fun `窗内同文本的乐观气泡被确认且下标正确`() {
        val messages = listOf(
            user(1L, "早先的话"),
            assistant(2L),
            user(3L, "跑个长任务", pending = true, sentAtMs = now - 1_000),
        )
        val plan = planUserEcho(messages, "跑个长任务", tsIso = null, nowMs = now)
        assertEquals(UserEchoPlan.Confirm(2, 0L), plan)
    }

    @Test
    fun `确认后只把那一条标成已确认不新增第二条`() {
        val messages = listOf(
            user(1L, "跑个长任务", pending = true, sentAtMs = now - 1_000),
        )
        val plan = planUserEcho(messages, "跑个长任务", tsIso = "2026-12-12T08:00:00.000Z", nowMs = now)
        assertTrue(plan is UserEchoPlan.Confirm)
        val confirmed = confirmUserEcho(messages.single(), "跑个长任务", (plan as UserEchoPlan.Confirm).tsMs)
        val after = messages.toMutableList().also { it[plan.index] = confirmed }
        assertEquals(1, after.size)
        assertFalse(after.single().pending)
        // 时刻换成服务端 ts（ISO → ms），不再是本机发送时刻
        assertTrue(after.single().sentAtMs > now)
        assertEquals(1L, after.single().key)
    }

    @Test
    fun `带附件时按正文键命中（尾注写法不同也算同一条）`() {
        val optimistic = ChatMessage(
            key = 5L,
            role = "user",
            text = "看这份文档",
            attachments = listOf(MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false)),
            pending = true,
            sentAtMs = now - 500,
        )
        val plan = planUserEcho(listOf(optimistic), "看这份文档\n\n[附件] /home/u/uploads/a.pdf", nowMs = now)
        assertEquals(UserEchoPlan.Confirm(0, 0L), plan)
        val confirmed = confirmUserEcho(optimistic, "看这份文档\n\n[附件] /home/u/uploads/a.pdf")
        // 展示正文剥掉尾注、本地附件元数据与回显路径都在、气泡仍是一条
        assertEquals("看这份文档", confirmed.text)
        assertEquals("a.pdf", confirmed.attachments.single().name)
        assertEquals("/home/u/uploads/a.pdf", confirmed.attachments.single().hubPath)
        assertFalse(confirmed.pending)
    }

    // ------------------------- 未命中 ⇒ 追加 -------------------------

    @Test
    fun `超窗的乐观气泡不参与确认`() {
        val messages = listOf(
            user(1L, "同一句话", pending = true, sentAtMs = now - USER_ECHO_WINDOW_MS - 1),
        )
        assertEquals(UserEchoPlan.Append, planUserEcho(messages, "同一句话", nowMs = now))
    }

    @Test
    fun `恰好窗内（边界）仍算命中`() {
        val messages = listOf(
            user(1L, "同一句话", pending = true, sentAtMs = now - USER_ECHO_WINDOW_MS),
        )
        assertEquals(UserEchoPlan.Confirm(0, 0L), planUserEcho(messages, "同一句话", nowMs = now))
    }

    @Test
    fun `文本不同不确认`() {
        val messages = listOf(
            user(1L, "跑个长任务", pending = true, sentAtMs = now - 1_000),
        )
        assertEquals(UserEchoPlan.Append, planUserEcho(messages, "跑个短任务", nowMs = now))
        assertEquals(UserEchoPlan.Append, planUserEcho(messages, "跑个长任务了", nowMs = now))
    }

    @Test
    fun `已确认过的旧消息不参与确认`() {
        val messages = listOf(
            user(1L, "跑个长任务", pending = false, sentAtMs = now - 1_000),
        )
        assertEquals(UserEchoPlan.Append, planUserEcho(messages, "跑个长任务", nowMs = now))
    }

    @Test
    fun `空列表必追加`() {
        assertEquals(UserEchoPlan.Append, planUserEcho(emptyList(), "你好", nowMs = now))
    }

    @Test
    fun `超窗的历史消息不挡更近的乐观气泡（只认未确认那条）`() {
        val messages = listOf(
            user(1L, "同一句话", pending = true, sentAtMs = now - 10 * USER_ECHO_WINDOW_MS),
            assistant(2L),
            user(3L, "同一句话", pending = true, sentAtMs = now - 2_000),
        )
        assertEquals(UserEchoPlan.Confirm(2, 0L), planUserEcho(messages, "同一句话", nowMs = now))
    }

    @Test
    fun `只看最近 200 条（更早的同文本乐观气泡不算命中）`() {
        val older = (1..250L).map { user(it, "旧消息 $it", pending = true, sentAtMs = now - 1_000) }
        val recent = (251L..259L).map { user(it, "新消息 $it") } +
            user(260L, "窗内那句", pending = true, sentAtMs = now - 1_000)
        val messages = older + recent
        assertEquals(
            UserEchoPlan.Append,
            planUserEcho(messages, "旧消息 1", nowMs = now),
        )
        // 窗内（最近 200 条）那条同文本仍能命中，下标指向它
        assertEquals(
            UserEchoPlan.Confirm(259, 0L),
            planUserEcho(messages, "窗内那句", nowMs = now),
        )
    }

    @Test
    fun `时刻未知的乐观气泡不确认`() {
        // sentAtMs = 0 是「时刻不知道」：宁可变两条，也不拿很久以前的一句话乱确认
        val messages = listOf(user(1L, "跑个长任务", pending = true, sentAtMs = 0L))
        assertEquals(UserEchoPlan.Append, planUserEcho(messages, "跑个长任务", nowMs = now))
    }

    // ------------------------- source 两两组合 -------------------------

    @Test
    fun `source 缺省与 attach 行为一致`() {
        val messages = listOf(
            user(1L, "跑个长任务", pending = true, sentAtMs = now - 800),
            assistant(2L),
        )
        val attach = planUserEcho(messages, "跑个长任务", tsIso = null, nowMs = now, source = "attach")
        val spawn = planUserEcho(messages, "跑个长任务", tsIso = null, nowMs = now, source = null)
        val legacy = planUserEcho(messages, "跑个长任务", tsIso = null, nowMs = now)
        assertEquals(attach, spawn)
        assertEquals(spawn, legacy)
        val other = planUserEcho(messages, "别的话", nowMs = now, source = "attach")
        assertEquals(UserEchoPlan.Append, other)
    }

    @Test
    fun `非法或缺失的 ts 不清掉原时刻`() {
        assertEquals(0L, echoTsMs(null))
        assertEquals(0L, echoTsMs("not-a-timestamp"))
        val optimistic = user(1L, "你好", pending = true, sentAtMs = now - 100)
        val confirmed = confirmUserEcho(optimistic, "你好", tsMs = echoTsMs("坏值"))
        assertEquals(now - 100, confirmed.sentAtMs)
        // 合法 ISO 正常解析（attach 回声的 ts 就是这个形状）
        assertEquals(1_000L, echoTsMs("1970-01-01T00:00:01.000Z"))
    }
}

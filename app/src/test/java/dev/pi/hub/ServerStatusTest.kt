package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * dual-client-align-r2 B-22（R-6）：连接状态详情视图（token 必须掩码，不泄明文）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/server-status.json`
 * （`server-status-ok` / `-checking` / `-error` / `-token-masked`）；
 * 坏样本：`pending/bad-samples.json#bad-server-status-plaintext-token`。
 */
class ServerStatusTest {

    @Test
    fun `server-status-ok：已连接未在检查即 green`() {
        assertEquals(
            ServerStatusView(status = "green", token = "abcd…ijkl", baseUrl = "http://h:1", error = ""),
            serverStatusView(serverOk = true, checking = false, error = null, token = "abcdefghijkl", baseUrl = "http://h:1"),
        )
    }

    @Test
    fun `server-status-checking：检查中压过 serverOk`() {
        assertEquals(
            ServerStatusView(status = "yellow-checking", token = "", baseUrl = "", error = ""),
            serverStatusView(serverOk = false, checking = true, error = null, token = "", baseUrl = ""),
        )
        assertEquals("checking 压过 serverOk", "yellow-checking", serverStatusView(serverOk = true, checking = true, error = null, token = "", baseUrl = "").status)
    }

    @Test
    fun `server-status-error：未连上且有错即 red 并把错误原样带出`() {
        assertEquals(
            ServerStatusView(status = "red", token = "…", baseUrl = "http://h:1", error = "boom"),
            serverStatusView(serverOk = false, checking = false, error = "boom", token = "short", baseUrl = "http://h:1"),
        )
    }

    @Test
    fun `server-status-token-masked：长 token 只露前 4 后 4`() {
        assertEquals(
            ServerStatusView(status = "green", token = "secr…alue", baseUrl = "http://x", error = ""),
            serverStatusView(serverOk = true, checking = false, error = null, token = "secret-token-value", baseUrl = "http://x"),
        )
    }

    @Test
    fun `坏样本 bad-server-status-plaintext-token：原样返回完整 token 必须红`() {
        val view = serverStatusView(serverOk = true, checking = false, error = null, token = "secret-token-value", baseUrl = "http://x")
        assertFalse(view.token == "secret-token-value")
        assertFalse("不得包含完整 token", view.token.contains("secret-token-value"))
    }

    @Test
    fun `maskToken：长度 8 以内一律只给省略号（短 token 不露字符）`() {
        assertEquals("…", maskToken("12345678"))
        assertEquals("…", maskToken("short"))
        assertEquals("", maskToken(""))
        assertEquals("", maskToken(null))
        assertEquals("abcd…wxyz", maskToken("abcdefghijklmnopqrstuvwxyz"))
    }

    @Test
    fun `未连上且无错误时并入 red（与 web 三态同值）`() {
        assertEquals("red", serverStatusView(serverOk = false, checking = false, error = null, token = "", baseUrl = "").status)
    }
}

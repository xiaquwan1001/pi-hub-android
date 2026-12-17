package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r13 lane A-LIVE（U4 安卓侧）：全局事件流（`GET /v1/events`，契约 id `global-events`）。
 *
 * 钉住三组：
 * - `globalFrameKind`：全局流只消费四类全局帧（`session_live` / `live_sessions` / `session_added` /
 *   `session_deleted`），会话增量（`text_delta` / `user_message` / `closed` …）一律忽略（不串会话消息）；
 * - `applyLiveStatusFrameToState`：**没有当前会话**（`currentId == null`）时收到全局帧也照样更新
 *   抽屉行 + `activeSettings.liveSessions` + `liveCount`，组头指示器 [workspaceGroupIndicator] 实时变蓝转圈；
 * - 源码锚点：`Api.globalEvents` 走 `ProtocolPaths.path("global-events")`（无契约路径字面量）、
 *   `ViewModel.startGlobalSse` 在 `connect` 起流（不依赖 `peek.follow`）、切主机/退后台/清盘断开重连。
 */
class GlobalLiveSseTest {

    private fun item(
        id: String,
        live: Boolean = false,
        status: String? = null,
        lastStatus: String? = null,
        liveness: String? = null,
        inactive: Boolean = false,
        cwd: String? = "/w",
    ) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = "2026-12-17T10:00:00.000Z",
        createdAt = null,
        live = live,
        status = status,
        lastStatus = lastStatus,
        inactive = inactive,
        liveness = liveness,
    )

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    // ---------- 1. 全局帧类别真值表 ----------

    @Test
    fun `全局流只认四类全局帧，会话增量与未知帧一律忽略`() {
        assertEquals(GlobalFrameKind.LIVE, globalFrameKind("session_live"))
        assertEquals(GlobalFrameKind.SNAPSHOT, globalFrameKind("live_sessions"))
        assertEquals(GlobalFrameKind.ADDED, globalFrameKind("session_added"))
        assertEquals(GlobalFrameKind.DELETED, globalFrameKind("session_deleted"))
        // 全局流不投递这些；真收到也绝不应用到会话缓冲（不串会话消息）
        for (ignored in listOf(
            "text_delta", "thinking_delta", "status", "user_message", "closed",
            "heartbeat", "ui_request", "tool_start", "settled", "", null,
        )) {
            assertEquals("$ignored 应被全局流忽略", GlobalFrameKind.IGNORED, globalFrameKind(ignored))
        }
    }

    // ---------- 2. 无当前会话也更新活跃清单 + 组头 ----------

    @Test
    fun `没有当前会话时 live_sessions 快照也更新活跃清单与组头蓝转圈`() {
        val st = UiState(
            activeHostId = "h1",
            currentId = null,
            sessions = listOf(item("s1", cwd = "/w"), item("s2", cwd = "/w")),
            activeSettings = ActiveSettingsState(hostId = "h1"),
        )
        val raw = """
            {"type":"live_sessions","sessions":[
              {"id":"s1","cwd":"/w","live":true,"status":"running","lastStatus":"running",
               "isStreaming":true,"isCompacting":false,"parked":false,"liveness":"active","inactive":false}
            ]}
        """.trimIndent()
        val next = applyLiveStatusFrameToState(st, raw)
        // 活跃清单（设置页 + liveCount 数据源）与抽屉行都从全局帧落行
        assertEquals(listOf("s1"), next.activeSettings.liveSessions.map { it.id })
        assertEquals("active", next.activeSettings.liveSessions.single().liveness)
        val row = next.sessions.first { it.id == "s1" }
        assertTrue(row.live)
        assertEquals("running", row.status)
        assertEquals("active", effectiveLiveness(row))
        // 组头指示器直接吃 sessions 行：无当前会话、无 per-session SSE 也立刻蓝转圈
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceGroupIndicator(next.sessions, readAt = emptyMap(), newestSessionIds = emptySet()),
        )
        // 没被快照命中的另一行不假造 live
        assertFalse(next.sessions.first { it.id == "s2" }.live)
    }

    @Test
    fun `session_live 增量在无当前会话时同样落行，live false 从活跃清单删行`() {
        val st = UiState(
            activeHostId = "h1",
            currentId = null,
            sessions = listOf(item("s1", cwd = "/w")),
            activeSettings = ActiveSettingsState(
                hostId = "h1",
                settings = HubSettings(liveCount = 0),
                liveSessions = listOf(item("s1", live = true, status = "running", liveness = "active")),
            ),
        )
        val running = """
            {"type":"session_live","id":"s1","cwd":"/w","live":true,"status":"thinking",
             "lastStatus":"running","isStreaming":true,"isCompacting":false,"parked":false,
             "liveness":"active","inactive":true}
        """.trimIndent()
        val up = applyLiveStatusFrameToState(st, running)
        assertEquals("thinking", up.sessions.single().status)
        assertTrue("inactive 字段要落到抽屉行（live_sessions/session_live 行含 inactive）", up.sessions.single().inactive)
        assertEquals(listOf("s1"), up.activeSettings.liveSessions.map { it.id })
        assertEquals("active", up.activeSettings.liveSessions.single().liveness)
        assertEquals(1, up.activeSettings.settings?.liveCount)

        val stopped = """{"type":"session_live","id":"s1","live":false,"status":"idle","lastStatus":"done"}"""
        val down = applyLiveStatusFrameToState(up, stopped)
        assertTrue("live:false ⇒ 活跃清单删行", down.activeSettings.liveSessions.isEmpty())
        assertEquals(0, down.activeSettings.settings?.liveCount)
        assertFalse(down.sessions.single().live)
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(down.sessions, readAt = emptyMap(), newestSessionIds = emptySet()),
        )
    }

    @Test
    fun `未知帧或缺 id 的帧不改状态（幂等同一实例）`() {
        val st = UiState(activeHostId = "h1", sessions = listOf(item("s1")))
        assertSame(st, applyLiveStatusFrameToState(st, """{"type":"status","id":"s1","status":"running"}"""))
        assertSame(st, applyLiveStatusFrameToState(st, """{"type":"session_live","live":true}"""))
        assertSame(st, applyLiveStatusFrameToState(st, "not json"))
    }

    // ---------- 3. SSE 解析：全局流握手（`: live` + live 边界 + 无 id 行帧） ----------

    @Test
    fun `全局流握手：live 注释与边界帧之后的无 id 帧照常交付`() {
        val parser = SseStreamParser(firstConnect = true)
        assertTrue(parser.line(": live") is SseStreamFrame.Live)
        assertTrue(parser.line("") !is SseStreamFrame.Event)
        parser.line("""data:{"type":"live","epoch":null,"ts":1}""")
        val boundary = parser.line("")
        assertTrue(boundary is SseStreamFrame.Live)
        assertNull("全局流边界帧无 since（无回放）", (boundary as SseStreamFrame.Live).since)
        assertNull("epoch:null 不编造命名空间", boundary.epoch)
        parser.line("""data:{"type":"live_sessions","sessions":[]}""")
        val snapshot = parser.line("")
        assertNotNull(snapshot)
        assertTrue(snapshot is SseStreamFrame.Event)
        assertEquals("无 id: 行的全局帧 seq = -1", -1L, (snapshot as SseStreamFrame.Event).seq)
        assertEquals("live_sessions", sseFrameType(snapshot.raw))
        parser.line("""data:{"type":"session_live","id":"s1","live":true}""")
        val delta = parser.line("")
        assertTrue(delta is SseStreamFrame.Event)
        assertEquals("session_live", sseFrameType((delta as SseStreamFrame.Event).raw))
    }

    // ---------- 4. 源码锚点：接线（不依赖 peek.follow / 切主机断开 / 不走路径字面量） ----------

    @Test
    fun `源码锚点：Api 走契约 id 且不留路径字面量`() {
        val api = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        val start = api.indexOf("suspend fun globalEvents(")
        assertTrue("Api.kt 缺 globalEvents", start >= 0)
        val body = api.substring(start, api.indexOf("private suspend fun readSseStream(", start))
        assertTrue(body.contains("ProtocolPaths.path(\"global-events\")"))
        assertTrue("globalEvents 要复用共用读循环 readSseStream", body.contains("readSseStream("))
        assertTrue(body.contains("firstConnect = true"))
        assertFalse("globalEvents 不得手抄 /v1/events", api.contains("\"/v1/events\""))
        // 共用读循环带认证 + callTimeout 清零 + 解析器（全局/会话同一套连接与超时口径）
        val read = api.substring(api.indexOf("private suspend fun readSseStream("))
        assertTrue(read.contains("header(\"authorization\", \"Bearer \${cfg.token}\")"))
        assertTrue(read.contains("callTimeout(0, TimeUnit.MILLISECONDS)"))
        assertTrue(read.contains("SseStreamParser(firstConnect)"))
    }

    @Test
    fun `源码锚点：connect 起全局流，不依赖 peek follow；切主机与退出断开`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        val connect = fnBody(vm, "connect")
        assertTrue("connect 要在连接目标就绪时起全局流", connect.contains("startGlobalSse()"))
        val start = fnBody(vm, "startGlobalSse")
        assertFalse("全局流不得以 peek.follow 为前置", start.contains("peek"))
        assertFalse("全局流不得依赖当前会话 id", start.contains("currentId"))
        assertTrue(start.contains("apiNow.globalEvents("))
        assertTrue(start.contains("applyGlobalEvent(obj)"))
        assertTrue("重连要按退避（与服务端契约 C-CONN §5 同口径）", start.contains("sseBackoffMs(fails)"))
        assertTrue("404 旧服务端要静默停订", start.contains("shouldGiveUp(code)"))
        val applyGlobal = fnBody(vm, "applyGlobalEvent")
        for (kind in listOf("GlobalFrameKind.LIVE", "GlobalFrameKind.SNAPSHOT", "GlobalFrameKind.ADDED",
            "GlobalFrameKind.DELETED")) {
            assertTrue("applyGlobalEvent 缺 $kind", applyGlobal.contains(kind))
        }
        assertFalse("全局流不得碰 messages", applyGlobal.contains("messages"))
        assertTrue("selectHost 要断开全局流", fnBody(vm, "selectHost").contains("stopGlobalSse()"))
        assertTrue("applyEffectiveAddress 换地址要断开全局流", fnBody(vm, "applyEffectiveAddress").contains("stopGlobalSse()"))
        assertTrue("onCleared 要断开全局流", fnBody(vm, "onCleared").contains("stopGlobalSse()"))
        val resumed = fnBody(vm, "setAppResumed")
        assertTrue("回前台要重起全局流", resumed.contains("startGlobalSse()"))
        assertTrue("退后台要断开全局流", resumed.contains("stopGlobalSse()"))
        // onLiveStatusFrame 仍走纯函数（全局/会话两条流同一份处理器）
        assertTrue(fnBody(vm, "onLiveStatusFrame").contains("applyLiveStatusFrameToState(it, raw)"))
    }

    private fun fnBody(source: String, name: String): String {
        val start = source.indexOf("fun $name(")
        require(start >= 0) { "找不到 fun $name(" }
        val end = source.indexOf("\n    fun ", start + 1).let { if (it < 0) source.length else it }
        val alt = source.indexOf("\n    private fun ", start + 1).let { if (it < 0) source.length else it }
        val alt2 = source.indexOf("\n    override fun ", start + 1).let { if (it < 0) source.length else it }
        val stop = minOf(end, alt, alt2)
        return source.substring(start, stop)
    }
}

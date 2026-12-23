package dev.pi.hub

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r12 lane A2：`session_live` / `live_sessions` 全局帧解析与 active 优先判活（单测 `LiveFrameTest`）。
 *
 * 口径（PLAN dispatch-r12 §1.2 / §1.2b）：
 * - `liveness` 三态 active/parked/inactive，运行时 active 优先（isStreaming/isCompacting/active status）；
 * - 旧服务端只有 `parked` 布尔（无 `liveness`）时兼容：无 active 证据才显示「待唤醒」；
 * - `session_live live:false`：活跃清单删行（抽屉行只标非 live，不删历史会话）；
 * - `live_sessions` 快照全量替换活跃清单；未知字段/未知帧忽略。
 */
class LiveFrameTest {

    private fun item(
        id: String,
        live: Boolean = true,
        status: String? = null,
        lastStatus: String? = null,
        liveness: String? = null,
        parked: Boolean = false,
        isStreaming: Boolean = false,
        isCompacting: Boolean = false,
        inactive: Boolean = false,
        name: String? = null,
        cwd: String? = "/w",
    ) = SessionItem(
        id = id,
        name = name,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = "2026-12-16T10:00:00.000Z",
        createdAt = null,
        live = live,
        status = status,
        lastStatus = lastStatus,
        inactive = inactive,
        liveness = liveness,
        parked = parked,
        isStreaming = isStreaming,
        isCompacting = isCompacting,
    )

    private fun delta(raw: String): LiveStatusPatch {
        val frame = parseLiveStatusFrame(raw)
        assertNotNull("应解析成 session_live 帧: $raw", frame)
        return (frame as LiveStatusFrame.Delta).patch
    }

    private fun snapshot(raw: String): List<LiveStatusPatch> {
        val frame = parseLiveStatusFrame(raw)
        assertNotNull("应解析成 live_sessions 帧: $raw", frame)
        return (frame as LiveStatusFrame.Snapshot).rows
    }

    // ---------- 1. liveness 三态 + active 优先 ----------

    @Test
    fun `liveness 三态解析：active parked inactive 与未知值归一`() {
        assertEquals(
            "active",
            delta("""{"type":"session_live","id":"s1","live":true,"status":"running","isStreaming":true,"liveness":"active","parked":false}""").liveness,
        )
        assertEquals(
            "parked",
            delta("""{"type":"session_live","id":"s1","live":true,"status":"idle","isStreaming":false,"liveness":"parked","parked":true}""").liveness,
        )
        assertEquals(
            "inactive",
            delta("""{"type":"session_live","id":"s1","live":true,"status":"idle","liveness":"inactive","parked":false}""").liveness,
        )
        // 未知 liveness 值 ⇒ null（按旧口径兜底，不编造第四态）
        assertNull(normalizeLiveness("weird"))
        assertNull(
            delta("""{"type":"session_live","id":"s1","live":true,"liveness":"dancing"}""").liveness,
        )
    }

    @Test
    fun `active 优先：干活中（status-isStreaming-isCompacting-lastStatus）即使 liveness=parked 也绝不判待唤醒`() {
        // status=thinking + liveness=parked + parked=true（旧服务端 U4 误判形状）⇒ 仍 active
        assertEquals(
            "active",
            effectiveLiveness(
                live = true, status = "thinking", isStreaming = false, isCompacting = false,
                liveness = "parked", parked = true,
            ),
        )
        // isStreaming=true 覆盖 liveness=inactive
        assertEquals(
            "active",
            effectiveLiveness(
                live = true, status = "idle", isStreaming = true, isCompacting = false,
                liveness = "inactive", parked = false,
            ),
        )
        // isCompacting=true 覆盖 liveness=parked
        assertEquals(
            "active",
            effectiveLiveness(
                live = true, status = "idle", isStreaming = false, isCompacting = true,
                liveness = "parked", parked = true,
            ),
        )
        // lastStatus=running（服务端把在跑标在 lastStatus）同样算 active
        assertEquals(
            "active",
            effectiveLiveness(
                live = true, status = "idle", isStreaming = false, isCompacting = false,
                liveness = "parked", parked = true, lastStatus = "running",
            ),
        )
        // 非 live 恒 inactive
        assertEquals(
            "inactive",
            effectiveLiveness(
                live = false, status = "running", isStreaming = true, isCompacting = false,
                liveness = "active", parked = false,
            ),
        )
    }

    @Test
    fun `liveness 三态正常路径：idle parked ⇒ 待唤醒，idle inactive ⇒ 不活跃，active ⇒ 无待唤醒徽标`() {
        val parked = item(id = "p", status = "idle", liveness = "parked", parked = true)
        assertEquals("parked", effectiveLiveness(parked))
        assertEquals("待唤醒", sessionLivenessBadge(parked))
        assertEquals("待唤醒", liveRowStatusLabel(parked))

        val inactive = item(id = "i", status = "idle", liveness = "inactive")
        assertEquals("inactive", effectiveLiveness(inactive))
        assertNull("live 行的 inactive 不在抽屉冒充不活跃徽标", sessionLivenessBadge(inactive))
        assertEquals("不活跃", liveRowStatusLabel(inactive))

        val active = item(id = "a", status = "running", liveness = "active")
        assertEquals("active", effectiveLiveness(active))
        assertNull(sessionLivenessBadge(active))
        assertEquals("运行中", liveRowStatusLabel(active))

        val streaming = item(id = "s", status = "thinking", isStreaming = true, liveness = "parked", parked = true)
        assertEquals("active", effectiveLiveness(streaming))
        assertNull("active/streaming 中绝不显示待唤醒", sessionLivenessBadge(streaming))
        assertEquals("生成中", liveRowStatusLabel(streaming))

        val compacting = item(id = "c", status = "compacting", isCompacting = true, liveness = "parked", parked = true)
        assertNull(sessionLivenessBadge(compacting))
        assertEquals("生成中", liveRowStatusLabel(compacting))
    }

    // ---------- 2. parked 旧服务端兼容 ----------

    @Test
    fun `parked 旧服务端兼容：无 liveness 字段只有 parked 布尔`() {
        // 旧形状：没有 liveness 键，只有 parked:true
        val oldIdle = delta("""{"type":"session_live","id":"s1","live":true,"status":"idle","parked":true}""")
        assertNull("旧服务端缺 liveness 保持 null", oldIdle.liveness)
        assertTrue(oldIdle.parked)
        val rows = applyLivePatch(listOf(item("s1", status = "idle")), oldIdle)
        val row = rows.single()
        assertEquals("parked", row.liveness)
        assertTrue(row.parked)
        assertEquals("待唤醒", sessionLivenessBadge(row))

        // 旧服务端把干活中误标 parked:true（U4）⇒ 客户端 active 优先，不显示待唤醒
        val oldBusy = delta(
            """{"type":"session_live","id":"s2","live":true,"status":"thinking","isStreaming":true,"parked":true}""",
        )
        val busyRow = applyLivePatch(listOf(item("s2", status = "idle")), oldBusy).single()
        assertEquals("active", busyRow.liveness)
        assertFalse(busyRow.parked)
        assertNull(sessionLivenessBadge(busyRow))
        assertEquals("生成中", liveRowStatusLabel(busyRow))

        // 旧服务端连 parked 都没有 ⇒ 不编造待唤醒
        val legacy = delta("""{"type":"session_live","id":"s3","live":true,"status":"idle"}""")
        val legacyRow = applyLivePatch(listOf(item("s3", status = "idle")), legacy).single()
        assertEquals("inactive", legacyRow.liveness)
        assertNull(sessionLivenessBadge(legacyRow))
    }

    // ---------- 3. live:false 删行 ----------

    @Test
    fun `live false：活跃清单删行，抽屉行只标非 live 不删历史行`() {
        val frame = LiveStatusFrame.Delta(
            LiveStatusPatch(id = "a", live = false, liveness = "inactive", reason = "stopped"),
        )
        val liveRows = listOf(item("a", name = "甲"), item("b", name = "乙"))
        val nextLive = reduceLiveRows(liveRows, frame)
        assertEquals(listOf("b"), nextLive.map { it.id })

        // 不命中 ⇒ 返回同一实例（不推无意义状态更新）
        val unknown = LiveStatusFrame.Delta(LiveStatusPatch(id = "zzz", live = false))
        assertSame(liveRows, reduceLiveRows(liveRows, unknown))

        // 抽屉行不删：只标 live=false / inactive，历史会话仍在列表里
        val drawer = listOf(item("a", live = true, status = "running", liveness = "active"), item("b", live = true))
        val nextDrawer = applyLiveFrameToSessions(drawer, frame)
        assertEquals(listOf("a", "b"), nextDrawer.map { it.id })
        val a = nextDrawer.first { it.id == "a" }
        assertFalse(a.live)
        assertEquals("inactive", a.liveness)
        assertFalse(a.parked)
        assertFalse(a.isStreaming)
    }

    // ---------- 4. 快照全量替换 ----------

    @Test
    fun `live_sessions 快照全量替换活跃清单并保留已载入的展示字段`() {
        val raw = """
            {
              "type": "live_sessions",
              "sessions": [
                { "id": "b", "cwd": "/w", "live": true, "status": "idle", "isStreaming": false,
                  "isCompacting": false, "parked": true, "liveness": "parked",
                  "updatedAt": "2026-12-16T10:00:00.000Z" },
                { "id": "c", "cwd": "/w2", "live": true, "status": "thinking", "isStreaming": true,
                  "isCompacting": false, "parked": false, "liveness": "active" }
              ]
            }
        """.trimIndent()
        val rows = snapshot(raw)
        assertEquals(listOf("b", "c"), rows.map { it.id })

        val current = listOf(item("a", name = "甲"), item("b", name = "乙"))
        val next = reduceLiveRows(current, LiveStatusFrame.Snapshot(rows))
        assertEquals("快照外的旧行被替换掉", listOf("b", "c"), next.map { it.id })
        assertEquals("已载入的标题保留", "乙", next.first { it.id == "b" }.name)
        assertEquals("parked", next.first { it.id == "b" }.liveness)
        assertEquals("active", next.first { it.id == "c" }.liveness)
        assertEquals("/w2", next.first { it.id == "c" }.cwd)
    }

    @Test
    fun `live_sessions 快照行也消费 inactive 字段（缺字段不清既有标记）`() {
        val rows = snapshot(
            """{"type":"live_sessions","sessions":[
               {"id":"a","cwd":"/w","live":true,"status":"idle","liveness":"parked","inactive":true},
               {"id":"b","cwd":"/w","live":true,"status":"running","liveness":"active"}
            ]}""",
        )
        assertEquals("快照行要解析 inactive", true, rows.first { it.id == "a" }.inactive)
        assertNull("快照行缺 inactive 字段 ⇒ null（不动既有标记）", rows.first { it.id == "b" }.inactive)

        // 活跃清单：快照行的 inactive 落到 SessionItem（没有旧行时由补丁建行）
        val live = reduceLiveRows(emptyList(), LiveStatusFrame.Snapshot(rows))
        assertTrue(live.first { it.id == "a" }.inactive)
        assertFalse(live.first { it.id == "b" }.inactive)

        // 抽屉行：命中行落 inactive；快照里缺字段的行保留既有标记
        val drawer = applyLiveFrameToSessions(
            listOf(item("a", inactive = false), item("b", live = true, inactive = true)),
            LiveStatusFrame.Snapshot(rows),
        )
        assertTrue(drawer.first { it.id == "a" }.inactive)
        assertTrue("缺 inactive 字段不得清掉既有标记", drawer.first { it.id == "b" }.inactive)
    }

    @Test
    fun `live_sessions 快照对抽屉行做对账：不在快照里的旧 live 行降为非 live`() {
        val frame = LiveStatusFrame.Snapshot(
            listOf(LiveStatusPatch(id = "b", live = true, status = "thinking", isStreaming = true, liveness = "active")),
        )
        val drawer = listOf(
            item("a", live = true, status = "running", liveness = "active"),
            item("b", live = true, status = "idle", liveness = "parked", parked = true),
            item("d", live = false, inactive = true),
        )
        val next = applyLiveFrameToSessions(drawer, frame)
        assertEquals(listOf("a", "b", "d"), next.map { it.id })
        val a = next.first { it.id == "a" }
        assertFalse("快照里没有 a ⇒ 不再算 live", a.live)
        assertEquals("inactive", a.liveness)
        assertFalse(a.parked)
        val b = next.first { it.id == "b" }
        assertTrue(b.live)
        assertEquals("active", b.liveness)
        assertFalse("streaming 中 parked 归零", b.parked)
        assertTrue(b.isStreaming)
        val d = next.first { it.id == "d" }
        assertFalse(d.live)
        assertTrue(d.inactive)
    }

    // ---------- 5. 未知字段 / 未知帧忽略 ----------

    @Test
    fun `未知字段与未知帧忽略：不破坏已识别字段`() {
        val patch = delta(
            """{"type":"session_live","id":"s1","live":true,"status":"idle","liveness":"parked","parked":true,
               "futureField":123,"nested":{"a":[1,2,{"b":"x"}]},"futureText":"a\"b","inactive":true}""",
        )
        assertEquals("s1", patch.id)
        assertEquals("parked", patch.liveness)
        assertEquals("未知字段落到 inactive 也照收", true, patch.inactive)

        // 未知类型帧 / 非法 JSON / 缺 id / 空串 ⇒ null（整帧忽略）
        assertNull(parseLiveStatusFrame("""{"type":"session_added","session":{"id":"x"}}"""))
        assertNull(parseLiveStatusFrame("not json"))
        assertNull(parseLiveStatusFrame(""))
        assertNull(parseLiveStatusPatch("""{"live":true,"status":"idle"}"""))
        assertNull(parseLiveStatusPatch("""{"id":"  "}"""))
    }

    @Test
    fun `session_live 增量 patch 抽屉行：status 与 inactive 一并落行`() {
        val frame = parseLiveStatusFrame(
            """{"type":"session_live","id":"s1","cwd":"/w","live":true,"status":"thinking","lastStatus":"running","isStreaming":true,"isCompacting":false,"updatedAt":"2026-12-16T10:00:00.000Z","parked":false,"liveness":"active","inactive":false}""",
        )!!
        val rows = applyLiveFrameToSessions(listOf(item("s1", status = "idle", inactive = false)), frame)
        val row = rows.single()
        assertEquals("thinking", row.status)
        assertEquals("running", row.lastStatus)
        assertEquals("active", row.liveness)
        assertTrue(row.isStreaming)
        assertFalse(row.parked)
        assertFalse(row.inactive)

        // 不带 inactive 的帧不动既有标记（旧服务端缺字段）
        val patch = parseLiveStatusFrame("""{"type":"session_live","id":"s1","live":true,"status":"idle"}""")!!
        val kept = applyLiveFrameToSessions(listOf(item("s1", inactive = true)), patch).single()
        assertTrue("缺 inactive 字段不得清掉既有标记", kept.inactive)
    }

    // ---------- 6b. updatedAt 内容时间守卫（2026-12-23 未读绿点复亮回归） ----------

    @Test
    fun `只读活动帧（idle done 同态，updatedAt=now）不推进行 updatedAt、不复亮绿点`() {
        val row = item("s1", live = true, status = "idle", lastStatus = "done")
            .copy(updatedAt = "2026-12-23T12:00:00.000Z")
        val readAt = Instant.parse("2026-12-23T12:02:00.000Z").toEpochMilli()
        val frame = parseLiveStatusFrame(
            """{"type":"session_live","id":"s1","cwd":"/w","live":true,"status":"idle","lastStatus":"done","isStreaming":false,"isCompacting":false,"updatedAt":"2026-12-23T12:03:00.000Z","liveness":"inactive","parked":false}""",
        )!!
        val patched = applyLiveFrameToSessions(listOf(row), frame).single()
        assertEquals("同态 idle/done 帧不得推进 updatedAt（旧实现会推成 12:03）", "2026-12-23T12:00:00.000Z", patched.updatedAt)
        assertEquals(Instant.parse("2026-12-23T12:00:00.000Z").toEpochMilli(), patched.updatedMs)
        assertEquals(
            "已读（readAt=12:02）后不得变 UNREAD",
            SessionBadge.NONE,
            statusBadge(patched.live, patched.status, patched.lastStatus, patched.updatedMs, readAt, isNewestInWorkspace = true),
        )
        // live_sessions 快照同口径（打开会话/重连的对账快照也不得把已读行推成未读）
        val snap = parseLiveStatusFrame(
            """{"type":"live_sessions","sessions":[{"id":"s1","cwd":"/w","live":true,"status":"idle","lastStatus":"done","isStreaming":false,"isCompacting":false,"updatedAt":"2026-12-23T12:04:00.000Z","liveness":"inactive","parked":false}]}""",
        )!!
        val snapPatched = applyLiveFrameToSessions(listOf(row), snap).single()
        assertEquals("同态快照也不得推进 updatedAt", "2026-12-23T12:00:00.000Z", snapPatched.updatedAt)
    }

    @Test
    fun `真实轮次收口（running 到 done 且内容时间前进）推进 updatedAt 并点亮绿点`() {
        val row = item("s1", live = true, status = "running", lastStatus = "running", isStreaming = true)
            .copy(updatedAt = "2026-12-23T12:00:00.000Z")
        val readAt = Instant.parse("2026-12-23T12:01:00.000Z").toEpochMilli()
        val frame = parseLiveStatusFrame(
            """{"type":"session_live","id":"s1","cwd":"/w","live":true,"status":"idle","lastStatus":"done","isStreaming":false,"isCompacting":false,"updatedAt":"2026-12-23T12:03:00.000Z","liveness":"inactive","parked":false}""",
        )!!
        val patched = applyLiveFrameToSessions(listOf(row), frame).single()
        assertEquals("2026-12-23T12:03:00.000Z", patched.updatedAt)
        assertEquals(
            SessionBadge.UNREAD,
            statusBadge(patched.live, patched.status, patched.lastStatus, patched.updatedMs, readAt, isNewestInWorkspace = true),
        )
    }

    // ---------- 6. 会话不活跃徽标 / 错误文案 ----------

    @Test
    fun `会话不活跃徽标：inactive 且非 live 才显示不活跃`() {
        val inactive = item("s", live = false, inactive = true)
        assertEquals("不活跃", sessionLivenessBadge(inactive))
        val normal = item("s", live = false, inactive = false)
        assertNull(sessionLivenessBadge(normal))
        val liveInactive = item("s", live = true, inactive = true, status = "idle")
        assertNull("live 行的会话标记不在抽屉冒充不活跃", sessionLivenessBadge(liveInactive))
    }

    @Test
    fun `活跃控制错误文案：401-400 错误码-404 各有明确提示`() {
        // i18n-r1：文案走 Strings 表（zh-CN 基准与旧中文逐字一致；这里按表取值断言，不再裸写中文）。
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.client.activeUnauthorized401"),
            activeSettingsErrorText(HubHttpException(401, "unauthorized")),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.invalid_max_live", "message" to "bad"),
            activeSettingsErrorText(HubHttpException(400, "bad", ProtocolConst.ERROR_INVALID_MAX_LIVE)),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.invalid_settings", "message" to "bad"),
            activeSettingsErrorText(HubHttpException(400, "bad", ProtocolConst.ERROR_INVALID_SETTINGS)),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.invalid_inactive", "message" to "bad"),
            activeSettingsErrorText(HubHttpException(400, "bad", ProtocolConst.ERROR_INVALID_INACTIVE)),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.session_not_found"),
            activeSettingsErrorText(HubHttpException(404, "unknown", ProtocolConst.ERROR_SESSION_NOT_FOUND)),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "error.client.oldServer404"),
            activeSettingsErrorText(HubHttpException(404, "not found")),
        )
        // zh-CN 基准文案钉住（表被改错时这两条先红）
        assertTrue(activeSettingsErrorText(HubHttpException(401, "unauthorized")).contains("401"))
        assertTrue(activeSettingsErrorText(HubHttpException(404, "not found")).contains("旧版服务端"))
    }
}

package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * user-todo-20261222 R6（安卓按主机隔离）：`HostPrefs.kt` 的统一分域层 + 切主机/删主机/迁移的行为矩阵。
 *
 * 这里不碰 Android：`HostScopedPrefs` 只吃 [ScopedKv]（7 个方法），用内存假块就能把
 * 「双主机 A/B 交替不串」「改地址保数据」「删主机清干净」「legacy 迁首主机 / 多主机不回落」跑成真行为，
 * 而不是只做源码 grep。
 *
 * 阴性控制（删任一处必须红，实测见 `docs/archive/user-todo-20261222/LANE-android-host-isolation.md`）：
 * a) 把 `recentCwds`/`activeCwd` 改回裸全局键（`PREF_SCOPE_TABLE` 删登记 / Api.kt 裸读裸写）⇒ `PrefScopeTableTest` 红；
 * b) `HostScopedPrefs.raw` 去掉 `PrefsKeys.shouldReadLegacy` 的 hostCount 守卫（多主机也回落）⇒ 本文件「多主机不回落」红；
 * c) `clearHost` 不做（或改成清全局）⇒ 「删主机清干净」红；
 * d) `draftKeyOf` 去掉 hostId ⇒ `DraftKeyTest` + 本文件「同路径草稿不串」红。
 */
class HostPrefsIsolationTest {

    /** 内存假块：与 `SharedPreferences` 同口径（string / stringSet 分开存，`contains` 各自成立）。 */
    private class FakeKv : ScopedKv {
        val strings = LinkedHashMap<String, String>()
        val sets = LinkedHashMap<String, Set<String>>()
        override fun contains(key: String): Boolean = strings.containsKey(key) || sets.containsKey(key)
        override fun getString(key: String): String = strings[key] ?: ""
        override fun putString(key: String, value: String) {
            sets.remove(key)
            strings[key] = value
        }
        override fun getStringSet(key: String): Set<String> = sets[key] ?: emptySet()
        override fun putStringSet(key: String, value: Set<String>) {
            strings.remove(key)
            sets[key] = value
        }
        override fun allKeys(): Set<String> = (strings.keys + sets.keys).toSet()
        override fun remove(key: String) {
            strings.remove(key)
            sets.remove(key)
        }
    }

    /** 假的主机注册表（`hosts` + `activeHost`），口径与 `Prefs.activeHostProfile` 一致：激活 id 失效退第一台。 */
    private class FakeHosts(var list: List<HostProfile>, var active: String) {
        fun activeId(): String? = list.firstOrNull { it.id == active }?.id ?: list.firstOrNull()?.id
        fun scoped(kv: ScopedKv) = HostScopedPrefs(
            kv = kv,
            hostId = { activeId() },
            hostCount = { list.size },
            firstHostId = { list.firstOrNull()?.id },
        )
    }

    private fun host(id: String, url: String = "http://$id.local:6768") = HostProfile(id, id, url, cwd = "/w/$id")

    // ---------- 1. 双主机 A/B 交替不串（含用户反馈的快速开始路径记忆） ----------

    @Test
    fun `双主机交替：A 写的最近路径与当前目录在 B 上读不到，切回 A 原值仍在`() {
        val kv = FakeKv()
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")

        // A：选工作目录 → 写 recentCwds / activeCwd
        hosts.scoped(kv).apply {
            putLines("recentCwds", listOf("/home/x/proj", "/home/x/other"))
            putString("activeCwd", "/home/x/proj")
        }
        // 切到 B：读到的必须是 B 自己的（空），不是 A 的
        hosts.active = "host-b"
        val b = hosts.scoped(kv)
        assertEquals("B 的 recentCwds 必须是空（A 的路径不能出现在 B 的快速开始）", emptyList<String>(), b.lines("recentCwds"))
        assertNull("B 的 activeCwd 没有（切走 A 的值不许回落）", b.raw("activeCwd"))
        // B 自己选一个不同路径
        b.putLines("recentCwds", listOf("/srv/b-proj"))
        b.putString("activeCwd", "/srv/b-proj")

        // 切回 A：原值仍在（不是被 B 覆盖/清空）
        hosts.active = "host-a"
        assertEquals(listOf("/home/x/proj", "/home/x/other"), hosts.scoped(kv).lines("recentCwds"))
        assertEquals("/home/x/proj", hosts.scoped(kv).raw("activeCwd"))
        // B 那份也还在，两台的键互不覆盖
        hosts.active = "host-b"
        assertEquals(listOf("/srv/b-proj"), hosts.scoped(kv).lines("recentCwds"))
        assertEquals("/srv/b-proj", hosts.scoped(kv).raw("activeCwd"))
        assertTrue("键形必须是 <base>.<hostId>", kv.strings.containsKey("recentCwds.host-a") && kv.strings.containsKey("recentCwds.host-b"))
    }

    @Test
    fun `双主机交替：置顶、分组、折叠、已读、过程折叠、待生效模型都按主机分域`() {
        val kv = FakeKv()
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")
        val a = hosts.scoped(kv)
        a.putString("pinnedSessions", serializePinned(listOf("ses-a1")))
        a.putString("pinnedWorkspaces", serializePinned(listOf("/w/proj")))
        a.putString("workspaceGroups", serializeWorkspaceGroups(listOf(WorkspaceGroupEntry("g1", "A组", listOf("/w/proj")))))
        a.putPathSet("collapsedWorkspaces", setOf("/w/proj"))
        a.putPathSet("hiddenWorkspaces", setOf("/w/hidden"))
        a.putString("readAt", encodeReadAt(mapOf("ses-a1" to 1000L)))
        a.putString("processFolded", encodeProcessFolded(setOf("ses-a1")))
        a.putString("pendingModel", "anthropic/claude")

        hosts.active = "host-b"
        val b = hosts.scoped(kv)
        assertEquals(emptyList<String>(), b.lines("pinnedSessions"))
        assertEquals(emptyList<String>(), b.lines("pinnedWorkspaces"))
        assertEquals(emptyMap<String, Long>(), decodeReadAt(b.string("readAt")))
        assertEquals(emptySet<String>(), b.pathSet("collapsedWorkspaces"))
        assertEquals(emptySet<String>(), b.pathSet("hiddenWorkspaces"))
        assertEquals(emptySet<String>(), parseProcessFolded(b.string("processFolded")))
        assertEquals("", b.string("pendingModel"))
        assertEquals(emptyList<WorkspaceGroupEntry>(), parseWorkspaceGroups(b.string("workspaceGroups")))

        // 切回 A：全在
        hosts.active = "host-a"
        assertEquals(listOf("ses-a1"), parsePinned(hosts.scoped(kv).string("pinnedSessions")))
        assertEquals(setOf("/w/proj"), hosts.scoped(kv).pathSet("collapsedWorkspaces"))
        assertEquals(1000L, decodeReadAt(hosts.scoped(kv).string("readAt"))["ses-a1"])
        assertEquals("anthropic/claude", hosts.scoped(kv).string("pendingModel"))
    }

    @Test
    fun `同路径的新会话草稿在两台主机上是两个键，互不可见`() {
        // 键串来自 Drafts.kt 的 draftKeyOf（hostId 维度）
        val keyA = draftKeyOf("host-a", null, "/home/x/proj", "")
        val keyB = draftKeyOf("host-b", null, "/home/x/proj", "")
        assertFalse("同路径 n: 草稿必须按主机分开", keyA == keyB)
        // A 写进草稿表：B 用自己的键查不到
        val drafts = mapOf(keyA to "在 A 上没发出去的话")
        assertEquals("在 A 上没发出去的话", drafts[keyA])
        assertNull(drafts[keyB])
    }

    // ---------- 2. 改主机地址不换 scope（D2） ----------

    @Test
    fun `改主机地址 baseUrl 不换 scope 且 A 的记忆与置顶还在（键只看 hostId）`() {
        val kv = FakeKv()
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")
        hosts.scoped(kv).apply {
            putLines("recentCwds", listOf("/home/x/proj"))
            putString("pinnedSessions", serializePinned(listOf("ses-a1")))
        }
        // 用户给同一台主机换地址（upsertHost 同 id 只换 baseUrl）：hostId 不变 ⇒ scope 不变
        hosts.list = listOf(host("host-a", "http://10.0.0.9:6768"), host("host-b"))
        val after = hosts.scoped(kv)
        assertEquals(listOf("/home/x/proj"), after.lines("recentCwds"))
        assertEquals(listOf("ses-a1"), parsePinned(after.string("pinnedSessions")))
        // 键名里绝不能出现地址（D2：绝不拿 baseUrl 当 scope）
        assertTrue(kv.strings.keys.all { !it.contains("10.0.0.9") && !it.contains("http") })
        assertEquals(PrefsKeys.scoped("recentCwds", "host-a"), PrefsKeys.scoped("recentCwds", hosts.activeId()))
    }

    // ---------- 3. legacy 迁移：只迁首主机、多主机不回落、legacy 保留 ----------

    @Test
    fun `单主机时 legacy 全局键迁给首主机且可读，legacy 保留不删`() {
        val kv = FakeKv()
        // 旧安装：全是裸全局键
        kv.putString("recentCwds", "/home/old/a\n/home/old/b")
        kv.putString("activeCwd", "/home/old/a")
        kv.putString("pinnedSessions", serializePinned(listOf("ses-old")))
        kv.putStringSet("collapsedWorkspaces", setOf("/home/old/a"))
        kv.putString("readAt", encodeReadAt(mapOf("ses-old" to 42L)))
        val hosts = FakeHosts(listOf(host("default")), active = "default")
        val scoped = hosts.scoped(kv)

        assertEquals(listOf("/home/old/a", "/home/old/b"), scoped.lines("recentCwds"))
        assertEquals("/home/old/a", scoped.raw("activeCwd"))
        assertEquals(listOf("ses-old"), parsePinned(scoped.string("pinnedSessions")))
        assertEquals(setOf("/home/old/a"), scoped.pathSet("collapsedWorkspaces"))
        assertEquals(42L, decodeReadAt(scoped.string("readAt"))["ses-old"])
        // 搬过来了（写进分域键）
        assertEquals("/home/old/a\n/home/old/b", kv.strings["recentCwds.default"])
        assertTrue(kv.sets.containsKey("collapsedWorkspaces.default"))
        // legacy 键保留（回退旧 APK 仍可读；D4）
        assertEquals("/home/old/a\n/home/old/b", kv.strings["recentCwds"])
        assertEquals(setOf("/home/old/a"), kv.sets["collapsedWorkspaces"])
    }

    @Test
    fun `加第二台主机后 legacy 不回落：B 读不到 A 时代的旧值（多主机不回落）`() {
        val kv = FakeKv()
        kv.putString("recentCwds", "/home/old/a")
        kv.putString("activeCwd", "/home/old/a")
        // 两台主机、A 还没搬到分域键（比如旧安装直接加了一台）：legacy 只在单主机时回落
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-b")
        val b = hosts.scoped(kv)
        assertEquals("多主机时 B 不能读到旧单主机时代的 recentCwds", emptyList<String>(), b.lines("recentCwds"))
        assertNull("多主机时 B 不能读到旧 activeCwd", b.raw("activeCwd"))
        assertNull("非首台主机不做 legacy 迁移", kv.strings["recentCwds.host-b"])
        // 首台主机 A 仍然会把 legacy 搬过来（只迁首主机）
        hosts.active = "host-a"
        assertEquals(listOf("/home/old/a"), hosts.scoped(kv).lines("recentCwds"))
        assertEquals("/home/old/a", kv.strings["recentCwds.host-a"])
        // B 的键始终没被 legacy 污染
        assertNull(kv.strings["recentCwds.host-b"])
    }

    @Test
    fun `本机键已存在（哪怕空值）就不让 legacy 复活`() {
        val kv = FakeKv()
        kv.putString("recentCwds", "/home/old/a")
        // 用户在 A 上把最近列表清空了（键存在 = 空串）
        kv.putString("recentCwds.default", "")
        val hosts = FakeHosts(listOf(host("default")), active = "default")
        assertEquals("清空过就不许把 legacy 读回来", emptyList<String>(), hosts.scoped(kv).lines("recentCwds"))
    }

    @Test
    fun `legacy drafts 迁首主机时键也改写（旧键 s- n- 加 hostId），legacy 原文保留`() {
        val kv = FakeKv()
        val legacy = encodeDrafts(mapOf("s:aaa" to "旧草稿", "n:/home/x/proj" to "旧新会话草稿"))
        kv.putString("drafts", legacy)
        val hosts = FakeHosts(listOf(host("default")), active = "default")
        val scoped = hosts.scoped(kv)
        val decoded = decodeDrafts(
            scoped.raw("drafts") { raw -> encodeDrafts(migrateDraftKeysForHost(decodeDrafts(raw), "default")) } ?: "",
        )
        assertEquals("旧草稿", decoded[draftKeyOf("default", "aaa", "", "")])
        assertEquals("旧新会话草稿", decoded[draftKeyOf("default", null, "/home/x/proj", "")])
        // 旧键（无 hostId）不再出现在新表里；legacy prefs 原文一字未改（D5）
        assertNull(decoded["s:aaa"])
        assertEquals(legacy, kv.strings["drafts"])
        // 迁移落的是分域键，键里带 hostId
        assertTrue((kv.strings["drafts.default"] ?: "").contains("s@default:aaa"))
    }

    // ---------- 4. 删主机清干净（D2/§3.3） ----------

    @Test
    fun `删主机清掉该 hostId 的全部 scoped 键，别的台与全局键与 legacy 一条不动`() {
        val kv = FakeKv()
        val a = host("host-a")
        val b = host("host-b")
        // A 写满所有按主机键（含凭据/地址表/本次新收口的记忆）
        for (base in listOf(
            "recentCwds", "activeCwd", "pinnedSessions", "pinnedWorkspaces", "workspaceGroups", "drafts",
            "readAt", "processFolded", "pendingModel", "workspaces", "knownCwds", "deviceId", "deviceName",
            "pairedAt", "tlsFingerprint", "token", "deviceToken",
        )) {
            kv.putString(PrefsKeys.scoped(base, a.id), "a-$base")
        }
        kv.putString(PrefsKeys.scoped("addresses", a.id), "[]")
        kv.putStringSet(PrefsKeys.scoped("collapsedWorkspaces", a.id), setOf("/w/a"))
        // B 的同名键 + 全局偏好 + legacy 键（都不许被删）
        for (base in listOf("recentCwds", "activeCwd", "token")) kv.putString(PrefsKeys.scoped(base, b.id), "b-$base")
        kv.putString("drawerSortMode", "size")
        kv.putString("recentCwds", "/legacy/path")
        kv.putString("recentCwds.host-a2", "别台后缀不能误伤")

        val removed = HostScopedPrefs(
            kv = kv,
            hostId = { b.id },
            hostCount = { 2 },
            firstHostId = { b.id },
        ).clearHost(a.id)

        assertTrue("被删的键表不能为空", removed.isNotEmpty())
        assertTrue("还剩 `.<id>` 残留：${kv.allKeys().filter { it.endsWith(".host-a") }}", hostScopedKeysOf(kv.allKeys(), a.id).isEmpty())
        assertEquals(emptySet<String>(), kv.allKeys().filter { it.endsWith(".host-a") }.toSet())
        // B / 全局 / legacy 原样
        assertEquals("b-recentCwds", kv.strings["recentCwds.host-b"])
        assertEquals("size", kv.strings["drawerSortMode"])
        assertEquals("/legacy/path", kv.strings["recentCwds"])
        assertEquals("别台后缀不能误伤", kv.strings["recentCwds.host-a2"])
        // 十进制小数要按后缀精确匹配：host-a2 与 host-a 是两种主机
        assertFalse(removed.contains("recentCwds.host-a2"))
    }

    @Test
    fun `删主机要清的磁盘目录：history-cache 与 hub-images 都按 hostId 分目录（旧扁平缓存不在其中）`() {
        val dirs = hostCacheDirPaths(File("/data/files"), File("/data/cache"), "host-a")
        assertEquals(
            listOf(
                "/data/files/history-cache/host-a",
                "/data/cache/hub-images/host-a",
            ),
            dirs.map { it.path },
        )
        // 非法/空 hostId 落 `_no-host`（单层，不会穿越），也不会误删根目录
        val weird = hostCacheDirPaths(File("/data/files"), File("/data/cache"), "../evil")
        assertTrue(weird.all { it.parentFile?.name == "history-cache" || it.parentFile?.name == "hub-images" })
        assertTrue(
            "目录穿越没挡住：${weird.map { it.path }}",
            weird.none { dir -> dir.path.split('/').contains("..") || dir.path.split('/').contains(".") },
        )
        // 非法 id 映射成单层名字（`/` 换 `_`），永远进不了上一层
        assertEquals(".._evil", weird[0].name)
    }

    // ---------- 3b. 旧版本 prefs 升级后客户端交互排序不重置（Bug2 回归） ----------

    @Test
    fun `旧版 prefs 升级后交互排序与排序档不重置（旧全局 recentCwds 迁首主机，坏值有阴控）`() {
        val kv = FakeKv()
        // 旧版本只有全局键：排序档 interaction + 最近交互顺序 + 当前工作区
        kv.putString("drawerSortMode", "interaction")
        kv.putString("recentCwds", "/home/old/pi-hub\n/home/old/gopeed")
        kv.putString("activeCwd", "/home/old/pi-hub")
        val hosts = FakeHosts(listOf(host("default")), active = "default")
        val scoped = hosts.scoped(kv)
        val recent = scoped.lines("recentCwds")
        val active = scoped.raw("activeCwd")
        assertEquals("旧全局 recentCwds 必须迁给首主机（升级不重置）", listOf("/home/old/pi-hub", "/home/old/gopeed"), recent)
        assertEquals("/home/old/pi-hub", active)
        assertEquals("旧排序档 interaction 保留", WorkspaceSortMode.INTERACTION, workspaceSortModeOf(kv.strings["drawerSortMode"]))
        // 交互顺序参与 INTERACTION 档：两个真实工作区在零星测试工作区前面
        val interaction = workspaceInteractionOrder(active, recent, home = null)
        val items = listOf(
            WorkspaceSortInput(path = "/home/old/.scratch/pi-2860", interactionIndex = interaction.indexOf("/home/old/.scratch/pi-2860").takeIf { it >= 0 }),
            WorkspaceSortInput(path = "/home/old/gopeed", interactionIndex = interaction.indexOf("/home/old/gopeed").takeIf { it >= 0 }),
            WorkspaceSortInput(path = "/home/old/pi-hub", interactionIndex = interaction.indexOf("/home/old/pi-hub").takeIf { it >= 0 }),
        )
        assertEquals(
            listOf("/home/old/pi-hub", "/home/old/gopeed", "/home/old/.scratch/pi-2860"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
        // 阴控：把旧 recentCwds 丢掉（升级重置）⇒ 交互索引全空，旧退化按 path 会把 `.scratch` 顶到第一
        val resetItems = items.map { it.copy(interactionIndex = null, previousIndex = Int.MAX_VALUE) }
        assertEquals("/home/old/.scratch/pi-2860", orderWorkspacePaths(WorkspaceSortMode.INTERACTION, resetItems).first())
        // 坏值阴控：坏排序档回落 interaction，但 recentCwds 仍保留（坏一个键不清别的键）
        kv.putString("drawerSortMode", "bogus-mode")
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf(kv.strings["drawerSortMode"]))
        assertEquals(recent, hosts.scoped(kv).lines("recentCwds"))
    }

    // ---------- 4b. deleteHost → selectHost 状态机（REVIEW P1/P2 回归） ----------

    @Test
    fun `deleteHost 后 selectHost 状态机：被删主机 A 的草稿表不覆盖幸存主机 B（REVIEW P1）`() {
        val kv = FakeKv()
        val a = host("host-a")
        val b = host("host-b")
        val hosts = FakeHosts(listOf(a, b), active = "host-a")
        // A 有草稿（内存 `_drafts` 与 drafts.host-a 同份），B 也有自己的草稿
        val draftsA = mapOf("s@host-a:ses-a" to "A 的草稿", "n@host-a:/w/a" to "A 的新会话")
        val draftsB = mapOf("s@host-b:ses-b" to "B 的草稿")
        hosts.scoped(kv).putString("drafts", encodeDrafts(draftsA))
        hosts.active = "host-b"
        hosts.scoped(kv).putString("drafts", encodeDrafts(draftsB))
        hosts.active = "host-a"
        var memory = draftsA // 即 ViewModel._drafts.value

        // 删激活主机 A：hosts 先滤掉 A → clearHostData 清 scoped 键 → 内存按 s@/n@ 前缀滤掉 A
        val nextActive = pickActiveAfterDelete(hosts.list, a.id, hosts.active)
        assertEquals("删激活主机回落到后一台", "host-b", nextActive)
        hosts.list = hosts.list.filterNot { it.id == a.id }
        hosts.scoped(kv).clearHost(a.id)
        memory = withoutHostDraftKeys(memory, a.id)
        assertEquals("删主机后内存不许留 A 的键（REVIEW P2）", emptyMap<String, String>(), memory)

        // selectHost(nextActive)：旧激活主机 A 已不在名单 ⇒ 不 flush；B 的草稿原样保留（阴控：去掉守卫此条必红）
        assertFalse("被删主机不在名单里，不得 flush", shouldFlushDraftsOnHostSwitch("host-a", hosts.list))
        hosts.active = nextActive
        assertEquals("B 原有草稿不能被 A 覆盖", draftsB, decodeDrafts(hosts.scoped(kv).raw("drafts") ?: ""))
        assertNull("被删主机的 scoped drafts 键必须清掉", kv.strings[PrefsKeys.scoped("drafts", "host-a")])

        // 正控：正常切换（旧主机仍在名单）必须 flush 回旧主机自己的 scope，不能丢 300ms 窗口里的最后输入
        val hosts2 = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")
        val lastInput = mapOf("s@host-a:ses-a" to "切走前 300ms 窗口里的输入")
        assertTrue(shouldFlushDraftsOnHostSwitch("host-a", hosts2.list))
        hosts2.scoped(kv).putString("drafts", encodeDrafts(lastInput))
        hosts2.active = "host-b"
        assertEquals(draftsB, decodeDrafts(hosts2.scoped(kv).raw("drafts") ?: ""))
        hosts2.active = "host-a"
        assertEquals(lastInput, decodeDrafts(hosts2.scoped(kv).raw("drafts") ?: ""))
    }

    // ---------- 5. 联想/快速开始来源只用本机数据（配合 state 快照） ----------

    @Test
    fun `B 的快速开始 pathSources 不含 A 的最近路径与当前目录（state 快照来自本机 scoped 键）`() {
        val kv = FakeKv()
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")
        hosts.scoped(kv).apply {
            putLines("recentCwds", listOf("/home/alice/proj"))
            putString("activeCwd", "/home/alice/proj")
        }
        hosts.active = "host-b"
        val b = hosts.scoped(kv)
        // 模拟 selectHost 后的 state：最近路径/当前目录只来自本机 scoped 键（B 都还没有）
        val stB = UiState(
            activeHostId = "host-b",
            activeCwd = b.raw("activeCwd") ?: "",
            cwd = hosts.list.first { it.id == "host-b" }.cwd,
            recentCwds = b.lines("recentCwds"),
        )
        val sourcesB = pathSources(stB)
        assertFalse("B 的快速开始候选不许含 A 的路径：$sourcesB", sourcesB.any { it.startsWith("/home/alice") })
        // 正控：A 的 state 里（重读本机 scoped 键）确实有它自己的路径
        hosts.active = "host-a"
        val a = hosts.scoped(kv)
        val stA = UiState(
            activeHostId = "host-a",
            activeCwd = a.raw("activeCwd") ?: "",
            cwd = hosts.list.first { it.id == "host-a" }.cwd,
            recentCwds = a.lines("recentCwds"),
        )
        assertTrue("A 自己的最近路径应出现在 A 的快速开始", pathSources(stA).contains("/home/alice/proj"))
    }

    @Test
    fun `B 的本地路径联想不含 A 的最近路径与当前目录`() {
        val kv = FakeKv()
        val hosts = FakeHosts(listOf(host("host-a"), host("host-b")), active = "host-a")
        hosts.scoped(kv).apply {
            putLines("recentCwds", listOf("/home/alice/proj"))
            putString("activeCwd", "/home/alice/proj")
        }
        hosts.active = "host-b"
        val b = hosts.scoped(kv)
        // 模拟 selectHost 后的 state：activeCwd/recentCwds 都从本机 scoped 键重读
        val sources = (listOf(b.raw("activeCwd") ?: "") + b.lines("recentCwds"))
            .map { it.trim() }.filter { it.isNotBlank() }
        val suggestions = localPathSuggestions("/home/alice", sources, home = null)
        assertFalse("B 的联想不许出现 A 的路径：$suggestions", suggestions.any { it.startsWith("/home/alice") })
        // 正控：B 自己选了路径后联想有它
        val bSources = localPathSuggestions("/srv", listOf("/srv/b-proj"), home = null)
        assertEquals(listOf("/srv/b-proj"), bSources)
    }
}

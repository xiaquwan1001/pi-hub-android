package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * user-todo-20261222 R6：**禁止裸键**回归门 + 切主机/删主机/联想接线断言。
 *
 * 1. `Api.kt` 的 `Prefs` 里每个裸 `p.getX()/putX()/remove()` 字面量都必须在 [PREF_SCOPE_TABLE] 登记；
 *    HOST 键**一次都不许**裸读裸写（只能经 `HostScopedPrefs`）—— 这条就是「新增键忘了分域就静默回归」的解药。
 * 2. 源码接线（函数体级，防「全文件 grep 骗绿」）：`selectHost` 真的重读按主机持久化快照 + 归零主机派生字段、
 *    `rebuildForHost` 真的取消/作废在途、`listPathDir` 有世代+seq 双重校验、`refreshModels/Commands/Extensions`
 *    有世代校验、`deleteHost` 真走 `clearHostData` + 清缓存目录、图片缓存按 hostId 分目录、`draftKeyOf` 带 hostId。
 *
 * 阴性控制（实测见 `docs/archive/user-todo-20261222/LANE-android-host-isolation.md`）：
 * a) 把 `recentCwds` 改回 `p.getString("recentCwds")` ⇒ 「HOST 键裸访问」用例红；
 * b) 往 `Prefs` 加一个没登记的裸键 ⇒ 「未登记键」用例红；
 * c) 删 `selectHost` 里任一条复位 ⇒ `HostSwitchTest` 红；删 `rebuildForHost` 的 cancel/seq ⇒ 本文件红；
 * d) 去掉 `draftKeyOf` 的 hostId 参数 ⇒ 本文件 + `DraftKeyTest` 红。
 */
class HostScopeTableTest {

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

    private fun apiSource(): String = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
    private fun viewModelSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
    private fun draftsSource(): String = repoFile("app/src/main/java/dev/pi/hub/Drafts.kt").readText()
    private fun imageSource(): String = repoFile("app/src/main/java/dev/pi/hub/ImageViewer.kt").readText()

    /** `Prefs` 类体（从 `class Prefs(` 到文件里下一段分割注释之前）。 */
    private fun prefsRegion(): String {
        val source = apiSource()
        val start = source.indexOf("class Prefs(context: Context)")
        require(start >= 0) { "找不到 class Prefs" }
        val end = source.indexOf("/* ------------------- mobile-r13 #3/#4", start)
        return source.substring(start, if (end > start) end else source.length)
    }

    /** 抽 `fun <name>(` 声明行到顶层 `}`（函数体级，邻函数不算数）。 */
    private fun fnBody(source: String, name: String): String {
        val marker = Regex("""(?m)^    (?:private |internal |public )?(?:suspend |inline )*fun """ + Regex.escape(name) + """\(""")
        val m = marker.find(source) ?: return ""
        val start = m.range.first
        val end = source.indexOf("\n    }\n", start)
        return if (end > start) source.substring(start, end + "\n    }\n".length) else source.substring(start)
    }

    /** `Prefs` 里所有裸 prefs 访问的字面量键（`p.getX("k")` / `putX("k")` / `remove("k")`）。 */
    private data class BareUse(val kind: String, val key: String)

    private fun barePrefsUses(region: String): List<BareUse> {
        val out = ArrayList<BareUse>()
        // 裸访问 = 直接摸 `p` 的 get/put（`scoped.putString(...)` 不算：那是唯一落点，gate 要放行的正路）
        val access = Regex("""\bp\.(?:edit\(\)\s*\.\s*)?(get|put)(?:String|StringSet|Boolean|Int|Long|Float)?\("([^"]+)""").findAll(region)
        for (m in access) out += BareUse(m.groupValues[1], m.groupValues[2])
        // remove 只出现在 `p.edit()` 链里（`kv.remove` 在适配器里，不是键字面量）
        val removes = Regex("""\.remove\("([^"]+)""").findAll(region)
        for (m in removes) if (m.groupValues[1].contains('.')) out += BareUse("remove", m.groupValues[1])
        return out
    }

    // ---------- ① 裸键回归门（核心） ----------

    @Test
    fun `Prefs 里每个裸读写键都必须在 PREF_SCOPE_TABLE 登记`() {
        val uses = barePrefsUses(prefsRegion())
        assertTrue("扫不到裸键（正则/切片坏了，门会空转）", uses.size >= 10)
        val unregistered = uses.filter { use ->
            // 模板键（`token.$id` / `deviceId.${id}`）按点号前的前缀查表
            val base = use.key.substringBefore('.')
            prefScopeOf(base) == null
        }
        assertEquals(
            "Api.kt 有没登记的裸 prefs 键（新增键必须先进 PREF_SCOPE_TABLE）：$unregistered",
            emptyList<BareUse>(),
            unregistered,
        )
    }

    @Test
    fun `HOST 键不许被裸读裸写（只能经 HostScopedPrefs）`() {
        val uses = barePrefsUses(prefsRegion())
        val offenders = uses.filter { use ->
            val base = use.key.substringBefore('.')
            prefScopeOf(base) == PrefScope.HOST && use.kind != "remove"
        }
        assertEquals(
            "HOST 键被裸读/裸写（键必须走 scoped.lines/string/pathSet/putString）：$offenders",
            emptyList<BareUse>(),
            offenders,
        )
        // remove 里出现「带点号的 HOST 键」只允许是带 hostId 的模板键（`token.$id` / `deviceId.${id}`），
        // 硬编码的 `recentCwds.someid` 之类算越权（说明有人在绕过 scoped 清键）。
        val badRemoves = uses.filter {
            it.kind == "remove" && it.key.contains('.') &&
                prefScopeOf(it.key.substringBefore('.')) == PrefScope.HOST && !it.key.contains('$')
        }
        assertEquals("Host 键的 remove 只允许带 hostId 的模板键：$badRemoves", emptyList<BareUse>(), badRemoves)
    }

    @Test
    fun `R6 收口的每个 HOST 键都真走 scoped 层（不是只登记不接线）`() {
        val region = prefsRegion()
        for (base in listOf(
            "recentCwds", "activeCwd", "pinnedSessions", "pinnedWorkspaces", "workspaceGroups",
            "collapsedWorkspaces", "drafts", "readAt", "pendingModel",
        )) {
            assertEquals("$base 必须登记为 HOST", PrefScope.HOST, prefScopeOf(base))
            assertTrue(
                "Api.kt 的 $base 没经 HostScopedPrefs 读写（找不到 scoped.xxx(\"$base\")）",
                Regex("""scoped\.[a-zA-Z]+\("""" + Regex.escape(base) + """"""").containsMatchIn(region),
            )
        }
        // processFolded 用常量键（[PROCESS_FOLDED_KEY]），不走字面量
        assertEquals(PrefScope.HOST, prefScopeOf("processFolded"))
        assertTrue(region.contains("scoped.string(PROCESS_FOLDED_KEY)"))
        // 既有分域键依然是 HOST；三个半全局偏好按 D3 保持 GLOBAL（不是漏登记）
        for (base in listOf("workspaces", "knownCwds", "hiddenWorkspaces", "token", "deviceId", "pairedAt")) {
            assertEquals(PrefScope.HOST, prefScopeOf(base))
        }
        for (base in listOf(
            "drawerSortMode", "autoRead", "streamingSendMode", "defaultPort", "autoAddress",
            "unreadClearDays", "lastUnreadClearAt",
        )) {
            assertEquals("$base 按 D3 是纯客户端偏好，必须登记 GLOBAL", PrefScope.GLOBAL, prefScopeOf(base))
        }
        // 注册表 / legacy 镜像也在表里（不靠「没登记所以查不到」蒙混）
        assertEquals(PrefScope.GLOBAL, prefScopeOf("hosts"))
        assertEquals(PrefScope.GLOBAL, prefScopeOf("activeHost"))
        assertEquals(PrefScope.LEGACY_MIRROR, prefScopeOf("baseUrl"))
        assertEquals(PrefScope.LEGACY_MIRROR, prefScopeOf("cwd"))
        assertEquals(PrefScope.LEGACY_MIRROR, prefScopeOf("hostAddresses"))
        // 没登记的名字查不到（门的判别力）
        assertEquals(null, prefScopeOf("recentCwds2"))
    }

    // ---------- ② 切主机统一重建 / 在途作废 ----------

    @Test
    fun `selectHost 调 rebuildForHost 并重读本机持久化快照 + 归零主机派生字段`() {
        val body = fnBody(viewModelSource(), "selectHost")
        assertTrue("抽不到 selectHost 函数体", body.isNotBlank())
        for (need in listOf(
            "val scope = rebuildForHost(id)",
            "recentCwds = scope.recentCwds",
            "activeCwd = scope.activeCwd",
            "pinnedSessions = scope.pinnedSessions",
            "pinnedWorkspaces = scope.pinnedWorkspaces",
            "workspaceGroups = scope.workspaceGroups",
            "collapsedWorkspaces = scope.collapsedWorkspaces",
            "readAt = scope.readAt",
            "processFoldedSessions = scope.processFoldedSessions",
            "pendingModel = scope.pendingModel",
            "home = null",
            "pathListing = PathListing()",
            "models = emptyList()",
            "commands = emptyList()",
            "plugins = null",
        )) {
            assertTrue("selectHost 缺「$need」（R6 主机派生重建）", body.contains(need))
        }
        // 不再把全局 activeCwd/pendingModel 清成空串（那会让切回 A 时原值丢失）
        assertFalse("selectHost 还在清全局 prefs.activeCwd（按主机分域后不许清）", body.contains("prefs.activeCwd = \"\""))
        assertFalse("selectHost 还在清全局 prefs.pendingModel", body.contains("prefs.pendingModel = \"\""))
        // REVIEW P1：草稿落盘必须先判「旧激活主机仍在名单里」；无条件写会把被删主机的草稿表覆盖到幸存主机
        assertTrue(
            "selectHost 草稿落盘缺 shouldFlushDraftsOnHostSwitch 守卫（REVIEW P1）",
            body.contains("if (shouldFlushDraftsOnHostSwitch(_state.value.activeHostId, prefs.hosts)) {"),
        )
        assertFalse(
            "selectHost 还在无条件 flush _drafts（REVIEW P1）",
            body.contains("\n        prefs.drafts = _drafts.value\n"),
        )
    }

    @Test
    fun `rebuildForHost 作废在途与缓存并重载本机草稿`() {
        val body = fnBody(viewModelSource(), "rebuildForHost")
        assertTrue("抽不到 rebuildForHost 函数体", body.isNotBlank())
        for (need in listOf(
            "pathListingJob?.cancel()",
            "pathListingSeq += 1",
            "searchBackfillJob?.cancel()",
            "commandsAt = 0L",
            "draftsSaveJob?.cancel()",
            "_drafts.value = prefs.drafts",
            "return HostScopeSnapshot.read(prefs)",
        )) {
            assertTrue("rebuildForHost 缺「$need」", body.contains(need))
        }
    }

    @Test
    fun `listPathDir 的旧响应按 seq 与 hostEpoch 双重作废（A 在途不落 B）`() {
        val body = fnBody(viewModelSource(), "listPathDir")
        assertTrue("抽不到 listPathDir 函数体", body.isNotBlank())
        assertTrue("listPathDir 没记 hostEpoch", body.contains("val epoch = hostEpoch"))
        assertTrue(
            "listPathDir 回包没按 hostEpoch 丢弃（切主机后 A 的 entries 会落进 B 的 pathListing）",
            body.contains("if (seq != pathListingSeq || epoch != hostEpoch) return@launch"),
        )
    }

    @Test
    fun `refreshModels 空表也照写、commands 与 plugins 回包有世代校验`() {
        val models = fnBody(viewModelSource(), "refreshModels")
        assertFalse("refreshModels 还在只在 non-empty 时覆盖（B 拉空会留 A 的模型表）", models.contains("if (models.isNotEmpty())"))
        assertTrue("refreshModels 成功即照写（含空表）", models.contains("_state.update { it.copy(models = models) }"))

        val commands = fnBody(viewModelSource(), "refreshCommands")
        assertTrue("refreshCommands 缺 hostEpoch 校验", commands.contains("if (epoch != hostEpoch) return@launch"))

        val plugins = fnBody(viewModelSource(), "refreshExtensions")
        assertTrue("refreshExtensions 缺 hostEpoch 校验", plugins.contains("if (epoch != hostEpoch) return@launch"))
    }

    // ---------- ③ 删主机清干净 ----------

    @Test
    fun `deleteHost 走 clearHostData 并清按主机的磁盘缓存目录`() {
        val body = fnBody(viewModelSource(), "deleteHost")
        assertTrue("抽不到 deleteHost 函数体", body.isNotBlank())
        assertTrue("deleteHost 没走统一清理 clearHostData", body.contains("prefs.clearHostData(id)"))
        assertTrue("deleteHost 没清按主机的磁盘缓存目录", body.contains("clearHostCacheDirs(id)"))
        assertFalse("deleteHost 还在只清凭据（scoped 记忆键会残留）", body.contains("prefs.clearHostSecrets(id)"))
        // REVIEW P2：删主机连内存草稿/附件里的被删 hostId 键一起清（s@<id>: / n@<id>:）
        assertTrue("deleteHost 没清内存 _drafts 里的被删主机键（REVIEW P2）", body.contains("withoutHostDraftKeys(_drafts.value, id)"))
        assertTrue(
            "deleteHost 没清内存 attachmentsByKey 里的被删主机键（REVIEW P2）",
            body.contains("withoutHostDraftKeys(it.attachmentsByKey, id)"),
        )
        val helper = fnBody(viewModelSource(), "clearHostCacheDirs")
        assertTrue("clearHostCacheDirs 必须用 hostCacheDirPaths（history-cache + hub-images）", helper.contains("hostCacheDirPaths(app.filesDir, app.cacheDir, hostId)"))
    }

    // ---------- ④ 图片缓存按主机 / 草稿键带 hostId ----------

    @Test
    fun `HubImageStore 按 hostId 分目录且内存键带 hostId`() {
        val source = imageSource()
        assertTrue("hub 图片缓存没按 hostId 分目录", source.contains("File(root, hubImageDirName(hostId))"))
        assertTrue("hub 图片内存键没带 hostId", source.contains("hubImageMemKey(hostScopeId(app), hubPath, maxPx)"))
        assertFalse("还在用旧的扁平缓存目录（cacheDir/hub-images/<hash>）", source.contains("File(app.cacheDir, \"hub-images\")\n        val file"))
        // 旧扁平层要清（D7）
        assertTrue("旧扁平缓存没清（D7）", source.contains("root.listFiles()?.filter { it.isFile }?.forEach { it.delete() }"))
    }

    @Test
    fun `draftKeyOf 带 hostId 参数且 ViewModel 传入 activeHostId`() {
        assertTrue(
            "draftKeyOf 签名必须带 hostId（R6 D6）",
            draftsSource().contains("internal fun draftKeyOf(hostId: String?, sessionId: String?, activeCwd: String, cwd: String): String"),
        )
        val vm = viewModelSource()
        assertTrue(
            "ViewModel 的草稿键必须绑激活主机（draftKeyOf(st.activeHostId, ...)）",
            vm.contains("draftKeyOf(st.activeHostId, st.currentId, st.activeCwd, prefs.cwd)"),
        )
        assertTrue("删会话的附件键也要带当前主机", vm.contains("draftKeyOf(host, id, \"\", \"\")"))
        // REVIEW P1/P2 的纯函数落点（行为矩阵在 DraftKeyTest / HostPrefsIsolationTest）
        assertTrue(
            "Drafts.kt 缺 shouldFlushDraftsOnHostSwitch 纯函数（REVIEW P1）",
            draftsSource().contains("internal fun shouldFlushDraftsOnHostSwitch(oldHostId: String, hosts: List<HostProfile>): Boolean"),
        )
        assertTrue(
            "Drafts.kt 缺 withoutHostDraftKeys 纯函数（REVIEW P2）",
            draftsSource().contains("internal fun <T> withoutHostDraftKeys(map: Map<String, T>, hostId: String): Map<String, T>"),
        )
    }
}

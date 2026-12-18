package dev.pi.hub

/**
 * 一台 pi-hub 主机的档案（PLAN r13 C4）：名称、地址、默认目录，凭据按 [id] 分开存
 * （`token.<id>` / `deviceToken.<id>`，见 [Prefs]）。
 *
 * 全部逻辑都在本文件里做成纯函数（序列化也自己走一遍，没有 org.json —— 它在 JVM 单测里是桩，
 * 与 `Pins.kt` 同一口径）：[HostsTest] 不碰 Android 就能把迁移/去重/回落规则钉住。
 */
data class HostProfile(
    val id: String,
    val label: String,
    val baseUrl: String,
    val cwd: String = "",
)

/** 从单主机时代迁过来的那台（也是首次连接成功后建的第一台）。 */
internal const val DEFAULT_HOST_ID = "default"

/**
 * 地址 → 默认显示名：去掉 scheme、路径与尾部 `/`，保留 `host:port`。
 * `http://192.168.1.5:6768/` → `192.168.1.5:6768`；空输入 → 空串（调用方用 [uniqueLabel] 兜底）。
 */
internal fun labelFromUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val noScheme = trimmed.substringAfter("://", trimmed)
    return noScheme.substringBefore('/').substringBefore('?').trim()
}

/** [desired] 已被 [taken] 占用时依次加 ` (2)`、` (3)`：两台机器都叫 `192.168.1.5:6768` 时用户还能分清。 */
internal fun uniqueLabel(desired: String, taken: Collection<String>): String {
    val base = desired.trim().ifBlank { Strings.t("hosts.defaultLabel") }
    if (base !in taken) return base
    var n = 2
    while ("$base ($n)" in taken) n++
    return "$base ($n)"
}

/** 「添加主机」生成的 id：地址 slug + 冲突后缀（只要求进程内唯一，不参与展示）。 */
internal fun hostIdFor(hosts: List<HostProfile>, baseUrl: String): String {
    val base = labelFromUrl(baseUrl)
        .map { ch -> if (ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_') ch else '-' }
        .joinToString("")
        .trim('-')
        .ifBlank { "host" }
    if (hosts.none { it.id == base }) return base
    var n = 2
    while (hosts.any { it.id == "$base-$n" }) n++
    return "$base-$n"
}

/** 删除后的激活主机回落：删的不是当前激活 ⇒ 保持；删的是 ⇒ 取原位置的后一台，没有就前一 台， */
internal fun pickActiveAfterDelete(hosts: List<HostProfile>, deletedId: String, activeId: String): String {
    if (hosts.none { it.id == deletedId }) return activeId
    if (activeId != deletedId) return activeId
    val remaining = hosts.filterNot { it.id == deletedId }
    if (remaining.isEmpty()) return ""
    val index = hosts.indexOfFirst { it.id == deletedId }
    return (remaining.getOrNull(index) ?: remaining.last()).id
}

/** legacy 主机迁移的决策结果：建哪台主机 + 搬哪两把凭据。 */
internal data class LegacyHostMigration(
    val host: HostProfile,
    val token: String,
    val deviceToken: String,
)

/**
 * legacy 单主机（r13 之前只有 baseUrl/token/deviceToken）→ 第一台主机的**决策**（不落盘，[Prefs] 负责写）：
 * - 已经有主机 ⇒ null（幂等；迁移落盘后重跑一定是它）
 * - 两把 legacy 凭据都为空 ⇒ null（从没配过，不建空主机）
 * - legacy 地址为空 ⇒ null
 */
internal fun planLegacyHostMigration(
    hosts: List<HostProfile>,
    legacyBaseUrl: String,
    legacyCwd: String,
    legacyToken: String,
    legacyDeviceToken: String,
    defaultPort: String = "6768",
): LegacyHostMigration? {
    if (hosts.isNotEmpty()) return null
    if (legacyToken.isBlank() && legacyDeviceToken.isBlank()) return null
    val host = migrateHosts(hosts, legacyBaseUrl, legacyCwd, defaultPort).firstOrNull() ?: return null
    return LegacyHostMigration(host = host, token = legacyToken, deviceToken = legacyDeviceToken)
}

/**
 * legacy 单主机（r13 之前只有 baseUrl/token/deviceToken）→ 主机列表。**一次性且幂等**：
 * 已经有主机就原样返回；legacy 地址为空就返回空列表（首次连接页）。
 * 凭据搬迁与 legacy 键清理在 [Prefs]（要碰 SecretStore，纯函数这边只做数据形状）。
 */
internal fun migrateHosts(
    hosts: List<HostProfile>,
    legacyBaseUrl: String,
    legacyCwd: String,
    defaultPort: String = "6768",
): List<HostProfile> {
    if (hosts.isNotEmpty()) return hosts
    val url = withDefaultPort(normalizeBaseUrl(legacyBaseUrl), defaultPort)
    if (url.isBlank()) return emptyList()
    return listOf(HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, normalizeCwd(legacyCwd)))
}

/** [HostProfile] 列表 → prefs 里那份 JSON 数组字符串（键序固定，便于人工核对）。 */
internal fun encodeHosts(hosts: List<HostProfile>): String =
    hosts.joinToString(separator = ",", prefix = "[", postfix = "]") { host ->
        "{\"id\":${jsonQuote(host.id)},\"label\":${jsonQuote(host.label)}," +
            "\"baseUrl\":${jsonQuote(host.baseUrl)},\"cwd\":${jsonQuote(host.cwd)}}"
    }

/**
 * [encodeHosts] 的逆。**逐元素**解码：坏元素（缺 id/baseUrl、非字符串、截断对象）只丢它自己，
 * 好元素照收，绝不整份清空；只有「压根不是数组」才回空表（= 首次连接态，legacy 键不被动）。
 * 重复 id：**保留先出现的**（后面的同名主机丢弃 —— 档案以先写进去的那份为准，避免一次编解码
 * 把 id 和凭据 `token.<id>` 的对应关系换到另一份内容上）。
 */
internal fun decodeHosts(raw: String?): List<HostProfile> {
    val text = raw?.trim().orEmpty()
    if (text.length < 2 || !text.startsWith("[")) return emptyList()
    val out = ArrayList<HostProfile>()
    val seen = HashSet<String>()
    var i = 1
    while (i < text.length) {
        when (text[i]) {
            ' ', ',', '\n', '\r', '\t' -> i++
            ']' -> return out
            else -> {
                // 逐元素：好元素收下；坏元素（缺 `{`、缺 `}`、非对象、缺 id/baseUrl）只丢它自己，
                // 数组里别的好主机照留 —— 整份丢弃会让 token.<id>/deviceToken.<id> 变孤儿。
                val element = runCatching { readHostElement(text, i) }.getOrNull()
                val resume = if (element != null) element.end else resumeAfterBadElement(text, i)
                if (resume == null) return out
                i = resume
                if (element != null && seen.add(element.profile.id)) out += element.profile
            }
        }
    }
    return out
}

/** 一个已解好的数组元素 + 它在原文里的结束位置。 */
private class HostElement(val profile: HostProfile, val end: Int)

/**
 * 解数组里的一个元素；缺 `{`/缺 `}`/缺 id/baseUrl 一律抛异常，由 [decodeHosts] 的 `runCatching`
 * 只丢掉这一个元素（调用方决定怎么续读）。
 */
private fun readHostElement(text: String, start: Int): HostElement {
    require(start < text.length && text[start] == '{') { Strings.t("hosts.error.notObject") }
    val obj = readJsonObject(text, start) ?: throw IllegalArgumentException(Strings.t("hosts.error.incompleteObject"))
    val id = obj.values["id"]?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException(Strings.t("hosts.error.missingId"))
    val baseUrl = obj.values["baseUrl"]?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException(Strings.t("hosts.error.missingBaseUrl"))
    return HostElement(
        profile = HostProfile(
            id = id,
            label = obj.values["label"].orEmpty(),
            baseUrl = baseUrl,
            cwd = obj.values["cwd"].orEmpty(),
        ),
        end = obj.end,
    )
}

/**
 * 坏元素之后从哪里续读：
 * - 对象（`{` 起头）缺 `}` 时会把后面的元素一起卷进扫描，所以先找下一个「以 `,` 分隔的对象起点」
 *   接着读（"},{" 里的第二个 `{`），后面完好的主机就不会被前一条残片吞掉；
 *   连对象起点都没有 ⇒ 退回到下一个 `}` 之后。
 * - 其他残片：跳到下一个 `,`/`]`；连 `]` 都找不到 ⇒ null = 后面全是残片，收工。
 */
private fun resumeAfterBadElement(text: String, start: Int): Int? {
    if (text[start] == '{') {
        var j = start + 1
        while (true) {
            val next = text.indexOf('{', j)
            if (next < 0) break
            if (text.substring(start, next).trimEnd().endsWith(",")) return next
            j = next + 1
        }
        val close = text.indexOf('}', start + 1)
        if (close >= 0) return close + 1
    }
    val comma = text.indexOf(',', start)
    val close = text.indexOf(']', start)
    if (close < 0) return null
    return if (comma in 0 until close) comma + 1 else close + 1
}

/** 一台主机的地址表（`addresses.<hostId>`）→ 与 [decodeHosts] 同一套 JSON 口径的字符串数组。 */
internal fun encodeAddresses(addresses: List<String>): String =
    addresses.joinToString(separator = ",", prefix = "[", postfix = "]") { jsonQuote(it) }

/** [encodeAddresses] 的逆：逐元素解码，坏元素只丢自己；不是数组就回空表。 */
internal fun decodeAddresses(raw: String?): List<String> {
    val text = raw?.trim().orEmpty()
    if (text.length < 2 || !text.startsWith("[")) return emptyList()
    val out = ArrayList<String>()
    var i = 1
    while (i < text.length) {
        when (text[i]) {
            ' ', ',', '\n', '\r', '\t' -> i++
            ']' -> return out
            '"' -> {
                val value = readJsonString(text, i) ?: return out
                val trimmed = value.first.trim()
                if (trimmed.isNotEmpty()) out += trimmed
                i = value.second
            }
            else -> {
                val comma = text.indexOf(',', i)
                val close = text.indexOf(']', i)
                if (close < 0) return out
                i = if (comma in 0 until close) comma + 1 else close + 1
            }
        }
    }
    return out
}

/**
 * legacy 全局地址表原文 → 地址列表：r13 起写的是 JSON 数组，之前是换行分隔，两种都认。
 * 坏元素由 [decodeAddresses] 逐元素丢掉；压根解不出东西 ⇒ 空表（调用方据此保留 legacy）。
 */
internal fun decodeLegacyAddresses(raw: String?): List<String> {
    val text = raw?.trimStart().orEmpty()
    if (text.startsWith("[")) return decodeAddresses(text)
    return text.split("\n").map { it.trim() }.filter { it.isNotBlank() }
}

/**
 * legacy 全局地址表（`hostAddresses`，换行分隔）→ 激活主机自己那份的**一次性**迁移决策：
 * 返回（目标主机 id, 地址表）；null = 不动（已有 `addresses.<id>` / legacy 为空 / 还没有主机）。
 * 幂等：迁移成功后 legacy 键被删，第二次进来 legacy 为空 ⇒ null。
 * 还没有主机时**保留** legacy 键，等首次连接建出主机后再搬（不能把用户手抄的地址丢了）。
 */
internal fun planLegacyAddressMigration(
    anyPerHostAddresses: Boolean,
    activeHostId: String,
    legacyAddresses: List<String>,
): Pair<String, List<String>>? {
    if (anyPerHostAddresses) return null
    if (activeHostId.isBlank()) return null
    val addresses = legacyAddresses.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }.distinct()
    if (addresses.isEmpty()) return null
    return activeHostId to addresses
}

/**
 * [Prefs.migrateLegacyHostAddressesIfNeeded] 的唯一决策入口（纯函数，[Prefs] 直接调它）：
 * 解析原始 prefs 串 + 判定是否该搬一起做，保证「解不出地址 ⇒ 保留 legacy 不迁移」。
 */
internal fun planLegacyAddressMigrationFromRaw(
    anyPerHostAddresses: Boolean,
    activeHostId: String,
    legacyRaw: String?,
): Pair<String, List<String>>? =
    planLegacyAddressMigration(anyPerHostAddresses, activeHostId, decodeLegacyAddresses(legacyRaw))

/**
 * 配对结果写盘前「目标主机还是不是当初那台」的判定（P1-1b + 终验 P2）：
 * - 起手就有主机（`targetHostId` 非空）：只看 id 是否还是它。
 * - 首连页起手没有主机（`targetHostId` 空）：`claim` 在途时用户可能先点了「保存连接」，
 *   那会建出 default 主机并自增世代——只要此刻激活主机的地址就是本次配对的地址，就是同一台，
 *   不能把已经成功的配对丢掉（服务端会留孤儿设备）。
 */
internal fun pairingTargetStillCurrent(
    targetHostId: String,
    activeHostId: String,
    activeBaseUrl: String,
    pairingBaseUrl: String,
): Boolean {
    if (targetHostId.isNotBlank()) return activeHostId == targetHostId
    return activeHostId.isNotBlank() && normalizeBaseUrl(activeBaseUrl) == normalizeBaseUrl(pairingBaseUrl)
}

private class JsonObjectScan(val values: Map<String, String>, val end: Int)

/** 只认「扁平对象 + 字符串值」这一种形状（本文件写出来的就是这个形状）。 */
private fun readJsonObject(text: String, start: Int): JsonObjectScan? {
    val values = HashMap<String, String>()
    var i = start + 1
    while (i < text.length) {
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return null
        when (text[i]) {
            '}' -> return JsonObjectScan(values, i + 1)
            ',' -> i++
            '"' -> {
                val key = readJsonString(text, i) ?: return null
                i = key.second
                while (i < text.length && text[i].isWhitespace()) i++
                if (i >= text.length || text[i] != ':') return null
                i++
                while (i < text.length && text[i].isWhitespace()) i++
                if (i >= text.length || text[i] != '"') return null
                val value = readJsonString(text, i) ?: return null
                i = value.second
                values[key.first] = value.first
            }
            else -> return null
        }
    }
    return null
}

/** 返回（反转义后的值、下一个位置）。 */
private fun readJsonString(text: String, start: Int): Pair<String, Int>? {
    if (start >= text.length || text[start] != '"') return null
    val value = StringBuilder()
    var i = start + 1
    while (i < text.length) {
        val ch = text[i]
        if (ch == '"') return value.toString() to i + 1
        if (ch != '\\') {
            value.append(ch)
            i++
            continue
        }
        i++
        if (i >= text.length) return null
        when (val esc = text[i]) {
            '"', '\\', '/' -> value.append(esc)
            'n' -> value.append('\n')
            'r' -> value.append('\r')
            't' -> value.append('\t')
            'b' -> value.append('\b')
            'f' -> value.append('\u000C')
            'u' -> {
                if (i + 4 >= text.length) return null
                val code = text.substring(i + 1, i + 5).toIntOrNull(16) ?: return null
                value.append(code.toChar())
                i += 4
            }
            else -> return null
        }
        i++
    }
    return null
}

private fun jsonQuote(value: String): String = buildString {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else ->
                if (ch < ' ') append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                else append(ch)
        }
    }
    append('"')
}

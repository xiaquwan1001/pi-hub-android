package dev.pi.hub

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * i18n 基础层单测（i18n-r1 / dispatch-r15 A-I18N）：键表完整性、档位归一、locale 解析、
 * 回退链（缺键 = key + missing）、占位符替换、`tOr` / `errorText` 兜底、zh-CN 基准文案回归。
 *
 * 阴性控制（删 EN 键 / 破占位符 / 注入硬编码 / 未知 error code）由
 * `scripts/check-i18n.mjs --android --selftest` 实测；这里把「表自身」的约束钉进单测。
 */
class StringsTest {

    @Before
    fun setUp() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    @After
    fun tearDown() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    // ---------- 会话索引复制三键（会话行 ⋮「复制会话索引信息」） ----------

    @Test
    fun `会话索引复制三键 zh-CN 与 en 都有基准文案`() {
        assertEquals("复制会话索引信息", Strings.t("ui.copySessionInfo"))
        assertEquals("已复制会话索引信息", Strings.t("ui.sessionInfoCopied"))
        assertEquals("复制会话索引信息失败", Strings.t("ui.sessionInfoCopyFailed"))
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("Copy session index info", Strings.t("ui.copySessionInfo"))
        assertEquals("Session index info copied", Strings.t("ui.sessionInfoCopied"))
        assertEquals("Failed to copy session index info", Strings.t("ui.sessionInfoCopyFailed"))
    }

    // ---------- 键集合 / 值 / 占位符 ----------

    @Test
    fun `两表键集合双向相等`() {
        val zhOnly = ZH_CN.keys - EN.keys
        val enOnly = EN.keys - ZH_CN.keys
        assertTrue("ZH_CN 有而 EN 缺: $zhOnly", zhOnly.isEmpty())
        assertTrue("EN 有而 ZH_CN 缺: $enOnly", enOnly.isEmpty())
        assertTrue("键表不该是空的", ZH_CN.isNotEmpty())
        assertEquals(ZH_CN.size, EN.size)
    }

    @Test
    fun `两表值都非空`() {
        for ((k, v) in ZH_CN) assertTrue("zh-CN 空值: $k", v.isNotBlank())
        for ((k, v) in EN) assertTrue("en 空值: $k", v.isNotBlank())
    }

    @Test
    fun `两表每键占位符集合一致`() {
        val re = Regex("""\{([A-Za-z0-9_]+)\}""")
        for ((k, v) in ZH_CN) {
            val a = re.findAll(v).map { it.groupValues[1] }.toSortedSet()
            val b = re.findAll(EN.getValue(k)).map { it.groupValues[1] }.toSortedSet()
            assertEquals("占位符不一致: $k", a, b)
        }
    }

    @Test
    fun `error 键后缀都在协议错误码域里`() {
        val codes = ProtocolGenerated.ERROR_CODES
        for (k in ZH_CN.keys) {
            if (!k.startsWith("error.") || k.startsWith("error.client.")) continue
            val code = k.removePrefix("error.")
            assertTrue("error 键不在 ERROR_CODES: $k", code in codes)
        }
    }

    // ---------- 档位归一 / locale 解析 ----------

    @Test
    fun `normalizeLocaleMode 只认三档 坏值回落 follow`() {
        assertEquals(LOCALE_MODE_FOLLOW, Strings.normalizeLocaleMode(LOCALE_MODE_FOLLOW))
        assertEquals(LOCALE_MODE_ZH_CN, Strings.normalizeLocaleMode(LOCALE_MODE_ZH_CN))
        assertEquals(LOCALE_MODE_EN, Strings.normalizeLocaleMode("en"))
        assertEquals(LOCALE_MODE_FOLLOW, Strings.normalizeLocaleMode("zh-Hant"))
        assertEquals(LOCALE_MODE_FOLLOW, Strings.normalizeLocaleMode(""))
        assertEquals(LOCALE_MODE_FOLLOW, Strings.normalizeLocaleMode(null))
        assertEquals(LOCALE_MODE_FOLLOW, Strings.normalizeLocaleMode("ja"))
        // 大小写/空白宽容
        assertEquals(LOCALE_MODE_EN, Strings.normalizeLocaleMode(" EN "))
        assertEquals(LOCALE_MODE_ZH_CN, Strings.normalizeLocaleMode("zh-cn"))
    }

    @Test
    fun `resolveLocale follow 三支（zh-CN 中文 en-US 英文 ja 英文）`() {
        assertEquals(LOCALE_MODE_ZH_CN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "zh-CN"))
        assertEquals(LOCALE_MODE_EN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "en-US"))
        assertEquals(LOCALE_MODE_EN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "ja"))
        // 首个标签是 zh* 就中文（含地区变体）；多语言列表只看首个
        assertEquals(LOCALE_MODE_ZH_CN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "zh-Hant-TW"))
        assertEquals(LOCALE_MODE_ZH_CN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "zh-CN,en-US"))
        assertEquals(LOCALE_MODE_EN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, "en-US,zh-CN"))
        assertEquals(LOCALE_MODE_EN, Strings.resolveLocale(LOCALE_MODE_FOLLOW, null))
    }

    @Test
    fun `resolveLocale 固定档位压过系统语言`() {
        assertEquals(LOCALE_MODE_ZH_CN, Strings.resolveLocale(LOCALE_MODE_ZH_CN, "en-US"))
        assertEquals(LOCALE_MODE_EN, Strings.resolveLocale(LOCALE_MODE_EN, "zh-CN"))
        // 坏档位按 follow 处理
        assertEquals(LOCALE_MODE_ZH_CN, Strings.resolveLocale("bogus", "zh-CN"))
    }

    // ---------- t / tOr / missing ----------

    @Test
    fun `缺键返回 key 本身并记入 missing`() {
        assertEquals("nope", Strings.t("nope"))
        assertTrue(Strings.missing.contains("nope"))
        assertFalse(Strings.missing.contains("time.justNow"))
    }

    @Test
    fun `占位符按名替换 漏传原样保留`() {
        assertEquals("3 分钟前", Strings.t("time.minutesAgo", "n" to 3))
        assertEquals("{n} 分钟前", Strings.t("time.minutesAgo"))
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("3 min ago", Strings.t("time.minutesAgo", "n" to 3))
    }

    @Test
    fun `tOr 缺键用兜底 命中用本地化`() {
        assertEquals("server says hi", Strings.tOr("error.no_such_code", "server says hi"))
        assertEquals("srv: 1", Strings.tOr("error.no_such_code", "srv: {x}", "x" to 1))
        assertEquals("该请求已过期", Strings.tOr("error.unknown_ui_request", "server text"))
        // 命中本地化时返回 grab 表文案（不是兜底）
        assertNotEquals("server text", Strings.tOr("error.unknown_ui_request", "server text"))
    }

    @Test
    fun `errorText 未知 code 落回服务端 message 或未知错误`() {
        assertEquals("该请求已过期", Strings.errorText("unknown_ui_request", "boom"))
        assertEquals("boom", Strings.errorText("some_future_code", "boom"))
        assertEquals("未知错误", Strings.errorText("some_future_code", null))
        assertEquals("boom", Strings.errorText(null, "boom"))
        assertEquals("未知错误", Strings.errorText(null, "  "))
    }

    // ---------- zh-CN 基准文案回归（zh-CN 表必须与今天的已验收中文逐字一致） ----------

    @Test
    fun `zh-CN 基准文案回归`() {
        val expect = mapOf(
            "common.back" to "返回",
            "composer.panel.image" to "图片",
            "composer.panel.file" to "文件",
            "composer.panel.usage" to "用量",
            "composer.panel.queue" to "排队",
            "composer.panel.reasoning" to "推理强度",
            "composer.panel.model" to "模型",
            "composer.panel.subagent" to "子代理",
            "composer.panel.plugins" to "插件",
            "composer.pluginHint" to "全局安装/加载的插件在：设置 → 插件",
            "composer.sendMode.steer" to "已切到「插队」：这句话马上加进这一轮",
            "composer.sendMode.followUp" to "已切到「排队」：等这一轮说完再发",
            "composer.searchPlaceholder" to "搜索工作区/会话…",
            "composer.clearSearch" to "清空搜索",
            "composer.composePlaceholder" to "给 Pi 发送消息…",
            "composer.uiInputPlaceholder" to "输入…",
            "composer.uiEditorPlaceholder" to "输入文本…",
            "drawer.menu" to "会话列表",
            "drawer.newChat" to "开启新对话",
            "drawer.search" to "搜索",
            "drawer.workspaces" to "工作区",
            "drawer.refresh" to "刷新会话列表",
            "settings.title" to "设置",
            "settings.category.connection" to "连接与配对",
            "settings.category.connection.subtitle" to "主机 / 地址 / 配对 / 令牌 / 重启与更新",
            "settings.category.display" to "显示",
            "settings.theme" to "主题",
            "settings.theme.system" to "跟随系统",
            "settings.theme.light" to "浅色",
            "settings.theme.dark" to "深色",
            "settings.language" to "语言",
            "settings.locale.follow" to "跟随系统",
            "settings.locale.zhCn" to "简体中文 (zh-CN)",
            "settings.locale.en" to "English (en)",
            "settings.font" to "字号",
            "settings.font.small" to "小",
            "settings.font.normal" to "标准",
            "settings.font.large" to "大",
            "settings.font.xlarge" to "特大",
            "settings.font.xxlarge" to "特大+",
            "settings.font.hintFollow" to "当前跟着手机系统的字号缩放；选上面任一档位即改为 App 内固定字号。",
            "settings.font.hintManual" to "App 内固定字号（不受手机系统字号影响）；打开「跟随系统」就回到系统缩放。",
            "settings.streamingSend" to "运行中发送",
            "settings.streamingSend.steer" to "⇥ 插队",
            "settings.streamingSend.followUp" to "⏳ 排队",
            "settings.about" to "关于",
            "settings.tutorial" to "使用教程",
            "settings.tutorial.trailing" to "配对 / 换网络",
            "settings.pairCodePlaceholder" to "6 位配对码",
            "time.justNow" to "刚刚",
            "time.minutesAgo" to "{n} 分钟前",
            "time.hoursAgo" to "{n} 小时前",
            "subagent.readOnlyNote" to "只读：子代理会话",
            "subagent.labelFallback" to "子代理",
            "subagent.badge" to "子代理 {total} 个（在跑 {running}）",
            "subagent.steps" to "{n} 步",
            "subagent.steer.placeholder" to "给这个子代理补一句（本轮插话）",
            "subagent.steer.sent" to "已发送（服务端已接受）",
            "error.server_no_steer" to "服务端未接线",
            "error.unknown_ui_request" to "该请求已过期",
            "error.not_a_file" to "{name} 是个目录，不能下载",
            "error.invalid_max_live" to "上限超出允许范围（{message}）",
        )
        for ((k, v) in expect) assertEquals("zh-CN 基准文案漂移: $k", v, ZH_CN.getValue(k))
    }

    @Test
    fun `英文档文案与中文档不同（真翻译 不是复制）`() {
        Strings.setLocale(LOCALE_MODE_EN)
        for (k in listOf("common.back", "settings.title", "time.justNow", "subagent.readOnlyNote")) {
            assertNotEquals("英文档未翻译: $k", ZH_CN.getValue(k), Strings.t(k))
        }
        assertEquals("Back", Strings.t("common.back"))
        assertEquals("Settings", Strings.t("settings.title"))
        // 恢复 zh-CN 再取一次，证明切档位即时生效
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertEquals("返回", Strings.t("common.back"))
    }

    /** dispatch-r17：续接默认开 + 交接提示新键（双向存在、占位符可替换、en 真翻译）。 */
    @Test
    fun `dispatch-r17 续接与交棒键`() {
        val keys = listOf(
            "settings.resumeAfterRestart.caption",
            "settings.resumeAfterRestart.dialogOn",
            "settings.resumeAfterRestart.dialogOff",
            "settings.resumeAfterRestart.restoredHint",
            "settings.resumeAfterRestart.notRestoredHint",
            "session.handoffNotice",
            "session.handoffParentFallback",
        )
        for (k in keys) {
            assertTrue("zh-CN 缺键: $k", ZH_CN.containsKey(k))
            assertTrue("EN 缺键: $k", EN.containsKey(k))
            assertNotEquals("英文档未翻译: $k", ZH_CN.getValue(k), EN.getValue(k))
        }
        assertEquals(
            "交棒已建立：父 → 新",
            Strings.t("session.handoffNotice", "parent" to "父", "child" to "新"),
        )
        // 新语义：caption 必须说明主动发「继续」与子代理需重派
        val zhCaption = ZH_CN.getValue("settings.resumeAfterRestart.caption")
        assertTrue(zhCaption.contains("继续"))
        assertTrue(zhCaption.contains("子代理"))
        assertTrue(zhCaption.contains("重新派发"))
    }

    // ---------- suite-decouple-ui-i18n-r1 G3：全量迁表后的补充覆盖 ----------

    /** 英文表必须真翻译：除 4 个有意同值键（语言自称 / 协议冻结 / 无文字模板）外，EN 值不得与 zh-CN 相同。 */
    @Test
    fun `EN 全表真翻译 除白名单同值键外都不同于 zh-CN`() {
        val sameAllowed = setOf(
            "settings.locale.zhCn", // 语言自称（简体中文）
            "settings.locale.en", // 语言自称（English）
            "protocol.attachmentPrefix", // 协议冻结 `[附件]`（绝不翻译）
            "time.dateFormat", // 纯占位符模板（无自然语言文字）
        )
        val offenders = ZH_CN.keys.filter { ZH_CN.getValue(it) == EN.getValue(it) && it !in sameAllowed }
        assertTrue("EN 与 zh-CN 同值（未翻译）: $offenders", offenders.isEmpty())
    }

    /** 协议冻结键必须两表同值 `[附件]`（翻译会打坏跨端尾注解析）。 */
    @Test
    fun `协议冻结键两表同值 附件`() {
        assertEquals("[附件]", ZH_CN.getValue("protocol.attachmentPrefix"))
        assertEquals("[附件]", EN.getValue("protocol.attachmentPrefix"))
    }

    /** 三档 / 双 locale 切换：同一键切档即变，missing 不因切换而增长。 */
    @Test
    fun `语言切换全表即时生效且不产生缺键`() {
        Strings.missing.clear()
        val zh = Strings.t("settings.hostDetail.unpair")
        assertEquals("解除配对", zh)
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("Unpair", Strings.t("settings.hostDetail.unpair"))
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertEquals("解除配对", Strings.t("settings.hostDetail.unpair"))
        assertTrue("切语言不该产生缺键: ${Strings.missing}", Strings.missing.isEmpty())
        // tAt 按显式 locale 取，不受全局影响
        assertEquals("Unpair", Strings.tAt(LOCALE_MODE_EN, "settings.hostDetail.unpair"))
        assertEquals("解除配对", Strings.tAt(LOCALE_MODE_ZH_CN, "settings.hostDetail.unpair"))
    }

    /** 占位符：多传的参数被忽略、漏传的原样保留、重复调用无副作用。 */
    @Test
    fun `占位符 漏传保留 多传忽略`() {
        assertEquals("3 分钟前", Strings.t("time.minutesAgo", "n" to 3, "extra" to "x"))
        assertEquals("{n} 分钟前", Strings.t("time.minutesAgo"))
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("3 min ago", Strings.t("time.minutesAgo", "n" to 3))
    }

    /** 新迁入的关键模板（时间 / 运维时长 / 归档）在两表都可用且占位符能替换。 */
    @Test
    fun `新迁入模板占位符可替换（zh-CN 与 en）`() {
        assertEquals("12/6 12:00", Strings.t("time.dateFormat", "month" to "12", "day" to "6", "time" to "12:00"))
        assertEquals("12/{day} {time}", Strings.t("time.dateFormat", "month" to "12"))
        assertEquals("1 小时 5 分", Strings.t("admin.uptime.hoursMinutes", "h" to 1, "m" to 5))
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("1 h 5 min", Strings.t("admin.uptime.hoursMinutes", "h" to 1, "m" to 5))
        assertEquals("12/6 12:00", Strings.t("time.dateFormat", "month" to "12", "day" to "6", "time" to "12:00"))
    }

    /** 阴性控制：表值被截断成空串 / 键被删时，取值行为必须立刻暴露（缺键 → key 本身 + missing）。 */
    @Test
    fun `阴性控制 缺键返回 key 并记账`() {
        Strings.missing.clear()
        assertEquals("settings.hostDetail.notAKey", Strings.t("settings.hostDetail.notAKey"))
        assertTrue(Strings.missing.contains("settings.hostDetail.notAKey"))
    }

    /** R5：消息终止/错误条文案两表齐全、占位符可替换、原文保留不截断。 */
    @Test
    fun `R5 终止条文案两表齐全且原文逐字保留`() {
        val keys = listOf(
            "ui.terminationAborted",
            "ui.terminationAbortedNoMessage",
            "ui.terminationError",
            "ui.terminationErrorNoMessage",
            "ui.terminationLength",
            "ui.terminationLengthDetail",
        )
        for (k in keys) {
            assertTrue("zh 缺键: $k", ZH_CN.containsKey(k))
            assertTrue("en 缺键: $k", EN.containsKey(k))
        }
        val detail = "401 Unauthorized: invalid api key"
        assertEquals("意外中断：$detail", Strings.t("ui.terminationError", "message" to detail))
        assertEquals("已中止：Operation aborted", Strings.t("ui.terminationAborted", "message" to "Operation aborted"))
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("Interrupted: $detail", Strings.t("ui.terminationError", "message" to detail))
        assertEquals("Aborted: Operation aborted", Strings.t("ui.terminationAborted", "message" to "Operation aborted"))
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertTrue("终止文案不该写死 pi 的 bash 文案 command aborted", !Strings.t("ui.terminationAbortedNoMessage").contains("command aborted"))
    }
}

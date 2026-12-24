package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * native-slash-r1 + slash-subcommand-r1 安卓侧契约：内置/扩展命令解析 / 路由 / 候选过滤 /
 * 子命令参数候选 / 补全上下文 / 来源角标 / `/help` 文案。
 *
 * 纯 JVM 单测（无网络、无 Android 依赖）：[AppViewModel.send] 的分流与 [slashCandidates] /
 * [slashArgumentCandidates] / [slashCompletionAt] 的候选列表都直接调这些函数，所以这里覆盖的就是真机上的实际判定。
 * 与 web `pi-hub-web/model-update.js` 同规则的共享矩阵另见 `ParityFixtureTest` + `fixtures/intents/slash.json`。
 */
class NativeSlashTest {

    private fun cmd(
        name: String,
        source: String = "builtin",
        supported: Boolean = true,
        aliases: List<String> = emptyList(),
        usage: String? = "/$name",
        hint: String? = null,
        subcommands: List<SlashSubcommand>? = null,
    ) = SlashCommand(
        name = name,
        description = "说明 $name",
        source = source,
        aliases = aliases,
        supported = supported,
        hint = hint,
        usage = usage,
        subcommands = subcommands,
    )

    private val auto = cmd(
        "auto",
        source = "extension",
        usage = "/auto on|off|status",
        subcommands = listOf(
            SlashSubcommand("on", "开启"),
            SlashSubcommand("off", "关闭"),
            SlashSubcommand("status", "查看状态"),
        ),
    )
    private val timer = cmd(
        "timer",
        source = "extension",
        usage = "/timer list|cancel",
        subcommands = listOf(SlashSubcommand("list", "列出"), SlashSubcommand("cancel", "取消")),
    )

    private val commands = listOf(
        cmd("model", aliases = listOf("m"), usage = "/model [provider/model]"),
        cmd("compact", usage = "/compact [instructions]"),
        cmd("export"),
        cmd("help"),
        cmd("tree", supported = false, hint = "网页/手机暂无树视图"),
        cmd("share", supported = false, hint = "用导出/分享"),
        cmd("skill:review", source = "skill"),
        cmd("my-template", source = "prompt"),
        auto,
        timer,
    )

    @Test
    fun `解析名字与参数`() {
        val parsed = parseNativeSlash("/compact 只保留 结论", commands)
        assertEquals("compact", parsed?.name)
        assertEquals("只保留 结论", parsed?.args)
        assertEquals("builtin", parsed?.cmd?.source)
    }

    @Test
    fun `解析别名`() {
        val parsed = parseNativeSlash("/m gpt/x", commands)
        assertEquals("model", parsed?.name)
        assertEquals("gpt/x", parsed?.args)
    }

    @Test
    fun `去空白且大小写不敏感`() {
        assertEquals("model", parseNativeSlash("  /MODEL gpt/x ", commands)?.name)
    }

    @Test
    fun `扩展命令带子命令参数也路由为命令`() {
        val parsedAuto = parseNativeSlash("/auto on", commands)
        assertEquals("auto", parsedAuto?.name)
        assertEquals("on", parsedAuto?.args)
        assertEquals("extension", parsedAuto?.cmd?.source)
        val parsedTimer = parseNativeSlash("/timer list", commands)
        assertEquals("timer", parsedTimer?.name)
        assertEquals("list", parsedTimer?.args)
        val bare = parseNativeSlash("/auto", commands)
        assertEquals("auto", bare?.name)
        assertEquals("", bare?.args)
    }

    @Test
    fun `前导 slash 命令名归一且 builtin 优先于 extension`() {
        val slashNamed = listOf(cmd("/model", source = "builtin"))
        assertEquals("model", parseNativeSlash("/model x", slashNamed)?.name)
        assertNull(parseNativeSlash("//model", commands))
        val extFirst = listOf(
            SlashCommand(name = "model", description = "扩展同名", source = "extension"),
            cmd("model", source = "builtin"),
        )
        assertEquals("builtin", parseNativeSlash("/model", extFirst)?.cmd?.source)
    }

    @Test
    fun `非命令来源一律 null`() {
        assertNull(parseNativeSlash("/nope", commands))
        assertNull(parseNativeSlash("/skill:review x", commands))
        assertNull(parseNativeSlash("/my-template", commands))
        assertNull(parseNativeSlash("hello /model", commands))
        assertNull(parseNativeSlash("/", commands))
        assertNull(parseNativeSlash("/model", emptyList()))
    }

    @Test
    fun `老服务端只有扩展项时行为不回归`() {
        val legacy = listOf(cmd("skill:review", source = "skill"))
        assertNull(parseNativeSlash("/model", legacy))
        assertNull(parseNativeSlash("/tree", commands.filter { it.source != "builtin" }))
    }

    @Test
    fun `路由决策区分 command 与 unsupported`() {
        assertEquals(NativeSlashRouteKind.COMMAND, nativeSlashRoute("/model gpt/x", commands)?.kind)
        assertEquals(NativeSlashRouteKind.UNSUPPORTED, nativeSlashRoute("/share", commands)?.kind)
        assertEquals(NativeSlashRouteKind.COMMAND, nativeSlashRoute("/auto on", commands)?.kind)
        assertNull(nativeSlashRoute("/nope x", commands))
        assertNull(nativeSlashRoute("hello /auto on", commands))
    }

    @Test
    fun `候选只含 supported 且保持顺序`() {
        val names = slashCandidates(commands, "").map { it.name }
        assertEquals(
            listOf("model", "compact", "export", "help", "skill:review", "my-template", "auto", "timer"),
            names,
        )
        assertTrue(slashCandidates(commands, "co").map { it.name } == listOf("compact"))
        // 子串匹配（非仅前缀）：与 web slashCandidates.includes(q) 同口径
        assertEquals(listOf("model"), slashCandidates(commands, "odel").map { it.name })
        assertEquals(listOf("compact"), slashCandidates(commands, "CO").map { it.name })
        assertTrue(slashCandidates(commands, "zzz").isEmpty())
        assertEquals(2, slashCandidates(commands, "", limit = 2).size)
        // query=null 同 web 视作空串（全部候选）
        assertEquals(names, slashCandidates(commands, null).map { it.name })
    }

    @Test
    fun `supported 缺省视为可用`() {
        val legacy = SlashCommand(name = "legacy", description = null, source = "extension")
        assertTrue(legacy.supported)
        assertEquals(listOf("legacy"), slashCandidates(listOf(legacy), "").map { it.name })
    }

    @Test
    fun `坏样本自证 unsupported 真的会被候选过滤`() {
        // 反证断言非恒真：未过滤的表里确实含 unsupported
        assertTrue(commands.any { !it.supported })
        assertTrue(slashCandidates(commands, "").none { !it.supported })
    }

    @Test
    fun `子命令参数候选前缀匹配大小写不敏感并保留顺序`() {
        assertEquals(listOf("on", "off", "status"), slashArgumentCandidates(auto, "").map { it.value })
        assertEquals(listOf("on", "off"), slashArgumentCandidates(auto, "o").map { it.value })
        assertEquals(listOf("status"), slashArgumentCandidates(auto, "st").map { it.value })
        assertEquals(listOf("on", "off"), slashArgumentCandidates(auto, "O").map { it.value })
        assertTrue(slashArgumentCandidates(auto, "zz").isEmpty())
        assertEquals(1, slashArgumentCandidates(auto, "", limit = 1).size)
        val first = slashArgumentCandidates(auto, "").first()
        assertEquals("auto", first.command)
        assertEquals("开启", first.description)
        assertEquals("extension", first.source)
        assertEquals(listOf("list"), slashArgumentCandidates(timer, "l").map { it.value })
        assertEquals(listOf("list", "cancel"), slashArgumentCandidates(timer, "").map { it.value })
    }

    @Test
    fun `坏或空 subcommands 不抛且过滤坏条目`() {
        assertTrue(slashArgumentCandidates(null, "").isEmpty())
        assertTrue(slashArgumentCandidates(cmd("foo", source = "extension"), "").isEmpty())
        assertTrue(slashArgumentCandidates(cmd("model"), "").isEmpty())
        val dirty = cmd(
            "dirty",
            source = "extension",
            subcommands = listOf(
                SlashSubcommand(""),
                SlashSubcommand("   "),
                SlashSubcommand("on"),
                SlashSubcommand(" off "),
                SlashSubcommand("ON"),
                SlashSubcommand("status", ""),
            ),
        )
        val vals = slashArgumentCandidates(dirty, "")
        assertEquals(listOf("on", "off", "status"), vals.map { it.value })
        assertEquals(listOf("", "", ""), vals.map { it.description })
    }

    @Test
    fun `补全上下文命令名与参数前缀`() {
        val c1 = slashCompletionAt("/au", 3, commands)
        assertTrue(c1 is SlashCompletion.Command)
        assertEquals("au", (c1 as SlashCompletion.Command).needle)
        assertEquals(0, c1.from)
        assertEquals(3, c1.to)

        val c2 = slashCompletionAt("/auto ", 6, commands)
        assertTrue(c2 is SlashCompletion.Argument)
        assertEquals("auto", (c2 as SlashCompletion.Argument).command)
        assertEquals("", c2.prefix)
        assertEquals(6, c2.from)
        assertEquals(6, c2.to)

        val c3 = slashCompletionAt("/auto o", 7, commands)
        assertTrue(c3 is SlashCompletion.Argument)
        assertEquals("o", (c3 as SlashCompletion.Argument).prefix)
        assertEquals(6, c3.from)
        assertEquals(7, c3.to)

        val c4 = slashCompletionAt("/m ", 3, commands)
        assertEquals("model", (c4 as SlashCompletion.Argument).command)
    }

    @Test
    fun `补全上下文无匹配与后续参数返回 null`() {
        assertNull(slashCompletionAt("/auto on more", 13, commands))
        assertNull(slashCompletionAt("/nope ", 6, commands))
        assertNull(slashCompletionAt("https://x/auto ", 14, commands))
        assertNull(slashCompletionAt("正常一句话", 5, commands))
    }

    @Test
    fun `来源角标 builtin 显示内置`() {
        assertEquals("内置", nativeSourceLabel("builtin"))
        assertEquals("skill", nativeSourceLabel("skill"))
        assertEquals("", nativeSourceLabel(null))
    }

    @Test
    fun `help 只列 supported 并带 usage`() {
        val text = nativeHelpText(commands)
        assertTrue(text.contains("/model [provider/model]"))
        assertTrue(text.contains("/help"))
        assertTrue(!text.contains("/tree"))
        assertTrue(nativeHelpText(emptyList()).contains("升级"))
    }

    @Test
    fun `supported 改 false 后解析结果标记为不可执行`() {
        val flipped = commands.map { if (it.name == "compact") it.copy(supported = false, hint = "不能执行") else it }
        val parsed = parseNativeSlash("/compact", flipped)
        assertEquals("compact", parsed?.name)
        assertEquals(false, parsed?.cmd?.supported == true)
        // 合并表里 Unsupported 的命令也不再进候选
        assertTrue(slashCandidates(flipped, "co").isEmpty())
    }

    // ---------- F1-2 / V-2：无参 `/model` 的清单必须在横幅里列出来 ----------

    private val models = listOf(
        "custom.ustc-pool/ustc-dsf",
        "deepseek/deepseek-flash",
        "anthropic/claude-sonnet-4.5",
        "openai/gpt-5.1",
        "google/gemini-3-pro",
        "xai/grok-4",
        "moonshot/kimi-k2",
        "zhipu/glm-4.6",
    )

    @Test
    fun `无参 model 横幅列出至少两个模型名与总数`() {
        val text = nativeModelListText("当前模型 ${models.first()}", models)
        assertTrue(text, models.count { text.contains(it) } >= 2) // 至少命中 2 个模型名
        assertTrue(text, text.contains("可用 8 个："))
        assertTrue(text, text.startsWith("当前模型 custom.ustc-pool/ustc-dsf；"))
    }

    @Test
    fun `无参 model 清单截断到 4 个并挂省略号`() {
        val text = nativeModelListText("当前模型 ${models.first()}", models)
        val shown = text.substringAfter("可用 8 个：")
        assertEquals(4, shown.split("、").size)
        assertTrue(text, text.endsWith("…"))
    }

    @Test
    fun `无清单或少于上限时不挂省略号`() {
        assertEquals("当前模型 a/b", nativeModelListText("当前模型 a/b", emptyList()))
        assertEquals("当前模型 a/b；可用 2 个：a/b、c/d", nativeModelListText("当前模型 a/b", listOf("a/b", "c/d")))
    }

    @Test
    fun `坏样本：丢掉清单只剩 message 时命中不到两个名字`() {
        // 反证：同一条断言的判据对旧行为（只 toast message）必须判红
        val head = nativeModelListText("当前模型 ${models.first()}", emptyList())
        assertTrue(models.count { head.contains(it) } < 2)
    }

    @Test
    fun `老服务端没有 message 时用可读兜底`() {
        assertTrue(nativeModelListText(null, models).startsWith("当前会话还没选模型；可用 8 个："))
    }
}

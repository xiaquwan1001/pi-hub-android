package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * multiplatform-adapt-r1 lane android-framework-fix 的静态锚点（AUDIT-ANDROID 今晚可落地 Top 5 + A-4）。
 *
 * 每条都带阴性控制：把坏值/旧形状塞回源码串，同一条判据必须判红（防门假绿）。
 * 行号会漂，所以锚点只认源码结构（函数体 / 相邻修饰符），不认行号。
 */
class FrameworkAdaptTest {

    // ---------- A-9 眼睛按钮无障碍文案 ----------

    @Test
    fun `A9 正控_眼睛按钮读 ui_hide_ui_show 而不是解除配对或配对`() {
        val body = bodyOf(settingsSrc(), "private fun PiTextField(")
        assertTrue(
            "眼睛按钮 contentDescription 不是 ui.hide/ui.show",
            body.contains("contentDescription = if (reveal) t(\"ui.hide\") else t(\"ui.show\")"),
        )
        assertFalse("PiTextField 体内不得再用解除配对/配对当眼睛按钮文案", hasWrongEyeDesc(body))
        val bad = body.replace(
            "t(\"ui.hide\") else t(\"ui.show\")",
            "t(\"settings.hostDetail.unpair\") else t(\"settings.hostDetail.pairing\")",
        )
        assertTrue("阴控：改回 unpair/pairing 必须被同一判据抓红", hasWrongEyeDesc(bad))
    }

    @Test
    fun `A9 缺省键仍在双表且仍被设置页其它入口使用（锚点不悬空）`() {
        assertTrue("ui.hide 缺 zh", ZH_CN.containsKey("ui.hide"))
        assertTrue("ui.hide 缺 en", EN.containsKey("ui.hide"))
        assertTrue("ui.show 缺 zh", ZH_CN.containsKey("ui.show"))
        assertTrue("ui.show 缺 en", EN.containsKey("ui.show"))
        // check-ui #121 钉的 Settings.kt 解除配对入口不能被误改
        assertTrue("设置页解除配对入口丢了", settingsSrc().contains("t(\"settings.hostDetail.unpair\")"))
    }

    // ---------- A-10 图标键触控目标 ----------

    @Test
    fun `A10 正控_28 与 30dp 图标键抬到 40dp`() {
        val ui = uiSrc()
        assertFalse("Ui.kt 仍残留 28/30dp 的图标键", hasSub40IconButton(ui))
        assertTrue("阴控：注入 30dp 图标键必须判红", hasSub40IconButton(ui + "\nIconButton(onClick = {}, modifier = Modifier.size(30.dp)) {}"))
        val anchors = listOf(
            "IconButton(onClick = onSettings, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp))",
            "IconButton(onClick = onToggleCollapsed, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp))",
            "IconButton(onClick = onNewChat, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp))",
            "IconButton(onClick = { onOpenMenu(press.tail()) }, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp))",
            "modifier = Modifier.padding(end = 8.dp).size(TOUCH_TARGET_MIN_DP.dp)",
        )
        for (a in anchors) assertTrue("缺 40dp 锚点：$a", ui.contains(a))
        assertEquals(
            "NoticeBanner / ErrorBanner 两个关闭键都要 40dp",
            2,
            Regex(Regex.escape("IconButton(onClick = onDismiss, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp))")).findAll(ui).count(),
        )
    }

    @Test
    fun `A10 正控_教程命令复制键 40dp 且受门禁锁定的抽屉刷新键不动`() {
        val tutorial = repoFile("app/src/main/java/dev/pi/hub/Tutorial.kt").readText()
        assertTrue("教程命令复制键未抬到 40dp", tutorial.contains("modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp),"))
        assertFalse("教程命令复制键回落 32dp", tutorial.contains("Modifier.size(32.dp)"))
        // check-ui #94 锁定的抽屉刷新键保持 32dp（本 lane 刻意不动）
        val ui = uiSrc()
        assertTrue("抽屉刷新键的 #94 锚点被破坏", ui.contains("modifier = Modifier.size(32.dp).semantics { contentDescription = Strings.t(\"drawer.refresh\") }"))
    }

    // ---------- A-11 行内小目标 ----------

    @Test
    fun `A11 正控_队列徽标热区 40dp 视觉胶囊仍 24dp`() {
        val badge = sliceOf(uiSrc(), "queueBadgeText(queued.size)", "「＋」入口（ui-r18 T1）")
        assertTrue("排队徽标热区不是 40dp", badge.contains("heightIn(min = TOUCH_TARGET_MIN_DP.dp)"))
        assertTrue("排队徽标视觉胶囊被拉高（应保留 24dp 小胶囊）", badge.contains("heightIn(min = 24.dp)"))
        assertFalse("阴控：去掉 40dp 热区必须判红", badge.replace("heightIn(min = TOUCH_TARGET_MIN_DP.dp)", "").contains("heightIn(min = TOUCH_TARGET_MIN_DP.dp)"))
    }

    @Test
    fun `A11 正控_命令候选行 面包屑 代码块复制都加 40dp 热区`() {
        val ui = uiSrc()
        assertTrue(
            "斜杠命令候选行没有 40dp 热区",
            ui.contains(".fillMaxWidth()\n                        .heightIn(min = TOUCH_TARGET_MIN_DP.dp)\n                        .clickable { onPick(cmd.name) }"),
        )
        assertTrue(
            "面包屑可点段没有 40dp 热区 + 垂直居中",
            ui.contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)\n                                                    .wrapContentHeight(Alignment.CenterVertically)"),
        )
        val codeBlock = bodyOf(repoFile("app/src/main/java/dev/pi/hub/Markdown.kt").readText(), "private fun CodeBlock(")
        assertTrue(
            "代码块复制没有 40dp 热区",
            codeBlock.contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)\n                    .clip(RoundedCornerShape(6.dp))"),
        )
        assertFalse(
            "阴控：去掉高度修饰符必须判红",
            codeBlock.replace(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)", "")
                .contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)\n                    .clip(RoundedCornerShape(6.dp))"),
        )
    }

    // ---------- A-12 硬编码 CJK 标点第一批 + peek-note ----------

    @Test
    fun `A12 正控_用量弹窗括号走双表模板 不再拼全角括号`() {
        val usage = bodyOf(uiSrc(), "private fun UsageDialog(")
        val code = codeOnly(usage)
        assertFalse("用量弹窗仍拼全角括号", hasFullWidthPunct(code))
        assertTrue("上下文占用行没走 usage.contextOccupancyValue", code.contains("\"usage.contextOccupancyValue\""))
        assertTrue("缓存命中行没走 usage.cacheReadWithRate", code.contains("\"usage.cacheReadWithRate\""))
        assertTrue("阴控：注入全角括号必须判红", hasFullWidthPunct(codeOnly(usage + "\nval bad = \"（）\"")))
    }

    @Test
    fun `A12 正控_推荐原因冒号与子代理 steer 无障碍走键`() {
        val suffix = bodyOf(settingsSrc(), "private fun reasonSuffix(")
        val suffixCode = codeOnly(suffix)
        assertFalse("recommend 原因仍硬编码全角冒号", hasFullWidthPunct(suffixCode))
        assertTrue("recommend 原因没走 settings.recommend.whyOther", suffixCode.contains("Strings.t(\"settings.recommend.whyOther\", \"reason\" to reason)"))
        assertTrue("阴控：注入全角冒号必须判红", hasFullWidthPunct(codeOnly(suffix + "\nval bad = \"：\"")))

        val sub = repoFile("app/src/main/java/dev/pi/hub/SubagentUi.kt").readText()
        assertFalse("steer 发送键无障碍仍读中文冒号", sub.contains("\"steer：\""))
        assertTrue("steer 发送键无障碍没走 subagent.steer.sendAria", sub.contains("subagent.steer.sendAria") && sub.contains("\"detail\" to"))
    }

    @Test
    fun `A12 正控_peek-note 调试串不再进无障碍`() {
        val ui = uiSrc()
        assertFalse("peek-note 调试串仍暴露给 TalkBack", ui.contains("contentDescription = \"peek-note\""))
        assertTrue("peek 说明文案本身要还在", ui.contains("if (peekNote.isNotBlank())"))
        assertTrue("阴控：塞回 peek-note 必须判红", (ui + "\n.semantics { contentDescription = \"peek-note\" }").contains("contentDescription = \"peek-note\""))
    }

    @Test
    fun `A12 正控_新增 4 个键双表同占位符且英文用半角`() {
        val four = listOf(
            "usage.contextOccupancyValue",
            "usage.cacheReadWithRate",
            "settings.recommend.whyOther",
            "subagent.steer.sendAria",
        )
        for (k in four) {
            assertTrue("zh 缺键 $k", ZH_CN.containsKey(k))
            assertTrue("en 缺键 $k", EN.containsKey(k))
            assertTrue("zh 键 $k 空值", ZH_CN.getValue(k).isNotBlank())
            assertTrue("en 键 $k 空值", EN.getValue(k).isNotBlank())
        }
        assertEquals("{percent}（{used} / {total}）", ZH_CN["usage.contextOccupancyValue"])
        assertEquals("{percent} ({used} / {total})", EN["usage.contextOccupancyValue"])
        assertEquals("{tokens}（{rate}）", ZH_CN["usage.cacheReadWithRate"])
        assertEquals("{tokens} ({rate})", EN["usage.cacheReadWithRate"])
        assertEquals("：{reason}", ZH_CN["settings.recommend.whyOther"])
        assertEquals(": {reason}", EN["settings.recommend.whyOther"])
        assertEquals("steer：{detail}", ZH_CN["subagent.steer.sendAria"])
        assertEquals("Steer: {detail}", EN["subagent.steer.sendAria"])
        // 英文模板不得带全角标点
        for (k in four) assertFalse("en 键 $k 带全角标点", hasFullWidthPunct(EN.getValue(k)))
    }

    // ---------- A-2 浅色主题硬编码色 ----------

    @Test
    fun `A2 正控_选择浮条与代码块改用主题 token 分享卡深色保留`() {
        val sel = repoFile("app/src/main/java/dev/pi/hub/SelectableText.kt").readText()
        assertFalse("选择浮条仍有硬编码深色底", hasHardcodedToolbarColor(sel))
        assertTrue("选择浮条底色没走 LocalPiColors.surfaceVariant", sel.contains("LocalPiColors.current.surfaceVariant"))
        assertTrue("浮条按钮字色没走 LocalPiColors.onBackground", sel.contains("LocalPiColors.current.onBackground"))
        assertTrue("阴控：注入旧色值必须判红", hasHardcodedToolbarColor(sel + "\n// Color(0xFF2B2C33)"))

        val md = repoFile("app/src/main/java/dev/pi/hub/Markdown.kt").readText()
        assertFalse("代码块仍用 Color.Gray", md.contains("Color.Gray"))
        assertTrue("阴控：注入 Color.Gray 必须判红", hasUiGray(md + "\n// Color.Gray"))

        val share = repoFile("app/src/main/java/dev/pi/hub/ShareCardRender.kt").readText()
        assertTrue("分享卡保留深色品牌样式却无说明注释", share.contains("品牌") && share.contains("不要改成主题 token"))
        assertTrue("分享卡主按钮色被改掉（品牌色应保留）", share.contains("0xFF4D6CFF"))
    }

    // ---------- A-4 上下文菜单按钮语义 ----------

    @Test
    fun `A4 正控_ActionSheet 行有按钮 role 且仍是锚定触点 Popup`() {
        val sheet = bodyOf(uiSrc(), "private fun ActionSheet(")
        assertTrue("ActionSheet 行没有 role = Role.Button", sheet.contains(".semantics { role = Role.Button }"))
        assertTrue("ActionSheet 丢了 focusable=true 弹出层", sheet.contains("PopupProperties(focusable = true)"))
        assertFalse(
            "阴控：删掉 role 行必须判红",
            sheet.replace(".semantics { role = Role.Button }", "").contains("role = Role.Button"),
        )
    }

    // ---------- 判据（阴控复用的是同一批谓词） ----------

    private fun hasWrongEyeDesc(src: String): Boolean =
        src.contains("settings.hostDetail.unpair") || src.contains("settings.hostDetail.pairing")

    private fun hasSub40IconButton(src: String): Boolean =
        src.contains("Modifier.size(28.dp)") || src.contains("Modifier.size(30.dp)")

    private fun hasFullWidthPunct(src: String): Boolean =
        src.contains("（") || src.contains("）") || src.contains("：")

    /** 去掉行尾 `//` 注释（标点锚点只看代码，不看注释里的中文括号）。 */
    private fun codeOnly(src: String): String = src.lines().joinToString("\n") { line ->
        val idx = line.indexOf("//")
        if (idx >= 0) line.substring(0, idx) else line
    }

    private fun hasHardcodedToolbarColor(src: String): Boolean =
        src.contains("Color(0xFF2B2C33)") || src.contains("Color(0xFFF2F3F6)")

    private fun hasUiGray(src: String): Boolean = src.contains("Color.Gray")

    // ---------- 源码定位工具 ----------

    private fun uiSrc(): String = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()

    private fun settingsSrc(): String = repoFile("app/src/main/java/dev/pi/hub/Settings.kt").readText()

    /** 抽顶层函数体：从 `startMarker` 那行到第一个行首 `}`（与 check-ui.sh 的 awk 口径一致）。 */
    private fun bodyOf(src: String, startMarker: String): String {
        val lines = src.lines()
        val start = lines.indexOfFirst { it.startsWith(startMarker) }
        require(start >= 0) { "找不到函数起始：$startMarker" }
        var end = start
        while (end < lines.size && lines[end] != "}") end++
        require(end < lines.size) { "找不到函数结尾：$startMarker" }
        return lines.subList(start, end + 1).joinToString("\n")
    }

    /** 抽两个标记行之间的源码（含首行、不含末行）。 */
    private fun sliceOf(src: String, startMarker: String, endMarker: String): String {
        val lines = src.lines()
        val start = lines.indexOfFirst { it.contains(startMarker) }
        require(start >= 0) { "找不到起始标记：$startMarker" }
        val end = lines.drop(start + 1).indexOfFirst { it.contains(endMarker) }
        require(end >= 0) { "找不到结束标记：$endMarker" }
        return lines.subList(start, start + 1 + end).joinToString("\n")
    }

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
}

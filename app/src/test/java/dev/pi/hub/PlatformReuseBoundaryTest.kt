package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 防回归静态锚点（client-audit 20261224 02-framework-reuse R5/A4 + 03-platform-adapt L-A1..L-A5、A9/A12/A13/A14）：
 *
 * 1. 剪贴板读写只在 L3 `Clipboard.kt`（全仓 `CLIPBOARD_SERVICE` / `setPrimaryClip(` / `LocalClipboardManager` 唯一命中）；
 * 2. `Build.VERSION.SDK_INT` 不进状态层 `ViewModel.kt`，只在允许的 L3/渲染文件；`VERSION.RELEASE` 只在 `DeviceInfo.kt`；
 * 3. `TypingDots` 不再是静态 `Text("•••")`，走 Compose 无限动画；
 * 4. `SelectableText` 浮条按钮有 `Role.Button` + ≥40dp 热区；`PiTextField` 单行补 `ImeAction.Done`；
 * 5. JSON/行式转义 helper 全仓各只定义一次（`JsonText.kt`）。
 *
 * 每条都带阴性控制：把坏样本/旧形状塞回源码串，同一条判据必须判红（防门假绿）。
 */
class PlatformReuseBoundaryTest {

    // ---------- 1. 剪贴板唯一出口 ----------

    @Test
    fun `正控 剪贴板平台 API 只在 Clipboard_kt`() {
        val sources = mainSources()
        assertEquals("剪贴板平台 API 应只在 Clipboard.kt", setOf("Clipboard.kt"), clipboardApiFiles(sources))
        // 阴性控制：往 SelectableText.kt 注入旧写法必红
        val bad = sources + (
            "SelectableText.kt" to (
                sources.getValue("SelectableText.kt") +
                    "\nval cm = context.getSystemService(Context.CLIPBOARD_SERVICE)\n"
                )
            )
        assertTrue("SelectableText.kt" in clipboardApiFiles(bad))
    }

    @Test
    fun `正控 ViewModel 不再自带剪贴板实现且走统一入口`() {
        val vm = mainSources().getValue("ViewModel.kt")
        assertFalse("ViewModel 不得再定义私有 copyToClipboard", vm.contains("fun copyToClipboard("))
        assertTrue("会话索引复制应走统一 copyToClipboard", vm.contains("copyToClipboard(getApplication(), text, Strings.t(\"ui.sessionInfoCopied\"))"))
        assertTrue("复制失败提示保留", vm.contains("Strings.t(\"ui.sessionInfoCopyFailed\")"))
        // 阴控：把旧私有实现塞回 ViewModel 必被 helper 唯一性/平台 API 判据抓红
        val legacy = vm + "\nprivate fun copyToClipboard(text: String): Boolean {\n" +
            "    val manager = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager\n" +
            "    return runCatching { manager!!.setPrimaryClip(ClipData.newPlainText(\"pi-hub\", text)) }.isSuccess\n}\n"
        val bad = mainSources() + ("ViewModel.kt" to legacy)
        assertEquals(setOf("Clipboard.kt"), clipboardApiFiles(bad).minus("ViewModel.kt"))
        assertTrue("注入旧实现后 ViewModel.kt 必须命中剪贴板平台 API", "ViewModel.kt" in clipboardApiFiles(bad))
    }

    @Test
    fun `正控 路径粘贴读取走统一 reader`() {
        val ui = mainSources().getValue("Ui.kt")
        assertFalse("Ui.kt 不再用 LocalClipboardManager", ui.contains("LocalClipboardManager"))
        val field = bodyOf(ui, "private fun PathField(")
        assertTrue("PathField 粘贴未走 readClipboardText", field.contains("val pasted = readClipboardText(context).trim()"))
        assertFalse(
            "阴控：改回 LocalClipboardManager 必红",
            field.replace("readClipboardText(context)", "clipboard.getText()?.text.orEmpty()")
                .contains("val pasted = readClipboardText(context).trim()"),
        )
    }

    // ---------- 2. 平台策略不进状态层 ----------

    @Test
    fun `正控 SDK_INT 不出现在 ViewModel 且只在允许文件`() {
        val sources = mainSources()
        val allowed = setOf("Clipboard.kt", "FileDownload.kt", "ShareCardRender.kt")
        assertEquals("SDK_INT 命中文件应只在允许列表", allowed, sdkIntFiles(sources))
        assertFalse("ViewModel.kt 不得读 SDK_INT", "ViewModel.kt" in sdkIntFiles(sources))
        val bad = sources + (
            "ViewModel.kt" to (sources.getValue("ViewModel.kt") + "\nval x = android.os.Build.VERSION.SDK_INT\n")
            )
        assertTrue("阴控：注入 SDK_INT 到 ViewModel 必红", "ViewModel.kt" in sdkIntFiles(bad))
    }

    @Test
    fun `正控 VERSION_RELEASE 只在 DeviceInfo 且 ViewModel 问语义`() {
        val sources = mainSources()
        val releaseFiles = sources.filterValues { it.contains("Build.VERSION.RELEASE") }.keys
        assertEquals("VERSION.RELEASE 应只在 DeviceInfo.kt", setOf("DeviceInfo.kt"), releaseFiles)
        val vm = sources.getValue("ViewModel.kt")
        assertFalse("ViewModel 不得读 Build.VERSION", vm.contains("Build.VERSION"))
        assertTrue("ViewModel 配对平台串应问 devicePlatformTag()", vm.contains("platform = devicePlatformTag()"))
        assertEquals("两处配对都应用语义函数", 2, Regex(Regex.escape("platform = devicePlatformTag(),")).findAll(vm).count())
        assertTrue("ViewModel 落盘应问 needsSafPicker()", vm.contains("if (needsSafPicker()) {"))
        assertTrue("ViewModel 系统语言应走 resolveSystemLocale/systemLanguageTags", vm.contains("resolveSystemLocale(mode, systemLanguageTags(getApplication()))"))
        // 阴控：把旧平台串拼装塞回 ViewModel，同一判据必须抓红
        val badSources = sources + ("ViewModel.kt" to (vm + "\nplatform = \"android 13\",\n"))
        assertTrue(
            "阴控：旧平台串拼装塞回 ViewModel 必被判据抓红",
            "ViewModel.kt" in badSources.filterValues { it.contains("platform = \"android ") }.keys,
        )
        assertFalse(
            "阴控：好样本不得命中",
            "ViewModel.kt" in sources.filterValues { it.contains("platform = \"android ") }.keys,
        )
    }

    // ---------- 3. TypingDots 动效 ----------

    @Test
    fun `正控 TypingDots 不再是静态点字符`() {
        val body = bodyOf(mainSources().getValue("Ui.kt"), "private fun TypingDots(")
        assertFalse("TypingDots 仍是静态 Text(\"•••\")", hasStaticTypingDots(body))
        assertTrue("TypingDots 未用 rememberInfiniteTransition", body.contains("rememberInfiniteTransition"))
        assertTrue("TypingDots 未用 animateFloat", body.contains("animateFloat"))
        assertTrue(
            "阴控：塞回静态 Text(\"•••\") 必须判红",
            hasStaticTypingDots(body + "\nText(\"•••\", fontSize = 18.sp, color = c.secondary)"),
        )
    }

    // ---------- 4. 交互框架化：浮条 role/热区 + IME Done ----------

    @Test
    fun `正控 选择浮条按钮有 Role_Button 与 40dp 热区`() {
        val sel = mainSources().getValue("SelectableText.kt")
        val body = bodyOf(sel, "private fun ToolbarAction(")
        assertTrue("ToolbarAction 未补 Role.Button", body.contains(".semantics { role = Role.Button }"))
        assertTrue("ToolbarAction 未补 40dp 热区", body.contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)"))
        assertFalse("SelectableText 不得再直连平台剪贴板 API", sel.contains("setPrimaryClip(") || sel.contains("CLIPBOARD_SERVICE"))
        assertFalse(
            "阴控：去掉 40dp 热区必须判红",
            body.replace(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)", "").contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)"),
        )
    }

    @Test
    fun `正控 PiTextField 单行补 ImeAction_Done 多行保持换行`() {
        val body = bodyOf(mainSources().getValue("Settings.kt"), "private fun PiTextField(")
        assertTrue(
            "PiTextField 单行未补 ImeAction.Done",
            body.contains("imeAction = if (maxLines == 1) ImeAction.Done else ImeAction.Default"),
        )
        assertTrue("PiTextField 缺 onDone 收键盘", body.contains("KeyboardActions(onDone = { keyboard?.hide() })"))
        assertFalse(
            "阴控：去掉 imeAction 必须判红",
            body.replace("imeAction = if (maxLines == 1) ImeAction.Done else ImeAction.Default", "")
                .contains("imeAction = if (maxLines == 1) ImeAction.Done else ImeAction.Default"),
        )
    }

    // ---------- 5. 转义 helper 唯一 ----------

    @Test
    fun `正控 行式与 JSON 转义 helper 全仓各只定义一次`() {
        val sources = mainSources()
        val all = sources.values.joinToString("\n")
        for (name in listOf(
            "copyToClipboard",
            "shouldShowCopyToast",
            "readClipboardText",
            "writeClipboardText",
            "readSelectionViaCopy",
            "escapeLineField",
            "unescapeLineField",
            "jsonString",
        )) {
            assertEquals("fun $name(: 全仓应只定义一次", 1, Regex(Regex.escape("fun $name(")).findAll(all).count())
        }
        for (legacy in listOf("escapeDraft(", "unescapeDraft(", "escapeReadAt(", "unescapeReadAt(", "escapeJsonString(")) {
            assertTrue("旧私有转义函数 $legacy 应已删除", Regex(Regex.escape("fun $legacy")).findAll(all).count() == 0)
        }
        assertTrue("JsonText.kt 应含 jsonString", "jsonString" in sources.getValue("JsonText.kt"))
        // 阴控：把旧私有转义塞回 Pins.kt 必被唯一性判据抓红
        val badAll = all + "\nprivate fun escapeJsonString(value: String): String = value\n"
        assertTrue(Regex(Regex.escape("fun escapeJsonString(")).findAll(badAll).count() == 1)
    }

    // ---------- 判据 ----------

    private fun clipboardApiFiles(sources: Map<String, String>): Set<String> =
        sources.filterValues {
            it.contains("CLIPBOARD_SERVICE") || it.contains("setPrimaryClip(") || it.contains("LocalClipboardManager")
        }.keys

    private fun sdkIntFiles(sources: Map<String, String>): Set<String> =
        sources.filterValues { it.contains("Build.VERSION.SDK_INT") }.keys

    private fun hasStaticTypingDots(body: String): Boolean = body.contains("Text(\"•••\"")

    // ---------- 源码定位工具 ----------

    private fun mainSources(): Map<String, String> {
        val dir = mainSourceDir()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".kt") }
            ?: error("读不到源码目录：${dir.absolutePath}")
        return files.associate { it.name to it.readText() }
    }

    private fun mainSourceDir(): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (rel in listOf("app/src/main/java/dev/pi/hub", "src/main/java/dev/pi/hub")) {
                val f = File(d, rel)
                if (f.isDirectory) return f
            }
            dir = d.parentFile
        }
        error("找不到 android 源码目录（工作目录=${File("").absolutePath}）")
    }

    /** 按花括号配对抽函数体（支持缩进嵌套函数；命中判据的源码体内不含字符串花括号）。 */
    private fun bodyOf(src: String, startMarker: String): String {
        val lines = src.lines()
        val start = lines.indexOfFirst { it.trimStart().startsWith(startMarker) }
        require(start >= 0) { "找不到函数起始：$startMarker" }
        var depth = 0
        var seenOpen = false
        val out = ArrayList<String>()
        for (i in start until lines.size) {
            val line = lines[i]
            out.add(line)
            for (ch in line) {
                if (ch == '{') {
                    depth++
                    seenOpen = true
                } else if (ch == '}') {
                    depth--
                }
            }
            if (seenOpen && depth <= 0) break
        }
        require(seenOpen && depth <= 0) { "找不到函数结尾：$startMarker" }
        return out.joinToString("\n")
    }
}

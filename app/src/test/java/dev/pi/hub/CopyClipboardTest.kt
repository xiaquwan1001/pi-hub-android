package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A-3 剪贴板/Toast 收敛（multiplatform-adapt-r1 lane android-framework-fix）。
 *
 * - 纯函数 [shouldShowCopyToast]：Android 13（API 33）起系统自带剪贴板预览，应用再自弹「已复制」就是双提示。
 * - 静态锚点：全仓剪贴板读写只在 L3 `Clipboard.kt`（`copyToClipboard`/`readClipboardText`），
 *   旧的 7 套 `clipboard.setText(...)` + Toast 写法与 `ViewModel.kt` 私有剪贴板实现不再回潮。
 * - 阴控：阈值写成 `<= 33` 的坏样本、以及源码里再塞一套旧写法，都被同一条判据判红。
 */
class CopyClipboardTest {

    @Test
    fun `API 32 及以下应用自弹已复制提示`() {
        assertTrue(shouldShowCopyToast(21))
        assertTrue(shouldShowCopyToast(30))
        assertTrue(shouldShowCopyToast(32))
    }

    @Test
    fun `API 33 起系统有剪贴板预览 应用不再自弹提示`() {
        assertFalse(shouldShowCopyToast(33))
        assertFalse(shouldShowCopyToast(34))
        assertFalse(shouldShowCopyToast(36))
    }

    @Test
    fun `阴性控制_阈值写成小于等于 33 则 API33 仍弹必红`() {
        // 坏样本：把 33 也算成「旧系统」（<= 33），会恢复 Android 13 上的双提示。
        fun badShouldShowCopyToast(sdkInt: Int): Boolean = sdkInt <= 33
        assertFalse("好样本 API 33 不得自弹", shouldShowCopyToast(33))
        assertTrue("坏样本必须与好样本分道", badShouldShowCopyToast(33) != shouldShowCopyToast(33))
    }

    @Test
    fun `正控 helper 只有一个 在 Clipboard_kt 且走系统 ClipboardManager 并由 shouldShowCopyToast 把关`() {
        val cb = repoFile(CLIPBOARD).readText()
        assertTrue(
            "缺统一 helper copyToClipboard",
            cb.contains("internal fun copyToClipboard(context: Context, text: String, toastMessage: String? = null): Boolean"),
        )
        assertTrue("helper 没由 shouldShowCopyToast 把关", cb.contains("if (toastMessage != null && shouldShowCopyToast(Build.VERSION.SDK_INT)) {"))
        assertTrue("helper 没走系统 ClipboardManager", cb.contains("context.getSystemService(Context.CLIPBOARD_SERVICE)"))
        assertTrue("缺统一读入口 readClipboardText", cb.contains("internal fun readClipboardText(context: Context): String"))
        assertEquals("copyToClipboard 只该定义一次", 1, Regex("fun copyToClipboard\\(").findAll(cb).count())
        assertEquals("shouldShowCopyToast 只该定义一次", 1, Regex("fun shouldShowCopyToast\\(").findAll(cb).count())
        // 移出 Ui.kt 后不得两头各留一份
        assertFalse("Ui.kt 还残留 shouldShowCopyToast 定义", repoFile(UI).readText().contains("fun shouldShowCopyToast("))
        assertFalse("Ui.kt 还残留 copyToClipboard 定义", repoFile(UI).readText().contains("fun copyToClipboard("))
    }

    @Test
    fun `正控 五处复制点都收敛到 copyToClipboard`() {
        val ui = repoFile(UI).readText()
        assertTrue("工作区 ⋮ 复制路径未收敛", ui.contains("copyToClipboard(context, target.item.path, Strings.t(\"ui.pathCopied\"))"))
        assertTrue("分享预览复制未收敛", ui.contains("copyToClipboard(context, preview, Strings.t(\"common.copied\"))"))
        assertTrue("文件面板复制路径未收敛", ui.contains("copyToClipboard(context, target.ref.path, Strings.t(\"ui.pathCopied\"))"))
        assertTrue("消息菜单复制未收敛", ui.contains("copyToClipboard(context, text, Strings.t(\"common.copied\"))"))
        assertTrue("回答末尾复制未收敛", ui.contains("copyToClipboard(context, view.text, Strings.t(\"common.copied\"))"))
    }

    @Test
    fun `正控 跨文件复制点都走 copyToClipboard`() {
        val markdown = repoFile("app/src/main/java/dev/pi/hub/Markdown.kt").readText()
        val tutorial = repoFile("app/src/main/java/dev/pi/hub/Tutorial.kt").readText()
        val subagent = repoFile("app/src/main/java/dev/pi/hub/SubagentUi.kt").readText()
        val settings = repoFile("app/src/main/java/dev/pi/hub/Settings.kt").readText()
        assertTrue("代码块复制未收敛", markdown.contains("copyToClipboard(context, codeBlockCopy("))
        assertTrue("教程命令复制未收敛", tutorial.contains("copyToClipboard(context, text, Strings.t(\"common.copied\"))"))
        assertTrue("子代理长按复制未收敛", subagent.contains("copyToClipboard(context, msg.text, copiedToast)"))
        assertTrue("设置页推荐命令复制未收敛", settings.contains("copyToClipboard(context, s.action)"))
    }

    @Test
    fun `阴性控制_任一文件回潮旧写法必红`() {
        for (path in listOf(
            UI,
            "app/src/main/java/dev/pi/hub/Markdown.kt",
            "app/src/main/java/dev/pi/hub/Tutorial.kt",
            "app/src/main/java/dev/pi/hub/SubagentUi.kt",
            "app/src/main/java/dev/pi/hub/Settings.kt",
            "app/src/main/java/dev/pi/hub/SelectableText.kt",
            "app/src/main/java/dev/pi/hub/ViewModel.kt",
        )) {
            val src = repoFile(path).readText()
            assertFalse("$path 仍残留旧复制写法", hasDuplicateCopySrc(src))
            assertTrue("$path 注入旧写法后必须被同一判据抓红", hasDuplicateCopySrc(src + LEGACY_COPY_SNIPPET))
        }
    }

    private fun hasDuplicateCopySrc(src: String): Boolean =
        src.contains("clipboard.setText(") ||
            src.contains("Toast.makeText(context, Strings.t(\"common.copied\")")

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

    private companion object {
        const val UI = "app/src/main/java/dev/pi/hub/Ui.kt"
        const val CLIPBOARD = "app/src/main/java/dev/pi/hub/Clipboard.kt"

        /** 旧写法（坏样本）：每个复制点自己 setText + Toast。 */
        const val LEGACY_COPY_SNIPPET = """

private fun legacyCopy(clipboard: Any) {
    clipboard.setText(AnnotatedString("x"))
    Toast.makeText(context, Strings.t("common.copied"), Toast.LENGTH_SHORT).show()
}
"""
    }
}

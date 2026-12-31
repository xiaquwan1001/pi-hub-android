package dev.pi.hub.shell

import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface

/**
 * 薄壳 → web 的 L3 桥（唯一 JS 入口，方法面 = T7-L3-INVENTORY.md 清单，不承载业务逻辑）。
 *
 * 业务状态机/SSE/渲染/i18n 全在 web；这里只暴露系统能力：
 * 设备身份/语言、Keystore 令牌、TLS pin 注册、安全区 inset、分享出口（文本/markdown/文件）、TTS、
 * 外部分享入、返回键、全屏、按页防截屏。
 */
class ShellBridge(private val activity: MainActivity) {

    @JavascriptInterface
    fun platformTag(): String = "android ${Build.VERSION.RELEASE}"

    @JavascriptInterface
    fun sdkInt(): Int = Build.VERSION.SDK_INT

    @JavascriptInterface
    fun languageTags(): String = activity.languageTags()

    /** 系统深浅色（对齐 uiMode）：旧 WebView 的 prefers-color-scheme 可能不跟随系统，web 的 auto 主题以这里为准。 */
    @JavascriptInterface
    fun systemTheme(): String = if (activity.isNightMode()) "dark" else "light"

    /** Web 当前主题模式（auto/light/dark）：壳侧据此把系统栏图标与窗口底色同步到 Web 生效主题。 */
    @JavascriptInterface
    fun setWebTheme(mode: String) {
        activity.setWebTheme(mode)
    }

    @JavascriptInterface
    fun secretRead(key: String): String = activity.secretStore.read(key)

    @JavascriptInterface
    fun secretWrite(key: String, value: String) {
        // Web 在登录和登出后写入或清除标记，实际凭据是 WebView 的 HttpOnly Cookie。
        // 在 JS 桥线程同步落盘，不等生命周期回调；即使 Keystore 写入失败也先保存 Cookie 变更。
        try {
            CookieManager.getInstance().flush()
        } catch (e: RuntimeException) {
            Log.w(TAG, "cookie_flush_failed ${e.javaClass.simpleName}")
        }
        activity.secretStore.write(key, value)
    }

    @JavascriptInterface
    fun tlsPins(host: String): String = activity.tlsPinsCsv(host)

    @JavascriptInterface
    fun setTlsPins(host: String, pinsCsv: String) {
        activity.setTlsPins(host, pinsCsv)
    }

    @JavascriptInterface
    fun insets(): String = activity.insetsJson()

    @JavascriptInterface
    fun shareText(text: String, title: String) {
        activity.runOnUiThread { shareTextToSystem(activity, text, title) }
    }

    @JavascriptInterface
    fun shareMarkdown(filename: String, text: String): Boolean {
        val file = runCatching { writeShareMarkdown(activity.cacheDir, filename, text) }.getOrNull() ?: return false
        activity.runOnUiThread { shareMarkdownToSystem(activity, file) }
        return true
    }

    /**
     * PNG/文件分享桥（L3-4）：web 生成二进制（分享卡片 PNG、HTML 导出、PDF 等）→ base64 传入。
     * 安全/失败口径：MIME 必须命中显式白名单；base64 非空、合法、解码后非空且 ≤ [MAX_SHARE_FILE_BYTES]；
     * 文件名走 [sanitizeShareFileName]（剥路径与 `..`）并校验落点在 `cache/share`。任一不满足安全失败返回 false，不抛异常、不弹面板。
     */
    @JavascriptInterface
    fun shareFile(filename: String, mime: String, base64Data: String): Boolean {
        val normalizedMime = normalizeShareMime(mime) ?: return false
        val bytes = decodeShareFileBase64(base64Data) ?: return false
        val file = runCatching { writeShareFile(activity.cacheDir, filename, normalizedMime, bytes) }.getOrNull() ?: return false
        Log.i(TAG, "share_file mime=$normalizedMime bytes=${bytes.size} name=${file.name}")
        activity.runOnUiThread { shareFileToSystem(activity, file, normalizedMime) }
        return true
    }

    /** 朗读整段文本；播完（或出错/空文本）回调经 `evaluateJavascript` 通知 web 复位朗读态（不新增桥方法）。 */
    @JavascriptInterface
    fun speak(text: String) {
        activity.runOnUiThread {
            activity.tts.speak(text) { activity.runOnUiThread { activity.notifySpeakDone() } }
        }
    }

    @JavascriptInterface
    fun stopSpeak() {
        activity.runOnUiThread { activity.tts.stop() }
    }

    @JavascriptInterface
    fun takePendingShare(): String = activity.takePendingShare()

    @JavascriptInterface
    fun setFullscreen(enabled: Boolean) {
        activity.runOnUiThread { activity.applyFullscreen(enabled) }
    }

    /**
     * 按页防截屏（L3-7 / FLAG_SECURE）：web 在令牌、登录、设置等含凭据页面进入时 `setSecureScreen(true)`，
     * 离开时 `setSecureScreen(false)`。默认不全局开——普通会话页需要允许用户截图/录屏分享，且常驻
     * FLAG_SECURE 会让最近任务缩略图永远空白（与旧端 `Ui.kt:538-542` 同口径：只在凭据页加、退出即清）。
     */
    @JavascriptInterface
    fun setSecureScreen(enabled: Boolean) {
        activity.runOnUiThread { activity.applySecureScreen(enabled) }
    }

    private companion object {
        const val TAG = "PiHubShell"
    }
}
